package kompsos.atrf.client.ponder;

import kompsos.atrf.AtRf;
import kompsos.atrf.block.CabledBlockEntity;
import kompsos.atrf.block.ComputerBlockEntity;
import kompsos.atrf.block.DeskBlock;
import kompsos.atrf.block.DeskBlockEntity;
import kompsos.atrf.block.Gear;
import kompsos.atrf.block.Piece;
import kompsos.atrf.block.Slot;
import kompsos.atrf.vm.Gpu;
import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.element.InputElementBuilder;
import net.createmod.ponder.api.level.PonderLevel;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.createmod.ponder.api.scene.Selection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

/**
 * One scene while it is written. First the blocks are put in place, then {@link #ready} is called, and after that every
 * call adds something to the timeline. The blocks come from the code and not from a file, so that they always
 * have the names that the mod uses. Everything looks to the north, so model units and the world are the same way around.
 */
final class Stage {
    /** The floor. All scenes share the file, and each shows as much of it as it needs. */
    static final String FLOOR = "floor";

    final SceneBuilder scene;
    final SceneBuildingUtil util;
    private final PonderLevel level;

    Stage(SceneBuilder scene, SceneBuildingUtil util, String id, String title, int size, float scale) {
        this.scene = scene;
        this.util = util;
        level = scene.getScene().getWorld();
        scene.title(id, title);
        scene.configureBasePlate(0, 0, size);
        scene.scaleSceneView(scale);
    }

    // ---------------------------------------------------------------- before it starts

    Stage put(BlockPos pos, BlockState state) {
        if (level != null) level.setBlock(pos, state, Block.UPDATE_CLIENTS);
        return this;
    }

    Stage put(BlockPos pos, Gear gear) {
        return put(pos, AtRf.GEAR.get(gear).get().defaultBlockState());
    }

    /** Some of the four pieces of a computer in one space. */
    Stage put(BlockPos pos, Piece... pieces) {
        BlockState state = AtRf.DESK.get().defaultBlockState().setValue(DeskBlock.FACING, Direction.NORTH);
        for (Piece piece : Piece.values()) state = state.setValue(piece.property, Arrays.asList(pieces).contains(piece));
        return put(pos, state);
    }

    /** A cable that is there from the start. */
    Stage wire(BlockPos from, int cable, BlockPos to) {
        if (level != null && level.getBlockEntity(from) instanceof CabledBlockEntity block) block.plug(cable, to);
        return this;
    }

    /** Joins the monitor, keyboard and mouse in a space to a computer. */
    Stage wirePieces(BlockPos computer, BlockPos pieces) {
        for (int cable : new int[]{ComputerBlockEntity.DISPLAY, ComputerBlockEntity.KEYBOARD, ComputerBlockEntity.MOUSE}) wire(computer, cable, pieces);
        return this;
    }

    /** Changes what is saved of a block before the scene starts. */
    Stage prepare(BlockPos pos, Consumer<CompoundTag> change) {
        if (level == null) return this;
        final BlockEntity block = level.getBlockEntity(pos);
        final CompoundTag tag = block.saveWithFullMetadata(level.registryAccess());
        change.accept(tag);
        block.loadWithComponents(tag, level.registryAccess());
        return this;
    }

    /** The scene goes back to what is there now whenever it starts again. */
    void ready() {
        if (level != null) level.createBackup();
        scene.showBasePlate();
        scene.idle(10);
    }

    // ---------------------------------------------------------------- the timeline

    Selection at(BlockPos... all) {
        Selection selection = util.select().position(all[0]);
        for (int i = 1; i < all.length; i++) selection = selection.add(util.select().position(all[i]));
        return selection;
    }

    /** Blocks come down one after the other. */
    void show(BlockPos... all) {
        for (BlockPos pos : all) {
            scene.world().showSection(at(pos), Direction.DOWN);
            scene.idle(4);
        }
        scene.idle(8);
    }

    /** A sentence that points at something, and enough time to read it. */
    void say(String text, Vec3 point) {
        final int time = time(text);
        scene.overlay().showText(time).text(text).pointAt(point).placeNearTarget().attachKeyFrame();
        scene.idle(time + 10);
    }

    /** The same, while something else goes on. The caller waits. */
    int start(String text, Vec3 point) {
        final int time = time(text);
        scene.overlay().showText(time).text(text).pointAt(point).placeNearTarget().attachKeyFrame();
        scene.idle(10);
        return time;
    }

    private static int time(String text) {
        return Math.max(60, 30 + text.length());
    }

    /** A point of a block in model units. */
    static Vec3 point(BlockPos pos, double x, double y, double z) {
        return new Vec3(pos.getX() + x / 16, pos.getY() + y / 16, pos.getZ() + z / 16);
    }

    InputElementBuilder click(Vec3 point, int ticks) {
        final InputElementBuilder input = scene.overlay().showControls(point, Pointing.DOWN, ticks).rightClick();
        scene.idle(8);
        return input;
    }

    void click(Vec3 point, ItemStack item) {
        scene.overlay().showControls(point, Pointing.DOWN, 24).rightClick().withItem(item);
        scene.idle(12);
    }

    void state(BlockPos pos, UnaryOperator<BlockState> change) {
        scene.world().modifyBlock(pos, change, false);
    }

