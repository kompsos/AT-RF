package kompsos.atrf.block;

import it.unimi.dsi.fastutil.longs.LongSet;
import kompsos.atrf.radio.Air;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;

/**
 * An antenna as a radio finds it at the end of its cable.
 *
 * @param boost decibels that amplifiers on the way add to what is sent
 * @param through the boxes on the way
 */
record Feed(Air.Antenna antenna, double boost, List<FeedBlockEntity> through) {
    private static final int MOST = 8;

    /** Follows a cable from one place to the next until there is an antenna. Null when there is none. */
    static Feed from(Level level, BlockPos from, BlockPos at) {
        final List<FeedBlockEntity> through = new ArrayList<>();
        double cable = 0;
        while (at != null && level.isLoaded(at) && through.size() < MOST) {
            final var there = Spot.at(level, at);
            cable += length(level, from, at);
            if (there instanceof AntennaBlockEntity mast) {
                Air.Antenna antenna = mast.antenna().on(cable);
                double boost = 0;
                for (FeedBlockEntity box : through) {
                    antenna = box.match(antenna);
                    boost += box.boost();
                }
                return new Feed(antenna, boost, through);
            }
            if (!(there instanceof FeedBlockEntity box)) return null;
            through.add(box);
            final BlockPos next = box.next(from);
            from = at;
            at = next;
        }
        return null;
    }

    /** How long the cable between two places is. Without a way of its own it counts as straight. */
    private static double length(Level level, BlockPos from, BlockPos at) {
        if (Spot.at(level, from) instanceof CabledBlockEntity here) {
            final int socket = here.socketTo(CableItem.Kind.ANTENNA, at);
            final CableRoute.Plug end = socket < 0 ? null : here.farEnd(socket);
            if (end != null) {
                CableRoute route = here.route(socket);
                boolean back = false;
                if (route == null && Spot.at(level, at) instanceof CabledBlockEntity there && there.socketTo(CableItem.Kind.ANTENNA, from) >= 0) {
                    route = there.route(there.socketTo(CableItem.Kind.ANTENNA, from));
                    back = true;
                }
                final var a = here.plug(socket).at();
                return route == null ? a.distanceTo(end.at()) : back ? route.length(end.at(), a) : route.length(a, end.at());
            }
        }
        return Math.sqrt(from.distSqr(at));
    }

    /** Adds the chunks that a cable to an antenna leads through. One that isn't loaded yet is the last, and shows the next ones once it is. */
    static void chunks(Level level, BlockPos from, BlockPos at, LongSet chunks) {
        for (int i = 0; i <= MOST && at != null; i++) {
            chunks.add(ChunkPos.asLong(at));
            if (!level.isLoaded(at) || !(Spot.at(level, at) instanceof FeedBlockEntity box)) return;
            final BlockPos next = box.next(from);
            from = at;
            at = next;
        }
    }

    void sent(long now, double swr) {
        for (FeedBlockEntity box : through) box.sent(now, swr);
    }
}
