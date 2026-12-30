package kompsos.atrf.vm;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Objects;
import java.util.zip.Deflater;

/**
 * The graphics card. Programs write drawing commands to /mnt/atrf/gpu/draw, and the card draws them at its own speed.
 * Everything is drawn on a hidden page first, which the command V puts on the screen. Colors are numbers from 0 to 255.
 * Cards with fewer colors mix dots of the ones they have.
 *
 * <p>The mouse and the keyboard arrive in /mnt/atrf/gpu/events while a program draws. The header minestone.h describes
 * both files from the side of a program.
 */
public final class Gpu {
    /** The first sixteen are for windows and icons, then a cube of 6 x 6 x 6 colors, then grays. */
    public static final int[] PALETTE = new int[256];
    private static final byte[][] FONT = loadFont();
    private static final int[] BAYER = {0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5};
    private static final int MAX_EVENTS = 4096, MAX_COMMAND = 1 << 20;
    /** Work that every command takes, counted in dots. */
    private static final int SETUP = 60;

    static {
        final int[] first = {0x000000, 0xFFFFFF, 0xC4C6C0, 0x84877F, 0x45484A, 0x2F6B52, 0x4E9A6B, 0x1F3A5F, 0x4F7FB8, 0xB23A2E, 0xE08A2E, 0xF2D04A, 0x7A4FA0, 0x8B5A2B, 0x7EC8C8, 0xE9EADF};
        System.arraycopy(first, 0, PALETTE, 0, 16);
        for (int i = 0; i < 216; i++) PALETTE[16 + i] = i / 36 * 51 << 16 | i / 6 % 6 * 51 << 8 | i % 6 * 51;
        for (int i = 0; i < 24; i++) PALETTE[232 + i] = (8 + i * 10) * 0x010101;
    }

    public final int width, height, colors;
    /** Dots that the card draws in a second. */
    private final int speed;
    /** 0 without 3D, 1 for plain colors on faces, 2 for pictures on them too. */
    private final int solidLevel;
    private final Solid solidPart;
    private final byte[] page, screen;
    /** For every color, what to draw at each of sixteen places in a square of 4 x 4 dots. */
    private final byte[][] dither;
    private final byte[][] solid = new byte[256][];
    private final Solid.Picture[] sprites = new Solid.Picture[256];
    private boolean on;
    private int clipX0, clipY0, clipX1, clipY1;
    private byte[] waiting = new byte[0];
    private long debt;
    /** Thousandths of a second. */
    private volatile long clock, lastRead;

    // What changed on the screen since the last picture that was sent
    private int x0, y0, x1, y1;
    private boolean modeChanged;

    private final ByteArrayOutputStream events = new ByteArrayOutputStream();
    private byte[] mouse;
    private int lastButtons;
    private volatile int pointer = -1;

    /**
     * A part of the screen, packed for sending. A width of zero means that the screen shows text again.
     *
     * @param packed one color number per dot, deflated
     */
    public record Frame(int width, int height, int x, int y, int w, int h, byte[] packed) {}

    /** The card of a computer, or null when it has none. */
    static Gpu of(Part card) {
        if (card == null) return null;
        return switch (card) {
            case OCS_FLINT_MGA -> new Gpu(640, 400, 2, 3_000_000, 0);
            case MVIDIBLOC_PRISM_2M -> new Gpu(800, 600, 256, 40_000_000, 0);
            case OCS_OBSIDIAN_3D -> new Gpu(640, 480, 256, 25_000_000, 1);
            case OCS_GRAVEL_1M -> new Gpu(640, 480, 256, 25_000_000, 0);
            case TRIDENTITE_9000 -> new Gpu(800, 600, 16, 15_000_000, 0);
            case MATROCKS_MILLSTONE -> new Gpu(1024, 768, 256, 160_000_000, 0);
            case BLAZE_VOODROCK -> new Gpu(640, 480, 256, 200_000_000, 2);
            case MVIDIBLOC_TNT -> new Gpu(1024, 768, 256, 260_000_000, 2);
            case MVIDIBLOC_RIVET -> new Gpu(800, 600, 256, 120_000_000, 2);
            default -> new Gpu(640, 480, 16, 12_000_000, 0);
        };
    }

