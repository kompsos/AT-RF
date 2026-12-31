package kompsos.atrf.block;

import kompsos.atrf.radio.Air;

/**
 * The shapes of antennas, and what each is good at. The first one takes every frequency. All others have a range they are
 * made for, and get worse the farther away from it they are used.
 */
public enum Aerial {
    WHIP(null, false, 6),
    BEAM(new Air.Pattern(9, 50_000, 230_000, 30, 21, false), true, -4),
    DIPOLE(new Air.Pattern(3, 6_500, 30_000, 45, 18, true), true, -3),
    FOLDED_DIPOLE(new Air.Pattern(3.5, 50_000, 220_000, 45, 18, true), true, 0),
    INVERTED_V(new Air.Pattern(2.5, 3_500, 30_000, 0, 0, false), false, 3),
    /** Small, and deaf to the sides of its ring. That finds out where a station is. */
    LOOP(new Air.Pattern(1.5, 1_800, 30_000, 45, 30, true), true, 6),
    GROUND_PLANE(new Air.Pattern(3.5, 140_000, 470_000, 0, 0, false), false, 7),
    J_POLE(new Air.Pattern(5, 140_000, 150_000, 0, 0, false), false, 8),
    DISCONE(new Air.Pattern(2, 50_000, 1_300_000, 0, 0, false), false, 8),
    TURNSTILE(new Air.Pattern(3, 88_000, 180_000, 0, 0, false), false, 2),
    LOG_PERIODIC(new Air.Pattern(8, 50_000, 900_000, 34, 20, false), true, -4),
    QUAD(new Air.Pattern(11, 14_000, 30_000, 28, 24, false), true, 1),
    HELIX(new Air.Pattern(13, 300_000, 900_000, 24, 26, false), true, -3),
    DISH(new Air.Pattern(18, 450_000, 3_000_000, 14, 32, false), true, 4),
    /** These two slide together and apart. How long they are says which frequency they are best at. */
    TELESCOPE(4.5, 0, new int[]{435_000, 146_000, 60_000, 28_000, 21_000, 14_000, 7_000, 3_600}, 8),
    RABBIT_EARS(3, 14, new int[]{650_000, 500_000, 300_000, 195_000, 100_000, 80_000, 65_000, 57_000}, 8);

    /** Null when it takes everything, or when it depends on its length. */
    public final Air.Pattern pattern;
    /** A click turns it. */
    public final boolean turns;
    /** Where its mast stands on a wall: how far in front of the back of the block, as a place in the model. Large ones stand off, so that they can turn. */
    public final double wallZ;
    private final double gain, least;
    private final int[] tuned;

    Aerial(Air.Pattern pattern, boolean turns, double wallZ) {
        this(pattern, turns, wallZ, 0, 0, null);
    }

    Aerial(double gain, double least, int[] tuned, double wallZ) {
        this(null, false, wallZ, gain, least, tuned);
    }

    Aerial(Air.Pattern pattern, boolean turns, double wallZ, double gain, double least, int[] tuned) {
        this.pattern = pattern;
        this.turns = turns;
        this.wallZ = wallZ;
        this.gain = gain;
        this.least = least;
        this.tuned = tuned;
    }

    public boolean slides() {
        return tuned != null;
    }

    /** How many lengths it has. */
    public int lengths() {
        return tuned == null ? 1 : tuned.length;
    }

    /** What it does at a length, or null when it takes every frequency. */
    public Air.Pattern at(int length) {
        return tuned == null ? pattern : new Air.Pattern(gain, tuned[length] * 9 / 10, tuned[length] * 11 / 10, 45, least, least > 0);
    }

    /** The frequency in kHz that it is best at when it is this long. */
    public int tuned(int length) {
        return tuned == null ? 0 : tuned[length];
    }

    /** Whether it matters where it points. */
    public boolean directed() {
        return tuned == null ? pattern != null && pattern.least() > 0 : least > 0;
    }
}
