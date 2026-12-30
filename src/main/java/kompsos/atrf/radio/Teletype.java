package kompsos.atrf.radio;

import java.util.ArrayDeque;
import java.util.Queue;

/**
 * Text as sound, the way teletypes send it: five bits for each letter in the code of Baudot and Murray, one of two tones
 * for each bit, 75 bits in a second. There are only capital letters. Noise turns letters into others.
 */
public final class Teletype {
    /** The two tones: a machine that has nothing to say holds the first one. */
    private static final int MARK = 2125, SPACE = 2275;
    private static final int BIT = Tone.RATE / 75;
    /** How long the tone is held before the first letter and after the last one, in bits. */
    private static final int LEAD = 24, TAIL = 12;
    private static final int LETTERS = 31, FIGURES = 27;
    private static final String LETTER = "\0E\nA SIU\rDRJNFCKTZLWHYPQOBG\0MXV\0", FIGURE = "\0003\n- '87\r$4#,!:(5\")2=6019?&\0./;\0";
    private static final int MOST = 4000;

    private Teletype() {}

    /** The way a teletype would print a text. What it has no letter for is left out. */
    public static String plain(String text) {
        final StringBuilder plain = new StringBuilder();
        for (char c : text.replace("\r", "").toUpperCase(java.util.Locale.ROOT).toCharArray()) if (LETTER.indexOf(c) > 0 || FIGURE.indexOf(c) > 0) plain.append(c);
        return plain.toString();
    }

    public static final class Sender {
        private final Queue<Character> waiting = new ArrayDeque<>();
        private final Tone tone = new Tone();
        private boolean running, figures;
        /** The bits that go out now, lowest first, and how many are left. */
        private long bits;
        private int left, sample;
        private boolean ending;
        private final StringBuilder sent = new StringBuilder();

        public synchronized void send(String text) {
            for (char c : plain(text).toCharArray()) if (waiting.size() < MOST) waiting.add(c);
        }

        public synchronized boolean busy() {
            return running || !waiting.isEmpty();
        }

        /** The letters that went out since the last time. */
        public synchronized String takeSent() {
            final String text = sent.toString();
            sent.setLength(0);
            return text;
        }

        public synchronized void stop() {
            waiting.clear();
        }

        /** The sound of the next tick, or null when there is nothing to send. */
        public synchronized short[] tick() {
            if (!running) {
                if (waiting.isEmpty()) return null;
                running = true;
                ending = figures = false;
                ones(LEAD);
                sample = 0;
                add(LETTERS);
            }
            final short[] samples = new short[Tone.TICK];
            for (int i = 0; i < samples.length; i++) {
                if (sample == BIT) {
                    sample = 0;
                    bits >>>= 1;
                    left--;
                }
                if (left == 0) load();
                if (!running) return samples;
                samples[i] = tone.next((bits & 1) == 1 ? MARK : SPACE);
                sample++;
            }
            return samples;
        }

        private void ones(int count) {
            for (int i = 0; i < count; i++) bits |= 1L << left++;
        }

        /** One start bit, five for the letter and two to stop. */
        private void add(int code) {
            left++;
            bits |= (long) code << left;
            left += 5;
            ones(2);
        }

        private void load() {
            bits = 0;
            final Character c = waiting.poll();
            if (c == null) {
                if (ending) running = false;
                else ones(TAIL);
                ending = true;
                return;
            }
            ending = false;
            sent.append(c);
            final int letter = LETTER.indexOf(c), figure = FIGURE.indexOf(c);
            if (letter < 0 != figures && letter != figure) {
                figures = !figures;
                add(figures ? FIGURES : LETTERS);
            }
            add(letter < 0 ? figure : letter);
            if (c == ' ') figures = false; // The receiver goes back to letters there.
        }
    }

    public static final class Receiver {
        /** How much of the sound has to be one of the two tones. Less than this is only noise. */
        private static final double CLEAR = 0.07;

        private final double[][] held = new double[4][BIT];
        private final double[] power = new double[BIT], sum = new double[4];
        private double total, before;
        private int at;
        private long clock;
        private boolean figures;
        /** Samples until the next bit is read, and how many were read. */
        private int wait, count = -1, code;

        /** Listens to one tick. Returns the letters that ended in it. */
        public String hear(short[] samples) {
            final StringBuilder text = new StringBuilder();
            for (short sample : samples) {
                final double x = sample / 32768.0, turn = 2 * Math.PI * clock++ / Tone.RATE;
                final double[] now = {x * Math.cos(turn * MARK), x * Math.sin(turn * MARK), x * Math.cos(turn * SPACE), x * Math.sin(turn * SPACE)};
                for (int i = 0; i < 4; i++) {
                    sum[i] += now[i] - held[i][at];
                    held[i][at] = now[i];
                }
                total += x * x - power[at];
                power[at] = x * x;
                at = (at + 1) % BIT;
                if (at == 0) again();
                final double mark = sum[0] * sum[0] + sum[1] * sum[1], space = sum[2] * sum[2] + sum[3] * sum[3], which = mark - space;
                if (count < 0) {
                    // Half of the start bit is in when both tones are as strong.
                    if (before > 0 && which <= 0 && mark + space > CLEAR * total * BIT) {
                        count = 0;
                        code = 0;
                        wait = BIT / 2;
                    }
                } else if (--wait == 0) {
                    wait = BIT;
                    if (count == 0 && which > 0) count = -1; // It was no start bit.
                    else if (count == 6) {
                        count = -1;
                        if (mark + space > CLEAR * total * BIT) print(code, text);
                    } else {
                        if (count > 0 && which > 0) code |= 1 << count - 1;
                        count++;
                    }
                }
                before = which;
            }
            return text.toString();
        }

        /** Adds everything up again, so that small errors don't grow. */
        private void again() {
            for (int i = 0; i < 4; i++) {
                sum[i] = 0;
                for (double v : held[i]) sum[i] += v;
            }
            total = 0;
            for (double v : power) total += v;
        }

        private void print(int code, StringBuilder text) {
            if (code == LETTERS || code == FIGURES) figures = code == FIGURES;
            else {
                final char c = (figures ? FIGURE : LETTER).charAt(code);
                if (c == ' ') figures = false; // As on many real machines: it finds back by itself after a mistake.
                if (c != 0 && c != '\r') text.append(c);
            }
        }
    }
}
