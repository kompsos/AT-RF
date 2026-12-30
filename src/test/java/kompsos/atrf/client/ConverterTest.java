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
        assertEquals(44 + wav.length, Converter.convert(sound("a.flac"), 6000).data().length, 1); // 8 bits when there is little room.
    }

    /** An MP3 starts a little later than what it was made from, so the best match counts. */
    @Test
    void mp3SoundsTheSame() throws IOException {
        final short[] wav = samples(Converter.convert(sound("a.wav"), 1 << 30).data());
        for (String name : List.of("a.mp3", "low.mp3")) {
            final Converter.Ready ready = Converter.convert(sound(name), 1 << 30);
            assertEquals(name.replace("mp3", "wav"), ready.name());
            final short[] other = samples(ready.data());
            double best = 1;
            for (int late = 0; late < 1500; late++) {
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
