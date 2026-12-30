package kompsos.atrf.vm;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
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
        machine = new Machine(MachineSpec.DELLSLATE_433, dir.resolve("disk.img"), ports);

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
        for (int i = 0; i < 1200; i++) {
            if (condition.getAsBoolean()) return;
            if (i > 20 && machine.power() == Machine.Power.OFF) break;
            machine.tick();
            Thread.sleep(50);
        }
        throw new AssertionError("Gave up waiting for " + what + ". Screen:\n" + machine.terminal().text());
    }
}
