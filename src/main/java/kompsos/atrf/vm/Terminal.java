package kompsos.atrf.vm;

import java.util.Arrays;

/**
 * An 80x25 text screen that understands the usual VT100/ANSI control sequences.
 * All public methods are synchronized: the machine thread writes, the game thread reads.
 */
public final class Terminal {
    public static final int COLS = 80, ROWS = 25;
    /** Attribute byte: low nibble foreground, high nibble background, both VGA palette indices. */
    public static final byte DEFAULT_ATTR = 0x07;

    private static final int[] ANSI_TO_VGA = {0, 4, 2, 6, 1, 5, 3, 7};
    private static final String LINE_DRAWING = "◆▒␉␌␍␊°±␤␋┘┐┌└┼⎺⎻─⎼⎽├┤┴┬│≤≥π≠£·";

    /** Receives replies the terminal sends back to the machine, such as cursor position reports. */
    public interface Reply {
        void send(String text);
    }

    private char[][] chars = new char[ROWS][COLS];
    private byte[][] attrs = new byte[ROWS][COLS];
    private char[][] savedChars;
    private byte[][] savedAttrs;
    private int dirtyRows;
    private boolean cursorDirty = true;

    private int cx, cy, savedX, savedY, altX, altY;
    private boolean wrapPending, autoWrap = true, insert, cursorVisible = true, appCursorKeys, origin;
    private int top, bottom = ROWS - 1;
    private int fg = 7, bg = 0;
    private boolean bold, inverse;
    private final boolean[] graphics = new boolean[2];
    private int shift;
    private int bells;

    private enum State {TEXT, ESC, CSI, OSC, OSC_ESC, CHARSET, SKIP}

    private State state = State.TEXT;
    private final int[] params = new int[16];
    private int paramCount, charsetSlot;
    private char prefix;
    private int utf8Left, utf8Code;
    private Reply reply = text -> {};

    public Terminal() {
        clear();
    }

    public synchronized void setReply(Reply reply) {
        this.reply = reply;
    }

    public synchronized void clear() {
        for (int y = 0; y < ROWS; y++) blank(y, 0, COLS);
        cx = cy = savedX = savedY = shift = 0;
        fg = 7;
        bg = 0;
        bold = inverse = insert = wrapPending = appCursorKeys = origin = false;
        graphics[0] = graphics[1] = false;
        cursorVisible = autoWrap = true;
        top = 0;
        bottom = ROWS - 1;
        savedChars = null;
        state = State.TEXT;
        utf8Left = 0;
        dirtyRows = (1 << ROWS) - 1;
        cursorDirty = true;
    }

    public synchronized void print(String text) {
        for (int i = 0; i < text.length(); i++) accept(text.charAt(i));
    }

    /** Feeds one raw UTF-8 byte from the machine. */
    public synchronized void write(int b) {
        b &= 0xFF;
        if (utf8Left > 0) {
            if ((b & 0xC0) == 0x80) {
                utf8Code = utf8Code << 6 | b & 0x3F;
                if (--utf8Left == 0) accept(utf8Code > 0xFFFF ? '?' : (char) utf8Code);
                return;
            }
            utf8Left = 0;
        }
        if (b < 0x80) accept((char) b);
        else if ((b & 0xE0) == 0xC0) start(b & 0x1F, 1);
        else if ((b & 0xF0) == 0xE0) start(b & 0x0F, 2);
        else if ((b & 0xF8) == 0xF0) start(b & 0x07, 3);
        else accept((char) b); // Not UTF-8, show it as Latin-1.
    }

    private void start(int code, int left) {
        utf8Code = code;
        utf8Left = left;
    }

    private void accept(char c) {
        cursorDirty = true;
        if (state == State.OSC || state == State.OSC_ESC) {
            if (c == 7 || state == State.OSC_ESC && c == '\\') state = State.TEXT;
            else state = c == 27 ? State.OSC_ESC : State.OSC;
            return;
        }
        if (c < 32) {
            control(c);
            return;
        }
        switch (state) {
            case TEXT -> put(c);
            case ESC -> escape(c);
            case CSI -> csi(c);
            case CHARSET -> {
                graphics[charsetSlot] = c == '0';
                state = State.TEXT;
            }
            default -> state = State.TEXT;
        }
    }

