package kompsos.atrf.block;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import kompsos.atrf.AtRf;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.common.world.chunk.TicketController;
import net.neoforged.neoforge.common.world.chunk.TicketHelper;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Keeps the chunks of running computers and of radios that can send loaded while nobody is near. The world saves which
 * chunks these are, so they are there again right after the server starts. Each block is asked again and again whether it
 * still needs its chunks, so that they are let go however it was switched off or taken away. Server thread only.
 */
public final class ChunkKeeper {
    /** A block that may need its chunks. */
    interface Keeper {
        /** The chunks that have to stay loaded now. Empty when the block is off. */
        LongSet chunks();
    }

    public static final TicketController TICKETS = new TicketController(AtRf.id("running"), ChunkKeeper::onLoad);
    private static final int EVERY = 20;
    /** How many times in a row a block has to be off before its chunks are let go. A restart doesn't count as off. */
    private static final int PATIENCE = 5;

    /** What is held for one block. */
    private static final class Held {
        final LongSet chunks = new LongOpenHashSet();
        int off;
    }

    private static final Map<ResourceKey<Level>, Map<BlockPos, Held>> HELD = new HashMap<>();

    private ChunkKeeper() {}

    private static Map<BlockPos, Held> in(ServerLevel level) {
        return HELD.computeIfAbsent(level.dimension(), l -> new HashMap<>());
    }

    /** A block that is running says so in every tick. Its chunks are held from the next look on. */
    static void look(BlockEntity block) {
        if (block.getLevel() instanceof ServerLevel level && level.getGameTime() % EVERY == 0) in(level).computeIfAbsent(Spot.block(block.getBlockPos()), p -> new Held());
    }

    /** The world tells what was held when it was saved, before it loads these chunks again. */
    private static void onLoad(ServerLevel level, TicketHelper saved) {
        saved.getBlockTickets().forEach((pos, tickets) -> {
            if (Uploads.KEEP_LOADED.get()) in(level).computeIfAbsent(pos, p -> new Held()).chunks.addAll(tickets.nonTicking());
            else saved.removeAllTickets(pos);
        });
    }

    public static void onTick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % EVERY != 0) return;
        for (ServerLevel level : event.getServer().getAllLevels()) {
            final Map<BlockPos, Held> all = HELD.get(level.dimension());
            // Loading a chunk can add to this map.
            if (all != null) for (Map.Entry<BlockPos, Held> e : List.copyOf(all.entrySet())) if (!check(level, e.getKey(), e.getValue())) all.remove(e.getKey());
        }
    }

    /** Holds and lets go of what changed. Returns false when there is nothing left to hold for a block. */
    private static boolean check(ServerLevel level, BlockPos pos, Held held) {
        if (!level.isLoaded(pos)) return !held.chunks.isEmpty(); // Still on its way after a start.
        LongSet wanted = LongSet.of();
        if (Uploads.KEEP_LOADED.get() && level.getBlockEntity(pos) instanceof Keeper keeper) {
            wanted = keeper.chunks();
            held.off = wanted.isEmpty() ? held.off + 1 : 0;
            if (wanted.isEmpty() && held.off < PATIENCE) return true;
        }
        for (long chunk : held.chunks.toLongArray()) if (!wanted.contains(chunk)) {
            held.chunks.remove(chunk);
            force(level, pos, chunk, false);
        }
        for (long chunk : wanted) if (held.chunks.add(chunk)) force(level, pos, chunk, true);
        return !held.chunks.isEmpty();
    }

    /** Blocks work in these chunks, but plants don't grow and no monsters appear without a player, as with /forceload. */
    private static void force(ServerLevel level, BlockPos owner, long chunk, boolean add) {
        TICKETS.forceChunk(level, owner, ChunkPos.getX(chunk), ChunkPos.getZ(chunk), add, false);
    }

    /** The world has saved what is held. */
    public static void onServerStopped(ServerStoppedEvent event) {
        HELD.clear();
    }
}
