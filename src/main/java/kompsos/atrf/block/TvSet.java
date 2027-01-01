package kompsos.atrf.block;

import kompsos.atrf.radio.Tv;

import java.util.List;

/** The televisions: their picture tubes, where the glass is, and what the buttons on their fronts do. */
public enum TvSet {
    TRINIBRICK(Gear.STONY_TRINIBRICK, Tv.Tube.TRINIBRICK, 13.75F, 11, 1.96F, 10, 16, false, List.of(
            new Button("channel", 1, 12.6, 8.2, 16, 10.5), new Button("channel", -1, 12.6, 6, 16, 8.2), new Button("volume", 1, 12.6, 3.8, 16, 6), new Button("volume", -1, 12.6, 0, 16, 3.8))),
    /** A large flat one, and the best picture there is. */
    VEGAROCK(Gear.STONY_VEGAROCK, Tv.Tube.FLAT, 14.3F, 13.7F, 1.46F, 12.6F, 28, false, List.of(
            new Button("channel", -1, 9.9, 0.6, 11.1, 3.4), new Button("channel", 1, 11.1, 0.6, 12.3, 3.4), new Button("volume", -1, 12.3, 0.6, 13.5, 3.4), new Button("volume", 1, 13.5, 0.6, 15, 3.4))),
    /** With a video recorder in the same case. */
    DAEWOOD(Gear.DAEWOOD_COMBO, Tv.Tube.GOOD, 13.4F, 13.2F, 1.96F, 10.8F, 18, false, List.of(
            new Button("eject", 0, 1.4, 0.6, 3.4, 2.1), new Button("stop", 0, 4.2, 0.6, 5.5, 2.1), new Button("rew", 0, 5.5, 0.6, 6.8, 2.1), new Button("play", 0, 6.8, 0.6, 8.1, 2.1),
            new Button("ff", 0, 8.1, 0.6, 9.4, 2.1), new Button("rec", 0, 9.4, 0.6, 10.7, 2.1),
            new Button("channel", 1, 11.1, 1.35, 12.7, 2.1), new Button("channel", -1, 11.1, 0.6, 12.7, 1.35), new Button("volume", 1, 12.7, 1.35, 14.4, 2.1), new Button("volume", -1, 12.7, 0.6, 14.4, 1.35))),
    /** Small ones with an antenna of their own, for when nothing else works any more. */
    PORTAVISION(Gear.MEMOROCK_PORTAVISION, Tv.Tube.SMALL, 11.9F, 6.9F, 4.96F, 5.6F, 12, false, List.of(
            new Button("volume", -1, 10, 4.6, 11.15, 7), new Button("volume", 1, 11.15, 4.6, 12.4, 7),
            new Button("channel", -1, 3.6, 0.3, 4.75, 2.5), new Button("channel", 1, 4.75, 0.3, 6, 2.5), new Button("band", 1, 9.9, 0.3, 12.4, 2.5))),
    MULESTANG(Gear.MULESTANG_DELUXE, Tv.Tube.SMALL, 13.35F, 6.7F, 4.96F, 6.4F, 14, true, List.of(
            new Button("channel", -1, 9.4, 4.2, 11.6, 7.2), new Button("channel", 1, 11.6, 4.2, 13.8, 7.2),
            new Button("volume", -1, 9.4, 1.9, 10.5, 4.2), new Button("volume", 1, 10.5, 1.9, 11.7, 4.2), new Button("band", 1, 11.7, 1.9, 13.8, 4.2)));

    /** Something on the front that a player can press. X counts from the left as a player sees it. */
    public record Button(String what, int value, double x0, double y0, double x1, double y1) {
        boolean at(double x, double y) {
            return x >= x0 && x < x1 && y >= y0 && y < y1;
        }
    }

    public final Gear gear;
    public final Tv.Tube tube;
    /** The top left corner of the picture as a player sees it, and its size, in model units. */
    public final float left, top, front, wide, high;
    /** How many blocks away it is heard. */
    final double reach;
    /** Whether it also has FM and medium wave. */
    public final boolean radio;
    final List<Button> buttons;

    TvSet(Gear gear, Tv.Tube tube, float left, float top, float front, float wide, double reach, boolean radio, List<Button> buttons) {
        this.gear = gear;
        this.tube = tube;
        this.left = left;
        this.top = top;
        this.front = front;
        this.wide = wide;
        high = wide * 3 / 4;
        this.reach = reach;
        this.radio = radio;
        this.buttons = buttons;
    }

    static TvSet of(Gear gear) {
        for (TvSet set : values()) if (set.gear == gear) return set;
        throw new IllegalArgumentException(gear.id());
    }

    /** Whether it has a telescopic antenna, no video sockets, and nothing that writes on the picture. */
    public boolean portable() {
        return tube.mono();
    }

    public boolean deck() {
        return this == DAEWOOD;
    }

    /** Whether it shows blue instead of noise. */
    public boolean blue() {
        return this == DAEWOOD || this == VEGAROCK;
    }

    Button button(double x, double y) {
        for (Button button : buttons) if (button.at(x, y)) return button;
        return null;
    }
}
