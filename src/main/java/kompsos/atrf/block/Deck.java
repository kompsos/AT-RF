package kompsos.atrf.block;

import kompsos.atrf.AtRf;
import kompsos.atrf.radio.Air;
import kompsos.atrf.radio.Frame;
import kompsos.atrf.vm.SoundCard;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;

import java.util.UUID;

/** The video recorder in a television. It runs on the server. */
public final class Deck {
    public enum Mode {STOP, PLAY, REC, REW, FF}

    /** How much faster than playing it winds. */
    private static final int FAST = 16;
    /** As clear as a tape can be, in decibels. */
    private static final int CLEAR = 33;

    private ItemStack tape = ItemStack.EMPTY;
    private Mode mode = Mode.STOP;
    /** How far the tape is wound, in ticks. */
    private int at;

    private Tapes.Second playing;
    private int second = -1;

    private Frame[] frames = new Frame[20 / Tapes.PACE];
    private byte[][] sounds = new byte[20][];
    private int strength = CLEAR, taken;
    private final SoundCard.Packer packer = new SoundCard.Packer();

    public ItemStack tape() {
        return tape;
    }

    public Mode mode() {
        return mode;
    }

    /** What the set writes on the picture. */
    String label() {
        return mode.name() + "  " + TapeItem.time((at + taken) / 20);
    }

    private Tapes.Tape open(MinecraftServer server) {
        final TapeItem.Recording on = tape.get(AtRf.TAPE);
        return on == null ? null : Tapes.of(server, on.file());
    }

    void insert(ItemStack stack) {
        tape = stack;
        mode = Mode.STOP;
        final TapeItem.Recording on = tape.get(AtRf.TAPE);
        at = on == null ? 0 : on.at();
        taken = 0;
        second = -1;
    }

    /** What comes out. */
    ItemStack eject(MinecraftServer server) {
        stop(server);
        final ItemStack out = tape;
        tape = ItemStack.EMPTY;
        at = 0;
        return out;
    }

    void stop(MinecraftServer server) {
        if (mode == Mode.REC && taken > 0) { // What is left of the last second stays as it was.
            while (taken < 20) take(taken % Tapes.PACE == 0 ? frames[taken / Tapes.PACE - 1] : null, new byte[0]);
            write(server);
        }
        mode = Mode.STOP;
        taken = 0;
        second = -1;
        note(server);
    }

    /** Writes on the cassette how much is on it. */
    private void note(MinecraftServer server) {
        final TapeItem.Recording on = tape.get(AtRf.TAPE);
        if (on != null) tape.set(AtRf.TAPE, new TapeItem.Recording(on.file(), open(server).seconds(), at));
    }

    /** Presses a button. Returns the end of the key of a message when that doesn't work, or null. */
    String press(MinecraftServer server, Mode wanted) {
        if (tape.isEmpty()) return "none";
        if (mode != Mode.STOP) {
            final boolean same = mode == wanted;
            stop(server);
            if (same) return null;
        }
        if (wanted == Mode.STOP) return null;
        Tapes.Tape open = open(server);
        if (wanted == Mode.REC) {
            if (Tapes.full(server)) return "world_full";
            if (open == null) {
                tape.set(AtRf.TAPE, new TapeItem.Recording(UUID.randomUUID(), 0, 0));
                open = open(server);
            }
            at = Math.min(at / 20, open.seconds()) * 20;
            if (at >= Tapes.SECONDS * 20) return "full";
            strength = CLEAR;
        } else {
            if (open == null || open.seconds() == 0) return "blank";
            if (wanted == Mode.PLAY && at >= open.seconds() * 20) at = 0;
        }
        mode = wanted;
        return null;
    }

    /** One tick of winding. True when it stopped by itself. */
    boolean wind(MinecraftServer server) {
        if (mode != Mode.REW && mode != Mode.FF) return false;
        final Tapes.Tape open = open(server);
        final int end = open == null ? 0 : open.seconds() * 20;
        at = Math.clamp(at + (mode == Mode.REW ? -FAST : FAST), 0, end);
        if (at > 0 && at < end) return false;
        stop(server);
        return true;
    }

    /** Whether the picture comes from the tape. It stops when the recording ends. */
    boolean plays(MinecraftServer server) {
        if (mode != Mode.PLAY) return false;
        if (second != at / 20) {
            second = at / 20;
            final Tapes.Tape open = open(server);
            playing = open == null ? null : open.read(second);
            if (playing == null) {
                stop(server);
                return false;
            }
        }
        return true;
    }

    Air.Show show() {
        final Frame frame = playing.frames()[at % 20 / Tapes.PACE];
        return new Air.Show(frame, frame == null ? -30 : Math.min(CLEAR, playing.strength()), 60);
    }

    /** The sound of this tick, and on to the next. Null without one. */
    short[] sound() {
        final byte[] packed = playing.sounds()[at++ % 20];
        if (packed.length == 0) return null;
        final short[] all = SoundCard.unpack(packed), samples = new short[all.length / 2];
        for (int i = 0; i < samples.length; i++) samples[i] = all[i * 2];
        return samples;
    }

    /** Records one tick. False when the tape is full. */
    boolean record(MinecraftServer server, Air.Show show, short[] sound) {
        final boolean seen = show.frame() != null && show.strength() > Air.AUDIBLE;
        if (seen) strength = Math.min(strength, (int) show.strength());
        take(seen ? show.frame() : null, sound == null ? new byte[0] : packer.pack(sound, 0.9));
        return taken < 20 || write(server);
    }

    private void take(Frame frame, byte[] sound) {
        if (taken % Tapes.PACE == 0) frames[taken / Tapes.PACE] = frame;
        sounds[taken++] = sound;
    }

    private boolean write(MinecraftServer server) {
        final Tapes.Tape open = open(server);
        final boolean done = open != null && open.write(at / 20, new Tapes.Second(frames, strength, sounds));
        taken = 0;
        strength = CLEAR;
        frames = new Frame[20 / Tapes.PACE];
        sounds = new byte[20][];
        if (done) at += 20;
        return done && at < Tapes.SECONDS * 20;
    }

    void save(CompoundTag tag, HolderLookup.Provider registries) {
        if (!tape.isEmpty()) tag.put("tape", tape.save(registries));
        tag.putInt("mode", mode.ordinal());
        tag.putInt("wound", at);
    }

    void load(CompoundTag tag, HolderLookup.Provider registries) {
        tape = ItemStack.parseOptional(registries, tag.getCompound("tape"));
        mode = tape.isEmpty() ? Mode.STOP : Mode.values()[Math.clamp(tag.getInt("mode"), 0, Mode.values().length - 1)];
        at = Math.clamp(tag.getInt("wound"), 0, Tapes.SECONDS * 20);
    }
}
