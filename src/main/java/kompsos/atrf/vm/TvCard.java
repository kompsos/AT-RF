package kompsos.atrf.vm;

import kompsos.atrf.radio.Air;
import kompsos.atrf.radio.Frame;
import kompsos.atrf.radio.Picture;
import kompsos.atrf.radio.Tv;

import java.util.Locale;
import java.util.Queue;
import java.util.Random;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/** Television for a computer. It turns pictures into the colors of the screen itself, because the processor would be too slow. */
public final class TvCard {
    private static final long USED = 3_000_000_000L;
    private static final int[] GRID = {0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5};

    /** The nearest of the first 16 colors for 16 steps of red, green and blue each. */
    private static final byte[] NEAREST = new byte[4096];

    static {
        for (int i = 0; i < NEAREST.length; i++) {
            int best = Integer.MAX_VALUE;
            for (int k = 0; k < 16; k++) {
                final int c = Gpu.PALETTE[k], r = (c >> 16 & 255) - (i >> 8) * 17, g = (c >> 8 & 255) - (i >> 4 & 15) * 17, b = (c & 255) - (i & 15) * 17, far = r * r * 3 + g * g * 6 + b * b;
                if (far >= best) continue;
                best = far;
                NEAREST[i] = (byte) k;
            }
        }
    }

    /** What it is, or empty when there is nothing. */
    public volatile String kind = "";
    private final Queue<String> commands = new ConcurrentLinkedQueue<>();
    private volatile int channel = 7;
    private volatile String state = "none", channels = "";
    private volatile long asked = System.nanoTime() - USED, scanned = asked;
    private volatile Air.Show show = new Air.Show(null, -30, 60);
    private volatile boolean video;
    private volatile int pictures;

    // ---------------------------------------------------------------- for the computer

    /** "channel strength source antenna video pictures", where the source is a channel or the video socket. */
    String state() {
        asked = System.nanoTime();
        return kind.isEmpty() ? "none" : state;
    }

    /** One "channel decibels" per line. */
    String channels() {
        scanned = System.nanoTime();
        return channels;
    }

    void command(String line) {
        commands.add(line);
    }

    private Picture picture() {
        asked = System.nanoTime();
        final Air.Show now = show;
        final Picture picture = new Picture();
        Tv.show(now.frame(), now.strength(), now.clash(), new Random(), picture);
        return picture;
    }

    byte[] photo() {
        return RadioCard.file(picture().rgb);
    }

    /**
     * One color number for each dot, from the six shades of red, green and blue that all screens with 256 colors have.
     *
     * @param colors how many the screen has
     */
    byte[] frame(int colors) {
        final byte[] rgb = picture().rgb, dots = new byte[Picture.WIDTH * Picture.HEIGHT];
        if (colors < 16) {
            for (int i = 0; i < dots.length; i++) {
                dots[i] = (byte) ((rgb[i * 3] & 255) * 77 + (rgb[i * 3 + 1] & 255) * 150 + (rgb[i * 3 + 2] & 255) * 29 >> 8 > GRID[(i / Picture.WIDTH & 3) << 2 | i & 3] * 16 + 8 ? 1 : 0);
            }
            return dots;
        }
        if (colors < 256) {
            for (int i = 0; i < dots.length; i++) {
                final int d = GRID[(i / Picture.WIDTH & 3) << 2 | i & 3] * 5 - 37;
                int at = 0;
                for (int k = 0; k < 3; k++) at = at << 4 | Math.clamp((rgb[i * 3 + k] & 255) + d, 0, 255) >> 4;
                dots[i] = NEAREST[at];
            }
            return dots;
        }
        for (int i = 0; i < dots.length; i++) {
            final int d = GRID[(i / Picture.WIDTH & 3) << 2 | i & 3] * 3 + 1;
            dots[i] = (byte) (16 + ((rgb[i * 3] & 255) + d) / 51 * 36 + ((rgb[i * 3 + 1] & 255) + d) / 51 * 6 + ((rgb[i * 3 + 2] & 255) + d) / 51);
        }
        return dots;
    }

    // ---------------------------------------------------------------- once per tick, on the thread of the game

    /** Whether it shows the video socket now. A camera only works when somebody looks. */
    public boolean wantsVideo() {
        return video && System.nanoTime() - asked < USED;
    }

    /**
     * @param plugged whether there is something in the video socket
     * @param direct the picture from there
     * @return the sound of the channel, or null
     */
    public short[] tick(long now, Air.Antenna antenna, boolean plugged, Frame direct, Air.Land land, Random random) {
        for (String command; (command = commands.poll()) != null; ) {
            final String[] words = command.trim().toLowerCase(Locale.ROOT).split("\\s+");
            if (words[0].equals("video")) video = true;
            else if (words[0].equals("channel") && words.length > 1 && words[1].matches("\\d{1,2}")) {
                channel = Math.clamp(Integer.parseInt(words[1]), Tv.FIRST, Tv.LAST);
                video = false;
            }
        }
        if (kind.isEmpty()) return null;
        if (antenna != null && System.nanoTime() - scanned < USED && now % 10 == 0) {
            final TreeMap<Integer, Integer> found = new TreeMap<>();
            for (Air.Heard h : Air.WORLD.receive(now, antenna, 0, 1_000_000, land)) {
                if (h.what().picture() == null || h.strength() < Air.AUDIBLE) continue;
                for (int c = Tv.FIRST; c <= Tv.LAST; c++) if (Tv.khz(c) == h.what().khz()) found.merge(c, (int) h.strength(), Math::max);
            }
            final StringBuilder lines = new StringBuilder();
            found.forEach((c, strength) -> lines.append(c).append(' ').append(strength).append('\n'));
            channels = lines.toString();
        } else if (antenna == null) channels = "";
        short[] sound = null;
        if (System.nanoTime() - asked < USED) {
            final Air.Show before = show;
            if (video) show = new Air.Show(direct, direct == null ? -30 : 60, 60);
            else if (antenna == null) show = new Air.Show(null, -30, 60);
            else {
                show = Air.WORLD.watch(now, antenna, Tv.khz(channel), land);
                final Air.Reception heard = Air.WORLD.listen(now, antenna, Tv.khz(channel) + Tv.SOUND, Air.Mode.FM, land, random);
                if (heard.strength() > 6) sound = heard.sound();
            }
            if (before.frame() != show.frame()) pictures++;
        }
        state = channel + " " + (int) Math.max(0, show.strength()) + " " + (video ? "video" : "channel") + " " + (antenna == null || antenna.gain() == Air.BARE ? "no" : "yes") + " " + (plugged ? "yes" : "no") + " " + pictures;
        return sound;
    }
}
