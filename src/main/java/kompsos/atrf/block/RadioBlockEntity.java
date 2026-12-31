package kompsos.atrf.block;

import it.unimi.dsi.fastutil.longs.LongSet;
import kompsos.atrf.radio.Air;
import kompsos.atrf.radio.Broadcast;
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
    /** The tubes of the old receiver: how many ticks nothing is heard, and until when it gets louder. */
    private static final int COLD = 160, WARM = 240;
    /** How loud they hum. */
    private static final double HUM = 0.03;
    /** What the CB sends with on sideband. */
    private static final int SIDEBAND_WATTS = 12;
    /** How many kHz the scanner looks through in a tick, and how many ticks it waits after a station went silent. */
    private static final int STRIDE = 5000, STAY = 100;
    /** What the meter shows when there is no antenna to send with. */
    public static final double NO_ANTENNA = 99;

    public final Rig rig = Rig.of(gear);
    private boolean on, squelch = true;
    private int khz = Math.max(rig.low, 7000), volume = 2, watts = rig.watts;
    /** Ticks since it was switched on, for one with tubes. */
    private int warm;
    /** Looks for stations by itself, and stays at one for as long as there is something to hear. */
    private boolean scanning, found;
    private int silent;
    private Air.Mode mode = rig.modes.getFirst();
    /** What the frequency has on top of whole kHz, for sideband and Morse. */
    private int hz;

    // What it does right now
    private boolean sending;
    private int strength;
    private int shown = -1;
    private double heard = -30;
    /** How badly the antenna fits while it sends, or 0. */
    private double swr;
    private long watched = -WATCHED;
    private final AudioLine out = new AudioLine();
    private final Tone key = new Tone(), hum = new Tone();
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
        return rig == Rig.MIDLANTERN && mode.sideband() ? SIDEBAND_WATTS : watts;
    }

    public boolean sending() {
        return sending;
    }

    /** How badly the antenna fits what it sends right now, {@link #NO_ANTENNA}, or 0 when it isn't asked to send. */
    public double swr() {
        return swr;
    }

    /** Whether the tubes are still too cold to hear anything. */
    public boolean warming() {
        return on && rig.old() && warm < COLD;
    }

    /** Whether it is on its way through the frequencies. */
    public boolean searching() {
        return scanning && !found;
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
        tuneFinely(to * 1000L);
    }

    @Override
    public int hz() {
        return hz;
    }

    @Override
    public void tuneFinely(long to) {
        scanning = false;
        turn((int) Math.floorDiv(to, 1000L), (int) Math.floorMod(to, 1000L));
    }

    @Override
    public List<Air.Mode> modes() {
        return rig.modes;
    }

    private void turn(int to, int rest) {
        final int fitted = rig.fit(to, khz);
        if (!mode.fine() || fitted != to || to == rig.high || rig == Rig.MIDLANTERN) rest = 0;
        if (fitted == khz && rest == hz) return;
        if (rig.modes.contains(Air.Mode.WFM)) mode = Broadcast.mode(khz, fitted, mode);
        khz = fitted;
        hz = rest;
        changed();
    }

    @Override
    public void mode(Air.Mode to) {
        if (to == mode || !rig.modes.contains(to) || to == Air.Mode.WFM && !Broadcast.has(khz)) return;
        mode = to;
        if (!mode.fine()) hz = 0;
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
        final double fitted = swr;
        sending = false;
        swr = 0;
        heard = -30;
        if (rig.old()) {
            if (!on) warm = Math.max(0, warm - 1);
            else if (warm < WARM && ++warm == WARM) changed();
        }
        if (on && scanning) scan(now);
        if (on && !searching() && !warming()) {
            final Feed feed = feed();
            final Air.Antenna antenna = feed == null ? null : feed.antenna();
            Air.Burst burst = canSend() && antenna != null ? audioIn() : null;
            final boolean power = level.hasNeighborSignal(worldPosition);
            if (power && canSend() && antenna != null) burst = new Air.Burst(key.tick(700));
            if (canSend() && antenna == null && (power || audioIn() != null)) swr = NO_ANTENNA;
            if (burst != null) {
                sending = true;
                swr = antenna.swr(khz);
                Air.WORLD.send(now, new Air.Emission(antenna, khz, hz, mode, 10 * Math.log10(watts()) + feed.boost() - Air.Antenna.careful(swr), burst, null, true));
                feed.sent(now, swr);
                play(burst.sound(), burst.fine(), 0.25);
            } else {
                final Air.Reception reception = Air.WORLD.listen(now, antenna == null ? ears() : antenna, khz, hz, mode, AntennaBlockEntity::loss, random, rig.quality());
                if (rig.old()) tubes(reception.sound());
                heard = reception.strength();
                // A repeater would never stop if the noise went on to the next radio.
                if (heard > 0) out.send(now, new Air.Burst(reception.sound(), reception.sender(), reception.frames(), reception.fine(), rig.quality()));
                if (!squelch || heard > (mode.fm() ? 6 : Air.AUDIBLE)) play(reception.sound(), reception.fine(), 1);
            }
        }
        if (on) {
            if (now - watched < WATCHED && now % 4 == 0) {
                final CompoundTag tag = new CompoundTag();
                tag.putByteArray("scope", scope());
                tell(tag);
            }
        }
        strength = (int) Math.max(0, heard);
        if (sending != wasSending || Math.abs(swr - fitted) > 0.1 || now % 5 == 0 && Math.abs(strength - shown) > 1) {
            shown = strength;
            changed();
        }
    }

    /** Tubes get louder while they warm up, and always hum a little. */
    private void tubes(short[] sound) {
        final double loud = Math.min(1, (double) (warm - COLD) / (WARM - COLD));
        final short[] low = hum.tick(120);
        for (int i = 0; i < sound.length; i++) sound[i] = (short) Math.clamp((sound[i] + low[i] * HUM) * loud, -32000, 32000);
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
            final int way = x > (old ? OLD_KNOB_X : KNOB_X) ? 1 : -1;
            if (mode.fine()) act("hz", khz * 1000 + hz + way * 50);
            else act("tune", rig.step(khz, way, old ? 10 : 1));
            say(player, "radio.tuned", hz == 0 ? String.valueOf(khz) : String.format(java.util.Locale.ROOT, "%d.%02d", khz, hz / 10));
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
            act("tune", rig.step(khz, x > SMALL_KNOB_X ? 1 : -1, 1));
            say(player, "radio.tuned", khz);
        }
        return true;
    }

    /** One tick of the way through all frequencies, from the last back to the first. It stays at a station until that is gone. */
    private void scan(long now) {
        if (found) {
            silent = strength > Air.AUDIBLE ? 0 : silent + 1;
            if (silent < STAY) return;
            found = false;
        }
        final int from = khz >= rig.high ? rig.low : khz + 1, to = Math.min(from + STRIDE, rig.high);
        Air.Emission next = null;
        for (Air.Heard h : Air.WORLD.receive(now, ears(), (from + to) / 2, (to - from) / 2.0 + 1, AntennaBlockEntity::loss)) {
            if (h.what().burst() == null || h.strength() <= Air.AUDIBLE + 1 || h.what().khz() < from || h.what().khz() > to) continue;
            if (next == null || h.what().khz() < next.khz()) next = h.what();
        }
        if (next == null) {
            turn(to, 0);
            return;
        }
        found = true;
        silent = 0;
        turn(next.khz(), 0);
        mode(next.mode());
        changed();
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
                found = false;
                sound(SoundEvents.LEVER_CLICK, 0.4F, on ? 1.4F : 1.1F);
            }
            case "tune" -> {
                tune(value);
                return;
            }
            case "hz" -> {
                tuneFinely(value);
                return;
            }
            case "mode" -> mode(nextMode());
            case "volume" -> volume = Mth.clamp(value, 0, MOST_VOLUME);
            case "watts" -> watts = watts == rig.watts ? rig.mostWatts : rig.watts;
            case "scan" -> {
                if (rig != Rig.SCANNER || !on) return;
                scanning = !scanning || found; // Again leaves a station, or stops on the way.
                found = false;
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
        if (on && rig.old() && warm < WARM) warm++;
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
        tag.putBoolean("fm", mode == Air.Mode.FM); // Versions before there was sideband look at this.
        tag.putString("mode", mode.name());
        tag.putInt("hz", hz);
        if (rig.old()) tag.putInt("warm", warm);
        if (scanning) tag.putBoolean("scanning", true);
        if (found) tag.putBoolean("found", true);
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
        mode = Air.Mode.saved(tag.getString("mode"), tag.getBoolean("fm"), rig.modes);
        hz = mode.fine() ? Math.clamp(tag.getInt("hz"), 0, 999) : 0;
        warm = tag.contains("warm") ? tag.getInt("warm") : on ? WARM : 0;
        scanning = tag.getBoolean("scanning");
        found = tag.getBoolean("found");
        sending = tag.getBoolean("sending");
        swr = tag.getDouble("swr");
        strength = tag.getInt("strength");
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        final CompoundTag tag = super.getUpdateTag(registries);
        tag.putBoolean("sending", sending);
        tag.putDouble("swr", swr);
        tag.putInt("strength", strength);
        return tag;
    }
}
