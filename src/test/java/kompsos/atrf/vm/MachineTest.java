package kompsos.atrf.vm;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Boots the real computer outside Minecraft and uses it the way a player would. */
@Timeout(300)
class MachineTest {
    @TempDir
    Path dir;

    private final Ports ports = new Ports();
    private Machine machine;
    private int commands;

    @Test
    void bootsAndRunsDrivers() throws Exception {
        ports.setDevice(0, "minecraft:redstone_lamp");
        ports.setDevice(1, "minecraft:lever");
        machine = new Machine(MachineSpec.factory(dir.resolve("disk.img")), ports);

        long start = System.nanoTime();
        machine.switchOn();
        await(() -> machine.terminal().text().contains("Starting Microbloc"), "BIOS");
        System.out.println(machine.terminal().text());
        await(() -> machine.terminal().text().contains("minestone:~#"), "prompt");
        System.out.printf("Prompt after %.1f s%n%s%n", (System.nanoTime() - start) / 1e9, machine.terminal().text());

        run("hardware", "Seagravel");
        run("cat /proc/cpuinfo", "Inblock");
        run("free -m; df -h /", "/dev/root");
        run("driver list", "com4");
        assertTrue(machine.terminal().text().contains("com1  unknown device"));
        run("driver install lamp && driver attach lamp com1", "Use it with: lamp");
        run("driver install lever && driver attach lever com2", "Use it with: lever");

        start = System.nanoTime();
        type("lamp on");
        await(() -> ports.out(0) == 15, "lamp on");
        System.out.printf("lamp on took %.2f s%n", (System.nanoTime() - start) / 1e9);
        run("lamp 7; echo is-$(lamp)", "is-7");
        assertEquals(7, ports.out(0));
        run("echo 3 > /ports/com1/out; echo now-$(lamp)", "now-3");
        ports.setIn(1, 12);
        run("echo lever-$(lever)", "lever-12");
        type("clear; echo got-$(lever wait)");
        for (int i = 0; i < 30; i++) {
            machine.tick();
            Thread.sleep(50);
        }
        ports.setIn(1, 0);
        await(() -> machine.terminal().text().contains("got-0"), "lever wait");
        run("echo kept > /root/note; sync; echo saved", "saved");

        machine.close().get();
        assertEquals(Machine.Power.OFF, machine.power());
        assertEquals(0, ports.out(0));

        machine.switchOn();
        await(() -> machine.terminal().text().contains("minestone:~#"), "second boot");
        run("cat /root/note; lamp off; driver list", "kept");
        type("poweroff");
        await(() -> machine.power() == Machine.Power.OFF, "poweroff");
    }

