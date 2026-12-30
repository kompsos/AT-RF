package kompsos.atrf.vm;

import java.nio.ByteBuffer;

/**
 * The part of a graphics card that draws in three dimensions. A program sends a shape once, made of faces with four
 * corners, and then only says where it stands and how it is turned. Things in front hide the things behind them.
 */
final class Solid {
    private static final int[] BAYER = {0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5};
    /** Closer than this is behind the eye. */
    private static final float NEAR = 4;
    private static final int MAX_POINTS = 65535, FACE_BYTES = 10;

    /** @param faces for every face the numbers of its four corners, its color, and its picture or 255 */
    private record Shape(short[] points, int[] faces, byte[] colors, byte[] pictures) {}

    /** A small picture that fits on a face. */
    static final class Picture {
        final int width, height;
        final byte[] dots;

        Picture(int width, int height, byte[] dots) {
            this.width = width;
            this.height = height;
            this.dots = dots;
        }
    }

    private final int width;
    private final boolean pictures;
    private final float[] depth;
    private final Shape[] shapes = new Shape[256];
    /** The corners of the face that is being drawn: x, y and z before the eye, and the place on the picture. */
    private final float[][] corners = new float[8][5], clipped = new float[8][5];

    Solid(int width, int height, boolean pictures) {
        this.width = width;
        this.pictures = pictures;
        depth = new float[width * height];
    }

    void forget() {
        java.util.Arrays.fill(shapes, null);
    }

    /** Everything drawn from now on is in front of what is there. Holds 1 / distance. */
    void clearDepth(int x0, int y0, int x1, int y1) {
        for (int y = y0; y < y1; y++) java.util.Arrays.fill(depth, y * width + x0, y * width + x1, 0);
    }

    /** Reads a shape from a program. */
    void read(ByteBuffer in) {
        final int id = in.get() & 255, count = in.getShort() & 0xFFFF, faceCount = in.getShort() & 0xFFFF;
        if (in.remaining() < count * 6 + faceCount * FACE_BYTES) throw new java.nio.BufferUnderflowException();
        final short[] points = new short[count * 3];
        for (int i = 0; i < points.length; i++) points[i] = in.getShort();
        final int[] faces = new int[faceCount * 4];
        final byte[] colors = new byte[faceCount], pictures = new byte[faceCount];
        for (int i = 0; i < faceCount; i++) {
            for (int j = 0; j < 4; j++) faces[i * 4 + j] = Math.min(in.getShort() & 0xFFFF, Math.max(0, count - 1));
            colors[i] = in.get();
            pictures[i] = in.get();
        }
        shapes[id] = count == 0 ? null : new Shape(points, faces, colors, pictures);
    }

    /**
     * Draws a shape and returns how much work it was, in dots.
     *
     * @param m    twelve numbers that turn a point of the shape into a place before the eye: x to the right, y up, z away
     * @param lens how far the eye is from the glass, in dots
     */
    long draw(int id, float[] m, float lens, float lightX, float lightY, float lightZ, byte[] page, int x0, int y0, int x1, int y1, java.util.function.IntFunction<Picture> images) {
        final Shape shape = shapes[id];
        if (shape == null || x0 >= x1 || y0 >= y1) return 0;
        for (float value : m) if (!Float.isFinite(value)) return 0;
        final int count = shape.points.length / 3;
        final float[] seen = new float[count * 3];
        for (int i = 0; i < count; i++) {
            final float x = shape.points[i * 3], y = shape.points[i * 3 + 1], z = shape.points[i * 3 + 2];
            for (int row = 0; row < 3; row++) seen[i * 3 + row] = m[row * 4] * x + m[row * 4 + 1] * y + m[row * 4 + 2] * z + m[row * 4 + 3];
        }
        final float middleX = (x0 + x1) / 2f, middleY = (y0 + y1) / 2f;
        long work = count * 8L;
        for (int f = 0; f < shape.colors.length; f++) {
            work += 30;
            final int a = shape.faces[f * 4] * 3, b = shape.faces[f * 4 + 1] * 3, c = shape.faces[f * 4 + 2] * 3, d = shape.faces[f * 4 + 3] * 3;
            // Which way the face looks, from its two diagonals. Its corners go around to the left. A face that looks away isn't drawn.
            final float ux = seen[c] - seen[a], uy = seen[c + 1] - seen[a + 1], uz = seen[c + 2] - seen[a + 2];
            final float vx = seen[d] - seen[b], vy = seen[d + 1] - seen[b + 1], vz = seen[d + 2] - seen[b + 2];
            final float nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
            if (nx * seen[a] + ny * seen[a + 1] + nz * seen[a + 2] <= 0) continue;

            final Picture picture = pictures && shape.pictures[f] != -1 ? images.apply(shape.pictures[f] & 255) : null;
            final float w = picture == null ? 0 : picture.width, h = picture == null ? 0 : picture.height;
            corner(corners[0], seen, a, 0, h);
            corner(corners[1], seen, b, w, h);
            corner(corners[2], seen, c, w, 0);
            corner(corners[3], seen, d, 0, 0);
            final int n = cutNear();
            if (n < 3) continue;

            // The light is given in the directions of the shape, so it is the same for every turn of the eye.
            final short[] p = shape.points;
            final float ax = p[c] - p[a], ay = p[c + 1] - p[a + 1], az = p[c + 2] - p[a + 2], bx = p[d] - p[b], by = p[d + 1] - p[b + 1], bz = p[d + 2] - p[b + 2];
            final float mx = ay * bz - az * by, my = az * bx - ax * bz, mz = ax * by - ay * bx;
            final float length = (float) Math.sqrt((mx * mx + my * my + mz * mz) * (lightX * lightX + lightY * lightY + lightZ * lightZ));
            final float light = length == 0 ? 1 : 0.7f - 0.3f * (mx * lightX + my * lightY + mz * lightZ) / length;

            for (int i = 0; i < n; i++) {
                final float[] at = clipped[i];
                at[2] = 1 / at[2];
                at[0] = middleX + at[0] * lens * at[2];
                at[1] = middleY - at[1] * lens * at[2];
                at[3] *= at[2];
                at[4] *= at[2];
            }
            for (int i = 2; i < n; i++) work += triangle(clipped[0], clipped[i - 1], clipped[i], picture, shape.colors[f] & 255, light, page, x0, y0, x1, y1);
        }
        return work;
    }