    void data(BlockPos pos, Consumer<CompoundTag> change) {
        scene.world().modifyBlockEntityNBT(at(pos), BlockEntity.class, change);
    }

    /** Plugs in a cable, and its plugs slide in. */
    void plug(BlockPos from, int cable, BlockPos to) {
        scene.world().modifyBlockEntity(from, CabledBlockEntity.class, block -> {
            block.plug(cable, to);
            block.plugTicks[cable] = 0;
        });
    }

    /** A player clicks both ends with a cable. */
    void lay(ItemStack cable, Vec3 first, Vec3 second, BlockPos from, int socket, BlockPos to) {
        click(first, cable);
        scene.idle(14);
        click(second, cable);
        plug(from, socket, to);
        scene.idle(18);
    }

    /** Puts a part in a slot, or takes out what is there. */
    void part(BlockPos computer, Slot slot, ItemStack part) {
        data(computer, tag -> part(tag, slot, part, scene));
    }

    static void part(CompoundTag tag, Slot slot, ItemStack part, SceneBuilder scene) {
        final ListTag parts = tag.getList("parts", CompoundTag.TAG_COMPOUND);
        parts.removeIf(entry -> ((CompoundTag) entry).getByte("slot") == slot.index);
        if (!part.isEmpty()) {
            final CompoundTag entry = (CompoundTag) part.save(scene.world().getHolderLookupProvider());
            entry.putByte("slot", (byte) slot.index);
            parts.add(entry);
        }
        tag.put("parts", parts);
    }

    /** A card in a computer from the start. */
    Stage card(BlockPos computer, Slot slot, ItemStack card) {
        return level == null ? this : prepare(computer, tag -> part(tag, slot, card, scene));
    }

    /** Somebody pushes the power button of a computer, and its monitor comes on. */
    void power(BlockPos computer, BlockPos monitor) {
        scene.world().modifyBlockEntity(computer, ComputerBlockEntity.class, desk -> desk.buttonTicks = 0);
        scene.idle(4);
        state(computer, state -> state.setValue(DeskBlock.ON, true));
        scene.idle(4);
        state(monitor, state -> state.setValue(DeskBlock.LIT, true));
        scene.idle(20);
    }

    /** A computer that is on from the start. */
    Stage running(BlockPos computer, BlockPos monitor) {
        if (level == null) return this;
        put(computer, level.getBlockState(computer).setValue(DeskBlock.ON, true));
        return put(monitor, level.getBlockState(monitor).setValue(DeskBlock.LIT, true));
    }

    /** What the screen of a computer shows, line by line. The letters are larger than real ones, because scenes are small. */
    final class Console {
        private static final int COLS = 32, ROWS = 11, WIDTH = COLS * 8, HEIGHT = ROWS * 16, INK = 15;
        private static final String PROMPT = "~# ";
        private final BlockPos computer;
        private final List<String> lines = new ArrayList<>();

        Console(BlockPos computer) {
            this.computer = computer;
        }

        /** Draws the newest lines, and one more that isn't finished. */
        private void draw(String last) {
            final List<String> all = new ArrayList<>(lines);
            all.add(last);
            final List<String> seen = List.copyOf(all.subList(Math.max(0, all.size() - ROWS), all.size()));
            scene.world().modifyBlockEntity(computer, ComputerBlockEntity.class, desk -> {
                AtRfPonder.painted(desk);
                final byte[] dots = new byte[WIDTH * HEIGHT];
                for (int row = 0; row < seen.size(); row++) {
                    for (int col = 0; col < Math.min(COLS, seen.get(row).length()); col++) {
                        final byte[] glyph = Gpu.glyph(seen.get(row).charAt(col));
                        for (int y = 0; y < 16; y++) {
                            for (int x = 0; x < 8; x++) if ((glyph[y] >> 7 - x & 1) != 0) dots[(row * 16 + y) * WIDTH + col * 8 + x] = INK;
                        }
                    }
                }
                desk.screen.width = WIDTH;
                desk.screen.height = HEIGHT;
                desk.screen.dots = dots;
                desk.screen.dirtyDots = new int[]{0, 0, WIDTH, HEIGHT};
            });
        }

        void print(String... text) {
            for (String line : text) {
                lines.add(line);
                draw("");
                scene.idle(2);
            }
        }

        void prompt() {
            draw(PROMPT + "_");
        }

        /** Somebody types a command at the prompt. */
        void type(String command) {
            prompt();
            scene.idle(6);
            for (int i = 1; i <= command.length(); i++) {
                draw(PROMPT + command.substring(0, i) + "_");
                scene.idle(1);
            }
            scene.idle(6);
            lines.add(PROMPT + command);
            draw("");
        }
    }

    static List<BlockPos> column(BlockPos base, int high) {
        return java.util.stream.IntStream.range(0, high).mapToObj(base::above).toList();
    }

    static BlockPos at(int x, int y, int z) {
        return new BlockPos(x, y, z);
    }

    static final int DISPLAY = DeskBlockEntity.DISPLAY, KEYBOARD = DeskBlockEntity.KEYBOARD, MOUSE = DeskBlockEntity.MOUSE;
}