    private void control(char c) {
        switch (c) {
            case 7 -> bells++;
            case 8 -> {
                if (cx > 0) cx--;
                wrapPending = false;
            }
            case 9 -> {
                cx = Math.min(COLS - 1, (cx & ~7) + 8);
                wrapPending = false;
            }
            case 10, 11, 12 -> lineFeed();
            case 13 -> {
                cx = 0;
                wrapPending = false;
            }
            case 14 -> shift = 1;
            case 15 -> shift = 0;
            case 24, 26 -> state = State.TEXT;
            case 27 -> state = State.ESC;
            default -> {}
        }
    }

    private void put(char c) {
        if (c == 127) return;
        if (graphics[shift] && c >= '`' && c <= '~') c = LINE_DRAWING.charAt(c - '`');
        if (wrapPending && autoWrap) {
            cx = 0;
            lineFeed();
        }
        wrapPending = false;
        if (insert) shiftRight(1);
        chars[cy][cx] = c;
        attrs[cy][cx] = attr();
        dirtyRows |= 1 << cy;
        if (cx == COLS - 1) wrapPending = true;
        else cx++;
    }

    private byte attr() {
        int f = bold && fg < 8 ? fg + 8 : fg;
        return (byte) (inverse ? f << 4 | bg : bg << 4 | f);
    }

    private void lineFeed() {
        wrapPending = false;
        if (cy == bottom) scrollUp(top, 1);
        else if (cy < ROWS - 1) cy++;
    }

    private void escape(char c) {
        state = State.TEXT;
        switch (c) {
            case '[' -> {
                state = State.CSI;
                Arrays.fill(params, 0);
                paramCount = 0;
                prefix = 0;
            }
            case ']', 'P', 'X', '^', '_', 'k' -> state = State.OSC;
            case '(', ')' -> {
                charsetSlot = c == '(' ? 0 : 1;
                state = State.CHARSET;
            }
            case '#', '%', ' ' -> state = State.SKIP;
            case '7' -> saveCursor();
            case '8' -> restoreCursor();
            case 'D' -> lineFeed();
            case 'E' -> {
                cx = 0;
                lineFeed();
            }
            case 'M' -> {
                if (cy == top) scrollDown(top, 1);
                else if (cy > 0) cy--;
                wrapPending = false;
            }
            case 'c' -> clear();
            default -> {}
        }
    }

    private void saveCursor() {
        savedX = cx;
        savedY = cy;
    }

    private void restoreCursor() {
        cx = savedX;
        cy = savedY;
        wrapPending = false;
    }

    private int param(int i, int fallback) {
        return i < paramCount + 1 && i < params.length && params[i] != 0 ? params[i] : fallback;
    }

