package kompsos.atrf.vm;

import kompsos.atrf.radio.Picture;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * What a computer sends to its printer. Programs write to /mnt/atrf/printer/data piece by piece, and then the word "text" or "photo"
 * to printer/control makes pages of it. The game takes the pages one by one, see {@link #next}.
 */
public final class Printer {
    public static final int COLUMNS = 80, LINES = 36;
    /** The longest page there can be, with the ends of its lines. */
    public static final int MOST_TEXT = (COLUMNS + 1) * LINES;
    public static final int MOST_PAGES = 40;
    private static final int MOST_BYTES = 128 * 1024;
    private static final byte[] HEADER = ("P6\n" + Picture.WIDTH + " " + Picture.HEIGHT + "\n255\n").getBytes(StandardCharsets.US_ASCII);
    /** The colors of a ribbon with red, yellow and blue, one on top of the other. */
    private static final int[][] MIX = {{0, 8, 2, 10}, {12, 4, 14, 6}, {3, 11, 1, 9}, {15, 7, 13, 5}};

    /** One of the two is null. */
    public record Page(String text, Picture picture) {}

    /** Set by the game: whether a printer is plugged in, how many sheets it holds, and whether it prints right now. */
    public volatile boolean fitted, busy;
    public volatile int paper;

    private ByteArrayOutputStream loaded = new ByteArrayOutputStream();
    private boolean tooLong, stop;
    private final Deque<Page> waiting = new ArrayDeque<>();
    private String answer = "ok";

    // ---------------------------------------------------------------- for the computer

    /** "none", or "ready|busy sheets waiting answer". The answer is about the last command: ok, long, full or bad. */
    synchronized String state() {
        return !fitted ? "none" : (busy ? "busy " : "ready ") + paper + " " + waiting.size() + " " + answer;
    }

    synchronized void load(byte[] bytes) {
        if (loaded.size() + bytes.length > MOST_BYTES) tooLong = true;
        else loaded.writeBytes(bytes);
    }

    synchronized void command(String line) {
        final byte[] data = loaded.toByteArray();
        final boolean cut = tooLong;
        loaded = new ByteArrayOutputStream();
        tooLong = false;
        answer = "ok";
        switch (line) {
            case "clear" -> {}
            case "stop" -> {
                waiting.clear();
                stop = true;
            }
            case "text" -> {
                final List<String> pages = pages(new String(data, StandardCharsets.UTF_8));
                if (cut || pages.size() > MOST_PAGES) answer = "long";
                else if (waiting.size() + pages.size() > MOST_PAGES) answer = "full";
                else pages.forEach(text -> waiting.add(new Page(text, null)));
            }
            case "photo" -> {
                final Picture picture = cut ? null : picture(data);
                if (picture == null) answer = "bad";
                else if (waiting.size() >= MOST_PAGES) answer = "full";
                else waiting.add(new Page(null, picture));
            }
            default -> answer = "bad";
        }
    }

    // ---------------------------------------------------------------- for the game

    /** The next page to print, or null. */
    public synchronized Page next() {
        return waiting.poll();
    }

    /** Whether the page that is being printed should be given up. True only once for each time. */
    public synchronized boolean takeStop() {
        final boolean now = stop;
        stop = false;
        return now;
    }

    // ---------------------------------------------------------------- making pages

    /** Cuts a text into pages. Only letters and signs are left of it, so what is on a page can always be shown. */
    static List<String> pages(String text) {
        final List<String> pages = new ArrayList<>();
        final StringBuilder page = new StringBuilder();
        int column = 0, line = 0;
        for (int i = 0; i < text.length(); i++) {
            final char c = text.charAt(i);
            if (c == '\033') { // Colors and the like, up to the letter that ends them
                if (i + 1 < text.length() && text.charAt(i + 1) == '[') for (i += 2; i < text.length() && (text.charAt(i) < '@' || text.charAt(i) > '~'); i++) ;
                continue;
            }
            if (c == '\f') {
                line = LINES;
            } else if (c == '\n') {
                page.append('\n');
                column = 0;
                line++;
            } else {
                if (c != '\t' && (Character.isISOControl(c) || Character.isSurrogate(c) || Character.getType(c) == Character.FORMAT)) continue;
                for (int n = c == '\t' ? 8 - column % 8 : 1; n > 0; n--) {
                    if (column == COLUMNS) {
                        page.append('\n');
                        column = 0;
                        if (++line == LINES) line = turn(pages, page);
                    }
                    page.append(c == '\t' ? ' ' : c);
                    column++;
                }
            }
            if (line >= LINES) {
                line = turn(pages, page);
                column = 0;
            }
            if (pages.size() > MOST_PAGES) return pages;
        }
        if (!page.toString().isBlank()) turn(pages, page);
        return pages;
    }

    private static int turn(List<String> pages, StringBuilder page) {
        pages.add(page.toString().stripTrailing());
        page.setLength(0);
        return 0;
    }

    /** Reads a picture file of just the right size, and turns it into dots of eight colors. */
    static Picture picture(byte[] file) {
        if (file.length != HEADER.length + Picture.BYTES) return null;
        for (int i = 0; i < HEADER.length; i++) if (file[i] != HEADER[i]) return null;
        final Picture picture = new Picture();
        for (int y = 0; y < Picture.HEIGHT; y++) for (int x = 0; x < Picture.WIDTH; x++) {
            final int at = HEADER.length + (y * Picture.WIDTH + x) * 3, limit = MIX[y & 3][x & 3] * 16 + 8;
            picture.set(x, y, ((file[at] & 255) > limit ? 0xE80000 : 0x280000) | ((file[at + 1] & 255) > limit ? 0xE400 : 0x2400) | ((file[at + 2] & 255) > limit ? 0xDC : 0x2C));
        }
        return picture;
    }
}
