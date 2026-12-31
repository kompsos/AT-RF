package kompsos.atrf.radio;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** Sends text and photos through the air without the game. */
class RadioTest {
    private static final Air.Land OPEN = (a, b, khz) -> 0;
    private static final Air.Antenna HERE = new Air.Antenna("world", 0, 80, 0, 0, Double.NaN);

    private static Air.Antenna away(double x) {
        return new Air.Antenna("world", x, 80, 0, 0, Double.NaN);
    }

    private static String text(double distance, Air.Mode mode, String text) {
        final Air air = new Air();
        final Random random = new Random(4);
        final Teletype.Sender sender = new Teletype.Sender();
        final Teletype.Receiver receiver = new Teletype.Receiver();
        final StringBuilder heard = new StringBuilder();
        sender.send(text);
        for (int tick = 0; tick < 2000; tick++) {
            final short[] sound = sender.tick();
            if (sound != null) air.send(tick, new Air.Emission(HERE, 7000, mode, 10, new Air.Burst(sound), null));
            heard.append(receiver.hear(air.listen(tick, away(distance), 7000, mode, OPEN, random).sound()));
        }
        return heard.toString();
    }

    private static final String WORDS = "HELLO FROM THE MINE, LEVEL 12. 73 DE KOMPSOS\nSEND 64 TORCHES AND BREAD!\n";

    @Test
    void textArrives() {
        assertEquals(WORDS, text(100, Air.Mode.AM, WORDS));
        assertEquals(WORDS, text(100, Air.Mode.FM, WORDS));
        assertEquals(WORDS, text(1000, Air.Mode.AM, WORDS));
        final String weak = text(14000, Air.Mode.AM, WORDS);
        System.out.println("weak: " + weak.replace('\n', '|'));
        assertNotEquals(WORDS, weak);
        final String none = text(1_000_000, Air.Mode.AM, WORDS);
        System.out.println("only noise: " + none.replace('\n', '|'));
        assertTrue(none.length() < 12);
    }

    static Picture sample() {
        final Picture picture = new Picture();
        for (int y = 0; y < Picture.HEIGHT; y++) for (int x = 0; x < Picture.WIDTH; x++) {
            picture.set(x, y, y < 60 ? x * 255 / 159 << 16 | y * 4 << 8 | 128 : (x / 20 & 1) == 0 ? 0xE0D040 : 0x2050B0);
        }
        return picture;
    }

    private static double difference(Picture a, Picture b) {
        double sum = 0;
        for (int i = 0; i < Picture.BYTES; i++) sum += Math.abs((a.rgb[i] & 255) - (b.rgb[i] & 255));
        return sum / Picture.BYTES;
    }

    private static Picture photo(double distance, Picture picture) {
        final Air air = new Air();
        final Random random = new Random(4);
        final SlowScan.Sender sender = new SlowScan.Sender(picture);
        final SlowScan.Receiver receiver = new SlowScan.Receiver();
        boolean ready = false;
        for (int tick = 0; tick < SlowScan.TICKS + 20; tick++) {
            final short[] sound = sender.tick();
            if (sound != null) air.send(tick, new Air.Emission(HERE, 7000, Air.Mode.AM, 10, new Air.Burst(sound), null));
            ready |= receiver.hear(air.listen(tick, away(distance), 7000, Air.Mode.AM, OPEN, random).sound());
        }
        assertTrue(ready || distance > 5000);
        return receiver.picture();
    }

    @Test
    void photosArrive() throws java.io.IOException {
        final Picture picture = sample();
        for (int distance : new int[]{50, 1000, 4000}) {
            final Picture there = photo(distance, picture);
            assertNotNull(there);
            System.out.println("photo over " + distance + " blocks is off by " + difference(picture, there));
            save(there, "photo-" + distance);
            assertTrue(difference(picture, there) < (distance < 100 ? 14 : distance < 2000 ? 20 : 60));
        }
        assertEquals(picture, Picture.unpack(picture.pack(8)));
    }

    private static void save(Picture picture, String name) throws java.io.IOException {
        final var image = new java.awt.image.BufferedImage(Picture.WIDTH, Picture.HEIGHT, java.awt.image.BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < Picture.HEIGHT; y++) for (int x = 0; x < Picture.WIDTH; x++) image.setRGB(x, y, picture.get(x, y));
        final var file = new java.io.File("build/radio/" + name + ".png");
        file.getParentFile().mkdirs();
        javax.imageio.ImageIO.write(image, "png", file);
    }

    @Test
    void beamsAndTuning() {
        final Air.Antenna beam = new Air.Antenna("world", 0, 80, 0, 9, -90); // Looks east.
        assertEquals(9, beam.toward(away(500), 7_000), 0.01);
        assertTrue(beam.toward(new Air.Antenna("world", -500, 80, 0, 0, Double.NaN), 14_000) < -10);
        final Air air = new Air();
        air.send(5, new Air.Emission(HERE, 7000, Air.Mode.AM, 10, new Air.Burst(new Tone().tick(700)), null));
        assertTrue(air.listen(6, away(200), 7001, Air.Mode.AM, OPEN, new Random(1)).strength() > 20);
        assertTrue(air.listen(6, away(200), 7010, Air.Mode.AM, OPEN, new Random(1)).strength() < Air.AUDIBLE);
        assertTrue(air.listen(7, away(200), 7000, Air.Mode.AM, OPEN, new Random(1)).strength() < 0);
    }

