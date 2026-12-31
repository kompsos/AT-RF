package kompsos.atrf.block;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import kompsos.atrf.radio.Air;
import kompsos.atrf.radio.Waves;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Hills, walls and water between two antennas. A signal goes through them or over them, whichever is easier. Land that isn't loaded
 * has the height it had when it was, or the one that the world would give it. Nothing here ever loads a chunk.
 */
final class Ground {
    /** How much every block in the way takes away, in decibels, and the most that all of them can. */
    private static final double PER_BLOCK = 0.35, MOST = 60, LEAF = 0.1;
    /** Ticks for which a way is remembered, and for which one is while some of its land is still unknown. */
    private static final int KEEP = 100, SOON = 20, MOST_WAYS = 4000;
    /** One look per block up to here, and then one for every chunk. */
    private static final int FINE = 96, MOST_STEPS = 256;
    /** How many heights are kept, and how many new ones are worked out at a time. */
    private static final int MOST_HEIGHTS = 1 << 18, BATCH = 16, UNKNOWN = Integer.MIN_VALUE;

    private record Way(ResourceKey<Level> world, BlockPos from, BlockPos to) {}

    /**
     * @param solid blocks of stone or water on the straight line
     * @param leaves the same for leaves
     * @param edge the sharpest hill, see {@link Waves#edge}
     */
    private record Found(double solid, double leaves, double edge, boolean whole, long until) {}

    private record Roof(int blocks, long until) {}

    /** The height of the ground for each chunk that was ever asked for. */
    private static final class Heights {
        final Long2IntOpenHashMap known = new Long2IntOpenHashMap();
        final LongLinkedOpenHashSet wanted = new LongLinkedOpenHashSet();

        Heights() {
            known.defaultReturnValue(UNKNOWN);
        }
    }

    private record Batch(ResourceKey<Level> world, long[] keys, int[] heights) {}

    private static final Map<Way, Found> WAYS = new HashMap<>();
    private static final Map<Way, Roof> ROOFS = new HashMap<>();
    private static final Map<ResourceKey<Level>, Heights> HEIGHTS = new HashMap<>();
    private static CompletableFuture<Batch> working;

    private Ground() {}

    static void forget() {
        WAYS.clear();
        ROOFS.clear();
        HEIGHTS.clear();
        if (working != null) working.join(); // It is short, and belongs to the world that closes.
        working = null;
    }

    private static double part(int khz) {
        return PER_BLOCK * (khz < Waves.SHORT ? 0.5 : 1.5);
    }

    /** What the ground and buildings between two antennas take. Low frequencies go around and through them much better. */
    static double loss(Air.Antenna from, Air.Antenna to, int khz) {
        final Level level = (Level) from.world();
        final BlockPos a = BlockPos.containing(from.x(), from.y(), from.z()), b = BlockPos.containing(to.x(), to.y(), to.z());
        final Way way = a.compareTo(b) < 0 ? new Way(level.dimension(), a, b) : new Way(level.dimension(), b, a);
        final long now = level.getGameTime();
        Found found = WAYS.get(way);
        if (found == null || found.until < now) {
            if (WAYS.size() > MOST_WAYS) WAYS.values().removeIf(old -> old.until < now);
            if (WAYS.size() > MOST_WAYS) WAYS.clear();
            final Found next = look(level, new Vec3(from.x(), from.y(), from.z()), new Vec3(to.x(), to.y(), to.z()), now);
            // Until all of the land is known, what was known before is better.
            found = next.whole || found == null || !found.whole ? next : new Found(found.solid, found.leaves, found.edge, true, next.until);
            WAYS.put(way, found);
        }
        final double through = (found.solid + (khz < Waves.SHORT ? 0 : found.leaves * LEAF)) * part(khz);
        if (found.edge <= 0 || through < 6) return Math.min(MOST, through);
        return Math.min(MOST, Math.min(through, Waves.over(found.edge, khz / 1000.0) + roof(from, khz) + roof(to, khz)));
    }

    /** What the ground above an antenna takes. */
    static double roof(Air.Antenna antenna, int khz) {
        final Level level = (Level) antenna.world();
        final BlockPos at = BlockPos.containing(antenna.x(), antenna.y(), antenna.z());
        final Way way = new Way(level.dimension(), at, at);
        final long now = level.getGameTime();
        Roof roof = ROOFS.get(way);
        if (roof == null || roof.until < now) {
            if (ROOFS.size() > MOST_WAYS) ROOFS.clear();
            ROOFS.put(way, roof = new Roof(above(level, at), now + KEEP));
        }
        return Math.min(MOST, roof.blocks * part(khz));
    }

