package kompsos.atrf.vm;

import kompsos.atrf.radio.Quality;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** How sound cards turn recordings into what players hear. */
class SoundCardTest {
    private static double tone(double hertz, double second) {
        return Math.sin(2 * Math.PI * hertz * second) * 0.6;
    }

    /** Decibels of a tone above everything that isn't the tone, whatever its loudness and delay. */
    static double clean(short[] all, int from, int to, double hertz, double rate) {
        double s = 0, c = 0, power = 0, ss = 0, cc = 0, sc = 0;
        for (int i = from; i < to; i++) {
            final double at = 2 * Math.PI * hertz * i / rate, sin = Math.sin(at), cos = Math.cos(at);
            s += all[i] * sin;
            c += all[i] * cos;
            ss += sin * sin;
            cc += cos * cos;
            sc += sin * cos;
            power += (double) all[i] * all[i];
        }
        final double a = (s * cc - c * sc) / (ss * cc - sc * sc), b = (c * ss - s * sc) / (ss * cc - sc * sc), of = a * s + b * c;
        return 10 * Math.log10(of / (power - of));
    }

    private static short[] play(SoundCard card, double hertz, boolean old, int length) {
        card.fit(fitted);
        final int rate = old ? 11_025 : card.rate(), count = rate;
        final byte[] bytes = new byte[old ? count : count * 2];
        for (int i = 0; i < count; i++) {
            final int sample = (int) (tone(hertz, (double) i / rate) * 32767);
            if (old) bytes[i] = (byte) ((sample >> 8) + 128);
            else {
                bytes[i * 2] = (byte) sample;
                bytes[i * 2 + 1] = (byte) (sample >> 8);
            }
        }
        if (old) card.recordSlow(bytes);
        else { // Cut at an odd place.
            card.record(java.util.Arrays.copyOf(bytes, 1001));
            card.record(java.util.Arrays.copyOfRange(bytes, 1001, bytes.length));
        }
        final SoundCard.Unpacker unpacker = new SoundCard.Unpacker();
        final short[] all = new short[SoundCard.FINE_TICK * 18];
        for (int t = 0; t < 18; t++) {
            final byte[] packed = card.tick();
            assertEquals(length, packed.length);
            assertEquals(SoundCard.TICK, SoundCard.unpack(packed).length);
            System.arraycopy(unpacker.unpack(packed), 0, all, t * SoundCard.FINE_TICK, SoundCard.FINE_TICK);
        }
        return all;
    }

    private static Part fitted;

    @Test
    void betterCardsPlayRecordingsBetter() {
        final double[] clean = new double[2];
        for (Part card : new Part[]{Part.CREEPTIVE_NOTEBLASTER, Part.CREEPTIVE_NOTEBLASTER_32}) {
            fitted = card;
            final boolean best = card == Part.CREEPTIVE_NOTEBLASTER_32;
            final short[] all = play(new SoundCard(), 1000, false, best ? 2204 : 1102);
            final double now = clean(all, 1000, all.length - 1000, 1000, 44_100);
            System.out.println(card + " " + now + " dB");
            assertTrue(now > 34, card + " " + now);
            clean[best ? 1 : 0] = now;
        }
        fitted = Part.CREEPTIVE_NOTEBLASTER_32;
        final short[] high = play(new SoundCard(), 15_000, false, 2204);
        assertTrue(clean(high, 1000, high.length - 1000, 15_000, 44_100) > 30);
    }

    /** Computers whose system wasn't installed again keep their pitch and speed. */
    @Test
    void olderSystemsStillPlay() {
        for (Part card : new Part[]{Part.CREEPTIVE_NOTEBLASTER, Part.CREEPTIVE_NOTEBLASTER_32}) {
            fitted = card;
            final short[] all = play(new SoundCard(), 1000, true, card == Part.CREEPTIVE_NOTEBLASTER_32 ? 2204 : 1102);
            final double now = clean(all, 1000, all.length - 1000, 1000, 44_100);
            System.out.println(card + " with an older system " + now + " dB");
            assertTrue(now > 25, card + " " + now);
        }
    }

    /** A sound with half a sample at its end must not turn the next one into noise. */
    @Test
    void halfASampleHarmsNothing() {
        final SoundCard card = new SoundCard();
        fitted = Part.CREEPTIVE_NOTEBLASTER;
        card.fit(fitted);
        card.record(new byte[2001]);
        for (int i = 0; i < 3000 && card.tick() != null; i++) ;
        assertNull(card.tick());
        final short[] all = play(card, 1000, false, 1102);
        assertTrue(clean(all, 1000, all.length - 1000, 1000, 44_100) > 34);
    }

    @Test
    void theOldestCardPlaysNoRecordings() {
        fitted = Part.ADLITH_MUSIC;
        for (short s : play(new SoundCard(), 1000, false, 554)) assertTrue(Math.abs(s) < 50);
    }

    @Test
    void packetsHaveTheirSizes() {
        final short[] low = new short[551], fine = new short[1102];
        for (int i = 0; i < low.length; i++) low[i] = (short) (tone(1000, i / 11_020.0) * 32767);
        for (int i = 0; i < fine.length; i++) fine[i] = (short) (tone(1000, i / 22_040.0) * 32767);
        final SoundCard.Packer packer = new SoundCard.Packer();
        assertEquals(554, packer.pack(Quality.ROUGH, low, fine, 1).length);
        assertEquals(551, packer.pack(Quality.CLEAN, low, fine, 1).length);
        assertEquals(551, packer.pack(Quality.CLEAR, low, null, 1).length);
        assertEquals(1102, packer.pack(Quality.CLEAR, low, fine, 1).length);
        for (int s = -32_635; s <= 32_635; s += 7) assertEquals(s, SoundCard.stretch(SoundCard.squeeze(s)), 4 + Math.abs(s) / 30.0);
        for (int bad : new int[]{0, 1, 2, 3, 100, 4096}) new SoundCard.Unpacker().unpack(new byte[bad]);
    }
}