    /** A picture of a video survives its packing, and stays small enough for the network. */
    @Test
    void video() {
        final Picture picture = new Picture();
        for (int y = 0; y < Picture.HEIGHT; y++) for (int x = 0; x < Picture.WIDTH; x++) picture.set(x, y, x * 255 / 159 << 16 | y * 2 << 8 | 90);
        final byte[] packed = new Frame(picture).packed();
        final Picture back = Frame.unpack(packed).picture;
        for (int y = 0; y < Picture.HEIGHT; y++) for (int x = 0; x < Picture.WIDTH; x++) for (int s = 0; s <= 16; s += 8) {
            assertTrue(Math.abs((picture.get(x, y) >> s & 255) - (back.get(x, y) >> s & 255)) < 16, "dot " + x + " " + y);
        }
        final java.util.Random random = new java.util.Random(1);
        for (int y = 0; y < Picture.HEIGHT; y++) for (int x = 0; x < Picture.WIDTH; x++) picture.set(x, y, random.nextInt(0x1000000));
        assertTrue(new Frame(picture).packed().length < 32_000);
        assertNull(Frame.unpack(new byte[]{1, 2, 3}));
    }

    @Test
    void antennasHaveTheirOwnFrequencies() {
        final Air.Pattern dipole = new Air.Pattern(3, 6500, 30_000, 45, 20, true), dish = new Air.Pattern(18, 450_000, 3_000_000, 14, 32, false);
        final Air.Antenna here = new Air.Antenna("world", 0, 80, 0, 0, 0, dipole), there = new Air.Antenna("world", 0, 80, 500, 0, 180, dish);
        assertEquals(3, here.toward(there, 14_000), 1e-6);
        assertEquals(-3, here.toward(there, 60_000), 1e-6); // One octave too high
        assertEquals(3, new Air.Antenna("world", 0, 80, 1000, 0, 0, dipole).toward(there, 14_000), 1e-6); // To its back
        assertEquals(-17, new Air.Antenna("world", 500, 80, 500, 0, 0, dipole).toward(there, 14_000), 1e-6); // To its side
        assertEquals(18, there.toward(here, 600_000), 1e-6);
        assertEquals(-14, new Air.Antenna("world", 0, 80, 500, 0, 0, dish).toward(here, 600_000), 1e-6);
        assertEquals(-2, there.toward(here, 7_000), 1e-6);
    }

    @Test
    void morseIsRead() {
        assertEquals('A', Morse.letter(".-"));
        assertEquals('0', Morse.letter("-----"));
        assertEquals('=', Morse.letter("-...-"));
        assertEquals('*', Morse.letter("........"));
    }

    /** High tones only come out of the best receivers, and nothing changes for text and photos. */
    @Test
    void goodReceiversHearMore() {
        final short[] fine = new short[Tone.TICK * 2];
        for (int i = 0; i < fine.length; i++) fine[i] = (short) (Math.sin(2 * Math.PI * 8000 * i / (Tone.RATE * 2)) * 16_000);
        final Air air = new Air();
        air.send(1, new Air.Emission(HERE, 145_000, Air.Mode.FM, 10, Air.Burst.fine(fine), null));
        final Air.Reception best = air.listen(2, away(100), 145_000, Air.Mode.FM, OPEN, new Random(1), Quality.CLEAR);
        final Air.Reception other = air.listen(2, away(100), 145_000, Air.Mode.FM, OPEN, new Random(1), Quality.CLEAN);
        assertNull(other.fine());
        assertArrayEquals(other.sound(), best.sound());
        double off = 0, power = 0;
        for (int i = 0; i < fine.length; i++) {
            off += Math.pow(best.fine()[i] / 0.9 - fine[i], 2);
            power += Math.pow(fine[i], 2);
        }
        assertTrue(off < power / 100, "off by " + off / power);

        // A tone without high ones is as before for everybody.
        air.send(3, new Air.Emission(HERE, 145_000, Air.Mode.FM, 10, new Air.Burst(new Tone().tick(700)), null));
        assertNull(air.listen(4, away(100), 145_000, Air.Mode.FM, OPEN, new Random(1), Quality.CLEAR).fine());
    }

    /** The glass of a television is softer than the picture, but as bright and with the same things at the same places. */
    @Test
    void glassIsSoft() {
        final Picture picture = new Picture();
        for (int y = 0; y < Picture.HEIGHT; y++) for (int x = 0; x < Picture.WIDTH; x++) picture.set(x, y, x < 80 ? 0xE0E0E0 : y < 60 ? 0xC02020 : 0x101010);
        final int[] glass = new int[Tv.GLASS_WIDTH * Tv.GLASS_HEIGHT];
        final long start = System.nanoTime();
        for (int i = 0; i < 100; i++) Tv.glass(picture, 0.5, new Random(i), glass);
        System.out.println("glass takes " + (System.nanoTime() - start) / 100_000 / 1000.0 + " ms");
        assertEquals(200, green(glass, 20, 70, 20, 90), 25);
        assertEquals(24, green(glass, 100, 150, 70, 100), 12);
        final int edge = glass[180 * Tv.GLASS_WIDTH + 161] >> 8 & 255;
        assertTrue(edge > 40 && edge < 200, "the edge is " + edge);
        final int red = glass[60 * Tv.GLASS_WIDTH + 240];
        assertTrue((red >> 16) > 2 * (red >> 8 & 255), "not red: " + Integer.toHexString(red));
    }

    private static double green(int[] glass, int x0, int x1, int y0, int y1) {
        double sum = 0;
        for (int y = y0 * 2; y < y1 * 2; y++) for (int x = x0 * 2; x < x1 * 2; x++) sum += glass[y * Tv.GLASS_WIDTH + x] >> 8 & 255;
        return sum / ((y1 - y0) * (x1 - x0) * 4);
    }
}
