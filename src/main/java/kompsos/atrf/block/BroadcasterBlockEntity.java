package kompsos.atrf.block;

import it.unimi.dsi.fastutil.longs.LongSet;
import kompsos.atrf.radio.Air;
import kompsos.atrf.radio.Broadcast;
import kompsos.atrf.radio.Tone;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Sends the sound from its audio cable on the FM band for as long as it is on, also when there is nothing to hear. */
public final class BroadcasterBlockEntity extends GearBlockEntity implements ChunkKeeper.Keeper {
    private static final Air.Burst SILENCE = new Air.Burst(new short[Tone.TICK]);
    /** How many lamps the meter has. */
    public static final int LAMPS = 8;

    private boolean on, sending;
    private int khz = 98_100, watts = 100, loud, loudest;

    public BroadcasterBlockEntity(BlockPos pos, BlockState state) {
        super(pos, state);
    }

    public boolean on() {
        return on;
    }

    public boolean sending() {
        return sending;
    }

    public int khz() {
        return khz;
    }

    /** How many lamps of the meter are lit. */
    public int loud() {
        return loud;
    }

    @Override
    public LongSet chunks() {
        return on ? chunksToAntenna() : LongSet.of();
    }

    @Override
    void serverTick(long now) {
        if (on) ChunkKeeper.look(this);
        final Feed feed = on ? feed() : null;
        final Air.Antenna antenna = feed == null ? null : feed.antenna();
        final Air.Burst sound = antenna == null ? null : audioIn();
        if (sound != null) loudest = Math.max(loudest, lamps(sound.sound()));
        if (antenna != null != sending || now % 5 == 0 && loud != loudest) {
            sending = antenna != null;
            loud = loudest;
            changed();
        }
        if (now % 5 == 0) loudest = 0;
        if (antenna == null) return;
        final double swr = antenna.swr(khz);
        feed.sent(now, swr);
        Air.WORLD.send(now, new Air.Emission(antenna, khz, Air.Mode.WFM, 10 * Math.log10(watts) + feed.boost() - Air.Antenna.careful(swr), sound == null ? SILENCE : sound, null));
    }

    /** One more lamp for every 4 decibels. */
    private static int lamps(short[] sound) {
        int most = 1;
        for (short s : sound) most = Math.max(most, Math.abs(s));
        return (int) Math.clamp(LAMPS + 20 * Math.log10(most / 16000.0) / 4, 0, LAMPS);
    }

    @Override
    boolean use(Player player, ItemStack stack, Vec3 point, boolean sneaking) {
        if (level.isClientSide) return true;
        final double x = 16 - point.x;
        if (x > 10.5) {
            khz = Broadcast.next(khz, (x > 12.7 ? 1 : -1) * (sneaking ? 10 : 1));
            say(player, "broadcast.tuned", Broadcast.name(khz));
        } else if (sneaking) {
            watts = watts == 100 ? 10 : 100;
            say(player, "transmitter.watts", watts);
        } else {
            on = !on;
            if (on && !wired(CableItem.Kind.ANTENNA)) say(player, "transmitter.antenna");
            else say(player, "broadcast." + (!on ? "off" : wired(CableItem.Kind.AUDIO) ? "on" : "audio"), Broadcast.name(khz));
        }
        sound(SoundEvents.LEVER_CLICK, 0.4F, on ? 1.4F : 1.1F);
        changed();
        return true;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putBoolean("on", on);
        tag.putInt("khz", khz);
        tag.putInt("watts", watts);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (!tag.contains("khz")) return;
        on = tag.getBoolean("on");
        khz = Broadcast.fit(tag.getInt("khz"));
        watts = tag.getInt("watts") == 10 ? 10 : 100;
        sending = tag.getBoolean("sending");
        loud = tag.getInt("loud");
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        final CompoundTag tag = super.getUpdateTag(registries);
        tag.putBoolean("sending", sending);
        tag.putInt("loud", loud);
        return tag;
    }
}
