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

        machine = new Machine(new MachineSpec(model, null, factory.ram(), factory.disks(), factory.video()), ports);
        machine.switchOn();
        ticks(40);
        assertTrue(machine.isOn() && machine.terminal().text().isBlank(), "nothing happens without a processor");
        cut();

        machine.fit(new MachineSpec(model, factory.cpu(), List.of(), factory.disks(), factory.video()));
        machine.switchOn();
        ticks(40);
        assertTrue(machine.terminal().text().isBlank() && machine.terminal().takeBells() > 0, "it only beeps without memory");
        cut();

        machine.fit(new MachineSpec(model, factory.cpu(), factory.ram(), List.of(blank), factory.video()));
        machine.switchOn();
        await(() -> machine.terminal().text().contains("No system found"), "blank disk");
        cut();

        // The smallest amount of memory, the fastest processor and both disks.
        machine.fit(new MachineSpec(model, Part.OCS_SHARD_DX4_100, List.of(Part.KINGSTONE_16), List.of(blank, system), Part.OCS_FLINT_MGA));
        machine.switchOn();
        await(() -> machine.terminal().text().contains("minestone:~#"), "start from the second disk with 16 MB");
        run("hardware", "Shard DX4 100 MHz");
        run("free -m", "Mem:");
        run("disk list", "Cavern 80 MB  blank");
        run("disk format --yes && echo hello > /disk2/note && cat /disk2/note", "hello");
        run("echo mine > /root/mine; disk install --yes", "can now start this computer");
        type("poweroff");
        await(() -> !machine.isOn(), "poweroff");

        machine.fit(new MachineSpec(model, Part.INBLOCK_I486DX2_66, List.of(Part.MINECRON_64, Part.MINECRON_64, Part.MINECRON_64), List.of(blank), Part.OCS_BASALT_VGA));
        machine.switchOn();
        await(() -> machine.terminal().text().contains("minestone:~#"), "start from the new disk");
        run("cat /root/mine; df -m / | tail -1", "mine");
        run("grep MemTotal /proc/meminfo; cat /mnt/atrf/hardware/memory", "128 MB: 3 x Minecron");
        machine.close().get();
    }

    @Test
    void laptopStarts() throws Exception {
        machine = new Machine(MachineSpec.laptop(dir.resolve("laptop.img")), ports);
        ports.keyboard = ports.mouse = true;
        ports.battery = "Toshibamboo PA24 40 min, 80 %";
        machine.switchOn();
        await(() -> machine.terminal().text().contains("PA24"), "battery in the BIOS");
        assertTrue(machine.terminal().text().contains("i486SL 25 MHz") && machine.terminal().text().contains("Toshibamboo BIOS"));
        await(() -> machine.terminal().text().contains("minestone:~#"), "boot");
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
        for (int i = 0; i < 4000; i++) {
            if (condition.getAsBoolean()) return;
            if (i > 20 && machine.power() == Machine.Power.OFF) break;
            machine.tick();
            Thread.sleep(50);
        }
        throw new AssertionError("Gave up waiting for " + what + ". Screen:\n" + machine.terminal().text());
    }
}
