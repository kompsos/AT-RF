package kompsos.atrf.block;

import kompsos.atrf.radio.Air;
import kompsos.atrf.radio.Quality;

import java.util.List;

/** What a radio can do. Frequencies are in kHz. */
public enum Rig {
    HOLLOWCRAFTERS(540, 30_000, 10, 0, 0, List.of(Air.Mode.AM, Air.Mode.CW), List.of(3_500, 7_000, 14_000, 21_000, 28_000)),
    KENWOODLAND(1_800, 148_000, 1, 10, 100, List.of(Air.Mode.AM, Air.Mode.FM, Air.Mode.LSB, Air.Mode.USB, Air.Mode.CW), List.of(3_500, 7_000, 14_000, 21_000, 28_000, 144_000)),
    /** Forty channels for everyone, see {@link #channel}. On sideband it may send with more power. */
    MIDLANTERN(26_965, 27_405, 10, 4, 4, List.of(Air.Mode.AM, Air.Mode.LSB, Air.Mode.USB), List.of(26_965, 27_065, 27_185, 27_285, 27_405)),
    ICOAL(144_000, 148_000, 1, 5, 50, List.of(Air.Mode.FM), List.of(144_000, 145_000, 146_000, 147_000)),
    /** Only listens, and looks for stations by itself. */
    SCANNER(25_000, 1_300_000, 1, 0, 0, List.of(Air.Mode.AM, Air.Mode.FM, Air.Mode.WFM), List.of(27_000, 98_100, 144_000, 440_000, 900_000));

    /** The frequencies of the forty channels in the order of their numbers. There are gaps, and 23 to 25 were added later. */
    private static final int[] CHANNELS = {26_965, 26_975, 26_985, 27_005, 27_015, 27_025, 27_035, 27_055, 27_065, 27_075, 27_085, 27_105, 27_115, 27_125, 27_135, 27_155, 27_165, 27_175, 27_185, 27_205,
            27_215, 27_225, 27_255, 27_235, 27_245, 27_265, 27_275, 27_285, 27_295, 27_305, 27_315, 27_325, 27_335, 27_345, 27_355, 27_365, 27_375, 27_385, 27_395, 27_405};

    /** The sockets of all small radios. */
    static final List<Gear.Socket> SMALL = List.of(new Gear.Socket(CableItem.Kind.ANTENNA, 4.5, 2.2), new Gear.Socket(CableItem.Kind.AUDIO, 8, 1.6), new Gear.Socket(CableItem.Kind.AUDIO, 11, 1.6));

    public final int low, high, step, watts, mostWatts;
    /** The modes it knows. It starts with the first. */
    public final List<Air.Mode> modes;
    /** Where the buttons for bands lead. */
    public final List<Integer> bands;

    Rig(int low, int high, int step, int watts, int mostWatts, List<Air.Mode> modes, List<Integer> bands) {
        this.low = low;
        this.high = high;
        this.step = step;
        this.watts = watts;
        this.mostWatts = mostWatts;
        this.modes = modes;
        this.bands = bands;
    }

    /** How well it plays what it hears. The old receiver and the CB are the simplest, and the large radio is the best. */
    public Quality quality() {
        return switch (this) {
            case HOLLOWCRAFTERS, MIDLANTERN -> Quality.ROUGH;
            case ICOAL, SCANNER, KENWOODLAND -> Quality.CLEAN;
        };
    }

    static Rig of(Gear gear) {
        return switch (gear) {
            case KENWOODLAND_TS440 -> KENWOODLAND;
            case MIDLANTERN_CB -> MIDLANTERN;
            case ICOAL_MOBILE -> ICOAL;
            case REDSTONE_SHACK_SCANNER -> SCANNER;
            default -> HOLLOWCRAFTERS;
        };
    }

    public boolean sends() {
        return watts > 0;
    }

    /** With tubes and a hand on a dial. */
    public boolean old() {
        return this == HOLLOWCRAFTERS;
    }

    public boolean small() {
        return this == MIDLANTERN || this == ICOAL || this == SCANNER;
    }

    /** The nearest frequency that it can be tuned to from where it is. */
    int fit(int to, int from) {
        to = Math.clamp(to, low, high);
        // There is nothing between short wave and the two meter band. Turning on from one leads to the other.
        if (this == KENWOODLAND && to > RadioBlockEntity.SHORT_WAVE && to < RadioBlockEntity.TWO_METERS) return from < RadioBlockEntity.TWO_METERS ? RadioBlockEntity.TWO_METERS : RadioBlockEntity.SHORT_WAVE;
        return this == MIDLANTERN ? CHANNELS[channel(to) - 1] : to;
    }

    /** The number of the nearest channel, or of the lower one when two are as near. */
    public static int channel(int khz) {
        int best = 0;
        for (int i = 1; i < CHANNELS.length; i++) {
            final int nearer = Math.abs(CHANNELS[i] - khz) - Math.abs(CHANNELS[best] - khz);
            if (nearer < 0 || nearer == 0 && CHANNELS[i] < CHANNELS[best]) best = i;
        }
        return best + 1;
    }

    /** Where the knob leads: to the next channels, or so many steps farther. */
    public int step(int khz, int steps, int size) {
        return this == MIDLANTERN ? CHANNELS[Math.clamp(channel(khz) - 1L + (long) steps * size, 0, CHANNELS.length - 1)] : khz + steps * size;
    }
}
