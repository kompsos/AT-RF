package kompsos.atrf.block;

import kompsos.atrf.net.SoundPayload;
import kompsos.atrf.radio.Air;
import kompsos.atrf.vm.RadioCard;
import kompsos.atrf.vm.SoundCard;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Random;

/** A receiver without knobs. An antenna goes in on one side and USB comes out on the other. The computer tunes it, see {@link ComputerBlockEntity}. */
public final class SdrBlockEntity extends GearBlockEntity implements RadioCard.Tuner {
    static final int USB = 0;
    public static final int LOWEST = 500, HIGHEST = 1_766_000;
    private static final double REACH = 20;

    private int khz = 7000, span = 512, volume = 2;
    private Air.Mode mode = Air.Mode.AM;
    private double heard = -30;
    private final Random random = new Random();
    private final SoundCard.Packer speaker = new SoundCard.Packer();

    public SdrBlockEntity(BlockPos pos, BlockState state) {
        super(pos, state);
    }

    /** What it hears in this tick, or null. The sound comes from the computer when that has a sound card. */
    Air.Burst receive(long now, BlockPos computer, boolean aloud) {
        final Air.Antenna antenna = aerial();
        heard = -30;
        if (antenna == null) return null;
        final Air.Reception r = Air.WORLD.listen(now, antenna, khz, mode, AntennaBlockEntity::loss, random);
        heard = r.strength();
        if (aloud && volume > 0 && heard > (mode == Air.Mode.FM ? 6 : Air.AUDIBLE)) {
            PacketDistributor.sendToPlayersNear((ServerLevel) level, null, computer.getX() + 0.5, computer.getY() + 0.5, computer.getZ() + 0.5, REACH,
                    new SoundPayload(computer, speaker.pack(r.sound(), 0.8 * volume * volume / (RadioBlockEntity.MOST_VOLUME * RadioBlockEntity.MOST_VOLUME))));
        }
        return heard > 0 ? new Air.Burst(r.sound(), r.sender(), r.frames()) : null;
    }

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
        return false;
    }

    @Override
    public void tune(int to) {
        khz = Math.clamp(to, LOWEST, HIGHEST);
        setChanged();
    }

    @Override
    public void mode(Air.Mode to) {
        if (to != Air.Mode.TV) mode = to;
        setChanged();
    }

    @Override
    public int span() {
        return span;
    }

    @Override
    public void span(int to) {
        span = Math.clamp(Integer.highestOneBit(Math.max(1, to)), RadioBlockEntity.SCOPE, 8192);
        setChanged();
    }

    @Override
    public void volume(int to) {
        volume = Math.clamp(to, 0, RadioBlockEntity.MOST_VOLUME);
        setChanged();
    }

    @Override
    public void pick(int near) {
        final Air.Antenna antenna = aerial();
        final var found = antenna == null ? java.util.List.<Air.Heard>of() : Air.WORLD.receive(level.getGameTime(), antenna, near, Math.max(3, span / 32), AntennaBlockEntity::loss);
        for (Air.Heard h : found) {
            if (h.what().burst() == null || h.strength() < Air.AUDIBLE) continue;
            tune(h.what().khz());
            mode(h.what().mode());
            return;
        }
        tune(near);
    }

    @Override
    public byte[] scope() {
        return scope(khz, span, random);
    }

    @Override
    public String stations() {
        return stations(khz, HIGHEST);
    }

    @Override
    boolean use(Player player, ItemStack stack, Vec3 point, boolean sneaking) {
        if (!level.isClientSide) say(player, "sdr." + (cables[USB] == null ? "usb" : !wired(CableItem.Kind.ANTENNA) ? "antenna" : "ready"));
        return true;
    }

    @Override
    protected void saveAdditional(net.minecraft.nbt.CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("khz", khz);
        tag.putInt("span", span);
        tag.putInt("volume", volume);
        tag.putBoolean("fm", mode == Air.Mode.FM);
    }

    @Override
    protected void loadAdditional(net.minecraft.nbt.CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (!tag.contains("khz")) return;
        khz = tag.getInt("khz");
        span = tag.getInt("span");
        volume = tag.getInt("volume");
        mode = tag.getBoolean("fm") ? Air.Mode.FM : Air.Mode.AM;
    }
}
