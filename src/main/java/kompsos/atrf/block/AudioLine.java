package kompsos.atrf.block;

import kompsos.atrf.radio.Air;

/** What something puts into its audio cable. The other end takes it one tick later, so it doesn't matter who is first in a tick. */
final class AudioLine {
    private final Air.Burst[] bursts = new Air.Burst[2];
    private final long[] when = {-1, -1};

    void send(long tick, Air.Burst burst) {
        final int i = (int) (tick & 1);
        bursts[i] = burst;
        when[i] = tick;
    }

    Air.Burst at(long tick) {
        final int i = (int) (tick & 1);
        return when[i] == tick ? bursts[i] : null;
    }
}
