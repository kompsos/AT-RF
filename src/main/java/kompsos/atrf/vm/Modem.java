package kompsos.atrf.vm;

import java.util.List;
import java.util.function.Function;

/** A modem on a phone line. It calls another modem, and then the two computers are on a slow network of their own. */
public final class Modem extends Nic {
    /** How long it takes until the two modems understand each other. */
    private static final int CALL_TICKS = 60;

    public enum State {
        NO_LINE("no phone line"), READY("ready"), CALLING("calling"), CONNECTED("connected to"), BUSY("the line was busy"), NO_ANSWER("nobody answered"), HUNG_UP("the call ended");

        final String words;

        State(String words) {
            this.words = words;
        }
    }

    /** The number of the phone line, or null when the modem isn't plugged in. Set by the game. */
    public volatile String number;

    private volatile State state = State.NO_LINE;
    private volatile String wanted;
    private volatile boolean hangUp;
    private Modem other;
    private String called = "";
    private int ticks;

    public State state() {
        return state;
    }

    String describe() {
        return state == State.CALLING || state == State.CONNECTED ? state.words + " " + called : state.words;
    }

    /** Written by the computer: a number to call, or "hangup". */
    void command(String text) {
        final String digits = text.replaceAll("[^0-9]", "");
        if (digits.isEmpty()) hangUp = true;
        else wanted = digits;
    }

    private boolean ready() {
        return on && number != null;
    }

    /**
     * Once per tick on the thread of the game.
     *
     * @param book finds the modem that is plugged into the line with a number, or null
     */
    public void tick(Function<String, Modem> book) {
        if (other != null && (hangUp || !ready() || !other.ready() || other.other != this)) end();
        hangUp = false;
        if (!ready()) {
            state = State.NO_LINE;
            wanted = null;
            return;
        }
        if (state == State.NO_LINE) state = State.READY;
        if (wanted != null) {
            if (other != null) end();
            called = pretty(wanted);
            wanted = null;
            ticks = 0;
            state = State.CALLING;
        }
        if (state != State.CALLING || ++ticks < CALL_TICKS) return;
        final Modem there = book.apply(called.replace("-", ""));
        if (there == this || there != null && (there.other != null || there.state == State.CALLING)) state = State.BUSY;
        else if (there == null || !there.ready()) state = State.NO_ANSWER;
        else {
            meet(there, called);
            there.meet(this, pretty(number));
        }
    }

    private void meet(Modem there, String number) {
        other = there;
        called = number;
        join(List.of(there));
        state = State.CONNECTED;
    }

    private void end() {
        final Modem there = other;
        other = null;
        join(List.of());
        state = State.HUNG_UP;
        if (there.other == this) there.end();
    }

    /** The other end is gone from the world. */
    public void unplug() {
        if (other != null) end();
        state = State.NO_LINE;
    }

    public static String pretty(String number) {
        return number.length() == 7 ? number.substring(0, 3) + "-" + number.substring(3) : number;
    }
}
