package kompsos.atrf.block;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import kompsos.atrf.AtRf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicReferenceArray;

/**
 * Several pieces of gear in the space of one block, or one that stands somewhere else than in the usual place. Each keeps the
 * block entity and the block state it would have on its own, and is found by its {@link Spot}. The first one can have
 * been there before the others came: then it goes on as it was, with its cables and everything that runs in it.
 */
public final class SharedBlockEntity extends BlockEntity implements ChunkKeeper.Keeper {
    /** More than this has never fit in one block, but a damaged world could say so. */
    static final int MOST = 32;
    /** Players hear about the shared block first, and then need the whole screen of a computer in it again. */
    private static final int SETTLE = 3;

    /** One piece of gear. */
    public static final class Piece {
        public final int slot;
        public final BlockEntity entity;
        private Placement placement;
        private VoxelShape from, shape, solidFrom, solid;
        private Placement at;

        private Piece(int slot, BlockEntity entity, Placement placement) {
            this.slot = slot;
            this.entity = entity;
            this.placement = placement;
        }

        public BlockState state() {
            return entity.getBlockState();
        }

        public Placement placement() {
            return placement;
        }
    }

    private final Map<Integer, Piece> pieces = new TreeMap<>();
    private int last, settling;
    private boolean look;

    public SharedBlockEntity(BlockPos pos, BlockState state) {
        super(AtRf.SHARED_ENTITY.get(), pos, state);
    }

    public Collection<Piece> pieces() {
        return pieces.values();
    }

    BlockEntity piece(int slot) {
        final Piece piece = pieces.get(slot);
        return piece == null ? null : piece.entity;
    }

    Placement placement(int slot) {
        final Piece piece = pieces.get(slot);
        return piece == null ? Placement.NONE : piece.placement;
    }

    BlockPos inside(Piece piece) {
        return Spot.inside(worldPosition, piece.slot);
    }

    // ---------------------------------------------------------------- shape

    private VoxelShape shape(Piece piece, boolean solid) {
        final VoxelShape from = solid ? piece.state().getCollisionShape(level, inside(piece)) : piece.state().getShape(level, inside(piece));
        if (!piece.placement.equals(piece.at)) piece.from = piece.solidFrom = null;
        piece.at = piece.placement;
        if (solid) {
            if (from != piece.solidFrom) piece.solid = piece.placement.out(from);
            piece.solidFrom = from;
            return piece.solid;
        }
        if (from != piece.from) piece.shape = piece.placement.out(from);
        piece.from = from;
        return piece.shape;
    }

    /**
     * What all pieces fill together. The threads that draw the world ask for it too, while a piece may be coming or going. They get
     * the last shape that was finished.
     */
    VoxelShape shape(boolean solid) {
        final int i = solid ? 1 : 0;
        if (Thread.currentThread() != own) return whole.get(i);
        final VoxelShape now = level == null || pieces.isEmpty() ? Shapes.empty() : together(solid);
        if (now != whole.get(i)) whole.set(i, now);
        return now;
    }

    private VoxelShape together(boolean solid) {
        if (pieces.size() == 1) return shape(pieces.values().iterator().next(), solid);
        final List<VoxelShape> now = new ArrayList<>();
        for (Piece piece : pieces.values()) now.add(shape(piece, solid));
        final int i = solid ? 1 : 0;
        if (!now.equals(parts[i])) { // Shapes are only equal when they are the same object.
            parts[i] = now;
            joined[i] = Shapes.or(Shapes.empty(), now.toArray(VoxelShape[]::new));
        }
        return joined[i];
    }

    @SuppressWarnings("unchecked")
    private final List<VoxelShape>[] parts = new List[2];
    private final VoxelShape[] joined = new VoxelShape[2];
    private final AtomicReferenceArray<VoxelShape> whole = new AtomicReferenceArray<>(new VoxelShape[]{Shapes.empty(), Shapes.empty()});
    /** The thread that its world runs on. */
    private volatile Thread own;

    /** What a piece needs for itself, where it stands. */
    private VoxelShape room(Piece piece) {
        return room(level, inside(piece), piece.state(), piece.placement);
    }

    static VoxelShape room(Level level, BlockPos pos, BlockState state, Placement placement) {
        return placement.out(state.getBlock() instanceof Spot.Shareable gear ? gear.room(state, level, pos) : state.getShape(level, pos));
    }

    /** Whether nothing is in a part of this space, apart from one piece that may be there itself. */
    boolean isFree(VoxelShape room, int except) {
        for (Piece piece : pieces.values()) if (piece.slot != except && Shapes.joinIsNotEmpty(room(piece), room, BooleanOp.AND)) return false;
        return true;
    }

    /** Whether a piece here can change into this without touching the others or the edge of the block. */
    boolean canGrow(int slot, BlockState state) {
        return isFree(room(level, Spot.inside(worldPosition, slot), state, placement(slot)), slot);
    }

    // ---------------------------------------------------------------- what somebody points at

