package kompsos.atrf.vm;

import li.cil.sedna.api.device.Steppable;
import li.cil.sedna.api.memory.MemoryMap;
import li.cil.sedna.device.virtio.AbstractVirtIODevice;
import li.cil.sedna.device.virtio.DescriptorChain;
import li.cil.sedna.device.virtio.VirtIODeviceSpec;
import li.cil.sedna.device.virtio.VirtIODeviceType;
import li.cil.sedna.device.virtio.VirtqueueIterator;
import li.cil.sedna.fs.FileSystemStats;
import li.cil.sedna.p9.FileSystemFile;
import li.cil.sedna.p9.FileSystemFileMap;
import li.cil.sedna.p9.P9Server;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/**
 * Shares a folder with Linux over the Plan 9 protocol. Does the same as Sedna's own device, but also
 * answers "change attributes", which Linux sends for every {@code echo 5 > file}. Only the size of a file on a disc
 * is an attribute that can change, so for everything else the answer is "done". And it knows how much room is left on each disc.
 */
final class SharedFolder extends AbstractVirtIODevice implements Steppable {
    private static final long HAS_TAG = 1;
    private static final byte ROOM = 8, SET_ATTRIBUTES = 26, ERROR = 7;
    private static final int HEADER = 7, HAS_SIZE = 8, NO_SPACE = 28, FILE_SYSTEM = 0x01021997;
    private static final int REQUESTS_PER_STEP = 4;

    private final String tag;
    private final Gpu gpu;
    private final int hz;
    private final HostFiles files;
    private final FileSystemFileMap open = new FileSystemFileMap();
    private final P9Server server;
    private volatile boolean pending;

    SharedFolder(MemoryMap memory, String tag, HostFiles files, Gpu gpu, int hz) {
        super(memory, VirtIODeviceSpec.builder(VirtIODeviceType.VIRTIO_DEVICE_ID_9P_TRANSPORT)
                .features(HAS_TAG).queueCount(1).configSpaceSize(2 + tag.length()).build());
        this.tag = tag;
        this.gpu = gpu;
        this.hz = hz;
        this.files = files;
        this.server = new P9Server(files, open);
    }

    @Override
    public void reset() {
        super.reset();
        server.reset();
    }

    @Override
    protected void initializeConfig() {
        super.initializeConfig();
        final ByteBuffer config = getConfiguration();
        config.clear();
        config.putShort((short) tag.length());
        config.put(tag.getBytes(StandardCharsets.US_ASCII));
        config.flip();
    }

    @Override
    protected void handleQueueNotification(int queue) {
        pending = true;
    }

    @Override
    public void step(int cycles) {
        if (gpu != null) {
            gpu.run(cycles, hz);
            if (pending && gpu.behind()) return; // Programs wait here while the graphics card is still drawing.
        }
        if (!pending || (getStatus() & VIRTIO_STATUS_FAILED) != 0) return;
        try {
            for (int i = 0; i < REQUESTS_PER_STEP; i++) {
                final VirtqueueIterator queue = getQueueIterator(0);
                if (queue == null || !queue.hasNext()) {
                    pending = false;
                    return;
                }
                answer(queue.next());
            }
        } catch (Throwable e) {
            error();
        }
    }

    private void answer(DescriptorChain chain) throws Exception {
        final ByteBuffer request = ByteBuffer.allocate(chain.readableBytes()).order(ByteOrder.LITTLE_ENDIAN);
        chain.get(request);
        request.flip();
        final ByteBuffer reply;
        if (request.remaining() >= HEADER && request.get(4) == SET_ATTRIBUTES) {
            final FileSystemFile file = request.remaining() >= 35 && (request.getInt(11) & HAS_SIZE) != 0 ? open.get(request.getInt(7)) : null;
            boolean done = true;
            if (file != null) try {
                files.resize(file.getPath(), request.getLong(27));
            } catch (IOException e) {
                done = false;
            }
            reply = ByteBuffer.allocate(HEADER + 4).order(ByteOrder.LITTLE_ENDIAN);
            if (done) reply.putInt(HEADER).put((byte) (SET_ATTRIBUTES + 1)).putShort(request.getShort(5)).flip();
            else reply.putInt(HEADER + 4).put(ERROR).putShort(request.getShort(5)).putInt(NO_SPACE).flip();
        } else if (request.remaining() >= HEADER + 4 && request.get(4) == ROOM && open.get(request.getInt(7)) instanceof FileSystemFile file) {
            final FileSystemStats room = files.room(file.getPath());
            reply = ByteBuffer.allocate(HEADER + 60).order(ByteOrder.LITTLE_ENDIAN);
            reply.putInt(HEADER + 60).put((byte) (ROOM + 1)).putShort(request.getShort(5)).putInt(FILE_SYSTEM).putInt(room.blockSize).putLong(room.blockCount)
                    .putLong(room.freeBlockCount).putLong(room.availableBlockCount).putLong(room.fileCount).putLong(room.freeFileCount).putLong(0).putInt(room.maxNameLength).flip();
        } else reply = server.handleRequest(request);
        if (chain.writableBytes() >= reply.remaining()) chain.put(reply);
        chain.use();
    }
}
