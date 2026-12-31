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

    /** Writes a system of an earlier release to a disk. They are in the tags of the repository. */
    private Path released(String tag, String name) throws Exception {
        final Path disk = dir.resolve(name);
        final Process git = new ProcessBuilder("git", "show", tag + ":src/main/resources/minestone/disk.img.gz").redirectError(ProcessBuilder.Redirect.DISCARD).start();
        try (var in = new java.util.zip.GZIPInputStream(git.getInputStream())) {
            java.nio.file.Files.copy(in, disk);
        } catch (java.io.IOException e) {
            org.junit.jupiter.api.Assumptions.abort("There is no " + tag + " in this clone");
        }
        return disk;
    }

    private void startFromDisc() throws Exception {
        machine.setDisc(dir.resolve(Machine.discFile()));
        machine.switchOn();
        await(() -> machine.terminal().text().contains("Press Enter to start from the disc"), "the question");
        type("");
        await(() -> machine.terminal().text().contains("Press Enter to begin"), "setup");
        type("");
    }

    private void waitForSystem(String prompt) throws Exception {
        machine.setDisc(null);
        type("");
        await(() -> machine.terminal().text().contains("BIOS"), "the restart");
        await(() -> machine.terminal().text().contains(prompt), "the new system");
    }

    /** The disc has to start although the disk has a system too, and the files on the disk have to survive. */
    @Test
    void upgradesOldSystems() throws Exception {
        for (String tag : List.of("v0.4.0", "v0.15.1")) {
            ports.keyboard = true;
            ports.setDevice(0, "minecraft:redstone_lamp");
            machine = new Machine(MachineSpec.factory(released(tag, tag + ".img")), ports);
            machine.switchOn();
            await(() -> machine.terminal().text().contains(":~#"), "the old system");
            run("echo diary > /root/diary; system name library; driver install lamp; driver attach lamp com1", "Use it with: lamp");
            run("echo '# mine' >> /usr/bin/hardware; package remove jobs", "Removed jobs");
            type("poweroff");
            await(() -> !machine.isOn(), "poweroff");

            startFromDisc();
            await(() -> machine.terminal().text().contains("Press Enter to use this disk"), "disks");
            type("");
            await(() -> machine.terminal().text().contains("Upgrade, keep my files"), "the choice");
            type("1");
            await(() -> machine.terminal().text().contains("Type yes to upgrade"), "the check");
            System.out.println(machine.terminal().text());
            assertTrue(machine.terminal().text().contains("/usr/bin/hardware"));
            type("yes");
            await(() -> machine.terminal().text().contains("Press Enter to restart"), "the upgrade");
            waitForSystem("library:~#");
            run("cat /root/diary; grep -c mine /root/before-upgrade/usr/bin/hardware; ls -d /.upgrade", "diary\n1\nls:");
            run("ls /usr/bin/automation; package list", "/usr/bin/automation");
            assertTrue(machine.terminal().text().contains("jobs      Runs commands at set times         on the install disc"));
            type("lamp on");
            await(() -> ports.out(0) == 15, "lamp on");
            machine.close().get();
        }
    }

    /** Pulls the plug in the middle of an upgrade of the oldest system. */
    @Test
    void goesOnWithAnUpgrade() throws Exception {
        ports.keyboard = true;
        final MachineSpec factory = MachineSpec.factory(released("v0.1.0", "old.img"));
        final MachineSpec.Disk storage = new MachineSpec.Disk(Part.WESTERN_DIGGITAL_CAVERN_80, dir.resolve("storage.img"), false);
        machine = new Machine(new MachineSpec(factory.model(), factory.chassis(), factory.power(), factory.cpu(), factory.ram(), List.of(storage, factory.disks().getFirst()), factory.video()), ports);
        machine.switchOn();
        await(() -> machine.terminal().text().contains(":~#"), "the old system");
        run("echo diary > /root/diary; echo library > /etc/hostname; sync; echo saved", "saved");
        type("poweroff");
        await(() -> !machine.isOn(), "poweroff");

        startFromDisc();
        await(() -> machine.terminal().text().contains("Number of the disk"), "disks");
        type("2");
        await(() -> machine.terminal().text().contains("Upgrade, keep my files"), "the choice");
        type("1");
        await(() -> machine.terminal().text().contains("Type yes to upgrade"), "the check");
        type("yes");
        final Path image = factory.disks().getFirst().image();
        await(() -> label(image).equals("upgrading"), "the new name of the disk");
        machine.pullPlug();
        await(() -> !machine.isOn(), "the power cut");

        machine.setDisc(null);
        machine.switchOn();
        await(() -> machine.terminal().text().contains("The upgrade of disk 2 is not finished"), "a warning");
        machine.setDisc(dir.resolve(Machine.discFile()));
        await(() -> machine.terminal().text().contains("Press Enter to begin"), "setup");
        type("");
        await(() -> machine.terminal().text().contains("an unfinished upgrade"), "disks");
        type("2");
        await(() -> machine.terminal().text().contains("Go on with the upgrade"), "the choice");
        type("1");
        await(() -> machine.terminal().text().contains("Press Enter to restart"), "the upgrade");
        waitForSystem("library:~#");
        run("cat /root/diary; ls /usr/bin/automation; package list | grep -c installed", "diary\n/usr/bin/automation\n5");
        machine.close().get();
    }

    /** What the player changed is as large as the room that is left. It must not need that room twice. */
    @Test
    void upgradesWithLittleRoom() throws Exception {
        ports.keyboard = true;
        final MachineSpec spec = MachineSpec.factory(released("v0.15.1", "little.img"));
        machine = new Machine(spec, ports);
        machine.switchOn();
        await(() -> machine.terminal().text().contains(":~#"), "the old system");
        run("yes '# what the player wrote into this program, line by line' | head -c 4000000 >> /usr/bin/hardware; echo mine >> /usr/bin/hardware; echo $((1+1))ok", "2ok");
        // Room for the new files and one copy of the changed one, but not for two.
        run("n=$(df -k / | tail -1 | awk '{print $4}'); echo free $n; dd if=/dev/zero of=/root/big bs=1k count=$((n - 4500)) 2>/dev/null; df -k / | tail -1; echo $((1+2))ok", "3ok");
        System.out.println(machine.terminal().text());
        type("poweroff");
        await(() -> !machine.isOn(), "poweroff");

        startFromDisc();
        await(() -> machine.terminal().text().contains("Press Enter to use this disk"), "disks");
        type("");
        await(() -> machine.terminal().text().contains("Upgrade, keep my files"), "the choice");
        type("1");
        await(() -> machine.terminal().text().contains("Type yes to upgrade"), "the check", 6000);
        type("yes");
        await(() -> machine.terminal().text().contains("Press Enter to"), "the end", 6000);
        System.out.println(machine.terminal().text());
        assertTrue(machine.terminal().text().contains("Press Enter to restart"));
        waitForSystem("minestone:~#");
        run("tail -c 5 /root/before-upgrade/usr/bin/hardware; ls -d /.upgrade", "mine\nls:");
        machine.close().get();
    }

    /** A laptop without any room left. Nothing may change. */
    @Test
    void refusesToUpgradeAFullDisk() throws Exception {
        final Path image = released("v0.11.1", "laptop.img");
        ports.keyboard = ports.mouse = true;
        machine = new Machine(MachineSpec.laptop(image), ports);
        machine.switchOn();
        await(() -> machine.graphics(), "the old desktop");
        ticks(300);
        machine.type("\033[21~".getBytes());
        await(() -> !machine.graphics() && machine.terminal().text().contains(":~#"), "the command line");
        run("echo diary > /root/diary; dd if=/dev/zero of=/root/big bs=64k 2>&1 | tail -1; df / | tail -1", "100%");
        type("poweroff");
        await(() -> !machine.isOn(), "poweroff");

        startFromDisc();
        await(() -> machine.terminal().text().contains("Press Enter to use this disk"), "disks");
        type("");
        await(() -> machine.terminal().text().contains("Upgrade, keep my files"), "the choice");
        type("1");
        await(() -> machine.terminal().text().contains("Nothing was changed"), "the end");
        System.out.println(machine.terminal().text());
        assertTrue(machine.terminal().text().contains("The disk may be full"));
        assertEquals("minestone", label(image));
        type("");
        await(() -> !machine.isOn(), "poweroff");
        machine.close().get(); // Lets go of the disc.
    }

    private static String label(Path image) {
        try (var file = java.nio.file.Files.newByteChannel(image)) {
            final var name = java.nio.ByteBuffer.allocate(9);
            file.position(1024 + 120).read(name);
            return new String(name.array());
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    /** Installs over a system. The other disk has one too, and must stay as it is. */
    @Test
    void reinstallsOverASystem() throws Exception {
        ports.keyboard = true;
        final MachineSpec factory = MachineSpec.factory(dir.resolve("one.img"));
        machine = new Machine(new MachineSpec(factory.model(), factory.chassis(), factory.power(), factory.cpu(), factory.ram(),
                List.of(factory.disks().getFirst(), new MachineSpec.Disk(Part.SEAGRAVEL_ROCK_40, dir.resolve("two.img"), true)), factory.video()), ports);
        startFromDisc();
        await(() -> machine.terminal().text().contains("Number of the disk"), "disks");
        type("1");
        await(() -> machine.terminal().text().contains("Erase the disk and install"), "the choice");
        type("2");
        await(() -> machine.terminal().text().contains("What kind of installation"), "types");
        type("1");
        await(() -> machine.terminal().text().contains("Name [minestone]"), "name");
        type("fresh");
        await(() -> machine.terminal().text().contains("Type yes to install"), "summary");
        type("yes");
        await(() -> machine.terminal().text().contains("Press Enter to restart"), "the end of setup");
        waitForSystem("fresh:~#");
        run("system; disk list", "type  minimal");
        assertTrue(machine.terminal().text().contains("2  Seagravel ST-Rock 40 MB  Microbloc Minestone"));
        machine.close().get();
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

    /** Linux reads and writes a USB drive, fills it up, and finds it empty when somebody pulls it out. */
    @Test
    void usesDrives() throws Exception {
        machine = new Machine(MachineSpec.factory(dir.resolve("disk.img")), ports);
        final Medium usb = new Medium(dir.resolve("usb"), 1_474_560, n -> true), cd = new Medium(dir.resolve("cd"), 1_000_000, n -> true);
        try (Medium.Open file = cd.create("readme.txt")) {
            file.write(0, java.nio.ByteBuffer.wrap("from the CD".getBytes()));
        }
        ports.cd = cd;
        ports.usb = usb;
        machine.switchOn();
        await(() -> machine.terminal().text().contains("minestone:~#"), "prompt");
        run("cat /mnt/atrf/drives/cd/readme.txt; echo", "from the CD");
        run("echo no > /mnt/atrf/drives/cd/x; echo r$?", "r1");
        run("cd /mnt/atrf/drives/usb; mkdir -p a/b; echo long text > a/b/f; echo hi > a/b/f; echo n$(cat a/b/f | wc -c)", "n3");
        run("mv a/b/f 'g h'; rmdir a/b a; echo r$? $(ls)", "r0 g h");
        run("head -c 1000000 /dev/urandom > big; cp big /tmp/big; cmp big /tmp/big; echo r$?", "r0");
        run("cp big big2; echo r$?", "r1");
        run("rm big2; cat /mnt/atrf/hardware/usb", "1.0 of 1.4 MB used");
        run("tar -cf t.tar -C /etc issue; echo t$(tar -tf t.tar)", "tissue");
        ports.usb = null;
        run("cd; echo c$(ls /mnt/atrf/drives/usb | wc -l)", "c0");
        machine.close().get();
        usb.close();
        cd.close();
    }

    /** Double clicks a photo in the Files window. The pictures of the screen show whether it is the right way round. */
    @Test
    void showsPictures() throws Exception {
        ports.keyboard = ports.mouse = true;
        final var image = new java.awt.image.BufferedImage(400, 300, java.awt.image.BufferedImage.TYPE_INT_RGB);
        final var g = image.createGraphics();
        g.setPaint(new java.awt.GradientPaint(0, 0, new java.awt.Color(60, 120, 230), 0, 300, new java.awt.Color(240, 170, 90)));
        g.fillRect(0, 0, 400, 300);
        g.setColor(java.awt.Color.RED);
        g.fillOval(20, 20, 80, 80);
        g.setColor(java.awt.Color.WHITE);
        g.setFont(g.getFont().deriveFont(48F));
        g.drawString("AT/RF photo", 60, 220);
        g.dispose();
        final Medium usb = new Medium(dir.resolve("usb"), 20_000_000, n -> true);
        for (String kind : List.of("png", "jpg")) {
            final var out = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(image, kind, out);
            store(usb, "it's " + kind + "." + kind, out.toByteArray());
        }
        ports.usb = usb;
        final MachineSpec factory = MachineSpec.factory(dir.resolve("desktop.img"));
        machine = new Machine(new MachineSpec(factory.model(), factory.chassis(), factory.power(), factory.cpu(), factory.ram(), factory.disks(), Part.MVIDIBLOC_PRISM_2M), ports);
        machine.switchOn();
        await(() -> machine.graphics(), "the desktop");
        machine.type("\033[21~".getBytes());
        await(() -> !machine.graphics() && machine.terminal().text().contains("minestone:~#"), "the command line");
        run("cp /mnt/atrf/drives/usb/* /root; ls /root", "it's jpg.jpg");
        type("view \"it's png.png\"");
        await(() -> machine.graphics(), "the picture");
        ticks(200);
        shot("8-view-png");
        machine.type(" ".getBytes());
        await(() -> !machine.graphics(), "the end of view");
        type("desktop");
        await(() -> machine.graphics(), "the desktop again");
        ticks(150);
        doubleClick(40, 30);
        ticks(200);
        shot("9-files");
        click(488, 51);
        ticks(150);
        shot("9b-drives");
        click(126, 51);
        ticks(150);
        doubleClick(FILES_X, FILES_Y);
        ticks(500);
        shot("10-files-view");
        machine.close().get();
        usb.close();
    }

    /** Prints a list and a picture, and runs rules that wait for a sensor. */
    @Test
    void printsAndAutomates() throws Exception {
        ports.setDevice(0, "minecraft:redstone_lamp");
        ports.setDevice(1, "minecraft:chest");
        ports.setDevice(2, "minecraft:bell");
        final var image = new java.awt.image.BufferedImage(400, 200, java.awt.image.BufferedImage.TYPE_INT_RGB);
        final var g = image.createGraphics();
        g.setColor(java.awt.Color.RED);
        g.fillRect(0, 0, 400, 200);
        g.dispose();
        final var out = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(image, "png", out);
        final Medium usb = new Medium(dir.resolve("usb"), 20_000_000, n -> true);
        store(usb, "red.PNG", out.toByteArray());
        ports.usb = usb;
        machine = new Machine(MachineSpec.factory(dir.resolve("disk.img")), ports);
        machine.switchOn();
        await(() -> machine.terminal().text().contains("minestone:~#"), "prompt");
        run("print /etc/issue", "no printer is plugged");
        ports.printer.fitted = true;
        ports.printer.paper = 5;
        run("driver available | print -", "Printing it.");
        final String page = ports.printer.next().text();
        assertTrue(page.contains("sculk") && page.contains("Copper bulb"), page);
        run("print /drives/usb/red.PNG", "Printing /drives/usb/red.PNG.");
        final var picture = ports.printer.next().picture();
        assertTrue((picture.get(80, 60) & 0xFF00FF) == 0xE8002C, "red in the middle: " + Integer.toHexString(picture.get(80, 60)));
        assertEquals(0xE8E4DC, picture.get(80, 5), "white above");
        run("print /drives/usb /nothing", "is a folder");
        run("print", "5 sheets");

        run("for d in lamp chest bell; do driver install $d; done; driver attach lamp com1; driver attach chest com2; driver attach bell com3", "Use it with: bell");
        ports.setIn(1, 15);
        run("echo full-$(chest)", "full-100");
        ports.setIn(1, 1);
        run("echo little-$(chest)", "little-1");
        type("bell");
        await(() -> ports.out(2) == 15, "the bell starts");
        await(() -> ports.out(2) == 0, "the bell ends");
        run("automation add chest above 80 lamp on", "Added");
        run("automation add chest below 20 lamp off", "Added");
        run("automation add chest around 20 lamp off", "above, below or is");
        run("automation", "2  when chest below 20 lamp off");
        ports.setIn(1, 15);
        await(() -> ports.out(0) == 15, "the rule for a full chest");
        ticks(100); // The other rule has to see it full too.
        ports.setIn(1, 0);
        await(() -> ports.out(0) == 0, "the rule for an empty chest");
        run("automation remove 1; automation", "1  when chest below 20 lamp off");
        run("service list", "automation  starts with the computer");
        run("service off automation; ps | grep -c '[w]hen chest'", "0");
        machine.close().get();
        usb.close();
    }

    /** The converter of the system gives the same sound for every kind of file, and as much of it as there is. */
    @Test
    void turnsSoundIntoWav() throws Exception {
        final Medium cd = new Medium(dir.resolve("cd"), 20_000_000, n -> true), usb = new Medium(dir.resolve("usb"), 20_000_000, n -> true);
        final String extra = System.getenv("ATRF_SOUNDS"); // A folder with others, to see how fast it is.
        final List<String> names = extra == null ? List.of("a.mp3", "low.mp3", "a.ogg", "a.flac") : List.of(new java.io.File(extra).list());
        for (String name : names) {
            try (var in = extra == null ? getClass().getResourceAsStream("/sounds/" + name) : java.nio.file.Files.newInputStream(java.nio.file.Path.of(extra, name))) {
                store(cd, name.replace('.', '-') + name.substring(name.lastIndexOf('.')), in.readAllBytes());
            }
        }
        ports.cd = cd;
        ports.usb = usb;
        machine = new Machine(MachineSpec.factory(dir.resolve("disk.img")), ports);
        machine.switchOn();
        await(() -> machine.terminal().text().contains("minestone:~#"), "prompt");
        run("cd /drives/usb; for f in /drives/cd/*; do time towav $f; done 2>&1 | grep real; cd; sync", "real");
        if (extra == null) run("open /drives/cd/a-ogg.ogg; ls *.wav", "a-ogg.wav");
        machine.close().get();
        for (String name : names) {
            final byte[] wav = read(usb, name.replace('.', '-') + ".wav");
            java.nio.file.Files.write(java.nio.file.Files.createDirectories(java.nio.file.Path.of("build/towav")).resolve(name + ".wav"), wav);
            assertEquals(wav.length - 44, java.nio.ByteBuffer.wrap(wav).order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt(40), name);
            if (extra == null) assertEquals(22_050, java.nio.ByteBuffer.wrap(wav).order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt(24), name);
            long loud = 0;
            for (int i = 44; i < wav.length; i += 2) loud += Math.abs((short) (wav[i] & 255 | wav[i + 1] << 8));
            assertTrue(wav.length > 5000 && loud / (wav.length / 2) > 100, name + " " + wav.length + " " + loud);
        }
        usb.close();
        cd.close();
    }

    private static final int FILES_X = 140, FILES_Y = 96;

    /** Pictures and zips as other computers make them, and damaged ones. */
    @Test
    void opensFiles() throws Exception {
        final Medium usb = new Medium(dir.resolve("usb"), 20_000_000, n -> true);
        final var image = new java.awt.image.BufferedImage(150, 100, java.awt.image.BufferedImage.TYPE_INT_RGB);
        long sum = 0;
        for (int y = 0; y < 100; y++) for (int x = 0; x < 150; x++) {
            final int r = x * 255 / 149, g = y * 255 / 99, b = 128;
            image.setRGB(x, y, r << 16 | g << 8 | b);
            sum += r + g + b;
        }
        final int bright = (int) (sum / 45_000);
        for (String kind : List.of("png", "jpg", "bmp", "gif")) {
            final var out = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(image, kind, out);
            store(usb, "a." + kind, out.toByteArray());
            if (kind.equals("png")) store(usb, "short.png", java.util.Arrays.copyOf(out.toByteArray(), out.size() / 2));
        }
        final var writer = javax.imageio.ImageIO.getImageWritersByFormatName("jpg").next();
        final var how = writer.getDefaultWriteParam();
        how.setProgressiveMode(javax.imageio.ImageWriteParam.MODE_DEFAULT);
        final var progressive = new java.io.ByteArrayOutputStream();
        try (var out = javax.imageio.ImageIO.createImageOutputStream(progressive)) {
            writer.setOutput(out);
            writer.write(null, new javax.imageio.IIOImage(image, null, null), how);
        }
        store(usb, "p.jpg", progressive.toByteArray());
        final var zipped = new java.io.ByteArrayOutputStream();
        try (var zip = new java.util.zip.ZipOutputStream(zipped)) {
            for (String name : List.of("in/deep/text.txt", "../../out.txt")) {
                zip.putNextEntry(new java.util.zip.ZipEntry(name));
                zip.write("many words ".repeat(5000).getBytes());
                zip.closeEntry();
            }
        }
        store(usb, "b.zip", zipped.toByteArray());
        machine = new Machine(MachineSpec.factory(dir.resolve("disk.img")), ports);
        ports.usb = usb;
        machine.switchOn();
        await(() -> machine.terminal().text().contains("minestone:~#"), "prompt");
        run("cd /mnt/atrf/drives/usb; which zip unzip gunzip tar view open | wc -l", "6");
        for (String name : List.of("a.png", "a.jpg", "p.jpg", "a.bmp", "a.gif")) {
            // GIF has only a few colors, and JPEG rounds.
            run("view size " + name + " | awk '{ d = $5 - " + bright + "; print $1 $2 $3, (d * d < 10 ? \"right\" : \"wrong\" d) }'", "150x100, right");
        }
        run("view size short.png; echo r$?", "it is damaged");
        run("open b.zip | grep -c deep", "1");
        run("open none.txt", "there is no file called none.txt");
        run("echo xyzxyz > /root/a.mp3; towav /root/a.mp3; ls /root/a.wav", "no sound in it");
        run("mkdir /root/z; unzip b.zip /root/z; echo r$?", "r1");
        run("cat /root/z/in/deep/text.txt | wc -c; ls /root /", "55000");
        run("ls /root/out.txt /out.txt 2>&1 | grep -c 'No such'", "2");
        run("cd /root; zip c.zip z a 2>/dev/null; unzip c.zip d; cmp z/in/deep/text.txt d/z/in/deep/text.txt; echo same$?", "same0");
        run("cp c.zip /mnt/atrf/drives/usb/c.zip; echo r$?", "r0");
        try (Medium.Open file = usb.open("c.zip")) {
            final var bytes = java.nio.ByteBuffer.allocate((int) usb.size("c.zip"));
            while (bytes.hasRemaining() && file.read(bytes.position(), bytes) > 0) ;
            try (var zip = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(bytes.array()))) {
                assertEquals("z/in/deep/text.txt", zip.getNextEntry().getName());
                assertEquals(55_000, zip.readAllBytes().length);
            }
        }
        machine.close().get();
        usb.close();
    }

    /** A recording from a USB drive goes out through the radio card with the right pitch and length. */
    @Test
    void sendsSoundByRadio() throws Exception {
        final int rate = 44_100, seconds = 4;
        final var wave = java.nio.ByteBuffer.allocate(rate * seconds * 4);
        wave.order(java.nio.ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < rate * seconds; i++) {
            final short s = (short) (Math.sin(i * 2 * Math.PI * 440 / rate) * 20_000);
            wave.putShort(s).putShort(s);
        }
        final var out = new java.io.ByteArrayOutputStream();
        final var format = new javax.sound.sampled.AudioFormat(rate, 16, 2, true, false);
        javax.sound.sampled.AudioSystem.write(new javax.sound.sampled.AudioInputStream(new java.io.ByteArrayInputStream(wave.array()), format, rate * seconds),
                javax.sound.sampled.AudioFileFormat.Type.WAVE, out);
        final Medium usb = new Medium(dir.resolve("usb"), 20_000_000, n -> true);
        store(usb, "tone.wav", out.toByteArray());
        ports.usb = usb;
        ports.radio.fitted = ports.radio.cable = true;
        ports.radio.kind = "test";
        machine = new Machine(MachineSpec.factory(dir.resolve("disk.img")), ports);
        machine.switchOn();
        await(() -> machine.terminal().text().contains("minestone:~#"), "prompt");
        type("clear; play radio /mnt/atrf/drives/usb/tone.wav; echo done-$((1+1))");
        int loud = 0, turns = 0, gaps = 0, last = 0, quiet = 0; // The card still plays what it has when the program ends.
        boolean waiting = false;
        for (long tick = 0; tick < 1200 && !(quiet > 20 && machine.terminal().text().contains("done-2")); tick++) {
            machine.tick();
            Thread.sleep(50);
            final var burst = ports.radio.tick(tick, null, null);
            if (burst == null) {
                waiting = loud > 0;
                quiet++;
                continue;
            }
            if (waiting) gaps++;
            waiting = false;
            quiet = 0;
            loud++;
            for (short s : burst.sound()) {
                if (s > 0 != last > 0) turns++;
                last = s;
            }
        }
        System.out.println(loud + " ticks, " + turns + " turns, " + gaps + " gaps\n" + machine.terminal().text().strip());
        assertTrue(Math.abs(loud - seconds * 20) <= 3, "length");
        assertTrue(Math.abs(turns - 440 * 2 * seconds) < 60, "pitch");
        assertEquals(0, gaps);
        machine.close().get();
        usb.close();
    }

    /** The slowest processor feeds the best sound card without a gap, from a file that is larger than the memory. */
    @Test
    void playsRecordings() throws Exception {
        final int rate = 44_100, seconds = 100;
        final var wave = java.nio.ByteBuffer.allocate(44 + rate * seconds * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        wave.put("RIFF".getBytes()).putInt(36 + rate * seconds * 4).put("WAVEfmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 2)
                .putInt(rate).putInt(rate * 4).putShort((short) 4).putShort((short) 16).put("data".getBytes()).putInt(rate * seconds * 4);
        for (int i = 0; i < rate * seconds; i++) {
            final short s = (short) (Math.sin(i * 2 * Math.PI * 1000 / rate) * 20_000);
            wave.putShort(s).putShort(s);
        }
        final Medium usb = new Medium(dir.resolve("usb"), 40_000_000, n -> true);
        store(usb, "tone.wav", wave.array());
        ports.usb = usb;
        ports.keyboard = true;
        final MachineSpec factory = MachineSpec.factory(dir.resolve("recordings.img"));
        for (Part card : List.of(Part.CREEPTIVE_NOTEBLASTER_32, Part.CREEPTIVE_NOTEBLASTER)) {
            machine = new Machine(new MachineSpec(factory.model(), factory.chassis(), factory.power(), Part.INBLOCK_I486SX_25, List.of(Part.KINGSTONE_16), factory.disks(), factory.video(),
                    List.of(card)), ports);
            machine.switchOn();
            await(() -> machine.terminal().text().contains("minestone:~#"), "prompt");
            type("clear; play /drives/usb/tone.wav");
            int waited = 0, size = 0;
            byte[] packed = null;
            for (; packed == null && waited < 200; waited++) {
                machine.tick();
                packed = machine.sound();
                Thread.sleep(50);
            }
            final SoundCard.Unpacker unpacker = new SoundCard.Unpacker();
            final int ticks = 160;
            final short[] all = new short[ticks * SoundCard.FINE_TICK];
            for (int t = 0; t < ticks; t++) {
                machine.tick();
                packed = machine.sound();
                assertTrue(packed != null, "a gap at " + t);
                size = Math.max(size, packed.length);
                System.arraycopy(unpacker.unpack(packed), 0, all, t * SoundCard.FINE_TICK, SoundCard.FINE_TICK);
                Thread.sleep(50);
            }
            final double clean = SoundCardTest.clean(all, SoundCard.FINE_TICK * 4, all.length, 1000, rate);
            type("\003");
            run("clear; head -1 /proc/stat; uptime", "load");
            System.out.println(card + " began after " + waited + " ticks, " + size + " bytes in a tick, " + clean + " dB\n" + machine.terminal().text().strip());
            assertEquals(card == Part.CREEPTIVE_NOTEBLASTER_32 ? 2204 : 1102, size);
            assertTrue(clean > 30, "there are gaps in it: " + clean);
            machine.close().get();
        }
        usb.close();
    }

    private static byte[] read(Medium medium, String name) throws java.io.IOException {
        try (Medium.Open file = medium.open(name)) {
            final var to = java.nio.ByteBuffer.allocate(10_000_000);
            while (file.read(to.position(), to) > 0) ;
            return java.util.Arrays.copyOf(to.array(), to.position());
        }
    }

    private static void store(Medium medium, String name, byte[] bytes) throws java.io.IOException {
        try (Medium.Open file = medium.create(name)) {
            final var from = java.nio.ByteBuffer.wrap(bytes);
            while (from.hasRemaining()) file.write(from.position(), from);
        }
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
        await(condition, what, 1600);
    }

    private void await(BooleanSupplier condition, String what, int ticks) throws Exception {
        for (int i = 0; i < ticks; i++) {
            if (condition.getAsBoolean()) return;
            if (i > 20 && machine.power() == Machine.Power.OFF) break;
            machine.tick();
            Thread.sleep(50);
        }
        throw new AssertionError("Gave up waiting for " + what + ". Screen:\n" + machine.terminal().text());
    }
}
