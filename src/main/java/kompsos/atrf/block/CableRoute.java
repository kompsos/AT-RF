package kompsos.atrf.block;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.PriorityQueue;

/**
 * The way a cable takes between its two ends. Either it finds its own way over floors and walls, or a player
 * pinned it down along the way. Without any pins it hangs from one end to the other.
 *
 * @param byHand a player chose the pins, so they stay where they are
 */
public record CableRoute(boolean byHand, List<Pin> pins) {
    /**
     * A point the cable goes through.
     *
     * @param side the side of the block that it lies on, or nothing when it hangs in the air
     */
    public record Pin(Vec3 at, Optional<Direction> side) {
        static final Codec<Pin> CODEC = RecordCodecBuilder.create(i -> i.group(
                Vec3.CODEC.fieldOf("at").forGetter(Pin::at), Direction.CODEC.optionalFieldOf("side").forGetter(Pin::side)).apply(i, Pin::new));
        static final StreamCodec<RegistryFriendlyByteBuf, Pin> STREAM_CODEC = StreamCodec.of((buf, pin) -> {
            buf.writeVec3(pin.at);
            buf.writeByte(pin.side.map(Direction::get3DDataValue).orElse(-1));
        }, buf -> {
            final Vec3 at = buf.readVec3();
            final int side = buf.readByte();
            return new Pin(at, side < 0 ? Optional.empty() : Optional.of(Direction.from3DDataValue(side)));
        });

        /** Whether the cable can still be here. */
        private boolean holds(Level level) {
            final Vec3 way = side.map(d -> Vec3.atLowerCornerOf(d.getNormal()).scale(0.06)).orElse(Vec3.ZERO);
            final BlockPos space = BlockPos.containing(at.add(way)), wall = BlockPos.containing(at.subtract(way));
            if (!level.isLoaded(space) || !level.isLoaded(wall)) return true;
            return side.isEmpty() ? free(level, space) : space.equals(wall) || !level.getBlockState(wall).getCollisionShape(level, wall).isEmpty();
        }
    }

