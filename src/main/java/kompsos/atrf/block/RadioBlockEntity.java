package kompsos.atrf.block;

import it.unimi.dsi.fastutil.longs.LongSet;
import kompsos.atrf.radio.Air;
import kompsos.atrf.radio.Tone;
import kompsos.atrf.vm.RadioCard;
import kompsos.atrf.vm.SoundCard;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Random;

/**
 * A radio, see {@link Rig} for what each can do. One that sends takes whatever sound comes in through its audio cables,
 * and a beep while it gets a redstone signal. Everything it hears goes to its speaker and into the audio cables.
 */
public final class RadioBlockEntity extends GearBlockEntity implements RadioCard.Tuner, ChunkKeeper.Keeper {
    public static final int LOWEST = 540, SHORT_WAVE = 30_000, TWO_METERS = 144_000, HIGHEST = 148_000, MOST_VOLUME = 5, SCOPE = 128;
    private static final double REACH = 20;
    /** How long nobody has to look before the signals around aren't measured any more. */
    private static final int WATCHED = 40;

    public final Rig rig = Rig.of(gear);
    private boolean on, squelch = true;
    private int khz = Math.max(rig.low, 7000), volume = 2, watts = rig.watts;
    private Air.Mode mode = rig.mode == null ? Air.Mode.AM : rig.mode;

    // What it does right now
    private boolean sending;
    private int strength;
    private int shown = -1;
    private double heard = -30;
    private long watched = -WATCHED;
    private final AudioLine out = new AudioLine();
    private final Tone key = new Tone();
    private final SoundCard.Packer speaker = new SoundCard.Packer();
    private final Random random = new Random();

    // Client
    /** Decibels around the frequency, for the screen. */
    public byte[] scope = new byte[0];
    public int scopes;
    public float needle, dial = -1, lastNeedle, lastDial;

    public RadioBlockEntity(BlockPos pos, BlockState state) {
        super(pos, state);
    }

    public boolean on() {
        return on;
    }

    public boolean squelch() {
        return squelch;
    }

    public int volume() {
        return volume;
    }

    public int watts() {
        return watts;
    }

    public boolean sending() {
        return sending;
    }

    /** Whole decibels above the noise, as everyone nearby sees them. */
    public int meter() {
        return strength;
    }

    public boolean hasAntenna() {
        return feed() != null;
    }

    // ---------------------------------------------------------------- for a computer on the cable

    @Override
    public int khz() {
        return khz;
    }

    @Override
    public Air.Mode mode() {
        return mode;
    }

    @Override
    public double strength() {
        return heard;
    }

    @Override
    public boolean canSend() {
        return rig.sends();
    }

    @Override
    public void tune(int to) {
        to = rig.fit(to, khz);
        if (to == khz) return;
        khz = to;
        changed();
    }

    @Override
    public void mode(Air.Mode to) {
        if (to == mode || rig.mode != null || to == Air.Mode.TV) return;
        mode = to;
        changed();
    }

    @Override
    public byte[] scope() {
        return scope(khz, SCOPE, random);
    }

    @Override
    public String stations() {
        return stations(khz, SCOPE / 2);
    }

    // ---------------------------------------------------------------- running

    @Override
    Air.Burst audioOut(long tick) {
        return out.at(tick - 1);
    }

    /** One that can only listen has nobody to listen for when everyone is away. */
    @Override
    public LongSet chunks() {
        return on && canSend() ? chunksToAntenna() : LongSet.of();
    }

    @Override
    void serverTick(long now) {
        if (on && canSend()) ChunkKeeper.look(this);
        final boolean wasSending = sending;
        sending = false;
        heard = -30;
        if (on) {
            final Feed feed = feed();
            final Air.Antenna antenna = feed == null ? null : feed.antenna();
            Air.Burst burst = canSend() && antenna != null ? audioIn() : null;
            final boolean power = level.hasNeighborSignal(worldPosition);
            if (power && canSend() && antenna != null) burst = new Air.Burst(key.tick(700));
            if (burst != null) {
                sending = true;
                Air.WORLD.send(now, new Air.Emission(antenna, khz, mode, 10 * Math.log10(watts) + feed.boost(), burst, null));
                feed.sent(now);
                play(burst.sound(), burst.fine(), 0.25);
            } else {
                final Air.Reception reception = antenna == null ? new Air.Reception(-30, noise(), null, List.of())
                        : Air.WORLD.listen(now, antenna, khz, mode, AntennaBlockEntity::loss, random, rig.quality());
                heard = reception.strength();
                // A repeater would never stop if the noise went on to the next radio.
                if (heard > 0) out.send(now, new Air.Burst(reception.sound(), reception.sender(), reception.frames(), reception.fine(), rig.quality()));
                if (!squelch || heard > (mode == Air.Mode.FM ? 6 : Air.AUDIBLE)) play(reception.sound(), reception.fine(), 1);
            }
            if (now - watched < WATCHED && now % 4 == 0) {
                final CompoundTag tag = new CompoundTag();
                tag.putByteArray("scope", scope());
                tell(tag);
            }
        }
        strength = (int) Math.max(0, heard);
        if (sending != wasSending || now % 5 == 0 && Math.abs(strength - shown) > 1) {
            shown = strength;
            changed();
        }
    }

    private short[] noise() {
        final short[] samples = new short[Tone.TICK];
        for (int i = 0; i < samples.length; i++) samples[i] = (short) (random.nextGaussian() * 3500);
        return samples;
    }

