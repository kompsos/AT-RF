package kompsos.atrf.radio;

/**
 * What a signal loses on its way, in decibels. Distances are in blocks and frequencies in MHz.
 *
 * <p>Up to 30 MHz it goes along the ground and through the sky, where the sun decides which frequencies come back.
 * Above that it ends a bit behind the horizon, so that height counts.
 */
public final class Waves {
    /** From here on, in kHz, nothing comes back from the sky and the air is quiet. */
    public static final int SHORT = 30_000;
    /** Up to this distance nothing is lost but what distance itself takes. */
    private static final double NEAR = 1000;

    private Waves() {}

    static double spread(double d) {
        return 20 * Math.log10(Math.max(1, d));
    }

    /** Along the ground, without hills. */
    static double ground(double mhz, double d) {
        return spread(d) + (6 + 0.3 * mhz) * Math.max(0, d - NEAR) / 1000;
    }

    /**
     * Up to the sky and back. Low frequencies are swallowed by day, high ones only come back by day, and between the end of
     * the way along the ground and where the sky sends a signal down there is a ring without any.
     *
     * @param day 1 by day, 0 at night
     */
    static double sky(double mhz, double d, double day) {
        final double top = 3 + 6 * day, skip = mhz <= top ? 0 : 1200 * Math.sqrt(mhz / top * (mhz / top) - 1);
        return 62 + d / 1000 + day * 60 * Math.pow(3.5 / mhz, 1.5) + Math.max(0, mhz - 3.5 * top) * 15
                + (skip > 0 ? 40 * Math.clamp((skip - d) / (0.2 * skip), 0, 1) : 0);
    }

    /** Two ways at once add their powers. */
    static double both(double a, double b) {
        return -10 * Math.log10(Math.pow(10, -a / 10) + Math.pow(10, -b / 10));
    }

    /** How far two antennas see each other when they stand this high above the sea. */
    static double horizon(double a, double b) {
        return Math.max(NEAR, 180 * (Math.sqrt(Math.max(2, a)) + Math.sqrt(Math.max(2, b))));
    }

    /** Above 30 MHz, without hills. */
    static double line(double d, double horizon) {
        return spread(d) + 60 * Math.max(0, d / horizon - 1);
    }

    /** What the receiver hears without any station. It is as loud as nothing from 30 MHz on. */
    static double hiss(double mhz) {
        return mhz >= 30 ? 0 : Math.min(12, 3.3 * Math.log(30 / mhz) / Math.log(2));
    }

    /**
     * How sharp the edge of a hill is for one point on the way.
     *
     * @param top how many blocks it stands above the straight line
     * @param a the distance to one end
     * @param b the distance to the other
     */
    public static double edge(double top, double a, double b) {
        return top <= 0 ? 0 : top * Math.sqrt(2 * (a + b) / (300 * Math.max(1, a) * Math.max(1, b)));
    }

    /** What it takes to bend over the sharpest edge on the way. */
    public static double over(double edge, double mhz) {
        if (edge <= 0) return 0;
        final double v = edge * Math.sqrt(mhz) - 0.1;
        return 6.9 + 20 * Math.log10(Math.sqrt(v * v + 1) + v);
    }

    /** One number for everything around a place, so that walking doesn't change it all the time. */
    private static int near(Air.Antenna a) {
        return (int) Math.floor(a.x() / 64) * 7919 + (int) Math.floor(a.z() / 64);
    }

    /** The strength of the sky changes slowly by up to 6 dB, in another way between each two places. */
    static double fading(long tick, Air.Antenna a, Air.Antenna b) {
        final int place = (near(a) ^ near(b)) * 0x9E3779B9 >>> 8;
        final double at = tick / 20.0;
        return 1.5 * Math.sin(at / 17 * 2 * Math.PI + (place & 255)) + 1.5 * Math.sin(at / 41 * 2 * Math.PI + (place >> 8 & 255));
    }

    /** What a cable takes, in decibels: half as much as a real thin one, as television would hardly work otherwise. */
    static double cable(double blocks, int khz) {
        final double mhz = khz / 1000.0;
        return Math.min(10, 0.5 * blocks / 30.5 * (0.4 * Math.sqrt(mhz) + 0.009 * mhz));
    }
}