    private Gpu(int width, int height, int colors, int speed, int solidLevel) {
        this.width = width;
        this.height = height;
        this.colors = colors;
        this.speed = speed;
        this.solidLevel = solidLevel;
        solidPart = solidLevel == 0 ? null : new Solid(width, height, solidLevel > 1);
        page = new byte[width * height];
        screen = new byte[width * height];
        dither = new byte[256][];
        for (int i = 0; i < 256; i++) {
            dither[i] = mix(i);
            solid[i] = new byte[16];
            Arrays.fill(solid[i], nearest(PALETTE[i]));
        }
        reset();
    }

    private static byte[][] loadFont() {
        final byte[][] font = new byte[65536][];
        try (InputStream file = Objects.requireNonNull(Gpu.class.getResourceAsStream("/assets/atrf/font/spleen.bin"));
             DataInputStream in = new DataInputStream(file)) {
            while (in.available() > 0) in.readFully(font[in.readUnsignedShort()] = new byte[16]);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return font;
    }

    /** The letter that a screen shows, as sixteen rows of eight dots. */
    public static byte[] glyph(int c) {
        final byte[] glyph = c < 65536 ? FONT[c] : null;
        return glyph == null ? FONT['?'] : glyph;
    }

    // ------------------------------------------------------------------ colors

    private static double bright(int rgb) {
        return (0.3 * (rgb >> 16) + 0.59 * (rgb >> 8 & 255) + 0.11 * (rgb & 255)) / 255;
    }

    private static int distance(int a, int b) {
        final int r = (a >> 16) - (b >> 16), g = (a >> 8 & 255) - (b >> 8 & 255), l = (a & 255) - (b & 255);
        return 3 * r * r + 6 * g * g + l * l;
    }

    private byte nearest(int rgb) {
        if (colors == 2) return (byte) (bright(rgb) > 0.45 ? 1 : 0);
        int best = 0;
        for (int i = 1; i < colors; i++) if (distance(rgb, PALETTE[i]) < distance(rgb, PALETTE[best])) best = i;
        return (byte) best;
    }

    private byte[] mix(int color) {
        final byte[] dots = new byte[16];
        if (color < colors && colors > 2) {
            Arrays.fill(dots, (byte) color);
        } else if (colors == 2) {
            final double light = (bright(PALETTE[color]) - 0.12) / 0.58; // Steep, so that letters on gray stay easy to read.
            for (int i = 0; i < 16; i++) dots[i] = (byte) (light > (BAYER[i] + 0.5) / 16 ? 1 : 0);
        } else { // The pair of colors that comes closest when mixed
            final int rgb = PALETTE[color];
            int a = 0, b = 0, parts = 0, best = Integer.MAX_VALUE;
            for (int i = 0; i < colors; i++) {
                for (int j = i; j < colors; j++) {
                    for (int n = i == j ? 8 : 2; n <= 8; n += 2) {
                        int blend = 0;
                        for (int shift = 0; shift <= 16; shift += 8) blend |= ((PALETTE[i] >> shift & 255) * n + (PALETTE[j] >> shift & 255) * (16 - n)) / 16 << shift;
                        final int off = distance(rgb, blend) + distance(PALETTE[i], PALETTE[j]) / 12; // Dots that look alike make a calmer picture.
                        if (off < best) {
                            best = off;
                            a = i;
                            b = j;
                            parts = n;
                        }
                    }
                }
            }
            for (int i = 0; i < 16; i++) dots[i] = (byte) (BAYER[i] < parts ? a : b);
        }
        return dots;
    }

    // ------------------------------------------------------------------ commands

    private void reset() {
        clipX0 = clipY0 = 0;
        clipX1 = width;
        clipY1 = height;
        waiting = new byte[0];
        Arrays.fill(sprites, null);
        if (solidPart != null) solidPart.forget();
        Arrays.fill(page, (byte) 0);
    }

    public String info() {
        return width + " " + height + " " + colors + " " + solidLevel;
    }

    /** Whether a program draws, instead of the text console. */
    public synchronized boolean on() {
        return on;
    }

    synchronized void draw(byte[] bytes) {
        final byte[] all = Arrays.copyOf(waiting, waiting.length + bytes.length);
        System.arraycopy(bytes, 0, all, waiting.length, bytes.length);
        final ByteBuffer in = ByteBuffer.wrap(all).order(ByteOrder.LITTLE_ENDIAN);
        int done = 0;
        try {
            while (in.hasRemaining()) {
                command(in);
                debt += SETUP;
                done = in.position();
            }
        } catch (java.nio.BufferUnderflowException e) {
            // The rest of this command comes with the next write.
        }
        waiting = Arrays.copyOfRange(all, done, all.length);
        if (waiting.length > MAX_COMMAND) waiting = new byte[0];
    }

    private void command(ByteBuffer in) {
        final int command = in.get();
        switch (command) {
            case 'G' -> { // graphics on
                if (!on) reset();
                on = true;
                modeChanged = true;
                events.reset();
                mouse = null;
                lastRead = clock;
            }
            case 'X' -> { // back to text
                modeChanged |= on;
                on = false;
                pointer = -1;
            }
            case 'V' -> {
                debt += width * height / 16;
                show();
            }
            case 'F' -> {
                final int color = in.get() & 255;
                fill(in.getShort(), in.getShort(), in.getShort(), in.getShort(), color);
            }
            case 'S' -> {
                final int x = in.getShort(), y = in.getShort(), w = in.getShort(), h = in.getShort();
                clipX0 = Math.clamp(x, 0, width);
                clipY0 = Math.clamp(y, 0, height);
                clipX1 = Math.clamp(x + w, clipX0, width);
                clipY1 = Math.clamp(y + h, clipY0, height);
            }
            case 'T' -> {
                final int ink = in.get() & 255, paper = in.get() & 255, x = in.getShort(), y = in.getShort();
                final byte[] text = new byte[in.getShort() & 0xFFFF];
                in.get(text);
                text(new String(text, StandardCharsets.UTF_8), x, y, ink, paper);
            }
            case 'L' -> {
                final int color = in.get() & 255;
                line(in.getShort(), in.getShort(), in.getShort(), in.getShort(), color);
            }
            case 'C' -> copy(in.getShort(), in.getShort(), in.getShort(), in.getShort(), in.getShort(), in.getShort());
            case 'D' -> {
                final int id = in.get() & 255, w = in.get() & 255, h = in.get() & 255;
                final byte[] dots = new byte[w * h];
                in.get(dots);
                sprites[id] = w == 0 || h == 0 ? null : new Solid.Picture(w, h, dots);
            }
            case 'B' -> {
                final int id = in.get() & 255, size = in.get() & 15;
                sprite(sprites[id], in.getShort(), in.getShort(), size);
            }
            case 'Z' -> {
                debt += (long) (clipX1 - clipX0) * (clipY1 - clipY0) / 8;
                if (solidPart != null) solidPart.clearDepth(clipX0, clipY0, clipX1, clipY1);
            }
            case 'M' -> {
                if (solidPart != null) solidPart.read(in);
                else {
                    in.get();
                    in.get(new byte[(in.getShort() & 0xFFFF) * 6 + (in.getShort() & 0xFFFF) * 10]);
                }
            }
            case 'O' -> {
                final int id = in.get() & 255;
                final float[] m = new float[12];
                for (int i = 0; i < 12; i++) m[i] = in.getFloat();
                final float lens = in.getFloat(), x = in.getFloat(), y = in.getFloat(), z = in.getFloat();
                if (solidPart != null) debt += solidPart.draw(id, m, lens, x, y, z, page, clipX0, clipY0, clipX1, clipY1, i -> sprites[i]);
            }
            default -> {} // Anything else is skipped, one byte at a time.
        }
    }

    private void dot(int x, int y, byte[] color) {
        if (x >= clipX0 && x < clipX1 && y >= clipY0 && y < clipY1) page[y * width + x] = color[(y & 3) << 2 | x & 3];
    }

    private void fill(int x, int y, int w, int h, int color) {
        final int left = Math.max(x, clipX0), right = Math.min(x + w, clipX1), top = Math.max(y, clipY0), bottom = Math.min(y + h, clipY1);
        if (left >= right || top >= bottom) return;
        debt += (long) (right - left) * (bottom - top) / 4; // Filling is what these cards do best.
        final byte[] dots = dither[color];
        for (int j = top; j < bottom; j++) {
            for (int i = left; i < right; i++) page[j * width + i] = dots[(j & 3) << 2 | i & 3];
        }
    }

    /** Paper 255 leaves what is behind the letters. */
    private void text(String text, int x, int y, int ink, int paper) {
        final boolean light = bright(PALETTE[ink]) > (paper == 255 ? 0.45 : bright(PALETTE[paper]));
        final byte[] on = colors == 2 ? solid[light ? 1 : 0] : solid[ink], off = colors == 2 ? solid[light ? 0 : 1] : solid[paper];
        final int count = text.codePointCount(0, text.length());
        debt += count * 128L;
        int at = x;
        for (int i = 0; i < text.length(); at += 8) {
            final int c = text.codePointAt(i);
            i += Character.charCount(c);
            if (at <= clipX0 - 8 || at >= clipX1) continue;
            final byte[] glyph = glyph(c);
            for (int row = 0; row < 16; row++) {
                for (int col = 0; col < 8; col++) {
                    if ((glyph[row] >> 7 - col & 1) != 0) dot(at + col, y + row, on);
                    else if (paper != 255) dot(at + col, y + row, off);
                }
            }
        }
    }

    private void line(int x, int y, int toX, int toY, int color) {
        final int dx = Math.abs(toX - x), dy = -Math.abs(toY - y), sx = x < toX ? 1 : -1, sy = y < toY ? 1 : -1;
        final byte[] dots = solid[color];
        debt += Math.max(dx, -dy) * 2L;
        for (int off = dx + dy, i = 0; i < 8192; i++) {
            dot(x, y, dots);
            if (x == toX && y == toY) return;
            final int twice = 2 * off;
            if (twice >= dy) {
                off += dy;
                x += sx;
            }
            if (twice <= dx) {
                off += dx;
                y += sy;
            }
        }
    }

    private void copy(int fromX, int fromY, int w, int h, int x, int y) {
        if (fromX < 0 || fromY < 0 || w <= 0 || h <= 0 || fromX + w > width || fromY + h > height) return;
        debt += (long) w * h / 2;
        final byte[] part = new byte[w * h];
        for (int j = 0; j < h; j++) System.arraycopy(page, (fromY + j) * width + fromX, part, j * w, w);
        final int left = Math.max(x, clipX0), right = Math.min(x + w, clipX1);
        for (int j = Math.max(y, clipY0); j < Math.min(y + h, clipY1) && left < right; j++) {
            System.arraycopy(part, (j - y) * w + left - x, page, j * width + left, right - left);
        }
    }

    /** Dots with color 255 are clear. */
    private void sprite(Solid.Picture sprite, int x, int y, int size) {
        if (sprite == null || size == 0) return;
        debt += (long) sprite.dots.length * size * size;
        for (int j = 0; j < sprite.height * size; j++) {
            for (int i = 0; i < sprite.width * size; i++) {
                final int color = sprite.dots[j / size * sprite.width + i / size] & 255;
                if (color != 255) dot(x + i, y + j, dither[color]);
            }
        }
    }

    // ------------------------------------------------------------------ time

    /** Lets the card work for a while. */
    synchronized void run(long cycles, long hz) {
        clock += cycles * 1000 / hz;
        if (debt > 0) debt = Math.max(0, debt - Math.max(1, cycles * speed / hz));
    }

    /** The card has more to draw than it can finish now, so the program has to wait. */
    synchronized boolean behind() {
        return debt > speed / 200;
    }

    // ------------------------------------------------------------------ picture

    private void show() {
        for (int y = 0; y < height; y++) {
            final int row = y * width;
            final int first = Arrays.mismatch(page, row, row + width, screen, row, row + width);
            if (first < 0) continue;
            int last = width - 1;
            while (page[row + last] == screen[row + last]) last--;
            System.arraycopy(page, row + first, screen, row + first, last - first + 1);
            if (y1 == 0) {
                x0 = first;
                x1 = last + 1;
                y0 = y;
            }
            // There may be changes from an earlier picture that nobody took yet, above or below these.
            x0 = Math.min(x0, first);
            x1 = Math.max(x1, last + 1);
            y0 = Math.min(y0, y);
            y1 = Math.max(y1, y + 1);
        }
    }

    /** What changed since the last call, or null when nothing did. */
    synchronized Frame poll() {
        if (modeChanged) {
            modeChanged = false;
            return full();
        }
        if (!on || y1 == 0) return null;
        final Frame frame = pack(x0, y0, x1 - x0, y1 - y0);
        x0 = y0 = x1 = y1 = 0;
        return frame;
    }

    /** All of it, for someone who has nothing yet. */
    synchronized Frame full() {
        if (!on) return new Frame(0, 0, 0, 0, 0, 0, new byte[0]);
        x0 = y0 = x1 = y1 = 0;
        return pack(0, 0, width, height);
    }

    /** All of it in the size of a video. */
    synchronized kompsos.atrf.radio.Picture picture() {
        if (!on) return null;
        final kompsos.atrf.radio.Picture small = new kompsos.atrf.radio.Picture();
        final int wide = kompsos.atrf.radio.Picture.WIDTH, high = kompsos.atrf.radio.Picture.HEIGHT;
        for (int y = 0; y < high; y++) for (int x = 0; x < wide; x++) {
            int r = 0, g = 0, b = 0, n = 0;
            for (int j = y * height / high; j < (y + 1) * height / high; j++) for (int i = x * width / wide; i < (x + 1) * width / wide; i++, n++) {
                final int c = PALETTE[screen[j * width + i] & 255];
                r += c >> 16 & 255;
                g += c >> 8 & 255;
                b += c & 255;
            }
            small.set(x, y, r / n << 16 | g / n << 8 | b / n);
        }
        return small;
    }

    private Frame pack(int x, int y, int w, int h) {
        final byte[] part = new byte[w * h];
        for (int j = 0; j < h; j++) System.arraycopy(screen, (y + j) * width + x, part, j * w, w);
        final Deflater deflater = new Deflater(Deflater.BEST_SPEED);
        deflater.setInput(part);
        deflater.finish();
        final ByteArrayOutputStream out = new ByteArrayOutputStream(w * h / 16 + 64);
        final byte[] buffer = new byte[8192];
        while (!deflater.finished()) out.write(buffer, 0, deflater.deflate(buffer));
        deflater.end();
        return new Frame(width, height, x, y, w, h, out.toByteArray());
    }

    // ------------------------------------------------------------------ mouse and keyboard

    /** The mouse pointer as y * 65536 + x, or -1 when there is none. The monitor adds it to the picture. */
    public int pointer() {
        return pointer;
    }

    /** A program that crashed doesn't read its keys any more. Then the text comes back, so that nobody gets stuck. */
    synchronized boolean leaveIfStuck() {
        if (!on || clock - lastRead < 15_000) return false;
        on = false;
        modeChanged = true;
        pointer = -1;
        return true;
    }

    synchronized void keys(byte[] keys) {
        for (int i = 0; i < keys.length; i += 255) {
            final int n = Math.min(255, keys.length - i);
            if (events.size() + n > MAX_EVENTS) return;
            writeMouse();
            events.write('K');
            events.write(n);
            events.write(keys, i, n);
        }
    }

    /** @param buttons 1 for the left button, 2 for the right one, 4 for the wheel */
    synchronized void mouse(int x, int y, int buttons, int wheel) {
        x = Math.clamp(x, 0, width - 1);
        y = Math.clamp(y, 0, height - 1);
        pointer = y << 16 | x;
        if (mouse != null && (buttons != lastButtons || wheel != 0 || mouse[6] != 0)) writeMouse(); // Clicks must not get lost. Plain moves may.
        lastButtons = buttons;
        mouse = new byte[]{'M', (byte) x, (byte) (x >> 8), (byte) y, (byte) (y >> 8), (byte) buttons, (byte) wheel};
    }

    private void writeMouse() {
        if (mouse != null && events.size() < MAX_EVENTS) events.writeBytes(mouse);
        mouse = null;
    }

    synchronized byte[] takeEvents() {
        lastRead = clock;
        writeMouse();
        final byte[] all = events.toByteArray();
        events.reset();
        return all;
    }

    /** What is on the screen, for the tests. */
    synchronized byte[] dots() {
        return screen.clone();
    }
}
