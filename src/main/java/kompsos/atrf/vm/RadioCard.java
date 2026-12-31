package kompsos.atrf.vm;

import kompsos.atrf.radio.Air;
import kompsos.atrf.radio.Broadcast;
import kompsos.atrf.radio.Picture;
import kompsos.atrf.radio.SlowScan;
import kompsos.atrf.radio.Teletype;
import kompsos.atrf.radio.Tone;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Joins a computer to an analog radio with an audio cable. It turns text, photos and network data into sound and back.
 * Text is what teletypes send, and photos are what photo fax machines send, so both ends don't need a computer.
 *
 * <p>The machine uses the files in /mnt/atrf/radio, and the game calls {@link #tick} once per tick.
 */
public final class RadioCard extends Nic {
    public static final int BYTES_PER_TICK = 120;
    /** Names of computers that weren't heard for this long are forgotten. Every computer calls out twice in that time. */
    private static final int FORGET = 1200;
    private static final int MOST_TEXT = 8000;
    private static final String HEADER = "P6\n" + Picture.WIDTH + " " + Picture.HEIGHT + "\n255\n";

    /** What the card can see and do of the radio on the other end of its cable. */
    public interface Tuner {
        int khz();

        Air.Mode mode();

        double strength();

        boolean canSend();

        void tune(int khz);

        /** What the frequency has on top of whole kHz, from 0 to 999. Only sideband and Morse need it. */
        default int hz() {
            return 0;
        }

        /** Tunes to a frequency in Hz. */
        default void tuneFinely(long hz) {
            tune((int) (hz / 1000));
        }

        /** The modes that it knows. */
        default List<Air.Mode> modes() {
            return List.of(Air.Mode.AM, Air.Mode.FM);
        }

        /** The mode that a button leads to. Below 10 MHz people use the lower sideband, and the upper one above, so that one comes first. */
        default Air.Mode nextMode() {
            final boolean low = khz() < 10_000;
            final List<Air.Mode> all = new ArrayList<>(List.of(Air.Mode.AM, Air.Mode.FM, low ? Air.Mode.LSB : Air.Mode.USB, low ? Air.Mode.USB : Air.Mode.LSB, Air.Mode.CW));
            if (Broadcast.has(khz())) all.add(Air.Mode.WFM);
            all.retainAll(modes());
            return all.get((all.indexOf(mode()) + 1) % all.size());
        }

        void mode(Air.Mode mode);

        /** Decibels for each kHz, with the one it is tuned to in the middle. */
        byte[] scope();

        /** How many kHz the scope shows. */
        default int span() {
            return 128;
        }

        default void span(int khz) {}

        default void volume(int to) {}

        /** Tunes to the signal nearest to a frequency, or to the frequency itself. */
        default void pick(int khz) {
            tune(khz);
        }

        /** What can be heard, one "khz mode decibels" per line. */
        String stations();
    }

    /** Set by the game: whether there is a card or an adapter, what it is called, and whether its audio cable is plugged in. */
    public volatile boolean fitted, cable;
    public volatile String kind = "";

    private final Queue<String> commands = new ConcurrentLinkedQueue<>();
    private final Teletype.Sender typing = new Teletype.Sender();
    private Teletype.Receiver hearing = new Teletype.Receiver();
    private SlowScan.Receiver scanning = new SlowScan.Receiver();
    private volatile SlowScan.Sender photo;
    private final StringBuilder text = new StringBuilder();
    private ByteArrayOutputStream loaded = new ByteArrayOutputStream();
    private volatile byte[] picture;
    private volatile int photos;
    private volatile String state = "none";
    private volatile byte[] scope = new byte[0];
    private volatile long scopeAsked, stationsAsked;
    private volatile String stations = "";

    /** Two seconds of recorded sound that waits to be sent, at twice the rate of a tone. */
    private final short[] sound = new short[Tone.RATE * 2 * 2];
    private final SoundCard.Samples samples = new SoundCard.Samples();
    private int soundFirst, soundCount, soundBefore, slowLast;
    private boolean soundRuns;

    private volatile boolean data;
    private final Map<RadioCard, Long> heardFrom = new LinkedHashMap<>();
    private final Tone tone = new Tone();
    private int waitFor, holdFor;
    private long nextCall;

    // ---------------------------------------------------------------- for the computer

    /** "khz mode strength doing percent photos network", or one word when something is missing. */
    String state() {
        return !fitted ? "none" : state;
    }

    void command(String line) {
        commands.add(line);
    }

    synchronized byte[] takeText() {
        final byte[] bytes = text.toString().getBytes(StandardCharsets.UTF_8);
        text.setLength(0);
        return bytes;
    }

    void type(byte[] bytes) {
        if (fitted && on) typing.send(new String(bytes, StandardCharsets.UTF_8));
    }

    /** The last photo that came in, or as much of it as is there, as a picture file. */
    byte[] photo() {
        final byte[] now = picture;
        return now == null ? new byte[0] : file(now);
    }

    public static byte[] file(byte[] rgb) {
        final byte[] header = HEADER.getBytes(StandardCharsets.US_ASCII), file = new byte[header.length + rgb.length];
        System.arraycopy(header, 0, file, 0, header.length);
        System.arraycopy(rgb, 0, file, header.length, rgb.length);
        return file;
    }

    /** Takes a picture file piece by piece. The command "photo" sends it. */
    synchronized void load(byte[] bytes) {
        if (loaded.size() + bytes.length <= Picture.BYTES + 100) loaded.writeBytes(bytes);
    }

    private synchronized Picture takeLoaded() {
        final byte[] file = loaded.toByteArray();
        loaded = new ByteArrayOutputStream();
        final byte[] rgb = new byte[Picture.BYTES];
        if (file.length != HEADER.length() + rgb.length) return null;
        System.arraycopy(file, HEADER.length(), rgb, 0, rgb.length);
        return new Picture(rgb);
    }

    private void keep(int sample) {
        if (soundCount < sound.length) sound[(soundFirst + soundCount++) % sound.length] = (short) sample;
    }

    /** Samples with 16 bits. */
    synchronized void record(byte[] bytes) {
        if (fitted && on) samples.read(bytes, this::keep);
    }

    /** From an older system: half as many samples, a byte for each, with silence at 128. */
    synchronized void recordSlow(byte[] bytes) {
        if (!fitted || !on) return;
        for (byte b : bytes) {
            final int now = ((b & 255) - 128) * 256;
            keep((slowLast + now) / 2);
            keep(now);
            slowLast = now;
        }
    }

    /** How many bytes for {@link #record} still fit, or why none do. */
    synchronized String room() {
        return !fitted ? "no card" : Integer.toString((sound.length - soundCount) * 2);
    }

    /** The same for {@link #recordSlow}. */
    synchronized String free() {
        return !fitted ? "no card" : Integer.toString((sound.length - soundCount) / 2);
    }

    private synchronized void quiet() {
        soundCount = slowLast = 0;
        soundRuns = false;
        samples.forget();
    }

    /** The next tick of recorded sound, or null. It starts once enough is there, so that it doesn't stutter. */
    private synchronized Air.Burst play() {
        final boolean all = soundCount == soundBefore; // Nothing more came.
        soundBefore = soundCount;
        if (soundCount == 0) soundRuns = false;
        else if (soundCount >= Tone.TICK * 2 * 8 || all) soundRuns = true;
        if (!soundRuns) {
            if (soundCount == 0) samples.forget(); // The next sound starts anew.
            return null;
        }
        final short[] out = new short[Tone.TICK * 2];
        for (int i = 0; i < out.length && soundCount > 0; i++, soundCount--) {
            out[i] = (short) (sound[soundFirst] * 25 / 32);
            soundFirst = (soundFirst + 1) % sound.length;
        }
        soundBefore = soundCount;
        return Air.Burst.fine(out);
    }

    byte[] scope() {
        scopeAsked = System.nanoTime();
        return scope;
    }

    String stations() {
        stationsAsked = System.nanoTime();
        return stations;
    }

    // ---------------------------------------------------------------- once per tick, on the thread of the game

    /**
     * @param heard what came through the audio cable, or null
     * @param radio the radio on the other end, or null when that is something else
     * @return what goes into the audio cable, or null
     */
    public Air.Burst tick(long now, Air.Burst heard, Tuner radio) {
        if (!on || !fitted) {
            commands.clear();
            if (typing.busy()) typing.stop();
            photo = null;
            quiet();
            data = false;
            state = "off";
            return null;
        }
        for (String command; (command = commands.poll()) != null; ) obey(command.toLowerCase(Locale.ROOT).split("\\s+"), radio);
        if (radio != null && System.nanoTime() - scopeAsked < 2_000_000_000L) {
            if (now % 4 == 0) scope = radio.scope();
        } else if (radio == null) scope = new byte[0];
        if (radio == null || System.nanoTime() - stationsAsked > 5_000_000_000L) stations = "";
        else if (now % 4 == 0) stations = radio.stations();
        if (radio != null && !radio.canSend()) {
            if (typing.busy()) typing.stop();
            photo = null;
            quiet();
            data = false;
        }
        if (heard != null) hear(now, heard);
        heardFrom.values().removeIf(last -> now - last > FORGET);
        if (now % 20 == 0) join(new ArrayList<>(heardFrom.keySet()));

        final Air.Burst out = speak(now);
        final String doing = !cable ? "unplugged" : typing.busy() ? "text" : photo != null ? "photo" : soundRuns ? "sound" : out != null ? "data" : scanning.line() >= 0 ? "photo-in" : "idle";
        final int percent = photo != null ? (int) (photo.done() * 100) : scanning.line() >= 0 ? scanning.line() * 100 / Picture.HEIGHT : 0;
        state = (radio == null ? "0 none 0 " : radio.khz() + " " + radio.mode().name().toLowerCase(Locale.ROOT) + " " + (int) Math.max(0, radio.strength()) + " ")
                + doing + " " + percent + " " + photos + " " + (data ? "on" : "off") + " " + (radio == null || radio.canSend() ? "sends" : "receives") + " " + (radio == null ? 128 : radio.span())
                + " " + (radio == null ? 0 : radio.hz());
        return cable ? out : null;
    }

    private void obey(String[] words, Tuner radio) {
        switch (words[0]) {
            case "tune" -> {
                if (radio != null && words.length > 1 && words[1].matches("\\d{1,7}(\\.\\d{1,3})?")) radio.tuneFinely(new java.math.BigDecimal(words[1]).movePointRight(3).longValue());
            }
            case "pick" -> {
                if (radio != null && words.length > 1 && words[1].matches("\\d{1,7}")) radio.pick(Integer.parseInt(words[1]));
            }
            case "span" -> {
                if (radio != null && words.length > 1 && words[1].matches("\\d{1,6}")) radio.span(Integer.parseInt(words[1]));
            }
            case "volume" -> {
                if (radio != null && words.length > 1 && words[1].matches("\\d")) radio.volume(Integer.parseInt(words[1]));
            }
            case "mode" -> {
                if (radio == null || words.length < 2) return;
                if (words[1].equals("next")) radio.mode(radio.nextMode());
                for (Air.Mode mode : radio.modes()) if (mode.name().equalsIgnoreCase(words[1])) radio.mode(mode);
            }
            case "photo" -> {
                final Picture ready = takeLoaded();
                if (ready != null) photo = new SlowScan.Sender(ready);
            }
            case "clear" -> takeLoaded();
            case "stop" -> {
                typing.stop();
                photo = null;
                quiet();
            }
            case "network" -> {
                data = words.length > 1 && words[1].equals("on");
                nextCall = 0;
                if (!data) heardFrom.clear();
            }
            default -> {}
        }
    }

    private void hear(long now, Air.Burst heard) {
        final boolean noise = heard.sender() != null;
        final String letters = noise ? "" : hearing.hear(heard.sound());
        if (!letters.isEmpty()) synchronized (this) {
            text.append(letters);
            if (text.length() > MOST_TEXT) text.delete(0, text.length() - MOST_TEXT);
        }
        if (!noise) {
            final int before = scanning.line();
            final boolean ready = scanning.hear(heard.sound());
            if (scanning.picture() != null && (ready || scanning.line() / 8 != before / 8)) picture = scanning.picture().rgb.clone();
            if (ready) photos++;
        }
        if (heard.sender() instanceof RadioCard other && other != this) {
            waitFor = 2 + (int) (Math.random() * 8); // One at a time.
            if (data) {
                heardFrom.put(other, now);
                heard.frames().forEach(this::arrive);
            }
        }
    }

    private Air.Burst speak(long now) {
        if (typing.busy()) return new Air.Burst(typing.tick());
        final SlowScan.Sender sending = photo;
        if (sending != null) {
            final short[] sound = sending.tick();
            if (sound != null) return new Air.Burst(sound);
            photo = null;
        }
        final Air.Burst music = play();
        if (music != null) return music;
        if (!data || !cable) return null;
        if (waitFor > 0) {
            waitFor--;
            return null;
        }
        final List<byte[]> frames = due();
        // Calls out from time to time, so that the others know that this computer is there.
        if (frames.isEmpty() && !full() && holdFor <= 0 && now < nextCall) return null;
        if (frames.isEmpty() && holdFor <= 0) holdFor = 3;
        if (!frames.isEmpty()) holdFor = 2;
        holdFor--;
        nextCall = now + 400 + (int) (Math.random() * 200);
        final short[] sound = new short[Tone.TICK];
        double pitch = 1200;
        final short[][] tones = {tone.tick(1200), tone.tick(2200)};
        for (int i = 0; i < sound.length; i++) {
            if (i % 9 == 0) pitch = Math.random() < 0.5 ? 0 : 1;
            sound[i] = tones[(int) pitch][i];
        }
        return new Air.Burst(sound, this, frames);
    }
}
