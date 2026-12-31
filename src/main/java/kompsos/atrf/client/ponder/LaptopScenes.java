package kompsos.atrf.client.ponder;

import kompsos.atrf.AtRf;
import kompsos.atrf.block.DeskBlock;
import kompsos.atrf.block.LaptopBlock;
import kompsos.atrf.block.Slot;
import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Scenes about laptops. */
final class LaptopScenes {
    private LaptopScenes() {}

    static void use(SceneBuilder scene, SceneBuildingUtil util) {
        final Stage stage = new Stage(scene, util, "laptop", "Using a laptop", 3, 2.2F);
        final BlockPos pos = Stage.at(1, 1, 1), power = Stage.at(2, 1, 1);
        final Vec3 button = Stage.point(pos, LaptopBlock.BUTTON.getCenter().x, LaptopBlock.BUTTON.maxY, LaptopBlock.BUTTON.getCenter().z);
        final Vec3 glass = LaptopBlock.onScreen(8, 6, 0), edge = LaptopBlock.onScreen(8, LaptopBlock.SCREEN, 0);
        stage.put(pos, AtRf.LAPTOPS.get(Cast.LAPTOP).get().defaultBlockState()).put(power, Blocks.REDSTONE_BLOCK.defaultBlockState())
                .prepare(pos, tag -> tag.putByte("percent", (byte) 60)).ready();
        stage.show(pos);

        stage.click(Stage.point(pos, 8, 3, 7), 20);
        stage.state(pos, state -> state.setValue(LaptopBlock.OPEN, true));
        scene.idle(16);
        stage.say("A laptop has everything in one piece. Click it to open the screen", Stage.point(pos, glass.x, glass.y, glass.z));
        stage.click(button, 20);
        stage.state(pos, state -> state.setValue(DeskBlock.ON, true));
        scene.idle(4);
        stage.state(pos, state -> state.setValue(DeskBlock.LIT, true));
        final Stage.Console console = stage.new Console(pos);
        console.print("Memory test: OK", "Starting the system ...", "");
        console.prompt();
        stage.say("The power button is beside the keyboard", button);
        stage.click(Stage.point(pos, 8, 2, 7), 30);
        stage.say("Click the keyboard or the screen to use it. Shift+Esc steps away again", Stage.point(pos, 8, 2, 7));
        stage.show(power);
        stage.data(pos, tag -> {
            tag.putBoolean("mains", true);
            tag.putByte("percent", (byte) 61);
        });
        stage.say("It runs on a battery. Any redstone signal beside it charges the battery", Stage.point(pos, 14, 1, 6));
        scene.world().hideSection(stage.at(power), Direction.UP);
        stage.click(Stage.point(pos, edge.x, edge.y, edge.z), 20);
        stage.state(pos, state -> state.setValue(LaptopBlock.OPEN, false));
        scene.idle(16);
        stage.say("Click the edge of the screen to shut it", Stage.point(pos, 8, 3, 7));

        scene.world().hideSection(stage.at(pos), Direction.UP);
        scene.idle(16);
        scene.overlay().showControls(Stage.point(pos, 8, 8, 8), Pointing.DOWN, 100).rightClick().withItem(AtRf.LAPTOP_ITEMS.get(Cast.LAPTOP).toStack());
        stage.say("With a laptop in your hand, click in the air to use it on the way. It stays on while you carry it", Stage.point(pos, 8, 8, 8));
        scene.markAsFinished();
    }

    static void inside(SceneBuilder scene, SceneBuildingUtil util) {
        final Stage stage = new Stage(scene, util, "laptop_inside", "Changing the parts of a laptop", 3, 2.6F);
        final BlockPos pos = Stage.at(1, 1, 1);
        final Vec3 cover = Stage.point(pos, 8, LaptopBlock.HEIGHT, 9);
        stage.put(pos, AtRf.LAPTOPS.get(Cast.LAPTOP).get().defaultBlockState()).ready();
        stage.show(pos);

        stage.click(cover, AtRf.SCREWDRIVER.toStack());
        stage.state(pos, state -> state.setValue(LaptopBlock.FLIPPED, true));
        scene.idle(20);
        stage.say("Switch it off, shut it, and click it with a Screwdriver to turn it over", cover);
        scene.overlay().showText(110).text("Loosen both screws, then click the cover").pointAt(Stage.point(pos, 3, 1, 3)).placeNearTarget().attachKeyFrame();
        scene.idle(10);
        cover(stage, pos, true);
        scene.idle(30);

        name(stage, pos, "Memory", Slot.LAPTOP_RAM1);
        name(stage, pos, "The disk with the system and your files", Slot.LAPTOP_DISK);
        name(stage, pos, "The battery. It comes out without opening the cover", Slot.LAPTOP_BATTERY);
        final Vec3 slot = over(pos, Slot.LAPTOP_RAM2);
        stage.click(slot, AtRf.stack(Cast.LAPTOP_MEMORY));
        stage.part(pos, Slot.LAPTOP_RAM2, AtRf.stack(Cast.LAPTOP_MEMORY));
        scene.idle(16);
        stage.say("Click with a part to put it in, and with an empty hand to take one out. Laptops need small parts of their own", slot);
        cover(stage, pos, false);
        stage.click(cover, AtRf.SCREWDRIVER.toStack());
        stage.state(pos, state -> state.setValue(LaptopBlock.FLIPPED, false));
        scene.idle(20);
        stage.say("Shut the cover, tighten the screws and turn it over again", cover);
        scene.markAsFinished();
    }

    private static void cover(Stage stage, BlockPos pos, boolean open) {
        final Runnable swing = () -> {
            stage.click(Stage.point(pos, 8, open ? 3 : 8, open ? 9 : 12), 16);
            if (open) stage.state(pos, state -> state.setValue(LaptopBlock.COVER_OPEN, true));
            stage.data(pos, tag -> tag.putBoolean("lid", open));
            stage.scene.idle(20);
            if (!open) stage.state(pos, state -> state.setValue(LaptopBlock.COVER_OPEN, false));
        };
        if (!open) swing.run();
        for (int i = 0; i < 2; i++) {
            final String screw = "screw" + i;
            final Vec3 at = LaptopBlock.SCREWS[i];
            stage.click(Stage.point(pos, at.x, at.y, at.z), AtRf.SCREWDRIVER.toStack());
            stage.data(pos, tag -> tag.putBoolean(screw, open));
            stage.scene.idle(22);
        }
        if (open) swing.run();
    }

    private static AABB box(BlockPos pos, Slot slot) {
        final AABB box = slot.box;
        return new AABB(box.minX / 16, box.minY / 16, box.minZ / 16, box.maxX / 16, box.maxY / 16, box.maxZ / 16).move(pos).inflate(0.01);
    }

    private static Vec3 over(BlockPos pos, Slot slot) {
        final AABB box = box(pos, slot);
        return new Vec3(box.getCenter().x, box.maxY, box.getCenter().z);
    }

    private static void name(Stage stage, BlockPos pos, String text, Slot slot) {
        stage.scene.overlay().chaseBoundingBoxOutline(net.createmod.ponder.api.PonderPalette.BLUE, slot, box(pos, slot), 60);
        stage.say(text, over(pos, slot));
    }
}
