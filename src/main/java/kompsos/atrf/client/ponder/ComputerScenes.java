package kompsos.atrf.client.ponder;

import kompsos.atrf.AtRf;
import kompsos.atrf.block.Chassis;
import kompsos.atrf.block.DeskBlock;
import kompsos.atrf.block.Piece;
import kompsos.atrf.block.Slot;
import kompsos.atrf.vm.Part;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Scenes about desktop computers. */
final class ComputerScenes {
    private ComputerScenes() {}

    /** Where a cable goes into the back of a flat case. */
    private static Vec3 back(BlockPos pos, double x) {
        return Stage.point(pos, x, 3, 15);
    }

    static void setup(SceneBuilder scene, SceneBuildingUtil util) {
        final Stage stage = new Stage(scene, util, "computer_setup", "Setting up a computer", 4, 1.7F);
        final BlockPos computer = Stage.at(3, 1, 1), desk = Stage.at(1, 1, 1);
        stage.put(computer, Piece.CASE).put(desk, Piece.MONITOR, Piece.KEYBOARD, Piece.MOUSE).ready();

        stage.show(computer);
        stage.say("A computer needs a monitor, a keyboard and a mouse", Stage.point(computer, 8, 4, 9));
        stage.show(desk);
        stage.say("They can stand in blocks of their own, or share the block of the computer when you click it with them", Stage.point(desk, 8, 12, 6));

        scene.rotateCameraY(180);
        scene.idle(25);
        final int shown = stage.start("Click the monitor and then the computer with a Display Cable, in any order", Stage.point(desk, 8, 6, 15));
        stage.lay(AtRf.DISPLAY_CABLE.toStack(), Stage.point(desk, 8, 6, 15), back(computer, 8), computer, Stage.DISPLAY, desk);
        scene.idle(Math.max(0, shown - 60));
        final int joined = stage.start("Keyboard and mouse need a Peripheral Cable each", back(computer, 13));
        stage.lay(AtRf.PERIPHERAL_CABLE.toStack(), Stage.point(desk, 10, 1.4, 4), back(computer, 13.5), computer, Stage.KEYBOARD, desk);
        stage.lay(AtRf.PERIPHERAL_CABLE.toStack(), Stage.point(desk, 2, 1.1, 4), back(computer, 11.5), computer, Stage.MOUSE, desk);
        scene.idle(Math.max(0, joined - 120));
        stage.say("Both kinds reach 8 blocks and find their own way along the floor", Stage.point(Stage.at(2, 1, 1), 8, 0, 15));

        scene.rotateCameraY(-180);
        scene.idle(25);
        stage.click(Stage.point(computer, 2.5, 2.7, 4), 24);
        scene.idle(16);
        stage.power(computer, desk);
        final Stage.Console console = stage.new Console(computer);
        console.print("Memory test: OK", "Starting the system ...", "");
        console.prompt();
        stage.say("The power button is in the front of the case", Stage.point(computer, 2.5, 1.9, 4));
        stage.click(Stage.point(desk, 8, 12, 6), 30);
        stage.say("Click the monitor or the keyboard to use the computer. Shift+Esc steps away again", Stage.point(desk, 8, 6, 5));
        console.type("echo hello");
        console.print("hello");
        console.prompt();
        scene.overlay().showControls(Stage.point(desk, 8, 12, 6), net.createmod.catnip.math.Pointing.DOWN, 40).rightClick().whileSneaking();
        stage.say("Sneak and click for a close-up of its screen", Stage.point(desk, 8, 6, 5));
        scene.markAsFinished();
    }

    /** Loosens or tightens both screws, and opens or shuts the lid before or after that. */
    private static void lid(Stage stage, BlockPos pos, Chassis kind, boolean open) {
        if (!open) swing(stage, pos, false);
        for (int i = 0; i < 2; i++) {
            final String screw = "screw" + i;
            stage.click(Stage.point(pos, kind.screw(i).x, kind.screw(i).y + 1, kind.screw(i).z), AtRf.SCREWDRIVER.toStack());
            stage.data(pos, tag -> tag.putBoolean(screw, open));
            stage.scene.idle(26);
        }
        if (open) swing(stage, pos, true);
    }

    private static void swing(Stage stage, BlockPos pos, boolean open) {
        stage.click(open ? Stage.point(pos, 8, 4, 9) : Stage.point(pos, 8, 15, 15), 20);
        stage.scene.idle(8);
        if (open) stage.state(pos, state -> state.setValue(DeskBlock.OPEN, true));
        stage.data(pos, tag -> tag.putBoolean("lid", open));
        stage.scene.idle(24);
        if (!open) stage.state(pos, state -> state.setValue(DeskBlock.OPEN, false));
    }

    private static AABB box(BlockPos pos, Chassis kind, Slot slot) {
        final AABB box = kind.fromCase(slot.box);
        return new AABB(box.minX / 16, box.minY / 16, box.minZ / 16, box.maxX / 16, box.maxY / 16, box.maxZ / 16).move(pos).inflate(0.01);
    }

    private static void name(Stage stage, BlockPos pos, Chassis kind, String text, Slot... slots) {
        AABB all = box(pos, kind, slots[0]);
        for (Slot slot : slots) all = all.minmax(box(pos, kind, slot));
        stage.scene.overlay().chaseBoundingBoxOutline(PonderPalette.BLUE, slots[0], all, 70);
        stage.say(text, new Vec3(all.getCenter().x, all.maxY, all.getCenter().z));
    }