    /** Swaps parts the way a player would and checks what changes. */
    @Test
    void partsChangeTheComputer() throws Exception {
        final MachineSpec factory = MachineSpec.factory(dir.resolve("system.img"));
        final MachineSpec.Disk system = factory.disks().getFirst();
        final MachineSpec.Disk blank = new MachineSpec.Disk(Part.WESTERN_DIGGITAL_CAVERN_80, dir.resolve("blank.img"), false);
        final MachineSpec.Model model = factory.model();
        ports.keyboard = true;

        machine = new Machine(new MachineSpec(model, factory.chassis(), factory.power(), null, factory.ram(), factory.disks(), factory.video()), ports);
        machine.switchOn();
        ticks(40);
        assertTrue(machine.isOn() && machine.terminal().text().isBlank(), "nothing happens without a processor");
        cut();

        machine.fit(new MachineSpec(model, factory.chassis(), factory.power(), factory.cpu(), List.of(), factory.disks(), factory.video()));
        machine.switchOn();
        ticks(40);
        assertTrue(machine.terminal().text().isBlank() && machine.terminal().takeBells() > 0, "it only beeps without memory");
        cut();

        machine.fit(new MachineSpec(model, factory.chassis(), factory.power(), factory.cpu(), factory.ram(), List.of(blank), factory.video()));
        machine.switchOn();
        await(() -> machine.terminal().text().contains("No system found"), "blank disk");
        cut();

        // The smallest amount of memory, the fastest processor and both disks.
        machine.fit(new MachineSpec(model, factory.chassis(), factory.power(), Part.OCS_SHARD_DX4_100, List.of(Part.KINGSTONE_16), List.of(blank, system), Part.OCS_FLINT_MGA));
        machine.switchOn();
        await(() -> machine.terminal().text().contains("minestone:~#"), "start from the second disk with 16 MB");
        run("hardware", "Shard DX4 100 MHz");
        run("free -m", "Mem:");
        run("disk list", "Cavern 80 MB  blank");
        run("disk format --yes && echo hello > /disk1/note && cat /disk1/note", "hello");
        run("echo mine > /root/mine; disk install --yes", "can now start this computer");
        type("poweroff");
        await(() -> !machine.isOn(), "poweroff");

        machine.fit(new MachineSpec(model, factory.chassis(), factory.power(), Part.INBLOCK_I486DX2_66, List.of(Part.MINECRON_64, Part.MINECRON_64, Part.MINECRON_64), List.of(blank), Part.OCS_BASALT_VGA));
        machine.switchOn();
        await(() -> machine.terminal().text().contains("minestone:~#"), "start from the new disk");
        run("cat /root/mine; df -m / | tail -1", "mine");
        run("grep MemTotal /proc/meminfo; cat /mnt/atrf/hardware/memory", "128 MB: 3 x Minecron");
        machine.close().get();
    }

    /** Builds a computer from parts and installs the system from the disc, as a player would. */
    @Test
    void installsFromTheDisc() throws Exception {
        final MachineSpec.Disk blank = new MachineSpec.Disk(Part.WESTERN_DIGGITAL_CAVERN_80, dir.resolve("new.img"), false);
        final MachineSpec.Chassis chestec = new MachineSpec.Chassis("Chestec", "Pallet 300", false);
        final Path disc = dir.resolve(Machine.discFile());
        ports.keyboard = true;

        machine = new Machine(new MachineSpec(MachineSpec.Model.MINESTAR_MS5, chestec, Part.DELLSLATE_145W, Part.INBLOCK_PENTABLOCK_133,
                List.of(Part.KINGSTONE_16), List.of(blank), Part.MVIDIBLOC_PRISM_2M), ports);
        machine.switchOn();
        await(() -> machine.terminal().text().contains("No system found"), "a blank disk");
        assertTrue(machine.terminal().text().contains("AmberBIOS 4.51") && machine.terminal().text().contains("Pentablock 133 MHz"));
        machine.setDisc(disc); // Also works while the message is on the screen.
        install("server", "3", "vault");
        await(() -> machine.terminal().text().contains("vault:~#"), "the new system");
        run("system", "type  server");
        run("service list", "dropbear  starts with the computer");
        run("ps | grep -c [c]rond", "1");
        run("hardware", "Custom computer, Chestec Pallet 300");
        run("system type minimal > /dev/null; package list", "jobs      Runs commands at set times         on the install disc");
        run("ls /usr/sbin/dropbear", "No such file");
        run("package add login && ls -l /usr/sbin/dropbear", "Added login.");
        machine.setDisc(null);
        run("package add jobs", "put the install disc in the drive first");

        // With a disc in the drive, the BIOS asks first.
        machine.setDisc(disc);
        type("reboot");
        await(() -> machine.terminal().text().contains("Press Enter to start from the disc"), "the question");
        await(() -> machine.terminal().text().contains("vault:~#"), "the hard disk when no key is pressed");
        type("poweroff");
        await(() -> !machine.isOn(), "poweroff");

        final MachineSpec good = MachineSpec.factory(dir.resolve("unused.img"));
        machine.setDisc(null);
        machine.fit(new MachineSpec(good.model(), chestec, good.power(), good.cpu(), good.ram(), List.of(blank), good.video()));
        machine.switchOn();
        await(() -> machine.terminal().text().contains("This Dellslate board needs a Dellslate case."), "the wrong case");
        cut();
        machine.fit(new MachineSpec(good.model(), good.chassis(), Part.ENERMINER_250W, good.cpu(), good.ram(), List.of(blank), good.video()));
        machine.switchOn();
        await(() -> machine.terminal().text().contains("needs a Dellslate power supply"), "the wrong power supply");
        cut();
        machine.fit(new MachineSpec(MachineSpec.Model.MINESTAR_MS5, chestec, Part.REDSONIC_150W, Part.INBLOCK_PENTABLOCK_133,
                java.util.Collections.nCopies(4, Part.MINECRON_64), List.of(blank, blank), Part.MVIDIBLOC_PRISM_2M));
        machine.switchOn();
        await(() -> machine.terminal().text().contains("The parts need"), "a weak power supply");
        machine.close().get();
    }

