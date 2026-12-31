package kompsos.atrf.block;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import kompsos.atrf.radio.Air;
import kompsos.atrf.radio.Frame;
import kompsos.atrf.vm.Nic;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Something with sockets that holds one end of its cables: a computer, a network hub or a radio. The other end is a smaller thing
 * that only knows where its cable goes, or another of these. Then one of the two owns the cable:
 * it has the route, draws the cable and drops it.
 */
public abstract class CabledBlockEntity extends BlockEntity {
    static final int LONG_AGO = 1000;
    /** How often the world around the cables is looked at. */
    private static final int CHECK = 20;

    /** What each cable goes to. */
    final BlockPos[] cables;
    final CableRoute[] routes;
    /** Ticks since each cable was plugged in, on the client. */
    public final int[] plugTicks;
    /** What the client has worked out to draw each cable. */
    public final Object[] shapes;
    private boolean loaded;

    CabledBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, int count) {
        super(type, pos, state);
        cables = new BlockPos[count];
        routes = new CableRoute[count];
        plugTicks = new int[count];
        shapes = new Object[count];
        Arrays.fill(plugTicks, LONG_AGO);
    }

    public abstract CableItem.Kind kindOf(int cable);

    /** Where a cable is plugged into this block, when it stands at its usual place there. */
    abstract CableRoute.Plug ownPlug(int cable);

    /** Where a cable is plugged into this block. */
    public final CableRoute.Plug plug(int cable) {
        return Spot.out(this, ownPlug(cable));
    }

    /** Front and back in model units, for cables that go around it. */
    public abstract double front();

    public abstract double back();

    /** The part of the network that this is, or null when it only passes everything on. */
    Nic nic() {
        return null;
    }

    public final int sockets() {
        return cables.length;
    }

    /** What a cable goes to, or null. */
    public final BlockPos cable(int cable) {
        return cables[cable];
    }

    /** The way a cable takes, or null when the block on the other end owns it or when it isn't known yet. */
    public final CableRoute route(int cable) {
        return routes[cable];
    }

    /** Whether this end draws the cable and drops it. */
    public final boolean owns(int cable) {
        return cables[cable] != null && (routes[cable] != null || this instanceof ComputerBlockEntity && kindOf(cable) != CableItem.Kind.NETWORK);
    }

    /** What a cable is plugged into when that has sockets of its own, or null. */
    final CabledBlockEntity peer(int cable, BlockPos other) {
        return kindOf(cable).pieces() || !(Spot.at(level, other) instanceof CabledBlockEntity there) ? null : there;
    }

    /** The socket with a cable of this kind to a block, or -1. */
    final int socketTo(CableItem.Kind kind, BlockPos other) {
        for (int i = 0; i < cables.length; i++) if (kindOf(i) == kind && Spot.same(other, cables[i])) return i;
        return -1;
    }

    /** The first free socket for a kind of cable, or -1. */
    int freeSocket(CableItem.Kind kind) {
        for (int i = 0; i < cables.length; i++) if (kindOf(i) == kind && cables[i] == null) return i;
        return -1;
    }

    // ---------------------------------------------------------------- plugging in and out

    /** Plugs in a cable that finds its own way. */
    public final void plug(int cable, BlockPos other) {
        plug(cable, other, null);
    }

    /** Plugs in a cable. Without a route it finds its own way. */
    public final void plug(int cable, BlockPos other, CableRoute route) {
        cables[cable] = other.immutable();
        attach(cable, other);
        routes[cable] = route == null ? CableRoute.AUTOMATIC : route;
        changed();
    }

    /** Tells the other end about a new cable. */
    void attach(int cable, BlockPos other) {
        final CabledBlockEntity there = peer(cable, other);
        if (there == null) return;
        final int socket = there.freeSocket(kindOf(cable));
        if (socket < 0) return;
        there.cables[socket] = worldPosition;
        there.routes[socket] = null;
        there.changed();
    }

    /** Tells the other end that its cable is gone. */
    void detach(int cable, BlockPos other) {
        final CabledBlockEntity there = peer(cable, other);
        if (there == null) return;
        final int socket = there.socketTo(kindOf(cable), worldPosition);
        if (socket < 0) return;
        there.cables[socket] = null;
        there.routes[socket] = null;
        there.changed();
    }

    /** Pulls a cable out. It drops here. */
    void unplug(int cable) {
        if (pull(cable)) Block.popResource(level, worldPosition, new ItemStack(kindOf(cable).item()));
    }

    /** Pulls a cable out for somebody who holds on to it. Returns whether there was one. */
    boolean pull(int cable) {
        return take(cable);
    }

    /** Takes a cable away. Returns whether there was one. */
    final boolean take(int cable) {
        final BlockPos at = cables[cable];
        if (at == null) return false;
        final boolean near = level.isLoaded(at), whole = owns(cable) || near && peer(cable, at) != null && peer(cable, at).socketTo(kindOf(cable), worldPosition) >= 0;
        cables[cable] = null;
        routes[cable] = null;
        if (near) detach(cable, at);
        changed();
        return whole;
    }

    /** Whether there is any way for a cable that was just plugged in. */
    final boolean fits(int cable) {
        final CableRoute.Plug end = farEnd(cable);
        return end == null || new CablePath(level, it.unimi.dsi.fastutil.longs.LongSets.EMPTY_SET).find(plug(cable), 0, end, 0, routes[cable] == null ? List.of() : routes[cable].points()).clear();
    }

    final void unplugComputer() {
        for (int i = 0; i < cables.length; i++) unplug(i);
    }

    /** Whether the other end of a cable is still there. */
    boolean connected(int cable, BlockPos other) {
        return peer(cable, other) != null && peer(cable, other).socketTo(kindOf(cable), worldPosition) >= 0;
    }

    /** Drops cables whose other end is gone, and pins that have nothing to hold on to. */
    final void checkCables() {
        final boolean look = (level.getGameTime() + worldPosition.hashCode()) % CHECK == 0;
        for (int i = 0; i < cables.length; i++) {
            final BlockPos at = cables[i];
            if (at == null || !level.isLoaded(at)) continue;
            if (!connected(i, at)) unplug(i);
            else if (look && owns(i)) {
                final CableRoute route = routes[i] == null ? CableRoute.AUTOMATIC : routes[i].check(level);
                if (route.equals(routes[i])) continue;
                routes[i] = route;
                changed();
            }
        }
    }

    /** Where the other end of a cable is plugged in, or null when that isn't there. */
    public final CableRoute.Plug farEnd(int cable) {
        final BlockPos at = cables[cable];
        if (at == null || !level.isLoaded(at)) return null;
        final CabledBlockEntity there = peer(cable, at);
        if (there != null) {
            final int socket = there.socketTo(kindOf(cable), worldPosition);
            return socket < 0 ? null : there.plug(socket);
        }
        return otherEnd(cable, at);
    }

    /** The same for something that isn't a computer or a hub. */
    CableRoute.Plug otherEnd(int cable, BlockPos at) {
        return null;
    }

    /** Every computer on the same network, without this one. */
    final List<Nic> network() {
        final List<BlockPos> seen = new ArrayList<>(List.of(worldPosition));
        final Set<BlockPos> known = new HashSet<>(seen);
        final List<Nic> found = new ArrayList<>();
        for (int i = 0; i < seen.size(); i++) {
            if (!level.isLoaded(seen.get(i)) || !(Spot.at(level, seen.get(i)) instanceof CabledBlockEntity here)) continue;
            if (here != this && here.nic() != null) found.add(here.nic());
            for (int j = 0; j < here.cables.length; j++) {
                if (here.cables[j] != null && here.kindOf(j) == CableItem.Kind.NETWORK && known.add(here.cables[j])) seen.add(here.cables[j]);
            }
        }
        return found;
    }

    /** The chunk of this block, and those of everything on its antenna cable, which can be long. */
    final LongSet chunksToAntenna() {
        final LongSet chunks = new LongOpenHashSet();
        chunks.add(ChunkPos.asLong(worldPosition));
        for (int i = 0; i < cables.length; i++) if (cables[i] != null && kindOf(i) == CableItem.Kind.ANTENNA) Feed.chunks(level, worldPosition, cables[i], chunks);
        return chunks;
    }

    /** What this put into an audio cable in the tick before, or null. */
    Air.Burst audioOut(long tick) {
        return null;
    }

    /** The picture that this puts into its video cables, or null. Asking is what keeps a camera working. */
    Frame videoOut() {
        return null;
    }

    /** The picture on the first video cable that has one, or null. */
    final Frame videoIn() {
        for (int i = 0; i < cables.length; i++) {
            if (cables[i] == null || kindOf(i) != CableItem.Kind.VIDEO || !level.isLoaded(cables[i]) || !(Spot.at(level, cables[i]) instanceof CabledBlockEntity there)) continue;
            final Frame frame = there.videoOut();
            if (frame != null) return frame;
        }
        return null;
    }

    /** What comes out of an audio cable, or null. */
    final Air.Burst audioIn(int cable) {
        final BlockPos at = cables[cable];
        return at != null && level.isLoaded(at) && Spot.at(level, at) instanceof CabledBlockEntity there ? there.audioOut(level.getGameTime()) : null;
    }

    void changed() {
        setChanged();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    // ---------------------------------------------------------------- saving

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        for (int i = 0; i < cables.length; i++) {
            if (cables[i] == null) continue;
            Spot.put(tag, "com" + (i + 1), cables[i]);
            if (routes[i] == null) continue;
            final Tag route = CableRoute.CODEC.encodeStart(NbtOps.INSTANCE, routes[i]).result().orElse(null);
            if (route != null) tag.put("route" + (i + 1), route);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        for (int i = 0; i < cables.length; i++) {
            final BlockPos at = position(tag, "com" + (i + 1));
            if (loaded && at != null && cables[i] == null) plugTicks[i] = 0;
            final BlockPos before = cables[i];
            final CableRoute old = routes[i];
            cables[i] = at;
            routes[i] = tag.contains("route" + (i + 1)) ? CableRoute.CODEC.parse(NbtOps.INSTANCE, tag.get("route" + (i + 1))).result().orElse(CableRoute.AUTOMATIC) : null;
            if (!Spot.same(before, at) || !Objects.equals(old, routes[i])) shapes[i] = null;
        }
        loaded = true;
    }

    static BlockPos position(CompoundTag tag, String key) {
        return Spot.get(tag, key);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveCustomOnly(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    /** Counts on while the plugs slide in. */
    final void moveCables() {
        for (int i = 0; i < plugTicks.length; i++) plugTicks[i]++;
    }
}
