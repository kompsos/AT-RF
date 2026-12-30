package kompsos.atrf.vm;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * A sound card with eight voices, or sixteen on the best one, and a channel for recorded sound that the oldest one doesn't have. Programs write lines of text to it:
 * <pre>
 * wave 0 square       what voice 0 sounds like: square, pulse, triangle, saw, bell, bass or noise
 * note 0 60 80        voice 0 plays key 60 of a piano (middle C), 80 loud out of 100
 * off 0               lets go of the key
 * quiet               everything stops
 * </pre>
 * Recorded sound is a stream of bytes, 11025 per second, with silence at 128.
 */
public final class SoundCard {
    public static final int RATE = 22050, TICK = RATE / 20;
    private static final int VOICES = 16, KEPT = 11025 * 2;

    enum Wave {SQUARE, PULSE, TRIANGLE, SAW, BELL, BASS, NOISE}

    private static final class Voice {
        Wave wave = Wave.SQUARE;
        double at, step;
        float loud, target;
        boolean held;
        int noise = 1;
        float noiseNow;

        float next() {
            final float fall = switch (wave) {
                case BELL -> 0.99985F;
                case BASS -> 0.9998F;
                default -> held ? 0.99999F : 1;
            };
            // Quick at the start and soft at the end, so that nothing clicks.
            if (held) {
                loud += (target - loud) * 0.02F;
                target *= fall;
            } else loud *= wave == Wave.BELL ? 0.9998F : 0.997F;
            at += step;
            if (at >= 1) {
                at -= 1;
                noise = noise >> 1 ^ -(noise & 1) & 0xB400;
                noiseNow = (noise & 1) == 0 ? 1 : -1;
            }
            final float x = (float) at;
            return loud * switch (wave) {
                case SQUARE -> x < 0.5F ? 0.6F : -0.6F;
                case PULSE -> x < 0.2F ? 0.8F : -0.2F;
                case TRIANGLE -> 4 * Math.abs(x - 0.5F) - 1;
                case SAW -> 1.2F * x - 0.6F;
                case BELL -> (float) (Math.sin(x * 2 * Math.PI) * 0.7 + Math.sin(x * 8 * Math.PI) * 0.2);
                case BASS -> (float) (Math.sin(x * 2 * Math.PI) + Math.sin(x * 4 * Math.PI) * 0.35);
                case NOISE -> noiseNow * 0.6F;
            };
        }
    }

    private final Voice[] voices = new Voice[VOICES];
    private final byte[] recorded = new byte[KEPT];
    private int first, count;
    private float held;
    private String rest = "";
    private int most = 8;
    private boolean recordings = true;

    // The packer: every sample is sent as the difference to the one before, in four bits (IMA ADPCM).
    private int guess, index;

    SoundCard() {
        for (int i = 0; i < VOICES; i++) voices[i] = new Voice();
    }

    /** Which card this is. */
    synchronized void fit(Part card) {
        most = card == Part.CREEPTIVE_NOTEBLASTER_32 ? 16 : 8;
        recordings = card != Part.ADLITH_MUSIC;
    }

    synchronized void command(byte[] bytes) {
        final String text = rest + new String(bytes, StandardCharsets.US_ASCII);
        final int end = text.lastIndexOf('\n') + 1;
        rest = text.length() - end > 200 ? "" : text.substring(end);
        for (String line : text.substring(0, end).split("\n")) {
            try {
                command(line.trim().split(" +"));
            } catch (IllegalArgumentException | ArrayIndexOutOfBoundsException ignored) {
                // The card does nothing with a line it doesn't know.
            }
        }
    }

    private void command(String[] word) {
        if (word[0].equals("quiet")) {
            for (Voice voice : voices) voice.held = false;
            count = 0;
            return;
        }
        final int number = Integer.parseInt(word[1]);
        if (number >= most) return;
        final Voice voice = voices[number];
        switch (word[0]) {
            case "wave" -> voice.wave = Wave.valueOf(word[2].toUpperCase(Locale.ROOT));
            case "note" -> {
                voice.step = Math.min(0.5, 440 * Math.pow(2, (Double.parseDouble(word[2]) - 69) / 12) / RATE * (voice.wave == Wave.NOISE ? 8 : 1));
                voice.target = Math.clamp(word.length > 3 ? Integer.parseInt(word[3]) : 80, 0, 100) / 100F;
                voice.held = true;
            }
            case "off" -> voice.held = false;
            default -> {}
        }
    }

