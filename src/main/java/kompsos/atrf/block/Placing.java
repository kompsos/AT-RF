package kompsos.atrf.block;

import kompsos.atrf.AtRf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Puts gear down. Into an empty space it goes as any block does. A player who sneaks, or who points into a space that already
 * has gear in it, puts it exactly where they point, turned the way they look, as long as there is room.
 */
public final class Placing {
    /** An item that puts gear down. */
    public interface Item {
        /** The block state it would get here. Null when it can't be here at all. */
        BlockState gear(BlockPlaceContext context);

        /** The new piece has its block entity, and takes over what the item had in it. */
        void fill(BlockPos pos, Level level, Player player, ItemStack stack, BlockState state);

        /** The room that it needs there, before it is moved. */
        default VoxelShape room(BlockState state, Level level, BlockPos pos) {
            return ((Spot.Shareable) state.getBlock()).room(state, level, pos);
        }
    }

    /** What would happen with an item, for the item itself and for the outline that the player sees. */
    public record Plan(BlockPos pos, BlockState state, Placement placement, VoxelShape room) {}

    /** Looks at a space instead of at the block that was clicked. */
    private static final class Into extends BlockPlaceContext {
        private final BlockPos space;

        Into(BlockPlaceContext from, BlockPos space) {
            super(from.getLevel(), from.getPlayer(), from.getHand(), from.getItemInHand(), new BlockHitResult(from.getClickLocation(), from.getClickedFace(), space, from.isInside()));
            this.space = space;
        }

        @Override
        public BlockPos getClickedPos() {
            return space;
        }

        @Override
        public boolean canPlace() {
            return true;
        }
    }

    /** How far from the point it looks for room, in pixels. */
    private static final int REACH = 6;
    /** How far the corners of something turned may reach over the edge of the block. Most gear is almost as wide as that. */
    private static final double OVER = 1.6 / 16;

    private Placing() {}

    private static boolean isGear(Level level, BlockPos pos) {
        final BlockState state = level.getBlockState(pos);
        return state.getBlock() instanceof SharedBlock || Spot.isGear(state);
    }

    /** The space that a player points into, or null when only the usual way is left. */
    private static BlockPos space(BlockPlaceContext context) {
        final Level level = context.getLevel();
        final BlockPos clicked = clicked(context), next = context.getClickedPos();
        final BlockPos front = BlockPos.containing(context.getClickLocation().add(Vec3.atLowerCornerOf(context.getClickedFace().getNormal()).scale(0.02)));
        if (front.equals(clicked) && isGear(level, clicked)) return clicked;
        if (isGear(level, next)) return next;
        final Player player = context.getPlayer();
        return player != null && player.isSecondaryUseActive() && context.canPlace() ? next : null;
    }

    /** Where a piece of gear would go exactly, or null when it goes the usual way. Without a room in the plan it doesn't fit. */
    public static Plan plan(Item item, BlockPlaceContext usual) {
        final Player player = usual.getPlayer();
        final BlockPos space = player == null ? null : space(usual);
        final Level level = usual.getLevel();
        if (space == null || !level.isInWorldBounds(space)) return null;
        final BlockState state = item.gear(new Into(usual, space));
        if (state == null || !(state.getBlock() instanceof Spot.Shareable gear)) return null;
        if (!gear.moves(state) && !isGear(level, space)) return null; // There is only one way.

        final BlockPos at = Spot.inside(space, Spot.MOST); // Nothing is there yet.
        final VoxelShape shape = item.room(state, level, at);
        final Vec3 point = usual.getClickLocation().subtract(Vec3.atLowerCornerOf(space)).scale(16);
        final Placement[] turns = gear.moves(state) && gear.turns(state) && gear.wall(state) == null
                ? new Placement[]{new Placement(0, 0, 0, turn(player)), Placement.NONE} : new Placement[]{Placement.NONE};
        for (Placement turn : turns) {
            final Placement placement = gear.moves(state) ? find(level, space, turn, shape, point, usual.getClickedFace(), gear.wall(state)) : isFree(level, space, shape, Placement.NONE) ? Placement.NONE : null;
            if (placement != null) return new Plan(space, state, placement, placement.out(shape));
        }
        return new Plan(space, state, Placement.NONE, null);
    }

    /** The position of the block that was clicked, which a context keeps to itself. */
    private static BlockPos clicked(BlockPlaceContext context) {
        return context.replacingClickedOnBlock() ? context.getClickedPos() : context.getClickedPos().relative(context.getClickedFace().getOpposite());
    }

    /** The turn that is left when the block already looks in the nearest of the four directions. */
    private static int turn(Player player) {
        return Math.clamp(Math.round(Mth.wrapDegrees(player.getYRot() - player.getDirection().toYRot()) / Placement.STEP), -2, 2);
    }

