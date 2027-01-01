package kompsos.atrf.block;

import kompsos.atrf.net.PicturePayload;
import kompsos.atrf.net.ScreenPayload;
import kompsos.atrf.vm.Gpu;
import kompsos.atrf.vm.Terminal;

import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/** The client's copy of what a computer shows. */
public final class ScreenState {
    public final char[] chars = new char[Terminal.COLS * Terminal.ROWS];
    public final byte[] attrs = new byte[Terminal.COLS * Terminal.ROWS];
    public int cursor = -1;
    public boolean appCursorKeys, diskBusy, mono, amber;
    /** Rows that changed since they were last drawn. */
    public int dirtyRows = (1 << Terminal.ROWS) - 1;
    /** The picture that a program draws, one color number per dot, or null while the screen shows text. */
    public byte[] dots;
    public int width, height;
    /** The mouse pointer on that picture as y * 65536 + x, or -1. */
    public int pointer = -1;
    /** Where this player moved the pointer to while using the mouse, or -1. It is ahead of the other one. */
    public int ownPointer = -1;
    /** The part of the picture that has to be drawn again: left, top, right, bottom. */
    public int[] dirtyDots;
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

    /** Whether the monitor knows only one color. */
    public void setAmber(boolean amber) {
        if (this.amber == amber) return;
        this.amber = amber;
        dirtyRows = (1 << Terminal.ROWS) - 1;
        if (dots != null) dirtyDots = new int[]{0, 0, width, height};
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

    public boolean graphics() {
        return dots != null;
    }

    public void apply(PicturePayload update) {
        pointer = update.pointer();
        final Gpu.Frame frame = update.frame();
        if (frame == null) return;
        if (frame.width() == 0) {
            dots = null;
            ownPointer = -1;
            dirtyRows = (1 << Terminal.ROWS) - 1;
            return;
        }
        if (frame.x() < 0 || frame.y() < 0 || frame.w() < 0 || frame.h() < 0 || frame.x() + frame.w() > frame.width() || frame.y() + frame.h() > frame.height()) return;
        if (dots == null || width != frame.width() || height != frame.height()) {
            width = frame.width();
            height = frame.height();
            dots = new byte[width * height];
            dirtyDots = new int[]{0, 0, width, height};
        }
        final byte[] part = new byte[frame.w() * frame.h()];
        final Inflater inflater = new Inflater();
        inflater.setInput(frame.packed());
        try {
            for (int at = 0, n; at < part.length && (n = inflater.inflate(part, at, part.length - at)) > 0; ) at += n;
        } catch (DataFormatException e) {
            return;
        } finally {
            inflater.end();
        }
        for (int y = 0; y < frame.h(); y++) System.arraycopy(part, y * frame.w(), dots, (frame.y() + y) * width + frame.x(), frame.w());
        final int[] old = dirtyDots == null ? new int[]{width, height, 0, 0} : dirtyDots;
        dirtyDots = new int[]{Math.min(old[0], frame.x()), Math.min(old[1], frame.y()), Math.max(old[2], frame.x() + frame.w()), Math.max(old[3], frame.y() + frame.h())};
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
        if (dots != null) dirtyDots = new int[]{0, 0, width, height};
    }
}
