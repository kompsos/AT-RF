package kompsos.atrf.radio;

import java.util.Arrays;

/**
 * A photo as sound, line by line: dark dots are low tones and bright dots are high ones. A line has the brightness of
 * every dot, and then one of two colors for every second dot. The next line has the other color. One photo takes about 20 seconds.
 */
public final class SlowScan {
    private static final int SYNC = 1200, DARK = 1500, BRIGHT = 2300, MIDDLE = 1900;
    private static final int LEADER = Tone.RATE / 2, BREAK = 330, PULSE = 50, GAP = 20, DOT = 7;
    private static final int COLORS = Picture.WIDTH / 2, LINE = PULSE + GAP + Picture.WIDTH * DOT + GAP + COLORS * DOT;
    private static final int LENGTH = LEADER + BREAK + Picture.HEIGHT * LINE;
    public static final int TICKS = LENGTH / Tone.TICK + 1;

    private SlowScan() {}

    private static int clamp(double v) {
        return (int) Math.clamp(Math.round(v), 0, 255);
    }

    public static final class Sender {
        private final Tone tone = new Tone();
        private final int[] bright = new int[Picture.WIDTH * Picture.HEIGHT], color = new int[COLORS * Picture.HEIGHT];
        private int at;

        public Sender(Picture picture) {
            for (int y = 0; y < Picture.HEIGHT; y++) {
                for (int x = 0; x < Picture.WIDTH; x++) {
                    final int c = picture.get(x, y);
                    bright[y * Picture.WIDTH + x] = clamp(luma(c));
                }
                for (int x = 0; x < COLORS; x++) { // Both lines that share a color take part in it.
                    double sum = 0;
                    final int top = y & ~1;
                    for (int i = 0; i < 4; i++) {
                        final int c = picture.get(x * 2 + (i & 1), top + (i >> 1));
                        sum += (y & 1) == 0 ? ((c >> 16) - luma(c)) * 0.713 : ((c & 255) - luma(c)) * 0.564;
                    }
                    color[y * COLORS + x] = clamp(sum / 4 + 128);
                }
            }
        }

        private static double luma(int c) {
            return 0.299 * (c >> 16) + 0.587 * (c >> 8 & 255) + 0.114 * (c & 255);
        }

        /** How far it is, from 0 to 1. */
        public float done() {
            return Math.min(1, (float) at / LENGTH);
        }

        /** The sound of the next tick, or null when the photo is through. */
        public short[] tick() {
            if (at >= LENGTH) return null;
            final short[] samples = new short[Tone.TICK];
            for (int i = 0; i < samples.length && at < LENGTH; i++) samples[i] = tone.next(pitch(at++));
            return samples;
        }

        private double pitch(int at) {
            if (at < LEADER) return MIDDLE;
            at -= LEADER;
            if (at < BREAK) return SYNC;
            at -= BREAK;
            final int y = at / LINE;
            at %= LINE;
            if (at < PULSE) return SYNC;
            at -= PULSE;
            if (at < GAP) return DARK;
            at -= GAP;
            if (at < Picture.WIDTH * DOT) return pitchOf(bright[y * Picture.WIDTH + at / DOT]);
            at -= Picture.WIDTH * DOT;
            return at < GAP ? DARK : pitchOf(color[y * COLORS + (at - GAP) / DOT]);
        }

        private static double pitchOf(int value) {
            return DARK + (BRIGHT - DARK) * value / 255.0;
        }
    }

    public static final class Receiver {
        /** Samples by which the filters are late. */
        private static final int LATE = 5;

        private final double[][] slow = new double[2][3], slower = new double[2][5];
        private int filled;
        private double lastI, lastQ, smooth = MIDDLE;
        private long clock;
        private int leader, low, line = -1, at;
        private final double[] pitches = new double[LINE];
        private Picture picture;
        private int[] reds;
        private int lost;

        /** The photo that comes in, or the last one. Null when there was none yet. */
        public Picture picture() {
            return picture;
        }