    synchronized void record(byte[] bytes) {
        for (byte b : bytes) {
            if (count == KEPT) return;
            recorded[(first + count++) % KEPT] = b;
        }
    }

    /** How many bytes of recorded sound still fit. */
    synchronized int free() {
        return KEPT - count;
    }

    synchronized void silence() {
        for (int i = 0; i < VOICES; i++) voices[i] = new Voice();
        count = 0;
        held = 0;
        rest = "";
    }

    /** What the speaker does in one tick, packed for {@link #unpack}, or null when it is silent. */
    synchronized byte[] tick() {
        boolean silent = count == 0;
        for (Voice voice : voices) silent &= !voice.held && voice.loud < 0.002F || voice.held && voice.target < 0.002F && voice.loud < 0.002F;
        if (silent) {
            guess = index = 0;
            return null;
        }
        final byte[] packed = new byte[3 + TICK / 2];
        packed[0] = (byte) guess;
        packed[1] = (byte) (guess >> 8);
        packed[2] = (byte) index;
        for (int i = 0; i < TICK / 2 * 2; i++) {
            if ((i & 1) == 0) {
                if (count > 0) {
                    held = recordings ? (recorded[first] & 255) / 128F - 1 : 0;
                    first = (first + 1) % KEPT;
                    count--;
                } else held *= 0.9F;
            }
            float sum = held;
            for (Voice voice : voices) if (voice.held || voice.loud > 0.001F) sum += voice.next() * 0.4F;
            final int nibble = pack((int) (Math.clamp(sum, -1, 1) * 30000));
            packed[3 + i / 2] |= (byte) (nibble << (i & 1) * 4);
        }
        return packed;
    }

    private static final int[] STEPS = new int[89], MOVES = {-1, -1, -1, -1, 2, 4, 6, 8};

    static {
        double step = 7;
        for (int i = 0; i < STEPS.length; i++) {
            STEPS[i] = (int) step;
            step = Math.max(step * 1.1, step + 1);
        }
    }

    /** Packs any sound for {@link #unpack}, such as that of a radio. */
    public static final class Packer {
        private final SoundCard state = new SoundCard();

        /** One tick at half the rate, which is what radios have. Loud is from 0 to 1. */
        public byte[] pack(short[] samples, double loud) {
            final byte[] packed = new byte[3 + TICK / 2];
            packed[0] = (byte) state.guess;
            packed[1] = (byte) (state.guess >> 8);
            packed[2] = (byte) state.index;
            for (int i = 0; i < TICK / 2 * 2; i++) {
                final int at = i / 2, next = Math.min(at + 1, samples.length - 1);
                final double sample = (i & 1) == 0 ? samples[at] : (samples[at] + samples[next]) / 2.0;
                packed[3 + i / 2] |= (byte) (state.pack((int) (sample * loud)) << (i & 1) * 4);
            }
            return packed;
        }
    }

    private int pack(int sample) {
        final int step = STEPS[index];
        final int off = sample - guess;
        final int nibble = Math.min(7, Math.abs(off) * 4 / step) | (off < 0 ? 8 : 0);
        guess = follow(guess, index, nibble);
        index = Math.clamp(index + MOVES[nibble & 7], 0, STEPS.length - 1);
        return nibble;
    }

    private static int follow(int guess, int index, int nibble) {
        final int move = STEPS[index] * ((nibble & 7) * 2 + 1) / 8;
        return Math.clamp((nibble & 8) == 0 ? guess + move : guess - move, -32768, 32767);
    }

    /** The samples of one tick. */
    public static short[] unpack(byte[] packed) {
        final short[] samples = new short[(packed.length - 3) * 2];
        int guess = (short) (packed[0] & 255 | packed[1] << 8), index = Math.clamp(packed[2], 0, STEPS.length - 1);
        for (int i = 0; i < samples.length; i++) {
            final int nibble = packed[3 + i / 2] >> (i & 1) * 4 & 15;
            guess = follow(guess, index, nibble);
            index = Math.clamp(index + MOVES[nibble & 7], 0, STEPS.length - 1);
            samples[i] = (short) guess;
        }
        return samples;
    }
}
