package kompsos.atrf.block;

import kompsos.atrf.net.ScreenPayload;
import kompsos.atrf.vm.Terminal;

/** The client's copy of what a computer shows. */
public final class ScreenState {
    public final char[] chars = new char[Terminal.COLS * Terminal.ROWS];
    public final byte[] attrs = new byte[Terminal.COLS * Terminal.ROWS];
    public int cursor = -1;
    public boolean appCursorKeys, diskBusy, mono;
    /** Rows that changed since they were last drawn. */
    public int dirtyRows = (1 << Terminal.ROWS) - 1;
    /** The picture made from this text and how to throw it away. Both belong to the renderer. */
    public Object picture;
    public Runnable discardPicture;

    public ScreenState() {
        java.util.Arrays.fill(chars, ' ');
        java.util.Arrays.fill(attrs, Terminal.DEFAULT_ATTR);
    }

    /** Whether the graphics card knows only one color. */
    void setMono(boolean mono) {
        if (this.mono != mono) dirtyRows = (1 << Terminal.ROWS) - 1;
        this.mono = mono;
    }

    public void apply(ScreenPayload update) {
        for (int y = 0, i = 0; y < Terminal.ROWS; y++) {
            if ((update.rows() >> y & 1) == 0) continue;
            System.arraycopy(update.chars(), i * Terminal.COLS, chars, y * Terminal.COLS, Terminal.COLS);
            System.arraycopy(update.attrs(), i++ * Terminal.COLS, attrs, y * Terminal.COLS, Terminal.COLS);
        }
        dirtyRows |= update.rows();
        cursor = update.cursor();
        appCursorKeys = update.appCursorKeys();
        diskBusy = update.diskBusy();
    }

    public String text() {
        final StringBuilder sb = new StringBuilder();
        for (int y = 0; y < Terminal.ROWS; y++) sb.append(new String(chars, y * Terminal.COLS, Terminal.COLS).stripTrailing()).append('\n');
        return sb.toString();
    }

    void close() {
        if (picture == null) return;
        discardPicture.run();
        picture = null;
        dirtyRows = (1 << Terminal.ROWS) - 1;
    }
}