    private void install(String type, String number, String name) throws Exception {
        await(() -> machine.terminal().text().contains("Press Enter to begin"), "setup");
        type("");
        await(() -> machine.terminal().text().contains("Press Enter to use this disk"), "disks");
        type("");
        await(() -> machine.terminal().text().contains("What kind of installation"), "types");
        type(number);
        await(() -> machine.terminal().text().contains("Name [minestone]"), "name");
        type("Bad Name");
        await(() -> machine.terminal().text().contains("That name does not work"), "a bad name");
        type(name);
        await(() -> machine.terminal().text().contains("Type yes to install"), "summary");
        assertTrue(machine.terminal().text().contains(type) && machine.discInUse());
        final long start = System.nanoTime();
        type("yes");
        await(() -> machine.terminal().text().contains("100%"), "the copy");
        System.out.println(machine.terminal().text());
        await(() -> machine.terminal().text().contains("Press Enter to restart"), "the end of setup");
        System.out.printf("Installing took %.0f s%n", (System.nanoTime() - start) / 1e9);
        type("");
        await(() -> machine.terminal().text().contains("AmberBIOS"), "the restart");
    }

    @Test
    void serverStartsWithItsServices() throws Exception {
        ports.keyboard = true;
        final MachineSpec.Chassis chassis = new MachineSpec.Chassis("Hewlett-Pickaxe", "Netherserver LC", true);
        final List<MachineSpec.Disk> disks = new java.util.ArrayList<>(List.of(new MachineSpec.Disk(Part.SEAGRAVEL_ROCK_40, dir.resolve("server.img"), true)));
        for (int i = 2; i <= 6; i++) disks.add(new MachineSpec.Disk(Part.SEAGRAVEL_BOULDER_170, dir.resolve("storage" + i + ".img"), false));
        machine = new Machine(new MachineSpec(MachineSpec.Model.NETHERSERVER_LC, chassis, Part.PICKAXE_350W, Part.INBLOCK_PENTABLOCK_PRO_200,
                List.of(Part.KINGSTONE_ECC_128), disks, Part.OCS_BASALT_VGA), ports);
        machine.switchOn();
        await(() -> machine.terminal().text().contains("server:~#"), "the server");
        run("system", "type  server");
        run("service list", "dropbear  starts with the computer");
        run("ps | grep -c [d]ropbear", "1");
        run("disk list", "6  Seagravel ST-Boulder 170 MB");
        run("disk format 6 --yes; disk format 3 --yes; mount | grep -c /disk", "2");
        run("free -m", "Mem:            12");
        run("system name vault; ls /etc/factory", "No such file");
        type("reboot");
        await(() -> !machine.terminal().text().contains("vault"), "the restart");
        await(() -> machine.terminal().text().contains("vault:~#"), "the server with its new name");
        run("ls -d /disk3/lost+found /disk6/lost+found", "/disk6/lost+found");
        run("system", "type  server");
        final long start = System.nanoTime();
        type("i=0; while [ $i -lt 40000 ]; do i=$((i+1)); done; echo coun''ted");
        await(() -> machine.terminal().text().contains("counted"), "the count");
        System.out.printf("Counting took %.1f s%n", (System.nanoTime() - start) / 1e9);
        machine.close().get();
    }

