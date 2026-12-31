package kompsos.atrf.client;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** What happens to files before they go on a disc. The sounds are 440 Hz on the left and noise on the right, made with ffmpeg. */
class ConverterTest {
    @TempDir
    Path dir;

    private Path sound(String name) throws IOException {
        final Path file = dir.resolve(name);
        try (var in = getClass().getResourceAsStream("/sounds/" + name)) {
            Files.write(file, in.readAllBytes());
        }
        return file;
    }

    private static short[] samples(byte[] wav) {
        final short[] all = new short[(wav.length - 44) / 2];
        ByteBuffer.wrap(wav, 44, all.length * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(all);
        return all;
    }

    @Test
    void soundComesOutTheSame() throws IOException {
        final short[] wav = samples(Converter.convert(sound("a.wav"), 1 << 30).data());
        assertEquals(0.4 * Converter.RATE, wav.length, 3);
        for (String name : List.of("a.flac", "a24.flac", "a.ogg")) {
            final Converter.Ready ready = Converter.convert(sound(name), 1 << 30);
            assertEquals(name.replaceAll("\\..*", ".wav"), ready.name());
            final short[] other = samples(ready.data());
            assertEquals(wav.length, other.length, name.endsWith("ogg") ? 600 : 1, name);
            double off = 0, power = 0;
            for (int i = 0; i < Math.min(wav.length, other.length); i++) {
                off += Math.pow(wav[i] - other[i], 2);
                power += Math.pow(wav[i], 2);
            }
            assertTrue(off < power * (name.endsWith("ogg") ? 0.05 : 1e-4), name + " is off by " + off / power);
        }
        assertNotNull(Converter.convert(sound("mono.flac"), 1 << 30));
        // It gives up as little as it has to when there is less room.
        final int full = wav.length;
        for (int[] fit : new int[][]{{full * 2 + 2000, 44_100, 16}, {full + 2000, 22_050, 16}, {full / 2 + 2000, 11_025, 16}, {full / 4 + 1000, 11_025, 8}}) {
            final byte[] small = Converter.convert(sound("a.flac"), fit[0]).data();
            final ByteBuffer head = ByteBuffer.wrap(small).order(ByteOrder.LITTLE_ENDIAN);
            assertEquals(fit[1], head.getInt(24));
            assertEquals(fit[2], head.getShort(34));
            assertTrue(small.length <= fit[0]);
            assertEquals(0.4, (small.length - 44) / (fit[1] * fit[2] / 8.0), 0.001);
        }
    }

    /** A tone keeps its place and strength at every rate, and one that is too high for the new rate goes away. */
    @Test
    void ratesChangeCleanly() throws IOException {
        for (int from : new int[]{8000, 22_050, 32_000, 44_100, 48_000, 96_000}) for (int halved = 0; halved < 3; halved++) {
            final int top = from >= 44_100 ? 44_100 : from >= 22_050 ? 22_050 : 11_025, rate = Math.max(11_025, top >> halved);
            for (int hertz : new int[]{1000, 7000}) {
                if (hertz * 2 >= from) continue;
                final Converter.Mix mix = new Converter.Mix(rate * 2L + 2000);
                for (int i = 0; i < from; i++) mix.add(0.5 * Math.sin(2 * Math.PI * hertz * i / from), from);
                final short[] all = samples(mix.file());
                assertEquals(rate, mix.rate());
                assertEquals(rate, all.length, 2);
                final boolean gone = hertz * 2 > rate;
                double off = 0, power = 0;
                for (int i = 200; i < all.length - 200; i++) {
                    final double right = 32767 * 0.5 * Math.sin(2 * Math.PI * hertz * i / rate);
                    off += Math.pow(all[i] - (gone ? 0 : right), 2);
                    power += right * right;
                }
                final double decibels = 10 * Math.log10(power / off);
                assertTrue(decibels > 45, from + " to " + rate + ", " + hertz + " Hz: " + decibels);
            }
        }
    }

    /** An MP3 starts a little later than what it was made from, so the best match counts. */
    @Test
    void mp3SoundsTheSame() throws IOException {
        for (String name : List.of("a.mp3", "low.mp3")) {
            final Converter.Ready ready = Converter.convert(sound(name), 1 << 30);
            assertEquals(name.replace("mp3", "wav"), ready.name());
            final short[] other = samples(ready.data());
            final int rate = ByteBuffer.wrap(ready.data()).order(ByteOrder.LITTLE_ENDIAN).getInt(24); // low.mp3 has no high rate to begin with.
            final byte[] same = Converter.convert(sound("a.wav"), (long) (0.4 * rate * 2) + 2000).data();
            assertEquals(rate, ByteBuffer.wrap(same).order(ByteOrder.LITTLE_ENDIAN).getInt(24));
            final short[] wav = samples(same);
            double best = 1;
            for (int late = 0; late < 6000; late++) {
                double both = 0, one = 0, two = 0;
                for (int i = 0; i < wav.length && i + late < other.length; i++) {
                    both += wav[i] * (double) other[i + late];
                    one += wav[i] * (double) wav[i];
                    two += other[i + late] * (double) other[i + late];
                }
                best = Math.min(best, 1 - both / Math.sqrt(one * two));
            }
            assertTrue(best < 0.1, name + " is off by " + best);
        }
    }

    @Test
    void picturesGetSmaller() throws IOException {
        for (String kind : List.of("png", "jpg", "bmp")) {
            final Path file = dir.resolve("big." + kind);
            ImageIO.write(new BufferedImage(3000, 1000, BufferedImage.TYPE_INT_RGB), kind, file.toFile());
            final Converter.Ready ready = Converter.convert(file, 1 << 30);
            final BufferedImage image = ImageIO.read(new ByteArrayInputStream(ready.data()));
            assertEquals("640x213", image.getWidth() + "x" + image.getHeight());
        }
        final Path small = dir.resolve("small.png");
        ImageIO.write(new BufferedImage(100, 100, BufferedImage.TYPE_INT_RGB), "png", small.toFile());
        assertNull(Converter.convert(small, 1 << 30));
        final Path text = Files.writeString(dir.resolve("notes"), "no ending");
        assertNull(Converter.convert(text, 1 << 30));
    }

    /** Damaged files give an ordinary error at most. */
    @Test
    void damagedFilesDoNoHarm() throws IOException {
        final Random random = new Random(5);
        for (String name : List.of("a.flac", "mono.flac", "a.ogg", "a.wav", "a.mp3", "low.mp3")) {
            final byte[] good = Files.readAllBytes(sound(name));
            for (int round = 0; round < 60; round++) {
                final byte[] bad = round % 3 == 0 ? java.util.Arrays.copyOf(good, random.nextInt(good.length)) : good.clone();
                for (int i = 0; i < 1 + round && bad.length > 0; i++) bad[random.nextInt(round % 2 == 0 ? bad.length : Math.min(bad.length, 200))] = (byte) random.nextInt();
                final Path file = Files.write(dir.resolve("bad-" + name), bad);
                assertTimeoutPreemptively(java.time.Duration.ofSeconds(20), () -> {
                    try {
                        Converter.convert(file, 1 << 30);
                    } catch (IOException expected) {
                        // Shown to the player as a file that can't be read.
                    }
                });
            }
        }
    }
}
