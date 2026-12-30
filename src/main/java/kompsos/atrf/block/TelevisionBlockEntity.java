package kompsos.atrf.block;

import kompsos.atrf.net.GearPayload;
import kompsos.atrf.net.SoundPayload;
import kompsos.atrf.radio.Air;
import kompsos.atrf.radio.Frame;
import kompsos.atrf.radio.Tv;
import kompsos.atrf.vm.SoundCard;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Random;

/** A color television. Channel 0 shows what is plugged into its video sockets. What it receives comes out of them for others. */
public final class TelevisionBlockEntity extends GearBlockEntity {
    private static final int MOST_VOLUME = 5;
    private static final double SEEN = 40, REACH = 16;
    /** Ticks between two pictures, and after how many everybody gets one again. */
    private static final int PACE = 2, AGAIN = 40;

    private boolean on;
    private int channel = 7, volume = 2;
    private Air.Show show = new Air.Show(null, -30, 60);
    private Frame sent;
    private double sentStrength;
    private long last;
    private final Random random = new Random();
    private final SoundCard.Packer speaker = new SoundCard.Packer();

    // Client
    public Air.Show seen = show;
    /** When the channel or volume last changed, in ticks of this set. */
    public int ticks, changedAt = -1000, onAt = -1000;

    public TelevisionBlockEntity(BlockPos pos, BlockState state) {
        super(pos, state);
    }

    public boolean on() {
        return on;
    }

    /** 0 for the video sockets. */
    public int channel() {
        return channel;
    }

    public int volume() {
        return volume;
    }

    public Air.Show show() {
        return show;
    }

    @Override
    Frame videoOut() {
        return on && channel > 0 && show.strength() > Air.AUDIBLE ? show.frame() : null;
    }

    @Override
    void serverTick(long now) {
        if (!on) return;
        final Air.Antenna antenna = channel == 0 ? null : aerial();
        if (channel == 0) {
            final Frame in = videoIn();
            show = new Air.Show(in, in == null ? -30 : 60, 60);
        } else if (antenna == null) show = new Air.Show(null, -30, 60);
        else {
            show = Air.WORLD.watch(now, antenna, Tv.khz(channel), AntennaBlockEntity::loss);
            final Air.Reception sound = volume == 0 ? null : Air.WORLD.listen(now, antenna, Tv.khz(channel) + Tv.SOUND, Air.Mode.FM, AntennaBlockEntity::loss, random);
            if (sound != null && sound.strength() > Air.AUDIBLE) {
                PacketDistributor.sendToPlayersNear((ServerLevel) level, null, worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5, REACH,
                        new SoundPayload(worldPosition, speaker.pack(sound.sound(), 0.8 * volume * volume / (MOST_VOLUME * MOST_VOLUME))));
            }
        }
        final boolean other = show.frame() != sent, fades = Math.abs(show.strength() - sentStrength) > 1.5;
        if (now - last < (other || fades ? PACE : AGAIN)) return;
        // The picture itself stays the same when only the noise changes.
        final CompoundTag tag = new CompoundTag();
        if (show.frame() == null) tag.putBoolean("empty", true);
        else if (other || now - last >= AGAIN) tag.putByteArray("frame", show.frame().packed());
        tag.putDouble("strength", show.strength());
        tag.putDouble("clash", show.clash());
        last = now;
        sent = show.frame();
        sentStrength = show.strength();
        PacketDistributor.sendToPlayersNear((ServerLevel) level, null, worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5, SEEN, new GearPayload(worldPosition, tag));
    }

    @Override
    public void hear(CompoundTag tag) {
        Frame frame = tag.contains("empty") ? null : seen.frame();
        if (tag.contains("frame")) frame = Frame.unpack(tag.getByteArray("frame"));
        seen = new Air.Show(frame, tag.getDouble("strength"), tag.getDouble("clash"));
    }

    @Override
    void clientTick() {
        ticks++;
    }

    // ---------------------------------------------------------------- the front

    @Override
    boolean use(Player player, ItemStack stack, Vec3 point, boolean sneaking) {
        if (sneaking) return false;
        if (level.isClientSide) return true;
        final double x = 16 - point.x;
        // Buttons are on the right. Anywhere else switches it on and off.
        if (point.z > front() + 1.5 || x < 12.6 || point.y > 10.5) act("power", 0);
        else if (point.y > 6) act("channel", point.y > 8.2 ? 1 : -1);
        else act("volume", point.y > 3.8 ? 1 : -1);
        return true;
    }

    @Override
    public void act(Player player, CompoundTag tag) {
        act(tag.getString("do"), tag.getInt("value"));
    }

    /** What a button does. Channels and volume go up or down by the value. */
    private void act(String what, int value) {
        switch (what) {
            case "power" -> on = !on;
            case "channel" -> { // The video sockets come between the last channel and the first.
                final int next = channel == 0 ? value < 0 ? Tv.LAST : Tv.FIRST : channel + (value < 0 ? -1 : 1);
                channel = next < Tv.FIRST || next > Tv.LAST ? 0 : next;
            }
            case "volume" -> volume = Math.clamp(volume + (value < 0 ? -1 : 1), 0, MOST_VOLUME);
            default -> {
                return;
            }
        }
        sent = null;
        last = 0;
        sound(SoundEvents.LEVER_CLICK, 0.3F, on ? 1.5F : 1.2F);
        changed();
    }

    // ---------------------------------------------------------------- saving

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putBoolean("on", on);
        tag.putInt("channel", channel);
        tag.putInt("volume", volume);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (!tag.contains("channel")) return;
        final boolean was = on;
        final int before = channel * 10 + volume;
        on = tag.getBoolean("on");
        channel = Math.clamp(tag.getInt("channel"), 0, Tv.LAST);
        volume = Math.clamp(tag.getInt("volume"), 0, MOST_VOLUME);
        if (on && !was) onAt = changedAt = ticks;
        if (before != channel * 10 + volume) changedAt = ticks;
        if (!on) seen = new Air.Show(null, -30, 60);
    }
}