    private static int above(Level level, BlockPos at) {
        final LevelChunk chunk = level.getChunkSource().getChunkNow(at.getX() >> 4, at.getZ() >> 4);
        if (chunk == null) return 0;
        final BlockPos.MutableBlockPos up = at.mutable();
        final int top = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX() & 15, at.getZ() & 15);
        int solid = 0;
        while (up.getY() < top && solid * PER_BLOCK * 0.5 < MOST) {
            up.move(0, 1, 0);
            if (solid(chunk.getBlockState(up), level, up)) solid++;
        }
        return solid;
    }

    private static boolean solid(BlockState state, Level level, BlockPos at) {
        return !state.isAir() && (state.isSolidRender(level, at) || !state.getFluidState().isEmpty());
    }

    static int steps(double far) {
        return far <= FINE ? Math.max(1, (int) far) : Math.min(MOST_STEPS, FINE + (int) (far - FINE) / 16);
    }

    private static Found look(Level level, Vec3 a, Vec3 b, long now) {
        final double far = a.distanceTo(b);
        final int steps = steps(far);
        final boolean guess = Conditions.estimates();
        final Heights heights = HEIGHTS.computeIfAbsent(level.dimension(), k -> new Heights());
        if (heights.known.size() > MOST_HEIGHTS) heights.known.clear();
        final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        int solid = 0, leaves = 0;
        double edge = 0;
        boolean whole = true;
        for (int i = 1; i < steps; i++) {
            final double part = (double) i / steps, y = Mth.lerp(part, a.y, b.y);
            at.set(Mth.floor(Mth.lerp(part, a.x, b.x)), Mth.floor(y), Mth.floor(Mth.lerp(part, a.z, b.z)));
            final LevelChunk chunk = level.getChunkSource().getChunkNow(at.getX() >> 4, at.getZ() >> 4);
            final int top;
            if (chunk != null) {
                top = level.dimensionType().hasCeiling() ? level.getMinBuildHeight() : chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX() & 15, at.getZ() & 15) + 1;
                if (guess) heights.known.put(ChunkPos.asLong(chunk.getPos().x, chunk.getPos().z), top);
                final BlockState state = level.isOutsideBuildHeight(at) ? null : chunk.getBlockState(at);
                if (state == null) continue;
                if (solid(state, level, at)) solid++;
                else if (state.is(BlockTags.LEAVES)) leaves++;
            } else {
                if (!guess || level.dimensionType().hasCeiling()) continue;
                final long key = ChunkPos.asLong(SectionPos.blockToSectionCoord(at.getX()), SectionPos.blockToSectionCoord(at.getZ()));
                top = heights.known.get(key);
                if (top == UNKNOWN) {
                    if (heights.wanted.size() < MOST_HEIGHTS) heights.wanted.add(key);
                    whole = false;
                    continue;
                }
                if (at.getY() < top) solid++;
            }
            edge = Math.max(edge, Waves.edge(top - y, far * part, far * (1 - part)));
        }
        return new Found(solid * far / steps, leaves * far / steps, edge, whole, now + (whole ? KEEP + level.random.nextInt(KEEP / 2) : SOON)); // Not all in the same tick
    }

    /**
     * Has a few heights of land that isn't loaded worked out, as the world would make it. One takes milliseconds, so that happens
     * where the world makes its land too, and never more than one batch at once.
     */
    static void tick(MinecraftServer server) {
        if (working != null) {
            if (!working.isDone()) return;
            final Batch batch = working.join();
            final Heights heights = HEIGHTS.get(batch.world);
            if (heights != null) for (int i = 0; i < batch.keys.length; i++) heights.known.put(batch.keys[i], batch.heights[i]);
            working = null;
        }
        for (Map.Entry<ResourceKey<Level>, Heights> entry : HEIGHTS.entrySet()) {
            final LongLinkedOpenHashSet wanted = entry.getValue().wanted;
            if (wanted.isEmpty()) continue;
            final ServerLevel level = server.getLevel(entry.getKey());
            if (level == null) {
                wanted.clear();
                continue;
            }
            final long[] keys = new long[Math.min(BATCH, wanted.size())];
            for (int i = 0; i < keys.length; i++) keys[i] = wanted.removeFirstLong();
            final ChunkGenerator generator = level.getChunkSource().getGenerator();
            final RandomState random = level.getChunkSource().randomState();
            final LevelHeightAccessor size = LevelHeightAccessor.create(level.getMinBuildHeight(), level.getHeight());
            working = CompletableFuture.supplyAsync(() -> {
                final int[] heights = new int[keys.length];
                for (int i = 0; i < keys.length; i++) {
                    try {
                        heights[i] = generator.getBaseHeight(ChunkPos.getX(keys[i]) * 16 + 8, ChunkPos.getZ(keys[i]) * 16 + 8, Heightmap.Types.WORLD_SURFACE_WG, size, random);
                    } catch (RuntimeException e) { // A generator of another mod that can't tell. Its land counts as flat.
                        heights[i] = size.getMinBuildHeight();
                    }
                }
                return new Batch(entry.getKey(), keys, heights);
            }, Util.backgroundExecutor());
            return;
        }
    }
}