    private void csi(char c) {
        if (c >= '0' && c <= '9') {
            if (paramCount < params.length) params[paramCount] = Math.min(9999, params[paramCount] * 10 + c - '0');
            return;
        }
        if (c == ';' || c == ':') {
            paramCount = Math.min(params.length - 1, paramCount + 1);
            return;
        }
        if (c < 64) {
            prefix = c;
            return;
        }
        state = State.TEXT;
        if (prefix == '?') {
            if (c == 'h' || c == 'l') for (int i = 0; i <= paramCount; i++) privateMode(params[i], c == 'h');
            return;
        }
        if (prefix != 0) return;
        final int n = param(0, 1);
        final int minY = origin ? top : 0, maxY = origin ? bottom : ROWS - 1;
        if (c != 'm') wrapPending = false;
        switch (c) {
            case 'A' -> cy = Math.max(cy >= top ? top : 0, cy - n);
            case 'B', 'e' -> cy = Math.min(cy <= bottom ? bottom : ROWS - 1, cy + n);
            case 'C', 'a' -> cx = Math.min(COLS - 1, cx + n);
            case 'D' -> cx = Math.max(0, cx - n);
            case 'E' -> {
                cx = 0;
                cy = Math.min(ROWS - 1, cy + n);
            }
            case 'F' -> {
                cx = 0;
                cy = Math.max(0, cy - n);
            }
            case 'G', '`' -> cx = Math.min(COLS, n) - 1;
            case 'd' -> cy = Math.clamp(minY + n - 1, minY, maxY);
            case 'H', 'f' -> {
                cy = Math.clamp(minY + n - 1, minY, maxY);
                cx = Math.min(COLS, param(1, 1)) - 1;
            }
            case 'J' -> {
                final int mode = params[0];
                if (mode == 0) blank(cy, cx, COLS);
                if (mode == 1) blank(cy, 0, cx + 1);
                for (int y = mode == 0 ? cy + 1 : 0; y < (mode == 1 ? cy : ROWS); y++) blank(y, 0, COLS);
            }
            case 'K' -> blank(cy, params[0] == 0 ? cx : 0, params[0] == 1 ? cx + 1 : COLS);
            case 'L' -> {
                if (cy >= top && cy <= bottom) scrollDown(cy, n);
            }
            case 'M' -> {
                if (cy >= top && cy <= bottom) scrollUp(cy, n);
            }
            case '@' -> shiftRight(n);
            case 'P' -> {
                final int k = Math.min(n, COLS - cx);
                System.arraycopy(chars[cy], cx + k, chars[cy], cx, COLS - cx - k);
                System.arraycopy(attrs[cy], cx + k, attrs[cy], cx, COLS - cx - k);
                blank(cy, COLS - k, COLS);
            }
            case 'X' -> blank(cy, cx, Math.min(COLS, cx + n));
            case 'S' -> scrollUp(top, n);
            case 'T' -> scrollDown(top, n);
            case 'r' -> {
                final int t = param(0, 1) - 1, b = Math.min(ROWS, param(1, ROWS)) - 1;
                if (t < b) {
                    top = t;
                    bottom = b;
                    cx = 0;
                    cy = origin ? top : 0;
                }
            }
            case 's' -> saveCursor();
            case 'u' -> restoreCursor();
            case 'h' -> {
                if (params[0] == 4) insert = true;
            }
            case 'l' -> {
                if (params[0] == 4) insert = false;
            }
            case 'n' -> {
                if (params[0] == 6) reply.send("\u001b[" + (cy + 1) + ";" + (cx + 1) + "R");
                else if (params[0] == 5) reply.send("\u001b[0n");
            }
            case 'c' -> reply.send("\u001b[?6c");
            case 'm' -> style();
            default -> {}
        }
    }

    private void privateMode(int mode, boolean on) {
        switch (mode) {
            case 1 -> appCursorKeys = on;
            case 6 -> {
                origin = on;
                cx = 0;
                cy = on ? top : 0;
            }
            case 7 -> autoWrap = on;
            case 25 -> cursorVisible = on;
            case 47, 1047, 1049 -> {
                if (on == (savedChars != null)) return;
                if (on) {
                    savedChars = chars;
                    savedAttrs = attrs;
                    altX = cx;
                    altY = cy;
                    chars = new char[ROWS][COLS];
                    attrs = new byte[ROWS][COLS];
                    for (int y = 0; y < ROWS; y++) blank(y, 0, COLS);
                } else {
                    chars = savedChars;
                    attrs = savedAttrs;
                    savedChars = null;
                    cx = altX;
                    cy = altY;
                    dirtyRows = (1 << ROWS) - 1;
                }
            }
            default -> {}
        }
    }

