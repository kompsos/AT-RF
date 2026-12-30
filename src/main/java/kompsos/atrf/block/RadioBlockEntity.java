package kompsos.atrf.block;

import kompsos.atrf.net.SoundPayload;
import kompsos.atrf.radio.Air;
import kompsos.atrf.radio.Tone;
import kompsos.atrf.vm.RadioCard;
import kompsos.atrf.vm.SoundCard;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.Random;

/**
 * A radio: the old receiver, or the transceiver that also sends. It sends whatever sound comes in through its audio cables,
 * and a beep while it gets a redstone signal. Everything it hears goes to its speaker and into the audio cables.
 */
public final class RadioBlockEntity extends GearBlockEntity implements RadioCard.Tuner {
    public static final int LOWEST = 540, SHORT_WAVE = 30_000, TWO_METERS = 144_000, HIGHEST = 148_000, MOST_VOLUME = 5, SCOPE = 128;
    private static final double REACH = 20;
    /** How long nobody has to look before the signals around aren't measured any more. */
    private static final int WATCHED = 40;

    private boolean on, squelch = true;
    private int khz = 7000, volume = 2, watts = 10;
    private Air.Mode mode = Air.Mode.AM;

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
        return wired(CableItem.Kind.ANTENNA);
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
        return gear == Gear.KENWOODLAND_TS440;
    }

    @Override
    public void tune(int to) {
        to = Math.clamp(to, canSend() ? 1800 : LOWEST, canSend() ? HIGHEST : SHORT_WAVE);
        // There is nothing between short wave and the two meter band. Turning on from one leads to the other.
        if (to > SHORT_WAVE && to < TWO_METERS) to = khz < TWO_METERS ? TWO_METERS : SHORT_WAVE;
        if (to == khz) return;
        khz = to;
        changed();
    }

    @Override
    public void mode(Air.Mode to) {
        if (to == mode || !canSend() || to == Air.Mode.TV) return;
        mode = to;
        changed();
    }

    @Override
    public byte[] scope() {
        final double[] power = new double[SCOPE];
        for (int i = 0; i < SCOPE; i++) power[i] = Math.pow(10, random.nextGaussian() * 0.15);
        final Air.Antenna antenna = antenna();
        if (antenna != null) for (Air.Heard h : Air.WORLD.receive(level.getGameTime(), antenna, khz, SCOPE, AntennaBlockEntity::loss)) {
            if (h.what().burst() == null) continue;
            final int at = h.what().khz() - khz + SCOPE / 2, wide = h.what().mode() == Air.Mode.FM ? 5 : 2;
            for (int i = Math.max(0, at - wide * 2); i <= Math.min(SCOPE - 1, at + wide * 2); i++) {
                final double off = (double) (i - at) / wide;
                power[i] += Math.pow(10, (h.strength() - 8 * off * off + random.nextGaussian() * 2) / 10);
            }
        }
        final byte[] levels = new byte[SCOPE];
        for (int i = 0; i < SCOPE; i++) levels[i] = (byte) Math.clamp(10 * Math.log10(power[i]), 0, 90);
        return levels;
    }

    // ---------------------------------------------------------------- running

    private Air.Antenna antenna() {
        final BlockPos at = socketed(CableItem.Kind.ANTENNA);
        return at != null && level.isLoaded(at) && level.getBlockEntity(at) instanceof AntennaBlockEntity antenna ? antenna.antenna() : null;
    }

    @Override
    Air.Burst audioOut(long tick) {
        return out.at(tick - 1);
    }

    @Override
    void serverTick(long now) {
        final boolean wasSending = sending;
        sending = false;
        heard = -30;
        if (on) {
            final Air.Antenna antenna = antenna();
            Air.Burst burst = canSend() && antenna != null ? audioIn() : null;
            final boolean power = level.hasNeighborSignal(worldPosition);
            if (power && canSend() && antenna != null) burst = new Air.Burst(key.tick(700));
            if (burst != null) {
                sending = true;
                Air.WORLD.send(now, new Air.Emission(antenna, khz, mode, 10 * Math.log10(watts), burst, null));
                play(burst.sound(), 0.25);
            } else {
                final Air.Reception reception = antenna == null ? new Air.Reception(-30, noise(), null, List.of())
                        : Air.WORLD.listen(now, antenna, khz, mode, AntennaBlockEntity::loss, random);
                heard = reception.strength();
                // A repeater would never stop if the noise went on to the next radio.
                if (heard > 0) out.send(now, new Air.Burst(reception.sound(), reception.sender(), reception.frames()));
                if (!squelch || heard > (mode == Air.Mode.FM ? 6 : Air.AUDIBLE)) play(reception.sound(), 1);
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

    private void play(short[] sound, double loud) {
        if (volume == 0) return;
        PacketDistributor.sendToPlayersNear((ServerLevel) level, null, worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5, REACH,
                new SoundPayload(worldPosition, speaker.pack(sound, loud * volume * volume / (MOST_VOLUME * MOST_VOLUME) * 0.8)));
    }

    // ---------------------------------------------------------------- the front

    /** Where the big knob and the power button are, in model units. */
    public static final double KNOB_X = 8, OLD_KNOB_X = 11.5;

    @Override
    boolean use(Player player, ItemStack stack, Vec3 point, boolean sneaking) {
        if (sneaking || point.z > front() + 0.7) return false;
        final boolean old = !canSend();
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
            case "watts" -> watts = watts == 10 ? 100 : 10;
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
        khz = tag.getInt("khz");
        volume = tag.getInt("volume");
        watts = tag.getInt("watts") == 100 ? 100 : 10;
        mode = tag.getBoolean("fm") ? Air.Mode.FM : Air.Mode.AM;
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