    /** Uses the desktop with a mouse. The pictures end up in build/desktop. */
    @Test
    void desktopWorks() throws Exception {
        ports.keyboard = ports.mouse = true;
        ports.setDevice(0, "minecraft:redstone_lamp");
        final MachineSpec factory = MachineSpec.factory(dir.resolve("desktop.img"));
        machine = new Machine(new MachineSpec(factory.model(), factory.chassis(), factory.power(), factory.cpu(), factory.ram(), factory.disks(), Part.MVIDIBLOC_PRISM_2M), ports);
        machine.switchOn();
        long start = System.nanoTime();
        await(() -> machine.graphics(), "the desktop");
        System.out.printf("Desktop after %.1f s%n", (System.nanoTime() - start) / 1e9);
        ticks(150);
        shot("1-desktop");
        doubleClick(40, 30);
        ticks(200);
        shot("2-files");
        click(50, 586);
        ticks(100);
        shot("3-menu");
        click(60, 586 - 13 - 186 + 3 + 50);
        ticks(300);
        machine.type("ls /; hardware\r".getBytes());
        ticks(400);
        shot("4-terminal");
        doubleClick(40, 30 + 64);
        ticks(200);
        machine.type("int main\r\tsome text".getBytes());
        ticks(100);
        shot("5-editor");
        doubleClick(40, 30 + 192);
        ticks(300);
        shot("6-drivers");
        doubleClick(40, 30 + 256);
        ticks(300);
        shot("7-settings");
        machine.type("\033[21~".getBytes());
        await(() -> !machine.graphics() && machine.terminal().text().contains("minestone:~#"), "the command line");
        run("cat /tmp/desktop.log; free", "Mem");
        machine.close().get();
    }

    /** Plays the songs. What comes out ends up in build/sound to listen to. */
    @Test
    void playsSongs() throws Exception {
        ports.keyboard = true;
        final MachineSpec factory = MachineSpec.factory(dir.resolve("sound.img"));
        machine = new Machine(new MachineSpec(factory.model(), factory.chassis(), factory.power(), factory.cpu(), factory.ram(), factory.disks(), factory.video(),
                List.of(Part.CREEPTIVE_NOTEBLASTER)), ports);
        machine.switchOn();
        await(() -> machine.terminal().text().contains("minestone:~#"), "prompt");
        run("play", "play lantern");
        for (String song : List.of("hello", "mineshaft", "lantern")) {
            type("clear; play " + song + "; echo done-$((1+1))");
            final var out = new java.io.ByteArrayOutputStream();
            int loudest = 0, silent = 0;
            for (int i = 0; i < 1400 && !(machine.terminal().text().contains("done-2") && silent > 20); i++) {
                machine.tick();
                Thread.sleep(10);
                final byte[] packed = machine.sound();
                silent = packed == null ? silent + 1 : 0;
                final short[] samples = packed == null ? new short[1102] : SoundCard.unpack(packed);
                for (short s : samples) {
                    loudest = Math.max(loudest, Math.abs(s));
                    out.write(s);
                    out.write(s >> 8);
                }
            }
            final Path file = Path.of("build/sound/" + song + ".wav");
            java.nio.file.Files.createDirectories(file.getParent());
            final byte[] all = out.toByteArray();
            javax.sound.sampled.AudioSystem.write(new javax.sound.sampled.AudioInputStream(new java.io.ByteArrayInputStream(all),
                    new javax.sound.sampled.AudioFormat(22050, 16, 1, true, false), all.length / 2), javax.sound.sampled.AudioFileFormat.Type.WAVE, file.toFile());
            assertTrue(loudest > 4000 && loudest < 32000, song + " is " + loudest + " loud");
            assertTrue(machine.terminal().text().contains("done-2"), machine.terminal().text());
        }
        machine.close().get();
    }

