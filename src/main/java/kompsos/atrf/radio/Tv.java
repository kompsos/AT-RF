package kompsos.atrf.radio;

import java.util.Random;

/** Television: the channels, and what a weak signal does to a picture. */
public final class Tv {
    public static final int FIRST = 2, LAST = 69;
    /** The sound is an FM station of its own, this far above the picture. In kHz. */
    public static final int SOUND = 4500;
    /** From here on a picture has no noise that anyone would see. */
    public static final double CLEAN = 42;
    /** What a transmitter sends when nothing is plugged into it. */
    public static final Frame CARD = new Frame(card());

    private Tv() {}

    /** Where the picture of a channel is, in kHz. */
    public static int khz(int channel) {
        return channel < 5 ? 55_250 + 6000 * (channel - 2) : channel < 7 ? 77_250 + 6000 * (channel - 5) : channel < 14 ? 175_250 + 6000 * (channel - 7) : 471_250 + 6000 * (channel - 14);
    }

    /** The next channel up or down. After the last one comes the first. */
    public static int next(int channel, int step, int first, int last) {
        return channel + step > last ? first : channel + step < first ? last : channel + step;
    }

    private static Picture card() {
        final Picture card = new Picture();
        final int[] bars = {0xC0C0C0, 0xC0C000, 0x00C0C0, 0x00C000, 0xC000C0, 0xC00000, 0x0000C0};
        for (int y = 0; y < Picture.HEIGHT; y++) for (int x = 0; x < Picture.WIDTH; x++) {
            final int bar = x * 7 / Picture.WIDTH;
            card.set(x, y, y < 80 ? bars[bar] : y < 90 ? bar % 2 == 0 ? bars[6 - bar] : 0x101010 : x < 40 ? 0x002148 : x < 80 ? 0xFFFFFF : x < 120 ? 0x30006A : 0x101010);
        }
        return card;
    }

    /**
     * What a set shows of a picture.
     *
     * @param frame what arrives, or null
     * @param strength decibels above the noise
     * @param clash decibels between it and another station on the channel. Large when there is none
     */
    public static void show(Frame frame, double strength, double clash, Random random, Picture to) {
        if (frame == null) strength = -10;
        final double noise = strength >= CLEAN ? 0 : Math.min(1, Math.pow(10, -(strength - 4) / 22));
        final int grain = (int) (noise * 230), keep = 256 - (int) (Math.max(0, noise - 0.25) / 0.75 * 256);
        final int color = (int) (256 * Math.clamp((strength - 8) / 10, 0, 1));
        final double bars = Math.clamp((26 - clash) / 26, 0, 1) * 70, phase = random.nextDouble() * 6.28;
        int slip = 0;
        for (int y = 0; y < Picture.HEIGHT; y++) {
            // Lines lose their place when the signal is hardly there.
            if (strength < 11) slip = (int) (slip * 0.7 + random.nextGaussian() * (11 - Math.max(0, strength)) * 0.7);
            final int bar = bars < 1 ? 0 : (int) (Math.sin(y * 0.45 + phase) * bars);
            int seed = random.nextInt();
            for (int x = 0; x < Picture.WIDTH; x++) {
                int r = 0, g = 0, b = 0;
                if (frame != null) {
                    final int c = frame.picture.get(Math.floorMod(x + slip, Picture.WIDTH), y);
                    r = c >> 16;
                    g = c >> 8 & 255;
                    b = c & 255;
                    if (color < 256) {
                        final int light = (r * 77 + g * 150 + b * 29) >> 8;
                        r = light + ((r - light) * color >> 8);
                        g = light + ((g - light) * color >> 8);
                        b = light + ((b - light) * color >> 8);
                    }
                }
                seed = seed * 1664525 + 1013904223;
                final int more = bar + (grain == 0 ? 0 : ((seed >>> 16 & 255) - 128 + (frame == null || keep < 256 ? (256 - keep) * 100 >> 8 : 0)) * grain >> 7);
                to.set(x, y, clamp((r * keep >> 8) + more) << 16 | clamp((g * keep >> 8) + more) << 8 | clamp((b * keep >> 8) + more));
            }
        }
    }

    private static int clamp(int c) {
        return Math.clamp(c, 0, 255);
    }
}