    public static final int MOST_PINS = 48;
    public static final CableRoute HANGING = new CableRoute(false, List.of());
    public static final Codec<CableRoute> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.BOOL.fieldOf("by_hand").forGetter(CableRoute::byHand), Pin.CODEC.listOf(0, MOST_PINS).fieldOf("pins").forGetter(CableRoute::pins)).apply(i, CableRoute::new));
    public static final StreamCodec<RegistryFriendlyByteBuf, CableRoute> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, CableRoute::byHand, Pin.STREAM_CODEC.apply(ByteBufCodecs.list(MOST_PINS)), CableRoute::pins, CableRoute::new);

    /** How far the middle of a cable is from what it lies on. */
    public static final double LIFT = 0.03;
    /** How far from a wall a cable goes up. */
    private static final double WALL = 0.5 - LIFT;
    /** Ends closer together than this need no way around. */
    private static final double SHORT = 1.7;
    private static final int MARGIN = 6, MOST_STEPS = 12_000;

    CableRoute with(Pin pin) {
        final List<Pin> all = new ArrayList<>(pins);
        all.add(pin);
        return new CableRoute(true, List.copyOf(all));
    }

    CableRoute withoutLast() {
        return new CableRoute(true, List.copyOf(pins.subList(0, pins.size() - 1)));
    }

    /** The same way, starting from the other end. */
    CableRoute reversed() {
        return new CableRoute(byHand, pins.reversed());
    }

    double length(Vec3 from, Vec3 to) {
        double sum = 0;
        for (Pin pin : pins) {
            sum += from.distanceTo(pin.at);
            from = pin.at;
        }
        return sum + from.distanceTo(to);
    }

    /** The same route, or a new one when the world has changed under it. */
    CableRoute check(Level level, Plug from, Plug to, int lane) {
        if (pins.stream().allMatch(pin -> pin.holds(level))) return this;
        return byHand ? new CableRoute(true, pins.stream().filter(pin -> pin.holds(level)).toList()) : find(level, from, to, lane);
    }

    // ---------------------------------------------------------------- finding a way

    private static boolean free(Level level, BlockPos pos) {
        final BlockState state = level.getBlockState(pos);
        return state.getCollisionShape(level, pos).isEmpty() && state.getFluidState().isEmpty();
    }

    /** The side of a neighbor that a cable in this space can lie on: the floor if there is one, then a wall, then the ceiling. */
    private static Direction support(Level level, BlockPos pos) {
        for (Direction way : new Direction[]{Direction.DOWN, Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.UP}) {
            final BlockPos at = pos.relative(way);
            if (Block.isFaceFull(level.getBlockState(at).getCollisionShape(level, at), way.getOpposite())) return way;
        }
        return null;
    }

    private record Step(BlockPos at, Direction way) {}

    private record Open(Step step, double cost, double total) {}

    /** Looks for a way along floors and walls with few corners. The lane keeps cables that go the same way beside each other. */
    static CableRoute find(Level level, Plug from, Plug to, int lane) {
        if (from.at().distanceTo(to.at()) < SHORT) return HANGING;
        final BlockPos start = leave(level, from), goal = leave(level, to);
        if (start.equals(goal)) return HANGING;
        final BlockPos min = BlockPos.min(start, goal).offset(-MARGIN, -MARGIN, -MARGIN), max = BlockPos.max(start, goal).offset(MARGIN, MARGIN, MARGIN);
        final Map<Step, Double> costs = new HashMap<>();
        final Map<Step, Step> before = new HashMap<>();
        final Map<BlockPos, Double> places = new HashMap<>();
        final PriorityQueue<Open> open = new PriorityQueue<>((a, b) -> Double.compare(a.total, b.total));
        final Step first = new Step(start, null);
        costs.put(first, 0.0);
        open.add(new Open(first, 0, 0));
        for (int i = 0; i < MOST_STEPS && !open.isEmpty(); i++) {
            final Open now = open.poll();
            if (now.cost > costs.get(now.step)) continue;
            if (now.step.at.equals(goal)) return along(level, path(before, now.step), lane);
            for (Direction way : Direction.values()) {
                final BlockPos next = now.step.at.relative(way);
                if (next.getX() < min.getX() || next.getY() < min.getY() || next.getZ() < min.getZ() || next.getX() > max.getX() || next.getY() > max.getY() || next.getZ() > max.getZ()) continue;
                final double place = places.computeIfAbsent(next, at -> {
                    if (!level.isLoaded(at) || !at.equals(goal) && !free(level, at)) return -1.0;
                    final Direction support = support(level, at);
                    return support == Direction.DOWN ? 1.0 : support == null ? 4.0 : support == Direction.UP ? 2.0 : 1.5;
                });
                if (place < 0) continue;
                final double cost = now.cost + place + (now.step.way != null && way != now.step.way ? 0.4 : 0);
                final Step step = new Step(next, way);
                if (cost >= costs.getOrDefault(step, Double.MAX_VALUE)) continue;
                costs.put(step, cost);
                before.put(step, now.step);
                open.add(new Open(step, cost, cost + next.distManhattan(goal)));
            }
        }
        return HANGING;
    }

    /** The first space outside of a plug. */
    private static BlockPos leave(Level level, Plug plug) {
        final BlockPos out = BlockPos.containing(plug.at().add(plug.way().scale(0.4)));
        return free(level, out) ? out : BlockPos.containing(plug.at().subtract(plug.way().scale(0.1)));
    }

    private static List<BlockPos> path(Map<Step, Step> before, Step last) {
        final List<BlockPos> path = new ArrayList<>();
        for (Step step = last; step != null; step = before.get(step)) path.add(step.at);
        Collections.reverse(path);
        return path;
    }

    /** Puts the pins on the floors and walls beside a row of spaces. */
    private static CableRoute along(Level level, List<BlockPos> path, int lane) {
        final double aside = (lane % 5 - 2) * 0.07;
        final List<Pin> pins = new ArrayList<>();
        Pin last = null;
        for (BlockPos at : path) {
            final Direction support = support(level, at);
            Vec3 point = at.getCenter().add(aside, 0, aside);
            if (support != null) point = point.with(support.getAxis(), at.getCenter().get(support.getAxis()) + support.getAxisDirection().getStep() * WALL);
            final Pin pin = new Pin(point, Optional.ofNullable(support).map(Direction::getOpposite));
            if (last != null && last.side.isPresent() && support != null && !last.side.equals(pin.side)) { // Around an edge or through a corner.
                final boolean floorFirst = last.side.get().getAxis().isVertical();
                final Pin floor = floorFirst ? last : pin, wall = floorFirst ? pin : last;
                if (wall.side.get().getAxis().isHorizontal()) pins.add(new Pin(new Vec3(wall.at.x, floor.at.y, wall.at.z), Optional.empty()));
            }
            pins.add(pin);
            last = pin;
        }
        // Beside a socket the cable simply hangs.
        if (pins.size() > 1 && support(level, path.getFirst()) == null) pins.removeFirst();
        if (pins.size() > 1 && support(level, path.getLast()) == null) pins.removeLast();
        // Points on a straight line say nothing.
        for (int i = pins.size() - 2; i > 0; i--) {
            final Vec3 a = pins.get(i).at.subtract(pins.get(i - 1).at), b = pins.get(i + 1).at.subtract(pins.get(i).at);
            if (a.cross(b).lengthSqr() < 1e-6 && a.dot(b) > 0 && pins.get(i).side.equals(pins.get(i + 1).side) && i % 4 != 0) pins.remove(i);
        }
        return new CableRoute(false, List.copyOf(pins.size() > MOST_PINS ? pins.subList(0, MOST_PINS) : pins));
    }

    /**
     * Where a cable is plugged in.
     *
     * @param at  the socket, in the world
     * @param way where the cable leaves it
     */
    public record Plug(Vec3 at, Vec3 way) {}
}
