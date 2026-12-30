package kompsos.atrf.vm;

import li.cil.sedna.api.device.BlockDevice;
import li.cil.sedna.device.block.ByteBufferBlockDevice;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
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
    /** Where an ext2 file system keeps its name. */
    private static final int LABEL_OFFSET = 1024 + 120;
    private static final String LINE = "\u001b[37m%-14s\u001b[1m%s\u001b[0m\r\n";
    private static final String SYSTEM_LABEL = "minestone";

    private static final ExecutorService WORKERS = Executors.newFixedThreadPool(
            Math.max(2, Runtime.getRuntime().availableProcessors() / 2),
            Thread.ofPlatform().daemon().name("AT/RF machine ", 0).priority(Thread.NORM_PRIORITY - 1).factory());

    public enum Power {OFF, STARTING, RUNNING}

    private volatile MachineSpec spec;
    private final Ports ports;
    private final Terminal terminal = new Terminal();
    private final ByteQueue keyboard = new ByteQueue();
    private final AtomicBoolean busy = new AtomicBoolean();
    private final HostFiles files;

    private volatile Power power = Power.OFF;
    private volatile boolean switchedOn;
    private volatile boolean askPowerOff;
    private volatile boolean pulled;
    private volatile long diskAccesses;
    private Board board;
    private int postTick;
    private int bootDisk;

    public Machine(MachineSpec spec, Ports ports) {
        this.spec = spec;
        this.ports = ports;
        this.files = sharedFolder();
        terminal.setReply(text -> keyboard.add(text.getBytes(StandardCharsets.UTF_8)));
    }

    /** Changes the parts. Only while the computer is off. */
    public void fit(MachineSpec spec) {
        if (isOn()) throw new IllegalStateException("The computer is on");
        this.spec = spec;
    }

    private HostFiles sharedFolder() {
        final HostFiles files = new HostFiles()
                .text("hardware/computer", () -> spec.model().toString())
                .text("hardware/bios", () -> spec.model().bios())
                .text("hardware/board", () -> spec.model().board())
                .text("hardware/cpu", () -> spec.cpu().label())
                .text("hardware/memory", () -> spec.ramMb() + " MB: " + spec.ramLabel())
                .text("hardware/video", () -> spec.video() == null ? "none" : spec.video().label())
                .text("hardware/disk", () -> spec.disks().getFirst().part().label())
                .text("hardware/disk2", () -> spec.disks().size() > 1 ? spec.disks().get(1).part().label() : "none")
                .text("hardware/keyboard", () -> spec.model().portable() ? "built in" : ports.keyboard ? "plugged in" : "none")
                .text("hardware/mouse", () -> spec.model().portable() ? "built-in pointer" : ports.mouse ? "plugged in" : "none")
                .text("hardware/battery", () -> ports.battery)
                .text("hardware/cpuinfo", () -> "processor\t: 0\nmodel name\t: " + spec.cpu().brand + " " + spec.cpu().model
                        + "\ncpu MHz\t\t: " + spec.cpu().amount + ".000\nisa\t\t: rv64imafdc");
        for (int i = 0; i < spec.model().serialPorts(); i++) {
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
        if (power != Power.OFF) return;
        pulled = false;
        switchedOn = true;
    }

    /** Asks the system to shut down properly, or cuts the power when it isn't listening. */
    public void switchOff() {
        if (power != Power.OFF) askPowerOff = true;
    }

    /** The power is gone, so everything stops at once. */
    public void pullPlug() {
        if (isOn()) pulled = true;
    }

    public void tick() {
        if (power == Power.OFF && !switchedOn) return;
        if (!busy.compareAndSet(false, true)) return; // Still working on the last slice.
        WORKERS.execute(() -> {
            try {
                slice();
            } catch (Throwable e) {
                LOG.error("{} stopped working", spec.model(), e);
                cutPower();
            } finally {
                busy.set(false);
            }
        });
    }

    private void slice() throws IOException {
        if (pulled) {
            pulled = switchedOn = false;
            cutPower();
            return;
        }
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
            board = createBoard(bootDisk);
            power = Power.RUNNING;
        }
        if (board != null && !board.run(spec.cpu().amount * 1_000_000 / TICKS_PER_SECOND, terminal::write, keyboard)) cutPower();
    }

    private Board createBoard(int bootDisk) throws IOException {
        final BlockDevice[] media = new BlockDevice[spec.disks().size()];
        for (int i = 0; i < media.length; i++) {
            final MachineSpec.Disk disk = spec.disks().get(i);
            media[i] = new CountingDisk(ByteBufferBlockDevice.createFromFile(disk.image().toFile(), disk.part().amount * 1024L * 1024, false));
        }
        try (InputStream firmware = resource("firmware.bin")) {
            return new Board(firmware.readAllBytes(), 8192, spec.cpu().amount * 1_000_000, spec.ramMb(), files, bootDisk, media);
        }
    }

    /** Makes sure the image files of all disks exist. */
    private void prepareDisks() throws IOException {
        for (MachineSpec.Disk disk : spec.disks()) {
            if (Files.exists(disk.image())) continue;
            if (disk.withSystem()) {
                installSystem(disk.image());
                continue;
            }
            Files.createDirectories(disk.image().getParent());
            try (var file = Files.newByteChannel(disk.image(), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE, StandardOpenOption.SPARSE)) {
                file.position(disk.part().amount * 1024L * 1024 - 1);
                file.write(ByteBuffer.allocate(1));
            }
        }
    }

    /** Index of the first disk with a system on it, or -1. Minestone names the disks it can start from. */
    private int findBootDisk() throws IOException {
        for (int i = 0; i < spec.disks().size(); i++) {
            final ByteBuffer label = ByteBuffer.allocate(SYSTEM_LABEL.length());
            try (var file = Files.newByteChannel(spec.disks().get(i).image())) {
                file.position(LABEL_OFFSET).read(label);
            }
            if (new String(label.array(), StandardCharsets.US_ASCII).equals(SYSTEM_LABEL)) return i;
        }
        return -1;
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

    /** The BIOS screen. Returns true once it is done. Stays false for good when something important is missing. */
    private boolean selfTest(int t) throws IOException {
        if (spec.cpu() == null) return false; // The fan turns, and nothing else happens.
        if (spec.ram().isEmpty()) { // One long beep after another.
            if (t % 30 == 12) terminal.print("\u0007");
            return false;
        }
        if (spec.video() == null && (t == 12 || t == 20 || t == 24)) terminal.print("\u0007");
        if (t < 10) return false; // The picture tube warms up.
        final int memoryStart = 26, memoryTicks = 28, kb = spec.ramMb() * 1024;
        if (t == 10) {
            terminal.print("\u001b[1;33m" + spec.model().bios() + "\u001b[0m\r\n");
            terminal.print(spec.model() + "\r\n");
            terminal.print("(C) " + spec.model().year() + " " + spec.model().brand() + " Computer Corporation\r\n\r\n");
        } else if (t == 16) report("Board", spec.model().board());
        else if (t == 20) report("Processor", spec.cpu().label());
        else if (t >= memoryStart && t < memoryStart + memoryTicks) {
            terminal.print("\r" + LINE.formatted("Memory", kb * (t - memoryStart + 1) / memoryTicks + " KB").stripTrailing());
        } else if (t == memoryStart + memoryTicks) {
            terminal.print("\r");
            report("Memory", kb + " KB  " + spec.ramLabel());
        } else if (t == 58) report("Video", spec.video() == null ? "none" : spec.video().label());
        else if (t == 62) report("Keyboard", ports.keyboard ? "found" : "\u001b[31mnot plugged in");
        else if (t == 64) report("Mouse", ports.mouse ? "found" : "none");
        else if (t == 66 && spec.model().portable()) report("Battery", ports.battery);
        else if (t == 68) {
            prepareDisks();
            bootDisk = findBootDisk();
            for (int i = 0; i < spec.disks().size(); i++) report("Disk " + (i + 1), spec.disks().get(i).part().label());
        } else if (t == 74) {
            int used = 0;
            for (int i = 0; i < Ports.COUNT; i++) if (ports.device(i) != null) used++;
            report("Serial ports", spec.model().serialPorts() + " found, " + used + " in use");
        } else if (t == 80) {
            if (bootDisk >= 0) terminal.print("\r\n\u001b[1;32mStarting Microbloc Minestone\u001b[0m\r\n\u0007");
            else terminal.print("\r\n\u001b[1;31m" + (spec.disks().isEmpty() ? "No disk found." : "No system found on any disk.")
                    + "\u001b[0m\r\nSwitch off and put in a disk with a system on it.\r\n\u0007");
        }
        return t >= 98 && bootDisk >= 0;
    }

    private void report(String what, String value) {
        terminal.print(LINE.formatted(what, value));
    }

    private void cutPower() {
        try {
            if (board != null) board.close();
        } catch (IOException e) {
            LOG.error("Could not close the disks of a {}", spec.model(), e);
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
