package kompsos.atrf.vm;

import kompsos.atrf.radio.Picture;
import li.cil.sedna.api.device.BlockDevice;
import li.cil.sedna.device.block.ByteBufferBlockDevice;
import li.cil.sedna.device.block.SparseBlockDevice;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.GZIPInputStream;

/**
 * One computer, from pressing the power button to switching off. Knows nothing about Minecraft.
 * The game calls {@link #tick()} twenty times a second; the emulation itself runs on worker threads,
 * so a slow computer never slows the game down.
 */
public final class Machine {
    private static final Logger LOG = LoggerFactory.getLogger("AT/RF machine");
    private static final int TICKS_PER_SECOND = 20;
    /** How long the BIOS waits for a key before it ignores the disc. */
    private static final int DISC_WAIT = 150;
    private static final long SHUTDOWN_NANOS = 8_000_000_000L;
    /** Where an ext2 file system keeps its name. */
    private static final int LABEL_OFFSET = 1024 + 120;
    private static final String LINE = "\u001b[37m%-14s\u001b[1m%s\u001b[0m\r\n";
    private static final String SYSTEM_LABEL = "minestone", UPGRADE_LABEL = "upgrading";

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
    private final SoundCard sound = new SoundCard();
    private Board board;
    private volatile Gpu gpu;
    private final AtomicReference<Gpu.Frame> frame = new AtomicReference<>();
    private volatile boolean wantsFullFrame;
    private int postTick;
    private int bootDisk;
    private boolean fromDisc;
    /** A disk with an upgrade that didn't get to its end, or -1. */
    private int unfinished = -1;
    /** The only disk that the firmware may see, or -1 for all of them. It would start the first system it finds. */
    private volatile int onlyDisk = -1;
    private volatile boolean discInUse;
    private volatile Path disc;
    private final DiscDrive drive = new DiscDrive();

    public Machine(MachineSpec spec, Ports ports) {
        this(spec, ports, files -> {});
    }

    /** @param more adds the files of other mods */
    public Machine(MachineSpec spec, Ports ports, java.util.function.Consumer<HostFiles> more) {
        this.spec = spec;
        this.ports = ports;
        this.files = sharedFolder();
        more.accept(files);
        terminal.setReply(text -> keyboard.add(text.getBytes(StandardCharsets.UTF_8)));
    }

    /** Changes the parts. Only while the computer is off. */
    public void fit(MachineSpec spec) {
        if (isOn()) throw new IllegalStateException("The computer is on");
        this.spec = spec;
    }

    private boolean hasSound() {
        return spec.card(Part.Role.SOUND) != null;
    }

    /** What the computer plays in this tick, for {@link SoundCard#unpack}, or null. Call it once per tick. */
    public byte[] sound() {
        return power == Power.RUNNING && hasSound() ? sound.tick() : null;
    }

    private String name(Part.Role role) {
        final Part card = spec.card(role);
        return card == null ? "none" : card.label();
    }

    public MachineSpec spec() {
        return spec;
    }

