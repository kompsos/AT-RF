package kompsos.atrf.radio;

import java.util.Locale;

/** The band where stations send music and speech for everyone, in high quality. In kHz. */
public final class Broadcast {
    public static final int FIRST = 88_100, LAST = 107_900, STEP = 200;

    private Broadcast() {}

    /** Whether a frequency is among them. */
    public static boolean has(int khz) {
        return khz >= FIRST - STEP / 2 && khz <= LAST + STEP / 2;
    }

    /** The nearest one that a station can have. */
    public static int fit(int khz) {
        return Math.clamp(FIRST + Math.round((khz - FIRST) / (float) STEP) * STEP, FIRST, LAST);
    }

    /** So many steps farther. After the last one comes the first. */
    public static int next(int khz, int steps) {
        final int all = (LAST - FIRST) / STEP + 1;
        return FIRST + Math.floorMod((khz - FIRST) / STEP + steps, all) * STEP;
    }

    /** What a radio changes to by itself when somebody tunes into this band, or out of it. */
    public static Air.Mode mode(int from, int to, Air.Mode mode) {
        if (!has(to)) return mode == Air.Mode.WFM ? Air.Mode.FM : mode;
        return has(from) ? mode : Air.Mode.WFM;
    }

    /** In MHz, as people say it. */
    public static String name(int khz) {
        return String.format(Locale.ROOT, "%.1f", khz / 1000.0);
    }
}
