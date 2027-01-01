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

    /** The dots of the glass of a television, twice as many as those of a picture in each direction. */
    public static final int GLASS_WIDTH = Picture.WIDTH * 2, GLASS_HEIGHT = Picture.HEIGHT * 2;

    /**
     * What a set makes of its picture. More money buys a sharper one with less noise.
     *
     * @param soft from 0, as sharp as the picture is, to 1
     * @param grain noise that is always there
     * @param black the brightness of black, and what it takes to get from there to white
     * @param color how strong colors are. Zero for a set that has none
     * @param hum the dark band from the mains
     * @param line how bright every second line is, where the others have 1.1 or less
     * @param corner how much darker the corners are
     * @param red what a gray looks like, together with green and blue
     */
    public record Tube(float soft, float grain, float black, float white, float color, float hum, float bright, float line, float corner, float red, float green, float blue) {
        public static final Tube TRINIBRICK = new Tube(1, 0.15F, 13, 0.9F, 0.86F, 9, 1.1F, 0.74F, 0.34F, 1, 1, 1);
        /** The usual tube of a better set. */
        public static final Tube GOOD = new Tube(0.7F, 0.09F, 9, 0.93F, 0.95F, 4, 1.07F, 0.82F, 0.24F, 1, 1, 1);
        /** A flat tube with everything that was new then. */
        public static final Tube FLAT = new Tube(0.22F, 0.025F, 3, 1, 1.08F, 0, 1.03F, 0.94F, 0.06F, 1, 1, 1);
        /** The little tube of a portable set: no colors, and a bluish white. */
        public static final Tube SMALL = new Tube(1.15F, 0.24F, 20, 0.84F, 0, 7, 1.06F, 0.82F, 0.5F, 0.86F, 0.97F, 1.12F);

        public boolean mono() {
            return color == 0;
        }
    }

    /**
     * What a picture looks like on the glass of an old television. The signal is too narrow for sharp edges and more so for colors,
     * which run to the right, and it always has some grain. The glass shows it in lines, darker at its corners.
     *
     * @param tube the set
     * @param phase where the band of the mains hum is, from 0 to 1
     * @param to red, green and blue for each dot of the glass
     */
    public static void glass(Tube tube, Picture picture, double phase, Random random, int[] to) {
        final int wide = Picture.WIDTH;
        final float s = tube.soft, most = 0.55F * (1 - Math.min(1, s)), colors = tube.color;
        final float[] light = new float[wide], red = new float[wide], blue = new float[wide], soft = new float[wide];
        for (int y = 0; y < Picture.HEIGHT; y++) {
            for (int x = 0; x < wide; x++) {
                final int c = picture.get(x, y), r = c >> 16, g = c >> 8 & 255, b = c & 255;
                light[x] = (r * 77 + g * 150 + b * 29) / 256F;
                red[x] = r - light[x];
                blue[x] = b - light[x];
            }
            for (int x = 0; x < wide; x++) {
                final float before = light[Math.max(0, x - 1)], after = light[Math.min(wide - 1, x + 1)];
                soft[x] = light[x] * (1 - 0.66F * s) + before * 0.3F * s + after * 0.22F * s + light[Math.max(0, x - 2)] * 0.14F * s;
            }
            // A weak echo of the picture, as from a hill or a bad cable, and the edge that a set makes to look sharper.
            for (int x = wide - 1; x >= 0; x--) {
                final float far = soft[Math.max(0, x - 3)], echo = soft[Math.max(0, x - 7)];
                light[x] = soft[x] + (soft[x] - far) * 0.22F + (echo - soft[x]) * 0.07F * s;
            }
            float r = red[0], b = blue[0];
            // The colors of a whole line are a little off, and never the same.
            final float reds = (float) random.nextGaussian() * 3.5F * s, blues = (float) random.nextGaussian() * 4.5F * s;
            for (int x = 0; x < wide; x++) {
                red[x] = r += (red[x] - r) * (0.22F + most);
                blue[x] = b += (blue[x] - b) * (0.17F + most);
            }
            final double band = (y / (double) Picture.HEIGHT - phase + 1) % 1, hum = band < 0.22 ? Math.sin(band / 0.22 * Math.PI) * tube.hum : 0;
            final float jitter = (float) random.nextGaussian() * 0.24F * s;
            for (int line = 0; line < 2; line++) {
                final float dy = (y * 2 + line + 0.5F) / GLASS_HEIGHT * 2 - 1, bright = line == 0 ? tube.bright : tube.line;
                int seed = random.nextInt();
                for (int x = 0; x < GLASS_WIDTH; x++) {
                    final float dx = (x + 0.5F) / GLASS_WIDTH * 2 - 1, at = Math.clamp(x / 2F - 0.25F + jitter, 0, wide - 1.001F);
                    final int i = (int) at;
                    final float part = at - i, l = light[i] + (light[i + 1] - light[i]) * part, rr = red[i] + (red[i + 1] - red[i]) * part + reds, bb = blue[i] + (blue[i + 1] - blue[i]) * part + blues;
                    // Bright things glow, so the lines close there.
                    final float glow = line == 0 ? 0 : Math.max(0, l - 150) * 0.12F;
                    seed = seed * 1664525 + 1013904223;
                    final float grain = ((seed >>> 16 & 255) - 128) * tube.grain, corner = dx * dx * dx * dx + dy * dy * dy * dy;
                    // Black is never black on such a tube, and white isn't far from it.
                    final float base = tube.black + l * tube.white + glow + (float) hum + grain, dim = bright * (1 - tube.corner * corner);
                    to[y * 2 * GLASS_WIDTH + line * GLASS_WIDTH + x] = clamp((int) ((base + rr * colors) * dim * tube.red)) << 16
                            | clamp((int) ((base - (rr * 77 + bb * 29) / 150 * colors) * dim * tube.green)) << 8 | clamp((int) ((base + tube.black * 0.4F + bb * colors) * dim * tube.blue));
                }
            }
        }
    }

    private static int clamp(int c) {
        return Math.clamp(c, 0, 255);
    }
}