    private static Vec3 over(BlockPos pos, Chassis kind, Slot slot) {
        final AABB box = box(pos, kind, slot);
        return new Vec3(box.getCenter().x, box.maxY + 0.1, box.getCenter().z);
    }

    static void inside(SceneBuilder scene, SceneBuildingUtil util) {
        final Stage stage = new Stage(scene, util, "computer_inside", "Opening a computer", 3, 2.6F);
        final BlockPos pos = Stage.at(1, 1, 1);
        final Chassis kind = Cast.READY_MADE;
        stage.put(pos, Piece.CASE).ready();
        scene.world().showSection(stage.at(pos), net.minecraft.core.Direction.DOWN);
        scene.idle(15);

        stage.say("Switch a computer off before you open it, and take a monitor on top of it away", Stage.point(pos, 8, 4, 9));
        final int time = stage.start("Loosen both screws with a Screwdriver, then click the lid", Stage.point(pos, 8, 4, 9));
        lid(stage, pos, kind, true);
        scene.idle(Math.max(0, time - 120));
        name(stage, pos, kind, "The processor decides how fast the computer is", Slot.CPU);
        name(stage, pos, kind, "Memory decides how much it can do at once", Slot.RAM1, Slot.RAM4);
        name(stage, pos, kind, "The system and all files are on the disk", Slot.DISK1);
        name(stage, pos, kind, "Cards add a picture, a network, a modem, sound or radio. Their sockets show in the back", Slot.CARD1, Slot.CARD3);
        name(stage, pos, kind, "Everything together must not need more than the power supply gives", Slot.POWER);

        stage.click(over(pos, kind, Slot.RAM1), 20);
        scene.idle(6);
        stage.part(pos, Slot.RAM1, ItemStack.EMPTY);
        stage.say("Click a part with an empty hand to take it out", over(pos, kind, Slot.RAM1));
        for (Slot slot : new Slot[]{Slot.RAM1, Slot.RAM2}) {
            stage.click(over(pos, kind, slot), AtRf.stack(Cast.MEMORY));
            stage.part(pos, slot, AtRf.stack(Cast.MEMORY));
            scene.idle(20);
        }
        stage.say("Click inside with a part to put it in", over(pos, kind, Slot.RAM2));
        lid(stage, pos, kind, false);
        stage.say("Click the lid and tighten the screws, and it is ready to start again", Stage.point(pos, 8, 4, 9));
        scene.markAsFinished();
    }

    static void build(SceneBuilder scene, SceneBuildingUtil util) {
        final Stage stage = new Stage(scene, util, "computer_build", "Building a computer of your own", 3, 2.6F);
        final BlockPos pos = Stage.at(1, 1, 1);
        final Chassis kind = Cast.EMPTY_CASE;
        stage.put(pos, AtRf.DESK.get().defaultBlockState().setValue(DeskBlock.FACING, net.minecraft.core.Direction.NORTH).setValue(Piece.CASE.property, true)
                .setValue(Piece.MONITOR.property, false).setValue(Piece.KEYBOARD.property, false).setValue(Piece.MOUSE.property, false)
                .setValue(DeskBlock.CHASSIS, kind).setValue(DeskBlock.OPEN, true));
        stage.prepare(pos, tag -> {
            tag.putBoolean("lid", true);
            tag.putBoolean("screw0", true);
            tag.putBoolean("screw1", true);
        }).ready();
        scene.world().showSection(stage.at(pos), net.minecraft.core.Direction.DOWN);
        scene.idle(15);

        stage.say("An empty case takes parts of any brand that sells them alone", Stage.point(pos, 8, 1, 9));
        fit(stage, pos, kind, Slot.BOARD, Cast.BOARD, "The motherboard comes first. Everything else is plugged into it");
        fit(stage, pos, kind, Slot.CPU, Cast.PROCESSOR, "A processor has to match the socket of the board");
        fit(stage, pos, kind, Slot.RAM1, Cast.MEMORY, "At least one bar of memory");
        fit(stage, pos, kind, Slot.CARD1, Cast.GRAPHICS, "A graphics card, which has the socket for the monitor");
        fit(stage, pos, kind, Slot.DISK1, Cast.DISK, "A disk for the system and the files");
        fit(stage, pos, kind, Slot.POWER, Cast.POWER, "And a power supply that is strong enough for all of it");
        lid(stage, pos, kind, false);

        final Vec3 drive = Stage.point(pos, kind.disc.getCenter().x, kind.disc.maxY, 4);
        stage.click(drive, AtRf.stack(Cast.INSTALL_DISC));
        stage.part(pos, Slot.DISC, AtRf.stack(Cast.INSTALL_DISC));
        scene.idle(18);
        stage.say("A new disk is empty. Put an install disc in the drive, start the computer, and follow the steps on its screen", drive);
        stage.say("The same disc upgrades an older computer and can keep its files", drive);
        stage.click(drive, 20);
        scene.idle(6);
        stage.part(pos, Slot.DISC, ItemStack.EMPTY);
        stage.say("Click the drive with an empty hand to get the disc back", drive);
        scene.markAsFinished();
    }

    private static void fit(Stage stage, BlockPos pos, Chassis kind, Slot slot, Part part, String text) {
        stage.click(over(pos, kind, slot), AtRf.stack(part));
        stage.part(pos, slot, AtRf.stack(part));
        stage.scene.idle(14);
        stage.say(text, over(pos, kind, slot));
    }
}