    private void style() {
        for (int i = 0; i <= paramCount; i++) {
            final int p = params[i];
            if (p == 0) {
                fg = 7;
                bg = 0;
                bold = inverse = false;
            } else if (p == 1) bold = true;
            else if (p == 22) bold = false;
            else if (p == 3 || p == 7) inverse = true; // TERM=screen uses italics for standout.
            else if (p == 23 || p == 27) inverse = false;
            else if (p >= 30 && p <= 37) fg = ANSI_TO_VGA[p - 30];
            else if (p == 39) fg = 7;
            else if (p >= 40 && p <= 47) bg = ANSI_TO_VGA[p - 40];
            else if (p == 49) bg = 0;
            else if (p >= 90 && p <= 97) fg = ANSI_TO_VGA[p - 90] + 8;
            else if (p >= 100 && p <= 107) bg = ANSI_TO_VGA[p - 100] + 8;
            else if (p == 38 || p == 48) {
                if (i + 2 <= paramCount && params[i + 1] == 5) {
                    final int k = params[i + 2];
                    if (k < 16) {
                        final int color = ANSI_TO_VGA[k & 7] + (k & 8);
                        if (p == 38) fg = color;
                        else bg = color;
                    }
                    i += 2;
                } else i += 4;
            }
        }
    }

    private void shiftRight(int n) {
        final int k = Math.min(n, COLS - cx);
        System.arraycopy(chars[cy], cx, chars[cy], cx + k, COLS - cx - k);
        System.arraycopy(attrs[cy], cx, attrs[cy], cx + k, COLS - cx - k);
        blank(cy, cx, cx + k);
    }

    private void blank(int y, int from, int to) {
        Arrays.fill(chars[y], from, to, ' ');
        Arrays.fill(attrs[y], from, to, (byte) (bg << 4 | 7));
        dirtyRows |= 1 << y;
    }

    private void scrollUp(int from, int n) {
        for (int i = Math.min(n, bottom - from + 1); i > 0; i--) {
            final char[] c = chars[from];
            final byte[] a = attrs[from];
            for (int y = from; y < bottom; y++) {
                chars[y] = chars[y + 1];
                attrs[y] = attrs[y + 1];
                dirtyRows |= 1 << y;
            }
            chars[bottom] = c;
            attrs[bottom] = a;
            blank(bottom, 0, COLS);
        }
    }

    private void scrollDown(int from, int n) {
        for (int i = Math.min(n, bottom - from + 1); i > 0; i--) {
            final char[] c = chars[bottom];
            final byte[] a = attrs[bottom];
            for (int y = bottom; y > from; y--) {
                chars[y] = chars[y - 1];
                attrs[y] = attrs[y - 1];
                dirtyRows |= 1 << y;
            }
            chars[from] = c;
            attrs[from] = a;
            blank(from, 0, COLS);
        }
    }

    // ------------------------------------------------------------------ //

    /** What changed since the last call, or null when nothing did. */
    public synchronized Update poll() {
        if (dirtyRows == 0 && !cursorDirty) return null;
        final Update update = snapshot(dirtyRows);
        dirtyRows = 0;
        cursorDirty = false;
        return update;
    }

    public synchronized Update full() {
        return snapshot((1 << ROWS) - 1);
    }

    /** The cursor and keyboard mode without any rows. */
    public synchronized Update none() {
        return snapshot(0);
    }

    private Update snapshot(int rows) {
        final int n = Integer.bitCount(rows);
        final char[] c = new char[n * COLS];
        final byte[] a = new byte[n * COLS];
        for (int y = 0, i = 0; y < ROWS; y++) {
            if ((rows >> y & 1) == 0) continue;
            System.arraycopy(chars[y], 0, c, i * COLS, COLS);
            System.arraycopy(attrs[y], 0, a, i++ * COLS, COLS);
        }
        return new Update(rows, cursorVisible ? cy * COLS + cx : -1, appCursorKeys, c, a);
    }

    public synchronized int takeBells() {
        final int n = bells;
        bells = 0;
        return n;
    }

    public synchronized String text() {
        final StringBuilder sb = new StringBuilder();
        for (char[] row : chars) sb.append(new String(row).stripTrailing()).append('\n');
        return sb.toString();
    }

    /**
     * Changed rows of the screen.
     *
     * @param rows   bit mask of the rows contained
     * @param cursor row * 80 + column, or -1 when hidden
     */
    public record Update(int rows, int cursor, boolean appCursorKeys, char[] chars, byte[] attrs) {}
}