        /** How many lines are there, or -1 when nothing comes in. */
        public int line() {
            return line;
        }

        /**
         * Listens to one tick.
         *
         * @return true when the last line of a photo ended in it
         */
        public boolean hear(short[] samples) {
            boolean ready = false;
            for (short sample : samples) {
                final double turn = 2 * Math.PI * MIDDLE * clock++ / Tone.RATE, x = sample / 32768.0;
                final double i = low(0, x * Math.cos(turn)), q = low(1, -x * Math.sin(turn));
                filled++;
                final double pitch = MIDDLE + Math.atan2(q * lastI - i * lastQ, i * lastI + q * lastQ) * Tone.RATE / (2 * Math.PI);
                lastI = i;
                lastQ = q;
                ready |= dot(pitch);
            }
            return ready;
        }

        private double low(int part, double x) {
            final double[] a = slow[part], b = slower[part];
            a[filled % a.length] = x;
            double sum = 0;
            for (double v : a) sum += v;
            b[filled % b.length] = sum;
            sum = 0;
            for (double v : b) sum += v;
            return sum;
        }

        private boolean dot(double pitch) {
            smooth += (pitch - smooth) * 0.08;
            // A new photo may start at any time, also when another one was cut off.
            if (Math.abs(smooth - MIDDLE) < 90) {
                if (low == 0) leader++;
                else if (low < BREAK / 2) low = 0;
            } else if (smooth < (SYNC + DARK) / 2.0 && leader > LEADER / 2) low++;
            else if (low == 0) leader = Math.max(0, leader - 4);
            if (low >= BREAK / 2) {
                // The break began about this many samples ago, and the first line comes after the rest of it.
                line = 0;
                at = low + LATE + 12 - BREAK;
                leader = low = lost = 0;
                picture = Picture.filled(0x101010);
                reds = new int[COLORS];
                return false;
            }
            if (line < 0) return false;
            if (at >= 0) pitches[at] = pitch;
            if (++at < LINE) return false;
            at = 0;
            finish();
            if (++line < Picture.HEIGHT) {
                // Nobody sends any more: the sync pulses are gone for a while.
                if (Math.abs(average(pitches, 8, PULSE - 8) - SYNC) > 150) lost++;
                else lost = 0;
                if (lost > 25) line = -1;
                return lost > 25;
            }
            line = -1;
            return true;
        }

        private static double average(double[] of, int from, int to) {
            double sum = 0;
            for (int i = from; i < to; i++) sum += of[i];
            return sum / (to - from);
        }

        private int value(int start) {
            return clamp((average(pitches, start + 1, start + DOT) - DARK) * 255 / (BRIGHT - DARK));
        }

        private void finish() {
            final int y = line, first = PULSE + GAP;
            final int[] bright = new int[Picture.WIDTH], colors = new int[COLORS];
            for (int x = 0; x < Picture.WIDTH; x++) bright[x] = value(first + x * DOT);
            for (int x = 0; x < COLORS; x++) colors[x] = value(first + Picture.WIDTH * DOT + GAP + x * DOT) - 128;
            final boolean even = (y & 1) == 0;
            if (even) reds = colors;
            for (int x = 0; x < Picture.WIDTH; x++) {
                final int red = reds[x / 2], blue = even ? 0 : colors[x / 2];
                picture.set(x, y, color(bright[x], red, blue));
                if (even) continue; // Now the line above can have its blue too.
                final int c = picture.get(x, y - 1), above = clamp((c >> 16) - red * 1.402);
                picture.set(x, y - 1, color(above, red, blue));
            }
        }

        private static int color(int y, int red, int blue) {
            return clamp(y + 1.402 * red) << 16 | clamp(y - 0.714 * red - 0.344 * blue) << 8 | clamp(y + 1.772 * blue);
        }

        public void forget() {
            line = -1;
            leader = low = 0;
            Arrays.fill(pitches, 0);
        }
    }
}