    private static void corner(float[] corner, float[] seen, int at, float u, float v) {
        corner[0] = seen[at];
        corner[1] = seen[at + 1];
        corner[2] = seen[at + 2];
        corner[3] = u;
        corner[4] = v;
    }

    /** Cuts off what is behind the eye. */
    private int cutNear() {
        int n = 0;
        for (int i = 0; i < 4; i++) {
            final float[] from = corners[i], to = corners[i + 1 & 3];
            if (from[2] >= NEAR) System.arraycopy(from, 0, clipped[n++], 0, 5);
            if (from[2] >= NEAR != to[2] >= NEAR) {
                final float t = (NEAR - from[2]) / (to[2] - from[2]);
                for (int k = 0; k < 5; k++) clipped[n][k] = from[k] + (to[k] - from[k]) * t;
                n++;
            }
        }
        return n;
    }

    private long triangle(float[] a, float[] b, float[] c, Picture picture, int color, float light, byte[] page, int x0, int y0, int x1, int y1) {
        final float area = (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0]);
        if (Math.abs(area) < 1e-4f) return 0;
        final int top = (int) Math.max(y0, Math.ceil(Math.min(a[1], Math.min(b[1], c[1])) - 0.5f)), bottom = (int) Math.min(y1, Math.ceil(Math.max(a[1], Math.max(b[1], c[1])) - 0.5f));
        // How each value changes for one dot to the right and one down
        final float[] across = new float[3], down = new float[3], start = new float[3];
        for (int k = 0; k < 3; k++) {
            final float p = a[k + 2], q = b[k + 2] - p, r = c[k + 2] - p;
            across[k] = (q * (c[1] - a[1]) - r * (b[1] - a[1])) / area;
            down[k] = (r * (b[0] - a[0]) - q * (c[0] - a[0])) / area;
            start[k] = p - across[k] * a[0] - down[k] * a[1];
        }
        final byte[] flat = picture == null ? shades(color, light) : null;
        final byte[][] shades = picture == null ? null : new byte[256][];
        final float[][] ends = {a, b, c};
        long drawn = 0;
        for (int y = top; y < bottom; y++) {
            final float middle = y + 0.5f;
            float left = Float.MAX_VALUE, right = -Float.MAX_VALUE;
            for (int i = 0; i < 3; i++) {
                final float[] p = ends[i], q = ends[(i + 1) % 3];
                if (p[1] <= middle == q[1] <= middle) continue;
                final float x = p[0] + (q[0] - p[0]) * (middle - p[1]) / (q[1] - p[1]);
                left = Math.min(left, x);
                right = Math.max(right, x);
            }
            final int from = (int) Math.max(x0, Math.ceil(left - 0.5f)), to = (int) Math.min(x1, Math.ceil(right - 0.5f));
            if (from >= to) continue;
            drawn += to - from;
            float z = start[0] + across[0] * (from + 0.5f) + down[0] * middle, u = start[1] + across[1] * (from + 0.5f) + down[1] * middle, v = start[2] + across[2] * (from + 0.5f) + down[2] * middle;
            for (int x = from, i = y * width + from; x < to; x++, i++, z += across[0], u += across[1], v += across[2]) {
                if (z <= depth[i]) continue;
                byte[] dots = flat;
                if (picture != null) {
                    final int dot = picture.dots[Math.clamp((int) (v / z), 0, picture.height - 1) * picture.width + Math.clamp((int) (u / z), 0, picture.width - 1)] & 255;
                    if (dot == 255) continue; // Clear
                    dots = shades[dot];
                    if (dots == null) dots = shades[dot] = shades(dot, light);
                }
                depth[i] = z;
                page[i] = dots[(y & 3) << 2 | x & 3];
            }
        }
        return picture == null ? drawn : drawn * 2;
    }

    /** A color in some light, mixed from the ones in the cube. */
    private static byte[] shades(int color, float light) {
        final int rgb = Gpu.PALETTE[color];
        final byte[] dots = new byte[16];
        for (int i = 0; i < 16; i++) {
            int at = 16;
            for (int shift = 16, step = 36; shift >= 0; shift -= 8, step /= 6) {
                final float level = Math.min(255, (rgb >> shift & 255) * light) / 51;
                at += step * Math.min(5, (int) (level + (BAYER[i] + 0.5f) / 16));
            }
            dots[i] = (byte) at;
        }
        return dots;
    }
}
