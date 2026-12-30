package kompsos.atrf.vm;

import li.cil.sedna.api.device.BlockDevice;
import li.cil.sedna.device.block.ByteBufferBlockDevice;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.GZIPInputStream;

/**
 * One computer, from pressing the power button to switching off. Knows nothing about Minecraft.
 * The game calls {@link #tick()} twenty times a second; the emulation itself runs on worker threads,
 * so a slow computer never slows the game down.
 */
public final class Machine {
    private static final Logger LOG = LoggerFactory.getLogger("AT/RF machine");
    private static final int TICKS_PER_SECOND = 20;
    private static final long SHUTDOWN_NANOS = 8_000_000_000L;

    private static final ExecutorService WORKERS = Executors.newFixedThreadPool(
            Math.max(2, Runtime.getRuntime().availableProcessors() / 2),
            Thread.ofPlatform().daemon().name("AT/RF machine ", 0).priority(Thread.NORM_PRIORITY - 1).factory());

    public enum Power {OFF, STARTING, RUNNING}

    private final MachineSpec spec;
    private final Path disk;
    private final Ports ports;
    private final Terminal terminal = new Terminal();
    private final ByteQueue keyboard = new ByteQueue();
    private final AtomicBoolean busy = new AtomicBoolean();
    private final HostFiles files;

    private volatile Power power = Power.OFF;
    private volatile boolean switchedOn;
    private volatile boolean askPowerOff;
    private volatile long diskAccesses;
    private Board board;
    private int postTick;

    public Machine(MachineSpec spec, Path disk, Ports ports) {
        this.spec = spec;
        this.disk = disk;
        this.ports = ports;
        this.files = sharedFolder(spec, ports);
        terminal.setReply(text -> keyboard.add(text.getBytes(StandardCharsets.UTF_8)));
    }

    private static HostFiles sharedFolder(MachineSpec spec, Ports ports) {
        final HostFiles files = new HostFiles()
                .text("hardware/computer", () -> spec.brand() + " " + spec.model())
                .text("hardware/bios", spec::bios)
                .text("hardware/board", spec::board)
                .text("hardware/cpu", () -> spec.cpu() + " " + spec.cpuMhz() + " MHz")
                .text("hardware/memory", () -> spec.ram() + " " + spec.ramMb() + " MB")
                .text("hardware/video", spec::gpu)
                .text("hardware/disk", () -> spec.disk() + " " + spec.diskMb() + " MB")
                .text("hardware/cpuinfo", () -> "processor\t: 0\nmodel name\t: " + spec.cpu()
                        + "\ncpu MHz\t\t: " + spec.cpuMhz() + ".000\nisa\t\t: rv64imafdc");
        for (int i = 0; i < Ports.COUNT; i++) {
            final int port = i;
            final String dir = "ports/com" + (i + 1) + "/";
            files.text(dir + "device", () -> ports.device(port) == null ? "empty" : "analog serial port");
            files.text(dir + "in", () -> Integer.toString(ports.in(port)));
            files.add(dir + "out", () -> Integer.toString(ports.out(port)), text -> {
                try {
                    ports.setOut(port, Integer.parseInt(text));
                } catch (NumberFormatException ignored) {
                    // Not a number, so the port ignores it.
                }
            });
        }
        return files;
    }

    public Terminal terminal() {
        return terminal;
    }

    public Power power() {
        return power;
    }

    /** True from the moment the power button is pressed until the machine is really off. */
    public boolean isOn() {
        return switchedOn || power != Power.OFF;
    }

    /** Goes up whenever the disk is used. Drives the disk light. */
    public long diskAccesses() {
        return diskAccesses;
    }

    public void type(byte[] keys) {
        if (power == Power.RUNNING) keyboard.add(keys);
    }

    public void switchOn() {
        if (power == Power.OFF) switchedOn = true;
    }

    /** Asks the system to shut down properly, or cuts the power when it isn't listening. */
    public void switchOff() {
        if (power != Power.OFF) askPowerOff = true;
    }

    public void tick() {
        if (power == Power.OFF && !switchedOn) return;
        if (!busy.compareAndSet(false, true)) return; // Still working on the last slice.
        WORKERS.execute(() -> {
            try {
                slice();
            } catch (Throwable e) {
                LOG.error("{} {} stopped working", spec.brand(), spec.model(), e);
                cutPower();
            } finally {
                busy.set(false);
            }
        });
    }

    private void slice() throws IOException {
        if (switchedOn) {
            askPowerOff = false;
            postTick = 0;
            keyboard.clear();
            terminal.clear();
            power = Power.STARTING;
            switchedOn = false;
        }
        if (askPowerOff && (board == null || !board.requestPowerOff())) {
            cutPower();
            return;
        }
        askPowerOff = false;
        if (power == Power.STARTING) {
            if (!selfTest(postTick++)) return;
            terminal.clear();
            board = createBoard();
            power = Power.RUNNING;
        }
        if (board != null && !board.run(spec.cpuMhz() * 1_000_000 / TICKS_PER_SECOND, terminal::write, keyboard)) cutPower();
    }

