package kompsos.atrf.selftest;

import kompsos.atrf.AtRf;
import kompsos.atrf.block.ComputerBlock;
import kompsos.atrf.block.ComputerBlockEntity;
import kompsos.atrf.client.ComputerScreen;
import kompsos.atrf.dev.TestBench;
import kompsos.atrf.dev.TestWorldClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.function.BooleanSupplier;

/** Plays through the test bench the way a player does, checks every result, takes pictures and quits. */
@Mod(value = "atrf_selftest", dist = Dist.CLIENT)
public final class SelfTest {
    private record Step(String name, Runnable action, BooleanSupplier done, int timeout) {}

    private static final Queue<Step> STEPS = new ArrayDeque<>();
    private static final List<String> RESULTS = new ArrayList<>();
    private static final Minecraft GAME = Minecraft.getInstance();
    private static Step current;
    private static int ticks;
    private static String marker = "";
    private static int commands;

    public SelfTest() {
        GAME.options.pauseOnLostFocus = false;
        plan();
        NeoForge.EVENT_BUS.addListener(SelfTest::tick);
    }

    private static void plan() {
        step("world is ready", () -> {}, () -> GAME.level != null && GAME.screen == null && GAME.player != null && computer() != null
                && GAME.level.getBlockState(TestBench.LEVER_PORT).is(AtRf.SERIAL_PORT), 2400);
        pause(40);
        picture("01-bench-off");
        step("take the cable", () -> GAME.player.getInventory().selected = 1, () -> GAME.player.getMainHandItem().is(AtRf.SERIAL_CABLE), 20);
        step("plug lamp port", () -> click(TestBench.LAMP_PORT, Direction.WEST), null, 5);
        step("into com1", () -> click(TestBench.COMPUTER, Direction.UP), () -> TestBench.LAMP_PORT.equals(computer().cable(0)), 40);
        step("plug lever port", () -> click(TestBench.LEVER_PORT, Direction.EAST), null, 5);
        step("into com2", () -> click(TestBench.COMPUTER, Direction.UP), () -> TestBench.LEVER_PORT.equals(computer().cable(1)), 40);
        pause(20);
        view(3.2, -58.4, 3.2, 135, 30);
        picture("02-cables");
        view(0.5, -60, -2.2, 0, 12);
        step("empty hand", () -> GAME.player.getInventory().selected = 8, null, 5);
        step("press the power button", () -> click(TestBench.COMPUTER, new Vec3(2.5 / 16, 1.9 / 16, 4.5 / 16), Direction.NORTH), () -> computer().lit, 40);
        step("BIOS screen", () -> {}, () -> text().contains("Serial ports  4 found, 2 in use"), 400);
        picture("03-bios");
        step("open the screen", () -> click(TestBench.COMPUTER, new Vec3(0.5, 0.65, 5.4 / 16), Direction.NORTH), () -> GAME.screen instanceof ComputerScreen, 40);
        step("Linux starts", () -> {}, () -> text().contains("NET: Registered"), 1200);
        picture("04-boot");
        step("prompt", () -> {}, () -> text().contains("minestone:~#"), 1200);
        picture("05-prompt");
        command("minestone-help");
        picture("06-help");
        command("driver install lamp && driver attach lamp com1 && lamp on");
        step("lamp is lit", () -> {}, () -> GAME.level.getBlockState(TestBench.LAMP).getValue(RedstoneLampBlock.LIT), 60);
        command("driver install lever && driver attach lever com2; lever");
        step("lever reads 0", () -> {}, () -> text().contains("\n0\n"), 40);
        picture("07-drivers");
        step("leave the screen", () -> GAME.screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0), () -> GAME.screen == null, 20);
        pause(10);
        picture("08-lamp-on");
        view(0.5, -60, -0.75, 0, 45);
        picture("09-close-up");
        view(0.5, -60, -2.2, 0, 12);
        step("pull the lever", () -> click(TestBench.LEVER, Direction.NORTH), () -> GAME.level.getBlockState(TestBench.LEVER).getValue(LeverBlock.POWERED), 40);
        command("clear; lever; lamp off");
        step("lever reads 15", () -> {}, () -> text().contains("15\n"), 40);
        step("lamp is dark", () -> {}, () -> !GAME.level.getBlockState(TestBench.LAMP).getValue(RedstoneLampBlock.LIT), 60);
        command("echo remember-me > /root/note");
        step("leave the world with the computer on", () -> {
            GAME.level.disconnect();
            GAME.disconnect(new TitleScreen());
            TestWorldClient.reopen();
        }, null, 5);
        step("world opens again", () -> {}, () -> GAME.level != null && GAME.screen == null && GAME.player != null && computer() != null, 1200);
        step("cables are still in", () -> {}, () -> TestBench.LAMP_PORT.equals(computer().cable(0)) && TestBench.LEVER_PORT.equals(computer().cable(1)), 40);
        step("computer starts again by itself", () -> {}, () -> text().contains("minestone:~#"), 1200);
        command("clear; cat note; lamp on");
        step("file and drivers are still there", () -> {}, () -> text().contains("remember-me")
                && GAME.level.getBlockState(TestBench.LAMP).getValue(RedstoneLampBlock.LIT), 60);
        picture("10-in-world-text");
        step("shut down", () -> type("poweroff\r"), () -> !computer().lit, 600);
        pause(3);
        picture("11-tube-off");
        step("lamp goes dark with it", () -> {}, () -> !GAME.level.getBlockState(TestBench.LAMP).getValue(RedstoneLampBlock.LIT), 60);
        step("break the computer", () -> GAME.getSingleplayerServer().execute(() ->
                GAME.getSingleplayerServer().overworld().destroyBlock(TestBench.COMPUTER, true)), () -> dropped(AtRf.SERIAL_CABLE.get()) == 2, 60);
        step("its disk is kept", () -> {}, () -> GAME.level.getEntitiesOfClass(ItemEntity.class, new AABB(TestBench.COMPUTER).inflate(6))
                .stream().anyMatch(e -> e.getItem().is(AtRf.COMPUTER_ITEM) && e.getItem().has(AtRf.DISK)), 60);
        picture("12-picked-up");
    }

    private static void tick(ClientTickEvent.Post event) {
        if (current == null) {
            current = STEPS.poll();
            ticks = 0;
            if (current == null) {
                finish(true);
                return;
            }
            try {
                current.action.run();
            } catch (RuntimeException e) {
                fail(e.toString());
            }
            return;
        }
        ticks++;
        final boolean done = current.done == null ? ticks >= current.timeout : current.done.getAsBoolean();
        if (done) {
            if (current.done != null) RESULTS.add("PASS  " + current.name + "  (" + ticks + " ticks)");
            current = null;
        } else if (ticks > current.timeout) fail("gave up waiting");
    }

    private static void fail(String why) {
        RESULTS.add("FAIL  " + current.name + ": " + why + (GAME.level != null && computer() != null ? "\nScreen:\n" + text() : ""));
        Screenshot.grab(GAME.gameDirectory, "failed.png", GAME.getMainRenderTarget(), message -> {});
        STEPS.clear();
        finish(false);
    }

    private static void finish(boolean passed) {
        RESULTS.add(passed ? "ALL PASSED" : "FAILED");
        try {
            Files.write(GAME.gameDirectory.toPath().resolve("result.txt"), RESULTS);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        current = new Step("quit", () -> {}, () -> false, Integer.MAX_VALUE);
        GAME.stop();
    }

    private static void step(String name, Runnable action, BooleanSupplier done, int timeout) {
        STEPS.add(new Step(name, action, done, timeout));
    }

    private static void pause(int ticks) {
        step("pause", () -> {}, null, ticks);
    }

    private static void picture(String name) {
        step("picture " + name, () -> Screenshot.grab(GAME.gameDirectory, name + ".png", GAME.getMainRenderTarget(), message -> {}), null, 2);
    }

    private static void view(double x, double y, double z, float yaw, float pitch) {
        step("look", () -> {
            GAME.player.getAbilities().flying = true;
            GAME.player.moveTo(x, y, z, yaw, pitch);
        }, null, 12);
    }

    /** Runs a shell command and waits until it has finished. */
    private static void command(String line) {
        step(line, () -> {
            final int check = ++commands;
            marker = "=" + (1000 + check) + "=";
            type(line + "; echo =$((1000+" + check + "))=\r");
        }, () -> text().contains(marker), 400);
    }

    /** Types through the open screen when there is one, so the keyboard handling is tested too. */
    private static void type(String keys) {
        final ComputerScreen screen = GAME.screen instanceof ComputerScreen open ? open : new ComputerScreen(computer());
        for (char c : keys.toCharArray()) {
            if (c == '\r') screen.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
            else screen.charTyped(c, 0);
        }
    }

    private static void click(BlockPos pos, Direction side) {
        click(pos, new Vec3(0.5, 0.5, 0.5), side);
    }

    private static void click(BlockPos pos, Vec3 inside, Direction side) {
        GAME.gameMode.useItemOn(GAME.player, InteractionHand.MAIN_HAND, new BlockHitResult(inside.add(Vec3.atLowerCornerOf(pos)), side, pos, false));
    }

    private static int dropped(Item item) {
        return GAME.level.getEntitiesOfClass(ItemEntity.class, new AABB(TestBench.COMPUTER).inflate(6))
                .stream().map(ItemEntity::getItem).filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum();
    }

    private static ComputerBlockEntity computer() {
        return GAME.level.getBlockEntity(TestBench.COMPUTER) instanceof ComputerBlockEntity computer
                && computer.getBlockState().hasProperty(ComputerBlock.ON) ? computer : null;
    }

    private static String text() {
        return computer().screen.text();
    }
}