    BlockHitResult aim(BlockHitResult hit) {
        final Vec3 corner = Vec3.atLowerCornerOf(worldPosition), at = hit.getLocation().subtract(corner);
        final Piece piece = nearestPiece(at);
        if (piece == null) return hit;
        Vec3 usual = piece.placement.in(at);
        // The outline of something turned has small steps in it. What is behind those is the smooth side.
        if (piece.placement.turn() != 0) usual = piece.state().getShape(level, inside(piece)).closestPointTo(usual).orElse(usual);
        return new BlockHitResult(usual.add(corner), hit.getDirection(), inside(piece), hit.isInside());
    }

    /** The piece at a point of this space, or the one that is nearest to it. */
    private Piece nearestPiece(Vec3 at) {
        Piece best = null;
        double nearest = Double.MAX_VALUE;
        for (Piece piece : pieces.values()) {
            final double distance = shape(piece, false).closestPointTo(at).map(at::distanceToSqr).orElse(1e6);
            if (distance >= nearest) continue;
            nearest = distance;
            best = piece;
        }
        return best;
    }

    /** The position of the piece that something on the side of this block touches. */
    BlockPos nearest(Vec3 at) {
        final Piece piece = nearestPiece(at);
        return piece == null ? worldPosition : piece.entity.getBlockPos();
    }

    /** The piece a player looks at, or null. */
    Piece aimed(Player player) {
        final Vec3 eye = player.getEyePosition(), end = eye.add(player.getViewVector(1).scale(player.blockInteractionRange() + 1));
        Piece best = null;
        double nearest = Double.MAX_VALUE;
        for (Piece piece : pieces.values()) {
            final BlockHitResult hit = shape(piece, false).clip(eye, end, worldPosition);
            if (hit == null || hit.getLocation().distanceToSqr(eye) >= nearest) continue;
            nearest = hit.getLocation().distanceToSqr(eye);
            best = piece;
        }
        return best;
    }

    // ---------------------------------------------------------------- coming and going

