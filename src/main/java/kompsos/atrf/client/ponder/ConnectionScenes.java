package kompsos.atrf.client.ponder;

import kompsos.atrf.AtRf;
import kompsos.atrf.block.CableRoute;
import kompsos.atrf.block.CabledBlockEntity;
import kompsos.atrf.block.Chassis;
import kompsos.atrf.block.ComputerBlockEntity;
import kompsos.atrf.block.JackBlock;
import kompsos.atrf.block.PageItem;
import kompsos.atrf.block.Piece;
import kompsos.atrf.block.SerialPortBlock;
import kompsos.atrf.block.Slot;
import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Optional;

/** Scenes about what a computer can be joined to. */
final class ConnectionScenes {
    private ConnectionScenes() {}

    /** A whole computer in one block. */
    private static Stage computer(Stage stage, BlockPos pos) {
        return stage.put(pos, Piece.values()).wirePieces(pos, pos);
    }

    private static Vec3 screen(BlockPos pos) {
        return Stage.point(pos, 8, 10, 5);
    }

    static void redstone(SceneBuilder scene, SceneBuildingUtil util) {
        final Stage stage = new Stage(scene, util, "serial_port", "Redstone and computers", 5, 1.2F);
        final BlockPos computer = Stage.at(2, 1, 3), lamp = Stage.at(4, 1, 1), out = Stage.at(3, 1, 1), stone = Stage.at(0, 1, 1), lever = stone.above(), in = Stage.at(1, 1, 1);
        computer(stage, computer).running(computer, computer)
                .put(lamp, Blocks.REDSTONE_LAMP.defaultBlockState()).put(out, AtRf.SERIAL_PORT.get().defaultBlockState().setValue(SerialPortBlock.FACING, Direction.WEST))
                .put(stone, Blocks.STONE.defaultBlockState()).put(lever, Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE, AttachFace.FLOOR))
                .put(in, AtRf.SERIAL_PORT.get().defaultBlockState().setValue(SerialPortBlock.FACING, Direction.EAST)).ready();
        final Stage.Console console = stage.new Console(computer);
        stage.show(computer, lamp);
        console.prompt();

        stage.show(out);
        stage.say("A Serial Port on a block lets a computer switch that block, or read it", util.vector().centerOf(out));
        stage.lay(AtRf.SERIAL_CABLE.toStack(), util.vector().centerOf(out), Stage.point(computer, 4, 4, 8), computer, 0, out);
        stage.say("Join it to the computer with a Serial Cable. A computer has four sockets for them, com1 to com4", Stage.point(computer, 4, 2, 15));
        console.type("driver install lamp");
        console.print("Installed the lamp driver.");
        console.type("driver attach lamp com1");
        console.print("The lamp driver now runs com1.");
        console.prompt();
        stage.say("Tell the computer what is there with: driver install lamp, and then: driver attach lamp com1", screen(computer));
        console.type("lamp on");
        stage.state(lamp, state -> state.setValue(RedstoneLampBlock.LIT, true));
        stage.state(out, state -> state.setValue(SerialPortBlock.POWER, 15));
        scene.effects().indicateRedstone(lamp);
        console.prompt();
        stage.say("Now the command lamp on switches it, and so can programs of your own. There are drivers for doors, pistons, chests and more", util.vector().topOf(lamp));

