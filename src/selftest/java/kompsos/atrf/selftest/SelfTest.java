package kompsos.atrf.selftest;

import kompsos.atrf.AtRf;
import kompsos.atrf.Brand;
import kompsos.atrf.BrandShelf;
import kompsos.atrf.net.KeysPayload;
import net.neoforged.neoforge.network.PacketDistributor;
import kompsos.atrf.block.Spot;
import kompsos.atrf.block.SharedBlockEntity;
import kompsos.atrf.block.AnalyzerBlockEntity;
import kompsos.atrf.block.AntennaBlockEntity;
import kompsos.atrf.block.CableItem;
import kompsos.atrf.block.CableRoute;
import kompsos.atrf.block.CabledBlockEntity;
import kompsos.atrf.block.Chassis;
import kompsos.atrf.block.ComputerBlockEntity;
import kompsos.atrf.block.DeskBlock;
import kompsos.atrf.block.DeskBlockEntity;
import kompsos.atrf.block.JackBlockEntity;
import kompsos.atrf.block.HeldLaptop;
import kompsos.atrf.block.LaptopBlock;
import kompsos.atrf.block.LaptopBlockEntity;
import kompsos.atrf.block.LaptopKind;
import kompsos.atrf.block.Piece;
import kompsos.atrf.block.SerialPortBlock;
import kompsos.atrf.block.Slot;
import kompsos.atrf.client.AnalyzerScreen;
import kompsos.atrf.client.ComputerScreen;
import kompsos.atrf.client.ComputerSound;
import kompsos.atrf.client.DeskScreen;
import kompsos.atrf.client.HeldScreen;
import kompsos.atrf.client.KeyboardScreen;
import kompsos.atrf.client.PageScreen;
import kompsos.atrf.dev.TestBench;
import kompsos.atrf.dev.TestWorldClient;
import kompsos.atrf.vm.Part;
import kompsos.atrf.radio.Air;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import kompsos.atrf.block.Gear;
import kompsos.atrf.block.GearBlock;
import kompsos.atrf.block.GearBlockEntity;
import kompsos.atrf.block.MicrophoneBlockEntity;
import kompsos.atrf.block.PhotoFaxBlockEntity;
import kompsos.atrf.block.PrinterBlockEntity;
import kompsos.atrf.block.RadioBlockEntity;
import kompsos.atrf.block.TeletypeBlockEntity;
import kompsos.atrf.block.TelevisionBlockEntity;
import kompsos.atrf.block.TransmitterBlockEntity;
import kompsos.atrf.block.VideoCameraBlockEntity;
import kompsos.atrf.net.GearPayload;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import com.mojang.blaze3d.platform.NativeImage;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import java.util.Queue;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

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
    private static boolean planned;
    /** The computer whose screen the checks read. */
    private static BlockPos subject = TestBench.COMPUTER;
    private static volatile String recipes;

    public SelfTest() {
        GAME.options.pauseOnLostFocus = false;
        NeoForge.EVENT_BUS.addListener(SelfTest::tick);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.RenderFrameEvent.Post event) -> film());
    }

    private static final BlockPos DOOR = new BlockPos(1, -60, 3), PISTON = new BlockPos(-1, -60, 3), STONE = new BlockPos(-4, -60, 3), SENSOR = new BlockPos(4, -60, 3);
    private static final Vec3 BUTTON = new Vec3(2.5, 1.9, 4), CASE_FRONT = new Vec3(10.5, 1, 4), CASE_TOP = new Vec3(8, 4, 10),
            LOW_SCREEN = new Vec3(8, 6.5, 5.5), HIGH_SCREEN = new Vec3(8, 10.5, 5.5), KEYBOARD = new Vec3(9, 1.4, 2), MOUSE = new Vec3(2, 1.1, 2);

    private static void plan() {
        if (System.getenv("ATRF_PLAYER") != null) {
            together("One".equals(System.getenv("ATRF_PLAYER")));
            return;
        }
        step("world is ready", () -> {}, () -> GAME.level != null && GAME.screen == null && GAME.player != null && computer() != null
                && GAME.level.getBlockState(TestBench.LEVER_PORT).is(AtRf.SERIAL_PORT), 2400);
        step("every recipe works", () -> server(SelfTest::checkRecipes), () -> "ok".equals(recipes), 60);
        if ("ponder".equals(System.getenv("ATRF_ONLY"))) { // Every animated explanation, from the start to the end.
            step("every scene can be built", PonderCheck::compile, () -> PonderCheck.scenes() > 0, 20);
            step("every scene plays", () -> {}, PonderCheck::played, 40000);
            step("no scene is left open", () -> GAME.setScreen(null), () -> GAME.screen == null, 20);
            step("every text is in the language file", () -> missing = PonderCheck.texts(), () -> missing == null, 20);
            return;
        }
        if ("keep".equals(System.getenv("ATRF_ONLY"))) { // A world of an older version keeps everything that was placed in it.
            step("write down what is there", () -> server(level -> writeDown(level, "exhibition.txt")), null, 40);
            view(0.5, -60, -2.2, 0, 12);
            emptyHand();
            step("press the power button", () -> use(TestBench.COMPUTER, BUTTON), () -> computer().lit, 40);
            prompt("prompt", () -> {}, "minestone:~#", 1600);
            command("clear; cat /root/kept.txt");
            step("the file is still there", () -> {}, () -> text().contains("kept from before"), 20);
            picture("k0-bench");
            view(30, -60, 26, 0, 20);
            picture("k1");
            view(42, -60, 26, 0, 20);
            picture("k2");
            view(54, -60, 26, 0, 20);
            picture("k3");
            return;
        }
        if ("quick".equals(System.getenv("ATRF_ONLY"))) { // Whether it starts at all: the creative tab, and a computer up to its prompt.
            shelves();
            view(0.5, -60, -2.2, 0, 12);
            emptyHand();
            step("press the power button", () -> use(TestBench.COMPUTER, BUTTON), () -> computer().lit, 40);
            prompt("prompt", () -> {}, "minestone:~#", 1600);
            // What came with 0.14.0 is drawn once, and its screens are opened once.
            step("paper and power", () -> server(level -> {
                if (level.getBlockEntity(TestBench.PRINTER) instanceof GearBlockEntity printer) {
                    final CompoundTag tag = printer.saveWithoutMetadata(level.registryAccess());
                    tag.putInt("paper", 20);
                    printer.loadWithComponents(tag, level.registryAccess());
                }
                if (level.getBlockEntity(TestBench.ANALYZER) instanceof AnalyzerBlockEntity analyzer) {
                    final CompoundTag tag = new CompoundTag();
                    tag.putString("do", "power");
                    analyzer.act(null, tag);
                }
            }), null, 5);
            command("driver available | print -");
            step("the page is done", () -> {}, () -> GAME.level.getBlockEntity(TestBench.PRINTER) instanceof PrinterBlockEntity printer && printer.pages() == 1, 400);
            picture("q-running");
            step("read the page", () -> GAME.setScreen(new PageScreen(((PrinterBlockEntity) GAME.level.getBlockEntity(TestBench.PRINTER)).last().get(AtRf.PAGE))), null, 5);
            picture("q-page");
            view(-1.5, -60, -2.8, 180, 10);
            step("the analyzer", () -> GAME.setScreen(null), () -> GAME.level.getBlockEntity(TestBench.ANALYZER) instanceof AnalyzerBlockEntity analyzer && analyzer.scopes > 3, 100);
            picture("q-analyzer");
            step("its screen", () -> GAME.setScreen(new AnalyzerScreen((AnalyzerBlockEntity) GAME.level.getBlockEntity(TestBench.ANALYZER))), null, 40);
            picture("q-analyzer-screen");
            step("away", () -> GAME.setScreen(null), null, 2);
            return;
        }
        if ("before".equals(System.getenv("ATRF_ONLY"))) { // In an older version: a world for the next check.
            start();
            command("clear; echo kept > /root/diary; cat /etc/issue");
            picture("u0-before");
            step("switch it off", () -> use(TestBench.COMPUTER, BUTTON), () -> !is(TestBench.COMPUTER, DeskBlock.ON), 600);
            return;
        }
        if ("upgrade".equals(System.getenv("ATRF_ONLY"))) { // That world, copied into run-selftest/saves under the name of this version.
            upgrade();
            return;
        }
        if ("held".equals(System.getenv("ATRF_ONLY"))) {
            held();
            return;
        }
        if ("hands".equals(System.getenv("ATRF_ONLY"))) { // How every item looks in the hand, for the player and for others.
            final var ids = net.minecraft.core.registries.BuiltInRegistries.ITEM.keySet().stream().filter(id -> id.getNamespace().equals(AtRf.ID)).sorted().toList();
            step("a wall of frames, and everything on the ground", () -> server(level -> {
                for (int i = 0; i < ids.size(); i++) {
                    final ItemStack stack = new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(ids.get(i)));
                    final BlockPos at = new BlockPos(-20 - i / 6, -60 + i % 6, -20);
                    level.setBlockAndUpdate(at, net.minecraft.world.level.block.Blocks.STONE_BRICKS.defaultBlockState());
                    final var frame = new net.minecraft.world.entity.decoration.ItemFrame(level, at.south(), net.minecraft.core.Direction.SOUTH);
                    frame.setItem(stack);
                    level.addFreshEntity(frame);
                    final var item = new net.minecraft.world.entity.item.ItemEntity(level, -20.5 - i / 6 * 0.9, -60, -17.5 + i % 6 * 0.9, stack.copy(), 0, 0, 0);
                    item.setNeverPickUp();
                    level.addFreshEntity(item);
                }
            }), null, 40);
            emptyHand();
            for (int i = 0; i < 4; i++) {
                view(-22.5 - i * 6.5, -58.6, -15, 180, 0);
                picture("frames-" + i);
                view(-22.5 - i * 6.5, -58.5, -12, 180, 42);
                picture("ground-" + i);
            }
            view(-8, -60, -8, 135, 8);
            for (var id : ids) {
                hold(new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(id)));
                pause(9);
                picture("hand-" + id.getPath());
                step("look at it from the front", () -> GAME.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT), null, 2);
                picture("other-" + id.getPath());
                step("look ahead again", () -> GAME.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON), null, 1);
            }
            return;
        }
        if ("sticks".equals(System.getenv("ATRF_ONLY"))) {
            sticks();
            return;
        }
        if ("laptop".equals(System.getenv("ATRF_ONLY"))) { // To try just this part while working on it.
            aimedMonitors();
            laptop();
            return;
        }
        if ("custom".equals(System.getenv("ATRF_ONLY"))) {
            custom();
            return;
        }
        if ("desktop".equals(System.getenv("ATRF_ONLY"))) {
            desktop();
            return;
        }
        if ("server".equals(System.getenv("ATRF_ONLY"))) {
            servers();
            return;
        }
        if ("work".equals(System.getenv("ATRF_ONLY"))) {
            shelves();
            workshop();
            aimedMonitors();
            laptop();
            return;
        }
        if ("tips".equals(System.getenv("ATRF_ONLY"))) {
            tips();
            return;
        }
        if ("trays".equals(System.getenv("ATRF_ONLY"))) {
            trays();
            return;
        }
        if ("film".equals(System.getenv("ATRF_ONLY"))) {
            films();
            typing();
            return;
        }
        if ("fold".equals(System.getenv("ATRF_ONLY"))) {
            folding();
            return;
        }
        if ("typing".equals(System.getenv("ATRF_ONLY"))) {
            typing();
            return;
        }
        if ("late".equals(System.getenv("ATRF_ONLY"))) { // What comes after the laptop, in the order of the whole test.
            aimedMonitors();
            laptop();
            step("back to the bench", () -> subject = TestBench.COMPUTER, null, 1);
            view(0.5, -60, -2.2, 0, 12);
            desktop();
            network();
            return;
        }
        if ("radio".equals(System.getenv("ATRF_ONLY"))) {
            radio();
            return;
        }
        if ("microphone".equals(System.getenv("ATRF_ONLY"))) {
            microphone();
            return;
        }
        if ("laptopdisc".equals(System.getenv("ATRF_ONLY"))) {
            laptopDisc();
            return;
        }
        if ("discs".equals(System.getenv("ATRF_ONLY"))) {
            discs();
            return;
        }
        if ("gear".equals(System.getenv("ATRF_ONLY"))) {
            gears();
            return;
        }
        if ("screws".equals(System.getenv("ATRF_ONLY"))) { // How both hands move at a tower.
            step("go to the empty case", () -> subject = TestBench.CUSTOM, null, 1);
            view(-3.6, -59.9, 2.6, 144, 38);
            hold(new ItemStack(AtRf.SCREWDRIVER.get()));
            for (int i = 0; i < 2; i++) {
                final int screw = i;
                film("screw-" + i, () -> flat(TestBench.CUSTOM, Chassis.screwInCase(screw)), 22);
                step("it is out", () -> {}, () -> computer().screwOut(screw), 20);
            }
            return;
        }
        if ("shared".equals(System.getenv("ATRF_ONLY"))) {
            shared();
            return;
        }
        if ("boxes".equals(System.getenv("ATRF_ONLY"))) {
            alone();
            return;
        }
        if ("seen".equals(System.getenv("ATRF_ONLY"))) {
            seen();
            return;
        }
        if ("sets".equals(System.getenv("ATRF_ONLY"))) {
            sets();
            return;
        }
        if ("displays".equals(System.getenv("ATRF_ONLY"))) {
            displays();
            return;
        }
        if ("mixed".equals(System.getenv("ATRF_ONLY"))) {
            mixed();
            return;
        }
        if ("antennas".equals(System.getenv("ATRF_ONLY"))) {
            antennas();
            return;
        }
        if ("parts".equals(System.getenv("ATRF_ONLY"))) {
            parts();
            return;
        }
        if ("sdr".equals(System.getenv("ATRF_ONLY"))) {
            receiver();
            return;
        }
        if ("video".equals(System.getenv("ATRF_ONLY"))) {
            video();
            return;
        }
        if ("tones".equals(System.getenv("ATRF_ONLY"))) {
            tones();
            return;
        }
        if ("radiocard".equals(System.getenv("ATRF_ONLY"))) {
            radioCards();
            return;
        }
        if ("shelves".equals(System.getenv("ATRF_ONLY"))) {
            shelves();
            return;
        }
        if ("cables".equals(System.getenv("ATRF_ONLY"))) { // Only how they look and where they go. Nothing is started.
            plugSerial("lamp", TestBench.LAMP_PORT, 0);
            plugSerial("lever", TestBench.LEVER_PORT, 1);
            view(3.2, -58.4, 3.2, 135, 30);
            picture("02-cables");
            step("look at the separate pieces", () -> subject = TestBench.SPREAD_CASE, null, 1);
            view(1.4, -59.6, -3.2, -90, 22);
            plugSeparate();
            emptyHand();
            view(3.2, -57.9, 0.6, -140, 35);
            picture("22-separate-cables");
            view(6.6, -58, -5.6, 40, 30);
            picture("22b-separate-back");
            pulling();
            networkCables();
            clearWays();
            step("fly through everything", () -> server(level -> level.players().getFirst().setGameMode(net.minecraft.world.level.GameType.SPECTATOR)), () -> GAME.player.isSpectator(), 40);
            close("d0-back", 0.75, -58.3, 1.8, 0.45, -58.85, 0.9);
            close("d1-hub", 1.7, -58.5, 1.3, 1.4, -59, 0.6);
            close("d2-port", 1.4, -58.3, 1.4, 2, -58.6, 0.5);
            close("d3-server", 5.9, -58.8, 2.7, 5.5, -59.4, 1.9);
            close("d4-antenna", 1.9, -58.2, -4.6, 1.4, -58.9, -4.5);
            close("d5-radio", 4.2, -57.9, -10.8, 4.6, -58.7, -9.5);
            step("a wall behind the computers", () -> server(level -> {
                for (BlockPos pos : new BlockPos[]{TestBench.COMPUTER, TestBench.SPREAD_CASE, TestBench.HUB}) level.setBlockAndUpdate(pos.relative(level.getBlockState(pos).getValue(DeskBlock.FACING).getOpposite()), net.minecraft.world.level.block.Blocks.GLASS.defaultBlockState());
            }), null, 30);
            clearWays();
            close("d6-wall", 0.9, -57.9, 2.3, 0.6, -58.9, 0.9);
            close("d7-wall-side", -0.8, -58.2, 0.6, 0.3, -58.8, 0.95);
            return;
        }
        if ("network".equals(System.getenv("ATRF_ONLY"))) {
            network();
            return;
        }
        if ("old".equals(System.getenv("ATRF_ONLY"))) { // A world of an older version, copied into run-selftest/saves.
            step("the monitor still looks straight ahead", () -> {}, () -> !computer().has(Piece.MONITOR) || ((DeskBlockEntity) computer()).turn() == 0, 40);
            step("the case still has its parts", () -> {}, () -> !computer().part(Slot.CPU).isEmpty() && !computer().part(Slot.POWER).isEmpty(), 40);
            step("start it if it is off", () -> {
                if (!is(TestBench.COMPUTER, DeskBlock.ON)) use(TestBench.COMPUTER, BUTTON);
            }, () -> is(TestBench.COMPUTER, DeskBlock.ON), 100);
            prompt("it starts", () -> {}, "minestone:~#", 1600);
            command("clear; hardware; ls -la; driver list");
            pause(10);
            picture("90-old-world");
            view(0.5, -57, -4.6, 0, 40);
            picture("91-old-world");
            view(0.5, -57, 0, 180, 30);
            picture("92-old-world");
            return;
        }
        shelves();
        pause(40);
        picture("01-bench-off");
        view(0.5, -58.6, -4.6, 0, 20);
        picture("01b-overview");

        plugSerial("lamp", TestBench.LAMP_PORT, 0);
        plugSerial("lever", TestBench.LEVER_PORT, 1);
        pause(20);
        view(3.2, -58.4, 3.2, 135, 30);
        picture("02-cables");
        view(0.5, -60, -2.2, 0, 12);

        emptyHand();
        step("click the monitor while it is off", () -> use(TestBench.COMPUTER, HIGH_SCREEN), null, 5);
        step("no screen opens", () -> {}, () -> GAME.screen == null, 2);
        step("press the power button", () -> use(TestBench.COMPUTER, BUTTON), () -> computer().lit, 40);
        step("BIOS screen", () -> {}, () -> text().contains("Serial ports  4 found, 2 in use"), 400);
        picture("03-bios");
        step("click the monitor to use it in the world", () -> use(TestBench.COMPUTER, HIGH_SCREEN), () -> GAME.screen instanceof DeskScreen, 40);
        step("Linux starts", () -> {}, () -> text().contains("NET: Registered"), 1200);
        picture("04-boot");
        prompt("prompt", () -> {}, "minestone:~#", 1200);
        command("minestone-help");
        picture("05-in-world");
        leave();
        pause(5);
        picture("06-stepped-away");
        step("click the keyboard to use it", () -> use(TestBench.COMPUTER, KEYBOARD), () -> GAME.screen instanceof DeskScreen, 40);
        command("clear; driver install lamp && driver attach lamp com1 && lamp on");
        step("lamp is lit", () -> {}, () -> is(TestBench.LAMP, RedstoneLampBlock.LIT), 60);
        command("driver install lever && driver attach lever com2; lever");
        step("lever reads 0", () -> {}, () -> text().contains("\n0\n"), 40);
        leave();
        sneak(true);
        step("sneak and click for the full screen", () -> use(TestBench.COMPUTER, HIGH_SCREEN), () -> GAME.screen instanceof ComputerScreen, 40);
        pause(5);
        picture("07-full-screen");
        leave();
        sneak(true);
        hold(new ItemStack(AtRf.SCREWDRIVER.get()));
        step("the same with something in hand", () -> use(TestBench.COMPUTER, CASE_FRONT), () -> GAME.screen instanceof ComputerScreen, 40);
        leave();
        sneak(false);
        emptyHand();
        pause(10);
        picture("08-lamp-on");
        view(0.5, -60, -0.75, 0, 45);
        picture("09-close-up");
        view(0.5, -60, -2.2, 0, 12);
        step("pull the lever", () -> click(TestBench.LEVER, Direction.NORTH), () -> is(TestBench.LEVER, LeverBlock.POWERED), 40);
        command("clear; lever; lamp off");
        step("lever reads 15", () -> {}, () -> text().contains("15\n"), 40);
        step("lamp is dark", () -> {}, () -> !is(TestBench.LAMP, RedstoneLampBlock.LIT), 60);

        // The other drivers.
        step("build a door, piston, button and sensor", () -> server(level -> {
            level.removeBlock(TestBench.PRINTER, false); // It has com4.
            final BlockState door = Blocks.IRON_DOOR.defaultBlockState();
            level.setBlock(DOOR, door, Block.UPDATE_CLIENTS);
            level.setBlock(DOOR.above(), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), Block.UPDATE_ALL);
            level.setBlock(PISTON, Blocks.PISTON.defaultBlockState().setValue(PistonBaseBlock.FACING, Direction.UP), Block.UPDATE_ALL);
            level.setBlock(STONE, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
            level.setBlock(STONE.north(), Blocks.OAK_BUTTON.defaultBlockState().setValue(ButtonBlock.FACE, net.minecraft.world.level.block.state.properties.AttachFace.WALL)
                    .setValue(ButtonBlock.FACING, Direction.NORTH), Block.UPDATE_ALL);
            level.setBlock(SENSOR, Blocks.DAYLIGHT_DETECTOR.defaultBlockState(), Block.UPDATE_ALL);
            for (BlockPos at : List.of(DOOR, SENSOR)) level.setBlock(at.east(), AtRf.SERIAL_PORT.get().defaultBlockState().setValue(SerialPortBlock.FACING, Direction.EAST), Block.UPDATE_ALL);
            for (BlockPos at : List.of(PISTON, STONE)) level.setBlock(at.west(), AtRf.SERIAL_PORT.get().defaultBlockState().setValue(SerialPortBlock.FACING, Direction.WEST), Block.UPDATE_ALL);
        }), () -> GAME.level.getBlockState(STONE.west()).is(AtRf.SERIAL_PORT), 40);
        plugSerial("door", DOOR.east(), 2);
        plugSerial("piston", PISTON.west(), 3);
        command("clear; for d in door piston button sensor; do driver install $d; done; driver attach door com3; driver attach piston com4; door open; piston extend");
        step("door is open", () -> {}, () -> is(DOOR, DoorBlock.OPEN), 60);
        step("piston is out", () -> {}, () -> is(PISTON, PistonBaseBlock.EXTENDED), 60);
        view(0.5, -58, 0.8, 0, 35);
        picture("10-door-and-piston");
        command("door close; piston retract");
        step("door is shut", () -> {}, () -> !is(DOOR, DoorBlock.OPEN), 60);
        step("piston is in", () -> {}, () -> !is(PISTON, PistonBaseBlock.EXTENDED), 60);
        emptyHand();
        sneak(true);
        step("unplug the door", () -> click(DOOR.east(), Direction.EAST), () -> computer().cable(2) == null, 40);
        step("unplug the piston", () -> click(PISTON.west(), Direction.WEST), () -> computer().cable(3) == null, 40);
        sneak(false);
        plugSerial("button", STONE.west(), 2);
        plugSerial("sensor", SENSOR.east(), 3);
        command("clear; driver attach button com3; driver attach sensor com4; echo light $(sensor)");
        step("daylight sensor reads 15", () -> {}, () -> text().contains("light 15"), 40);
        emptyHand();
        step("wait for the button", () -> type("while [ $(button) = 0 ]; do :; done; echo button $(button)\r"), null, 30);
        step("press the button", () -> click(STONE.north(), Direction.NORTH), () -> text().contains("button 15"), 100);
        view(0.5, -60, -2.2, 0, 12);

        command("echo remember-me > /root/note");
        reopen();
        step("cables are still in", () -> {}, () -> TestBench.LAMP_PORT.equals(computer().cable(0)) && TestBench.LEVER_PORT.equals(computer().cable(1))
                && TestBench.COMPUTER.equals(computer().cable(DeskBlockEntity.DISPLAY)), 40);
        prompt("computer starts again by itself", () -> {}, "minestone:~#", 1200);
        command("clear; cat note; lamp on");
        step("file and drivers are still there", () -> {}, () -> text().contains("remember-me") && is(TestBench.LAMP, RedstoneLampBlock.LIT), 60);
        step("shut down", () -> type("poweroff\r"), () -> !computer().lit, 600);
        pause(3);
        picture("11-tube-off");
        step("lamp goes dark with it", () -> {}, () -> !is(TestBench.LAMP, RedstoneLampBlock.LIT), 60);

        separatePieces();
        workshop();
        custom();
        servers();
        aimedMonitors();
        laptop();
        step("back to the bench", () -> subject = TestBench.COMPUTER, null, 1);
        view(0.5, -60, -2.2, 0, 12);
        desktop();
        network();

        step("clear the floor", () -> server(level -> level.getEntitiesOfClass(ItemEntity.class, new AABB(TestBench.COMPUTER).inflate(16)).forEach(ItemEntity::discard)), null, 10);
        step("break the first computer", () -> server(level -> level.destroyBlock(TestBench.COMPUTER, true)),
                () -> dropped(AtRf.SERIAL_CABLE.get()) == 4 && dropped(AtRf.DISPLAY_CABLE.get()) == 1 && dropped(AtRf.PERIPHERAL_CABLE.get()) == 2, 60);
        step("all four pieces drop", () -> {}, () -> dropped(AtRf.COMPUTER_ITEM.get()) == 1 && dropped(AtRf.MONITOR_ITEM.get()) == 1
                && dropped(AtRf.KEYBOARD_ITEM.get()) == 1 && dropped(AtRf.MOUSE_ITEM.get()) == 1, 60);
        step("put it back down", () -> {
            final ItemStack old = GAME.level.getEntitiesOfClass(ItemEntity.class, new AABB(TestBench.COMPUTER).inflate(6)).stream()
                    .map(ItemEntity::getItem).filter(stack -> stack.is(AtRf.COMPUTER_ITEM)).findFirst().orElseThrow().copy();
            take(old);
            click(TestBench.COMPUTER.below(), new Vec3(0.5, 1, 0.5), Direction.UP);
        }, () -> computer() != null && Piece.CASE.in(computer().getBlockState()) && !Piece.MONITOR.in(computer().getBlockState()), 60);
        emptyHand();
        prompt("start it", () -> use(TestBench.COMPUTER, BUTTON), "minestone:~#", 1400);
        plug("keyboard next to it", AtRf.PERIPHERAL_CABLE.get(), TestBench.SPREAD_KEYBOARD, KEYBOARD, TestBench.COMPUTER, CASE_FRONT, null);
        step("that keyboard is still taken, so it came loose", () -> {}, () -> keyboard().host(Piece.KEYBOARD) == null, 40);
        plug("keyboard now", AtRf.PERIPHERAL_CABLE.get(), TestBench.SPREAD_KEYBOARD, KEYBOARD, TestBench.COMPUTER, CASE_FRONT,
                () -> TestBench.SPREAD_KEYBOARD.equals(computer().cable(DeskBlockEntity.KEYBOARD)));
        command("clear; cat note");
        step("its files moved along", () -> {}, () -> text().contains("remember-me"), 40);
    }

    /** Opens a world from 0.1.0, where the computer, monitor and keyboard were one block. */
    private static void oldWorld() {
        step("world is ready", () -> {}, () -> GAME.level != null && GAME.screen == null && GAME.player != null && computer() != null, 2400);
        view(0.5, -60, -2.2, 0, 12);
        picture("50-old-world");
        step("everything is still plugged in", () -> {}, () -> TestBench.COMPUTER.equals(computer().cable(DeskBlockEntity.DISPLAY))
                && TestBench.COMPUTER.equals(computer().cable(DeskBlockEntity.KEYBOARD)), 40);
        emptyHand();
        step("start it if it is off", () -> {
            if (!computer().getBlockState().getValue(DeskBlock.ON)) use(TestBench.COMPUTER, BUTTON);
        }, () -> computer().lit, 1400);
        prompt("its command line", () -> {}, "minestone:~#", 1400);
        step("lean in", () -> use(TestBench.COMPUTER, HIGH_SCREEN), () -> GAME.screen instanceof DeskScreen, 40);
        command("clear; ls -la /root; cat /etc/issue; driver list");
        picture("51-old-files");
    }

    /** A picture from close by, from one point to another. */
    private static void close(String name, double x, double y, double z, double atX, double atY, double atZ) {
        final double dx = atX - x, dy = atY - y, dz = atZ - z;
        view(x, y - 1.62, z, (float) Math.toDegrees(Math.atan2(-dx, dz)), (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))));
        step("without the rest", () -> GAME.options.hideGui = true, null, 3);
        picture(name);
        step("and back", () -> GAME.options.hideGui = false, null, 1);
    }

    private static void plugSeparate() {
        plug("monitor", AtRf.DISPLAY_CABLE.get(), TestBench.SPREAD_MONITOR, LOW_SCREEN, TestBench.SPREAD_CASE, CASE_FRONT,
                () -> TestBench.SPREAD_MONITOR.equals(computer().cable(DeskBlockEntity.DISPLAY)));
        plug("keyboard", AtRf.PERIPHERAL_CABLE.get(), TestBench.SPREAD_KEYBOARD, KEYBOARD, TestBench.SPREAD_CASE, CASE_FRONT,
                () -> TestBench.SPREAD_KEYBOARD.equals(computer().cable(DeskBlockEntity.KEYBOARD)));
        plug("mouse", AtRf.PERIPHERAL_CABLE.get(), TestBench.SPREAD_CASE, CASE_FRONT, TestBench.SPREAD_MOUSE, MOUSE,
                () -> TestBench.SPREAD_MOUSE.equals(computer().cable(DeskBlockEntity.MOUSE)));
    }

    /** No cable may go through a block. */
    private static void clearWays() {
        step("every cable goes around the blocks", () -> {}, () -> {
            int count = 0;
            for (BlockPos pos : BlockPos.betweenClosed(TestBench.COMPUTER.offset(-12, -2, -12), TestBench.COMPUTER.offset(12, 6, 12))) {
                if (!(GAME.level.getBlockEntity(pos) instanceof CabledBlockEntity from)) continue;
                for (int i = 0; i < from.sockets(); i++) {
                    final CableRoute.Plug end = from.owns(i) ? from.farEnd(i) : null;
                    if (end == null) continue;
                    count++;
                    final var path = new kompsos.atrf.block.CablePath(GAME.level, it.unimi.dsi.fastutil.longs.LongSets.EMPTY_SET);
                    final var route = from.route(i);
                    final long start = System.nanoTime();
                    final boolean clear = path.find(from.plug(i), 0.05, end, 0.05, route == null ? java.util.List.of() : route.points()).clear();
                    com.mojang.logging.LogUtils.getLogger().info("[cables] {} socket {} to {}: {} in {} ms", pos.toShortString(), i, from.cable(i).toShortString(), clear ? "clear" : "BLOCKED", (System.nanoTime() - start) / 1_000_000);
                    if (!clear) return false;
                }
            }
            return count > 0;
        }, 5);
    }

    /** Monitor, keyboard, mouse and computer in spaces of their own. */
    private static void separatePieces() {
        step("look at the separate pieces", () -> subject = TestBench.SPREAD_CASE, null, 1);
        view(1.4, -59.6, -3.2, -90, 22);
        picture("20-separate-unplugged");
        emptyHand();
        step("click the loose monitor", () -> use(TestBench.SPREAD_MONITOR, LOW_SCREEN), null, 5);
        step("nothing opens", () -> {}, () -> GAME.screen == null, 2);
        plug("wrong cable", AtRf.PERIPHERAL_CABLE.get(), TestBench.SPREAD_MONITOR, LOW_SCREEN, TestBench.SPREAD_CASE, CASE_FRONT, null);
        step("is refused", () -> {}, () -> computer().cable(DeskBlockEntity.DISPLAY) == null, 5);
        plugSeparate();
        emptyHand();
        step("start the separate computer", () -> use(TestBench.SPREAD_CASE, BUTTON),
                () -> GAME.level.getBlockEntity(TestBench.SPREAD_MONITOR) instanceof DeskBlockEntity monitor && monitor.lit, 60);
        prompt("prompt on the separate monitor", () -> {}, "minestone:~#", 1400);
        picture("21-separate-on");
        view(3.2, -57.9, 0.6, -140, 35);
        picture("22-separate-cables");
        view(6.6, -58, -5.6, 40, 30);
        picture("22b-separate-back");
        view(2.4, -60, -3.4, -90, 12);
        step("use it from its keyboard", () -> use(TestBench.SPREAD_KEYBOARD, KEYBOARD), () -> GAME.screen instanceof DeskScreen, 40);
        command("clear; hardware");
        picture("23-separate-in-use");
        step("it sees the mouse and keyboard", () -> {}, () -> text().toLowerCase().contains("mouse") && text().toLowerCase().contains("keyboard"), 40);
        leave();
        step("switch it off", () -> type("poweroff\r"), () -> !computer().getBlockState().getValue(DeskBlock.ON), 600);
    }

    /** Only to look at how things move. */
    private static void films() {
        final BlockPos shop = TestBench.WORKSHOP, laptop = TestBench.LAPTOP;
        step("go to the workshop", () -> subject = shop, null, 1);
        view(-3.4, -60, -3.5, 90, 45);
        hold(new ItemStack(AtRf.SCREWDRIVER.get()));
        pause(20);
        film("a-left-screw", () -> flat(shop, Chassis.screwInCase(0)), 30);
        film("b-right-screw", () -> flat(shop, Chassis.screwInCase(1)), 30);
        emptyHand();
        film("c-lid", () -> use(shop, CASE_TOP), 22);
        film("d-memory-out", () -> flat(shop, top(Slot.RAM1)), 22);
        film("e-memory-in", () -> flat(shop, top(Slot.RAM1)), 22);
        emptyHand();
        film("f-disk-out", () -> flat(shop, top(Slot.DISK1)), 22);
        film("g-disk-in", () -> flat(shop, top(Slot.DISK1)), 22);
        emptyHand();
        film("h-lid-shut", () -> use(shop, new Vec3(8, 10, 15.6)), 22);
        step("go to the laptop", () -> subject = laptop, null, 1);
        view(0.5, -59.6, -3.6, 180, 50);
        hold(new ItemStack(AtRf.SCREWDRIVER.get()));
        film("i-turn-over", () -> use(laptop, SHUT_TOP), 24);
        film("j-laptop-screw", () -> use(laptop, LaptopBlock.SCREWS[0]), 30);
        film("k-laptop-screw", () -> use(laptop, LaptopBlock.SCREWS[1]), 30);
        step("tighten", () -> use(laptop, LaptopBlock.SCREWS[0]), null, 30);
        step("tighten", () -> use(laptop, LaptopBlock.SCREWS[1]), null, 30);
        step("turn it back", () -> use(laptop, SHUT_TOP), () -> !laptopIs(LaptopBlock.FLIPPED), 40);
        folding();
    }

    /** Every text that shows up at the mouse, in pictures of a few at a time. */
    private static void tips() {
        final List<ItemStack> all = new ArrayList<>();
        BuiltInRegistries.ITEM.entrySet().stream().filter(e -> e.getKey().location().getNamespace().equals(AtRf.ID)).forEach(e -> all.add(new ItemStack(e.getValue())));
        final List<Integer> widest = new ArrayList<>();
        for (int page = 0; page * 12 < all.size(); page++) {
            final List<ItemStack> some = all.subList(page * 12, Math.min(all.size(), page * 12 + 12));
            step("tooltips " + page, () -> GAME.setScreen(new net.minecraft.client.gui.screens.Screen(net.minecraft.network.chat.Component.empty()) {
                @Override
                public void render(net.minecraft.client.gui.GuiGraphics graphics, int mouseX, int mouseY, float partial) {
                    graphics.fill(0, 0, width, height, 0xFF8B8B8B);
                    for (int i = 0; i < some.size(); i++) {
                        final var lines = net.neoforged.neoforge.client.ClientHooks.gatherTooltipComponents(some.get(i), getTooltipFromItem(minecraft, some.get(i)), java.util.Optional.empty(), 0, width, height, font);
                        widest.add(lines.stream().mapToInt(line -> line.getWidth(font)).max().orElse(0));
                        graphics.renderTooltip(font, getTooltipFromItem(minecraft, some.get(i)), java.util.Optional.empty(), some.get(i), i % 2 * width / 2 - 8, i / 2 * height / 6 + 14);
                    }
                }
            }), null, 3);
            picture("tips-%02d".formatted(page));
        }
        step("none is wider than half of a small window", () -> RESULTS.add("widest " + widest.stream().max(Integer::compare).orElse(0)), () -> widest.stream().allMatch(w -> w <= 210), 2);
        step("close it", () -> GAME.setScreen(null), null, 2);
    }

    /** What slides into a drive, a socket or a bay from the front, and out again. */
    private static void trays() {
        final BlockPos server = TestBench.SERVER;
        final Vec3 usb = Chassis.DELLSLATE_433D.usb.getCenter().with(Direction.Axis.Z, 4), drive = Chassis.DELLSLATE_433D.disc.getCenter().with(Direction.Axis.Z, 4);
        step("go to the computer", () -> subject = TestBench.COMPUTER, null, 1);
        view(0.5, -60, -1.6, 0, 40);
        step("a USB drive", () -> take(AtRf.stack(Part.SANDSTONE_STICK)), null, 10);
        film("a-usb-in", () -> use(TestBench.COMPUTER, usb), 22);
        emptyHand();
        film("b-usb-out", () -> use(TestBench.COMPUTER, usb), 22);
        step("a CD", () -> take(AtRf.stack(Part.VERBATLITH_CDRW)), null, 10);
        film("c-disc-in", () -> use(TestBench.COMPUTER, drive), 22);
        emptyHand();
        film("d-disc-out", () -> use(TestBench.COMPUTER, drive), 22);
        step("go to the server", () -> subject = server, null, 1);
        view(2.6, -60, 1.4, -84, 28);
        emptyHand();
        film("e-tray-out", () -> flat(server, front(Slot.BAY2)), 22);
        film("f-tray-in", () -> flat(server, front(Slot.BAY5)), 22);
        step("it is in", () -> {}, () -> !computer().part(Slot.BAY5).isEmpty(), 2);
    }

    /** Opens and shuts the laptop, from the front and from the side. */
    private static void folding() {
        final BlockPos laptop = TestBench.LAPTOP;
        step("go to the laptop", () -> subject = laptop, null, 1);
        emptyHand();
        view(0.5, -60, -2.9, 180, 25);
        pause(20);
        film("m-open", () -> use(laptop, SHUT_TOP), 22);
        film("n-shut", () -> use(laptop, LAPTOP_EDGE), 22);
        view(1.7, -60, -3.4, 145, 38);
        pause(10);
        film("o-open", () -> use(laptop, SHUT_TOP), 22);
        film("p-shut", () -> use(laptop, LAPTOP_EDGE), 22);
    }

    private static void typing() {
        step("start the computer", () -> subject = TestBench.COMPUTER, null, 1);
        view(0.5, -60, -2.2, 0, 12);
        emptyHand();
        prompt("its prompt", () -> use(TestBench.COMPUTER, BUTTON), "minestone:~#", 2000);
        step("lean in", () -> use(TestBench.COMPUTER, HIGH_SCREEN), () -> GAME.screen instanceof DeskScreen, 40);
        step("look from outside", () -> GAME.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT), null, 10);
        final String line = "echo hello world\r";
        for (int i = 0; i < line.length(); i++) {
            final String key = line.substring(i, i + 1);
            if (i == 5) step("film typing", () -> {
                filmName = "l-typing";
                filmFrame = 0;
            }, null, 1);
            step("type", () -> type(key), null, 3);
        }
        step("cut", () -> filmName = null, null, 1);
        step("look with the own eyes", () -> GAME.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON), null, 4);
        leave();
    }

    /** Opens a case, swaps parts by hand and puts a monitor on top. */
    private static void workshop() {
        step("go to the workshop", () -> subject = TestBench.WORKSHOP, null, 1);
        view(-3.4, -60, -3.5, 90, 45);
        emptyHand();
        step("the lid stays shut with its screws in", () -> use(TestBench.WORKSHOP, CASE_TOP), null, 5);
        step("shut", () -> {}, () -> !computer().lidOpen() && GAME.screen == null, 5);
        hold(new ItemStack(AtRf.SCREWDRIVER.get()));
        step("loosen the left screw", () -> flat(TestBench.WORKSHOP, Chassis.screwInCase(0)), () -> computer().screwOut(0), 40);
        pause(6);
        picture("30-screwdriver");
        pause(20);
        step("tighten it again", () -> flat(TestBench.WORKSHOP, Chassis.screwInCase(0)), () -> !computer().screwOut(0), 40);
        step("look from outside", () -> GAME.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK), null, 5);
        picture("30b-from-outside");
        step("look with the own eyes", () -> GAME.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON), null, 24);
        step("loosen it once more", () -> flat(TestBench.WORKSHOP, Chassis.screwInCase(0)), () -> computer().screwOut(0), 40);
        step("loosen the right screw", () -> flat(TestBench.WORKSHOP, Chassis.screwInCase(1)), () -> computer().screwsOut(), 40);
        pause(16);
        emptyHand();
        step("open the lid", () -> use(TestBench.WORKSHOP, CASE_TOP), () -> computer().lidOpen() && computer().getBlockState().getValue(DeskBlock.OPEN), 40);
        pause(2);
        picture("31-lid-moving");
        pause(14);
        picture("32-inside");
        view(-4.1, -59.7, -3.5, 90, 65);
        picture("33-inside-close");

        emptyHand();
        step("take the memory out", () -> flat(TestBench.WORKSHOP, top(Slot.RAM1)), () -> computer().part(Slot.RAM1).isEmpty(), 40);
        pause(3);
        picture("34-part-leaving");
        step("it is in the hand", () -> {}, () -> GAME.player.getMainHandItem().is(item(Part.KINGSTONE_32)), 40);
        emptyHand();
        step("take the processor out", () -> flat(TestBench.WORKSHOP, top(Slot.CPU)), () -> computer().part(Slot.CPU).isEmpty(), 40);
        emptyHand();
        step("take the graphics card out", () -> flat(TestBench.WORKSHOP, top(Slot.CARD1)), () -> computer().part(Slot.CARD1).isEmpty(), 40);
        pause(5);
        picture("35b-both-hands");
        pause(16);
        picture("35-parts-out");
        fit(Part.OCS_SHARD_DX4_100, Slot.CPU);
        fit(Part.MINECRON_64, Slot.RAM2);
        fit(Part.OCS_FLINT_MGA, Slot.CARD2);
        fit(Part.WESTERN_DIGGITAL_CAVERN_80, Slot.DISK2);
        picture("36-part-arriving");
        pause(12);
        picture("37-new-parts");
        step("the wrong slot sends a part to a right one", () -> {
            take(AtRf.stack(Part.KINGSTONE_16));
            flat(TestBench.WORKSHOP, top(Slot.CPU));
        }, () -> computer().part(Slot.RAM1).is(item(Part.KINGSTONE_16)), 40);
        emptyHand();
        step("close the lid", () -> flat(TestBench.WORKSHOP, new Vec3(8, 10, 15.6)), () -> !computer().lidOpen() && !computer().getBlockState().getValue(DeskBlock.OPEN), 60);
        hold(new ItemStack(AtRf.SCREWDRIVER.get()));
        step("tighten the left screw", () -> flat(TestBench.WORKSHOP, Chassis.screwInCase(0)), () -> !computer().screwOut(0), 40);
        step("tighten the right screw", () -> flat(TestBench.WORKSHOP, Chassis.screwInCase(1)), () -> !computer().screwOut(1), 40);

        for (Piece piece : List.of(Piece.MONITOR, Piece.KEYBOARD, Piece.MOUSE)) {
            step("add a " + piece.property.getName() + " to the same space", () -> {
                take(new ItemStack(piece.item()));
                use(TestBench.WORKSHOP, CASE_TOP.add(0, 0, -4));
            }, () -> piece.in(computer().getBlockState()), 40);
        }
        plug("monitor on top", AtRf.DISPLAY_CABLE.get(), TestBench.WORKSHOP, HIGH_SCREEN, TestBench.WORKSHOP, CASE_FRONT,
                () -> TestBench.WORKSHOP.equals(computer().cable(DeskBlockEntity.DISPLAY)));
        plug("keyboard in front", AtRf.PERIPHERAL_CABLE.get(), TestBench.WORKSHOP, KEYBOARD, TestBench.WORKSHOP, CASE_FRONT,
                () -> TestBench.WORKSHOP.equals(computer().cable(DeskBlockEntity.KEYBOARD)));
        view(-2.6, -60, -3.5, 90, 28);
        emptyHand();
        step("start with the new parts", () -> use(TestBench.WORKSHOP, BUTTON), () -> text().contains("OCS Shard DX4") && text().contains("Minecron 64 MB"), 400);
        picture("38-new-parts-bios");
        prompt("prompt with the new parts", () -> {}, "minestone:~#", 1400);
        command("clear; disk list; disk format --yes; df -h /disk2; disk list");
        step("the second disk works", () -> {}, () -> text().contains("/disk2"), 40);
        step("lean in", () -> use(TestBench.WORKSHOP, HIGH_SCREEN), () -> GAME.screen instanceof DeskScreen, 40);
        pause(12);
        picture("39-green-screen");
        leave();
        step("switch it off by hand", () -> use(TestBench.WORKSHOP, BUTTON), () -> !computer().getBlockState().getValue(DeskBlock.ON), 200);
        step("take only the monitor away", () -> GAME.gameMode.startDestroyBlock(TestBench.WORKSHOP, Direction.EAST),
                () -> !Piece.MONITOR.in(computer().getBlockState()) && Piece.CASE.in(computer().getBlockState()) && Piece.KEYBOARD.in(computer().getBlockState()), 60);
        step("its cable came loose", () -> {}, () -> computer().cable(DeskBlockEntity.DISPLAY) == null, 40);
        step("back to the bench", () -> subject = TestBench.COMPUTER, null, 1);
        view(0.5, -60, -2.2, 0, 12);
    }

    /** Builds a computer from an empty case, installs the system from the disc, and looks at the other new computers. */
    private static void custom() {
        final BlockPos at = TestBench.CUSTOM, screen = at.south(), blockway = new BlockPos(2, -60, -2), compick = new BlockPos(-2, -60, -2);
        final Vec3 drive = Chassis.CHESTEC_PALLET.disc.getCenter().with(Direction.Axis.Z, 4), button = Chassis.CHESTEC_PALLET.button.getCenter().with(Direction.Axis.Z, 4);
        step("go to the empty case", () -> subject = at, null, 1);
        view(-3.6, -59.9, 2.6, 144, 38);
        picture("80-empty-case");
        hold(new ItemStack(AtRf.SCREWDRIVER.get()));
        step("loosen the first screw of the tower", () -> flat(at, Chassis.screwInCase(0)), () -> computer().screwOut(0), 40);
        step("loosen the second screw of the tower", () -> flat(at, Chassis.screwInCase(1)), () -> computer().screwsOut(), 40);
        pause(12);
        emptyHand();
        step("open the side of the tower", () -> flat(at, new Vec3(8, 4, 10)), () -> computer().lidOpen() && is(at, DeskBlock.OPEN), 40);
        pause(14);
        picture("81-empty-open");
        hold(AtRf.stack(Part.KINGSTONE_32));
        step("memory without a board", () -> flat(at, top(Slot.RAM1)), null, 6);
        step("is refused", () -> {}, () -> computer().part(Slot.RAM1).isEmpty(), 2);
        build(at, Part.ASUSTONE_P55, Slot.BOARD);
        hold(AtRf.stack(Part.INBLOCK_I486DX_33));
        step("a processor for another socket", () -> flat(at, top(Slot.CPU)), null, 6);
        step("is refused too", () -> {}, () -> computer().part(Slot.CPU).isEmpty(), 2);
        pause(10);
        picture("82-board");
        build(at, Part.OCS_OBELISK_K6_300, Slot.CPU);
        build(at, Part.CORSALT_128, Slot.RAM1);
        build(at, Part.MATROCKS_MILLSTONE, Slot.CARD1);
        build(at, Part.REDSONIC_300W, Slot.POWER);
        build(at, Part.MAXTORCH_LANTERN_250, Slot.DISK1);
        pause(14);
        picture("83-built");
        emptyHand();
        step("the board stays while parts are on it", () -> flat(at, new Vec3(9.9, 1.2, 11)), null, 6);
        step("still there", () -> {}, () -> !computer().part(Slot.BOARD).isEmpty(), 2);
        step("close the side", () -> flat(at, new Vec3(8, 10, 15.6)), () -> !computer().lidOpen(), 40);
        hold(new ItemStack(AtRf.SCREWDRIVER.get()));
        step("tighten one screw", () -> flat(at, Chassis.screwInCase(0)), () -> !computer().screwOut(0), 40);
        step("tighten the other", () -> flat(at, Chassis.screwInCase(1)), () -> !computer().screwOut(1), 40);

        hold(new ItemStack(AtRf.MONITOR_ITEM.get()));
        step("a monitor doesn't fit beside a tower", () -> use(at, new Vec3(3, 14, 10)), null, 6);
        step("so it went to another space or nowhere", () -> {}, () -> !computer().has(Piece.MONITOR), 2);
        step("make room", () -> server(level -> {
            for (BlockPos near : List.of(at.above(), at.north(), at.south())) if (level.getBlockState(near).is(AtRf.DESK)) level.setBlock(near, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }), () -> GAME.level.getBlockState(at.above()).isAir() && GAME.level.getBlockState(at.north()).isAir() && GAME.level.getBlockState(screen).isAir(), 60);
        place("the monitor", new ItemStack(AtRf.MONITOR_ITEM.get()), screen);
        hold(new ItemStack(AtRf.KEYBOARD_ITEM.get()));
        step("a keyboard does fit", () -> use(at, new Vec3(3, 14, 10)), () -> computer().has(Piece.KEYBOARD), 40);
        plug("monitor of the tower", AtRf.DISPLAY_CABLE.get(), screen, new Vec3(8, 6, 8), at, new Vec3(3, 3, 4), () -> screen.equals(computer().cable(ComputerBlockEntity.DISPLAY)));
        plug("keyboard of the tower", AtRf.PERIPHERAL_CABLE.get(), at, KEYBOARD, at, new Vec3(3, 3, 4), () -> at.equals(computer().cable(ComputerBlockEntity.KEYBOARD)));
        emptyHand();
        step("start it without a system", () -> use(at, button), () -> text().contains("No system found") && text().contains("Obelisk K6"), 400);
        picture("84-no-system");
        hold(AtRf.stack(Part.MINESTONE_DISC));
        step("put the disc in", () -> use(at, drive), () -> !computer().part(Slot.DISC).isEmpty(), 40);
        picture("85-disc-moving");
        emptyHand();
        step("setup starts", () -> {}, () -> text().contains("Press Enter to begin"), 1600);
        step("the disc is in use", () -> use(at, drive), null, 6);
        step("so it stays", () -> {}, () -> !computer().part(Slot.DISC).isEmpty(), 2);
        sneak(true);
        step("look closer", () -> use(at, KEYBOARD), () -> GAME.screen instanceof ComputerScreen, 40);
        picture("86-setup");
        answer("", "Press Enter to use this disk");
        answer("", "What kind of installation");
        picture("87-types");
        answer("2", "Name [minestone]");
        answer("tower", "Type yes to install");
        picture("88-summary");
        answer("yes", "Press Enter to restart");
        picture("89-finished");
        step("restart", () -> type("\r"), () -> text().contains("AmberBIOS"), 200);
        prompt("the new system starts", () -> {}, "tower:~#", 1600);
        command("clear; system; package list; hardware");
        picture("89b-installed");
        leave();
        sneak(false);
        step("eject the disc", () -> use(at, drive), () -> computer().part(Slot.DISC).isEmpty() && GAME.player.getMainHandItem().is(item(Part.MINESTONE_DISC)), 40);
        view(-2.6, -59.4, 2.6, 115, 25);
        picture("89c-tower-on");
        view(-6.8, -58.8, 0.2, -50, 30);
        picture("89d-tower-back");
        emptyHand();
        step("switch the tower off", () -> use(at, button), () -> !is(at, DeskBlock.ON), 600);

        // The other new computers, and how they look as items.
        view(0.5, -58.9, -3.6, 0, 42);
        place("the Blockway", new ItemStack(AtRf.CASES.get(Chassis.BLOCKWAY_P5).get()), blockway);
        place("the Compick", new ItemStack(AtRf.LAPTOP_ITEMS.get(LaptopKind.COMPICK_PRISMARIO).get()), compick);
        emptyHand();
        step("open the Compick", () -> use(compick, SHUT_TOP), () -> is(compick, LaptopBlock.OPEN), 40);
        step("start the Compick", () -> {
            subject = compick;
            use(compick, LAPTOP_BUTTON);
        }, () -> text().contains("Compick ROM"), 200);
        step("start the Blockway", () -> {
            subject = blockway;
            use(blockway, Chassis.BLOCKWAY_P5.button.getCenter().with(Direction.Axis.Z, 4));
        }, () -> text().contains("Blockway BIOS"), 200);
        pause(40);
        picture("89e-others");
        step("break the running Compick", () -> server(level -> level.destroyBlock(compick, true)), () -> dropped(AtRf.LAPTOP_ITEMS.get(LaptopKind.COMPICK_PRISMARIO).get()) == 1, 60);
        step("open the Blockway by hand and break it", () -> server(level -> {
            final ComputerBlockEntity desk = (ComputerBlockEntity) level.getBlockEntity(blockway);
            desk.turnScrew(0);
            desk.turnScrew(1);
            desk.moveLid();
            level.destroyBlock(blockway, true);
        }), () -> dropped(AtRf.CASES.get(Chassis.BLOCKWAY_P5).get()) == 1, 60);
        step("collect them", () -> {
            int slot = 0;
            for (var entity : GAME.level.getEntitiesOfClass(ItemEntity.class, new AABB(TestBench.COMPUTER).inflate(6))) {
                if (!(entity.getItem().getItem() instanceof net.minecraft.world.item.BlockItem)) continue;
                final int to = slot++;
                if (to < 4) GAME.gameMode.handleCreativeModeItemAdd(entity.getItem().copy(), 36 + to);
            }
            for (Chassis kind : Chassis.values()) GAME.gameMode.handleCreativeModeItemAdd(new ItemStack(AtRf.CASES.get(kind).get()), 9 + kind.ordinal());
            final ItemStack over = new ItemStack(AtRf.LAPTOP_ITEM.get());
            over.set(AtRf.LOOK, ComputerBlockEntity.FLIPPED | ComputerBlockEntity.LID | ComputerBlockEntity.SCREW | ComputerBlockEntity.SCREW << 1);
            GAME.gameMode.handleCreativeModeItemAdd(over, 43);
            final ItemStack shut = new ItemStack(AtRf.LAPTOP_ITEM.get());
            shut.set(AtRf.LOOK, 0);
            GAME.gameMode.handleCreativeModeItemAdd(shut, 44);
        }, null, 10);
        step("open the inventory", () -> GAME.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(GAME.player)), null, 10);
        picture("89f-items");
        step("close it", () -> GAME.setScreen(null), null, 5);
        step("clear the floor of these", () -> server(level -> level.getEntitiesOfClass(ItemEntity.class, new AABB(TestBench.COMPUTER).inflate(16)).forEach(ItemEntity::discard)), null, 10);
        step("back to the bench", () -> subject = TestBench.COMPUTER, null, 1);
    }

    /** Starts a server, swaps its disks from the front, and looks inside. */
    private static void servers() {
        final BlockPos at = TestBench.SERVER, sunflower = new BlockPos(2, -60, -2);
        final Vec3 button = Chassis.NETHERSERVER_LC.button.getCenter().with(Direction.Axis.Z, 4);
        step("go to the server", () -> subject = at, null, 1);
        view(2.6, -60, 1.4, -84, 28);
        emptyHand();
        picture("a0-server-off");
        step("start the server", () -> use(at, button), () -> text().contains("Hewlett-Pickaxe BIOS"), 200);
        prompt("it sets itself up", () -> {}, "server:~#", 1600);
        command("clear; system; service list; disk list");
        step("it is a server", () -> {}, () -> text().contains("type  server"), 2);
        picture("a1-server-on");
        step("pull a disk while it is on", () -> flat(at, front(Slot.BAY2)), null, 6);
        step("it stays", () -> {}, () -> !computer().part(Slot.BAY2).isEmpty(), 2);
        step("switch the server off", () -> use(at, button), () -> !is(at, DeskBlock.ON), 300);
        step("slide a disk out", () -> flat(at, front(Slot.BAY2)), () -> computer().part(Slot.BAY2).isEmpty() && GAME.player.getMainHandItem().is(item(Part.SEAGRAVEL_BOULDER_170)), 40);
        pause(2);
        picture("a2-disk-sliding-out");
        pause(10);
        step("slide it into another bay", () -> flat(at, front(Slot.BAY5)), () -> !computer().part(Slot.BAY5).isEmpty(), 40);
        hold(AtRf.stack(Part.WESTERN_DIGGITAL_QUARRY_500));
        step("slide a bigger one in", () -> flat(at, front(Slot.BAY2)), () -> !computer().part(Slot.BAY2).isEmpty(), 40);
        hold(AtRf.stack(Part.KINGSTONE_ECC_128));
        step("memory needs the lid open", () -> flat(at, top(Slot.RAM2)), null, 6);
        step("so it stays out", () -> {}, () -> computer().part(Slot.RAM2).isEmpty(), 2);
        hold(new ItemStack(AtRf.SCREWDRIVER.get()));
        step("loosen the first screw of the server", () -> flat(at, Chassis.screwInCase(0)), () -> computer().screwOut(0), 40);
        step("loosen the second screw of the server", () -> flat(at, Chassis.screwInCase(1)), () -> computer().screwsOut(), 40);
        emptyHand();
        step("open the lid of the server", () -> flat(at, new Vec3(8, 4, 10)), () -> computer().lidOpen(), 40);
        pause(14);
        build(at, Part.KINGSTONE_ECC_128, Slot.RAM2);
        view(3.2, -58.6, 1.4, -84, 52);
        pause(12);
        picture("a3-server-inside");
        view(4.6, -58.4, -0.6, -20, 50);
        picture("a4-server-side");
        emptyHand();
        step("close the lid of the server", () -> flat(at, new Vec3(8, 10, 15.6)), () -> !computer().lidOpen(), 40);
        view(2.6, -60, 1.4, -84, 28);
        prompt("start it again", () -> use(at, button), "server:~#", 1600);
        command("clear; disk list; free -m");
        step("it has the new parts", () -> {}, () -> text().contains("Quarry 500 MB"), 2);
        picture("a5-server-new-parts");
        step("switch it off for good", () -> use(at, button), () -> !is(at, DeskBlock.ON), 300);

        view(0.5, -58.9, -3.6, -40, 35);
        place("the Sunflower", new ItemStack(AtRf.CASES.get(Chassis.ULTRA_PETAL).get()), sunflower);
        emptyHand();
        step("start the Sunflower", () -> {
            subject = sunflower;
            use(sunflower, Chassis.ULTRA_PETAL.button.getCenter().with(Direction.Axis.Z, 4));
        }, () -> text().contains("Sunflower OpenBloom"), 200);
        view(1.7, -59.6, -3.6, -24, 35);
        picture("a6-sunflower");
        prompt("it runs", () -> {}, "server:~#", 1600);
        step("break the running Sunflower", () -> server(level -> level.destroyBlock(sunflower, true)), () -> dropped(AtRf.CASES.get(Chassis.ULTRA_PETAL).get()) == 1, 60);
        step("clear the floor of it", () -> server(level -> level.getEntitiesOfClass(ItemEntity.class, new AABB(TestBench.COMPUTER).inflate(16)).forEach(ItemEntity::discard)), null, 10);
        step("back to the bench", () -> subject = TestBench.COMPUTER, null, 1);
    }

    private static Vec3 front(Slot bay) {
        return bay.box.getCenter().with(Direction.Axis.Z, bay.box.minZ + 0.3);
    }

    /** Clicks a point that is given for a case that lies flat. */
    private static void flat(BlockPos pos, Vec3 point) {
        use(pos, GAME.level.getBlockState(pos).getValue(DeskBlock.CHASSIS).fromCase(point));
    }

    private static void build(BlockPos pos, Part part, Slot slot) {
        hold(AtRf.stack(part));
        step("fit " + part.label(), () -> flat(pos, slot == Slot.BOARD ? new Vec3(9.9, 1.2, 11) : top(slot)), () -> computer().part(slot).is(item(part)), 40);
    }

    private static void answer(String text, String next) {
        step("answer " + (text.isEmpty() ? "with Enter" : text), () -> type(text + "\r"), () -> text().contains(next), 2400);
        pause(5);
    }

    private static void start() {
        emptyHand();
        view(0.5, -60, -2.2, 0, 12);
        step("start it", () -> use(TestBench.COMPUTER, BUTTON), () -> is(TestBench.COMPUTER, DeskBlock.ON), 100);
        prompt("it starts", () -> {}, "minestone:~#", 1600);
    }

    /** A computer of an older version gets the new system and keeps its files. */
    private static void upgrade() {
        final Vec3 drive = Chassis.DELLSLATE_433D.disc.getCenter().with(Direction.Axis.Z, 4);
        start();
        command("clear; cat /root/diary /etc/issue");
        step("the old file is there", () -> RESULTS.add(text().strip()), () -> text().contains("kept"), 20);
        picture("u1-old-system");
        step("switch it off", () -> use(TestBench.COMPUTER, BUTTON), () -> !is(TestBench.COMPUTER, DeskBlock.ON), 600);
        hold(AtRf.stack(Part.MINESTONE_DISC));
        step("put the disc in", () -> use(TestBench.COMPUTER, drive), () -> !computer().part(Slot.DISC).isEmpty(), 40);
        emptyHand();
        step("switch it on", () -> use(TestBench.COMPUTER, BUTTON), () -> text().contains("Press Enter to start from the disc"), 400);
        answer("", "Press Enter to begin");
        answer("", "Press Enter to use this disk");
        answer("", "Upgrade, keep my files");
        picture("u2-choice");
        answer("1", "Type yes to upgrade");
        picture("u3-plan");
        answer("yes", "Press Enter to restart");
        picture("u4-finished");
        step("restart", () -> type("\r"), () -> !text().contains("Press Enter to restart"), 400);
        prompt("the new system starts", () -> {}, "minestone:~#", 1600);
        command("clear; cat /root/diary /etc/issue; play | head -4");
        step("the file was kept", () -> RESULTS.add(text().strip()), () -> text().contains("kept"), 20);
        picture("u5-new-system");
    }

    private static final BlockPos AIMED = new BlockPos(3, -60, -6), AIMED_CASE = new BlockPos(-3, -60, -9);

    /** Monitors look at the player who places them, in sixteen directions. */
    private static void aimedMonitors() {
        view(0.6, -60, -3.6, -135, 25);
        place("a monitor by itself", new ItemStack(AtRf.MONITOR_ITEM.get()), AIMED);
        step("it looks at the player", () -> {}, () -> GAME.level.getBlockEntity(AIMED) instanceof DeskBlockEntity desk
                && Mth.degreesDifferenceAbs(desk.getBlockState().getValue(DeskBlock.FACING).toYRot() + desk.turn() * 22.5F, 45) < 1, 40);
        for (int turn = 0; turn < 16; turn++) {
            final int t = turn;
            step("a click on the front of a monitor turned " + t + " finds it", () -> {}, () -> {
                final BlockState state = GAME.level.getBlockState(AIMED);
                final Vec3 front = Piece.fromMonitor(state, t, new Vec3(4, 6, 6)), back = Piece.toMonitor(state, t, front);
                return back.distanceTo(new Vec3(4, 6, 6)) < 1.0E-6;
            }, 2);
        }
        view(-1.35, -60, -7.6, 112.5F, 25);
        place("a computer", new ItemStack(AtRf.COMPUTER_ITEM.get()), AIMED_CASE);
        view(-1.6, -60, -7.1, 140, 25);
        step("aim a monitor on top of it", () -> {
            take(new ItemStack(AtRf.MONITOR_ITEM.get()));
            use(AIMED_CASE, CASE_TOP);
        }, () -> GAME.level.getBlockEntity(AIMED_CASE) instanceof DeskBlockEntity desk && desk.has(Piece.MONITOR) && desk.turn() != 0, 40);
        step("use this computer", () -> subject = AIMED_CASE, null, 1);
        hold(new ItemStack(AtRf.DISPLAY_CABLE.get()));
        step("a cable in the aimed monitor", () -> use(AIMED_CASE, turned(new Vec3(6, 10, 5.5))), null, 5);
        step("and in the computer", () -> use(AIMED_CASE, CASE_FRONT), () -> AIMED_CASE.equals(computer().cable(ComputerBlockEntity.DISPLAY)), 40);
        emptyHand();
        step("start it", () -> use(AIMED_CASE, BUTTON), () -> computer().lit && text().contains("Memory"), 200);
        view(-1.4, -59.6, -7.2, 135, 20);
        pause(20);
        picture("40-aimed-monitors");
        view(-4.6, -58.6, -7.6, -60, 25);
        picture("40b-aimed-from-behind");
        view(-1.4, -59.6, -7.2, 135, 20);
        step("click the aimed picture", () -> use(AIMED_CASE, turned(new Vec3(9, 10.5, 5.5))), () -> GAME.screen instanceof DeskScreen, 40);
        pause(14);
        picture("41-aimed-in-use");
        leave();
        step("switch it off", () -> use(AIMED_CASE, BUTTON), () -> !computer().getBlockState().getValue(DeskBlock.ON), 200);
        step("look at the monitor", () -> {
            final Vec3 eye = GAME.player.getEyePosition(), at = DeskBlock.toWorld(computer().getBlockState().getValue(DeskBlock.FACING), 8, 11, 8).add(Vec3.atLowerCornerOf(AIMED_CASE)).subtract(eye);
            GAME.player.moveTo(GAME.player.getX(), GAME.player.getY(), GAME.player.getZ(), (float) Math.toDegrees(Math.atan2(-at.x, at.z)), (float) -Math.toDegrees(Math.atan2(at.y, at.horizontalDistance())));
        }, null, 12);
        step("take the aimed monitor away", () -> GAME.gameMode.startDestroyBlock(AIMED_CASE, Direction.UP), () -> !computer().has(Piece.MONITOR) && computer().has(Piece.CASE), 60);
    }

    private static Vec3 turned(Vec3 point) {
        return Piece.fromMonitor(computer().getBlockState(), ((DeskBlockEntity) computer()).turn(), point);
    }

    private static void place(String name, ItemStack stack, BlockPos at) {
        hold(stack);
        step("place " + name, () -> click(at.below(), new Vec3(0.5, 1, 0.5), Direction.UP), () -> !GAME.level.getBlockState(at).isAir(), 40);
    }

    private static final Vec3 SHUT_TOP = new Vec3(8, LaptopBlock.HEIGHT, 7), LAPTOP_BUTTON = LaptopBlock.BUTTON.getCenter().with(Direction.Axis.Y, LaptopBlock.BASE),
            LAPTOP_KEYS = new Vec3(8, LaptopBlock.BASE, 8), LAPTOP_SCREEN = LaptopBlock.onScreen(8, 5, 0), LAPTOP_EDGE = LaptopBlock.onScreen(8, 10, 0), COVER = new Vec3(8, LaptopBlock.HEIGHT, 10.5),
            BOTTOM = new Vec3(4, LaptopBlock.HEIGHT, 4);

    private static boolean laptopIs(net.minecraft.world.level.block.state.properties.BooleanProperty property) {
        return is(TestBench.LAPTOP, property);
    }

    private static HeldLaptop inHands() {
        return HeldLaptop.shownBy(GAME.player);
    }

    private static void openInAir(String name) {
        film(name, () -> GAME.gameMode.useItem(GAME.player, net.minecraft.world.InteractionHand.MAIN_HAND), 26);
        step("it is open", () -> {}, () -> inHands() != null && inHands().open() && GAME.screen instanceof HeldScreen, 40);
        step("this one", () -> subject = inHands().getBlockPos(), null, 1);
    }

    /** A laptop that is used in the hands, shut, opened again and put down while it is on. */
    private static void held() {
        view(0.5, -60, 7.5, 180, -8);
        hold(new ItemStack(AtRf.LAPTOP_ITEM.get()));
        pause(10);
        openInAir("h-open");
        picture("h1-off");
        step("press its button", () -> PacketDistributor.sendToServer(new kompsos.atrf.net.PowerPayload(subject)), () -> computer().lit, 60);
        prompt("prompt in the hands", () -> {}, "minestone:~#", 1600);
        command("clear; ls /; X=kept");
        picture("h2-in-use");
        film("h-type", () -> type("echo typing"), 8);
        film("h-rest", () -> {}, 45); // The hand rests on the keys, then goes back to the edge.
        picture("h2a-rested");
        step("walk", () -> {
            GAME.screen.keyPressed(GLFW.GLFW_KEY_LEFT_ALT, 0, 0);
            GAME.screen.keyReleased(GLFW.GLFW_KEY_LEFT_ALT, 0, 0);
            if (GAME.screen != null) HeldScreen.walk(); // The window of this check is never the active one.
        }, () -> GAME.screen == null, 20);
        step("a few steps", () -> GAME.options.keyUp.setDown(true), null, 12);
        picture("h2b-walking");
        step("stop", () -> GAME.options.keyUp.setDown(false), () -> GAME.player.getZ() < 7 && inHands() != null && inHands().open(), 20);
        step("type again", () -> net.minecraft.client.KeyMapping.click(GAME.options.keyUse.getKey()), () -> GAME.screen instanceof HeldScreen, 40);
        command("; clear; echo walked $X");
        step("the same laptop", () -> {}, () -> text().contains("walked kept"), 20);
        step("from the front", () -> GAME.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT), null, 4);
        picture("h3-front");
        step("from below", () -> GAME.player.setXRot(50), null, 4);
        picture("h3b-below");
        step("straight ahead", () -> GAME.player.setXRot(-8), null, 2);
        step("from behind", () -> GAME.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK), null, 4);
        picture("h4-behind");
        step("own eyes", () -> GAME.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON), null, 2);
        command("true");
        film("h-shut", () -> GAME.setScreen(null), 26);
        step("it is put away", () -> {}, () -> inHands() == null, 40);
        picture("h5-away");
        openInAir("h-again");
        command("clear; echo still $X");
        step("it went on", () -> {}, () -> text().contains("still kept"), 20);
        step("shut", () -> GAME.setScreen(null), () -> inHands() == null, 60);
        final BlockPos at = new BlockPos(0, -60, 5);
        view(0.5, -60, 7.5, 180, 40);
        step("put it down", () -> click(at.below(), new Vec3(0.5, 1, 0.5), Direction.UP), () -> is(at, DeskBlock.ON), 60);
        step("this one", () -> subject = at, null, 1);
        step("open it", () -> use(at, SHUT_TOP), () -> computer().lit, 60);
        step("use it", () -> use(at, LAPTOP_KEYS), () -> GAME.screen instanceof DeskScreen, 40);
        command("clear; echo again $X");
        step("the same machine", () -> {}, () -> text().contains("again kept"), 20);
        pause(12);
        picture("h6-down");
        step("away", () -> GAME.setScreen(null), null, 2);
    }

    /** Sneaks and uses the laptop in the hand, with something in the other one. */
    private static void plugIn(ItemStack other, String now) {
        step("in the other hand", () -> server(level -> level.players().getFirst().setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, other.copy())), () -> ItemStack.matches(GAME.player.getOffhandItem(), other), 40);
        sneak(true);
        step("plug " + now, () -> GAME.gameMode.useItem(GAME.player, net.minecraft.world.InteractionHand.MAIN_HAND), null, 5);
        sneak(false);
        step("in is " + now, () -> server(level -> {
            final var player = level.players().getFirst();
            final var parts = player.getMainHandItem().getOrDefault(net.minecraft.core.component.DataComponents.CONTAINER, net.minecraft.world.item.component.ItemContainerContents.EMPTY);
            usb = parts.stream().map(s -> s.getDescriptionId()).filter(s -> s.contains(now)).findAny().orElse("none");
        }), () -> usb.contains(now) || now.equals("nothing") && usb.equals("none"), 40);
    }

    private static String usb = "";

    /** The sticks for a laptop that is held: in and out with its lid shut, off and on. */
    private static void sticks() {
        view(0.5, -60, 7.5, 180, -8);
        hold(new ItemStack(AtRf.LAPTOP_ITEM.get()));
        pause(10);
        plugIn(new ItemStack(AtRf.PARTS.get(Part.NETHERELEC_PEBBLE).get()), "pebble");
        step("not open", () -> {}, () -> inHands() == null, 2);
        openInAir("s-open");
        step("press its button", () -> PacketDistributor.sendToServer(new kompsos.atrf.net.PowerPayload(subject)), () -> computer().lit, 60);
        prompt("prompt in the hands", () -> {}, "minestone:~#", 1600);
        command("clear; radio tune 162400; radio; hardware usb; cat /mnt/atrf/hardware/usb");
        step("it is a radio", () -> {}, () -> text().contains("Pebble"), 60);
        picture("s1-radio");
        step("shut", () -> GAME.setScreen(null), () -> inHands() == null, 60);
        plugIn(ItemStack.EMPTY, "nothing");
        plugIn(new ItemStack(AtRf.PARTS.get(Part.HOPPERAUGE_POCKETTV).get()), "pockettv");
        openInAir("s-tv");
        command("clear; tv; cat /mnt/atrf/hardware/usb");
        step("it is a television", () -> {}, () -> text().contains("PocketTV"), 60);
        picture("s2-tv");
        step("shut", () -> GAME.setScreen(null), () -> inHands() == null, 60);
        final var storm = net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(net.minecraft.resources.ResourceLocation.parse("atrf_weather:davistone_stormstick"));
        if (storm.isEmpty()) return;
        plugIn(ItemStack.EMPTY, "nothing");
        plugIn(new ItemStack(storm.get()), "stormstick");
        openInAir("s-storm");
        pause(60);
        command("clear; cat /mnt/atrf/weather/info /mnt/atrf/weather/now; head -c 48 /mnt/atrf/weather/radar");
        step("it sees the weather", () -> {}, () -> text().contains("radar on") && text().contains("station on") && text().contains("temperature"), 100);
        picture("s3-storm");
        command("clear; R=/mnt/atrf/weather/radar; cat $R > /dev/null; sleep 13; head -c 40 $R; cat $R | wc -c; tail -c 18432 $R | tr -d '\\000' | wc -c");
        step("its radar turns", () -> {}, () -> text().contains("WX 96 10.7") && text().contains("18480"), 500);
        picture("s4-radar");
        step("shut", () -> GAME.setScreen(null), () -> inHands() == null, 60);
    }

    private static void laptop() {
        step("go to the laptop", () -> subject = TestBench.LAPTOP, null, 1);
        view(0.5, -60, -2.9, 180, 25);
        emptyHand();
        picture("60-laptop-shut");
        step("open the laptop", () -> use(TestBench.LAPTOP, SHUT_TOP), () -> laptopIs(LaptopBlock.OPEN) && ((LaptopBlockEntity) computer()).screenTicks <= 1, 40); // It must start from shut.
        picture("61-laptop-opening");
        pause(14);
        view(0.5, -60, -3.3, 180, 38);
        picture("61b-laptop-open");
        view(0.5, -60, -2.9, 180, 25);
        step("click the keys while it is off", () -> use(TestBench.LAPTOP, LAPTOP_KEYS), null, 5);
        step("no screen opens", () -> {}, () -> GAME.screen == null, 2);
        step("press its power button", () -> use(TestBench.LAPTOP, LAPTOP_BUTTON), () -> computer().lit && text().contains("Battery"), 300);
        picture("62-laptop-bios");
        prompt("prompt on the laptop", () -> {}, "minestone:~#", 1600);
        step("click its keys", () -> use(TestBench.LAPTOP, LAPTOP_KEYS), () -> GAME.screen instanceof DeskScreen, 40);
        command("clear; hardware; driver list");
        pause(6);
        picture("63-laptop-in-use");
        step("it knows its parts and has two ports", () -> {}, () -> text().contains("i486SL") && text().contains("PA24") && text().contains("com2") && !text().contains("com3"), 40);
        step("start a program", () -> type("clear; head -n 1 | cat -v\r"), null, 10);
        pause(10);
        step("Escape goes to the program", () -> {
            GAME.screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
            type("esc\r");
        }, () -> GAME.screen instanceof DeskScreen && text().contains("^[esc"), 60);
        leave();
        step("click its screen", () -> use(TestBench.LAPTOP, LAPTOP_SCREEN), () -> GAME.screen instanceof DeskScreen, 40);
        leave();
        sneak(true);
        step("sneak and click it for the full screen", () -> use(TestBench.LAPTOP, LAPTOP_KEYS), () -> GAME.screen instanceof ComputerScreen, 40);
        pause(5);
        picture("64-laptop-full-screen");
        leave();
        sneak(false);

        // Shut, it runs on.
        step("shut it while it runs", () -> use(TestBench.LAPTOP, LAPTOP_EDGE), () -> !laptopIs(LaptopBlock.OPEN) && !computer().lit && laptopIs(DeskBlock.ON), 60);
        pause(12);
        step("open it again", () -> use(TestBench.LAPTOP, SHUT_TOP), () -> computer().lit, 60);
        command("clear; echo laptop-files > /root/note; echo still here");
        step("it kept running", () -> {}, () -> text().contains("still here"), 40);
        hold(new ItemStack(AtRf.SCREWDRIVER.get()));
        step("the screwdriver does nothing while it is open", () -> use(TestBench.LAPTOP, LAPTOP_KEYS), null, 6);
        step("not turned over", () -> {}, () -> !laptopIs(LaptopBlock.FLIPPED), 2);

        // Battery
        step("run the battery down to 5 %", () -> server(level -> battery(level).set(AtRf.CHARGE, 2400)), () -> ((LaptopBlockEntity) computer()).batteryLow(), 60);
        step("pull the lever for redstone power", () -> click(TestBench.LAPTOP_LEVER, Direction.SOUTH), () -> ((LaptopBlockEntity) computer()).charging(), 60);
        step("it charges", () -> {}, () -> ((LaptopBlockEntity) computer()).percent() > 8, 400);
        picture("65-charging");
        step("lever off again", () -> click(TestBench.LAPTOP_LEVER, Direction.SOUTH), () -> !((LaptopBlockEntity) computer()).onMains(), 60);
        step("nearly empty, so it shuts down by itself", () -> server(level -> battery(level).set(AtRf.CHARGE, 1300)), () -> !laptopIs(DeskBlock.ON), 900);
        step("empty", () -> server(level -> battery(level).set(AtRf.CHARGE, 0)), () -> ((LaptopBlockEntity) computer()).percent() == 0, 60);
        emptyHand();
        step("it doesn't start without power", () -> use(TestBench.LAPTOP, LAPTOP_BUTTON), null, 20);
        step("still off", () -> {}, () -> !laptopIs(DeskBlock.ON), 2);
        step("shut it", () -> use(TestBench.LAPTOP, LAPTOP_EDGE), () -> !laptopIs(LaptopBlock.OPEN), 40);

        // Inside
        pause(12);
        view(0.5, -59.6, -3.6, 180, 50);
        hold(new ItemStack(AtRf.SCREWDRIVER.get()));
        step("the radio stick comes off", () -> server(level -> level.destroyBlock(TestBench.SDR, false)), () -> computer().cable(ComputerBlockEntity.USB) == null, 40);
        step("turn it over", () -> use(TestBench.LAPTOP, SHUT_TOP), () -> laptopIs(LaptopBlock.FLIPPED), 40);
        pause(3);
        picture("66-turning-over");
        pause(14);
        picture("67-bottom");
        emptyHand();
        step("the cover is held by screws", () -> use(TestBench.LAPTOP, COVER), null, 6);
        step("shut", () -> {}, () -> !laptopIs(LaptopBlock.COVER_OPEN), 2);
        hold(new ItemStack(AtRf.SCREWDRIVER.get()));
        step("loosen its left screw", () -> use(TestBench.LAPTOP, LaptopBlock.SCREWS[0]), () -> computer().screwOut(0), 40);
        step("loosen its right screw", () -> use(TestBench.LAPTOP, LaptopBlock.SCREWS[1]), () -> computer().screwsOut(), 40);
        pause(5);
        picture("68-laptop-screws");
        emptyHand();
        step("open the cover", () -> use(TestBench.LAPTOP, COVER), () -> laptopIs(LaptopBlock.COVER_OPEN), 40);
        pause(14);
        picture("69-inside-laptop");
        step("take the battery", () -> use(TestBench.LAPTOP, top(Slot.LAPTOP_BATTERY)), () -> computer().part(Slot.LAPTOP_BATTERY).isEmpty(), 40);
        emptyHand();
        step("take the disk", () -> use(TestBench.LAPTOP, top(Slot.LAPTOP_DISK)), () -> computer().part(Slot.LAPTOP_DISK).isEmpty() && GAME.player.getMainHandItem().is(item(Part.SEAGRAVEL_PEBBLE_40)), 40);
        picture("70-laptop-part-leaving");
        pause(10);
        picture("71-laptop-empty");
        step("put the disk back", () -> use(TestBench.LAPTOP, top(Slot.LAPTOP_DISK)), () -> !computer().part(Slot.LAPTOP_DISK).isEmpty(), 40);
        hold(AtRf.stack(Part.KINGSTONE_32));
        step("desktop memory doesn't fit", () -> use(TestBench.LAPTOP, top(Slot.LAPTOP_RAM2)), null, 6);
        step("slot is empty", () -> {}, () -> computer().part(Slot.LAPTOP_RAM2).isEmpty(), 2);
        hold(AtRf.stack(Part.MINECRON_SLIM_32));
        step("laptop memory does", () -> use(TestBench.LAPTOP, top(Slot.LAPTOP_RAM2)), () -> computer().part(Slot.LAPTOP_RAM2).is(item(Part.MINECRON_SLIM_32)), 40);
        hold(AtRf.stack(Part.TOSHIBAMBOO_PA24));
        step("fit a full battery", () -> use(TestBench.LAPTOP, top(Slot.LAPTOP_BATTERY)), () -> ((LaptopBlockEntity) computer()).percent() == 100, 40);
        emptyHand();
        step("close the cover", () -> use(TestBench.LAPTOP, LaptopBlock.COVER_UP.getCenter()), () -> !laptopIs(LaptopBlock.COVER_OPEN), 40);
        step("it stays over while the screws are loose", () -> use(TestBench.LAPTOP, BOTTOM), null, 6);
        step("still over", () -> {}, () -> laptopIs(LaptopBlock.FLIPPED), 2);
        hold(new ItemStack(AtRf.SCREWDRIVER.get()));
        step("tighten its left screw", () -> use(TestBench.LAPTOP, LaptopBlock.SCREWS[0]), () -> !computer().screwOut(0), 40);
        step("tighten its right screw", () -> use(TestBench.LAPTOP, LaptopBlock.SCREWS[1]), () -> !computer().screwOut(1), 40);
        emptyHand();
        step("turn it back", () -> use(TestBench.LAPTOP, BOTTOM), () -> !laptopIs(LaptopBlock.FLIPPED), 40);
        pause(16);
        view(0.5, -60, -2.9, 180, 25);
        step("open it once more", () -> use(TestBench.LAPTOP, SHUT_TOP), () -> laptopIs(LaptopBlock.OPEN), 40);

        // Cables
        step("the radio stick again", () -> server(level -> {
            level.setBlockAndUpdate(TestBench.SDR, AtRf.GEAR.get(Gear.NETHERELEC_SDR).get().defaultBlockState());
            ((ComputerBlockEntity) level.getBlockEntity(TestBench.LAPTOP)).plug(ComputerBlockEntity.USB, TestBench.SDR);
        }), () -> computer().cable(ComputerBlockEntity.USB) != null, 40);
        plug("a monitor for the laptop", AtRf.DISPLAY_CABLE.get(), AIMED, new Vec3(8, 6, 8), TestBench.LAPTOP, LAPTOP_KEYS, () -> AIMED.equals(computer().cable(ComputerBlockEntity.DISPLAY)));
        emptyHand();
        step("start it on the new battery", () -> use(TestBench.LAPTOP, LAPTOP_BUTTON), () -> text().contains("49152 KB"), 400);
        prompt("prompt with more memory", () -> {}, "minestone:~#", 1600);
        command("clear; cat note");
        step("its files are still there", () -> {}, () -> text().contains("laptop-files"), 40);
        view(1.2, -59.2, -2.6, 200, 20);
        picture("72-laptop-and-monitor");
        view(2.35, -60, -4.6, -141, 40);
        picture("72b-external-monitor");
        view(-1.6, -58.4, -7.2, -25, 35);
        picture("73-laptop-behind");
        view(0.5, -60, -2.9, 180, 25);
        hold(new ItemStack(AtRf.SCREWDRIVER.get()));
        step("shut it with a cable in", () -> {
            take(ItemStack.EMPTY);
            use(TestBench.LAPTOP, LAPTOP_EDGE);
        }, () -> !laptopIs(LaptopBlock.OPEN), 40);
        step("the monitor still shows it", () -> {}, () -> GAME.level.getBlockEntity(AIMED) instanceof DeskBlockEntity desk && desk.lit, 40);
        step("break the running laptop", () -> server(level -> level.destroyBlock(TestBench.LAPTOP, true)), () -> dropped(AtRf.LAPTOP_ITEM.get()) == 1, 60);
        step("put it back", () -> {
            take(GAME.level.getEntitiesOfClass(ItemEntity.class, new AABB(TestBench.LAPTOP).inflate(6)).stream().map(ItemEntity::getItem).filter(i -> i.is(AtRf.LAPTOP_ITEM)).findFirst().orElseThrow().copy());
            click(TestBench.LAPTOP.below(), new Vec3(0.5, 1, 0.5), Direction.UP);
        }, () -> computer() != null, 60);
        emptyHand();
        step("open the moved laptop", () -> use(TestBench.LAPTOP, SHUT_TOP), () -> laptopIs(LaptopBlock.OPEN), 40);
        prompt("start the moved laptop", () -> use(TestBench.LAPTOP, LAPTOP_BUTTON), "minestone:~#", 1600);
        command("clear; cat note; free -m");
        step("its files came along", () -> {}, () -> text().contains("laptop-files"), 40);
        step("take the battery out while it runs", () -> server(level -> ((ComputerBlockEntity) level.getBlockEntity(TestBench.LAPTOP)).part(Slot.LAPTOP_BATTERY).setCount(0)), () -> !laptopIs(DeskBlock.ON), 60);
    }

    private static ItemStack battery(ServerLevel level) {
        return ((ComputerBlockEntity) level.getBlockEntity(TestBench.LAPTOP)).part(Slot.LAPTOP_BATTERY);
    }

    private static void tick(ClientTickEvent.Post event) {
        if (!planned) {
            planned = true;
            if (Files.exists(GAME.gameDirectory.toPath().resolve("old-world"))) oldWorld();
            else plan();
        }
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

    /** Every frame that is drawn while something moves goes into a row of pictures, to look at the motion. */
    private static void film(String name, Runnable action, int ticks) {
        step("film " + name, () -> {
            filmName = name;
            filmFrame = 0;
            action.run();
        }, null, ticks);
        step("cut", () -> filmName = null, null, 1);
    }

    private static String filmName;
    private static int filmFrame;

    private static void film() {
        if (filmName == null || filmFrame > 60) return;
        new java.io.File(GAME.gameDirectory, "screenshots").mkdirs();
        final var target = GAME.getMainRenderTarget();
        try (NativeImage all = Screenshot.takeScreenshot(target); NativeImage small = new NativeImage(all.getWidth() / 2, all.getHeight() / 2, false)) {
            all.resizeSubRectTo(0, 0, all.getWidth(), all.getHeight(), small);
            small.writeToFile(new java.io.File(GAME.gameDirectory, "screenshots/film-%s-%02d.png".formatted(filmName, filmFrame++)));
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static void picture(String name) {
        step("picture " + name, () -> Screenshot.grab(GAME.gameDirectory, name + ".png", GAME.getMainRenderTarget(), message -> {}), null, 2);
    }

    /** Waits for the command line. A desktop that comes up first is left with F10. */
    private static void prompt(String name, Runnable action, String text, int timeout) {
        step(name, () -> {
            action.run();
            leaveDesktop = 0;
        }, () -> {
            if (computer() != null && computer().screen.graphics() && leaveDesktop++ % 60 == 20) PacketDistributor.sendToServer(new KeysPayload(computer().keyboardAt(), "\033[21~".getBytes()));
            return text().contains(text) && !computer().screen.graphics();
        }, timeout);
    }

    private static int leaveDesktop;
    private static String missing;

    private static void press(int x, int y, boolean down) {
        step("mouse", () -> ((KeyboardScreen) GAME.screen).press(x, y, down), null, 2);
    }

    private static void clickDots(int x, int y) {
        press(x, y, true);
        press(x, y, false);
    }

    private static void doubleClick(int x, int y) {
        clickDots(x, y);
        clickDots(x, y);
    }

    private static void desktop() {
        emptyHand();
        step("start the computer", () -> use(TestBench.COMPUTER, BUTTON), () -> computer().lit, 60);
        step("the desktop appears", () -> {}, () -> computer().screen.graphics(), 1600);
        pause(60);
        picture("b0-desktop-in-world");
        step("lean in", () -> use(TestBench.COMPUTER, HIGH_SCREEN), () -> GAME.screen instanceof DeskScreen, 40);
        pause(12);
        press(300, 200, false);
        picture("b1-desktop-lean");
        doubleClick(40, 30);
        pause(60);
        picture("b2-files");
        clickDots(200, 61);
        pause(20);
        step("type a name", () -> type("plans\r"), null, 40);
        picture("b3-new-folder");
        doubleClick(40, 160);
        pause(100);
        step("ask for the new folder", () -> type("ls -d plans && lamp\r"), null, 60);
        picture("b4-terminal");
        leave();
        sneak(true);
        step("full screen", () -> use(TestBench.COMPUTER, HIGH_SCREEN), () -> GAME.screen instanceof ComputerScreen, 40);
        press(300, 300, false);
        press(320, 48, true);
        press(330, 100, true);
        press(330, 180, true);
        press(330, 180, false);
        pause(20);
        picture("b5-full-screen-moved");
        leave();
        sneak(false);
        prompt("back to the command line", () -> {}, "minestone:~#", 200);
        command("clear; ls");
        step("the folder is there", () -> {}, () -> text().contains("plans"), 2);
        picture("b6-text-again");
        step("the desktop comes back", () -> type("exit\r"), () -> computer().screen.graphics(), 200);
        step("hold the power button", () -> use(TestBench.COMPUTER, BUTTON), () -> !computer().lit, 200);
        step("the picture is gone", () -> {}, () -> !computer().screen.graphics(), 40);
        step("fit a 3D card", () -> server(level -> {
            final DeskBlockEntity desk = (DeskBlockEntity) level.getBlockEntity(TestBench.COMPUTER);
            desk.setPart(desk.videoSlot(), AtRf.stack(Part.MVIDIBLOC_RIVET));
        }), null, 10);
        step("start it with the 3D card", () -> use(TestBench.COMPUTER, BUTTON), () -> computer().lit, 60);
        step("the desktop appears again", () -> {}, () -> computer().screen.graphics(), 1600);
        pause(60);
        step("lean in again", () -> use(TestBench.COMPUTER, HIGH_SCREEN), () -> GAME.screen instanceof DeskScreen, 40);
        doubleClick(40, 350);
        pause(160);
        picture("b7-caves");
        leave();
        picture("b8-caves-in-world");
        step("hold the power button again", () -> use(TestBench.COMPUTER, BUTTON), () -> !computer().lit, 200);
    }

    private static CabledBlockEntity cabled(BlockPos pos) {
        return (CabledBlockEntity) GAME.level.getBlockEntity(pos);
    }

    private static CableRoute route(BlockPos pos, int cable) {
        final CableRoute route = cabled(pos).route(cable);
        return route == null ? CableRoute.AUTOMATIC : route;
    }

    /** Hub, phone, sound, and cables that find their way or go where the player says. */
    /** Looks through the creative tab, where a banner stands above the items of each brand. */
    /** Looks straight at a plug, a little from above. */
    private static void lookAt(String name, java.util.function.Supplier<CableRoute.Plug> plug) {
        lookAt(name, plug, 8);
    }

    private static void lookAt(String name, java.util.function.Supplier<CableRoute.Plug> plug, int ticks) {
        step("look at " + name, () -> {
            final var at = plug.get();
            final Vec3 middle = at.at().add(at.way().scale(0.05)), eye = middle.add(at.way().scale(0.2)).add(0, 0.9, 1.1), way = middle.subtract(eye);
            GAME.player.getAbilities().flying = true;
            GAME.player.moveTo(eye.x, eye.y - GAME.player.getEyeHeight(), eye.z, (float) Math.toDegrees(Math.atan2(-way.x, way.z)), (float) -Math.toDegrees(Math.atan2(way.y, Math.hypot(way.x, way.z))));
        }, null, ticks);
    }

    private static void rightClick() {
        net.minecraft.client.KeyMapping.click(GAME.options.keyUse.getKey());
    }

    /** What the worst picture of a held cable took, in ms, from then on. */
    private static double slowest() {
        try {
            final var field = Class.forName("kompsos.atrf.client.CableShape").getDeclaredField("slowest");
            field.setAccessible(true);
            final double was = field.getDouble(null);
            field.setDouble(null, 0);
            return was;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Takes plugs out by clicking on them, and holds a cable while looking far away. */
    private static void pulling() {
        step("back to the first computer", () -> subject = TestBench.COMPUTER, null, 1);
        emptyHand();
        lookAt("the plug in the lamp port", () -> computer().farEnd(0));
        picture("23-plug-aimed");
        step("click it", SelfTest::rightClick, () -> computer().cable(0) == null && GAME.player.getMainHandItem().has(AtRf.CABLE_START), 40);
        picture("23b-plug-held");
        step("plug it in again", () -> click(TestBench.LAMP_PORT, GAME.level.getBlockState(TestBench.LAMP_PORT).getValue(SerialPortBlock.FACING)), () -> TestBench.LAMP_PORT.equals(computer().cable(0)), 40);
        emptyHand();
        lookAt("the plug in the computer", () -> computer().plug(0));
        step("click it", SelfTest::rightClick, () -> computer().cable(0) == null && GAME.player.getMainHandItem().has(AtRf.CABLE_START), 40);
        step("plug it in again", () -> use(TestBench.COMPUTER, CASE_FRONT), () -> TestBench.LAMP_PORT.equals(computer().cable(0)), 40);
        emptyHand();
        sneak(true);
        lookAt("the plug in the lamp port", () -> computer().farEnd(0), 1); // Sneaking goes down while flying.
        step("sneak and click it", SelfTest::rightClick, () -> computer().cable(0) == null, 40);
        step("the cable is whole again", () -> {}, () -> !GAME.player.getMainHandItem().has(AtRf.CABLE_START), 10);
        sneak(false);
        hold(new ItemStack(AtRf.SERIAL_CABLE.get()));
        view(3.2, -58.4, 3.2, 135, 30);
        step("hold one end", () -> click(TestBench.LAMP_PORT, GAME.level.getBlockState(TestBench.LAMP_PORT).getValue(SerialPortBlock.FACING)), () -> GAME.player.getMainHandItem().has(AtRf.CABLE_START), 40);
        step("start to measure", SelfTest::slowest, null, 1);
        for (int i = 0; i < 12; i++) {
            final int turn = i;
            step("look around, also far away", () -> {
                GAME.player.setYRot(135 + turn * 30);
                GAME.player.setXRot(turn % 3 == 0 ? 1 : turn % 3 == 1 ? -20 : 12);
            }, null, 8);
        }
        picture("23c-held-far");
        step("no picture took long", () -> {}, () -> {
            final double ms = slowest();
            RESULTS.add("Slowest held cable: %.1f ms".formatted(ms));
            return ms > 0 && ms < 30;
        }, 1);
        emptyHand();
        plugSerial("lamp", TestBench.LAMP_PORT, 0);
        emptyHand();
    }

    /** Where the new radios stand for their check. */
    private static final BlockPos ROW = new BlockPos(14, -60, -14);

    private static void gearAt(BlockPos pos, Gear gear) {
        server(level -> level.setBlockAndUpdate(pos, AtRf.GEAR.get(gear).get().defaultBlockState().setValue(GearBlock.FACING, Direction.SOUTH)));
    }

    private static void joint(String name, CableItem cable, BlockPos from, int socket, BlockPos to, int other) {
        hold(new ItemStack(cable));
        step("cable for the " + name, () -> click(from, Direction.SOUTH), () -> GAME.player.getMainHandItem().has(AtRf.CABLE_START), 20);
        step("plug in the " + name, () -> click(to, Direction.SOUTH), () -> !GAME.player.getMainHandItem().has(AtRf.CABLE_START) && java.util.stream.IntStream.range(0, cabled(from).sockets()).anyMatch(i -> to.equals(cabled(from).cable(i))), 40);
    }

    /** From a Morse paddle through a CB radio and all boxes to an antenna on a wall, and to a scanner that finds it by itself. */
    private static void gears() {
        final BlockPos paddle = ROW.west(), cb = ROW, amplifier = ROW.east(), tuner = ROW.east(2), box = ROW.east(3), scanner = ROW.east(5), speaker = ROW.east(6), mobile = ROW.east(7);
        final BlockPos telescope = new BlockPos(ROW.getX() + 2, -58, ROW.getZ() - 1), ears = telescope.east(2), dipole = telescope.east(4);
        step("a wall", () -> server(level -> {
            for (int x = -2; x < 9; x++) for (int y = 0; y < 4; y++) level.setBlockAndUpdate(ROW.offset(x, y, -2), Blocks.SMOOTH_STONE.defaultBlockState());
        }), null, 10);
        step("put everything down", () -> {
            gearAt(paddle, Gear.VIBROBLOCK_PADDLE);
            gearAt(cb, Gear.MIDLANTERN_CB);
            gearAt(amplifier, Gear.AMETHYTRON_AMPLIFIER);
            gearAt(tuner, Gear.AMETHYTRON_TUNER);
            gearAt(box, Gear.AMETHYTRON_SWITCH);
            gearAt(scanner, Gear.REDSTONE_SHACK_SCANNER);
            gearAt(speaker, Gear.REDSTONE_SHACK_SPEAKER);
            gearAt(mobile, Gear.ICOAL_MOBILE);
        }, () -> GAME.level.getBlockEntity(mobile) instanceof RadioBlockEntity, 40);
        view(ROW.getX() + 3.5, -60, ROW.getZ() + 2.4, 180, 0);
        final java.util.Map<BlockPos, Gear> walls = new java.util.LinkedHashMap<>();
        walls.put(telescope, Gear.REDSTONE_SHACK_TELESCOPE);
        walls.put(ears, Gear.REDSTONE_SHACK_RABBIT_EARS);
        walls.put(dipole, Gear.CACTUSCRAFT_DIPOLE);
        walls.forEach((at, gear) -> {
            hold(new ItemStack(AtRf.GEAR_ITEMS.get(gear).get()));
            step("hang up the " + gear, () -> click(at.north(), Direction.SOUTH), () -> GAME.level.getBlockEntity(at) instanceof kompsos.atrf.block.AntennaBlockEntity && is(at, GearBlock.WALL), 40);
        });
        joint("paddle", AtRf.AUDIO_CABLE.get(), paddle, 0, cb, 0);
        joint("amplifier", AtRf.ANTENNA_CABLE.get(), cb, 0, amplifier, 0);
        joint("tuner", AtRf.ANTENNA_CABLE.get(), amplifier, 1, tuner, 0);
        joint("switch", AtRf.ANTENNA_CABLE.get(), tuner, 1, box, 0);
        joint("telescope", AtRf.ANTENNA_CABLE.get(), box, 1, telescope, 0);
        joint("rabbit ears", AtRf.ANTENNA_CABLE.get(), box, 2, ears, 0);
        joint("scanner", AtRf.ANTENNA_CABLE.get(), scanner, 0, dipole, 0);
        joint("speaker", AtRf.AUDIO_CABLE.get(), scanner, 1, speaker, 0);
        emptyHand();
        view(ROW.getX() + 3.5, -60, ROW.getZ() + 2.4, 180, 0);
        final kompsos.atrf.block.AntennaBlockEntity[] mast = new kompsos.atrf.block.AntennaBlockEntity[1];
        final int[] was = new int[1];
        picture("g1-telescope");
        step("pull the telescope out", () -> {
            mast[0] = gear(telescope);
            was[0] = mast[0].length();
            click(telescope, Direction.SOUTH);
        }, () -> mast[0].length() == was[0] + 1, 20);
        sneak(true);
        for (int i = 0; i < 4; i++) step("push it in", () -> click(telescope, Direction.SOUTH), null, 4);
        sneak(false);
        step("it is shorter", () -> {}, () -> mast[0].length() == was[0] - 3, 20);
        pause(20);
        picture("g2-telescope-short");
        step("switch everything on", () -> {
            for (BlockPos at : List.of(cb, scanner, mobile)) act(at, "power", 0);
            click(amplifier, Direction.SOUTH);
            click(tuner, Direction.SOUTH);
        }, () -> ((RadioBlockEntity) gear(cb)).on() && ((kompsos.atrf.block.FeedBlockEntity) gear(amplifier)).on() && ((kompsos.atrf.block.FeedBlockEntity) gear(tuner)).on(), 40);
        step("the radio has an antenna through all boxes", () -> {}, () -> ((RadioBlockEntity) gear(cb)).hasAntenna(), 40);
        step("the third one is empty", () -> {
            click(box, Direction.SOUTH);
            click(box, Direction.SOUTH);
        }, () -> ((kompsos.atrf.block.FeedBlockEntity) gear(box)).choice() == 2 && !((RadioBlockEntity) gear(cb)).hasAntenna(), 60);
        step("back to the first", () -> click(box, Direction.SOUTH), () -> ((RadioBlockEntity) gear(cb)).hasAntenna(), 60);
        step("a channel", () -> act(cb, "tune", 27_185), () -> ((RadioBlockEntity) gear(cb)).khz() == 27_185, 20);
        step("it stays in its band", () -> act(cb, "tune", 14_000), () -> ((RadioBlockEntity) gear(cb)).khz() == 26_965, 20);
        step("the channel again", () -> act(cb, "tune", 27_185), () -> ((RadioBlockEntity) gear(cb)).khz() == 27_185, 20);
        for (String side : new String[]{"dot", "dash", "dot"}) step(side, () -> use(paddle, new Vec3(side.equals("dot") ? 6 : 10, 2, 10)), null, 9);
        step("the radio sends", () -> {}, () -> ((RadioBlockEntity) gear(cb)).sending() && ((kompsos.atrf.block.FeedBlockEntity) gear(amplifier)).busy(), 20);
        picture("g3-sending");
        step("dash", () -> use(paddle, new Vec3(10, 2, 10)), null, 6);
        step("a channel between two others", () -> act(cb, "tune", 27_195), () -> ((RadioBlockEntity) gear(cb)).khz() == 27_185, 20);
        step("scan", () -> {
            act(cb, "power", 0); // It has to pass everything while there is nothing.
            act(scanner, "scan", 0);
        }, () -> ((RadioBlockEntity) gear(scanner)).khz() > 600_000 && ((RadioBlockEntity) gear(scanner)).searching(), 300);
        picture("g3-scanning");
        step("send all the time", () -> server(level -> {
            level.setBlockAndUpdate(cb.north(), Blocks.REDSTONE_BLOCK.defaultBlockState());
        }), null, 5);
        step("switch it on again", () -> act(cb, "power", 0), () -> ((RadioBlockEntity) gear(scanner)).khz() == 27_185 && !((RadioBlockEntity) gear(scanner)).searching(), 400);
        step("it hears something", () -> {}, () -> ((RadioBlockEntity) gear(scanner)).needle > 5, 60);
        step("the antenna fits as well as the meter says", () -> {}, () -> ((RadioBlockEntity) gear(cb)).swr() >= 1, 20);
        pause(210); // The amplifier's tubes
        step("the amplifier is warm", () -> {}, () -> ((kompsos.atrf.block.FeedBlockEntity) gear(amplifier)).warm(), 20);
        step("no antenna", () -> click(box, Direction.SOUTH), () -> ((RadioBlockEntity) gear(cb)).swr() > 0, 20);
        step("the third choice is empty", () -> click(box, Direction.SOUTH), () -> ((RadioBlockEntity) gear(cb)).swr() == RadioBlockEntity.NO_ANTENNA, 20);
        step("open the radio", () -> GearBlock.onOpen.accept(gear(cb)), () -> GAME.screen != null, 20);
        picture("g3-no-antenna");
        step("back", () -> GAME.screen.onClose(), null, 5);
        step("the first antenna", () -> click(box, Direction.SOUTH), () -> ((RadioBlockEntity) gear(cb)).sending(), 40);
        step("the scanner goes on when it is over", () -> server(level -> level.removeBlock(cb.north(), false)), () -> ((RadioBlockEntity) gear(scanner)).searching(), 200);
        step("scanning again stops it", () -> act(scanner, "scan", 0), () -> !((RadioBlockEntity) gear(scanner)).searching(), 20);
        step("back to the channel", () -> act(scanner, "tune", 27_185), null, 5);
        pause(30);
        picture("g4-all");
        for (int i = 0; i < 2; i++) {
            view(ROW.getX() + 1 + i * 5, -60.9 + 1, ROW.getZ() + 1.9, 180, 42);
            step("a dash", () -> {
                if (GAME.player.getX() < ROW.getX() + 3) use(paddle, new Vec3(10, 2, 10));
            }, null, 5);
            picture("g4-front-" + i);
        }
        view(ROW.getX() + 3.5, -60, ROW.getZ() + 2.4, 180, 0);
        for (BlockPos at : List.of(cb, scanner, mobile)) {
            step("open it", () -> GearBlock.onOpen.accept(gear(at)), () -> GAME.screen != null, 20);
            pause(10);
            picture("g5-" + at.getX());
            step("leave", () -> GAME.screen.onClose(), null, 5);
        }
        // A station for everyone
        final BlockPos sender = ROW.east(12), portable = ROW.east(14), voice = ROW.east(13).south(), mast2 = ROW.offset(12, 3, -2);
        step("a station", () -> {
            gearAt(sender, Gear.STONY_FM98);
            gearAt(portable, Gear.STONY_BOOMBOX);
            gearAt(voice, Gear.SHURESTONE_55);
            server(level -> {
                for (int y = 0; y < 3; y++) level.setBlockAndUpdate(mast2.below(y + 1), Blocks.SMOOTH_STONE.defaultBlockState());
            });
            gearAt(mast2, Gear.CACTUSCRAFT_WHIP);
            server(level -> {
                ((GearBlockEntity) level.getBlockEntity(sender)).plug(0, mast2);
                ((GearBlockEntity) level.getBlockEntity(sender)).plug(1, voice);
            });
        }, () -> GAME.level.getBlockEntity(portable) instanceof kompsos.atrf.block.BoomboxBlockEntity, 40);
        view(ROW.getX() + 13.5, -60, ROW.getZ() + 2.6, 180, 12);
        final java.util.function.Supplier<kompsos.atrf.block.BoomboxBlockEntity> music = () -> gear(portable);
        final java.util.function.Supplier<kompsos.atrf.block.BroadcasterBlockEntity> station = () -> gear(sender);
        step("the station sends", () -> use(sender, new Vec3(13, 4, 3)), () -> station.get().sending(), 40);
        step("another frequency", () -> use(sender, new Vec3(2.8, 3, 3)), () -> station.get().khz() == 98_300, 20);
        step("the scanner knows the mode by itself", () -> act(scanner, "tune", 98_300), () -> ((RadioBlockEntity) gear(scanner)).mode() == Air.Mode.WFM && ((RadioBlockEntity) gear(scanner)).meter() > 10, 60);
        step("the portable radio", () -> use(portable, new Vec3(8, 3, 5)), () -> music.get().on(), 20);
        step("it has medium wave", () -> use(portable, new Vec3(12.2, 6.6, 5)), () -> !music.get().fm() && music.get().khz() == 1000, 20);
        step("back to FM", () -> use(portable, new Vec3(12.2, 6.6, 5)), () -> music.get().fm(), 20);
        step("the same frequency", () -> use(portable, new Vec3(2, 6.6, 5)), () -> music.get().khz() == 98_300, 20);
        picture("g7-station");
        view(ROW.getX() + 14.5, -60.9 + 1, ROW.getZ() + 1.7, 180, 45);
        picture("g7-portable");
        view(ROW.getX() + 12.5, -60.9 + 1, ROW.getZ() + 1.7, 180, 45);
        picture("g7-sender");
        view(ROW.getX() + 14.5, -58.6, ROW.getZ() - 1.4, 10, 45);
        picture("g7-behind");
        // All antennas, on their feet and on a wall
        final List<Gear> all = java.util.Arrays.stream(Gear.values()).filter(g -> g.antenna).toList();
        step("all antennas", () -> server(level -> {
            for (int i = 0; i < all.size(); i++) {
                final BlockPos foot = ROW.offset(i * 2 - 12, 0, 14);
                for (int y = 0; y < 5; y++) level.setBlockAndUpdate(foot.offset(0, y, -1), Blocks.POLISHED_DEEPSLATE.defaultBlockState());
                level.setBlockAndUpdate(foot.offset(0, 2, 0), AtRf.GEAR.get(all.get(i)).get().defaultBlockState().setValue(GearBlock.FACING, Direction.SOUTH).setValue(GearBlock.WALL, true));
                level.setBlockAndUpdate(foot.offset(0, 0, 4), AtRf.GEAR.get(all.get(i)).get().defaultBlockState().setValue(GearBlock.FACING, Direction.SOUTH));
            }
        }), null, 40);
        for (int i = 0; i < 4; i++) {
            view(ROW.getX() - 9 + i * 8, -58.4, ROW.getZ() + 24, 180, 6);
            picture("g6-antennas-" + i);
        }
    }

    /** The largest pictures, and a computer full of new parts. */
    private static void parts() {
        step("fit new parts", () -> server(level -> {
            final DeskBlockEntity desk = (DeskBlockEntity) level.getBlockEntity(TestBench.COMPUTER);
            desk.setPart(desk.videoSlot(), AtRf.stack(Part.MVIDIBLOC_TNT));
            desk.setPart(Slot.CPU, AtRf.stack(Part.OCS_SHARD_5X_133));
        }), null, 10);
        emptyHand();
        view(0.5, -60, -2.2, 0, 12);
        step("start the computer", () -> use(TestBench.COMPUTER, BUTTON), () -> computer().lit, 60);
        step("the desktop appears", () -> {}, () -> computer().screen.graphics(), 1600);
        pause(60);
        picture("p0-desktop-in-world");
        sneak(true);
        step("full screen", () -> use(TestBench.COMPUTER, HIGH_SCREEN), () -> GAME.screen instanceof ComputerScreen, 40);
        pause(20);
        picture("p1-desktop-1024");
        leave();
        sneak(false);
        step("hold the power button", () -> use(TestBench.COMPUTER, BUTTON), () -> !computer().lit, 200);
    }

    private static void shelves() {
        step("open the creative tab", () -> {
            GAME.setScreen(new CreativeModeInventoryScreen(GAME.player, GAME.level.enabledFeatures(), true));
            try {
                final var select = CreativeModeInventoryScreen.class.getDeclaredMethod("selectTab", CreativeModeTab.class);
                select.setAccessible(true);
                select.invoke(GAME.screen, BuiltInRegistries.CREATIVE_MODE_TAB.get(AtRf.id("main")));
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }, () -> GAME.screen instanceof CreativeModeInventoryScreen screen && BrandShelf.is(screen.getMenu().slots.getFirst().getItem()), 20);
        step("every shelf starts on the left", () -> {}, () -> {
            final var items = ((CreativeModeInventoryScreen) GAME.screen).getMenu().items;
            return items.size() % 9 == 0 && IntStream.range(0, items.size()).allMatch(i -> BrandShelf.starts(items.get(i)) == null || i % 9 == 0);
        }, 5);
        picture("ea-creative-tab");
        step("a brand", () -> shelfClick(b -> b.getMessage().getString().equals("Brands"), 0.5, 0.7), () -> shelf(0) != Brand.DELLSLATE, 10);
        picture("eb-creative-brand");
        for (String kind : new String[]{"Computers", "Computer parts", "Disks", "Network", "Radio", "Cameras", "Cables"}) {
            step("only " + kind, () -> shelfClick(b -> b.getMessage().getString().startsWith(kind), 0.5, 0.5), () -> shelf(0) != null, 10);
            step("still shelves", () -> {}, () -> ((CreativeModeInventoryScreen) GAME.screen).getMenu().items.size() % 9 == 0, 5);
            picture("ec-" + kind.toLowerCase(java.util.Locale.ROOT).replace(' ', '-'));
        }
        step("search", () -> "modem courier".chars().forEach(c -> GAME.screen.charTyped((char) c, 0)), () -> shelf(0) == Brand.COBBLE && ((CreativeModeInventoryScreen) GAME.screen).getMenu().items.size() == 18, 10);
        picture("ed-search");
        step("search for nothing", () -> "zz".chars().forEach(c -> GAME.screen.charTyped((char) c, 0)), () -> GAME.screen instanceof CreativeModeInventoryScreen screen && screen.getMenu().slots.getFirst().getItem().isEmpty(), 10);
        step("everything again", () -> shelfClick(b -> b.getMessage().getString().equals("Everything"), 0.5, 0.5), () -> shelf(0) == Brand.DELLSLATE, 10);
        step("close it", () -> GAME.setScreen(null), null, 5);
    }

    private static void shelfClick(java.util.function.Predicate<net.minecraft.client.gui.components.AbstractWidget> which, double x, double y) {
        for (var child : GAME.screen.children()) {
            if (child instanceof net.minecraft.client.gui.components.AbstractWidget widget && which.test(widget)) {
                GAME.screen.mouseClicked(widget.getX() + widget.getWidth() * x, widget.getY() + widget.getHeight() * y, 0);
                GAME.screen.mouseReleased(widget.getX() + widget.getWidth() * x, widget.getY() + widget.getHeight() * y, 0);
                return;
            }
        }
    }

    /** The brand whose banner is in a row of the creative tab. */
    private static Brand shelf(int row) {
        return GAME.screen instanceof CreativeModeInventoryScreen screen ? BrandShelf.starts(screen.getMenu().slots.get(row * 9).getItem()) : null;
    }

    private static void networkCables() {
        final BlockPos hub = TestBench.HUB, server = TestBench.SERVER, one = TestBench.COMPUTER, far = TestBench.SPREAD_CASE;
        step("look at the first computer", () -> subject = one, null, 1);
        view(1.5, -60, -2.6, 0, 20);
        plug("hub", AtRf.NETWORK_CABLE.get(), one, CASE_FRONT, hub, new Vec3(8, 3, 8), () -> hub.equals(computer().cable(ComputerBlockEntity.NETWORK)));
        plug("server", AtRf.NETWORK_CABLE.get(), hub, new Vec3(8, 3, 8), server, new Vec3(12, 2, 4), () -> hub.equals(cabled(server).cable(ComputerBlockEntity.NETWORK)));
        step("the cable finds its own way", () -> {}, () -> !route(server, ComputerBlockEntity.NETWORK).byHand(), 20);
        plug("a second one to the same hub", AtRf.NETWORK_CABLE.get(), server, new Vec3(12, 2, 4), hub, new Vec3(8, 3, 8), null);
        step("pulls the first one out", () -> {}, () -> cabled(server).cable(ComputerBlockEntity.NETWORK) == null && cabled(hub).cable(1) == null, 20);
        plug("server again", AtRf.NETWORK_CABLE.get(), hub, new Vec3(8, 3, 8), server, new Vec3(12, 2, 4), () -> hub.equals(cabled(server).cable(ComputerBlockEntity.NETWORK)));

        hold(new ItemStack(AtRf.NETWORK_CABLE.get()));
        step("lay cables by hand", () -> GAME.gameMode.useItem(GAME.player, InteractionHand.MAIN_HAND), null, 5);
        step("start at the laptop", () -> use(TestBench.LAPTOP, new Vec3(8, 1, 8)), null, 5);
        for (int[] at : new int[][]{{2, -5}, {2, -3}, {3, -2}}) {
            step("a point on the floor", () -> click(new BlockPos(at[0], -61, at[1]), new Vec3(0.5, 1, 0.5), Direction.UP), null, 4);
        }
        view(-0.5, -58.6, -2, -100, 40);
        picture("c0-cable-in-hand");
        sneak(true);
        step("take the last point away", () -> click(new BlockPos(3, -61, -2), new Vec3(0.5, 1, 0.5), Direction.UP), null, 5);
        sneak(false);
        step("to the hub", () -> click(hub, new Vec3(0.5, 0.2, 0.5), Direction.UP), () -> hub.equals(cabled(TestBench.LAPTOP).cable(ComputerBlockEntity.NETWORK)), 40);
        step("it goes where it was laid", () -> {}, () -> route(TestBench.LAPTOP, ComputerBlockEntity.NETWORK).byHand() && route(TestBench.LAPTOP, ComputerBlockEntity.NETWORK).pins().size() == 2, 10);
        hold(new ItemStack(AtRf.NETWORK_CABLE.get()));
        step("back to automatic", () -> GAME.gameMode.useItem(GAME.player, InteractionHand.MAIN_HAND), null, 5);

        plug("phone line", AtRf.PHONE_CABLE.get(), TestBench.JACK, new Vec3(8, 8, 15), far, CASE_FRONT, () -> TestBench.JACK.equals(cabled(far).cable(ComputerBlockEntity.PHONE)));
        view(3, -58.6, 1.6, -90, 40);
        plug("phone line of the server", AtRf.PHONE_CABLE.get(), server, new Vec3(12, 2, 4), TestBench.SERVER_JACK, new Vec3(8, 8, 15), () -> TestBench.SERVER_JACK.equals(cabled(server).cable(ComputerBlockEntity.PHONE)));
        emptyHand();
        view(3.4, -57.6, 4.2, 160, 38);
        picture("c1-cables-behind");
        view(6.2, -57.8, 4.4, 145, 38);
        picture("c2-server-cables");
        view(0.5, -56.8, -1.2, -60, 50);
        picture("c3-cables-above");
        view(1.4, -58.9, 1.5, 90, 28);
        picture("c4-close");

    }

    private static void network() {
        networkCables();
        final BlockPos hub = TestBench.HUB, server = TestBench.SERVER, one = TestBench.COMPUTER, far = TestBench.SPREAD_CASE;
        view(0.5, -60, -2.2, 0, 12);
        step("start the first computer", () -> {
            if (!is(one, DeskBlock.ON)) use(one, BUTTON);
        }, () -> is(one, DeskBlock.ON), 60);
        step("start the server", () -> {
            if (!is(server, DeskBlock.ON)) use(server, Chassis.NETHERSERVER_LC.button.getCenter().with(Direction.Axis.Z, 4));
        }, null, 10);
        prompt("first computer", () -> {}, "minestone:~#", 2000);
        step("start the server for sure", () -> {
            if (!is(server, DeskBlock.ON)) server(level -> ((ComputerBlockEntity) level.getBlockEntity(server)).pressPower());
        }, () -> is(server, DeskBlock.ON), 60);
        command("clear; hardware");
        picture("c5-hardware");
        step("play a song", () -> {
            ComputerSound.heard = 0;
            type("clear; play lantern\r");
        }, () -> ComputerSound.heard > 60, 300);
        step("look at the server", () -> subject = server, null, 1);
        prompt("server", () -> {}, ":~#", 2400);
        command("clear; system name library; files share; echo the list of books > /srv/files/books");
        step("back to the first", () -> subject = one, null, 1);
        pause(40);
        command("clear; network; ping -c 2 library; files library; files library get books; cat books");
        step("the file came over the network", () -> {}, () -> text().contains("the list of books") && text().contains("2 packets received"), 5);
        picture("c6-network");

        step("the desktop", () -> type("exit\r"), () -> computer().screen.graphics(), 400);
        step("lean in", () -> use(one, HIGH_SCREEN), () -> GAME.screen instanceof DeskScreen, 40);
        pause(20);
        doubleClick(40, 414);
        pause(80);
        picture("c7-network-window");
        clickDots(110, 95);
        pause(120);
        picture("c8-shared-files");
        leave();
        step("hold the power button", () -> use(one, BUTTON), () -> !is(one, DeskBlock.ON), 200);

        step("the computer with the modem", () -> subject = far, null, 1);
        step("it has a monitor and a keyboard", () -> server(level -> { // Already plugged in when the separate pieces were tried before.
            final CabledBlockEntity desk = (CabledBlockEntity) level.getBlockEntity(far);
            if (desk.cable(ComputerBlockEntity.DISPLAY) == null) desk.plug(ComputerBlockEntity.DISPLAY, TestBench.SPREAD_MONITOR);
            if (desk.cable(ComputerBlockEntity.KEYBOARD) == null) desk.plug(ComputerBlockEntity.KEYBOARD, TestBench.SPREAD_KEYBOARD);
        }), () -> cabled(far).cable(ComputerBlockEntity.KEYBOARD) != null, 40);
        step("start it", () -> {
            if (!is(far, DeskBlock.ON)) use(far, BUTTON);
        }, () -> is(far, DeskBlock.ON), 60);
        prompt("its prompt", () -> {}, "minestone:~#", 2000);
        step("read the number of the server", () -> server(level -> phone = ((JackBlockEntity) level.getBlockEntity(TestBench.SERVER_JACK)).number()), () -> phone != null, 40);
        step("dial it", () -> type("clear; dial " + phone + "\r"), () -> text().contains("Connected"), 1200);
        command("clear; network; files library");
        step("the server is on the line", () -> {}, () -> text().contains("books"), 5);
        picture("c9-dialed");
        step("switch it off", () -> type("poweroff\r"), () -> !is(far, DeskBlock.ON), 600);
        step("the server too", () -> server(level -> ((ComputerBlockEntity) level.getBlockEntity(server)).pressPower()), null, 60);
        sneak(true);
        step("pull a cable out of the hub", () -> click(hub, new Vec3(0.5, 0.2, 0.5), Direction.UP), () -> cabled(hub).cable(2) == null && cabled(TestBench.LAPTOP).cable(ComputerBlockEntity.NETWORK) == null, 40);
        sneak(false);
        step("break the hub", () -> server(level -> level.destroyBlock(hub, true)), () -> cabled(server).cable(ComputerBlockEntity.NETWORK) == null && cabled(one).cable(ComputerBlockEntity.NETWORK) == null, 40);
        step("every cable drops once", () -> {}, () -> dropped(AtRf.NETWORK_CABLE.get()) >= 3, 40);
        step("back", () -> subject = one, null, 1);
        view(0.5, -60, -2.2, 0, 12);
    }

    private static volatile String phone;

    private static void view(double x, double y, double z, float yaw, float pitch) {
        step("look", () -> {
            GAME.player.getAbilities().flying = true;
            GAME.player.moveTo(x, y, z, yaw, pitch);
        }, null, 12);
        step("nothing is in the way there", () -> {}, () -> GAME.player.distanceToSqr(x, y, z) < 0.25, 2);
    }

    private static void server(Consumer<ServerLevel> action) {
        GAME.getSingleplayerServer().execute(() -> action.accept(GAME.getSingleplayerServer().overworld()));
    }

    /** Crafts everything with the first item that fits each ingredient, and looks for recipes in each other's way. */
    private static void checkRecipes(ServerLevel level) {
        final List<String> wrong = new ArrayList<>();
        final List<Item> made = new ArrayList<>();
        for (var holder : level.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING)) {
            if (!holder.id().getNamespace().equals(AtRf.ID) || !(holder.value() instanceof ShapedRecipe recipe)) continue;
            final List<ItemStack> grid = recipe.getIngredients().stream().map(i -> i.isEmpty() ? ItemStack.EMPTY : i.getItems().length == 0 ? new ItemStack(Blocks.BARRIER) : i.getItems()[0]).toList();
            final var input = CraftingInput.of(recipe.getWidth(), recipe.getHeight(), grid);
            final var found = level.getRecipeManager().getRecipesFor(RecipeType.CRAFTING, input, level);
            if (found.size() != 1 || !found.getFirst().id().equals(holder.id())) wrong.add(holder.id() + " gives " + found.stream().map(f -> f.id().toString()).toList());
            made.add(recipe.assemble(input, level.registryAccess()).getItem());
        }
        for (Item item : BuiltInRegistries.ITEM) {
            if (BuiltInRegistries.ITEM.getKey(item).getNamespace().equals(AtRf.ID) && !made.contains(item) && item != AtRf.PHOTO_ITEM.get() && item != AtRf.PAGE_ITEM.get() && item != AtRf.BRAND_BANNER.get() && item != AtRf.LOGO.get()) wrong.add(item + " can't be made");
            if (Brand.of(item) == null && BuiltInRegistries.ITEM.getKey(item).getNamespace().equals(AtRf.ID) && item != AtRf.BRAND_BANNER.get() && item != AtRf.LOGO.get()) wrong.add(item + " has no brand");
            for (Component line : new ItemStack(item).getTooltipLines(Item.TooltipContext.EMPTY, null, TooltipFlag.NORMAL)) {
                if (line.getString().contains("tooltip.atrf") || line.getString().contains("item.atrf") || line.getString().contains("block.atrf")) wrong.add(item + " says " + line.getString());
            }
        }
        recipes = wrong.isEmpty() ? "ok" : wrong.toString();
        if (!wrong.isEmpty()) RESULTS.add("Recipes: " + recipes);
    }

    private static <T extends GearBlockEntity> T gear(BlockPos pos) {
        return (T) GAME.level.getBlockEntity(pos);
    }

    private static String paper(BlockPos pos) {
        return String.join("\n", ((TeletypeBlockEntity) gear(pos)).lines());
    }

    private static void act(BlockPos pos, String what, int value) {
        final CompoundTag tag = new CompoundTag();
        tag.putString("do", what);
        tag.putInt("value", value);
        PacketDistributor.sendToServer(new GearPayload(pos, tag));
    }

    /** Text and a photo from one station to the other, then the same with a computer, and two computers over the air. */
    private static void radio() {
        final BlockPos a = TestBench.RADIO_A, b = TestBench.RADIO_B;
        final Vec3 power = new Vec3(13.5, 5, 3), oldPower = new Vec3(12.6, 2, 3.9);
        view(0.5, -59.4, -6.2, 180, 14);
        emptyHand();
        step("the stations are plugged in", () -> {}, () -> ((RadioBlockEntity) gear(a)).hasAntenna() && ((TeletypeBlockEntity) gear(TestBench.TELETYPE_B)).connected(), 40);
        view(-2.5, -60, -7.5, 180, 14);
        step("switch on the first radio", () -> use(a, power), () -> ((RadioBlockEntity) gear(a)).on(), 40);
        step("switch on the old one", () -> use(TestBench.RECEIVER, oldPower), () -> ((RadioBlockEntity) gear(TestBench.RECEIVER)).on(), 40);
        view(3.5, -60, -7.5, 180, 14);
        step("switch on the second radio", () -> use(b, power), () -> ((RadioBlockEntity) gear(b)).on(), 40);
        step("tune the old one", () -> act(TestBench.RECEIVER, "tune", 7000), null, 5);
        step("its tubes get warm", () -> {}, () -> !((RadioBlockEntity) gear(TestBench.RECEIVER)).warming(), 260);
        pause(80);
        view(-2.5, -60, -7.5, 180, 14);
        step("open the teletype", () -> use(TestBench.TELETYPE_A, new Vec3(8, 4, 4)), () -> GAME.screen != null, 40);
        step("type", () -> {
            for (char c : "HELLO OVERWORLD. 73 DE KOMPSOS".toCharArray()) GAME.screen.charTyped(c, 0);
            GAME.screen.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
        }, () -> ((RadioBlockEntity) gear(a)).sending(), 60);
        step("wait for it", () -> {}, () -> paper(TestBench.TELETYPE_B).contains("HELLO OVERWORLD. 73 DE KOMPSOS"), 200);
        picture("r1-teletype");
        for (BlockPos radio : List.of(a, b)) {
            step("another mode", () -> act(radio, "mode", 0), () -> ((RadioBlockEntity) gear(radio)).mode() == Air.Mode.FM, 20);
            step("the lower sideband", () -> act(radio, "mode", 0), () -> ((RadioBlockEntity) gear(radio)).mode() == Air.Mode.LSB, 20);
            step("between two kHz", () -> act(radio, "hz", radio == a ? 7_050_250 : 7_050_270), () -> ((RadioBlockEntity) gear(radio)).hz() >= 250, 20);
        }
        step("type on sideband", () -> {
            for (char c : "SIDEBAND 88".toCharArray()) GAME.screen.charTyped(c, 0);
            GAME.screen.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
        }, () -> ((RadioBlockEntity) gear(a)).sending(), 60);
        step("it arrives", () -> {}, () -> paper(TestBench.TELETYPE_B).contains("SIDEBAND 88"), 200);
        step("close the teletype", () -> GAME.screen.onClose(), null, 5);
        picture("r1-sideband");
        step("look at the radio", () -> GearBlock.onOpen.accept(gear(b)), () -> GAME.screen != null, 20);
        pause(10);
        picture("r1-sideband-screen");
        for (BlockPos radio : List.of(a, b)) {
            for (int i = 0; i < 3; i++) step("back to AM", () -> act(radio, "mode", 0), null, 5);
            step("where they were", () -> act(radio, "tune", 7000), () -> ((RadioBlockEntity) gear(radio)).mode() == Air.Mode.AM && ((RadioBlockEntity) gear(radio)).khz() == 7000 && ((RadioBlockEntity) gear(radio)).hz() == 0, 20);
        }
        step("leave", () -> GAME.screen.onClose(), null, 5);

        hold(new ItemStack(AtRf.CAMERA.get()));
        view(0.5, -58.5, -4.5, 180, 20);
        step("take a photo", () -> GAME.gameMode.useItem(GAME.player, InteractionHand.MAIN_HAND), () -> GAME.player.getInventory().contains(stack -> stack.has(AtRf.PHOTO)), 60);
        step("hold the photo", () -> take(GAME.player.getInventory().items.stream().filter(stack -> stack.has(AtRf.PHOTO)).findFirst().orElseThrow().copy()), null, 20);
        picture("r2-photo-in-hand");
        step("look at it", () -> GAME.gameMode.useItem(GAME.player, InteractionHand.MAIN_HAND), () -> GAME.screen != null, 20);
        picture("r3-photo");
        step("leave", () -> GAME.screen.onClose(), null, 5);
        view(-3.5, -60, -7.5, 180, 14);
        step("put it on the fax", () -> use(TestBench.FAX_A, new Vec3(8, 5, 8)), () -> ((PhotoFaxBlockEntity) gear(TestBench.FAX_A)).done() > 0, 40);
        view(3.5, -60, -7.5, 180, 14);
        step("open the radio", () -> {
            use(b, new Vec3(8, 6.5, 8));
            GearBlock.onOpen.accept(gear(b));
        }, () -> GAME.screen != null, 40);
        step("some of it is on the screen", () -> {}, null, 100);
        picture("r4-waterfall");
        step("leave", () -> GAME.screen.onClose(), null, 5);
        view(0.5, -58.6, -6.4, 180, 20);
        picture("r5-stations");
        view(4.5, -58.2, -8.2, 180, 40);
        step("the photo has arrived", () -> {}, () -> !((PhotoFaxBlockEntity) gear(TestBench.FAX_B)).print().isEmpty(), 600);
        step("and is here", () -> {}, null, 20);
        picture("r6-print");
        step("open the old radio", () -> GearBlock.onOpen.accept(gear(TestBench.RECEIVER)), null, 10);
        picture("r7-old-radio");
        step("leave", () -> GAME.screen.onClose(), null, 5);

        final net.minecraft.world.level.block.state.BlockState key = Blocks.REDSTONE_BLOCK.defaultBlockState(), air = Blocks.AIR.defaultBlockState();
        step("the second radio loses its antenna", () -> server(level -> {
            level.destroyBlock(((GearBlockEntity) level.getBlockEntity(b)).cable(0), false);
            level.setBlockAndUpdate(a.above(), key);
        }), () -> !((RadioBlockEntity) gear(b)).hasAntenna() && ((RadioBlockEntity) gear(a)).sending(), 40);
        step("and still hears the first one", () -> {}, () -> ((RadioBlockEntity) gear(b)).meter() > 10, 40);
        step("but can't send", () -> server(level -> {
            level.setBlockAndUpdate(a.above(), air);
            level.setBlockAndUpdate(b.above(), key);
        }), null, 30);
        step("nothing came", () -> RESULTS.add("without an antenna: " + ((RadioBlockEntity) gear(b)).meter() + " dB"), () -> !((RadioBlockEntity) gear(b)).sending() && ((RadioBlockEntity) gear(a)).meter() == 0, 5);
        step("the key goes", () -> server(level -> {
            level.setBlockAndUpdate(b.above(), air);
        }), null, 5);
        // A station in the End, whose land far away nobody has seen.
        final double[] land = {0, 0, 0, 0};
        final java.util.function.BiFunction<ServerLevel, Integer, Double> way = (level, x) -> AntennaBlockEntity.loss(
                new Air.Antenna(level, x, 30, 0, 0, Double.NaN), new Air.Antenna(level, x + 600, 30, 0, 0, Double.NaN), 145_000);
        step("land that isn't loaded", () -> server(level -> land[0] = way.apply(level.getServer().getLevel(net.minecraft.world.level.Level.END), 1800)), null, 100);
        step("is known after a while", () -> server(level -> {
            final ServerLevel end = level.getServer().getLevel(net.minecraft.world.level.Level.END);
            land[1] = way.apply(end, 1800);
            land[2] = end.getChunkSource().getLoadedChunksCount();
            final List<Air.Antenna> all = new ArrayList<>();
            for (int i = 0; i < 20; i++) all.add(new Air.Antenna(level, i * 5000, 80, i * 700, 0, Double.NaN));
            final long time = level.getGameTime() + 1000;
            for (Air.Antenna from : all) Air.WORLD.send(time, new Air.Emission(from, 7000, Air.Mode.AM, 20, new Air.Burst(new short[kompsos.atrf.radio.Tone.TICK]), null));
            for (int round = 0; round < 50; round++) {
                final long start = System.nanoTime();
                for (Air.Antenna at : all) Air.WORLD.listen(time + 1, at, 7000, Air.Mode.AM, AntennaBlockEntity::loss, new java.util.Random(1));
                land[3] = (System.nanoTime() - start) / 1e6;
                if (round == 0) RESULTS.add("the first tick of 20 far stations and 20 receivers takes " + land[3] + " ms");
            }
            RESULTS.add("later ones " + land[3] + " ms, land before " + land[0] + " and after " + land[1] + " dB");
        }), () -> land[3] > 0 && land[0] == 0 && land[1] > 5, 60);
    }

    /** What the speaker of the second radio played since the last look. */
    private static final List<short[]> SPOKEN = new ArrayList<>();

    /** The strongest tone in it in Hz, and how loud the whole is. */
    private static double[] tone() {
        final List<short[]> all = List.copyOf(SPOKEN);
        double best = 0, strongest = 0, power = 0;
        for (int hz = 100; hz < 2000; hz += 5) {
            double re = 0, im = 0;
            int at = 0;
            for (short[] tick : all) for (short sample : tick) {
                re += sample * Math.cos(2 * Math.PI * hz * at / 22050);
                im += sample * Math.sin(2 * Math.PI * hz * at++ / 22050);
            }
            if (re * re + im * im <= strongest) continue;
            strongest = re * re + im * im;
            best = hz;
        }
        int count = 1;
        for (short[] tick : all) for (short sample : tick) {
            power += (double) sample * sample;
            count++;
        }
        return new double[]{best, Math.sqrt(power / count)};
    }

    /** Sounds of the game at a microphone go out of one radio and are heard at the other. */
    private static void microphone() {
        final BlockPos a = TestBench.RADIO_A, b = TestBench.RADIO_B, at = TestBench.MICROPHONE, box = at.south(2), stone = at.south(1).below();
        final java.util.function.BooleanSupplier sends = () -> ((RadioBlockEntity) gear(a)).sending(), rests = () -> !((RadioBlockEntity) gear(a)).sending();
        final java.util.function.Supplier<MicrophoneBlockEntity> microphone = () -> (MicrophoneBlockEntity) gear(at);
        emptyHand();
        view(-1.5, -60, -7.5, 180, 25);
        step("radios on", () -> {
            act(a, "power", 0);
            act(b, "power", 0);
            final var play = kompsos.atrf.net.Net.onSound;
            kompsos.atrf.net.Net.onSound = p -> {
                play.accept(p);
                if (p.pos().equals(b)) SPOKEN.add(kompsos.atrf.vm.SoundCard.unpack(p.packed()));
            };
        }, () -> ((RadioBlockEntity) gear(a)).on() && ((RadioBlockEntity) gear(b)).on(), 40);
        step("microphone on", () -> use(at, new Vec3(8, 8, 6)), () -> microphone.get().on(), 40);
        step("quiet", () -> {}, null, 60);
        step("it does not send for nothing", () -> {}, rests, 5);
        step("a note", () -> {
            SPOKEN.clear();
            server(level -> level.playSound(null, at.south(), net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BIT.value(), net.minecraft.sounds.SoundSource.RECORDS, 1, 1));
        }, sends, 40);
        step("live", () -> {}, () -> microphone.get().live(), 5);
        picture("m1-live");
        step("the note ends", () -> {}, rests, 100);
        step("the note arrived", () -> RESULTS.add("note: " + SPOKEN.size() + " ticks, strongest %.0f Hz, loudness %.0f".formatted(tone()[0], tone()[1])), () -> SPOKEN.size() > 5 && tone()[1] > 40, 5);
        step("a cow", () -> {
            SPOKEN.clear();
            server(level -> {
                final var cow = net.minecraft.world.entity.EntityType.COW.create(level);
                cow.moveTo(-1.5, -60, -6.5);
                level.playSound(null, cow, net.minecraft.sounds.SoundEvents.COW_AMBIENT, net.minecraft.sounds.SoundSource.NEUTRAL, 1, 1);
            });
        }, sends, 40);
        step("the cow is quiet", () -> {}, rests, 100);
        step("the cow was heard", () -> RESULTS.add("cow: loudness %.0f".formatted(tone()[1])), () -> tone()[1] > 15, 5);
        step("a stone", () -> server(level -> level.setBlockAndUpdate(stone, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState())), null, 30);
        step("no sound yet", () -> {}, rests, 5);
        step("break it", () -> server(level -> level.destroyBlock(stone, false)), sends, 40);
        step("quiet again", () -> {}, rests, 100);
        step("a jukebox", () -> {
            SPOKEN.clear();
            server(level -> {
                level.setBlockAndUpdate(box, net.minecraft.world.level.block.Blocks.JUKEBOX.defaultBlockState());
                if (level.getBlockEntity(box) instanceof net.minecraft.world.level.block.entity.JukeboxBlockEntity jukebox) jukebox.setTheItem(new ItemStack(net.minecraft.world.item.Items.MUSIC_DISC_CAT));
            });
        }, sends, 100);
        step("music", () -> {}, null, 200);
        step("it goes on", () -> RESULTS.add("music: " + SPOKEN.size() + " ticks, loudness %.0f".formatted(tone()[1])), () -> sends.getAsBoolean() && tone()[1] > 40, 60);
        step("take the jukebox away", () -> server(level -> level.removeBlock(box, false)), rests, 100);
        step("microphone off", () -> use(at, new Vec3(8, 8, 6)), () -> !microphone.get().on(), 40);
        step("settle", () -> {}, null, 20);
        step("a note that it must not hear", () -> server(level -> level.playSound(null, at.south(), net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BIT.value(), net.minecraft.sounds.SoundSource.RECORDS, 1, 1)), null, 15);
        step("nothing went out", () -> {}, rests, 5);
        view(-0.6, -59.6, -8.6, 145, 25);
        picture("m2-close");
    }

    private static final BlockPos FLOPPY = new BlockPos(2, -59, 0);
    private static final List<String> UPLOADS = new java.util.concurrent.CopyOnWriteArrayList<>();
    private static volatile String onDisc = "";
    private static volatile String folder = "";

    private static void upload(int action, int number, String name, long size, byte[] data) {
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(new kompsos.atrf.net.UploadPayload(action, false, number, name, size, data));
    }

    /** Everything on the real disk that belongs to discs, to see whether anything got out of its folder. */
    private static void look() {
        server(level -> {
            final var root = level.getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT);
            try (var all = Files.walk(root)) {
                folder = String.join(" ", all.filter(Files::isRegularFile).map(f -> root.relativize(f).toString().replace('\\', '/')).filter(f -> f.contains("media/") || f.contains("evil")).sorted().toList());
            } catch (IOException e) {
                folder = "failed " + e;
            }
        });
    }

    /** Files from outside go on a USB drive, a CD and a floppy disc, and the computer reads them. Then everything that must not work. */
    private static void discs() {
        final int look = kompsos.atrf.net.UploadPayload.LOOK, start = kompsos.atrf.net.UploadPayload.START, data = kompsos.atrf.net.UploadPayload.DATA, delete = kompsos.atrf.net.UploadPayload.DELETE;
        final java.nio.file.Path files = GAME.gameDirectory.toPath().resolve("samples");
        final byte[] large = new byte[3_000_000];
        new java.util.Random(4).nextBytes(large);
        view(0.5, -60, -2.2, 0, 12);
        step("files to pick", () -> {
            try {
                Files.createDirectories(files);
                Files.write(files.resolve("large file (1).bin"), large);
                Files.writeString(files.resolve("hello.txt"), "hello from outside\n");
                final var picture = new java.awt.image.BufferedImage(1600, 900, java.awt.image.BufferedImage.TYPE_INT_RGB);
                for (int x = 0; x < 1600; x++) for (int y = 0; y < 900; y++) picture.setRGB(x, y, x * 255 / 1600 << 16 | y * 255 / 900 << 8 | 90);
                javax.imageio.ImageIO.write(picture, "png", files.resolve("photo.png").toFile());
            } catch (IOException e) {
                fail(e.toString());
            }
            final var medium = kompsos.atrf.net.Net.onMedium;
            kompsos.atrf.net.Net.onMedium = p -> {
                onDisc = p.files().toString();
                medium.accept(p);
            };
            final var upload = kompsos.atrf.net.Net.onUpload;
            kompsos.atrf.net.Net.onUpload = p -> {
                if (!p.result().isEmpty()) UPLOADS.add(p.number() + " " + p.result());
                upload.accept(p);
            };
        }, null, 5);
        step("a USB drive", () -> take(AtRf.stack(Part.SANDSTONE_STICK)), null, 10);
        step("its window", () -> GAME.gameMode.useItem(GAME.player, net.minecraft.world.InteractionHand.MAIN_HAND), () -> GAME.screen != null && "[]".equals(onDisc), 40);
        step("three files", () -> GAME.screen.onFilesDrop(List.of(files.resolve("hello.txt"), files.resolve("large file (1).bin"), files.resolve("photo.png"))),
                () -> UPLOADS.stream().filter(u -> u.endsWith("done")).count() == 3, 400);
        step("they are there", () -> RESULTS.add(onDisc), () -> onDisc.contains("name=hello.txt, folder=false, size=19]") && onDisc.contains("name=large_file_1_.bin, folder=false, size=3000000]") && onDisc.contains("photo.png"), 5);
        picture("d1-window");

        step("a name that points outside", () -> upload(start, 900, "../../../evil.txt", 4, new byte[0]), null, 5);
        step("its bytes", () -> upload(data, 900, "", 0, "evil".getBytes()), () -> UPLOADS.contains("900 done"), 20);
        step("it became an ordinary name", () -> {}, () -> onDisc.contains("name=evil.txt"), 20);
        step("a name that is a path on Windows", () -> upload(start, 901, "C:\\evil2.txt", 0, new byte[0]), () -> UPLOADS.contains("901 done") && onDisc.contains("name=evil2.txt"), 20);
        step("too large", () -> upload(start, 902, "x", 200L << 20, new byte[0]), () -> UPLOADS.contains("902 too_large"), 20);
        step("less than nothing", () -> upload(start, 903, "x", -5, new byte[0]), () -> UPLOADS.contains("903 too_large"), 20);
        step("more than there is room", () -> upload(start, 904, "x", 63L << 20, new byte[0]), () -> UPLOADS.contains("904 no_room"), 20);
        step("more bytes than it said", () -> {
            upload(start, 905, "liar", 10, new byte[0]);
            upload(data, 905, "", 0, new byte[11]);
        }, () -> UPLOADS.contains("905 stopped"), 20);
        step("bytes without a file", () -> upload(data, 906, "", 0, new byte[100]), null, 5);
        step("delete outside", () -> upload(delete, 0, "../list", 0, new byte[0]), null, 5);
        step("half a file", () -> upload(start, 907, "half", 50_000, new byte[0]), null, 3);
        step("then the drive leaves the hand", () -> {
            upload(data, 907, "", 0, new byte[1000]);
            GAME.setScreen(null);
        }, null, 3);
        step("put it away", () -> server(level -> {
            final var inventory = level.getServer().getPlayerList().getPlayers().getFirst().getInventory();
            final ItemStack stick = inventory.getSelected();
            inventory.setItem(inventory.selected, ItemStack.EMPTY);
            inventory.setItem(30, stick);
        }), () -> UPLOADS.contains("907 put_away"), 40);
        step("a look with an empty hand", () -> {
            onDisc = "";
            upload(look, 0, "", 0, new byte[0]);
        }, null, 20);
        step("shows nothing", () -> {}, () -> onDisc.isEmpty(), 5);
        step("in hand again", () -> server(level -> {
            final var inventory = level.getServer().getPlayerList().getPlayers().getFirst().getInventory();
            inventory.setItem(inventory.selected, inventory.getItem(30));
            inventory.setItem(30, ItemStack.EMPTY);
        }), null, 10);
        step("the half file is gone", () -> upload(look, 0, "", 0, new byte[0]), () -> onDisc.contains("evil.txt") && !onDisc.contains("half") && !onDisc.contains("liar"), 20);
        step("where it all is", SelfTest::look, () -> !folder.isEmpty(), 40);
        step("only numbers in one folder", () -> RESULTS.add(folder), () -> java.util.Arrays.stream(folder.split(" ")).allMatch(f -> f.matches("atrf/media/[0-9a-f-]{36}/(\\d+|list)")), 5);

        step("into the USB socket", () -> use(TestBench.COMPUTER, kompsos.atrf.block.Chassis.DELLSLATE_433D.usb.getCenter().with(Direction.Axis.Z, 4)), () -> !computer().part(Slot.USB).isEmpty(), 40);
        step("a floppy drive", () -> server(level -> {
            level.setBlockAndUpdate(FLOPPY, AtRf.GEAR.get(kompsos.atrf.block.Gear.IOMEGALITH_SLAB).get().defaultBlockState());
            ((ComputerBlockEntity) level.getBlockEntity(TestBench.COMPUTER)).plug(ComputerBlockEntity.USB, FLOPPY);
        }), () -> FLOPPY.equals(computer().cable(ComputerBlockEntity.USB)), 40);
        step("a floppy disc", () -> take(AtRf.stack(Part.MAXSHELL_FLOPPY)), null, 10);
        step("in the drive", () -> use(FLOPPY, new Vec3(8, 1, 3)), () -> !((kompsos.atrf.block.FloppyDriveBlockEntity) gear(FLOPPY)).disc().isEmpty(), 40);
        step("a CD", () -> take(AtRf.stack(Part.VERBATLITH_CDRW)), null, 10);
        step("its window", () -> GAME.gameMode.useItem(GAME.player, net.minecraft.world.InteractionHand.MAIN_HAND), () -> GAME.screen != null && "[]".equals(onDisc), 40);
        step("a file for it", () -> GAME.screen.onFilesDrop(List.of(files.resolve("hello.txt"))), () -> onDisc.contains("hello.txt"), 100);
        step("close it", () -> GAME.setScreen(null), null, 5);
        step("in the CD drive", () -> use(TestBench.COMPUTER, kompsos.atrf.block.Chassis.DELLSLATE_433D.disc.getCenter().with(Direction.Axis.Z, 4)), () -> !computer().part(((DeskBlockEntity) computer()).discSlot()).isEmpty(), 40);
        emptyHand();
        picture("d2-drives");
        view(2.6, -58.9, -1.2, 25, 35);
        picture("d3-floppy");
        view(-0.1, -58.9, -1.0, -25, 25);
        picture("d4-front");
        view(0.5, -60, -2.2, 0, 12);
        step("power", () -> use(TestBench.COMPUTER, BUTTON), () -> computer().lit, 40);
        prompt("prompt", () -> {}, "minestone:~#", 1600);
        command("clear; cat /drives/usb/hello.txt /drives/cd/hello.txt; ls /drives/usb");
        step("it reads them", () -> RESULTS.add(text().strip()), () -> text().split("hello from outside", -1).length == 3 && text().contains("photo.png"), 100);
        command("clear; echo $(cat /drives/usb/large_file_1_.bin | md5sum); cp /drives/usb/hello.txt /drives/floppy/copy.txt; sync; cat /drives/floppy/copy.txt; hardware | tail -6");
        step("the large file is whole", () -> RESULTS.add(text().strip()), () -> text().contains(md5(large)) && text().contains("hello from outside") && text().contains("Verbatlith"), 600);
        step("nothing outside of the drives", () -> {}, null, 1);
        command("clear; ls /drives/usb/../../../../../.. ; ls /drives/usb/../..; cat /drives/usb/../../../../run/options.txt; ln -s /../../../../run /drives/usb/link; echo end");
        step("a way out leads nowhere", () -> RESULTS.add(text().strip()), () -> text().contains("end") && !text().contains("guiScale"), 100);
        step("take the floppy out", () -> use(FLOPPY, new Vec3(8, 1, 3)), () -> ((kompsos.atrf.block.FloppyDriveBlockEntity) gear(FLOPPY)).disc().isEmpty(), 40);
        step("what is on it", () -> {
            onDisc = "";
            upload(look, 0, "", 0, new byte[0]);
        }, () -> onDisc.contains("copy.txt"), 40);
        emptyHand();
        step("the USB drive comes out while it runs", () -> use(TestBench.COMPUTER, kompsos.atrf.block.Chassis.DELLSLATE_433D.usb.getCenter().with(Direction.Axis.Z, 4)), () -> computer().part(Slot.USB).isEmpty(), 40);
        laptopDisc();
    }

    private static void laptopDisc() {
        step("go to the laptop", () -> subject = TestBench.LAPTOP, null, 1);
        view(0.5, -60, -2.9, 180, 25);
        emptyHand();
        step("open it", () -> use(TestBench.LAPTOP, SHUT_TOP), () -> laptopIs(LaptopBlock.OPEN), 40);
        step("a USB drive", () -> take(AtRf.stack(Part.SANDSTONE_STICK)), null, 20);
        step("into its side", () -> use(TestBench.LAPTOP, LaptopBlock.USB.getCenter().with(Direction.Axis.X, 1)), () -> !computer().part(Slot.LAPTOP_USB).isEmpty(), 40);
        emptyHand();
        view(1.6, -58.6, -2.7, 140, 40);
        picture("d5-laptop");
        view(-0.6, -58.6, -2.7, 220, 40);
        picture("d6-laptop");
    }

    private static String md5(byte[] data) {
        try {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("MD5").digest(data));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The laptop hears the first station through its USB receiver. */
    private static void receiver() {
        final BlockPos a = TestBench.RADIO_A;
        view(0.5, -60, -7.5, 0, 20);
        emptyHand();
        step("the radio on", () -> act(a, "power", 0), () -> ((RadioBlockEntity) gear(a)).on(), 40);
        step("another frequency", () -> act(a, "tune", 7130), null, 5);
        step("the laptop is subject", () -> subject = TestBench.LAPTOP, () -> TestBench.SDR.equals(computer().cable(ComputerBlockEntity.USB)), 40);
        step("open it and switch it on", () -> server(level -> ((ComputerBlockEntity) level.getBlockEntity(TestBench.LAPTOP)).pressPower()), null, 5);
        step("open the lid", () -> use(TestBench.LAPTOP, new Vec3(8, 2, 3)), null, 20);
        prompt("laptop prompt", () -> {}, ":~#", 1600);
        step("a photo", () -> server(level -> ((PhotoFaxBlockEntity) level.getBlockEntity(TestBench.FAX_A)).send(new kompsos.atrf.radio.Picture(stripes()))), null, 5);
        command("clear; radio scan; radio pick 7128; radio");
        step("it was found", () -> RESULTS.add(text().strip()), () -> text().contains("7130 kHz"), 5);
        command("clear; radio mode usb; radio tune 7130.25; radio | head -3");
        step("it is on sideband", () -> RESULTS.add(text().strip()), () -> text().contains("7130.250 kHz usb"), 5);
        command("clear; radio mode am; radio tune 7130; radio | head -3");
        step("and back", () -> {}, () -> text().contains("7130 kHz am"), 5);
        step("wait for the end of it", () -> {}, () -> ((PhotoFaxBlockEntity) gear(TestBench.FAX_A)).done() == 0, 500);
        step("send it again", () -> server(level -> ((PhotoFaxBlockEntity) level.getBlockEntity(TestBench.FAX_A)).send(new kompsos.atrf.radio.Picture(stripes()))), null, 5);
        step("receiver on the screen", () -> type("radio screen\r"), () -> computer().screen.graphics(), 400);
        picture("s1-bench");
        step("close-up", () -> GAME.setScreen(new ComputerScreen(computer(), computer())), null, 440);
        picture("s2-receiver");
        step("leave", () -> GAME.setScreen(null), null, 2);
        view(2.8, -58.4, -3.2, 140, 35);
        picture("s3-box");
        view(1.4, -58.2, -7.2, 15, 30);
        picture("s4-box");
    }

    /** Camera, transmitter and television, then a camcorder, the laptop with its USB receiver and a TV card. */
    private static void video() {
        final BlockPos at = TestBench.TV;
        final java.util.function.Supplier<TelevisionBlockEntity> tv = () -> (TelevisionBlockEntity) gear(at);
        emptyHand();
        view(-2.5, -59.9, -2.9, 180, 18);
        step("television on", () -> use(at, new Vec3(8, 6, 2)), () -> tv.get().on(), 40);
        step("snow", () -> {}, null, 20);
        picture("v1-snow");
        view(10.5, -60, -7.5, 180, 20);
        step("transmitter on", () -> use(TestBench.TV_SENDER, new Vec3(13, 5, 3)), () -> ((TransmitterBlockEntity) gear(TestBench.TV_SENDER)).sending(), 60);
        view(-2.5, -59.9, -2.9, 180, 18);
        step("a picture from the camera", () -> {}, () -> tv.get().seen.frame() != null && ((VideoCameraBlockEntity) gear(TestBench.TV_CAMERA)).live(), 100);
        step("the blocks get their look", () -> RESULTS.add("strength " + tv.get().seen.strength()), null, 40);
        picture("v2-television");
        step("close-up", () -> GearBlock.onOpen.accept(tv.get()), null, 10);
        picture("v3-screen");
        step("leave", () -> GAME.setScreen(null), null, 2);
        view(9.5, -60, -4.2, 160, 18);
        picture("v4-station");
        step("channel 3", () -> server(level -> {
            for (int i = 0; i < 4; i++) level.getServer().getPlayerList().getPlayers().forEach(p -> tv(level).act(p, key("channel", -1)));
        }), () -> tv.get().channel() == 3, 40);
        final ItemStack camcorder = AtRf.CAMCORDER.toStack();
        camcorder.set(AtRf.LIVE, net.minecraft.util.Unit.INSTANCE);
        view(-2.5, -59.9, -2.6, 180, 12);
        hold(camcorder);
        step("live from the camcorder", () -> {}, () -> tv.get().seen.frame() != null, 100);
        step("some more", () -> {}, null, 20);
        picture("v5-camcorder");
        emptyHand();
        step("the laptop is subject", () -> subject = TestBench.LAPTOP, () -> TestBench.SDR.equals(computer().cable(ComputerBlockEntity.USB)), 40);
        view(0.5, -60, -7.5, 0, 20);
        step("switch it on", () -> server(level -> ((ComputerBlockEntity) level.getBlockEntity(TestBench.LAPTOP)).pressPower()), null, 5);
        step("open the lid", () -> use(TestBench.LAPTOP, new Vec3(8, 2, 3)), null, 20);
        prompt("laptop prompt", () -> {}, ":~#", 1600);
        command("clear; tv scan; tv channel 7; tv; radio scan");
        step("it was found", () -> RESULTS.add(text().strip()), () -> text().contains("channel  7"), 5);
        step("television on the laptop", () -> type("tv screen\r"), () -> computer().screen.graphics(), 400);
        step("close-up", () -> GAME.setScreen(new ComputerScreen(computer(), computer())), null, 100);
        picture("v6-laptop");
        step("leave", () -> GAME.setScreen(null), null, 2);
        step("a TV card", () -> server(level -> {
            final DeskBlockEntity desk = (DeskBlockEntity) level.getBlockEntity(TestBench.COMPUTER);
            desk.setPart(desk.cardSlot(Part.Role.SOUND), AtRf.stack(Part.HOPPERAUGE_WINTV));
            desk.plug(ComputerBlockEntity.VIDEO, at);
            for (int i = 0; i < 2; i++) tv(level).act(null, key("channel", -1));
        }), () -> tv.get().channel() == 0, 40);
        step("back to the bench", () -> subject = TestBench.COMPUTER, null, 1);
        view(0.5, -60, -2.2, 0, 12);
        step("press the power button", () -> use(TestBench.COMPUTER, BUTTON), () -> computer().lit, 40);
        prompt("prompt", () -> {}, "minestone:~#", 1600);
        command("clear; hardware; tv");
        step("the desktop", () -> type("desktop\r"), () -> computer().screen.graphics(), 600);
        step("on the television", () -> {}, () -> tv.get().seen.frame() != null, 200);
        step("wait", () -> {}, null, 60);
        view(-2.5, -59.9, -3.1, 180, 12);
        picture("v7-computer");
        view(1.4, -58.2, -1.6, 15, 14);
        picture("v8-desktop");
    }

    private static TelevisionBlockEntity tv(net.minecraft.server.level.ServerLevel level) {
        return (TelevisionBlockEntity) level.getBlockEntity(TestBench.TV);
    }

    private static net.minecraft.nbt.CompoundTag key(String what, int value) {
        final net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
        tag.putString("do", what);
        tag.putInt("value", value);
        return tag;
    }

    private static byte[] stripes() {
        final byte[] rgb = new byte[kompsos.atrf.radio.Picture.BYTES];
        for (int i = 0; i < rgb.length; i++) rgb[i] = (byte) ((i / 3 % 160 / 20 >> i % 3 & 1) * 200 + i / 480 / 3);
        return rgb;
    }

    /** A computer with a card, and the laptop with the adapter box. */
    private static void radioCards() {
        final BlockPos a = TestBench.RADIO_A, b = TestBench.RADIO_B;
        view(0.5, -60, -6.5, 180, 14);
        step("both radios on", () -> { act(a, "power", 0); act(b, "power", 0); }, () -> ((RadioBlockEntity) gear(a)).on() && ((RadioBlockEntity) gear(b)).on(), 40);
        final BlockPos box = TestBench.LAPTOP.west();
        step("fit a card and plug everything in", () -> server(level -> {
            for (BlockPos full : new BlockPos[]{TestBench.FAX_A, TestBench.MICROPHONE, TestBench.FAX_B}) level.destroyBlock(full, false); // The radios need a free socket.
            final DeskBlockEntity desk = (DeskBlockEntity) level.getBlockEntity(TestBench.COMPUTER);
            final Slot old = desk.cardSlot(Part.Role.SOUND);
            desk.setPart(old != null ? old : java.util.Arrays.stream(Slot.values()).filter(slot -> slot.kind == Part.Kind.CARD && desk.part(slot).isEmpty()).findFirst().orElseThrow(), AtRf.stack(Part.QUARTZTRONICS_SKYLINK));
            desk.plug(ComputerBlockEntity.AUDIO, a);
            level.setBlock(box, AtRf.GEAR.get(Gear.QUARTZTRONICS_TNC).get().defaultBlockState().setValue(GearBlock.FACING, net.minecraft.core.Direction.SOUTH), 3);
            level.removeBlock(TestBench.SDR, false);
            ((ComputerBlockEntity) level.getBlockEntity(TestBench.LAPTOP)).plug(0, box);
            ((GearBlockEntity) level.getBlockEntity(box)).plug(1, b);
        }), () -> a.equals(computer().cable(ComputerBlockEntity.AUDIO)) && ((GearBlockEntity) gear(box)).cable(1) != null, 60);
        view(0.5, -60, -2.2, 0, 12);
        step("start the laptop", () -> server(level -> ((ComputerBlockEntity) level.getBlockEntity(TestBench.LAPTOP)).pressPower()), null, 5);
        step("press the power button", () -> use(TestBench.COMPUTER, BUTTON), () -> computer().lit, 40);
        prompt("prompt", () -> {}, "minestone:~#", 1600);
        command("clear; hardware; radio");
        picture("r8-radio-command");
        step("a radio card", () -> {}, () -> text().contains("SkyLink"), 5);
        command("clear; radio say Hello from a computer");
        step("the other teletype prints it", () -> {}, () -> paper(TestBench.TELETYPE_B).contains("HELLO FROM A COMPUTER"), 300);
        command("radio photo save; ls -la photo.ppm; radio network on");
        step("the laptop is subject", () -> subject = TestBench.LAPTOP, null, 5);
        prompt("laptop prompt", () -> {}, ":~#", 1600);
        command("clear; radio; radio network on");
        final String[] laptop = {""};
        step("its address", () -> {
            final var found = java.util.regex.Pattern.compile("This computer is (10\\.2\\.\\d+\\.\\d+)").matcher(text().replaceAll("\\s+", " "));
            if (found.find()) laptop[0] = found.group(1);
        }, () -> !laptop[0].isEmpty(), 5);
        step("the desk again", () -> subject = TestBench.COMPUTER, null, 60);
        step("call the laptop over the air", () -> type("clear; network; ping -c 4 " + laptop[0] + "; echo done\r"), () -> text().contains("packets received"), 500);
        step("it answers", () -> RESULTS.add(text().strip()), () -> !text().contains(" 0 packets received"), 5);
        step("radio on the screen", () -> type("radio screen\r"), () -> computer().screen.graphics(), 400);
        step("somebody types", () -> {
            final CompoundTag tag = new CompoundTag();
            tag.putString("type", "GOOD MORNING FROM STATION B\n");
            PacketDistributor.sendToServer(new GearPayload(TestBench.TELETYPE_B, tag));
        }, null, 160);
        step("close-up", () -> GAME.setScreen(new ComputerScreen(computer(), computer())), null, 5);
        picture("r11-radio-screen");
    }

    /** Writes a sound of one tone, four seconds long. */
    private static void makeTone() {
        command("cd /root; echo 'int putchar(int); int h[11]={0x46464952,352836,0x45564157,0x20746d66,16,0x10001,44100,88200,0x100002,0x61746164,352800};' > t.c");
        command("echo 'int main(){double a=0,b=0.1419943,c;int i,s;for(i=0;i<44;i++)putchar(h[i/4]>>i%4*8&255);for(i=0;i<176400;i++){c=1.9797349456*b-a;a=b;b=c;s=a*16000;putchar(s&255);putchar(s>>8&255);}return 0;}' >> t.c");
        command("clear; tcc -o t t.c && ./t > tone.wav; ls -l tone.wav; cat /mnt/atrf/sound/rate");
        step("the sound is there", () -> RESULTS.add(text().strip()), () -> text().contains("352844"), 5);
    }

    /** One tone from a computer, and then the same over the air. To record what the game plays, give OpenAL Soft its wave writer. */
    private static void tones() {
        view(0.5, -60, -2.2, 0, 12);
        emptyHand();
        step("press the power button", () -> use(TestBench.COMPUTER, BUTTON), () -> computer().lit, 40);
        prompt("prompt", () -> {}, "minestone:~#", 1600);
        makeTone();
        command("play tone.wav");
        pause(60);
        step("switch it off", () -> type("poweroff\r"), () -> !is(TestBench.COMPUTER, DeskBlock.ON), 600);
        final BlockPos a = TestBench.RADIO_A, b = TestBench.RADIO_B;
        step("a radio card", () -> server(level -> {
            for (BlockPos full : new BlockPos[]{TestBench.FAX_A, TestBench.MICROPHONE, TestBench.FAX_B}) level.destroyBlock(full, false);
            final DeskBlockEntity desk = (DeskBlockEntity) level.getBlockEntity(TestBench.COMPUTER);
            desk.setPart(desk.cardSlot(Part.Role.SOUND), AtRf.stack(Part.QUARTZTRONICS_SKYLINK));
            desk.plug(ComputerBlockEntity.AUDIO, a);
        }), () -> a.equals(computer().cable(ComputerBlockEntity.AUDIO)), 60);
        step("press the power button", () -> use(TestBench.COMPUTER, BUTTON), () -> computer().lit, 40);
        prompt("prompt", () -> {}, "minestone:~#", 1600);
        view(3.5, -60, -7.5, 180, 14);
        step("both radios on", () -> { act(a, "power", 0); act(b, "power", 0); }, () -> ((RadioBlockEntity) gear(a)).on() && ((RadioBlockEntity) gear(b)).on(), 40);
        command("clear; radio; radio play tone.wav");
        step("what it says", () -> RESULTS.add(text().strip()), null, 60);
    }

    /** Two players on one server, see tools/together.sh. */
    private static void together(boolean one) {
        final String here = "one", there = "two";
        step("the game has started", () -> {}, () -> GAME.getOverlay() == null && GAME.screen instanceof TitleScreen, 2400);
        final Runnable join = () -> net.minecraft.client.gui.screens.ConnectScreen.startConnecting(new TitleScreen(), GAME, net.minecraft.client.multiplayer.resolver.ServerAddress.parseString("127.0.0.1:25599"),
                new net.minecraft.client.multiplayer.ServerData("test", "127.0.0.1:25599", net.minecraft.client.multiplayer.ServerData.Type.OTHER), true, null);
        final BooleanSupplier in = () -> GAME.level != null && GAME.screen == null && GAME.player != null && computer() != null && GAME.level.getBlockState(TestBench.LEVER_PORT).is(AtRf.SERIAL_PORT);
        step("join", join, in, 2400);
        step("the other player is here", () -> {}, () -> GAME.level.players().size() == 2, 4000);
        final BlockPos a = TestBench.RADIO_A, b = TestBench.RADIO_B;
        if ("shared".equals(System.getenv("ATRF_ONLY"))) {
            sharedTogether(one);
            return;
        }
        if (one) {
            view(0.5, -60, -2.2, 0, 12);
            step("press the power button", () -> use(TestBench.COMPUTER, BUTTON), () -> computer().lit, 40);
            prompt("prompt", () -> {}, "minestone:~#", 2400);
            command("clear; echo from-" + here + " > /root/" + here + "; echo written by " + here);
            step("the other one types on it too", () -> {}, () -> text().contains("written by " + there), 1200);
            picture("t1-both");
            makeTone();
        } else {
            view(2.5, -60, -3.2, 30, 12);
            step("the same screen here", () -> {}, () -> text().contains("written by " + here) && !text().contains("root>"), 6000);
            command("cat /root/" + here + "; echo written by " + there);
            step("the other one's file", () -> {}, () -> text().contains("from-" + here), 5);
            picture("t1-both");
        }
        final int[] before = {0};
        if (one) command("play tone.wav");
        step("the sound arrives", () -> before[0] = kompsos.atrf.client.ComputerSound.heard, () -> kompsos.atrf.client.ComputerSound.heard - before[0] > (one ? 5 : 70), 3000);
        if (one) {
            view(-2.5, -60, -7.5, 180, 14);
            step("both radios on", () -> { act(a, "power", 0); act(b, "power", 0); }, () -> ((RadioBlockEntity) gear(a)).on() && ((RadioBlockEntity) gear(b)).on(), 60);
            step("say something", () -> {
                final CompoundTag tag = new CompoundTag();
                tag.putString("type", "HELLO FROM ONE\n");
                PacketDistributor.sendToServer(new GearPayload(TestBench.TELETYPE_A, tag));
            }, () -> paper(TestBench.TELETYPE_A).contains("HELLO FROM TWO"), 1600);
            picture("t2-radio");
            step("the other player leaves", () -> {}, () -> GAME.level.players().size() == 1, 2400);
            step("leave", () -> {
                GAME.level.disconnect();
                GAME.disconnect(new TitleScreen());
            }, () -> GAME.level == null, 60);
            pause(40);
            step("join again", join, in, 1200);
            view(0.5, -60, -2.2, 0, 12);
            step("it still runs", () -> {}, () -> computer().lit, 60);
            command("clear; cat /root/" + here);
            picture("t3-again");
        } else {
            view(3.5, -60, -7.5, 180, 14);
            step("the other one's words", () -> {}, () -> paper(TestBench.TELETYPE_B).contains("HELLO FROM ONE"), 3000);
            step("answer", () -> {
                final CompoundTag tag = new CompoundTag();
                tag.putString("type", "HELLO FROM TWO\n");
                PacketDistributor.sendToServer(new GearPayload(TestBench.TELETYPE_B, tag));
            }, () -> ((RadioBlockEntity) gear(b)).sending(), 60);
            pause(200);
            picture("t2-radio");
        }
    }

    private static void reopen() {
        step("leave the world with the computer on", () -> {
            GAME.level.disconnect();
            GAME.disconnect(new TitleScreen());
            TestWorldClient.reopen();
        }, null, 5);
        step("world opens again", () -> {}, () -> GAME.level != null && GAME.screen == null && GAME.player != null && computer() != null, 1200);
    }

    private static void take(ItemStack stack) {
        GAME.player.getInventory().selected = 8;
        GAME.player.getInventory().setItem(8, stack);
        GAME.gameMode.handleCreativeModeItemAdd(stack, 44);
    }

    private static void hold(ItemStack stack) {
        step("hold something", () -> take(stack), null, 3);
    }

    private static void emptyHand() {
        hold(ItemStack.EMPTY);
    }

    private static void sneak(boolean on) {
        step("sneak", () -> GAME.options.keyShift.setDown(on), null, 4);
    }

    private static void leave() {
        step("step away", () -> GAME.screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, GLFW.GLFW_MOD_SHIFT), () -> GAME.screen == null, 20);
    }

    private static void plugSerial(String name, BlockPos port, int com) {
        hold(new ItemStack(AtRf.SERIAL_CABLE.get()));
        step("cable into the " + name + " port", () -> click(port, GAME.level.getBlockState(port).getValue(SerialPortBlock.FACING)), null, 5);
        step("and into com" + (com + 1), () -> use(TestBench.COMPUTER, CASE_FRONT), () -> port.equals(computer().cable(com)), 40);
    }

    /** Where the checks of ports and shared blocks are: ports in a row along x, then a table with gear on it. */
    private static final BlockPos TABLE = new BlockPos(26, -59, -22), CASE_AT = TABLE.east(2);

    private static SharedBlockEntity table() {
        return GAME.level.getBlockEntity(TABLE) instanceof SharedBlockEntity shared ? shared : null;
    }

    private static int pieces() {
        return table() == null ? 0 : table().pieces().size();
    }

    private static SharedBlockEntity.Piece piece(net.minecraft.world.level.block.Block block, int number) {
        return table() == null ? null : table().pieces().stream().filter(piece -> piece.state().is(block)).skip(number).findFirst().orElse(null);
    }

    private static void onTable(String name, ItemStack stack, double x, double z, float yaw, boolean exact, int pieces) {
        view(TABLE.getX() + 0.5, TABLE.getY() - 0.4, TABLE.getZ() + 2.2, yaw, 30);
        hold(stack);
        if (exact) sneak(true);
        step("put down " + name, () -> click(TABLE.below(), new Vec3(x / 16, 1, z / 16), Direction.UP), () -> pieces() == pieces, 40);
        if (exact) sneak(false);
    }

    /** The other televisions: what every one receives, and a cassette that is recorded, taken out and played again. */
    private static void sets() {
        final kompsos.atrf.block.TvSet[] kinds = kompsos.atrf.block.TvSet.values();
        final BlockPos first = TABLE.offset(-6, 0, 2);
        final java.util.function.IntFunction<BlockPos> at = i -> first.east(i * 2);
        final java.util.function.Function<BlockPos, TelevisionBlockEntity> tv = pos -> (TelevisionBlockEntity) gear(pos);
        step("a table", () -> server(level -> {
            for (BlockPos pos : BlockPos.betweenClosed(first.offset(-6, -1, -8), first.offset(14, 6, 6))) level.setBlock(pos, (pos.getY() < first.getY() && pos.getZ() == first.getZ() ? Blocks.SPRUCE_PLANKS : Blocks.AIR).defaultBlockState(), 2);
        }), () -> GAME.level.getBlockState(first.below()).is(Blocks.SPRUCE_PLANKS), 60);
        for (int i = 0; i < kinds.length; i++) {
            final BlockPos pos = at.apply(i);
            final var item = AtRf.GEAR_ITEMS.get(kinds[i].gear);
            view(pos.getX() + 0.5, first.getY(), first.getZ() - 1.5, 0, 45);
            hold(item.toStack());
            step("put down " + kinds[i], () -> click(pos.below(), new Vec3(0.5, 1, 0.5), Direction.UP), () -> GAME.level.getBlockEntity(pos) instanceof TelevisionBlockEntity, 40);
        }
        emptyHand();
        look(first, "s1-off", 4.5, 4.6);
        for (int i = 0; i < kinds.length; i++) {
            final BlockPos pos = at.apply(i);
            view(pos.getX() + 0.5, first.getY(), first.getZ() - 1.8, 0, 35);
            step("switch on " + kinds[i], () -> use(pos, new Vec3(8, 5, 2)), () -> tv.apply(pos).on(), 40);
        }
        step("noise", () -> {}, null, 30);
        look(first, "s2-noise", 4.5, 4.6);
        view(10.5, -60, -7.5, 180, 20);
        step("transmitter on", () -> use(TestBench.TV_SENDER, new Vec3(13, 5, 3)), () -> ((TransmitterBlockEntity) gear(TestBench.TV_SENDER)).sending(), 60);
        step("an antenna for those without one", () -> server(level -> {
for (int i = 0; i < kinds.length; i++) if (!kinds[i].portable()) {
                final BlockPos whip = at.apply(i).offset(0, 0, 3);
                level.setBlockAndUpdate(whip.below(), Blocks.SPRUCE_PLANKS.defaultBlockState());
                level.setBlockAndUpdate(whip, AtRf.GEAR.get(Gear.CACTUSCRAFT_WHIP).get().defaultBlockState());
                ((GearBlockEntity) level.getBlockEntity(at.apply(i))).plug(0, whip);
            }
        }), null, 5);
        view(8.5, -57, -9, 90, 20);
        step("the camera is seen", () -> {}, null, 40);
        view(first.getX() + 4.5, first.getY(), first.getZ() - 4, 0, 20);
        for (int i = 0; i < kinds.length; i++) {
            final BlockPos pos = at.apply(i);
            step("a picture on " + kinds[i], () -> {}, () -> tv.apply(pos).seen.frame() != null, 200);
            step("strength", () -> RESULTS.add("strength " + tv.apply(pos).set + " " + tv.apply(pos).seen.strength()), null, 1);
        }
        look(first, "s3-picture", 4.5, 4.6);
        for (int i = 0; i < kinds.length; i++) {
            final BlockPos pos = at.apply(i);
            look(pos, "s4-" + kinds[i], 0.5, 1.15);
            close("s5-" + kinds[i] + "-side", pos.getX() + 1.5, first.getY() + 1.3, first.getZ() - 0.7, pos.getX() + 0.5, first.getY() + 0.4, first.getZ() + 0.5);
            close("s6-" + kinds[i] + "-back", pos.getX() - 0.5, first.getY() + 1.4, first.getZ() + 1.8, pos.getX() + 0.5, first.getY() + 0.4, first.getZ() + 0.5);
        }
        emptyHand();
        for (int i = 0; i < kinds.length; i++) {
            final BlockPos pos = at.apply(i);
            final var set = kinds[i];
            view(pos.getX() + 0.5, first.getY(), first.getZ() - 1.8, 0, 35);
            final double[] up = switch (set) { case TRINIBRICK -> new double[]{14, 9}; case VEGAROCK -> new double[]{11.7, 2}; case DAEWOOD -> new double[]{12, 1.7}; case PORTAVISION -> new double[]{5.2, 1.4}; case MULESTANG -> new double[]{12.5, 6}; };
            step("channel up on " + set, () -> RESULTS.add("on " + tv.apply(pos).on() + " channel " + tv.apply(pos).channel() + " holds " + GAME.player.getMainHandItem()), null, 1);
            step("press it", () -> use(pos, new Vec3(16 - up[0], up[1], set.front)), () -> tv.apply(pos).channel() == 8, 40);
            step("and back", () -> act(pos, "channel", -1), () -> tv.apply(pos).channel() == 7, 40);
        }
        final BlockPos portable = at.apply(3), deluxe = at.apply(4), combo = at.apply(2);
        step("the bands of the little one", () -> act(portable, "band", 1), () -> tv.apply(portable).channel() == 14, 40);
        step("once more", () -> act(portable, "band", 1), () -> tv.apply(portable).channel() == 2, 40);
        for (String band : new String[]{"TV", "FM", "AM"}) step("the bands of the large one: " + band, () -> act(deluxe, "band", 1), () -> tv.apply(deluxe).band().name().equals(band), 40);
        look(deluxe, "s7-radio", 0.5, 1.15);
        view(combo.getX() + 0.5, first.getY(), first.getZ() - 1.8, 0, 35);
        hold(AtRf.TAPE_ITEM.toStack());
        step("put the cassette in", () -> use(combo, new Vec3(10, 3.5, 2)), () -> tv.apply(combo).deckLabel.startsWith("STOP"), 40);
        step("record", () -> use(combo, new Vec3(6, 1.4, 2)), () -> tv.apply(combo).deckLabel.startsWith("REC"), 60);
        look(combo, "s8-record", 0.5, 1.15);
        step("a few seconds", () -> {}, () -> tv.apply(combo).deckLabel.endsWith("0:05"), 200);
        step("stop", () -> act(combo, "stop", 0), () -> tv.apply(combo).deckLabel.startsWith("STOP"), 40);
        step("rewind", () -> act(combo, "rew", 0), () -> tv.apply(combo).deckLabel.equals("STOP  0:00"), 60);
        step("eject", () -> act(combo, "eject", 0), () -> GAME.player.getInventory().items.stream().anyMatch(stack -> stack.is(AtRf.TAPE_ITEM) && stack.has(AtRf.TAPE) && stack.get(AtRf.TAPE).seconds() >= 5), 40);
        view(10.5, -60, -7.5, 180, 20);
        step("the transmitter goes off", () -> use(TestBench.TV_SENDER, new Vec3(13, 5, 3)), () -> tv.apply(combo).seen.strength() < 0, 60);
        look(combo, "s9-blue", 0.5, 1.15);
        view(combo.getX() + 0.5, first.getY(), first.getZ() - 1.8, 0, 35);
        step("take the cassette", () -> take(GAME.player.getInventory().items.stream().filter(stack -> stack.has(AtRf.TAPE)).findFirst().orElseThrow().copy()), null, 5);
        step("put it in again", () -> use(combo, new Vec3(10, 3.5, 2)), () -> GAME.player.getMainHandItem().isEmpty(), 40);
        step("play", () -> use(combo, new Vec3(8.5, 1.4, 2)), () -> tv.apply(combo).deckLabel.startsWith("PLAY") && tv.apply(combo).seen.frame() != null, 60);
        look(combo, "s10-play", 0.5, 1.15);
        step("close-up", () -> GearBlock.onOpen.accept(tv.apply(combo)), null, 5);
        picture("s11-screen");
        step("leave", () -> GAME.setScreen(null), null, 2);
        step("it stops at the end", () -> {}, () -> tv.apply(combo).deckLabel.startsWith("STOP"), 200);
    }

    /** Straight at a television from the front. */
    private static void look(BlockPos pos, String name, double middle, double far) {
        close(name, pos.getX() + middle, pos.getY() + 0.75, pos.getZ() - far + 0.1, pos.getX() + middle, pos.getY() + 0.45, pos.getZ() + 0.1);
    }

    /** Every monitor with the picture of a computer, from all sides, and which ones share a space with a computer. */
    private static void displays() {
        final kompsos.atrf.block.Monitor[] kinds = kompsos.atrf.block.Monitor.values();
        final BlockPos at = TestBench.SPREAD_MONITOR, place = TABLE.offset(-6, 0, 2);
        step("a table", () -> server(level -> {
            for (BlockPos pos : BlockPos.betweenClosed(place.offset(-6, -1, -8), place.offset(14, 6, 6))) level.setBlock(pos, (pos.getY() < place.getY() && pos.getZ() == place.getZ() ? Blocks.SPRUCE_PLANKS : Blocks.AIR).defaultBlockState(), 2);
            level.setBlockAndUpdate(place, level.getBlockState(TestBench.SPREAD_CASE).setValue(DeskBlock.FACING, Direction.NORTH));
        }), () -> GAME.level.getBlockEntity(place) instanceof ComputerBlockEntity, 60);
        final java.util.function.Predicate<BlockPos> stands = pos -> GAME.level.getBlockEntity(pos) instanceof DeskBlockEntity desk && kompsos.atrf.block.Piece.MONITOR.in(desk.getBlockState());
        view(place.getX() + 0.5, place.getY(), place.getZ() - 1.5, 0, 45);
        hold(AtRf.MONITORS.get(kompsos.atrf.block.Monitor.NECRITE_MULTISYNC_21).toStack());
        step("too large for the computer", () -> use(place, new Vec3(8, 4, 10)), null, 10);
        step("it isn't there", () -> {}, () -> !stands.test(place), 1);
        for (int i = 0; i < kinds.length; i++) {
            final var kind = kinds[i];
            final BlockPos pos = kind.stacks() && i == 1 ? place : place.east(i * 2 + 2);
            view(pos.getX() + 0.5, place.getY(), place.getZ() - 1.5, 0, 45);
            hold(AtRf.MONITORS.get(kind).toStack());
            step("put down " + kind, () -> {
                if (pos.equals(place)) use(place, new Vec3(8, 4, 10));
                else click(pos.below(), new Vec3(0.5, 1, 0.5), Direction.UP);
            }, () -> stands.test(pos) && ((DeskBlockEntity) GAME.level.getBlockEntity(pos)).monitor() == kind, 40);
            step("the same comes back", () -> {
                final ItemStack back = GAME.level.getBlockState(pos).getCloneItemStack(new BlockHitResult(Vec3.atLowerCornerOf(pos).add(0.5, pos.equals(place) ? 0.7 : 0.4, kind.box.minZ / 16), Direction.NORTH, pos, false), GAME.level, pos, GAME.player);
                RESULTS.add("picked " + back.getItem());
            }, () -> RESULTS.getLast().endsWith(kind.id()), 5);
        }
        emptyHand();
        close("d1-all", place.getX() + 6, place.getY() + 1.6, place.getZ() - 4.6, place.getX() + 6, place.getY() + 0.3, place.getZ() + 0.5);
        close("d2-backs", place.getX() + 6, place.getY() + 2, place.getZ() + 5.6, place.getX() + 6, place.getY() + 0.3, place.getZ() + 0.5);
        for (int i = 2; i < kinds.length; i++) close("d3-" + kinds[i] + "-side", place.getX() + i * 2 + 3.6, place.getY() + 1.1, place.getZ() - 0.8, place.getX() + i * 2 + 2.5, place.getY() + 0.4, place.getZ() + 0.5);
        step("the other monitor on the computer", () -> server(level -> ((DeskBlockEntity) level.getBlockEntity(TestBench.COMPUTER)).plug(ComputerBlockEntity.DISPLAY, at)), () -> at.equals(computer().cable(DeskBlockEntity.DISPLAY)), 40);
        view(0.5, -60, -2.2, 0, 12);
        step("press the power button", () -> use(TestBench.COMPUTER, BUTTON), () -> ((DeskBlockEntity) GAME.level.getBlockEntity(at)).lit, 60);
        prompt("prompt", () -> {}, "minestone:~#", 1600);
        command("clear; ls --color=always /; hardware");
        for (var kind : kinds) {
            step("now " + kind, () -> server(level -> {
                ((DeskBlockEntity) level.getBlockEntity(at)).expect(kind);
                level.sendBlockUpdated(at, level.getBlockState(at), level.getBlockState(at), 2);
            }), () -> ((DeskBlockEntity) GAME.level.getBlockEntity(at)).monitor() == kind, 40);
            close("d4-" + kind, 3.9, -57.2, -3.5, 5.4, -58.6, -3.5);
            step("its screen", () -> GAME.setScreen(new ComputerScreen(computer(), computer())), null, 5);
            picture("d5-" + kind);
            step("leave", () -> GAME.setScreen(null), null, 2);
        }
        step("the desktop", () -> type("desktop\r"), () -> computer().screen.graphics(), 600);
        step("wait", () -> {}, null, 80);
        for (var kind : new kompsos.atrf.block.Monitor[]{kompsos.atrf.block.Monitor.WYSESTONE_AMBER_12, kompsos.atrf.block.Monitor.NECRITE_MULTISYNC_21}) {
            step("now " + kind, () -> server(level -> {
                ((DeskBlockEntity) level.getBlockEntity(at)).expect(kind);
                level.sendBlockUpdated(at, level.getBlockState(at), level.getBlockState(at), 2);
            }), () -> ((DeskBlockEntity) GAME.level.getBlockEntity(at)).monitor() == kind, 40);
            close("d6-" + kind, 3.9, -57.2, -3.5, 5.4, -58.6, -3.5);
        }
    }

    /** All kinds of gear beside each other in the same blocks, turned in any way. Each piece has to be there on both sides, and has to be drawn where it is. */
    private static void mixed() {
        final int half = System.getenv("ATRF_HALF") == null ? 0 : Integer.parseInt(System.getenv("ATRF_HALF"));
        final java.util.Random random = new java.util.Random(40 + half);
        final List<Item> items = new ArrayList<>(net.minecraft.core.registries.BuiltInRegistries.ITEM.stream().filter(item -> item instanceof kompsos.atrf.block.Placing.Item).toList());
        java.util.Collections.shuffle(items, random);
        final BlockPos first = TABLE.offset(-6, 0, 2);
        final int wide = 6, blocks = 18;
        step("a floor with walls", () -> server(level -> {
            for (BlockPos pos : BlockPos.betweenClosed(first.offset(-8, -1, -8), first.offset(30, 6, 24))) level.setBlock(pos, (pos.getY() < first.getY() ? Blocks.SMOOTH_STONE : Blocks.AIR).defaultBlockState(), 2);
            for (int i = 0; i < blocks; i++) level.setBlockAndUpdate(first.offset(i % wide * 3, 0, i / wide * 4 - 1), Blocks.STONE.defaultBlockState());
        }), () -> GAME.level.getBlockState(first.north()).is(Blocks.STONE), 60);
        final var bad = new java.util.concurrent.atomic.AtomicReference<String>();
        final var reads = new java.util.concurrent.atomic.AtomicLong();
        final boolean[] over = new boolean[1];
        final var looked = new java.util.concurrent.CopyOnWriteArrayList<SharedBlockEntity>();
        step("another thread looks at the shapes all the time, as those that draw the world do", () -> {
            final Thread thread = new Thread(() -> {
                while (!over[0]) for (SharedBlockEntity shared : looked) try {
                    final var view = new net.minecraft.world.level.BlockGetter() { // Such threads have a copy of the world, but the block entities in it are the real ones.
                        @Override public net.minecraft.world.level.block.entity.BlockEntity getBlockEntity(BlockPos pos) { return shared; }
                        @Override public BlockState getBlockState(BlockPos pos) { return shared.getBlockState(); }
                        @Override public net.minecraft.world.level.material.FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
                        @Override public int getHeight() { return 384; }
                        @Override public int getMinBuildHeight() { return -64; }
                    };
                    final BlockState state = shared.getBlockState();
                    if (state.getCollisionShape(view, shared.getBlockPos()) == null || state.getShape(view, shared.getBlockPos()) == null) bad.set("no shape");
                    reads.incrementAndGet();
                } catch (RuntimeException e) {
                    bad.set(e.toString());
                }
            });
            thread.setDaemon(true);
            thread.start();
        }, null, 1);
        final int[] put = new int[2];
        for (int n = 0; n < Math.max(items.size(), blocks * 4); n++) {
            final Item item = items.get(n % items.size());
            final BlockPos at = first.offset(n % blocks % wide * 3, 0, n % blocks / wide * 4);
            final boolean wall = random.nextInt(4) == 0, sneaks = random.nextInt(4) > 0;
            final Vec3 point = wall ? new Vec3(random.nextDouble(), random.nextDouble(), 1) : new Vec3(random.nextDouble(), 1, random.nextDouble());
            final float yaw = random.nextInt(360) - 180;
            final int[] before = new int[1];
            step("stand there", () -> {
                GAME.player.getAbilities().flying = true;
                GAME.player.moveTo(at.getX() + 0.5, at.getY() + 0.4, at.getZ() + 2.2, yaw, 40);
                take(new ItemStack(item));
                GAME.options.keyShift.setDown(sneaks);
            }, null, 4);
            step("put down " + item, () -> {
                before[0] = inBlock(GAME.level, at);
                click(wall ? at.north() : at.below(), point, wall ? Direction.SOUTH : Direction.UP);
            }, null, 5);
            step("nothing vanished", () -> {
                final int now = inBlock(GAME.level, at);
                put[0] += now - before[0];
                if (now == before[0]) put[1]++;
                if (now < before[0] || now > before[0] + 1) RESULTS.add("LOST " + item + " at " + at + ": " + before[0] + " to " + now);
                if (GAME.level.getBlockEntity(at) instanceof SharedBlockEntity shared) looked.addIfAbsent(shared);
                drawn(at, item.toString());
            }, null, 1);
        }
        step("stand up", () -> GAME.options.keyShift.setDown(false), null, 5);
        for (int i = 0; i < blocks; i++) {
            final BlockPos at = first.offset(i % wide * 3, 0, i / wide * 4);
            close("m" + i, at.getX() + 0.5, at.getY() + 1.7, at.getZ() + 2.6, at.getX() + 0.5, at.getY() + 0.4, at.getZ() + 0.5);
        }
        step("both sides have the same", () -> {
            RESULTS.add("Put down " + put[0] + ", no room for " + put[1]);
            server(level -> {
                for (int i = 0; i < blocks; i++) {
                    final BlockPos at = first.offset(i % wide * 3, 0, i / wide * 4);
                    if (inBlock(level, at) != inBlock(GAME.level, at)) RESULTS.add("DIFFERENT at " + at + ": " + inBlock(level, at) + " and " + inBlock(GAME.level, at));
                }
            });
        }, null, 10);
        step("the other thread always got a shape", () -> {
            over[0] = true;
            RESULTS.add("Shapes read: " + reads + ", wrong: " + bad);
        }, () -> bad.get() == null, 1);
        step("nothing was lost", () -> {}, () -> RESULTS.stream().noneMatch(line -> line.matches("(LOST|DOUBLE|DIFFERENT|NOTHING DRAWN|ELSEWHERE) .*")), 1);
        final int[] all = new int[1];
        step("count", () -> { for (int i = 0; i < blocks; i++) all[0] += inBlock(GAME.level, first.offset(i % wide * 3, 0, i / wide * 4)); }, null, 1);
        reopen();
        view(first.getX() + 8, first.getY() + 5, first.getZ() + 14, 180, 40);
        step("everything is still there", () -> {}, () -> {
            int now = 0;
            for (int i = 0; i < blocks; i++) now += inBlock(GAME.level, first.offset(i % wide * 3, 0, i / wide * 4));
            return now == all[0];
        }, 100);
        picture("opened-again");
    }

    // ---------------------------------------------------------------- is everything drawn that can be seen?

    private static final java.util.Map<net.minecraft.world.level.block.entity.BlockEntity, Long> DRAWN = new java.util.WeakHashMap<>();

    /** Every renderer notes what it draws, so that something that another mod or the game leaves out is noticed. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void watch() {
        try {
            final var field = net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher.class.getDeclaredField("renderers");
            field.setAccessible(true);
            final var all = new java.util.HashMap<>((java.util.Map<net.minecraft.world.level.block.entity.BlockEntityType<?>, net.minecraft.client.renderer.blockentity.BlockEntityRenderer<?>>) field.get(GAME.getBlockEntityRenderDispatcher()));
            all.replaceAll((type, renderer) -> renderer instanceof Watched ? renderer : new Watched(renderer));
            field.set(GAME.getBlockEntityRenderDispatcher(), all);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private record Watched<T extends net.minecraft.world.level.block.entity.BlockEntity>(net.minecraft.client.renderer.blockentity.BlockEntityRenderer<T> real) implements net.minecraft.client.renderer.blockentity.BlockEntityRenderer<T> {
        @Override
        public void render(T entity, float partial, com.mojang.blaze3d.vertex.PoseStack stack, net.minecraft.client.renderer.MultiBufferSource buffers, int light, int overlay) {
            DRAWN.put(entity, System.nanoTime());
            real.render(entity, partial, stack, buffers, light, overlay);
        }
        @Override public boolean shouldRenderOffScreen(T entity) { return real.shouldRenderOffScreen(entity); }
        @Override public int getViewDistance() { return real.getViewDistance(); }
        @Override public boolean shouldRender(T entity, Vec3 camera) { return real.shouldRender(entity, camera); }
        @Override public AABB getRenderBoundingBox(T entity) { return real.getRenderBoundingBox(entity); }
    }

    /** Whatever a renderer draws outside of the box it gives the game vanishes when only that part of it is on the screen. */
    private static void boxes(String when) {
        final BlockPos here = GAME.player.blockPosition();
        final java.util.Map<String, Double> worst = new java.util.TreeMap<>();
        int looked = 0;
        for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) for (var entity : List.copyOf(GAME.level.getChunk((here.getX() >> 4) + x, (here.getZ() >> 4) + z).getBlockEntities().values())) {
            if (!entity.getClass().getName().startsWith("kompsos")) continue;
            looked++;
            final double[] box = {1e9, 1e9, 1e9, -1e9, -1e9, -1e9};
            final com.mojang.blaze3d.vertex.VertexConsumer out = new com.mojang.blaze3d.vertex.VertexConsumer() {
                @Override
                public com.mojang.blaze3d.vertex.VertexConsumer addVertex(float x, float y, float z) {
                    final double[] to = {x, y, z};
                    for (int i = 0; i < 3; i++) {
                        box[i] = Math.min(box[i], to[i]);
                        box[i + 3] = Math.max(box[i + 3], to[i]);
                    }
                    return this;
                }
                @Override public com.mojang.blaze3d.vertex.VertexConsumer setColor(int r, int g, int b, int a) { return this; }
                @Override public com.mojang.blaze3d.vertex.VertexConsumer setUv(float u, float v) { return this; }
                @Override public com.mojang.blaze3d.vertex.VertexConsumer setUv1(int u, int v) { return this; }
                @Override public com.mojang.blaze3d.vertex.VertexConsumer setUv2(int u, int v) { return this; }
                @Override public com.mojang.blaze3d.vertex.VertexConsumer setNormal(float x, float y, float z) { return this; }
            };
            draw(entity, new com.mojang.blaze3d.vertex.PoseStack(), type -> out);
            if (box[0] > 1e8) continue;
            final AABB given = given(entity).move(Vec3.atLowerCornerOf(entity.getBlockPos()).scale(-1));
            final double most = java.util.stream.DoubleStream.of(given.minX - box[0], given.minY - box[1], given.minZ - box[2], box[3] - given.maxX, box[4] - given.maxY, box[5] - given.maxZ).max().orElse(0);
            final String name = entity instanceof SharedBlockEntity shared ? "shared " + shared.pieces().stream().map(piece -> piece.state().getBlock().asItem().toString()).toList() : entity.getBlockState().toString();
            if (most > 0.001) worst.merge(name, most, Math::max);
        }
        RESULTS.add("Boxes " + when + ": looked at " + looked);
        worst.forEach((name, most) -> RESULTS.add("OUTSIDE by " + String.format(java.util.Locale.ROOT, "%.2f", most) + " " + name));
    }

    private static <T extends net.minecraft.world.level.block.entity.BlockEntity> AABB given(T entity) {
        final var renderer = GAME.getBlockEntityRenderDispatcher().getRenderer(entity);
        return renderer == null ? new AABB(entity.getBlockPos()) : renderer.getRenderBoundingBox(entity);
    }

    /** Every state of every piece of gear alone in its block, against the box its renderer gives. */
    private static void alone() {
        final BlockPos first = TABLE.offset(-20, 0, 6);
        final List<BlockState> states = new ArrayList<>();
        for (var block : net.minecraft.core.registries.BuiltInRegistries.BLOCK) if (Spot.isGear(block.defaultBlockState()) && block != AtRf.SHARED.get()) {
            final List<BlockState> all = block.getStateDefinition().getPossibleStates();
            for (int i = 0, most = Math.min(all.size(), 60); i < most; i++) states.add(all.get(i * all.size() / most));
        }
        step("put down " + states.size() + " states", () -> server(level -> {
            for (int i = 0; i < states.size(); i++) level.setBlock(first.offset(i % 40 * 2, 2 + i / 1600 * 4, i / 40 % 40 * 2), states.get(i), 2 | 16);
        }), null, 60);
        step("boxes", () -> boxes("alone"), null, 2);
        step("nothing sticks out", () -> {}, () -> RESULTS.stream().noneMatch(line -> line.startsWith("OUTSIDE")), 2);
    }

    /** All gear in these blocks that a player sees from here has to have been drawn just now. */
    private static void look(String where, List<BlockPos> blocks, int[] count) {
        final Vec3 eye = GAME.gameRenderer.getMainCamera().getPosition();
        final var frustum = GAME.levelRenderer.getFrustum();
        final long now = System.nanoTime();
        for (BlockPos at : blocks) {
            if (GAME.level.getBlockEntity(at) instanceof SharedBlockEntity shared) {
                for (SharedBlockEntity.Piece piece : shared.pieces())
                    look(where, at, GAME.getBlockEntityRenderDispatcher().getRenderer(piece.entity) == null || eye.distanceTo(Vec3.atCenterOf(at)) > 127 ? shared : piece.entity, piece.placement().out(piece.state().getShape(GAME.level, piece.entity.getBlockPos())).bounds(), eye, frustum, now, count);
            } else if (eye.distanceTo(Vec3.atCenterOf(at)) > 127 && GAME.level.getBlockState(at).getRenderShape() == net.minecraft.world.level.block.RenderShape.MODEL) { // It is part of the world, and only its lamps are not drawn.
            } else if (GAME.level.getBlockEntity(at) != null && GAME.getBlockEntityRenderDispatcher().getRenderer(GAME.level.getBlockEntity(at)) != null) look(where, at, GAME.level.getBlockEntity(at), GAME.level.getBlockState(at).getShape(GAME.level, at).bounds(), eye, frustum, now, count);
        }
    }

    private static void look(String where, BlockPos at, net.minecraft.world.level.block.entity.BlockEntity entity, AABB box, Vec3 eye, net.minecraft.client.renderer.culling.Frustum frustum, long now, int[] count) {
        for (int i = 0; i < 27; i++) {
            final Vec3 point = new Vec3(Mth.lerp(0.1 + i % 3 * 0.4, box.minX, box.maxX), Mth.lerp(0.1 + i / 3 % 3 * 0.4, box.minY, box.maxY), Mth.lerp(0.1 + i / 9 * 0.4, box.minZ, box.maxZ)).add(Vec3.atLowerCornerOf(at));
            if (!frustum.isVisible(new AABB(point, point).inflate(0.01))) continue;
            final BlockHitResult hit = GAME.level.clip(new net.minecraft.world.level.ClipContext(eye, point, net.minecraft.world.level.ClipContext.Block.OUTLINE, net.minecraft.world.level.ClipContext.Fluid.NONE, GAME.player));
            if (hit.getType() != net.minecraft.world.phys.HitResult.Type.MISS && !hit.getBlockPos().equals(at)) continue;
            count[0]++;
            if (now - DRAWN.getOrDefault(entity, 0L) < 200_000_000L) return;
            count[1]++;
            RESULTS.add("HIDDEN " + where + ": " + entity.getBlockState() + " at " + at + " from " + eye + ", distance " + (int) eye.distanceTo(point));
            return;
        }
    }

    /**
     * Mixed gear from every side and through everything that happens to it. An even ATRF_HALF looks at it, uses it and breaks it, an odd
     * one leaves it behind and loads it again. Every number has other gear in other places.
     */
    private static void seen() {
        final int half = System.getenv("ATRF_HALF") == null ? 0 : Integer.parseInt(System.getenv("ATRF_HALF"));
        final java.util.Random random = new java.util.Random(70 + half);
        final List<Item> items = new ArrayList<>(net.minecraft.core.registries.BuiltInRegistries.ITEM.stream().filter(item -> item instanceof kompsos.atrf.block.Placing.Item).toList());
        java.util.Collections.shuffle(items, random);
        final BlockPos first = TABLE.offset(-6, 0, 2);
        final int wide = 6;
        final List<BlockPos> blocks = IntStream.range(0, 24).mapToObj(i -> first.offset(i % wide * 3, 0, i / wide * 4)).toList();
        final int[] count = new int[2], sum = new int[2];
        final java.util.function.ToIntFunction<net.minecraft.world.level.Level> total = level -> blocks.stream().mapToInt(at -> inBlock(level, at)).sum();
        step("a floor with walls", () -> server(level -> {
            for (BlockPos pos : BlockPos.betweenClosed(first.offset(-8, -1, -8), first.offset(30, 6, 24))) level.setBlock(pos, (pos.getY() < first.getY() ? Blocks.SMOOTH_STONE : Blocks.AIR).defaultBlockState(), 2);
            for (BlockPos at : blocks) level.setBlockAndUpdate(at.north(), Blocks.STONE.defaultBlockState());
        }), () -> GAME.level.getBlockState(blocks.getLast().north()).is(Blocks.STONE), 60);
        step("shaders, when there are some", () -> {
            try {
                Class.forName("net.irisshaders.iris.Iris").getMethod("reload").invoke(null); // Another mod can stop them from loading when the game starts.
            } catch (ReflectiveOperationException e) {
                RESULTS.add("No shaders: " + e);
            }
        }, null, 5);
        step("watch", SelfTest::watch, null, 1);
        for (int n = 0; n < 96; n++) {
            final Item item = items.get(n % items.size());
            final BlockPos at = blocks.get(n % blocks.size());
            final boolean wall = random.nextInt(4) == 0, sneaks = random.nextInt(4) > 0;
            final Vec3 point = wall ? new Vec3(random.nextDouble(), random.nextDouble(), 1) : new Vec3(random.nextDouble(), 1, random.nextDouble());
            final float yaw = random.nextInt(360) - 180;
            step("stand there", () -> {
                GAME.player.getAbilities().flying = true;
                GAME.player.moveTo(at.getX() + 0.5, at.getY() + 0.4, at.getZ() + 2.2, yaw, 40);
                take(new ItemStack(item));
                GAME.options.keyShift.setDown(sneaks);
            }, null, 3);
            step("put down " + item, () -> click(wall ? at.north() : at.below(), point, wall ? Direction.SOUTH : Direction.UP), null, 2);
        }
        sneak(false);
        emptyHand();
        step("stand up", () -> {
            sum[0] = total.applyAsInt(GAME.level);
            server(level -> level.players().getFirst().setGameMode(net.minecraft.world.level.GameType.SPECTATOR));
        }, () -> GAME.player.isSpectator(), 40);
        step("boxes", () -> boxes("mixed"), null, 1);
        if (half % 2 == 0) for (int n = 0; n < 45; n++) looks("side " + n, blocks, random, n % 3 == 0 ? 1.5 : n % 3 == 1 ? 7 : 25, count);
        pictures("a", first);

        // Someone uses and breaks one piece in each block, and puts another in.
        step("back to building", () -> server(level -> level.players().getFirst().setGameMode(net.minecraft.world.level.GameType.CREATIVE)), () -> GAME.player.isCreative(), 40);
        if (half % 2 == 0) for (BlockPos at : blocks) for (int act = 0; act < 3; act++) {
            final int what = act;
            final int[] before = new int[1];
            final double turn = random.nextDouble() * 0.8 - 0.4;
            step("look at a piece", () -> {
                before[0] = inBlock(GAME.level, at);
                GAME.player.getAbilities().flying = true;
                GAME.player.moveTo(at.getX() + 0.5 + turn, at.getY() + 0.2, at.getZ() + 2.4, 180, 30);
                if (!(GAME.level.getBlockEntity(at) instanceof SharedBlockEntity shared)) return;
                final var piece = List.copyOf(shared.pieces()).getFirst();
                final Vec3 way = piece.placement().out(piece.state().getShape(GAME.level, piece.entity.getBlockPos())).bounds().getCenter().add(Vec3.atLowerCornerOf(at)).subtract(GAME.player.getEyePosition());
                GAME.player.setYRot((float) Math.toDegrees(Math.atan2(-way.x, way.z)));
                GAME.player.setXRot((float) -Math.toDegrees(Math.atan2(way.y, Math.hypot(way.x, way.z))));
            }, null, 3);
            step(what == 1 ? "break it" : "use it", () -> {
                if (what == 1) GAME.gameMode.startDestroyBlock(at, Direction.UP);
                else if (GAME.hitResult instanceof BlockHitResult hit && hit.getBlockPos().equals(at)) GAME.gameMode.useItemOn(GAME.player, InteractionHand.MAIN_HAND, hit);
            }, null, 4);
            step("the rest is still there", () -> {
                if (GAME.screen != null) GAME.setScreen(null);
                final int now = inBlock(GAME.level, at);
                if (now < before[0] - (what == 1 ? 1 : 0) || now > before[0]) RESULTS.add("LOST by " + (what == 1 ? "breaking" : "using") + " at " + at + ": " + before[0] + " to " + now);
                drawn(at, "act " + what);
                look("after act " + what, List.of(at), count);
            }, null, 1);
        }
        step("both sides have the same", () -> {
            sum[1] = total.applyAsInt(GAME.level);
            RESULTS.add("Pieces: " + sum[0] + ", after breaking some " + sum[1]);
            server(level -> { for (BlockPos at : blocks) if (inBlock(level, at) != inBlock(GAME.level, at)) RESULTS.add("DIFFERENT at " + at + ": " + inBlock(level, at) + " and " + inBlock(GAME.level, at)); });
            server(level -> level.players().getFirst().setGameMode(net.minecraft.world.level.GameType.SPECTATOR));
        }, () -> GAME.player.isSpectator(), 40);

        if (half % 2 != 0) {
            step("far away", () -> server(level -> level.players().getFirst().teleportTo(3000, 0, 3000)), () -> GAME.level.getBlockEntity(first) == null && GAME.player.getX() > 2000, 200);
            pause(20);
            step("and back", () -> server(level -> level.players().getFirst().teleportTo(first.getX(), first.getY() + 3, first.getZ() + 6)), () -> total.applyAsInt(GAME.level) == sum[1], 200);
            pause(40);
            for (int n = 0; n < 6; n++) looks("back " + n, blocks, random, 5, count);
            step("draw the world again", () -> GAME.levelRenderer.allChanged(), null, 40);
            for (int n = 0; n < 6; n++) looks("drawn again " + n, blocks, random, 5, count);
            final java.util.concurrent.CompletableFuture<?>[] load = new java.util.concurrent.CompletableFuture<?>[1];
            step("load the resources again", () -> load[0] = GAME.reloadResourcePacks(), () -> load[0].isDone() && GAME.getOverlay() == null, 1200);
            step("watch", SelfTest::watch, null, 20);
            for (int n = 0; n < 6; n++) looks("resources again " + n, blocks, random, 5, count);
            pictures("b", first);
            for (int far : new int[]{60, 100, 180}) {
                step("away " + far, () -> {
                    GAME.player.moveTo(first.getX() + 7, first.getY() + 14, first.getZ() + far, 180, 8);
                }, null, 14);
                step("look from " + far, () -> look("far " + far, blocks, count), null, 1);
            }
        }
        picture("far");
        step("nothing was hidden", () -> RESULTS.add("Looked at " + count[0] + ", hidden " + count[1]), () -> count[0] > 200 && RESULTS.stream().noneMatch(line -> line.matches("(HIDDEN|LOST|DOUBLE|DIFFERENT|NOTHING DRAWN|ELSEWHERE|OUTSIDE) .*")), 2);
    }

    private static void pictures(String name, BlockPos first) {
        for (int i = 0; i < 4; i++) close(name + i, first.getX() + 7.5 + (i % 2 == 0 ? -4 : 4), first.getY() + 4, first.getZ() + (i < 2 ? 7 : 16), first.getX() + 7.5 + (i % 2 == 0 ? -4 : 4), first.getY(), first.getZ() + (i < 2 ? 2 : 9));
    }

    private static void looks(String name, List<BlockPos> blocks, java.util.Random random, double far, int[] count) {
        final BlockPos at = blocks.get(random.nextInt(blocks.size()));
        final double around = random.nextDouble() * 7, up = 0.3 + random.nextDouble() * far * 0.6;
        final Vec3 eye = new Vec3(at.getX() + 0.5 + Math.sin(around) * far, at.getY() + up, at.getZ() + 0.5 + Math.cos(around) * far);
        final Vec3 way = Vec3.atCenterOf(at).subtract(eye);
        // Mostly not in the middle of the screen: what is at its edge is easier to lose.
        final float yaw = (float) Math.toDegrees(Math.atan2(-way.x, way.z)) + random.nextInt(80) - 40, pitch = (float) -Math.toDegrees(Math.atan2(way.y, Math.hypot(way.x, way.z))) + random.nextInt(40) - 20;
        step("go to " + name, () -> GAME.player.moveTo(eye.x, eye.y - 1.62, eye.z, yaw, Math.clamp(pitch, -90, 90)), null, 7);
        step("look from " + name, () -> look(name, blocks, count), null, 1);
    }

    private static int inBlock(net.minecraft.world.level.Level level, BlockPos at) {
        return level.getBlockEntity(at) instanceof SharedBlockEntity shared ? shared.pieces().size() : Spot.isGear(level.getBlockState(at)) ? 1 : 0;
    }

    /** Draws what is in a block once more, and looks where each piece ends up. */
    private static void drawn(BlockPos at, String last) {
        final long there = GAME.level.getChunkAt(at).getBlockEntities().keySet().stream().filter(pos -> pos.asLong() == at.asLong()).count();
        if (there > 1) RESULTS.add("DOUBLE at " + at + " after " + last);
        if (!(GAME.level.getBlockEntity(at) instanceof SharedBlockEntity shared)) return;
        for (SharedBlockEntity.Piece piece : shared.pieces()) {
            final double[] box = {99, 99, 99, -99, -99, -99};
            final int[] count = new int[1];
            final com.mojang.blaze3d.vertex.VertexConsumer out = new com.mojang.blaze3d.vertex.VertexConsumer() {
                @Override
                public com.mojang.blaze3d.vertex.VertexConsumer addVertex(float x, float y, float z) {
                    final double[] to = {x, y, z};
                    for (int i = 0; i < 3; i++) {
                        box[i] = Math.min(box[i], to[i]);
                        box[i + 3] = Math.max(box[i + 3], to[i]);
                    }
                    count[0]++;
                    return this;
                }
                @Override public com.mojang.blaze3d.vertex.VertexConsumer setColor(int r, int g, int b, int a) { return this; }
                @Override public com.mojang.blaze3d.vertex.VertexConsumer setUv(float u, float v) { return this; }
                @Override public com.mojang.blaze3d.vertex.VertexConsumer setUv1(int u, int v) { return this; }
                @Override public com.mojang.blaze3d.vertex.VertexConsumer setUv2(int u, int v) { return this; }
                @Override public com.mojang.blaze3d.vertex.VertexConsumer setNormal(float x, float y, float z) { return this; }
            };
            final var stack = new com.mojang.blaze3d.vertex.PoseStack();
            piece.placement().apply(stack);
            if (piece.state().getRenderShape() == net.minecraft.world.level.block.RenderShape.MODEL)
                GAME.getBlockRenderer().renderSingleBlock(piece.state(), stack, type -> out, 0xF000F0, 0, net.neoforged.neoforge.client.model.data.ModelData.EMPTY, null);
            final int base = count[0];
            draw(piece.entity, stack, type -> out);
            final var shape = piece.placement().out(piece.state().getShape(GAME.level, piece.entity.getBlockPos())).bounds();
            final boolean near = box[0] < shape.maxX && box[3] > shape.minX && box[1] < shape.maxY && box[4] > shape.minY - 0.01 && box[2] < shape.maxZ && box[5] > shape.minZ;
            if (count[0] == 0 || !near || last.equals(piece.state().getBlock().asItem().toString()) && System.getenv("ATRF_ALL") != null)
                RESULTS.add((count[0] == 0 ? "NOTHING DRAWN " : near ? "" : "ELSEWHERE ") + piece.state() + " " + piece.placement() + " points " + base + "+" + (count[0] - base) + " " + java.util.Arrays.toString(box) + " shape " + shape);
        }
    }

    private static <T extends net.minecraft.world.level.block.entity.BlockEntity> void draw(T entity, com.mojang.blaze3d.vertex.PoseStack stack, net.minecraft.client.renderer.MultiBufferSource out) {
        final var renderer = GAME.getBlockEntityRenderDispatcher().getRenderer(entity);
        if (renderer != null) renderer.render(entity, 1, stack, out, 0xF000F0, 0);
    }

    /** Every antenna on the floor, on a wall, and in a shared block, and all of them from far away. ATRF_HALF=0 or 1 takes every other one. */
    private static void antennas() {
        final List<Gear> all = java.util.Arrays.stream(Gear.values()).filter(g -> g.antenna && (System.getenv("ATRF_HALF") == null || g.ordinal() % 2 == Integer.parseInt(System.getenv("ATRF_HALF")))).toList();
        final BlockPos first = TABLE.offset(-6, 0, 8);
        step("a place for them", () -> server(level -> {
            for (BlockPos pos : BlockPos.betweenClosed(first.offset(-8, -1, -16), first.offset(70, 6, 16))) level.setBlock(pos, (pos.getY() < first.getY() ? Blocks.SMOOTH_STONE : Blocks.AIR).defaultBlockState(), 2);
            for (int i = 0; i < all.size(); i++) {
                final BlockState state = AtRf.GEAR.get(all.get(i)).get().defaultBlockState();
                final BlockPos at = first.east(i * 4);
                level.setBlockAndUpdate(at, state);
                level.setBlockAndUpdate(at.offset(0, 1, 5), Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(at.offset(0, 1, 6), state.setValue(GearBlock.WALL, true).setValue(GearBlock.FACING, Direction.SOUTH));
            }
        }), () -> GAME.level.getBlockState(first).is(AtRf.GEAR.get(all.getFirst()).get()), 60);
        for (int i = 0; i < all.size(); i++) {
            final BlockPos at = first.offset(i * 4, 0, 12);
            final ItemStack stack = new ItemStack(AtRf.GEAR.get(all.get(i)).get());
            view(at.getX() + 0.5, at.getY(), at.getZ() + 3, 180, 25);
            hold(stack);
            sneak(true);
            step("put down " + all.get(i).id(), () -> click(at.below(), new Vec3(0.2, 1, 0.75), Direction.UP), () -> GAME.level.getBlockState(at).is(AtRf.SHARED), 40);
            sneak(false);
        }
        step("through everything", () -> server(level -> level.players().getFirst().setGameMode(net.minecraft.world.level.GameType.SPECTATOR)), () -> GAME.player.isSpectator(), 40);
        for (int i = 0; i < all.size(); i++) for (int kind = 0; kind < 3; kind++) {
            final BlockPos at = first.offset(i * 4, kind == 1 ? 1 : 0, kind * 6);
            final String name = all.get(i).id() + "-" + List.of("floor", "wall", "shared").get(kind);
            close(name, at.getX() + 1.7, at.getY() + 2.1, at.getZ() + 4.2, at.getX() + 0.5, at.getY() + 0.9, at.getZ() + 0.5);
        }
        step("no block has a second block entity", () -> {}, () -> all.stream().map(g -> first.offset(all.indexOf(g) * 4, 0, 12)).allMatch(at -> GAME.level.getChunkAt(at).getBlockEntities().keySet().stream().filter(pos -> pos.asLong() == at.asLong()).count() == 1), 20);
        step("far away", () -> GAME.options.renderDistance().set(12), null, 1);
        view(first.getX() + 14.5, first.getY(), first.getZ() + 150, 180, 0);
        pause(40);
        picture("far-away");
    }

    /** Serial ports on blocks of every size, and gear that shares a block. */
    private static void shared() {
        final var blocks = List.of(net.minecraft.world.level.block.Blocks.STONE, net.minecraft.world.level.block.Blocks.STONE_SLAB, net.minecraft.world.level.block.Blocks.OAK_FENCE,
                net.minecraft.world.level.block.Blocks.END_PORTAL_FRAME, net.minecraft.world.level.block.Blocks.STONE_BRICK_WALL, net.minecraft.world.level.block.Blocks.OAK_STAIRS,
                net.minecraft.world.level.block.Blocks.LANTERN, net.minecraft.world.level.block.Blocks.LIGHTNING_ROD);
        final BlockPos row = TABLE.offset(-2, -1, 6);
        step("a place for it", () -> server(level -> {
            for (BlockPos pos : BlockPos.betweenClosed(TABLE.offset(-4, -1, -4), TABLE.offset(16, 5, 10))) level.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
            for (int i = 0; i < blocks.size(); i++) level.setBlockAndUpdate(row.east(i * 2), blocks.get(i).defaultBlockState());
            for (int x = -1; x <= 3; x++) level.setBlockAndUpdate(TABLE.offset(x, -1, 0), net.minecraft.world.level.block.Blocks.SMOOTH_STONE.defaultBlockState());
        }), () -> GAME.level.getBlockState(TABLE.below()).is(net.minecraft.world.level.block.Blocks.SMOOTH_STONE), 60);
        for (int i = 0; i < blocks.size(); i++) {
            final BlockPos at = row.east(i * 2);
            view(at.getX() + 0.5, at.getY(), at.getZ() + 3, 180, 25);
            for (Direction side : List.of(Direction.UP, Direction.SOUTH, Direction.EAST)) {
                hold(new ItemStack(AtRf.SERIAL_PORT_ITEM.get()));
                step("port on the " + side + " of " + blocks.get(i).getName().getString(), () -> click(at, side), () -> GAME.level.getBlockState(at.relative(side)).is(AtRf.SERIAL_PORT), 40);
            }
        }
        close("s0-ports", row.getX() + 3, row.getY() + 2.6, row.getZ() + 4.5, row.getX() + 3, row.getY() + 0.6, row.getZ());
        close("s1-ports", row.getX() + 11, row.getY() + 2.6, row.getZ() + 4.5, row.getX() + 11, row.getY() + 0.6, row.getZ());
        step("a port is as large as its side", () -> {}, () -> {
            final var stone = GAME.level.getBlockState(row.above()).getShape(GAME.level, row.above()).bounds();
            final var slab = GAME.level.getBlockState(row.east(2).above()).getShape(GAME.level, row.east(2).above()).bounds();
            final var fence = GAME.level.getBlockState(row.east(4).above()).getShape(GAME.level, row.east(4).above()).bounds();
            RESULTS.add("Ports: " + stone + " " + slab + " " + fence);
            return stone.getXsize() > 0.99 && slab.minY < -0.49 && fence.getXsize() < 0.3;
        }, 20);

        onTable("a keyboard", new ItemStack(AtRf.KEYBOARD_ITEM.get()), 8, 10, 180, false, 0);
        step("it stands alone", () -> {}, () -> GAME.level.getBlockState(TABLE).is(AtRf.DESK), 20);
        onTable("a hub behind it", new ItemStack(AtRf.HUB_ITEM.get()), 8, 2, 180, false, 2);
        step("take everything away", () -> server(level -> level.removeBlock(TABLE, false)), () -> GAME.level.getBlockState(TABLE).isAir(), 20);

        onTable("a turned radio", new ItemStack(AtRf.GEAR.get(Gear.MIDLANTERN_CB).get()), 6, 5, 202, true, 1);
        step("it is turned", () -> {}, () -> table().pieces().iterator().next().placement().turn() != 0, 10);
        onTable("a paddle", new ItemStack(AtRf.GEAR.get(Gear.VIBROBLOCK_PADDLE).get()), 13, 12, 180, false, 2);
        hold(new ItemStack(AtRf.GEAR.get(Gear.HARRISITE_TRANSMITTER).get()));
        step("a transmitter has no room", () -> click(TABLE.below(), new Vec3(0.5, 1, 0.5), Direction.UP), null, 10);
        step("nothing was put down", () -> {}, () -> pieces() == 2, 10);
        joinPieces();
        picture("s2-table");
        close("s3-table", TABLE.getX() + 1.6, TABLE.getY() + 1.4, TABLE.getZ() + 1.8, TABLE.getX() + 0.5, TABLE.getY() + 0.1, TABLE.getZ() + 0.4);
        close("s4-behind", TABLE.getX() + 1.2, TABLE.getY() + 1.4, TABLE.getZ() - 1.4, TABLE.getX() + 0.5, TABLE.getY() + 0.1, TABLE.getZ() + 0.5);
        reopen();
        step("both are still there and joined", () -> {}, () -> pieces() == 2 && joined(), 100);
        view(TABLE.getX() + 0.5, TABLE.getY() - 0.4, TABLE.getZ() + 2.2, 180, 30);
        emptyHand();
        step("look at the paddle", () -> lookAtPiece(piece(AtRf.GEAR.get(Gear.VIBROBLOCK_PADDLE).get(), 0)), null, 4);
        picture("s5-aimed");
        step("break it", () -> GAME.gameMode.startDestroyBlock(TABLE, Direction.UP), () -> pieces() == 1 && piece(AtRf.GEAR.get(Gear.MIDLANTERN_CB).get(), 0) != null, 20);
        step("its cable is gone", () -> {}, () -> !joined(), 20);
        step("use the radio", () -> {
            lookAtPiece(piece(AtRf.GEAR.get(Gear.MIDLANTERN_CB).get(), 0));
            sneakUse();
        }, () -> GAME.screen != null, 20);
        picture("s6-radio");
        step("away", () -> GAME.setScreen(null), null, 2);
        sneak(false);

        view(TABLE.getX() + 0.5, TABLE.getY() - 0.4, TABLE.getZ() + 2.2, 180, 30);
        step("a computer beside it", () -> server(level -> {
            level.removeBlock(TABLE, false);
            level.setBlockAndUpdate(CASE_AT, level.getBlockState(TestBench.SPREAD_CASE).setValue(DeskBlock.FACING, Direction.SOUTH));
        }), () -> GAME.level.getBlockState(CASE_AT).is(AtRf.DESK) && GAME.level.getBlockState(TABLE).isAir(), 40);
        onTable("a turned keyboard", new ItemStack(AtRf.KEYBOARD_ITEM.get()), 8, 6, 158, true, 1);
        hold(new ItemStack(AtRf.PERIPHERAL_CABLE.get()));
        step("cable from the keyboard", () -> clickPiece(piece(AtRf.DESK.get(), 0)), () -> GAME.player.getMainHandItem().has(AtRf.CABLE_START), 20);
        step("into the computer", () -> use(CASE_AT, CASE_FRONT), () -> GAME.level.getBlockEntity(CASE_AT) instanceof DeskBlockEntity desk && desk.cable(DeskBlockEntity.KEYBOARD) != null, 40);
        close("s7-keyboard", TABLE.getX() + 1.4, TABLE.getY() + 1.8, TABLE.getZ() + 2.6, TABLE.getX() + 1.4, TABLE.getY() + 0.1, TABLE.getZ() + 0.4);
        step("take the table away", () -> server(level -> level.destroyBlock(TABLE, true)), () -> GAME.level.getBlockEntity(CASE_AT) instanceof DeskBlockEntity desk && desk.cable(DeskBlockEntity.KEYBOARD) == null, 40);
    }

    /** One player puts gear into a block, and the other one sees it, uses it and takes a piece away. */
    private static void sharedTogether(boolean one) {
        final double x = TABLE.getX() + (one ? 0.2 : 1.1), y = TABLE.getY() - 0.4, z = TABLE.getZ() + 2.4;
        for (int i = 1; i <= 6; i++) view(x * i / 6, y + 1, -3 + (z + 3) * i / 6, 180, 30); // A server doesn't believe in one large step.
        final Block paddle = AtRf.GEAR.get(Gear.VIBROBLOCK_PADDLE).get(), radio = AtRf.GEAR.get(Gear.MIDLANTERN_CB).get();
        if (one) {
            hold(new ItemStack(Blocks.SMOOTH_STONE));
            step("a table", () -> click(TABLE.below(2), Direction.UP), () -> GAME.level.getBlockState(TABLE.below()).is(Blocks.SMOOTH_STONE), 40);
            onTable("a turned radio", new ItemStack(radio), 6, 5, 202, true, 1);
            onTable("a paddle", new ItemStack(paddle), 13, 12, 180, false, 2);
            joinPieces();
            picture("t4-shared");
            step("the other one takes the paddle", () -> {}, () -> pieces() == 1 && piece(radio, 0) != null && !joined(), 2400);
            pause(20);
        } else {
            step("both pieces and their cable", () -> {}, () -> pieces() == 2 && joined() && piece(radio, 0).placement().turn() != 0, 2400);
            pause(20);
            picture("t4-shared");
            emptyHand();
            step("look at the paddle", () -> lookAtPiece(piece(paddle, 0)), null, 4);
            step("take it", () -> GAME.gameMode.startDestroyBlock(TABLE, Direction.UP), () -> pieces() == 1 && piece(radio, 0) != null, 40);
            pause(60);
        }
    }

    private static void joinPieces() {
        hold(new ItemStack(AtRf.AUDIO_CABLE.get()));
        step("cable from the paddle", () -> clickPiece(piece(AtRf.GEAR.get(Gear.VIBROBLOCK_PADDLE).get(), 0)), () -> GAME.player.getMainHandItem().has(AtRf.CABLE_START), 20);
        step("into the radio in the same block", () -> clickPiece(piece(AtRf.GEAR.get(Gear.MIDLANTERN_CB).get(), 0)), SelfTest::joined, 40);
    }

    private static boolean joined() {
        final var paddle = piece(AtRf.GEAR.get(Gear.VIBROBLOCK_PADDLE).get(), 0);
        final var radio = piece(AtRf.GEAR.get(Gear.MIDLANTERN_CB).get(), 0);
        return radio != null && (paddle != null && Spot.same(radio.entity.getBlockPos(), ((CabledBlockEntity) paddle.entity).cable(0))
                || java.util.stream.IntStream.range(0, ((CabledBlockEntity) radio.entity).sockets()).anyMatch(i -> ((CabledBlockEntity) radio.entity).cable(i) != null));
    }

    /** The top of a piece in the middle of it. */
    private static Vec3 top(SharedBlockEntity.Piece piece) {
        final AABB box = piece.placement().out(piece.state().getShape(GAME.level, piece.entity.getBlockPos())).bounds();
        return new Vec3(box.getCenter().x, box.maxY, box.getCenter().z);
    }

    private static void clickPiece(SharedBlockEntity.Piece piece) {
        click(TABLE, top(piece), Direction.UP);
    }

    private static void lookAtPiece(SharedBlockEntity.Piece piece) {
        final Vec3 way = top(piece).add(Vec3.atLowerCornerOf(TABLE)).subtract(GAME.player.getEyePosition());
        GAME.player.setYRot((float) Math.toDegrees(Math.atan2(-way.x, way.z)));
        GAME.player.setXRot((float) -Math.toDegrees(Math.atan2(way.y, Math.hypot(way.x, way.z))));
    }

    /** A sneak click with an empty hand. */
    private static void sneakUse() {
        GAME.player.setShiftKeyDown(true);
        GAME.player.connection.send(new net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket(GAME.player, net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket.Action.PRESS_SHIFT_KEY));
        GAME.options.keyShift.setDown(true);
        GAME.player.input.shiftKeyDown = true;
        clickPiece(piece(AtRf.GEAR.get(Gear.MIDLANTERN_CB).get(), 0));
    }

    /** Plugs a cable in at both ends. */
    private static void plug(String name, CableItem cable, BlockPos from, Vec3 fromPoint, BlockPos to, Vec3 toPoint, BooleanSupplier done) {
        hold(new ItemStack(cable));
        step("cable for the " + name, () -> use(from, fromPoint), null, 5);
        step("plug in the " + name, () -> use(to, toPoint), done, done == null ? 5 : 40);
    }

    private static void fit(Part part, Slot slot) {
        hold(AtRf.stack(part));
        step("fit " + part.label(), () -> flat(TestBench.WORKSHOP, top(slot)), () -> computer().part(slot).is(item(part)), 40);
    }

    private static Vec3 top(Slot slot) {
        final Vec3 center = slot.box.getCenter();
        return new Vec3(center.x, slot.box.maxY, center.z);
    }

    private static Item item(Part part) {
        return AtRf.stack(part).getItem();
    }

    private static boolean is(BlockPos pos, net.minecraft.world.level.block.state.properties.BooleanProperty property) {
        final BlockState state = GAME.level.getBlockState(pos);
        return state.hasProperty(property) && state.getValue(property);
    }

    /** Clicks a point on a desk, given in model units. */
    private static void use(BlockPos pos, Vec3 point) {
        if (!GAME.level.getBlockState(pos).hasProperty(DeskBlock.FACING)) {
            click(pos, point.scale(1 / 16.0), Direction.UP);
            return;
        }
        click(pos, DeskBlock.toWorld(GAME.level.getBlockState(pos).getValue(DeskBlock.FACING), point.x, point.y, point.z), Direction.UP);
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
        final KeyboardScreen screen = GAME.screen instanceof KeyboardScreen open ? open : new ComputerScreen(computer(), computer());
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
        return HeldLaptop.find(GAME.level, subject);
    }

    private static DeskBlockEntity keyboard() {
        return (DeskBlockEntity) GAME.level.getBlockEntity(TestBench.SPREAD_KEYBOARD);
    }

    private static String text() {
        return computer().screen.text();
    }

    /** Every block of the mod in a row, every item in chests, and what the blocks of the bench drop. */
    private static void exhibition(ServerLevel level) {
        final List<ItemStack> items = new ArrayList<>();
        int x = 0;
        for (var id : net.minecraft.core.registries.BuiltInRegistries.BLOCK.keySet().stream().filter(id -> id.getNamespace().equals(AtRf.ID)).sorted().toList()) {
            level.setBlock(new BlockPos(24 + x % 18 * 2, -60, 30 + x / 18 * 3), net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(id).defaultBlockState(), 2);
            x++;
        }
        for (var id : net.minecraft.core.registries.BuiltInRegistries.ITEM.keySet().stream().filter(id -> id.getNamespace().equals(AtRf.ID)).sorted().toList()) items.add(new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(id)));
        for (BlockPos pos : BlockPos.betweenClosed(-14, -61, -16, 16, -52, 14)) {
            final var block = level.getBlockEntity(pos);
            if (block != null && net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()).getNamespace().equals(AtRf.ID))
                items.addAll(net.minecraft.world.level.block.Block.getDrops(level.getBlockState(pos), level, pos.immutable(), block));
        }
        for (int i = 0; i < items.size(); i++) {
            final BlockPos chest = new BlockPos(24 + i / 27 * 2, -60, 45);
            if (i % 27 == 0) level.setBlockAndUpdate(chest, net.minecraft.world.level.block.Blocks.BARREL.defaultBlockState());
            ((net.minecraft.world.level.block.entity.BarrelBlockEntity) level.getBlockEntity(chest)).setItem(i % 27, items.get(i));
        }
    }

    private static void writeDown(ServerLevel level, String file) {
        final List<String> lines = new ArrayList<>();
        for (BlockPos[] box : new BlockPos[][]{{new BlockPos(-14, -61, -16), new BlockPos(16, -52, 14)}, {new BlockPos(20, -61, 28), new BlockPos(64, -57, 46)}}) for (BlockPos pos : BlockPos.betweenClosed(box[0], box[1])) {
            final var state = level.getBlockState(pos);
            final var block = level.getBlockEntity(pos);
            if (block == null && !net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals(AtRf.ID)) continue;
            lines.add(pos.toShortString() + "\t" + state + "\t" + (block == null ? "" : net.minecraft.nbt.NbtUtils.structureToSnbt(block.saveWithFullMetadata(level.registryAccess())).replaceAll("\\s*\n\\s*", " ")));
        }
        try {
            Files.write(java.nio.file.Path.of(file), lines);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
}