    private HostFiles sharedFolder() {
        final HostFiles files = new HostFiles()
                .text("hardware/computer", () -> spec.name())
                .text("hardware/bios", () -> spec.model().bios())
                .text("hardware/board", () -> spec.model().board())
                .text("hardware/cpu", () -> spec.cpu().label())
                .text("hardware/memory", () -> spec.ramMb() + " MB: " + spec.ramLabel())
                .text("hardware/video", () -> spec.video() == null ? "none" : spec.video().label())
                .text("hardware/power", () -> spec.power() == null ? "built in" : spec.power().label() + ", " + spec.draw() + " W used")
                .text("hardware/network", () -> name(Part.Role.NETWORK))
                .text("hardware/modem", () -> name(Part.Role.MODEM))
                .text("hardware/sound", () -> name(Part.Role.SOUND))
                .text("hardware/radio", () -> ports.radio.fitted ? ports.radio.kind : "none")
                .drive("drives/cd", () -> ports.cd, false)
                .drive("drives/usb", () -> ports.usb, true)
                .drive("drives/floppy", () -> ports.floppy, true)
                .text("hardware/cd", () -> drive.loaded != null ? "Minestone install disc" : room(ports.cd))
                .text("hardware/usb", () -> ports.usb != null ? ports.usbName + ", " + room(ports.usb) : ports.usbName.equals("none") ? "empty" : ports.usbName)
                .text("hardware/floppy", () -> ports.floppyName.equals("none") ? "none" : ports.floppyName + ", " + room(ports.floppy))
                .text("radio/state", ports.radio::state)
                .text("radio/address", () -> ports.radio.on() && ports.radio.fitted ? ports.radio.address : "")
                .add("radio/control", () -> "", ports.radio::command)
                .stream("radio/text", ports.radio::takeText, ports.radio::type)
                .stream("radio/photo", ports.radio::photo, ports.radio::load)
                .stream("radio/sound", () -> new byte[0], ports.radio::recordSlow)
                .stream("radio/fine", () -> new byte[0], ports.radio::record)
                .text("radio/rate", () -> ports.radio.fitted ? Integer.toString(SoundCard.RATE) : "no card")
                .text("radio/room", ports.radio::room)
                .text("radio/free", ports.radio::free)
                .stream("radio/scope", ports.radio::scope, null)
                .text("radio/stations", ports.radio::stations)
                .text("hardware/printer", () -> ports.printer.fitted ? "Xerocks LX-300 dot matrix printer" : "none")
                .text("printer/state", ports.printer::state)
                .stream("printer/data", () -> new byte[0], ports.printer::load)
                .add("printer/control", () -> "", ports.printer::command)
                .text("hardware/tv", () -> ports.tv.kind.isEmpty() ? "none" : ports.tv.kind)
                .text("tv/state", ports.tv::state)
                .text("tv/channels", ports.tv::channels)
                .add("tv/control", () -> "", ports.tv::command)
                .stream("tv/photo", ports.tv::photo, null)
                .stream("tv/frame", () -> ports.tv.frame(gpu == null ? 256 : gpu.colors), null)
                .stream("sound/play", () -> new byte[0], bytes -> {
                    if (hasSound()) sound.command(bytes);
                })
                .stream("sound/recorded", () -> new byte[0], bytes -> {
                    if (hasSound()) sound.recordSlow(bytes);
                })
                .stream("sound/fine", () -> new byte[0], bytes -> {
                    if (hasSound()) sound.record(bytes);
                })
                .text("sound/rate", () -> hasSound() ? Integer.toString(sound.rate()) : "no card")
                .text("sound/room", () -> hasSound() ? Integer.toString(sound.room()) : "no card")
                .text("sound/free", () -> hasSound() ? Integer.toString(sound.free()) : "no card")
                .text("net/address", () -> ports.network.on() ? ports.network.address : "")
                .text("net/cable", () -> !ports.network.on() ? "no card" : ports.networkCable ? "plugged in" : "not plugged in")
                .text("net/hosts", () -> Nic.hosts(List.of(ports.network, ports.modem, ports.radio)))
                .add("net/name", () -> ports.network.name, text -> ports.network.name = ports.modem.name = ports.radio.name = text.replaceAll("[^A-Za-z0-9-]", ""))
                .text("modem/address", () -> ports.modem.on() ? ports.modem.address : "")
                .text("modem/number", () -> {
                    final String number = ports.modem.number; // The game may take the line away at any moment.
                    return number == null ? "" : Modem.pretty(number);
                })
                .add("modem/line", () -> ports.modem.on() ? ports.modem.describe() : "no modem", ports.modem::command)
                .text("gpu/info", () -> gpu == null ? "0 0 0 0" : gpu.info())
                .stream("gpu/draw", () -> new byte[0], bytes -> {
                    if (gpu != null) gpu.draw(bytes);
                })
                .stream("gpu/events", () -> gpu == null ? new byte[0] : gpu.takeEvents(), null)
                .text("hardware/disc", () -> "vd" + (char) ('a' + spec.disks().size()))
                .text("hardware/keyboard", () -> spec.model().portable() ? "built in" : ports.keyboard ? "plugged in" : "none")
                .text("hardware/mouse", () -> spec.model().portable() ? "built-in pointer" : ports.mouse ? "plugged in" : "none")
                .text("hardware/battery", () -> ports.battery)
                .text("hardware/cpuinfo", () -> "processor\t: 0\nmodel name\t: " + spec.cpu().brand + " " + spec.cpu().model
                        + "\ncpu MHz\t\t: " + spec.cpu().amount + ".000\nisa\t\t: rv64imafdc");
        for (int i = 0; i < 8; i++) {
            final int disk = i;
            files.text("hardware/disk" + (i == 0 ? "" : i + 1), () -> disk < spec.disks().size() ? spec.disks().get(disk).part().label() : "none");
        }
        for (int i = 0; i < Ports.COUNT; i++) {
            if (i >= spec.model().serialPorts()) break;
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

    private static String room(Medium medium) {
        return medium == null ? "empty" : String.format(Locale.ROOT, "%.1f of %.1f MB used", medium.used() / 1048576.0, medium.capacity() / 1048576.0);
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
        final Gpu card = gpu;
        if (power == Power.RUNNING && card != null && card.on() && !card.leaveIfStuck()) card.keys(keys);
        else if (power != Power.OFF) keyboard.add(keys);
    }

    /** Moves the mouse to a place on the screen and presses its buttons. */
    public void mouse(int x, int y, int buttons, int wheel) {
        final Gpu card = gpu;
        if (power == Power.RUNNING && card != null && card.on() && (ports.mouse || spec.model().portable())) card.mouse(x, y, buttons, wheel);
    }

    /** Whether the screen shows a picture instead of text. */
    public boolean graphics() {
        final Gpu card = gpu;
        return card != null && card.on();
    }

    /** For the tests. */
    Gpu gpu() {
        return gpu;
    }

    /** Where the mouse pointer is, see {@link Gpu#pointer()}. */
    public int pointer() {
        final Gpu card = gpu;
        return card == null ? -1 : card.pointer();
    }

    /** What is on the screen, made small, or null when it shows text. */
    public Picture screenshot() {
        final Gpu card = gpu; // A worker may switch the computer off right now.
        return card == null ? null : card.picture();
    }

    /** The newest part of the picture, or null when nothing changed. */
    public Gpu.Frame takeFrame() {
        return frame.getAndSet(null);
    }

    /** Someone new looks at the screen, so the next part is all of it. */
    public void wantFullFrame() {
        wantsFullFrame = true;
    }

    /** Packing the picture takes a moment, so it happens here and not on the thread of the game. */
    private void prepareFrame() {
        if (gpu == null || frame.get() != null && !wantsFullFrame) return;
        final boolean all = wantsFullFrame;
        wantsFullFrame = false;
        final Gpu.Frame next = all ? gpu.full() : gpu.poll();
        if (next != null) frame.set(next);
    }

    /** Puts the install disc in the drive, or takes it out when the file is null. The file is made when it is missing. */
    public void setDisc(Path file) {
        disc = file;
    }

    /** The system runs from the disc, so it can't be taken out now. */
    public boolean discInUse() {
        return discInUse;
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
                prepareFrame();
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
            start();
            switchedOn = false;
        }
        if (askPowerOff && (board == null || !board.requestPowerOff())) {
            cutPower();
            return;
        }
        askPowerOff = false;
        drive.load(disc);
        if (power == Power.STARTING) {
            if (!selfTest(postTick++)) return;
            terminal.clear();
            keyboard.clear();
            discInUse = fromDisc;
            if (fromDisc) drive.startFrom();
            board = createBoard();
            power = Power.RUNNING;
        }
        ports.network.tick();
        ports.modem.tick();
        if (board != null && !board.run(spec.cpu().hz() / TICKS_PER_SECOND, this::print, keyboard)) {
            final boolean again = board.wantsRestart();
            stopBoard();
            if (again) start();
            else power = Power.OFF;
        }
    }

    /** The firmware says nothing, so the first word comes from Linux, which needs all the disks. */
    private void print(int character) {
        onlyDisk = -1;
        terminal.write(character);
    }

    private void start() {
        askPowerOff = false;
        postTick = 0;
        keyboard.clear();
        terminal.clear();
        power = Power.STARTING;
    }

    private Board createBoard() throws IOException {
        onlyDisk = fromDisc ? spec.disks().size() : bootDisk;
        final BlockDevice[] media = new BlockDevice[spec.disks().size() + 1];
        try {
            return createBoard(media);
        } catch (IOException | RuntimeException e) { // There is no board that would close them later.
            for (BlockDevice disk : media) if (disk != null) closeQuietly(disk);
            throw e;
        }
    }

    private void closeQuietly(BlockDevice disk) {
        try {
            disk.close();
        } catch (IOException e) {
            LOG.error("Could not close a disk of a {}", spec.model(), e);
        }
    }

    /** @param media gets the disks and, after them, the disc drive */
    private Board createBoard(BlockDevice[] media) throws IOException {
        media[spec.disks().size()] = new CountingDisk(drive, spec.disks().size());
        for (int i = 0; i < spec.disks().size(); i++) {
            final MachineSpec.Disk disk = spec.disks().get(i);
            media[i] = new CountingDisk(ByteBufferBlockDevice.createFromFile(disk.image().toFile(), disk.part().amount * 1024L * 1024, false), i);
        }
        gpu = Gpu.of(spec.video());
        sound.fit(spec.card(Part.Role.SOUND));
        final List<Nic> nics = new ArrayList<>();
        for (Part.Role role : List.of(Part.Role.NETWORK, Part.Role.MODEM)) {
            final Nic nic = role == Part.Role.NETWORK ? ports.network : ports.modem;
            if (spec.card(role) == null) continue;
            nic.start(spec.card(role).amount);
            nics.add(nic);
        }
        ports.radio.start(RadioCard.BYTES_PER_TICK); // Always there, because the adapter box can be plugged in at any time.
        nics.add(ports.radio);
        try (InputStream firmware = resource("firmware.bin")) {
            return new Board(firmware.readAllBytes(), 8192, spec.cpu().hz(), spec.ramMb(), files,
                    onlyDisk, fromDisc ? " atrf.install" : spec.model().server() ? " atrf.type=server" : "", gpu, nics.toArray(Nic[]::new), media);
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
        final int disk = find(SYSTEM_LABEL);
        unfinished = disk < 0 ? find(UPGRADE_LABEL) : -1;
        return disk;
    }

    /** Index of the first disk with this name, or -1. */
    private int find(String name) throws IOException {
        for (int i = 0; i < spec.disks().size(); i++) {
            final ByteBuffer label = ByteBuffer.allocate(name.length());
            try (var file = Files.newByteChannel(spec.disks().get(i).image())) {
                file.position(LABEL_OFFSET).read(label);
            }
            if (new String(label.array(), StandardCharsets.US_ASCII).equals(name)) return i;
        }
        return -1;
    }

    /** What the file with the contents of the install disc is called. Another version of the disc gets another file. */
    public static String discFile() {
        return DiscName.NAME;
    }

    private static final class DiscName {
        static final String NAME;

        static {
            final var sum = new java.util.zip.CRC32();
            try (InputStream in = resource("disk.img.gz")) {
                sum.update(in.readAllBytes());
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
            NAME = "install-disc-%08x.img".formatted(sum.getValue());
        }
    }

    /** Pre-built computers come with the system already on the disk. */
    private static synchronized void installSystem(Path disk) throws IOException {
        if (Files.exists(disk)) return;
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
            terminal.print("(C) " + spec.model().year() + " " + spec.model().brand() + (spec.model().preBuilt() ? " Computer Corporation" : " Technology") + "\r\n\r\n");
        } else if (t == 16) report("Board", spec.model().board());
        else if (t == 18 && spec.power() != null) report("Power", spec.power().label() + ", " + spec.draw() + " W used");
        else if (t == 22 && spec.problem() != null) {
            terminal.print("\r\n\u001b[1;31m" + spec.problem() + "\u001b[0m\r\nSwitch off and change the parts.\r\n\u0007");
        } else if (t > 22 && spec.problem() != null) return false;
        else if (t == 23) report("Processor", spec.cpu().label());
        else if (t >= memoryStart && t < memoryStart + memoryTicks) {
            terminal.print("\r" + LINE.formatted("Memory", kb * (t - memoryStart + 1) / memoryTicks + " KB").stripTrailing());
        } else if (t == memoryStart + memoryTicks) {
            terminal.print("\r");
            report("Memory", kb + " KB  " + spec.ramLabel());
        } else if (t == 58) report("Video", spec.video() == null ? "none" : spec.video().label());
        else if (t == 59 && !spec.cards().isEmpty()) {
            for (Part.Role role : List.of(Part.Role.NETWORK, Part.Role.MODEM, Part.Role.SOUND, Part.Role.RADIO, Part.Role.TV)) {
                if (spec.card(role) != null) report(role == Part.Role.NETWORK ? "Network" : role == Part.Role.MODEM ? "Modem" : role == Part.Role.RADIO ? "Radio" : role == Part.Role.TV ? "TV" : "Sound", name(role));
            }
        } else if (t == 62) report("Keyboard", ports.keyboard ? "found" : "\u001b[31mnot plugged in");
        else if (t == 64) report("Mouse", ports.mouse ? "found" : "none");
        else if (t == 66 && spec.model().portable()) report("Battery", ports.battery);
        else if (t == 68) {
            prepareDisks();
            bootDisk = findBootDisk();
            for (int i = 0; i < spec.disks().size(); i++) report("Disk " + (i + 1), spec.disks().get(i).part().label());
            report("Disc drive", drive.loaded != null ? "Minestone install disc" : ports.cd != null ? "CD" : "empty");
        } else if (t == 74) {
            int used = 0;
            for (int i = 0; i < Ports.COUNT; i++) if (ports.device(i) != null) used++;
            report("Serial ports", spec.model().serialPorts() + " found, " + used + " in use");
        } else if (t == 80) {
            fromDisc = drive.loaded != null && bootDisk < 0;
            if (drive.loaded != null && bootDisk >= 0) {
                keyboard.clear();
                terminal.print("\r\nPress Enter to start from the disc.\r\n\u0007");
            } else if (fromDisc) terminal.print("\r\n\u001b[1;32mStarting from the disc\u001b[0m\r\n\u0007");
            else if (bootDisk >= 0) terminal.print("\r\n\u001b[1;32mStarting Microbloc Minestone\u001b[0m\r\n\u0007");
            else if (unfinished >= 0) terminal.print("\r\n\u001b[1;31mThe upgrade of disk " + (unfinished + 1) + " is not finished.\u001b[0m\r\nPut in the install disc to go on. The files are safe.\r\n\u0007");
            else terminal.print("\r\n\u001b[1;31m" + (spec.disks().isEmpty() ? "No disk found." : "No system found on any disk.")
                    + "\u001b[0m\r\nPut in the install disc, or switch off and fit a disk with a system on it.\r\n\u0007");
        } else if (t > 80 && drive.loaded != null) {
            if (bootDisk < 0) {
                fromDisc = true; // It may have gone in while the message was on the screen.
                return t >= 98;
            }
            if (!fromDisc && !keyboard.isEmpty()) {
                fromDisc = true;
                terminal.print("\r\n\u001b[1;32mStarting from the disc\u001b[0m\r\n\u0007");
                postTick = DISC_WAIT;
                return false;
            }
            return t >= DISC_WAIT + (fromDisc ? 18 : 0);
        } else if (t > 80) fromDisc = false;
        return t >= 98 && bootDisk >= 0;
    }

    private void report(String what, String value) {
        terminal.print(LINE.formatted(what, value));
    }

    private void cutPower() {
        askPowerOff = switchedOn = false;
        stopBoard();
        power = Power.OFF;
    }

    private void stopBoard() {
        try {
            if (board != null) board.close();
        } catch (IOException e) {
            LOG.error("Could not close the disks of a {}", spec.model(), e);
        }
        board = null;
        if (gpu != null && gpu.on()) frame.set(new Gpu.Frame(0, 0, 0, 0, 0, 0, new byte[0]));
        gpu = null;
        discInUse = false;
        sound.silence();
        ports.network.stop();
        ports.modem.stop();
        ports.radio.stop();
        ports.clearOutputs();
        terminal.clear();
        terminal.takeBells();
    }

    /**
     * Shuts the computer down for good because its part of the world is going away. Runs at full speed
     * so Linux can save its files, and pulls the plug if that takes too long.
     */
    public CompletableFuture<Void> close() {
        if (power == Power.OFF && !switchedOn && !busy.get() && drive.loaded == null) return CompletableFuture.completedFuture(null);
        return CompletableFuture.runAsync(() -> {
            while (!busy.compareAndSet(false, true)) Thread.onSpinWait();
            try {
                final long deadline = System.nanoTime() + SHUTDOWN_NANOS;
                if (board != null && board.requestPowerOff()) {
                    while (board.run(1_000_000, this::print, keyboard) && System.nanoTime() < deadline) ;
                }
            } catch (Throwable e) {
                LOG.error("Could not shut down cleanly", e);
            } finally {
                cutPower();
                drive.eject();
                busy.set(false);
            }
        }, WORKERS);
    }

    /**
     * The disc drive. It is always there, also when it is empty, so that Linux can read a disc that goes in later.
     * When the system runs from the disc, everything it writes stays in memory and is forgotten afterwards.
     */
    private final class DiscDrive implements BlockDevice {
        private static final long SIZE = 40L * 1024 * 1024;
        private Path loaded;
        private BlockDevice image, overlay;

        void load(Path file) throws IOException {
            if (discInUse || Objects.equals(file, loaded)) return;
            if (loaded != null) image.close();
            loaded = null;
            image = null;
            if (file == null) return;
            installSystem(file);
            image = overlay = ByteBufferBlockDevice.createFromFile(file.toFile(), SIZE, true);
            loaded = file;
        }

        /** Lets go of the file of the disc, for a computer that is gone for good. */
        void eject() {
            try {
                load(null);
            } catch (IOException e) {
                LOG.error("Could not close the disc of a {}", spec.model(), e);
            }
        }

        /** Gets ready for a system that runs from the disc. */
        void startFrom() {
            overlay = new SparseBlockDevice(image);
        }

        @Override
        public boolean isReadonly() {
            return !fromDisc;
        }

        @Override
        public long getCapacity() {
            return SIZE;
        }

        @Override
        public InputStream getInputStream(long offset) {
            return image != null ? overlay.getInputStream(offset) : nothing();
        }

        @Override
        public OutputStream getOutputStream(long offset) {
            return image != null ? overlay.getOutputStream(offset) : OutputStream.nullOutputStream();
        }

        @Override
        public void flush() {}

        @Override
        public void close() {} // The disc stays in the drive when the computer goes off.
    }

    /** Nothing but zeros. */
    private static InputStream nothing() {
        return new InputStream() {
            @Override
            public int read() {
                return 0;
            }
        };
    }

    /** Passes everything through to the real disk image and counts the accesses. */
    private final class CountingDisk implements BlockDevice {
        private final BlockDevice inner;
        private final int number;

        CountingDisk(BlockDevice inner, int number) {
            this.inner = inner;
            this.number = number;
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
            if (onlyDisk >= 0 && onlyDisk != number) return nothing();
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