    /** The shared block at a position. A piece of gear that is there on its own becomes the first one in it, and an empty space is filled. */
    static SharedBlockEntity open(Level level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof SharedBlockEntity shared) return shared;
        final BlockState state = level.getBlockState(pos);
        final BlockEntity alone = state.getBlock() instanceof Spot.Shareable ? level.getBlockEntity(pos) : null;
        // It must not notice that its block goes: nothing falls out, no cable is pulled, and a computer keeps running.
        if (alone != null) level.getChunkAt(pos).getBlockEntities().remove(pos);
        level.setBlock(pos, AtRf.SHARED.get().defaultBlockState(), Block.UPDATE_CLIENTS);
        if (!(level.getBlockEntity(pos) instanceof SharedBlockEntity shared)) {
            if (alone != null) level.getChunkAt(pos).setBlockEntity(alone);
            return null;
        }
        if (alone != null) {
            shared.pieces.put(0, new Piece(0, alone, Placement.NONE));
            shared.settling = SETTLE;
        }
        return shared;
    }

    /** Puts a new piece in. Returns its position, or null when there is no more room for it. */
    BlockPos add(BlockState state, Placement placement) {
        if (pieces.size() >= MOST) return null;
        do last = last >= Spot.MOST ? 1 : last + 1; while (pieces.containsKey(last));
        final BlockPos at = Spot.of(worldPosition, last);
        final BlockEntity entity = ((EntityBlock) state.getBlock()).newBlockEntity(at, state);
        if (entity == null) return null;
        pieces.put(last, new Piece(last, entity, placement));
        entity.setLevel(level);
        entity.onLoad();
        refresh();
        return at;
    }

    /** Takes a piece out. Its cables and whatever it holds fall out, but not the piece itself. */
    void take(Piece piece) {
        if (pieces.get(piece.slot) != piece) return;
        piece.state().onRemove(level, inside(piece), Blocks.AIR.defaultBlockState(), false);
        pieces.remove(piece.slot);
        piece.entity.setRemoved();
        if (pieces.isEmpty()) level.removeBlock(worldPosition, false);
        else refresh();
        level.updateNeighborsAt(worldPosition, piece.state().getBlock());
    }

    /** A piece has another state now. */
    void show(int slot, BlockState state) {
        final Piece piece = pieces.get(slot);
        if (piece == null || piece.state() == state || !piece.state().is(state.getBlock())) return;
        piece.entity.setBlockState(state);
        if (level.isClientSide) return;
        refresh();
        level.updateNeighborsAt(worldPosition, state.getBlock());
    }

    private VoxelShape before;

    /** Tells everyone what is here now. The state of the block changes with every new shape, because cables only look at that. */
    private void refresh() {
        BlockState state = level.getBlockState(worldPosition);
        if (!(state.getBlock() instanceof SharedBlock)) return; // It is just going away.
        int light = 0;
        for (Piece piece : pieces.values()) light = Math.max(light, piece.state().getLightEmission(level, inside(piece)));
        state = state.setValue(SharedBlock.LIGHT, light);
        final VoxelShape now = shape(false);
        if (now != before) state = state.cycle(SharedBlock.SHAPE);
        before = now;
        level.setBlock(worldPosition, state, Block.UPDATE_ALL);
        setChanged();
        level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
    }

    /** The next tick looks whether everything still has something to hold on to. */
    void lookAround() {
        look = true;
    }

    private void letGo() {
        for (Piece piece : List.copyOf(pieces.values())) {
            if (piece.state().canSurvive(level, inside(piece))) continue;
            final List<ItemStack> drops = Block.getDrops(piece.state(), (ServerLevel) level, inside(piece), piece.entity);
            take(piece);
            for (ItemStack stack : drops) Block.popResource(level, worldPosition, stack);
        }
    }

    // ---------------------------------------------------------------- running

    void tick() {
        own = Thread.currentThread();
        for (Piece piece : List.copyOf(pieces.values())) if (pieces.get(piece.slot) == piece) tick(piece.entity, inside(piece));
        if (level.isClientSide) return;
        if (settling > 0 && --settling == 0) for (Piece piece : pieces.values()) if (piece.entity instanceof ComputerBlockEntity computer) computer.forgetViewers();
        if (!look) return;
        look = false;
        letGo();
    }

    @SuppressWarnings("unchecked")
    private <T extends BlockEntity> void tick(T entity, BlockPos pos) {
        final BlockState state = entity.getBlockState();
        final BlockEntityTicker<T> ticker = ((EntityBlock) state.getBlock()).getTicker(level, state, (BlockEntityType<T>) entity.getType());
        if (ticker != null) ticker.tick(level, pos, state, entity);
    }

    @Override
    public LongSet chunks() {
        final LongSet all = new LongOpenHashSet();
        for (Piece piece : pieces.values()) if (piece.entity instanceof ChunkKeeper.Keeper keeper) all.addAll(keeper.chunks());
        return all;
    }

    @Override
    public void setLevel(Level level) {
        super.setLevel(level);
        own = Thread.currentThread();
        for (Piece piece : pieces.values()) piece.entity.setLevel(level);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        for (Piece piece : pieces.values()) piece.entity.onLoad();
    }

    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        for (Piece piece : pieces.values()) piece.entity.onChunkUnloaded();
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        for (Piece piece : pieces.values()) piece.entity.setRemoved();
    }

    @Override
    public void clearRemoved() {
        super.clearRemoved();
        for (Piece piece : pieces.values()) piece.entity.clearRemoved();
    }

    // ---------------------------------------------------------------- saving

    private CompoundTag write(CompoundTag tag, HolderLookup.Provider registries, boolean forPlayers) {
        final ListTag all = new ListTag();
        for (Piece piece : pieces.values()) {
            final CompoundTag one = piece.placement.save();
            one.putInt("slot", piece.slot);
            one.put("state", NbtUtils.writeBlockState(piece.state()));
            one.put("data", forPlayers ? piece.entity.getUpdateTag(registries) : piece.entity.saveWithoutMetadata(registries));
            all.add(one);
        }
        tag.put("gear", all);
        tag.putInt("last", last);
        return tag;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        write(tag, registries, false);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        last = Math.max(0, tag.getInt("last"));
        final Set<Integer> here = new HashSet<>();
        for (Tag entry : tag.getList("gear", Tag.TAG_COMPOUND)) {
            final CompoundTag one = (CompoundTag) entry;
            final int slot = one.getInt("slot");
            final BlockState state = NbtUtils.readBlockState(registries.lookupOrThrow(Registries.BLOCK), one.getCompound("state"));
            if (slot < 0 || slot > Spot.MOST || here.size() >= MOST || !(state.getBlock() instanceof Spot.Shareable) || !(state.getBlock() instanceof EntityBlock block)) continue;
            Piece piece = pieces.get(slot);
            final boolean fresh = piece == null || !piece.state().is(state.getBlock());
            if (fresh) {
                if (piece != null) piece.entity.setRemoved();
                final BlockEntity entity = block.newBlockEntity(Spot.of(worldPosition, slot), state);
                if (entity == null) continue;
                pieces.put(slot, piece = new Piece(slot, entity, Placement.NONE));
                if (level != null) entity.setLevel(level);
            } else piece.entity.setBlockState(state);
            piece.placement = Placement.load(one);
            piece.entity.loadWithComponents(one.getCompound("data"), registries);
            if (fresh && level != null) piece.entity.onLoad();
            here.add(slot);
        }
        pieces.values().removeIf(piece -> {
            if (here.contains(piece.slot)) return false;
            piece.entity.setRemoved();
            return true;
        });
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return write(new CompoundTag(), registries, true);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    /** How far the shapes of all pieces reach, for a player who looks at one. */
    AABB bounds() {
        final VoxelShape shape = shape(false);
        return shape.isEmpty() ? new AABB(worldPosition) : shape.bounds().move(worldPosition);
    }
}