    private Board createBoard() throws IOException {
        if (!Files.exists(disk)) installSystem(disk);
        final BlockDevice media = new CountingDisk(ByteBufferBlockDevice.createFromFile(disk.toFile(), false));
        try (InputStream firmware = resource("firmware.bin")) {
            return new Board(firmware.readAllBytes(), 8192, spec.cpuMhz() * 1_000_000, spec.ramMb(), files, media);
        }
    }

    /** Pre-built computers come with the system already on the disk. */
    private static void installSystem(Path disk) throws IOException {
        Files.createDirectories(disk.getParent());
        final Path part = disk.resolveSibling(disk.getFileName() + ".part");
        try (InputStream in = new GZIPInputStream(resource("disk.img.gz"), 1 << 16)) {
            Files.copy(in, part, StandardCopyOption.REPLACE_EXISTING);
        }
        Files.move(part, disk);
    }

    private static InputStream resource(String name) {
        return Objects.requireNonNull(Machine.class.getResourceAsStream("/minestone/" + name),
                () -> "Missing " + name + ". Run gradlew buildMinestone.");
    }

    /** The BIOS screen. Returns true once it is done. */
    private boolean selfTest(int t) {
        if (t < 10) return false; // The picture tube warms up.
        final String label = "\u001b[37m%-14s\u001b[1m%s\u001b[0m\r\n";
        final int memoryStart = 26, memoryTicks = 28, kb = spec.ramMb() * 1024;
        if (t == 10) {
            terminal.print("\u001b[1;33m" + spec.bios() + "\u001b[0m\r\n");
            terminal.print(spec.brand() + " " + spec.model() + "\r\n");
            terminal.print("(C) 1989 " + spec.brand() + " Computer Corporation\r\n\r\n");
        } else if (t == 16) terminal.print(label.formatted("Board", spec.board()));
        else if (t == 20) terminal.print(label.formatted("Processor", spec.cpu() + " " + spec.cpuMhz() + " MHz"));
        else if (t >= memoryStart && t < memoryStart + memoryTicks) {
            final int counted = kb * (t - memoryStart + 1) / memoryTicks;
            terminal.print("\r" + label.formatted("Memory", counted + " KB").stripTrailing());
        } else if (t == memoryStart + memoryTicks) terminal.print("\r" + label.formatted("Memory", kb + " KB  " + spec.ram()));
        else if (t == 58) terminal.print(label.formatted("Video", spec.gpu()));
        else if (t == 64) terminal.print(label.formatted("Disk", spec.disk() + " " + spec.diskMb() + " MB"));
        else if (t == 70) {
            int used = 0;
            for (int i = 0; i < Ports.COUNT; i++) if (ports.device(i) != null) used++;
            terminal.print(label.formatted("Serial ports", Ports.COUNT + " found, " + used + " in use"));
        } else if (t == 78) terminal.print("\r\n\u001b[1;32mStarting Microbloc Minestone\u001b[0m\r\n\u0007");
        return t >= 96;
    }

    private void cutPower() {
        try {
            if (board != null) board.close();
        } catch (IOException e) {
            LOG.error("Could not close the disk {}", disk, e);
        }
        board = null;
        askPowerOff = switchedOn = false;
        ports.clearOutputs();
        terminal.clear();
        terminal.takeBells();
        power = Power.OFF;
    }

    /**
     * Shuts the computer down for good because its part of the world is going away. Runs at full speed
     * so Linux can save its files, and pulls the plug if that takes too long.
     */
    public CompletableFuture<Void> close() {
        if (power == Power.OFF && !switchedOn && !busy.get()) return CompletableFuture.completedFuture(null);
        return CompletableFuture.runAsync(() -> {
            while (!busy.compareAndSet(false, true)) Thread.onSpinWait();
            try {
                final long deadline = System.nanoTime() + SHUTDOWN_NANOS;
                if (board != null && board.requestPowerOff()) {
                    while (board.run(1_000_000, terminal::write, keyboard) && System.nanoTime() < deadline) ;
                }
            } catch (Throwable e) {
                LOG.error("Could not shut down cleanly", e);
            } finally {
                cutPower();
                busy.set(false);
            }
        }, WORKERS);
    }

    /** Passes everything through to the real disk image and counts the accesses. */
    private final class CountingDisk implements BlockDevice {
        private final BlockDevice inner;

        CountingDisk(BlockDevice inner) {
            this.inner = inner;
        }

        @Override
        public boolean isReadonly() {
            return inner.isReadonly();
        }

        @Override
        public long getCapacity() {
            return inner.getCapacity();
        }

        @Override
        public InputStream getInputStream(long offset) {
            diskAccesses++;
            return inner.getInputStream(offset);
        }

        @Override
        public OutputStream getOutputStream(long offset) {
            diskAccesses++;
            return inner.getOutputStream(offset);
        }

        @Override
        public void flush() {
            inner.flush();
        }

        @Override
        public void close() throws IOException {
            inner.close();
        }
    }
}
