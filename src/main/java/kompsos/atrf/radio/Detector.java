package kompsos.atrf.radio;

/**
 * Turns what one station sends into what a receiver makes of it, which only fits when both use the same mode and frequency.
 * It keeps nothing between ticks. What it needs from the tick before is still on the air.
 */
final class Detector {
    /** The tone that Morse makes in a receiver tuned right to it. */
    static final double NOTE = 700;
    /** Around this frequency the wrong sideband is upside down. */
    private static final double TURNED = 3000;
    /** Samples in a row that are either on or off in Morse, and how loud on is. */
    private static final int KEY = 29, KEYED = 1500;
    /** Half the length of the filter that turns every tone by a quarter. */
    private static final int HALF = 32;
    private static final double[] QUARTER = new double[HALF * 2 + 1];

    static {
        for (int i = 1; i <= HALF; i += 2) {
            final double value = 2 / (Math.PI * i) * (0.54 + 0.46 * Math.cos(Math.PI * i / HALF));
            QUARTER[HALF + i] = value;
            QUARTER[HALF - i] = -value;
        }
    }

    private Detector() {}

    /** Decibels that a mode takes when a station sends in another one. Less than 0 for the narrow ones, which let less noise in. */
    static double cost(Air.Mode sent, Air.Mode heard) {
        if (sent.fm() && heard.fm()) return sent == heard ? sent == Air.Mode.WFM ? 6 : 0 : heard == Air.Mode.FM ? 10 : 20;
        if (sent == Air.Mode.WFM) sent = Air.Mode.FM;
        return switch (heard) {
            case WFM -> 35;
            case FM -> sent == Air.Mode.FM ? 0 : 25;
            case LSB, USB -> sent.sideband() || sent == Air.Mode.CW ? -6 : sent == Air.Mode.FM ? 15 : 0;
            case CW -> sent == Air.Mode.CW ? -12 : sent == Air.Mode.FM ? 15 : 0;
            default -> sent == Air.Mode.FM ? 15 : sent.sideband() ? 3 : 0;
        };
    }

    /** Where a wave is at a sample of a tick. It goes on from tick to tick without a click. */
    private static double phase(double hertz, long tick, int i) {
        final double turns = hertz * ((tick * Tone.TICK) % ((long) Tone.RATE * 1000) + i) / Tone.RATE;
        return (turns - Math.floor(turns)) * 2 * Math.PI;
    }

    static void tone(double[] to, double hertz, double loud, long tick) {
        for (int i = 0; i < to.length; i++) to[i] += Math.cos(phase(hertz, tick, i)) * loud;
    }

    /** Two stations with nearly the same frequency: the volume goes up and down. */
    static void swing(double[] to, double hertz, double deep, long tick) {
        for (int i = 0; i < to.length; i++) to[i] *= 1 - deep * (0.5 - 0.5 * Math.cos(phase(hertz, tick, i)));
    }

    private static boolean on(short[] sound, int block) {
        for (int i = block * KEY; i < Math.min(sound.length, (block + 1) * KEY); i++) if (Math.abs(sound[i]) > KEYED) return true;
        return false;
    }

    /** Whether a key is down at any time in a tick of sound. */
    static boolean keyed(short[] sound) {
        for (int i = 0; i * KEY < sound.length; i++) if (on(sound, i)) return true;
        return false;
    }

    /**
     * @param before what the same station sent in the tick before, or null
     * @param off how far the station is above the frequency of the receiver, in Hz
     */
    static double[] sound(Air.Emission sent, Air.Emission before, Air.Mode heard, double off, long tick) {
        final short[] from = sent.burst().sound();
        final double[] to = new double[Tone.TICK];
        final Air.Mode mode = sent.mode();
        if (mode == heard && (mode == Air.Mode.AM || mode.fm())) {
            for (int i = 0; i < to.length; i++) to[i] = from[i];
            return to;
        }
        if (mode.fm() && heard.fm()) { // Much too loud for the narrow one, which cuts it off, and hardly there in the wide one.
            for (int i = 0; i < to.length; i++) to[i] = heard == Air.Mode.WFM ? from[i] * 0.08 : Math.clamp(from[i] * 5.0, -Tone.LOUD, Tone.LOUD);
            return to;
        }
        final boolean beats = heard.sideband() || heard == Air.Mode.CW; // These add a wave of their own.
        final double own = heard == Air.Mode.CW ? NOTE : 0;
        if (mode == Air.Mode.CW) {
            // Without that wave Morse only makes the noise quieter.
            if (!beats || off + own == 0) return to;
            double last = before != null && on(before.burst().sound(), (Tone.TICK - 1) / KEY) ? 1 : 0;
            tone(to, Math.abs(off + own), Tone.LOUD, tick);
            for (int block = 0; block * KEY < to.length; block++) {
                final double next = on(from, block) ? 1 : 0;
                for (int i = 0; i < KEY && block * KEY + i < to.length; i++) to[block * KEY + i] *= last + (next - last) * i / KEY;
                last = next;
            }
            return to;
        }
        if (!beats || mode.fm()) { // Nothing but its loudness is left, so that every tone is twice as high and speech is a quack.
            double sum = 0;
            for (int i = 0; i < to.length; i++) sum += to[i] = 2 * Math.abs(from[i]);
            for (int i = 0; i < to.length; i++) to[i] = (to[i] - sum / to.length) * (heard.fm() ? 0.1 : 1);
            return to;
        }
        // Everything moves up or down by as much as the receiver is off.
        final boolean upper = mode != Air.Mode.LSB, turned = mode.sideband() && heard.sideband() && mode != heard;
        final double move = (upper ? off : -off) + (upper ? own : -own) + (turned ? TURNED : 0);
        final short[] first = before == null ? new short[Tone.TICK] : before.burst().sound();
        for (int i = 0; i < to.length; i++) {
            double quarter = 0;
            for (int k = 1; k <= HALF; k += 2) quarter += QUARTER[HALF + k] * (at(first, from, i - HALF - k) - at(first, from, i - HALF + k));
            final double real = at(first, from, i - HALF), turn = phase(move, tick, i);
            to[i] = real * Math.cos(turn) + (turned ? quarter : -quarter) * Math.sin(turn);
        }
        if (mode == Air.Mode.AM && Math.abs(off + own) > 20) tone(to, Math.abs(off + own), Tone.LOUD * 0.7, tick);
        return to;
    }

    private static double at(short[] before, short[] now, int i) {
        return i < 0 ? before[before.length + i] : now[i];
    }
}