    /** Two computers on one network cable, and then on the phone. */
    @Test
    void computersTalk() throws Exception {
        final MachineSpec factory = MachineSpec.factory(dir.resolve("one.img"));
        final Machine[] both = new Machine[2];
        final Ports[] sides = {ports, new Ports()};
        for (int i = 0; i < 2; i++) {
            sides[i].keyboard = true;
            sides[i].network.address = "10.0.1." + (i + 1);
            sides[i].modem.address = "10.1.1." + (i + 1);
            sides[i].modem.number = "555000" + i;
            sides[i].networkCable = true;
            sides[i].network.join(List.of(sides[1 - i].network));
            both[i] = new Machine(new MachineSpec(factory.model(), factory.chassis(), factory.power(), Part.OCS_SHARD_DX4_100, factory.ram(),
                    List.of(new MachineSpec.Disk(Part.SEAGRAVEL_ROCK_40, dir.resolve("net" + i + ".img"), true)), factory.video(),
                    List.of(Part.COBBLE_ETHERSTONE, Part.GOLEM_COURIER)), sides[i]);
        }
        final Thread other = Thread.ofPlatform().daemon().start(() -> {
            while (!Thread.interrupted()) {
                for (int i = 0; i < 2; i++) {
                    if (both[i] != machine) both[i].tick();
                    sides[i].modem.tick(number -> number.equals("5550000") ? sides[0].modem : number.equals("5550001") ? sides[1].modem : null);
                }
                try {
                    Thread.sleep(10);
                } catch (InterruptedException e) {
                    return;
                }
            }
        });
        for (Machine each : both) each.switchOn();
        for (int i = 1; i >= 0; i--) {
            machine = both[i];
            await(() -> machine.terminal().text().contains("minestone:~#"), "prompt");
        }
        run("network", "minestone-2  10.0.1.2");
        machine = both[1];
        run("system name library; files share", "They see it with: files library");
        run("echo a good book > /srv/files/book; seq 1 20000 > /srv/files/long; echo made", "made");
        machine = both[0];
        run("ping -c 2 library", "2 packets received");
        run("files library", "12  book");
        run("files library get book && cat book", "a good book");
        run("time files library get long; tail -n 1 long", "20000");
        System.out.println(machine.terminal().text());
        run("echo mine > note; files library put note; files library", "5  note");
        run("printf 'hello there\\nsecond line\\n' | mail to library Books", "Sent to library.");
        run("files library get ../../etc/passwd", "not in the shared folder");
        machine = both[1];
        run("mail; mail 1", "second line");
        run("cat /srv/files/note", "mine");

        // The same over the phone, without the network cable.
        for (Ports side : sides) side.network.join(List.of());
        machine = both[0];
        run("dial 555-7777", "nobody answered");
        run("dial 555-0001", "Connected.");
        run("network", "library  10.1.1.2");
        run("time files library get book phone; cat phone", "a good book");
        System.out.println(machine.terminal().text());
        run("dial off; sleep 1; dial", "the call ended");
        other.interrupt();
        for (Machine each : both) each.close().get();
    }

    /** Walks around in Caves on every kind of card. The pictures end up in build/desktop. */
    @Test
    void solidShapes() throws Exception {
        ports.keyboard = ports.mouse = true;
        final MachineSpec factory = MachineSpec.factory(dir.resolve("solid.img"));
        for (Part card : List.of(Part.MVIDIBLOC_RIVET, Part.OCS_OBSIDIAN_3D, Part.MVIDIBLOC_PRISM_2M)) {
            machine = new Machine(new MachineSpec(factory.model(), factory.chassis(), factory.power(), Part.OCS_SHARD_DX4_100, factory.ram(), factory.disks(), card), ports);
            machine.switchOn();
            await(() -> machine.graphics(), "the desktop");
            ticks(100);
            doubleClick(40, 30 + 320);
            ticks(600);
            shot("s1-" + card.id());
            machine.type("\033[B\033[B\033[B".getBytes());
            ticks(20);
            for (int i = 0; i < 20; i++) {
                machine.type("w".getBytes());
                ticks(4);
            }
            click(400, 300);
            ticks(60);
            shot("s2-" + card.id());
            machine.type("\033".getBytes());
            ticks(200);
            shot("s3-" + card.id());
            machine.type("\033[21~".getBytes());
            await(() -> !machine.graphics() && machine.terminal().text().contains("minestone:~#"), "the command line");
            run("ls -l /root", "caves.map");
            machine.close().get();
        }
    }

