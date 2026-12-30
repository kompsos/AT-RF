package kompsos.atrf.vm;

import li.cil.sedna.Sedna;
import li.cil.sedna.api.Sizes;
import li.cil.sedna.api.device.BlockDevice;
import li.cil.sedna.api.device.PhysicalMemory;
import li.cil.sedna.device.memory.Memory;
import li.cil.sedna.device.rtc.GoldfishRTC;
import li.cil.sedna.device.rtc.SystemTimeRealTimeCounter;
import li.cil.sedna.device.serial.UART16550A;
import li.cil.sedna.device.virtio.VirtIOBlockDevice;
import li.cil.sedna.device.virtio.VirtIONetworkDevice;
import li.cil.sedna.riscv.R5Board;

import java.io.Closeable;
import java.io.IOException;
import java.util.function.IntConsumer;

/** The emulated circuit board: processor, memory, disks, console and shared folder. */
final class Board implements Closeable {
    private static final int STEP = 2_000;

    final R5Board board = new R5Board();
    private final PhysicalMemory memory;
    private final UART16550A console = new UART16550A();
    private final VirtIOBlockDevice[] disks;
    private final byte[] firmware;
    private final Nic[] nics;
    private final VirtIONetworkDevice[] cards;

    Board(byte[] firmware, int firmwareRegion, int hz, int ramMb, HostFiles files, int bootDisk, String arguments, Gpu gpu, Nic[] nics, BlockDevice... media) throws IOException {
        Sedna.initialize();
        this.firmware = firmware;
        this.nics = nics;
        memory = Memory.create(ramMb * 1024 * 1024);
        final GoldfishRTC clock = new GoldfishRTC(SystemTimeRealTimeCounter.get());
        final var shared = new SharedFolder(board.getMemoryMap(), "atrf", files, gpu, hz);

        board.getCpu().setFrequency(hz);
        console.getInterrupt().set(0xA, board.getInterruptController());
        clock.getInterrupt().set(0xB, board.getInterruptController());
        shared.getInterrupt().set(0x2, board.getInterruptController());
        board.getSystemController().getInterrupt().set(0x3, board.getInterruptController());

        board.addDevice(0x80000000L, memory);
        board.addDevice(console);
        board.addDevice(clock);
        disks = new VirtIOBlockDevice[media.length];
        for (int i = 0; i < media.length; i++) {
            disks[i] = new VirtIOBlockDevice(board.getMemoryMap(), media[i]);
            disks[i].getInterrupt().set(0x10 + i, board.getInterruptController());
            board.addDevice(disks[i]);
        }
        board.addDevice(shared);
        cards = new VirtIONetworkDevice[nics.length];
        for (int i = 0; i < nics.length; i++) {
            cards[i] = new VirtIONetworkDevice(board.getMemoryMap());
            cards[i].getInterrupt().set(0x4 + i, board.getInterruptController());
            board.addDevice(cards[i]);
        }

        board.setBootArguments("root=/dev/vd" + (char) ('a' + bootDisk) + " rw" + arguments);
        board.setStandardOutputDevice(console);
        board.setFirmwareSize(firmwareRegion);
        board.reset();
        start();
        board.setRunning(true);
    }

    private void start() throws IOException {
        for (int i = 0; i < firmware.length; i++) memory.store(i, firmware[i], Sizes.SIZE_8_LOG2);
        board.initialize();
    }

    /** Runs the processor for a number of cycles. Returns false once the machine has switched itself off. */
    boolean run(int cycles, IntConsumer output, ByteQueue input) throws IOException {
        while (cycles > 0) {
            if (board.isRestarting() || !board.isRunning()) return false;
            board.step(STEP);
            cycles -= STEP;
            for (int b; (b = console.read()) >= 0; ) output.accept(b);
            for (int i = 0; i < nics.length; i++) exchange(nics[i], cards[i]);
            while (!input.isEmpty() && console.canPutByte()) console.putByte(input.take());
        }
        return true;
    }

    private static void exchange(Nic nic, VirtIONetworkDevice card) {
        for (byte[] frame; (frame = card.readEthernetFrame()) != null; ) nic.send(frame);
        final byte[] frame = nic.receive(); // One at a time, so that a slow computer keeps up.
        if (frame != null) card.writeEthernetFrame(frame);
    }

    /** Linux asked for a restart, so the computer goes through its BIOS again. */
    boolean wantsRestart() {
        return board.isRestarting();
    }

    boolean requestPowerOff() {
        return board.getSystemController().requestPowerOff();
    }

    @Override
    public void close() throws IOException {
        for (VirtIOBlockDevice disk : disks) disk.close();
        if (memory instanceof AutoCloseable closeable) {
            try {
                closeable.close();
            } catch (Exception e) {
                throw new IOException(e);
            }
        }
    }
}
