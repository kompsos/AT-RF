package kompsos.atrf.client;

import net.minecraft.client.sounds.JOrbisAudioStream;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.Locale;

/**
 * Makes files that a player picked fit for the computers of the game: sound becomes a WAV file at the speed of their sound cards,
 * and large pictures get the size of their screens. This runs in the player's own game, before anything is sent.
 */
final class Converter {
    static final int RATE = 11025, WIDE = 640, HIGH = 480;
    /** Nothing larger is taken into memory. */
    private static final long MOST = 300L << 20;
    private static final long MOST_DOTS = 120_000_000;
    /** Samples of a sound that may come out, which is about three hours. */
    private static final int LONGEST = RATE * 60 * 180;

    /** A file under the name that it gets. */
    record Ready(String name, byte[] data) {}

    private Converter() {}

    /**
     * Returns null when the file can go as it is.
     *
     * @param room free bytes on the disc
     */
    static Ready convert(Path file, long room) throws IOException {
        final String name = file.getFileName().toString(), end = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        if (Files.size(file) > MOST) return null;
        final byte[] data;
        switch (end) {
            case "mp3", "ogg", "flac", "wav" -> {
                final byte[] all = Files.readAllBytes(file);
                final Mix mix = new Mix();
                if (end.equals("ogg")) ogg(all, mix);
                else if (end.equals("mp3")) Mp3.read(all, mix::floats);
                else if (end.equals("flac")) Flac.read(all, mix::block);
                else if (!wav(all, mix)) return null;
                data = mix.file(room);
                if (end.equals("wav") && data.length >= all.length) return null;
                return new Ready(renamed(name, "wav"), data);
            }
            case "png", "jpg", "jpeg", "bmp", "gif" -> {
                return picture(file, name, end.startsWith("jp") ? "jpg" : "png");
            }
            default -> {
                return null;
            }
        }
    }

    private static String renamed(String name, String end) {
        return name.substring(0, name.lastIndexOf('.') + 1) + end;
    }

    // ---------------------------------------------------------------- sound

    /** Mixes all channels into one and changes the speed, with the mean of everything that falls on one sample. */
    static final class Mix {
        private short[] out = new short[RATE * 60];
        private int count, parts;
        private long tick;
        private double sum, last;

        void add(double value, int rate) {
            sum += value;
            parts++;
            for (tick += RATE; tick >= rate; tick -= rate) {
                if (parts > 0) last = sum / parts;
                sum = parts = 0;
                if (count >= LONGEST) return;
                if (count == out.length) out = java.util.Arrays.copyOf(out, count * 2);
                out[count++] = (short) Math.clamp(Math.round(last * 32767), -32768, 32767);
            }
        }

        void block(int[][] channels, int length, int rate, int bits) {
            final double full = (double) channels.length * (1L << bits - 1);
            for (int i = 0; i < length; i++) {
                long all = 0;
                for (int[] channel : channels) all += channel[i];
                add(all / full, rate);
            }
        }

        boolean floats(float[] samples, int length, int channels, int rate) {
            for (int i = 0; i < length; i++) {
                float all = 0;
                for (int c = 0; c < channels; c++) all += samples[i * channels + c];
                add(all / channels, rate);
            }
            return count < LONGEST;
        }

        /** The whole WAV file. It gets 8 bits when it doesn't fit otherwise. */
        byte[] file(long room) throws IOException {
            if (count == 0) throw new IOException("There is no sound in it");
            final int bytes = count * 2L + 1024 > room ? 1 : 2;
            final ByteBuffer to = ByteBuffer.allocate(44 + count * bytes).order(ByteOrder.LITTLE_ENDIAN);
            to.put("RIFF".getBytes()).putInt(36 + count * bytes).put("WAVEfmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 1)
                    .putInt(RATE).putInt(RATE * bytes).putShort((short) bytes).putShort((short) (8 * bytes)).put("data".getBytes()).putInt(count * bytes);
            for (int i = 0; i < count; i++) {
                if (bytes == 2) to.putShort(out[i]);
                else to.put((byte) ((out[i] >> 8) + 128));
            }
            return to.array();
        }
    }

