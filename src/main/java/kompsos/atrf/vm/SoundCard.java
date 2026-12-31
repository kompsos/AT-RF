package kompsos.atrf.vm;

import kompsos.atrf.radio.Quality;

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
 * Recorded sound is a stream of samples with 16 bits, {@link #rate} per second. Computers whose system is older send bytes,
 * 11025 per second, with silence at 128.
 */
public final class SoundCard {
    public static final int RATE = 22050, TICK = RATE / 20;
    /** The rate of the best card and of what players hear. Everything else is made fit for it in their game. */
    public static final int FINE = 44100, FINE_TICK = TICK * 2;
    private static final int VOICES = 16, SLOW = 11025;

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
    /** Two seconds of recorded sound. */
    private short[] recorded = new short[0];
    private int rate = RATE, first, count, slowLast;
    private final Samples samples = new Samples();
    private float held, voicesBefore;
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
        rate = card == Part.CREEPTIVE_NOTEBLASTER_32 ? FINE : RATE;
        recorded = new short[card == null ? 0 : rate * 2];
        first = count = 0;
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

    private void keep(int sample) {
        if (count < recorded.length) recorded[(first + count++) % recorded.length] = (short) sample;
    }

    /** Recorded sound from an older system. What lies between two samples is filled in. */
    synchronized void recordSlow(byte[] bytes) {
        final int times = rate / SLOW;
        for (byte b : bytes) {
            final int now = ((b & 255) - 128) * 256;
            for (int i = 1; i <= times; i++) keep(slowLast + (now - slowLast) * i / times);
            slowLast = now;
        }
    }

    synchronized void record(byte[] bytes) {
        samples.read(bytes, this::keep);
    }

    /** Samples of recorded sound in a second. */
    synchronized int rate() {
        return rate;
    }

    /** How many bytes for {@link #record} still fit. */
    synchronized int room() {
        return (recorded.length - count) * 2;
    }

    /** How many bytes for {@link #recordSlow} still fit. */
    synchronized int free() {
        return (recorded.length - count) / (rate / SLOW);
    }

    /** Puts samples of two bytes together, also when they were cut in the middle. */
    static final class Samples {
        private int half = -1;

        void forget() {
            half = -1;
        }

        void read(byte[] bytes, java.util.function.IntConsumer to) {
            for (byte b : bytes) {
                if (half < 0) half = b & 255;
                else {
                    to.accept((short) (half | b << 8));
                    half = -1;
                }
            }
        }
    }

    synchronized void silence() {
        for (int i = 0; i < VOICES; i++) voices[i] = new Voice();
        count = slowLast = 0;
        samples.forget();
        held = voicesBefore = 0;
        rest = "";
    }

    /** What the speaker does in one tick, packed for {@link #unpack}, or null when it is silent. */
    synchronized byte[] tick() {
        boolean silent = count == 0;
        for (Voice voice : voices) silent &= !voice.held && voice.loud < 0.002F || voice.held && voice.target < 0.002F && voice.loud < 0.002F;
        if (silent) {
            guess = index = 0;
            voicesBefore = 0;
            samples.forget(); // The next sound starts anew, also after one that ended in the middle of a sample.
            return null;
        }
        if (recordings) return fine();
        final byte[] packed = new byte[3 + TICK / 2];
        packed[0] = (byte) guess;
        packed[1] = (byte) (guess >> 8);
        packed[2] = (byte) index;
        for (int i = 0; i < TICK / 2 * 2; i++) {
            if ((i & 1) == 0) {
                // It takes recorded sound and plays none of it.
                final int skipped = Math.min(count, 2);
                count -= skipped;
                if (count > 0) first = (first + skipped) % recorded.length;
            }
            final int nibble = pack((int) (Math.clamp(voices(), -1, 1) * 30000));
            packed[3 + i / 2] |= (byte) (nibble << (i & 1) * 4);
        }
        return packed;
    }

    private float voices() {
        float sum = 0;
        for (Voice voice : voices) if (voice.held || voice.loud > 0.001F) sum += voice.next() * 0.4F;
        return sum;
    }

    /** One tick of a card that plays recordings, a byte per sample. Only a recording on the best card needs the high rate. */
    private byte[] fine() {
        final int times = rate == FINE && count > 0 ? 2 : 1;
        final byte[] packed = new byte[TICK * times];
        for (int i = 0; i < packed.length; i += times) {
            final float now = voices();
            for (int part = 1; part <= times; part++) {
                if (count > 0) {
                    held = recorded[first] / 32768F;
                    first = (first + 1) % recorded.length;
                    count--;
                } else held *= 0.95F;
                final float sum = held + voicesBefore + (now - voicesBefore) * part / times;
                packed[i + part - 1] = squeeze((int) (Math.clamp(sum, -1, 1) * 30000));
            }
            voicesBefore = now;
        }
        return packed;
    }

    /**
     * A sample in one byte, with small steps for quiet sounds and large ones for loud sounds (mu-law). This takes twice the
     * room of the four bits below, but adds far less noise.
     */
    static byte squeeze(int sample) {
        final int size = Math.min(Math.abs(sample), 32635) + 132, high = 24 - Integer.numberOfLeadingZeros(size);
        return (byte) ~((sample < 0 ? 128 : 0) | high << 4 | size >> high + 3 & 15);
    }

    static short stretch(byte squeezed) {
        final int b = ~squeezed & 255, size = ((b & 15) * 8 + 132 << (b >> 4 & 7)) - 132;
        return (short) (b > 127 ? -size : size);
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

        /**
         * One tick for something that plays this well.
         *
         * @param fine the same sound at twice the rate, or null when there is none
         */
        public byte[] pack(Quality quality, short[] samples, short[] fine, double loud) {
            if (quality == Quality.ROUGH) return pack(samples, loud);
            final short[] from = quality == Quality.CLEAR && fine != null ? fine : samples;
            final byte[] packed = new byte[from.length];
            for (int i = 0; i < packed.length; i++) packed[i] = squeeze((int) (from[i] * loud));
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

    /** Whether every sample has a byte. How long it is tells which kind of tick it is. */
    private static boolean squeezed(byte[] packed) {
        return packed.length == TICK / 2 || packed.length == TICK || packed.length == FINE_TICK;
    }

    /** The samples of one tick, always at {@link #RATE}. */
    public static short[] unpack(byte[] packed) {
        if (!squeezed(packed)) return unpackSmall(packed);
        final short[] samples = new short[TICK];
        for (int i = 0; i < TICK; i++) {
            samples[i] = packed.length == TICK ? stretch(packed[i])
                    : packed.length == FINE_TICK ? (short) ((stretch(packed[i * 2]) + stretch(packed[i * 2 + 1])) / 2)
                    : (i & 1) == 0 ? stretch(packed[i / 2]) : (short) ((stretch(packed[i / 2]) + stretch(packed[Math.min(i / 2 + 1, packed.length - 1)])) / 2);
        }
        return samples;
    }

    /** Makes ticks of every kind fit for the speakers of a player. One is for one place that sound comes from. */
    public static final class Unpacker {
        private final Doubler low = new Doubler(), high = new Doubler();
        private int before;

        /** The samples of one tick at the rate {@link #FINE}. */
        public short[] unpack(byte[] packed) {
            short[] samples;
            if (squeezed(packed)) {
                samples = new short[packed.length];
                for (int i = 0; i < samples.length; i++) samples[i] = stretch(packed[i]);
            } else samples = unpackSmall(packed);
            if (samples.length != before && samples.length > 0) {
                low.start(samples[0]);
                high.start(samples[0]);
            }
            before = samples.length;
            if (samples.length == TICK / 2) samples = low.twice(samples);
            return samples.length == FINE_TICK ? samples : high.twice(samples);
        }
    }

    /** Doubles the rate with a curve through the four samples around each new one. */
    private static final class Doubler {
        private int a, b, c;

        void start(int sample) {
            a = b = c = sample;
        }

        short[] twice(short[] samples) {
            final short[] all = new short[samples.length * 2];
            for (int i = 0; i < samples.length; i++) {
                final int d = samples[i];
                all[i * 2] = (short) b;
                all[i * 2 + 1] = (short) Math.clamp((9 * (b + c) - a - d) / 16, -32768, 32767);
                a = b;
                b = c;
                c = d;
            }
            return all;
        }
    }

    private static short[] unpackSmall(byte[] packed) {
        if (packed.length < 3) return new short[0];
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
