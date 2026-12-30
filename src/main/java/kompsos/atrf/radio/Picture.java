package kompsos.atrf.radio;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/** A photo or one frame of a video, always of the same size. */
public final class Picture {
    public static final int WIDTH = 160, HEIGHT = 120, BYTES = WIDTH * HEIGHT * 3;
    /** More than a packed picture ever needs. */
    public static final int MOST_PACKED = BYTES + 1024;

    /** Red, green and blue for each dot. */
    public final byte[] rgb;

    public Picture() {
        this(new byte[BYTES]);
    }

    public Picture(byte[] rgb) {
        if (rgb.length != BYTES) throw new IllegalArgumentException("Not a picture: " + rgb.length + " bytes");
        this.rgb = rgb;
    }

    public Picture copy() {
        return new Picture(rgb.clone());
    }

    public int get(int x, int y) {
        final int i = (y * WIDTH + x) * 3;
        return (rgb[i] & 255) << 16 | (rgb[i + 1] & 255) << 8 | rgb[i + 2] & 255;
    }

    public void set(int x, int y, int color) {
        final int i = (y * WIDTH + x) * 3;
        rgb[i] = (byte) (color >> 16);
        rgb[i + 1] = (byte) (color >> 8);
        rgb[i + 2] = (byte) color;
    }

    public static Picture filled(int color) {
        final Picture picture = new Picture();
        for (int i = 0; i < BYTES; i += 3) {
            picture.rgb[i] = (byte) (color >> 16);
            picture.rgb[i + 1] = (byte) (color >> 8);
            picture.rgb[i + 2] = (byte) color;
        }
        return picture;
    }

    /** Fewer shades take much less room. Neighbors are stored as differences, because they look alike. */
    public byte[] pack(int bits) {
        final int mask = 0xFF << 8 - bits & 0xFF;
        final byte[] even = new byte[BYTES];
        for (int i = 0; i < BYTES; i++) even[i] = (byte) ((rgb[i] & mask) - (i % (WIDTH * 3) < 3 ? 0 : rgb[i - 3] & mask));
        final Deflater deflater = new Deflater(Deflater.BEST_SPEED);
        try {
            deflater.setInput(even);
            deflater.finish();
            final ByteArrayOutputStream out = new ByteArrayOutputStream(BYTES / 4);
            final byte[] part = new byte[8192];
            while (!deflater.finished()) out.write(part, 0, deflater.deflate(part));
            return out.toByteArray();
        } finally {
            deflater.end();
        }
    }

    /** The picture, or null when these bytes are something else. */
    public static Picture unpack(byte[] packed) {
        final Inflater inflater = new Inflater();
        try {
            inflater.setInput(packed);
            final byte[] rgb = new byte[BYTES];
            int at = 0;
            while (at < BYTES) {
                final int n = inflater.inflate(rgb, at, BYTES - at);
                if (n == 0) return null;
                at += n;
            }
            for (int i = 0; i < BYTES; i++) if (i % (WIDTH * 3) >= 3) rgb[i] += rgb[i - 3];
            return new Picture(rgb);
        } catch (DataFormatException e) {
            return null;
        } finally {
            inflater.end();
        }
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Picture picture && Arrays.equals(rgb, picture.rgb);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(rgb);
    }
}
