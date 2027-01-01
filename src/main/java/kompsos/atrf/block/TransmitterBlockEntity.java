package kompsos.atrf.block;

import it.unimi.dsi.fastutil.longs.LongSet;
import kompsos.atrf.radio.Air;
import kompsos.atrf.radio.Frame;
import kompsos.atrf.radio.Tone;
import kompsos.atrf.radio.Tv;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Sends video on a television channel, and the sound from its audio cable with it. Without a picture it sends a test card. */
public final class TransmitterBlockEntity extends GearBlockEntity implements ChunkKeeper.Keeper {
    private static final Air.Burst SILENCE = new Air.Burst(new short[Tone.TICK]);

    private boolean on, sending;
    private int channel = 7, watts = 100;

    public TransmitterBlockEntity(BlockPos pos, BlockState state) {
        super(pos, state);
    }

    public boolean on() {
        return on;
    }

    public boolean sending() {
        return sending;
    }

    public int channel() {
        return channel;
    }

    public int watts() {
        return watts;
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
        if (antenna != null != sending) {
            sending = !sending;
            changed();
        }
        if (antenna == null) return;
        final Frame frame = videoIn();
        final Air.Burst sound = audioIn();
        final double swr = antenna.swr(Tv.khz(channel)), power = 10 * Math.log10(watts) + feed.boost() - Air.Antenna.careful(swr);
        feed.sent(now, swr);
        Air.WORLD.send(now, new Air.Emission(antenna, Tv.khz(channel), Air.Mode.TV, power, null, frame == null ? Tv.CARD : frame));
        Air.WORLD.send(now, new Air.Emission(antenna, Tv.khz(channel) + Tv.SOUND, Air.Mode.FM, power - 7, sound == null ? SILENCE : sound, null));
    }

    @Override
    boolean use(Player player, ItemStack stack, Vec3 point, boolean sneaking) {
        if (level.isClientSide) return true;
        final double x = 16 - point.x;
        if (sneaking) {
            watts = watts == 100 ? 10 : 100;
            say(player, "transmitter.watts", watts);
        } else if (x > 9.5) {
            channel = Tv.next(channel, x > 12 ? 1 : -1, Tv.FIRST, Tv.LAST);
            say(player, "tv.channel", channel);
        } else {
            on = !on;
            say(player, "transmitter." + (!on ? "off" : !wired(CableItem.Kind.ANTENNA) ? "antenna" : !wired(CableItem.Kind.VIDEO) ? "video" : "on"), channel);
        }
        sound(SoundEvents.LEVER_CLICK, 0.4F, on ? 1.4F : 1.1F);
        changed();
        return true;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putBoolean("on", on);
        tag.putInt("channel", channel);
        tag.putInt("watts", watts);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (!tag.contains("channel")) return;
        on = tag.getBoolean("on");
        channel = Math.clamp(tag.getInt("channel"), Tv.FIRST, Tv.LAST);
        watts = tag.getInt("watts") == 10 ? 10 : 100;
        sending = tag.getBoolean("sending");
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        final CompoundTag tag = super.getUpdateTag(registries);
        tag.putBoolean("sending", sending);
        return tag;
    }
}
