package kompsos.atrf.radio;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Everything that is on the air. Each transmitter says in every tick what it sends, and receivers hear what was sent in the
 * tick before. How strong a signal arrives depends on power, antennas, distance and what is in between. Everything else is noise.
 */
public final class Air {
    public enum Mode {
        /** Far, but every bit of noise is heard. Stations on the same frequency are heard together. */
        AM(3),
        /** Clear until the signal is too weak, then gone. Only the strongest station is heard. */
        FM(5),
        /** Television. Takes much more room. */
        TV(3000),
        /** Half of AM, without the wave in the middle: farther with the same power, but only right when tuned to a few Hz. */
        LSB(2), USB(2),
        /** Morse: a wave that is there or not. The receiver makes a tone of it. Reaches farthest. */
        CW(0.5),
        /** What broadcast stations use, between 88 and 108 MHz. Takes twenty times as much room as FM, for high tones and little noise. */
        WFM(100);

        /** How far off a receiver can be tuned before it hears much less, in kHz. */
        final double width;

        Mode(double width) {
            this.width = width;
        }

        /** The one that was saved. Older worlds only know whether it was FM. */
        public static Mode saved(String name, boolean fm, List<Mode> known) {
            for (Mode mode : known) if (mode.name().equals(name)) return mode;
            final Mode old = fm ? FM : AM;
            return known.contains(old) ? old : known.getFirst();
        }

        /** Whether it matters to a few Hz how a receiver is tuned. */
        public boolean fine() {
            return sideband() || this == CW;
        }

        /** Clear or gone, and only the strongest station. */
        public boolean fm() {
            return this == FM || this == WFM;
        }

        public boolean sideband() {
            return this == LSB || this == USB;
        }
    }

    /**
     * @param world antennas in different worlds never hear each other
     * @param gain decibels to the front, compared to a simple whip near the ground
     * @param yaw where a beam points, in degrees as Minecraft counts them. NaN for an antenna that works the same all around
     * @param pattern what it does with each frequency and direction, or null for one that takes every frequency
     * @param cable how many blocks of cable lead to it
     */
    public record Antenna(Object world, double x, double y, double z, double gain, double yaw, Pattern pattern, double cable) {
        /** From this mismatch on a radio sends with less power, so that nothing breaks. */
        private static final double MISMATCH = 2;

        public Antenna(Object world, double x, double y, double z, double gain, double yaw, Pattern pattern) {
            this(world, x, y, z, gain, yaw, pattern, 0);
        }

        public Antenna(Object world, double x, double y, double z, double gain, double yaw) {
            this(world, x, y, z, gain, yaw, null);
        }

        /** The same at the end of a cable. */
        public Antenna on(double cable) {
            return new Antenna(world, x, y, z, gain, yaw, pattern, cable);
        }

        /** The same one, even if each has a cable of its own to it. */
        boolean is(Antenna other) {
            return equals(other.cable == cable ? other : other.on(cable));
        }

        /** How badly it fits a frequency. 1 is perfect, and from 3 on something should be done about it. */
        public double swr(int khz) {
            return pattern == null ? 1.5 : Math.min(10, 1.2 * Math.pow(4, pattern.octaves(khz)));
        }

        /** Decibels that a radio takes away from its power because of that. */
        public static double careful(double swr) {
            return Math.clamp(10 * Math.log10(swr / MISMATCH), 0, 7);
        }

        double toward(Antenna other, int khz) {
            final double best = gain - Waves.cable(cable, khz) + (pattern == null ? 0 : pattern.gain(khz));
            if (Double.isNaN(yaw)) return best;
            final double to = Math.toDegrees(Math.atan2(-(other.x - x), other.z - z));
            final double off = Math.abs(((to - yaw) % 360 + 540) % 360 - 180);
            return best - (pattern == null ? Math.min(gain + 12, 3 * off * off / 900) : pattern.loss(off));
        }

        double distance(Antenna other) {
            return Math.sqrt((x - other.x) * (x - other.x) + (y - other.y) * (y - other.y) + (z - other.z) * (z - other.z));
        }
    }

