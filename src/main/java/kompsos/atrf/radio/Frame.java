package kompsos.atrf.radio;

import java.io.ByteArrayOutputStream;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/** One picture of a video. Everyone who gets the same picture gets the same object, so it is packed only once. */
public final class Frame {
    private static final int WIDE = Picture.WIDTH, HIGH = Picture.HEIGHT, DOTS = WIDE * HIGH, COLORS = DOTS / 4, SIZE = DOTS + COLORS * 2;
    /** More than a packed picture ever needs. */
    public static final int MOST_PACKED = SIZE + 200;

    public final Picture picture;
    private byte[] packed;

    public Frame(Picture picture) {
        this.picture = picture;
    }

    /** As in real television, the brightness is sharp and the color isn't. */
    public synchronized byte[] packed() {
        if (packed != null) return packed;
        final byte[] parts = new byte[SIZE];
        final int[] blue = new int[COLORS], red = new int[COLORS];
        for (int y = 0; y < HIGH; y++) {
            int last = 0;
            for (int x = 0; x < WIDE; x++) {
                final int c = picture.get(x, y), r = c >> 16, g = c >> 8 & 255, b = c & 255;
                final int light = (r * 77 + g * 150 + b * 29) >> 8, i = y / 2 * (WIDE / 2) + x / 2;
                blue[i] += b - light;
                red[i] += r - light;
                final int step = light >> 2;
                parts[y * WIDE + x] = (byte) (step - last);
                last = step;
            }
        }
        for (int i = 0; i < COLORS; i++) {
            final boolean first = i % (WIDE / 2) == 0;
            parts[DOTS + i] = (byte) ((blue[i] >> 5) - (first ? 0 : blue[i - 1] >> 5));
            parts[DOTS + COLORS + i] = (byte) ((red[i] >> 5) - (first ? 0 : red[i - 1] >> 5));
        }
        final Deflater deflater = new Deflater(Deflater.BEST_SPEED);
        deflater.setInput(parts);
        deflater.finish();
        final ByteArrayOutputStream out = new ByteArrayOutputStream(DOTS / 3);
        final byte[] buffer = new byte[8192];
        while (!deflater.finished()) out.write(buffer, 0, deflater.deflate(buffer));
        deflater.end();
        return packed = out.toByteArray();
    }

    /** The picture, or null when these bytes are something else. */
    public static Frame unpack(byte[] packed) {
        final Inflater inflater = new Inflater();
        final byte[] parts = new byte[SIZE];
        try {
            inflater.setInput(packed);
            for (int at = 0; at < SIZE; ) {
                final int n = inflater.inflate(parts, at, SIZE - at);
                if (n == 0) return null;
                at += n;
            }
        } catch (DataFormatException e) {
            return null;
        } finally {
            inflater.end();
        }
        for (int i = 0; i < SIZE; i++) {
            final boolean first = i < DOTS ? i % WIDE == 0 : (i - DOTS) % (WIDE / 2) == 0;
            if (!first) parts[i] += parts[i - 1];
        }
        final Picture picture = new Picture();
        for (int y = 0; y < HIGH; y++) for (int x = 0; x < WIDE; x++) {
            final int light = (parts[y * WIDE + x] << 2) + 2, i = DOTS + y / 2 * (WIDE / 2) + x / 2;
            final int b = parts[i] * 8 + 4, r = parts[i + COLORS] * 8 + 4;
            picture.set(x, y, clamp(light + r) << 16 | clamp(light - (r * 77 + b * 29) / 150) << 8 | clamp(light + b));
        }
        final Frame frame = new Frame(picture);
        frame.packed = packed;
        return frame;
    }

    private static int clamp(int c) {
        return Math.clamp(c, 0, 255);
    }
}
