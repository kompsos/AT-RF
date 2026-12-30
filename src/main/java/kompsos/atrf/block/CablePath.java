package kompsos.atrf.block;

import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * Finds the exact way of a cable. Space is cut into dots of a sixteenth of a block, as in the pictures on blocks. A cable is one
 * dot thick and only goes through dots with nothing in them, so it can't be inside a block. It keeps to floors and walls and
 * turns as little as it can.
 * <p>
 * First it looks for a row of blocks to go through, then for the way through the dots in them.
 */
public final class CablePath {
    /** What a dot costs on a floor, on a wall, under a ceiling and in the air, what a corner costs, and what it costs to be where another cable is. */
    private static final double FLOOR = 1, WALL = 1.15, CEILING = 1.3, AIR = 4, CORNER = 7, TAKEN = 6;
    private static final int MARGIN = 6, MOST_BLOCKS = 12_000, MOST_DOTS = 250_000, HALF = 2048;
    private static final Direction[] WAYS = Direction.values();
    private static final long[] EMPTY = new long[64], FULL = new long[64];

    static {
        java.util.Arrays.fill(FULL, -1);
    }

    /**
     * The way of a cable.
     *
     * @param corners the middles of the dots where it begins, turns and ends
     * @param clear   whether nothing is in the way. Otherwise there was no way, and it goes straight.
     */
    public record Way(List<Vec3> corners, boolean clear) {}

    private final Level level;
    private final LongSet taken;
    /** How much looking is allowed, and how much more it counts to get closer than to find the very best way. */
    private final int mostBlocks, mostDots;
    private final double hurry;
    private final Map<BlockPos, long[]> blocks = new HashMap<>();
    /** The dot that the numbers of all others count from. */
    private BlockPos origin = BlockPos.ZERO;

    /** @param taken the dots of other cables, see {@link #dots} */
    public CablePath(Level level, LongSet taken) {
        this(level, taken, MOST_BLOCKS, MOST_DOTS, 1);
    }

    private CablePath(Level level, LongSet taken, int mostBlocks, int mostDots, double hurry) {
        this.level = level;
        this.taken = taken;
        this.mostBlocks = mostBlocks;
        this.mostDots = mostDots;
        this.hurry = hurry;
    }

    /**
     * For a cable that a player still moves about. It takes a good way instead of the best one, and gives up soon.
     *
     * @param hanging the end is in the air, where every dot costs so much that a careful search would look everywhere else first
     */
    public static CablePath quick(Level level, boolean hanging) {
        return new CablePath(level, it.unimi.dsi.fastutil.longs.LongSets.EMPTY_SET, 600, 5000, hanging ? AIR : 1.8);
    }

    // ---------------------------------------------------------------- what is where

    static BlockPos dot(Vec3 at) {
        return new BlockPos(Mth.floor(at.x * 16), Mth.floor(at.y * 16), Mth.floor(at.z * 16));
    }

    private static Vec3 middle(BlockPos dot) {
        return new Vec3((dot.getX() + 0.5) / 16, (dot.getY() + 0.5) / 16, (dot.getZ() + 0.5) / 16);
    }

    private static BlockPos block(BlockPos dot) {
        return new BlockPos(dot.getX() >> 4, dot.getY() >> 4, dot.getZ() >> 4);
    }

