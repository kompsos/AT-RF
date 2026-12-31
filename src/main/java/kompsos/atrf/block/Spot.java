package kompsos.atrf.block;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/**
 * The place of one piece of gear among several in the same {@link SharedBlockEntity block}. It is the position of that block with
 * a number, so whatever only needs to know the block can use it as such. The first piece of gear in a block has no number, and
 * a normal {@link BlockPos}: that is why cables from before blocks were shared still go to it.
 * <p>
 * A normal position can't tell that a spot is something else, so compare them with {@link #same}, and ask for what
 * is there with {@link #at} and {@link #state}.
 */
public final class Spot extends BlockPos {
    /** How many numbers a block gives out before it starts again with free ones. */
    static final int MOST = 1 << 20;
    private static final Codec<BlockPos> NUMBERED = RecordCodecBuilder.create(i -> i.group(
            BlockPos.CODEC.fieldOf("pos").forGetter(Spot::block), Codec.intRange(1, MOST).fieldOf("slot").forGetter(Spot::slot)).apply(i, Spot::of));
    public static final Codec<BlockPos> SPOT_CODEC = Codec.either(BlockPos.CODEC, NUMBERED).xmap(
            either -> either.map(pos -> pos, pos -> pos), pos -> pos instanceof Spot ? Either.right(pos) : Either.left(pos));
    public static final StreamCodec<ByteBuf, BlockPos> SPOT_STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, Spot::block, ByteBufCodecs.VAR_INT, Spot::slot, Spot::of);
    static final Codec<GlobalPos> GLOBAL_CODEC = RecordCodecBuilder.create(i -> i.group(
            Level.RESOURCE_KEY_CODEC.fieldOf("dimension").forGetter(GlobalPos::dimension), SPOT_CODEC.fieldOf("pos").forGetter(GlobalPos::pos)).apply(i, GlobalPos::of));
    static final StreamCodec<ByteBuf, GlobalPos> GLOBAL_STREAM_CODEC = StreamCodec.composite(
            ResourceKey.streamCodec(net.minecraft.core.registries.Registries.DIMENSION), GlobalPos::dimension, SPOT_STREAM_CODEC, GlobalPos::pos, GlobalPos::of);

    private final int slot;

    private Spot(BlockPos pos, int slot) {
        super(pos);
        this.slot = slot;
    }

    static BlockPos of(BlockPos pos, int slot) {
        return slot <= 0 ? block(pos) : new Spot(pos, slot);
    }

    /** The position to hand to the block of a piece of gear. Even the first piece has a number here, so that it can tell it is in a shared block. */
    static BlockPos inside(BlockPos pos, int slot) {
        return new Spot(pos, slot);
    }

    static int slot(BlockPos pos) {
        return pos instanceof Spot spot ? spot.slot : 0;
    }

    /** The position of the block itself. */
    public static BlockPos block(BlockPos pos) {
        return pos instanceof Spot ? new BlockPos(pos.getX(), pos.getY(), pos.getZ()) : pos.immutable();
    }

    /** Whether both are the same piece of gear. Either can be null. */
    public static boolean same(BlockPos a, BlockPos b) {
        return a == b || a != null && b != null && block(a).equals(block(b)) && slot(a) == slot(b);
    }

    @Override
    public boolean equals(Object other) {
        return super.equals(other) && other instanceof Spot spot && spot.slot == slot;
    }

    @Override
    public int hashCode() {
        return super.hashCode() * 31 + slot;
    }

    // ---------------------------------------------------------------- what is there

    /** The piece of gear at a position, also when it shares its block. */
    public static BlockEntity at(BlockGetter level, BlockPos pos) {
        final BlockEntity entity = level.getBlockEntity(pos instanceof Spot ? block(pos) : pos);
        if (entity instanceof SharedBlockEntity shared) return shared.piece(slot(pos));
        return pos instanceof Spot ? null : entity;
    }

    /** The state of the block or of the piece of gear at a position. */
    public static BlockState state(BlockGetter level, BlockPos pos) {
        final BlockState state = level.getBlockState(pos);
        if (!isShared(level, pos)) return state;
        final BlockEntity entity = at(level, pos);
        return entity == null ? net.minecraft.world.level.block.Blocks.AIR.defaultBlockState() : entity.getBlockState();
    }

    /** The shared block that a piece of gear is in, or null. */
    static SharedBlockEntity home(BlockEntity entity) {
        return entity.getLevel() != null && entity.getLevel().getBlockEntity(block(entity.getBlockPos())) instanceof SharedBlockEntity shared
                && shared.piece(slot(entity.getBlockPos())) == entity ? shared : null;
    }

    /** Whether the piece of gear at a position is in a shared block. */
    static boolean isShared(BlockGetter level, BlockPos pos) {
        return pos instanceof Spot || level.getBlockEntity(pos) instanceof SharedBlockEntity;
    }

    /** How a piece of gear stands in its block. */
    public static Placement placement(BlockEntity entity) {
        final SharedBlockEntity home = entity == null ? null : home(entity);
        return home == null ? Placement.NONE : home.placement(slot(entity.getBlockPos()));
    }

    /** Changes the state of a block, or of a piece of gear in a shared one. */
    public static void set(Level level, BlockPos pos, BlockState state, int flags) {
        if (isShared(level, pos)) {
            if (level.getBlockEntity(block(pos)) instanceof SharedBlockEntity shared) shared.show(slot(pos), state);
        } else level.setBlock(pos, state, flags);
    }

    /** From the usual place of a piece of gear to the real one, in the world. */
    public static Vec3 out(BlockEntity entity, Vec3 at) {
        final Placement placement = placement(entity);
        if (placement.isNone()) return at;
        final Vec3 corner = Vec3.atLowerCornerOf(entity.getBlockPos());
        return placement.out(at.subtract(corner)).add(corner);
    }

    /** The other way around. */
    public static Vec3 in(BlockEntity entity, Vec3 at) {
        final Placement placement = placement(entity);
        if (placement.isNone()) return at;
        final Vec3 corner = Vec3.atLowerCornerOf(entity.getBlockPos());
        return placement.in(at.subtract(corner)).add(corner);
    }

    static CableRoute.Plug out(BlockEntity entity, CableRoute.Plug plug) {
        final Placement placement = placement(entity);
        return plug == null || placement.isNone() ? plug : new CableRoute.Plug(out(entity, plug.at()), placement.turn(plug.way()));
    }

    /**
     * What somebody points at. In a shared block that is one of the pieces of gear, and then the point is where it would be
     * if that stood at its usual place.
     */
    public static BlockHitResult aim(BlockGetter level, BlockHitResult hit) {
        return !(hit.getBlockPos() instanceof Spot) && level.getBlockEntity(hit.getBlockPos()) instanceof SharedBlockEntity shared ? shared.aim(hit) : hit;
    }

    // ---------------------------------------------------------------- saving

    static void put(CompoundTag tag, String key, BlockPos pos) {
        tag.putLong(key, pos.asLong());
        if (pos instanceof Spot spot) tag.putInt(key + "_slot", spot.slot);
    }

    static BlockPos get(CompoundTag tag, String key) {
        return tag.contains(key) ? of(BlockPos.of(tag.getLong(key)), tag.getInt(key + "_slot")) : null;
    }

    /** Whether a block makes room for others beside it. */
    public static boolean isGear(BlockState state) {
        return state.getBlock() instanceof Shareable;
    }

    /** A block of gear that can stand in one space with other gear. It asks for its entity with {@link #at}, since it may be a piece there. */
    public interface Shareable {
        /** The side of a block that it is attached to, where it can only move along that. Null when it stands on the floor. */
        default Direction wall(BlockState state) {
            return null;
        }

        /** Whether it can be somewhere else than in its usual place. */
        default boolean moves(BlockState state) {
            return true;
        }

        /** Whether it can be turned a little. Something that already aims by itself doesn't need to. */
        default boolean turns(BlockState state) {
            return true;
        }

        /** What still drops when a player in creative mode breaks it, because it can't be replaced. */
        default List<ItemStack> kept(BlockEntity entity) {
            return List.of();
        }

        /** What nothing else can be in, before it is moved. */
        default VoxelShape room(BlockState state, BlockGetter level, BlockPos pos) {
            return state.getShape(level, pos);
        }
    }
}