        stage.show(stone, lever, in);
        stage.plug(computer, 1, in);
        scene.idle(12);
        console.type("driver install lever");
        console.print("Installed the lever driver.");
        console.type("driver attach lever com2");
        console.print("The lever driver now runs com2.");
        stage.click(Stage.point(lever, 8, 8, 8), 20);
        stage.state(lever, state -> state.setValue(LeverBlock.POWERED, true));
        scene.effects().indicateRedstone(lever);
        console.type("lever");
        console.print("15");
        console.prompt();
        stage.say("Levers, buttons, plates and sensors work the other way around: the computer reads them", util.vector().topOf(stone));
        scene.markAsFinished();
    }

    static void network(SceneBuilder scene, SceneBuildingUtil util) {
        final Stage stage = new Stage(scene, util, "network", "Joining computers in a network", 5, 1.25F);
        final BlockPos left = Stage.at(4, 1, 1), right = Stage.at(0, 1, 1), hub = Stage.at(2, 1, 3);
        computer(stage, left).running(left, left).card(left, Slot.CARD2, AtRf.stack(Cast.NETWORK_CARD));
        computer(stage, right).running(right, right).card(right, Slot.CARD2, AtRf.stack(Cast.NETWORK_CARD));
        stage.put(hub, AtRf.HUB.get().defaultBlockState()).ready();
        final Stage.Console one = stage.new Console(left), two = stage.new Console(right);
        stage.show(left, right);
        one.prompt();
        two.prompt();

        scene.overlay().showControls(Stage.point(left, 8, 15, 8), Pointing.DOWN, 70).withItem(AtRf.stack(Cast.NETWORK_CARD));
        stage.say("Every computer in a network needs a network card inside", Stage.point(left, 8, 3, 4));
        stage.show(hub);
        stage.say("A hub joins up to eight of them. Two computers alone can also be joined directly", Stage.point(hub, 8, 3, 8));
        final Vec3 port = Stage.point(hub, 8, 3, 8);
        stage.lay(AtRf.NETWORK_CABLE.toStack(), Stage.point(left, 5, 4, 12), port, left, ComputerBlockEntity.NETWORK, hub);
        stage.lay(AtRf.NETWORK_CABLE.toStack(), Stage.point(right, 5, 4, 12), port, right, ComputerBlockEntity.NETWORK, hub);
        stage.say("A Network Cable goes from each computer to the hub. A lamp on the hub shows which computers are on", port);
        two.type("files share");
        two.print("Files are shared now.");
        two.prompt();
        one.type("network");
        one.print("steve  this computer", "alex");
        one.prompt();
        stage.say("They find each other by themselves. The command network lists them, and they can share files, mail and pages", screen(left));
        scene.markAsFinished();
    }

    static void phone(SceneBuilder scene, SceneBuildingUtil util) {
        final Stage stage = new Stage(scene, util, "phone", "Calling another computer", 5, 1.25F);
        final BlockPos left = Stage.at(4, 1, 1), right = Stage.at(0, 1, 1), jackLeft = Stage.at(4, 1, 3), jackRight = Stage.at(0, 1, 3);
        computer(stage, left).running(left, left).card(left, Slot.CARD2, AtRf.stack(Cast.MODEM));
        computer(stage, right).running(right, right).card(right, Slot.CARD2, AtRf.stack(Cast.MODEM));
        for (BlockPos jack : new BlockPos[]{jackLeft, jackRight}) {
            stage.put(jack.south(), Blocks.SMOOTH_STONE.defaultBlockState()).put(jack, AtRf.JACK.get().defaultBlockState().setValue(JackBlock.FACING, Direction.NORTH));
        }
        stage.ready();
        final Stage.Console one = stage.new Console(left), two = stage.new Console(right);
        stage.show(left, right);
        one.prompt();
        two.prompt();

        scene.overlay().showControls(Stage.point(left, 8, 15, 8), Pointing.DOWN, 70).withItem(AtRf.stack(Cast.MODEM));
        stage.say("With a modem inside, a computer can call another one, however far away it is", Stage.point(left, 8, 3, 4));
        stage.show(jackLeft.south(), jackLeft, jackRight.south(), jackRight);
        stage.lay(AtRf.PHONE_CABLE.toStack(), Stage.point(left, 5, 4, 12), util.vector().centerOf(jackLeft), left, ComputerBlockEntity.PHONE, jackLeft);
        stage.lay(AtRf.PHONE_CABLE.toStack(), Stage.point(right, 5, 4, 12), util.vector().centerOf(jackRight), right, ComputerBlockEntity.PHONE, jackRight);
        stage.say("Put a Phone Jack near each computer and join them with a Phone Cable", util.vector().centerOf(jackLeft));
        stage.click(util.vector().centerOf(jackRight), 40);
        stage.say("Click a jack to see its number. No wire is needed between the jacks", util.vector().centerOf(jackRight));
        one.type("dial 555-1234");
        one.print("Calling 555-1234 ...");
        scene.idle(20);
        one.print("Connected.");
        one.prompt();
        scene.effects().indicateSuccess(jackLeft);
        scene.effects().indicateSuccess(jackRight);
        stage.say("Type dial and the number of the other jack. The two computers are then in one network until one hangs up", screen(left));
        scene.markAsFinished();
    }

    static void files(SceneBuilder scene, SceneBuildingUtil util) {
        final Stage stage = new Stage(scene, util, "discs", "Discs, USB drives and floppies", 5, 1.4F);
        final BlockPos computer = Stage.at(3, 1, 2), desk = Stage.at(1, 1, 2), drive = Stage.at(4, 1, 1);
        final Chassis kind = Cast.READY_MADE;
        stage.put(computer, Piece.CASE).put(desk, Piece.MONITOR, Piece.KEYBOARD, Piece.MOUSE).wirePieces(computer, desk).running(computer, desk).put(drive, Cast.FLOPPY_DRIVE).ready();
        stage.show(desk, computer);
        final Stage.Console console = stage.new Console(computer);
        console.prompt();

        final ItemStack disc = AtRf.stack(Cast.CD), stick = AtRf.stack(Cast.USB_DRIVE), floppy = AtRf.stack(Cast.FLOPPY);
        final Vec3 slot = Stage.point(computer, kind.disc.getCenter().x, kind.disc.maxY, kind.disc.minZ), usb = Stage.point(computer, kind.usb.getCenter().x, kind.usb.maxY, kind.usb.minZ);
        stage.click(slot, disc);
        stage.part(computer, Slot.DISC, disc);
        scene.idle(16);
        stage.say("Click the drive with a disc to put it in", slot);
        stage.click(usb, stick);
        stage.part(computer, Slot.USB, stick);
        scene.idle(16);
        stage.say("USB drives go in the socket beside it", usb);
        console.type("ls /drives");
        console.print("cd  usb");
        console.prompt();
        stage.say("Both show up in the folder /drives, and their files go with them to any other computer", screen(desk));

        stage.show(drive);
        stage.lay(AtRf.USB_CABLE.toStack(), Stage.point(drive, 8, 2, 8), Stage.point(computer, 8, 4, 10), computer, ComputerBlockEntity.USB, drive);
        stage.click(Stage.point(drive, 8, 2, 4), floppy);
        stage.data(drive, tag -> tag.put("disc", floppy.save(scene.world().getHolderLookupProvider())));
        scene.idle(12);
        stage.say("Floppies need a drive of their own on a USB Cable", Stage.point(drive, 8, 2, 4));

        stage.click(slot, 20);
        stage.part(computer, Slot.DISC, ItemStack.EMPTY);
        stage.say("Click with an empty hand to take one out", slot);
        scene.overlay().showControls(Stage.point(Stage.at(2, 2, 1), 8, 8, 8), Pointing.DOWN, 100).rightClick().withItem(stick);
        stage.say("Click in the air with one in your hand to choose files from your own computer and put them on it", Stage.point(Stage.at(2, 2, 1), 8, 8, 8));
        scene.markAsFinished();
    }

    static void printer(SceneBuilder scene, SceneBuildingUtil util) {
        final Stage stage = new Stage(scene, util, "printer", "Printing on paper", 4, 1.6F);
        final BlockPos computer = Stage.at(2, 1, 1), printer = Stage.at(0, 1, 1);
        computer(stage, computer).running(computer, computer).put(printer, Cast.PRINTER).ready();
        stage.show(computer, printer);
        final Stage.Console console = stage.new Console(computer);
        console.prompt();

        final Vec3 top = Stage.point(printer, 8, 7, 8);
        stage.lay(AtRf.SERIAL_CABLE.toStack(), top, Stage.point(computer, 5, 4, 12), computer, 0, printer);
        stage.say("A printer is joined to a computer with a Serial Cable", top);
        stage.click(top, new ItemStack(Items.PAPER, 32));
        stage.data(printer, tag -> tag.putInt("paper", 32));
        scene.idle(10);
        stage.say("Click it with paper to fill it", top);
        console.type("print letter.txt");
        console.print("Printing letter.txt.");
        console.prompt();
        final ItemStack page = PageItem.of("""
                Dear Alex,

                the lamp in the mine can now be
                switched from my desk.

                Come and see it!

                Steve""");
        final int time = stage.start("Then print a text or a picture with: print FILE", screen(computer)), steps = 45;
        for (int i = 0; i <= steps; i++) {
            final int done = i;
            stage.data(printer, tag -> {
                tag.putInt("paper", 31);
                tag.putInt("done", done * 2);
                tag.putInt("total", steps * 2);
                tag.put("page", page.save(scene.world().getHolderLookupProvider()));
            });
            scene.idle(2);
        }
        stage.data(printer, tag -> {
            tag.remove("page");
            tag.putInt("done", 0);
            tag.putInt("total", 0);
            final ListTag tray = new ListTag();
            tray.add(page.save(scene.world().getHolderLookupProvider()));
            tag.put("tray", tray);
        });
        scene.idle(Math.max(10, time - 80));
        stage.click(Stage.point(printer, 8, 13, 8), 30);
        stage.data(printer, tag -> tag.put("tray", new ListTag()));
        stage.say("Click with an empty hand to take the page. It can be read, given away or hung in an item frame", top);
        scene.markAsFinished();
    }

    static void cables(SceneBuilder scene, SceneBuildingUtil util) {
        final Stage stage = new Stage(scene, util, "cables", "Laying cables", 5, 1.25F);
        final BlockPos hub = Stage.at(0, 1, 1), computer = Stage.at(4, 1, 1), wall = Stage.at(2, 1, 3);
        computer(stage, computer).card(computer, Slot.CARD2, AtRf.stack(Cast.NETWORK_CARD)).put(hub, AtRf.HUB.get().defaultBlockState());
        for (int x = 1; x <= 3; x++) for (int y = 1; y <= 2; y++) stage.put(Stage.at(x, y, 3), Blocks.SMOOTH_STONE.defaultBlockState());
        stage.ready();
        final ItemStack cable = AtRf.NETWORK_CABLE.toStack();
        final Vec3 first = Stage.point(computer, 5, 4, 12), last = Stage.point(hub, 8, 3, 8);
        stage.show(computer, hub);
        stage.lay(cable, first, last, computer, ComputerBlockEntity.NETWORK, hub);
        stage.say("Click one end and then the other, and the cable finds its own way", Stage.point(Stage.at(2, 1, 1), 8, 0, 8));

        final Vec3 plug = Stage.point(computer, 5, 2, 15);
        scene.overlay().showControls(plug, Pointing.DOWN, 40).rightClick().whileSneaking();
        scene.idle(12);
        scene.world().modifyBlockEntity(computer, ComputerBlockEntity.class, ConnectionScenes::unplug);
        stage.say("Sneak and click a plug to take the whole cable back. A click without sneaking only unplugs that end", plug);

        scene.world().showSection(util.select().fromTo(1, 1, 3, 3, 2, 3), Direction.DOWN);
        scene.idle(16);
        scene.overlay().showControls(Stage.point(Stage.at(2, 2, 1), 8, 8, 8), Pointing.DOWN, 90).rightClick().withItem(cable);
        stage.say("To choose the way yourself, click in the air with the cable first", Stage.point(Stage.at(2, 2, 1), 8, 8, 8));
        final double front = wall.getZ() - 0.03;
        final List<Vec3> points = List.of(new Vec3(3.7, 1.3, front), new Vec3(3.7, 2.6, front), new Vec3(1.3, 2.6, front), new Vec3(1.3, 1.3, front));
        stage.click(first, cable);
        for (Vec3 point : points) {
            scene.idle(6);
            stage.click(point, cable);
            scene.overlay().chaseBoundingBoxOutline(PonderPalette.GREEN, point, new AABB(point, point).inflate(0.04), 70);
        }
        scene.idle(6);
        stage.click(last, cable);
        final CableRoute route = new CableRoute(true, points.stream().map(point -> new CableRoute.Pin(point, Optional.of(Direction.NORTH))).toList());
        scene.world().modifyBlockEntity(computer, ComputerBlockEntity.class, block -> {
            block.plug(ComputerBlockEntity.NETWORK, hub, route);
            block.plugTicks[ComputerBlockEntity.NETWORK] = 0;
        });
        scene.idle(10);
        stage.say("Then click every point it should pass, on floors, walls or ceilings, and the other end last", points.get(1));
        stage.say("Sneak and click takes the last point away while you lay it", points.get(2));
        scene.markAsFinished();
    }

    private static void unplug(CabledBlockEntity block) {
        final CompoundTag tag = block.saveWithFullMetadata(block.getLevel().registryAccess());
        tag.remove("com" + (ComputerBlockEntity.NETWORK + 1));
        tag.remove("route" + (ComputerBlockEntity.NETWORK + 1));
        block.loadWithComponents(tag, block.getLevel().registryAccess());
    }
}