    private void play(short[] sound, short[] fine, double loud) {
        if (volume == 0) return;
        Microphones.speak(level, worldPosition, REACH, speaker.pack(rig.quality(), sound, fine, loud * volume * volume / (MOST_VOLUME * MOST_VOLUME) * 0.8));
    }

    // ---------------------------------------------------------------- the front

    /** Where the big knob and the power button are, in model units. */
    public static final double KNOB_X = 8, OLD_KNOB_X = 11.5, SMALL_KNOB_X = 11.1;

    @Override
    boolean use(Player player, ItemStack stack, Vec3 point, boolean sneaking) {
        if (sneaking || point.z > front() + 0.7) return false;
        if (rig.small()) return small(player, 16 - point.x, point.y);
        final boolean old = rig.old();
        // Seen from the front, the model's x runs to the left.
        final double x = 16 - point.x, y = point.y;
        if (old ? x < 6 && y < 3.4 : x < 3.6 && y > 4.2) {
            if (!level.isClientSide) act("power", 0);
            return true;
        }
        if (Math.abs(x - (old ? OLD_KNOB_X : KNOB_X)) > 2.2 || y > 4.2) return false;
        if (!level.isClientSide) {
            act("tune", khz + (x > (old ? OLD_KNOB_X : KNOB_X) ? 1 : -1) * (old ? 10 : 1));
            say(player, "radio.tuned", khz);
        }
        return true;
    }

    /** The small radios have their knob on the right and the switch below the numbers. */
    private boolean small(Player player, double x, double y) {
        if (x < 5.8 && y < 1.7) {
            if (!level.isClientSide) act("power", 0);
            return true;
        }
        if (Math.abs(x - SMALL_KNOB_X) > 1.7) return false;
        if (!level.isClientSide) {
            act("tune", khz + (x > SMALL_KNOB_X ? 1 : -1) * rig.step);
            say(player, "radio.tuned", khz);
        }
        return true;
    }

    /** Goes to the next station above this one, and from the last back to the first. */
    private void scan() {
        final Air.Antenna antenna = aerial();
        if (antenna == null) return;
        Air.Emission next = null, first = null;
        for (Air.Heard h : Air.WORLD.receive(level.getGameTime(), antenna, (rig.low + rig.high) / 2, (rig.high - rig.low) / 2.0, AntennaBlockEntity::loss)) {
            if (h.what().burst() == null || h.strength() < Air.AUDIBLE) continue;
            if (first == null || h.what().khz() < first.khz()) first = h.what();
            if (h.what().khz() > khz && (next == null || h.what().khz() < next.khz())) next = h.what();
        }
        if (next == null) next = first;
        if (next == null) return;
        mode(next.mode());
        tune(next.khz());
    }

    @Override
    public void act(Player player, CompoundTag tag) {
        if (tag.contains("watch")) watched = level.getGameTime();
        if (tag.contains("do")) act(tag.getString("do"), tag.getInt("value"));
    }

    private void act(String what, int value) {
        switch (what) {
            case "power" -> {
                on = !on;
                sound(SoundEvents.LEVER_CLICK, 0.4F, on ? 1.4F : 1.1F);
            }
            case "tune" -> {
                tune(value);
                return;
            }
            case "mode" -> mode(mode == Air.Mode.AM ? Air.Mode.FM : Air.Mode.AM);
            case "volume" -> volume = Mth.clamp(value, 0, MOST_VOLUME);
            case "watts" -> watts = watts == rig.watts ? rig.mostWatts : rig.watts;
            case "scan" -> {
                if (rig == Rig.SCANNER && on) scan();
                return;
            }
            case "squelch" -> squelch = !squelch;
            default -> {
                return;
            }
        }
        changed();
    }

    @Override
    public void hear(CompoundTag tag) {
        scope = tag.getByteArray("scope");
        scopes++;
    }

    @Override
    void clientTick() {
        lastNeedle = needle;
        lastDial = dial;
        needle += ((on ? sending ? 45 : strength : 0) - needle) * 0.35F;
        final float to = dialAt();
        dial = dial < 0 ? to : dial + (to - dial) * 0.4F;
        if (lastDial < 0) lastDial = dial;
    }

    /** Where the hand of the old receiver points, from 0 to 1. */
    private float dialAt() {
        return (float) (Math.log((double) khz / LOWEST) / Math.log((double) SHORT_WAVE / LOWEST));
    }

    // ---------------------------------------------------------------- saving

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putBoolean("on", on);
        tag.putBoolean("squelch", squelch);
        tag.putInt("khz", khz);
        tag.putInt("volume", volume);
        tag.putInt("watts", watts);
        tag.putBoolean("fm", mode == Air.Mode.FM);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (!tag.contains("khz")) return;
        on = tag.getBoolean("on");
        squelch = tag.getBoolean("squelch");
        khz = rig.fit(tag.getInt("khz"), tag.getInt("khz"));
        volume = tag.getInt("volume");
        watts = tag.getInt("watts") == rig.mostWatts ? rig.mostWatts : rig.watts;
        mode = rig.mode != null ? rig.mode : tag.getBoolean("fm") ? Air.Mode.FM : Air.Mode.AM;
        sending = tag.getBoolean("sending");
        strength = tag.getInt("strength");
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        final CompoundTag tag = super.getUpdateTag(registries);
        tag.putBoolean("sending", sending);
        tag.putInt("strength", strength);
        return tag;
    }
}