    private void click(int x, int y) throws Exception {
        machine.mouse(x, y, 1, 0);
        ticks(3);
        machine.mouse(x, y, 0, 0);
        ticks(3);
    }

    private void doubleClick(int x, int y) throws Exception {
        click(x, y);
        click(x, y);
        ticks(10);
    }

    private void shot(String name) throws Exception {
        final Gpu gpu = machine.gpu();
        final byte[] dots = gpu.dots();
        final var image = new java.awt.image.BufferedImage(gpu.width, gpu.height, java.awt.image.BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < dots.length; i++) image.setRGB(i % gpu.width, i / gpu.width, Gpu.PALETTE[dots[i] & 255]);
        final java.io.File file = new java.io.File("build/desktop/" + name + ".png");
        file.getParentFile().mkdirs();
        javax.imageio.ImageIO.write(image, "png", file);
    }

    @Test
    void laptopStarts() throws Exception {
        machine = new Machine(MachineSpec.laptop(dir.resolve("laptop.img")), ports);
        ports.keyboard = ports.mouse = true;
        ports.battery = "Toshibamboo PA24 40 min, 80 %";
        machine.switchOn();
        await(() -> machine.terminal().text().contains("PA24"), "battery in the BIOS");
        assertTrue(machine.terminal().text().contains("i486SL 25 MHz") && machine.terminal().text().contains("Toshibamboo BIOS"));
        await(() -> machine.graphics(), "the desktop on the laptop");
        ticks(300);
        shot("laptop-battery");
        ports.battery = "Toshibamboo PA24 40 min, 100 %, full";
        ticks(400);
        shot("laptop-battery-full");
        ports.battery = "Toshibamboo PA24 40 min, 9 %";
        ticks(400);
        shot("laptop-battery-low");
        ports.battery = "Toshibamboo PA24 40 min, 42 %, charging";
        ticks(400);
        shot("laptop-battery-charging");
        ports.battery = "none";
        ticks(400);
        shot("laptop-battery-none");
        machine.type("\033[21~".getBytes());
        await(() -> !machine.graphics() && machine.terminal().text().contains("minestone:~#"), "the command line");
        run("hardware; driver list", "com2  nothing plugged in");
        run("driver install lamp; driver attach lamp com3", "there is no port called com3");
        machine.pullPlug();
        for (int i = 0; i < 100 && machine.isOn(); i++) ticks(1);
        assertTrue(!machine.isOn(), "it stops without power");
    }

    private void ticks(int count) throws InterruptedException {
        for (int i = 0; i < count; i++) {
            machine.tick();
            Thread.sleep(10);
        }
    }

    private void cut() throws Exception {
        machine.switchOff();
        for (int i = 0; i < 100 && machine.isOn(); i++) ticks(1);
        assertTrue(!machine.isOn(), "it switches off");
    }

    private void type(String line) {
        machine.type((line + "\n").getBytes());
    }

    private void run(String line, String expected) throws Exception {
        // The screen shows the sum, not the answer, until the command has really finished.
        final int check = ++commands;
        type("clear; " + line + "; echo =$((1000+" + check + "))=");
        final String done = "=" + (1000 + check) + "=";
        await(() -> machine.terminal().text().contains(done), line);
        assertTrue(machine.terminal().text().contains(expected), () -> line + " printed:\n" + machine.terminal().text());
        System.out.println("> " + line + "\n" + machine.terminal().text().strip() + "\n");
    }

    private void await(BooleanSupplier condition, String what) throws Exception {
        for (int i = 0; i < 1600; i++) {
            if (condition.getAsBoolean()) return;
            if (i > 20 && machine.power() == Machine.Power.OFF) break;
            machine.tick();
            Thread.sleep(50);
        }
        throw new AssertionError("Gave up waiting for " + what + ". Screen:\n" + machine.terminal().text());
    }
}
