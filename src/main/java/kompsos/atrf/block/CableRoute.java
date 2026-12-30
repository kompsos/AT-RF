package kompsos.atrf.block;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * How a cable goes between its two ends. Either it finds its own way over floors and walls, or a player pinned it down
 * at some points. {@link CablePath} works out the rest.
 *
 * @param byHand a player chose the pins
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
            return side.isEmpty() ? level.getBlockState(space).getCollisionShape(level, space).isEmpty() : space.equals(wall) || !level.getBlockState(wall).getCollisionShape(level, wall).isEmpty();
        }
    }

    public static final int MOST_PINS = 48;
    public static final CableRoute AUTOMATIC = new CableRoute(false, List.of());
    public static final Codec<CableRoute> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.BOOL.fieldOf("by_hand").forGetter(CableRoute::byHand), Pin.CODEC.listOf(0, MOST_PINS).fieldOf("pins").forGetter(CableRoute::pins)).apply(i, CableRoute::new));
    public static final StreamCodec<RegistryFriendlyByteBuf, CableRoute> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, CableRoute::byHand, Pin.STREAM_CODEC.apply(ByteBufCodecs.list(MOST_PINS)), CableRoute::pins, CableRoute::new);

    /** How far the middle of a cable is from what it lies on. */
    public static final double LIFT = 0.03;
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

    /** The same route, without the pins that have nothing to hold on to anymore. */
    CableRoute check(Level level) {
        return !byHand ? AUTOMATIC : pins.stream().allMatch(pin -> pin.holds(level)) ? this : new CableRoute(true, pins.stream().filter(pin -> pin.holds(level)).toList());
    }

    /** The points it has to go through. */
    public List<Vec3> points() {
        return byHand ? pins.stream().map(Pin::at).toList() : List.of();
    }

    /**
     * Where a cable is plugged in.
     *
     * @param at  the socket, in the world
     * @param way where the cable leaves it
     */
    public record Plug(Vec3 at, Vec3 way) {}
}