    /**
     * How a kind of antenna works.
     *
     * @param gain decibels compared to a simple whip, on the frequencies it is made for
     * @param low the first of these, in kHz
     * @param high the last
     * @param half degrees to the side at which half of the power is gone
     * @param least the most decibels that a wrong direction takes. 0 for an antenna that works the same all around
     * @param twoSided it works as well to the back as to the front, and not to the sides
     */
    public record Pattern(double gain, int low, int high, double half, double least, boolean twoSided) {
        /** What every doubling away from its own frequencies takes, and the most that all of them do. */
        private static final double OCTAVE = 6, MOST = 20;

        /** How far a frequency is outside, in doublings. */
        double octaves(int khz) {
            return Math.log(khz < low ? (double) low / khz : khz > high ? (double) khz / high : 1) / Math.log(2);
        }

        double gain(int khz) {
            return gain - Math.min(MOST, OCTAVE * octaves(khz));
        }

        double loss(double off) {
            if (least == 0) return 0;
            if (twoSided) return Math.min(least, -20 * Math.log10(Math.abs(Math.cos(Math.toRadians(off))) + 1e-9));
            return Math.min(least, 3 * off * off / (half * half));
        }
    }

    /** How many decibels the ground and buildings between two antennas take. The game knows. */
    public interface Land {
        double loss(Antenna from, Antenna to, int khz);
    }

    /** What the world does to signals. The game knows. */
    public interface Conditions {
        /** 1 by day, 0 at night, or NaN where there is no sky that sends anything back. */
        double day(Object world);

        /** Whether day and night count at all. Without them, short waves only go along the ground, and don't fade there. */
        boolean dayAndNight();

        /** How high the sea is. */
        double sea(Object world);

        /** What the ground above an antenna takes. */
        double roof(Antenna antenna, int khz);

        /** All distances are as many times shorter as they are. */
        double reach();

        /** Whether strong transmitters disturb what is next to them. */
        boolean interference();

        /** Whether there is noise on short waves. */
        boolean hiss();

        /** How loud lightning is at an antenna in this tick, on 3.5 MHz, compared to the noise. Far below 0 when there is none. */
        double crash(Antenna at, long tick);
    }

    /**
     * What one transmitter sends in one tick.
     *
     * @param hz what the frequency has on top of whole kHz, from 0 to 999
     * @param power decibels above one watt
     * @param burst sound and data, or null for television
     * @param picture for television
     * @param rough it disturbs television and other radios next to it
     */
    public record Emission(Antenna from, int khz, int hz, Mode mode, double power, Burst burst, Frame picture, boolean rough) {
        public Emission(Antenna from, int khz, Mode mode, double power, Burst burst, Frame picture) {
            this(from, khz, 0, mode, power, burst, picture, false);
        }

        /** Hz above another frequency. */
        double above(int khz, int hz) {
            return (this.khz - khz) * 1000.0 + this.hz - hz;
        }
    }

    /**
     * What a device sends through a radio in one tick.
     *
     * @param sender what sends data, or null
     * @param frames data that ended in this tick
     */
    public record Burst(short[] sound, Object sender, List<byte[]> frames, short[] fine, Quality quality) {
        public Burst(short[] sound) {
            this(sound, null, List.of());
        }

        public Burst(short[] sound, Object sender, List<byte[]> frames) {
            this(sound, sender, frames, null, Quality.ROUGH);
        }

        /** From one tick at twice the rate. */
        public static Burst fine(short[] fine) {
            final short[] sound = new short[fine.length / 2];
            for (int i = 0; i < sound.length; i++) sound[i] = (short) ((fine[i * 2] + fine[i * 2 + 1]) / 2);
            return new Burst(sound, null, List.of(), fine, Quality.CLEAR);
        }

        /** The sound at twice the rate, made up from the other one when there is none. */
        double fineAt(int i) {
            return fine != null ? fine[i] : (i & 1) == 0 ? sound[i / 2] : (sound[i / 2] + sound[Math.min(i / 2 + 1, sound.length - 1)]) / 2.0;
        }
    }