    private static void ogg(byte[] all, Mix mix) throws IOException {
        try (JOrbisAudioStream in = new JOrbisAudioStream(new ByteArrayInputStream(all))) {
            final int channels = in.getFormat().getChannels(), rate = (int) in.getFormat().getSampleRate();
            final float[] sum = new float[1];
            final int[] have = new int[1];
            final it.unimi.dsi.fastutil.floats.FloatConsumer each = value -> {
                sum[0] += value;
                if (++have[0] < channels) return;
                mix.add(sum[0] / channels, rate);
                sum[0] = have[0] = 0;
            };
            while (in.readChunk(each)) if (mix.count >= LONGEST) break;
        } catch (RuntimeException e) {
            throw new IOException("Damaged OGG file", e);
        }
    }

    /** Returns false for a kind that is packed in some other way, which goes as it is. */
    private static boolean wav(byte[] all, Mix mix) {
        final ByteBuffer in = ByteBuffer.wrap(all).order(ByteOrder.LITTLE_ENDIAN);
        if (all.length < 44 || in.getInt(0) != 0x46464952 || in.getInt(8) != 0x45564157) return false;
        int kind = 0, channels = 0, rate = 0, bits = 0;
        for (long at = 12; at + 8 <= all.length; ) {
            final int what = in.getInt((int) at), start = (int) at + 8;
            final long size = in.getInt((int) at + 4) & 0xFFFFFFFFL;
            if (what == 0x20746D66 && start + 16 <= all.length) {
                kind = in.getShort(start) & 0xFFFF;
                channels = in.getShort(start + 2);
                rate = in.getInt(start + 4);
                bits = in.getShort(start + 14);
                if (kind == 0xFFFE && start + 26 <= all.length) kind = in.getShort(start + 24) & 0xFFFF;
            } else if (what == 0x61746164) {
                if (channels < 1 || channels > 16 || rate < 1000 || !(kind == 1 && (bits == 8 || bits == 16 || bits == 24 || bits == 32) || kind == 3 && bits == 32)) return false;
                final int wide = bits / 8, step = wide * channels;
                final long end = Math.min(all.length, start + size);
                for (int i = start; i + step <= end; i += step) {
                    double sum = 0;
                    for (int c = 0; c < channels; c++) {
                        final int p = i + c * wide;
                        sum += kind == 3 ? in.getFloat(p) : bits == 8 ? ((all[p] & 0xFF) - 128) / 128.0 : bits == 16 ? in.getShort(p) / 32768.0
                                : bits == 24 ? ((all[p + 2] << 16) | (all[p + 1] & 0xFF) << 8 | all[p] & 0xFF) / 8388608.0 : in.getInt(p) / 2147483648.0;
                    }
                    mix.add(sum / channels, rate);
                }
                return mix.count > 0;
            }
            at = start + size + (size & 1);
        }
        return false;
    }

    // ---------------------------------------------------------------- pictures

    private static Ready picture(Path file, String name, String kind) throws IOException {
        try (ImageInputStream in = ImageIO.createImageInputStream(file.toFile())) {
            final Iterator<ImageReader> readers = in == null ? java.util.Collections.emptyIterator() : ImageIO.getImageReaders(in);
            if (!readers.hasNext()) return null;
            final ImageReader reader = readers.next();
            try {
                reader.setInput(in);
                final int wide = reader.getWidth(0), high = reader.getHeight(0);
                if (wide <= WIDE && high <= HIGH) return null;
                if ((long) wide * high > MOST_DOTS) throw new IOException("The picture is too large");
                return new Ready(renamed(name, kind), smaller(reader.read(0), kind));
            } finally {
                reader.dispose();
            }
        } catch (RuntimeException e) {
            throw new IOException("Damaged picture", e);
        }
    }

    /** Halves it as long as that is possible, so that every dot counts, and then goes to the exact size. */
    private static byte[] smaller(BufferedImage image, String kind) throws IOException {
        final double scale = Math.min((double) WIDE / image.getWidth(), (double) HIGH / image.getHeight());
        final int wide = Math.max(1, (int) Math.round(image.getWidth() * scale)), high = Math.max(1, (int) Math.round(image.getHeight() * scale));
        BufferedImage now = image;
        do {
            final int w = Math.max(wide, now.getWidth() / 2), h = Math.max(high, now.getHeight() / 2);
            final BufferedImage next = new BufferedImage(w, h, kind.equals("jpg") ? BufferedImage.TYPE_INT_RGB : BufferedImage.TYPE_INT_ARGB);
            final var g = next.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(now, 0, 0, w, h, null);
            g.dispose();
            now = next;
        } while (now.getWidth() > wide || now.getHeight() > high);
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (!ImageIO.write(now, kind, out)) throw new IOException("Could not write the picture");
        return out.toByteArray();
    }
}