    private static Placement find(Level level, BlockPos space, Placement turn, VoxelShape shape, Vec3 point, Direction face, Direction wall) {
        final AABB box = turn.out(shape).bounds();
        final double half = switch (face.getAxis()) {
            case X -> box.getXsize() * 8;
            case Y -> 0;
            case Z -> box.getZsize() * 8;
        };
        final boolean hangs = wall != null;
        final Direction.Axis into = hangs ? wall.getAxis() : Direction.Axis.Y;
        // Along a wall it is in the middle of the point. On the floor it stands on what is under the point.
        final int x = into == Direction.Axis.X ? 0 : near(point.x + (hangs ? 0 : face.getStepX() * half), box.minX, box.maxX);
        final int z = into == Direction.Axis.Z ? 0 : near(point.z + (hangs ? 0 : face.getStepZ() * half), box.minZ, box.maxZ);
        final int y = !hangs ? face == Direction.UP ? Mth.ceil(point.y - box.minY * 16 - 0.01) : 0 : into == Direction.Axis.Y ? 0 : near(point.y, box.minY, box.maxY);
        if (x == NO || z == NO || y == NO || box.maxY * 16 + y > 16.01) return null;
        Placement best = null;
        int nearest = REACH * REACH + 1;
        final int rx = into == Direction.Axis.X ? 0 : REACH, rz = into == Direction.Axis.Z ? 0 : REACH, ry = hangs && into != Direction.Axis.Y ? REACH : 0;
        for (int dx = -rx; dx <= rx; dx++) for (int dy = -ry; dy <= ry; dy++) for (int dz = -rz; dz <= rz; dz++) {
            final int far = dx * dx + dy * dy + dz * dz;
            if (far >= nearest) continue;
            final Placement placement = new Placement(x + dx, y + dy, z + dz, turn.turn());
            if (!inside(box, placement) || !isFree(level, space, shape, placement)) continue;
            best = placement;
            nearest = far;
        }
        return best;
    }

    private static final int NO = 99;

    /** The move that brings the middle of a box to a point, but not over the edge of the block. */
    private static int near(double point, double min, double max) {
        final int first = Mth.ceil(-min * 16 - 0.01), last = Mth.floor(16 - max * 16 + 0.01);
        if (first > last) return first - last <= 2 * OVER * 16 ? Math.round((first + last) / 2F) : NO; // A turned one, whose corners reach a little too far.
        return Math.clamp((int) Math.round(point - (min + max) * 8), first, last);
    }

    private static boolean inside(AABB box, Placement at) {
        final double little = at.turn() == 0 ? 0.001 : OVER;
        return box.minX + at.x() / 16.0 > -little && box.maxX + at.x() / 16.0 < 1 + little && box.minY + at.y() / 16.0 > -little && box.maxY + at.y() / 16.0 < 1 + little
                && box.minZ + at.z() / 16.0 > -little && box.maxZ + at.z() / 16.0 < 1 + little;
    }

    private static boolean isFree(Level level, BlockPos space, VoxelShape shape, Placement placement) {
        final VoxelShape room = placement.out(shape);
        if (level.getBlockEntity(space) instanceof SharedBlockEntity shared) return shared.isFree(room, -1);
        final BlockState state = level.getBlockState(space);
        return !Spot.isGear(state) || !net.minecraft.world.phys.shapes.Shapes.joinIsNotEmpty(SharedBlockEntity.room(level, space, state, Placement.NONE), room, net.minecraft.world.phys.shapes.BooleanOp.AND);
    }

    /** Puts an item down where the player points. Null when it has to go the usual way. */
    static InteractionResult place(Item item, BlockPlaceContext context) {
        final Plan plan = plan(item, context);
        if (plan == null) return null;
        final Level level = context.getLevel();
        final Player player = context.getPlayer();
        final BlockPos pos = plan.pos;
        if (plan.room == null) {
            if (!context.getClickedPos().equals(pos) && context.canPlace() && !isGear(level, context.getClickedPos())) return null; // Next to it there is room.
            if (!level.isClientSide) player.displayClientMessage(Component.translatable("message.atrf.place.no_room"), true);
            return InteractionResult.FAIL;
        }
        final ItemStack stack = context.getItemInHand();
        final VoxelShape solid = plan.placement.out(plan.state.getCollisionShape(level, Spot.inside(pos, Spot.MOST), CollisionContext.of(player)));
        if (!solid.isEmpty() && !level.isUnobstructed(null, solid.move(pos.getX(), pos.getY(), pos.getZ()))) return InteractionResult.FAIL;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        final boolean fresh = !isGear(level, pos);
        final SharedBlockEntity shared = SharedBlockEntity.open(level, pos);
        if (shared == null) return InteractionResult.FAIL;
        final BlockPos at = shared.add(plan.state, plan.placement);
        if (at == null) {
            if (fresh) level.removeBlock(pos, false);
            return InteractionResult.FAIL;
        }
        item.fill(at, level, player, stack, plan.state);
        final BlockState state = Spot.state(level, at);
        state.getBlock().setPlacedBy(level, at, state, player, stack);
        final SoundType sound = state.getSoundType(level, pos, player);
        level.playSound(null, pos, sound.getPlaceSound(), SoundSource.BLOCKS, (sound.getVolume() + 1) / 2, sound.getPitch() * 0.8F);
        level.gameEvent(GameEvent.BLOCK_PLACE, pos, GameEvent.Context.of(player, state));
        level.updateNeighborsAt(pos, AtRf.SHARED.get());
        stack.consume(1, player);
        return InteractionResult.CONSUME;
    }
}