    /** One that a receiver can hear. */
    public record Heard(Emission what, double strength) {}

    /**
     * What a receiver hears in one tick.
     *
     * @param strength decibels above the noise, or less than 0 when there is nothing
     * @param sender whose data this is, or null
     */
    public record Reception(double strength, short[] sound, Object sender, List<byte[]> frames, short[] fine) {
        public Reception(double strength, short[] sound, Object sender, List<byte[]> frames) {
            this(strength, sound, sender, frames, null);
        }
    }

    /** Decibels that remain at one block from one watt. Ten watts are heard well at 1000 blocks when nothing is in the way. */
    private static final double START = 70;
    /** From here on there is something worth hearing. */
    public static final double AUDIBLE = 3;

    /** What the wires inside a receiver hear when there is no antenna, compared to a whip. Only what is strong and near. */
    public static final double BARE = -36;

    /** A radio disturbs others up to so many blocks away, when it is so strong there. */
    private static final double CLOSE = 32, TOO_STRONG = 60;

    public static final Air WORLD = new Air();

    /** Null for a world without weather, sky and horizon. */
    public volatile Conditions conditions;

    private final List<List<Emission>> ticks = List.of(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
    private final long[] when = {-1, -1, -1};

    /** Forgets everything. For when a world closes. */
    public void clear() {
        for (List<Emission> tick : ticks) tick.clear();
        java.util.Arrays.fill(when, -1);
    }

    private List<Emission> of(long tick) {
        final int i = (int) Math.floorMod(tick, 3L);
        if (when[i] != tick) {
            ticks.get(i).clear();
            when[i] = tick;
        }
        return ticks.get(i);
    }

    public void send(long tick, Emission emission) {
        of(tick).add(emission);
    }

    /**
     * What a television gets.
     *
     * @param frame the picture, or null
     * @param clash decibels between this station and the next one on the channel
     */
    public record Show(Frame frame, double strength, double clash) {}

    /** The strongest television station on a frequency. */
    public Show watch(long tick, Antenna at, int khz, Land land) {
        Heard best = null;
        double second = -30;
        for (Heard h : receive(tick, at, khz, 1500, land)) {
            if (h.what.picture == null) continue;
            if (best == null) best = h;
            else second = Math.max(second, h.strength);
        }
        if (best == null) return new Show(null, -30, 60);
        final double over = disturbed(tick, at, khz, 0, land);
        return new Show(best.what.picture, best.strength, Math.min(best.strength - Math.max(0, second), over > 0 ? Math.max(8, 26 - 1.5 * over) : 60));
    }

    /** Everything that reaches an antenna on any frequency near this one, strongest first. */
    public List<Heard> receive(long tick, Antenna at, int khz, double width, Land land) {
        final List<Heard> found = new ArrayList<>();
        for (Emission e : of(tick - 1)) {
            if (!e.from.world().equals(at.world()) || Math.abs(e.khz - khz) > width || e.from.is(at)) continue;
            final double strength = strength(tick, e, at, land);
            if (strength > -20) found.add(new Heard(e, strength));
        }
        found.sort((a, b) -> Double.compare(b.strength, a.strength));
        return found;
    }

    private double strength(long tick, Emission e, Antenna at, Land land) {
        return e.power + START + e.from.toward(at, e.khz) + at.toward(e.from, e.khz) - way(tick, e.from, at, e.khz, land);
    }

    /** By how many decibels a radio nearby on another frequency is too strong. 0 when none is. */
    private double disturbed(long tick, Antenna at, int khz, double width, Land land) {
        final Conditions world = conditions;
        if (world == null || !world.interference()) return 0;
        double most = 0;
        for (Emission e : of(tick - 1)) {
            if (!e.rough || !e.from.world().equals(at.world()) || Math.abs(e.khz - khz) <= width || e.from.is(at) || e.from.distance(at) > CLOSE) continue;
            most = Math.max(most, strength(tick, e, at, land) - TOO_STRONG);
        }
        return most;
    }

    /** What is lost between two antennas, and in the noise at the second one. */
    private double way(long tick, Antenna from, Antenna at, int khz, Land land) {
        final Conditions world = conditions;
        final double ground = land.loss(from, at, khz), mhz = khz / 1000.0;
        if (world == null) return Waves.spread(from.distance(at)) + ground;
        final double d = from.distance(at) / world.reach();
        if (khz >= Waves.SHORT) {
            final double sea = world.sea(at.world());
            return Waves.line(d, Waves.horizon(from.y - sea, at.y - sea)) + ground;
        }
        final double hiss = world.hiss() ? Waves.hiss(mhz) : 0;
        if (!world.dayAndNight()) return Waves.spread(d) + ground + hiss;
        final double along = Waves.ground(mhz, d) + ground, day = world.day(at.world());
        if (Double.isNaN(day)) return along + hiss;
        return hiss + Waves.both(along, Waves.sky(mhz, d, day) + Waves.fading(tick, from, at) + world.roof(from, khz) + world.roof(at, khz));
    }

    /** How loud lightning is on a frequency, in decibels compared to the noise. */
    public double crash(long tick, Antenna at, int khz, Mode mode) {
        final Conditions world = conditions;
        if (world == null || mode == Mode.TV) return -100;
        return world.crash(at, tick) - 20 * Math.log10(Math.max(1, khz / 3500.0)) - (mode.fm() ? 25 : 0) + Math.min(0, at.gain);
    }

    private static double off(double hz, double width) {
        final double off = hz / 1000 / width;
        return 6 * off * off;
    }

    /** No station is exactly on its frequency. In AM that is heard when two are on the same one. */
    private static double error(Antenna a) {
        return Math.floorMod((int) Math.floor(a.x) * 7919 + (int) Math.floor(a.z) * 104_729 + (int) Math.floor(a.y) * 31, 41) - 20;
    }

    /** What comes out of a receiver that is tuned to a frequency. */
    public Reception listen(long tick, Antenna at, int khz, Mode mode, Land land, Random random) {
        return listen(tick, at, khz, mode, land, random, Quality.ROUGH);
    }

    /** The same for a receiver that is this good. Only the best one gets the high tones, when something on the air has them. */
    public Reception listen(long tick, Antenna at, int khz, Mode mode, Land land, Random random, Quality quality) {
        return listen(tick, at, khz, 0, mode, land, random, quality);
    }

    /** The same with a frequency to the Hz. */
    public Reception listen(long tick, Antenna at, int khz, int hz, Mode mode, Land land, Random random, Quality quality) {
        final List<Heard> all = new ArrayList<>();
        final double disturbed = Math.min(10, disturbed(tick, at, khz, mode.width * 4, land) / 2);
        for (Heard h : receive(tick, at, khz, mode.width * 4, land)) {
            if (h.what.burst == null) continue;
            all.add(new Heard(h.what, h.strength - off(h.what.above(khz, hz), mode.width) - Detector.cost(h.what.mode, mode) - disturbed));
        }
        all.sort((a, b) -> Double.compare(b.strength, a.strength));
        final double strength = all.isEmpty() ? -30 : all.getFirst().strength, second = all.size() < 2 ? -30 : all.get(1).strength;
        final short[] sound = new short[Tone.TICK];
        // Two that are as strong ruin each other. The noise is what is left when both are taken away.
        final double clash = mode.fm() ? Math.max(0, 8 - (strength - second)) * 3 : 0;
        final double clear = mode.fm() ? (strength > 10 ? Math.min(strength + 15, 50) : 25 - (10 - strength) * 4) - clash : strength;
        final double still = Math.pow(10, -clear / 20), level = 1 / Math.max(1, 0.35 + still * 0.8), crash = crash(tick, at, khz, mode);
        // Lightning is louder than everything else, but the receiver only gets so loud.
        final double noise = Math.max(still, Math.min(Math.hypot(still, Math.pow(10, (crash - strength) / 20)), 2 / level));
        final double[] mixed = new double[Tone.TICK];
        double[] fineMixed = null;
        if (quality == Quality.CLEAR) for (Heard h : all) if (h.what.burst.fine() != null && h.what.mode == mode && !mode.sideband() && mode != Mode.CW) fineMixed = new double[Tone.TICK * 2];
        for (Heard h : all) {
            if (h.strength < -10 || mode.fm() && h != all.getFirst()) continue;
            final double part = Math.pow(10, (h.strength - strength) / 20);
            final double[] from = Detector.sound(h.what, before(tick, h.what), mode, h.what.above(khz, hz), tick);
            for (int i = 0; i < mixed.length; i++) mixed[i] += from[i] * part;
            if (fineMixed == null) continue;
            final boolean same = h.what.mode == mode;
            for (int i = 0; i < fineMixed.length; i++) fineMixed[i] += (same ? h.what.burst.fineAt(i) : from[i / 2]) * part;
        }
        if (mode == Mode.AM && all.size() > 1 && all.getFirst().what.mode == Mode.AM) whistle(all, mixed, fineMixed, tick);
        for (int i = 0; i < sound.length; i++) {
            sound[i] = (short) Math.clamp((mixed[i] + (random.nextGaussian() * noise) * Tone.LOUD * 0.7) * level * 0.9, -32000, 32000);
        }
        short[] fine = null;
        if (fineMixed != null) {
            fine = new short[fineMixed.length];
            for (int i = 0; i < fine.length; i++) fine[i] = (short) Math.clamp((fineMixed[i] + (random.nextGaussian() * noise) * Tone.LOUD * 0.7) * level * 0.9, -32000, 32000);
        }
        if (all.isEmpty()) return new Reception(strength, sound, null, List.of(), fine);
        final Emission best = all.getFirst().what;
        final Burst burst = best.burst;
        // Data needs the right mode, and on a sideband the right frequency too. Morse has none.
        final boolean fits = best.mode == mode && mode != Mode.CW && (!mode.sideband() || Math.abs(best.above(khz, hz)) <= 30);
        if (!fits || burst.frames().isEmpty() && burst.sender() == null) return new Reception(strength, sound, null, List.of(), fine);
        final double certain = Math.min(strength, strength - Math.max(second, crash)); // Data can't be told apart from another station either.
        final List<byte[]> frames = new ArrayList<>();
        for (byte[] frame : burst.frames()) if (random.nextDouble() < 1 / (1 + Math.exp((9 - certain) * 1.2))) frames.add(frame);
        return new Reception(strength, sound, certain > 9 ? burst.sender() : null, frames, fine);
    }

    /** What the same station sent in the tick before, or null. */
    private Emission before(long tick, Emission now) {
        if (now.mode.fm()) return null;
        for (Emission e : of(tick - 2)) if (e.burst != null && e.khz == now.khz && e.hz == now.hz && e.mode == now.mode && e.from.equals(now.from)) return e;
        return null;
    }

    /** Several AM stations at once: the waves in their middles make a tone together, or let the volume swing. */
    private static void whistle(List<Heard> all, double[] mixed, double[] fine, long tick) {
        final Heard best = all.getFirst();
        final double[] tones = new double[mixed.length];
        for (Heard h : all.subList(1, all.size())) {
            if (h.strength < -10 || h.what.mode != Mode.AM) continue;
            final double part = Math.pow(10, (h.strength - best.strength) / 20), apart = Math.abs(h.what.above(best.what.khz, best.what.hz) + error(h.what.from) - error(best.what.from));
            if (apart > 3000) continue;
            if (apart >= 50) Detector.tone(tones, apart, Tone.LOUD * part, tick);
            else {
                Detector.swing(mixed, apart, part, tick);
                if (fine != null) for (int i = 0; i < fine.length; i++) fine[i] *= 1 - part * (0.5 - 0.5 * Math.cos(2 * Math.PI * apart * ((tick * Tone.TICK) % (Tone.RATE * 1000L) + i / 2) / Tone.RATE));
            }
        }
        for (int i = 0; i < mixed.length; i++) mixed[i] += tones[i];
        if (fine != null) for (int i = 0; i < fine.length; i++) fine[i] += tones[i / 2];
    }
}