    /** One bit for each dot of a block that has something in it. */
    private long[] bits(BlockPos pos) {
        return blocks.computeIfAbsent(pos.immutable(), at -> {
            if (!level.isLoaded(at)) return FULL;
            final BlockState state = level.getBlockState(at);
            if (state.isAir()) return EMPTY;
            final VoxelShape shape = state.canBeReplaced() ? state.getCollisionShape(level, at) : state.getShape(level, at);
            if (shape.isEmpty()) return EMPTY;
            final long[] bits = new long[64];
            for (AABB box : shape.toAabbs()) {
                final int x0 = first(box.minX), x1 = last(box.maxX), y0 = Math.max(first(box.minY), state.getBlock() instanceof DoorBlock ? 1 : 0), y1 = last(box.maxY), z0 = first(box.minZ), z1 = last(box.maxZ);
                for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) bits[y << 2 | z >> 2] |= 1L << ((z & 3) << 4 | x);
            }
            for (long part : bits) if (part != -1) return bits;
            return FULL;
        });
    }

    private static int first(double edge) {
        return Mth.clamp(Mth.floor(edge * 16 + 0.05), 0, 16);
    }

    private static int last(double edge) {
        return Mth.clamp(Mth.ceil(edge * 16 - 0.05), 0, 16) - 1;
    }

    boolean solid(int x, int y, int z) {
        final long[] bits = bits(new BlockPos(x >> 4, y >> 4, z >> 4));
        return bits != EMPTY && (bits == FULL || (bits[(y & 15) << 2 | (z & 15) >> 2] >> ((z & 3) << 4 | x & 15) & 1) != 0);
    }

    private boolean solid(BlockPos dot) {
        return solid(dot.getX(), dot.getY(), dot.getZ());
    }

    /** How far a plug can stick out of a socket before something is in its way, in blocks. */
    public double room(CableRoute.Plug plug, double most) {
        double free = 0;
        for (double at = 0.25; at <= most * 16 + 1; at += 0.25) {
            if (solid(dot(plug.at().add(plug.way().scale((at + 0.1) / 16))))) {
                if (free > 0) break; // Something is behind it. Before that it was still in its own block.
            } else free = at;
        }
        return Mth.clamp((free - 0.9) / 16, 0.3 / 16, most);
    }

    /** The first free dot in front of a plug that sticks out this far. */
    private BlockPos outside(CableRoute.Plug plug, double length) {
        for (double at = length * 16 + 0.05; at < length * 16 + 12; at += 0.25) {
            final BlockPos dot = dot(plug.at().add(plug.way().scale(at / 16)));
            if (!solid(dot)) return dot;
        }
        return dot(plug.at().add(plug.way().scale(length + 0.05 / 16)));
    }

    // ---------------------------------------------------------------- the way

    /**
     * @param fromLength how far the plugs stick out
     * @param through    points on the way
     */
    public Way find(CableRoute.Plug from, double fromLength, CableRoute.Plug to, double toLength, List<Vec3> through) {
        final BlockPos start = outside(from, fromLength), goal = outside(to, toLength);
        final List<BlockPos> stops = new ArrayList<>(List.of(start));
        for (Vec3 pin : through) if (!solid(dot(pin)) && !stops.getLast().equals(dot(pin))) stops.add(dot(pin));
        if (!stops.getLast().equals(goal)) stops.add(goal);
        final List<BlockPos> corners = new ArrayList<>(List.of(start));
        boolean clear = true;
        Direction way = Direction.getNearest(from.way().x, from.way().y, from.way().z);
        for (int i = 1; i < stops.size(); i++) {
            List<BlockPos> part = between(stops.get(i - 1), way, stops.get(i));
            if (part == null) {
                clear = false;
                part = straight(stops.get(i - 1), stops.get(i));
            }
            for (BlockPos dot : part) if (!corners.getLast().equals(dot)) corners.add(dot);
            if (corners.size() > 1) way = way(corners.get(corners.size() - 2), corners.getLast());
        }
        for (int i = corners.size() - 2; i > 0; i--) if (way(corners.get(i - 1), corners.get(i)) == way(corners.get(i), corners.get(i + 1))) corners.remove(i);
        return new Way(corners.stream().map(CablePath::middle).toList(), clear);
    }

    private static Direction way(BlockPos a, BlockPos b) {
        return Direction.getNearest((double) b.getX() - a.getX(), (double) b.getY() - a.getY(), (double) b.getZ() - a.getZ());
    }

    /** Through whatever is there: down or up last. */
    private static List<BlockPos> straight(BlockPos from, BlockPos to) {
        return List.of(new BlockPos(to.getX(), from.getY(), from.getZ()), new BlockPos(to.getX(), from.getY(), to.getZ()), to);
    }

    private List<BlockPos> between(BlockPos start, Direction way, BlockPos goal) {
        if (start.equals(goal)) return List.of();
        origin = start;
        if (start.distManhattan(goal) > HALF - 200) return null;
        for (boolean tight : new boolean[]{true, false}) { // Some rows of blocks have a fence or a pane across them. Then only empty ones will do.
            final LongOpenHashSet row = row(block(start), block(goal), tight);
            if (row == null) return null;
            final List<BlockPos> found = dots(start, way, goal, row);
            if (found != null) return found;
        }
        return null;
    }

    private record Open(long key, double cost, double total) {}

    /** The blocks to go through and those beside them, or null. */
    private LongOpenHashSet row(BlockPos start, BlockPos goal, boolean tight) {
        final BlockPos min = BlockPos.min(start, goal).offset(-MARGIN, -MARGIN, -MARGIN), max = BlockPos.max(start, goal).offset(MARGIN, MARGIN, MARGIN);
        final Long2DoubleOpenHashMap costs = new Long2DoubleOpenHashMap();
        costs.defaultReturnValue(Double.MAX_VALUE);
        final Long2LongOpenHashMap before = new Long2LongOpenHashMap();
        final Long2ObjectOpenHashMap<Double> places = new Long2ObjectOpenHashMap<>();
        final PriorityQueue<Open> open = new PriorityQueue<>((a, b) -> Double.compare(a.total, b.total));
        costs.put(start.asLong(), 0);
        open.add(new Open(start.asLong(), 0, 0));
        for (int i = 0; i < mostBlocks && !open.isEmpty(); i++) {
            final Open now = open.poll();
            if (now.cost > costs.get(now.key)) continue;
            final BlockPos at = BlockPos.of(now.key);
            if (at.equals(goal)) {
                final LongOpenHashSet row = new LongOpenHashSet();
                for (long key = now.key; ; key = before.get(key)) {
                    row.add(key);
                    for (Direction way : WAYS) if (tight || bits(BlockPos.of(key).relative(way)) == EMPTY) row.add(BlockPos.of(key).relative(way).asLong());
                    if (key == start.asLong()) return row;
                }
            }
            for (Direction way : WAYS) {
                final BlockPos next = at.relative(way);
                if (next.getX() < min.getX() || next.getY() < min.getY() || next.getZ() < min.getZ() || next.getX() > max.getX() || next.getY() > max.getY() || next.getZ() > max.getZ()) continue;
                final double place = places.computeIfAbsent(next.asLong(), key -> {
                    final long[] bits = bits(next);
                    if (bits == FULL) return -1.0;
                    if (bits != EMPTY && !next.equals(goal)) return tight ? 1.6 : -1.0;
                    if (bits(next.below()) != EMPTY) return 1.0;
                    for (Direction side : Direction.Plane.HORIZONTAL) if (bits(next.relative(side)) == FULL) return 1.3;
                    return bits(next.above()) == FULL ? 1.6 : 3.0;
                });
                final double cost = now.cost + place;
                if (place < 0 || cost >= costs.get(next.asLong())) continue;
                costs.put(next.asLong(), cost);
                before.put(next.asLong(), now.key);
                open.add(new Open(next.asLong(), cost, cost + hurry * next.distManhattan(goal)));
            }
        }
        return null;
    }

    private long key(int x, int y, int z, int way) {
        return (long) (x - origin.getX() + HALF) << 27 | (long) (y - origin.getY() + HALF) << 15 | (long) (z - origin.getZ() + HALF) << 3 | way;
    }

    /** The corners of the best way, or null. */
    private List<BlockPos> dots(BlockPos start, Direction first, BlockPos goal, LongSet row) {
        final Long2DoubleOpenHashMap costs = new Long2DoubleOpenHashMap();
        costs.defaultReturnValue(Double.MAX_VALUE);
        final Long2LongOpenHashMap before = new Long2LongOpenHashMap();
        final Long2DoubleOpenHashMap places = new Long2DoubleOpenHashMap();
        places.defaultReturnValue(0);
        final PriorityQueue<Open> open = new PriorityQueue<>((a, b) -> a.total != b.total ? Double.compare(a.total, b.total) : Double.compare(b.cost, a.cost));
        final long from = key(start.getX(), start.getY(), start.getZ(), first.ordinal());
        costs.put(from, 0);
        open.add(new Open(from, 0, 0));
        for (int i = 0; i < mostDots && !open.isEmpty(); i++) {
            final Open now = open.poll();
            if (now.cost > costs.get(now.key)) continue;
            final int x = (int) (now.key >> 27) - HALF + origin.getX(), y = (int) (now.key >> 15 & 4095) - HALF + origin.getY(), z = (int) (now.key >> 3 & 4095) - HALF + origin.getZ(), way = (int) (now.key & 7);
            if (x == goal.getX() && y == goal.getY() && z == goal.getZ()) return corners(before, now.key, from);
            for (Direction to : WAYS) {
                if (to.ordinal() == (way ^ 1)) continue; // Not back
                final int nx = x + to.getStepX(), ny = y + to.getStepY(), nz = z + to.getStepZ();
                final long next = key(nx, ny, nz, to.ordinal()), spot = next & ~7;
                double place = places.get(spot);
                if (place == 0) places.put(spot, place = place(nx, ny, nz, goal, row));
                if (place < 0) continue;
                final double cost = now.cost + place + (to.ordinal() == way ? 0 : CORNER);
                if (cost >= costs.get(next)) continue;
                costs.put(next, cost);
                before.put(next, now.key);
                open.add(new Open(next, cost, cost + hurry * (Math.abs(nx - goal.getX()) + Math.abs(ny - goal.getY()) + Math.abs(nz - goal.getZ()))));
            }
        }
        return null;
    }

    private double place(int x, int y, int z, BlockPos goal, LongSet row) {
        if (!row.contains(BlockPos.asLong(x >> 4, y >> 4, z >> 4))) return -1;
        if (solid(x, y, z) && !(x == goal.getX() && y == goal.getY() && z == goal.getZ())) return -1;
        final double cost = solid(x, y - 1, z) ? FLOOR : solid(x - 1, y, z) || solid(x + 1, y, z) || solid(x, y, z - 1) || solid(x, y, z + 1) ? WALL : solid(x, y + 1, z) ? CEILING : AIR;
        return taken.contains(BlockPos.asLong(x, y, z)) ? cost + TAKEN : cost;
    }

    private List<BlockPos> corners(Long2LongOpenHashMap before, long last, long from) {
        final List<BlockPos> corners = new ArrayList<>();
        int way = -1;
        for (long key = last; ; key = before.get(key)) {
            if ((key & 7) != way || key == from) corners.addFirst(new BlockPos((int) (key >> 27) - HALF + origin.getX(), (int) (key >> 15 & 4095) - HALF + origin.getY(), (int) (key >> 3 & 4095) - HALF + origin.getZ()));
            if (key == from) return corners;
            way = (int) (key & 7);
        }
    }

    // ---------------------------------------------------------------- what a cable takes up

    /** All dots of a way. */
    public static LongOpenHashSet dots(Way way) {
        final LongOpenHashSet dots = new LongOpenHashSet();
        for (int i = 1; i < way.corners.size(); i++) {
            final BlockPos a = dot(way.corners.get(i - 1)), b = dot(way.corners.get(i));
            for (BlockPos dot : BlockPos.betweenClosed(a, b)) dots.add(dot.asLong());
        }
        return dots;
    }

    /** Adds the dots in front of a socket, where its plug is. */
    public static void plug(LongSet dots, CableRoute.Plug plug) {
        for (double out = 0.5; out < 2; out++) {
            final Vec3 at = plug.at().add(plug.way().scale(out / 16));
            for (int x = -1; x <= 1; x += 2) for (int y = -1; y <= 1; y += 2) for (int z = -1; z <= 1; z += 2) dots.add(dot(at.add(x * 0.45 / 16, y * 0.45 / 16, z * 0.45 / 16)).asLong());
        }
    }

    /** The blocks that a way goes through and those around them, as they are now. When one of them changes, it is time to look again. */
    public Map<BlockPos, BlockState> around(Way way) {
        final Map<BlockPos, BlockState> around = new HashMap<>();
        for (int i = 0; i < way.corners.size(); i++) {
            final BlockPos a = block(dot(way.corners.get(Math.max(i - 1, 0)))), b = block(dot(way.corners.get(i)));
            for (BlockPos pos : BlockPos.betweenClosed(a, b)) {
                around.putIfAbsent(pos.immutable(), level.getBlockState(pos));
                for (Direction side : WAYS) around.putIfAbsent(pos.relative(side), level.getBlockState(pos.relative(side)));
            }
        }
        return around;
    }
}
