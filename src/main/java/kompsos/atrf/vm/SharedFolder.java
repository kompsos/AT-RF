package kompsos.atrf.vm;

import li.cil.sedna.api.device.Steppable;
import li.cil.sedna.api.memory.MemoryMap;
import li.cil.sedna.device.virtio.AbstractVirtIODevice;
import li.cil.sedna.device.virtio.DescriptorChain;
import li.cil.sedna.device.virtio.VirtIODeviceSpec;
import li.cil.sedna.device.virtio.VirtIODeviceType;
import li.cil.sedna.device.virtio.VirtqueueIterator;
import li.cil.sedna.fs.FileSystem;
import li.cil.sedna.p9.FileSystemFileMap;
import li.cil.sedna.p9.P9Server;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/**
 * Shares a folder with Linux over the Plan 9 protocol. Does the same as Sedna's own device, but also
 * answers "change attributes", which Linux sends for every {@code echo 5 > file}. Our files have no
 * attributes to change, so the answer is always "done".
 */
final class SharedFolder extends AbstractVirtIODevice implements Steppable {
    private static final long HAS_TAG = 1;
    private static final byte SET_ATTRIBUTES = 26;
    private static final int HEADER = 7;
    private static final int REQUESTS_PER_STEP = 4;

    private final String tag;
    private final Gpu gpu;
    private final int hz;
    private final P9Server server;
    private volatile boolean pending;

    SharedFolder(MemoryMap memory, String tag, FileSystem files, Gpu gpu, int hz) {
        super(memory, VirtIODeviceSpec.builder(VirtIODeviceType.VIRTIO_DEVICE_ID_9P_TRANSPORT)
                .features(HAS_TAG).queueCount(1).configSpaceSize(2 + tag.length()).build());
        this.tag = tag;
        this.gpu = gpu;
        this.hz = hz;
        this.server = new P9Server(files, new FileSystemFileMap());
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
            reply = ByteBuffer.allocate(HEADER).order(ByteOrder.LITTLE_ENDIAN);
            reply.putInt(HEADER).put((byte) (SET_ATTRIBUTES + 1)).putShort(request.getShort(5)).flip();
        } else reply = server.handleRequest(request);
        if (chain.writableBytes() >= reply.remaining()) chain.put(reply);
        chain.use();
    }
}
