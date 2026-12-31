package kompsos.atrf.block;

import kompsos.atrf.AtRf;
import kompsos.atrf.net.GearPayload;
import kompsos.atrf.radio.Air;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/** A piece of radio equipment with sockets in its back. */
public abstract class GearBlockEntity extends CabledBlockEntity {
    public final Gear gear;

    GearBlockEntity(BlockPos pos, BlockState state) {
        super(AtRf.GEAR_ENTITIES.get(((GearBlock) state.getBlock()).gear).get(), pos, state, ((GearBlock) state.getBlock()).gear.sockets.size());
        gear = ((GearBlock) state.getBlock()).gear;
    }

    @Override
    public CableItem.Kind kindOf(int cable) {
        return gear.sockets.get(cable).kind();
    }

    @Override
    CableRoute.Plug ownPlug(int cable) {
        final Direction facing = getBlockState().getValue(GearBlock.FACING);
        final Gear.Socket socket = gear.sockets.get(cable);
        if (getBlockState().getValue(GearBlock.WALL)) { // On the side of the box below the arm
            final Vec3 at = DeskBlock.toWorld(facing, 9.85, 5.5, 14);
            return new CableRoute.Plug(at.add(Vec3.atLowerCornerOf(worldPosition)), DeskBlock.toWorld(facing, 25.85, 5.5, 14).subtract(at));
        }
        return new CableRoute.Plug(DeskBlock.toWorld(facing, socket.x(), socket.y(), back()).add(Vec3.atLowerCornerOf(worldPosition)), Vec3.atLowerCornerOf(facing.getOpposite().getNormal()));
    }

    @Override
    public double front() {
        return gear.box.minZ;
    }

    @Override
    public double back() {
        return gear.box.maxZ;
    }

    final void unplugLast(CableItem.Kind kind) {
        for (int i = cables.length - 1; i >= 0; i--) {
            if (cables[i] == null || kindOf(i) != kind) continue;
            unplug(i);
            return;
        }
    }

    /** The first sound that comes in through any audio cable, or null. */
    final Air.Burst audioIn() {
        for (int i = 0; i < cables.length; i++) {
            if (kindOf(i) != CableItem.Kind.AUDIO) continue;
            final Air.Burst burst = audioIn(i);
            if (burst != null) return burst;
        }
        return null;
    }

    final boolean wired(CableItem.Kind kind) {
        return socketed(kind) != null;
    }

    /** What the first cable of a kind goes to, or null. */
    final BlockPos socketed(CableItem.Kind kind) {
        for (int i = 0; i < cables.length; i++) if (kindOf(i) == kind && cables[i] != null) return cables[i];
        return null;
    }

    /** The antenna on the cable, or null. */
    final Air.Antenna aerial() {
        final Feed feed = feed();
        return feed == null ? null : feed.antenna();
    }

    /** What it hears with: the antenna on the cable, or else its own wires. */
    final Air.Antenna ears() {
        final Air.Antenna antenna = aerial();
        return antenna == null ? bare(level, worldPosition.getCenter()) : antenna;
    }

    /** The wires inside a receiver, which only hear what is strong and near. */
    static Air.Antenna bare(Level level, Vec3 at) {
        return new Air.Antenna(level, at.x, at.y, at.z, Air.BARE, Double.NaN);
    }

    /** The antenna on the cable and everything in between, or null. */
    final Feed feed() {
        return Feed.from(level, worldPosition, socketed(CableItem.Kind.ANTENNA));
    }

    final byte[] scope(int khz, int span, java.util.Random random) {
        return scope(khz, span, RadioBlockEntity.SCOPE, random);
    }

    final byte[] scope(int khz, int span, int steps, java.util.Random random) {
        return scope(level, ears(), khz, span, steps, random);
    }

    /** Decibels in equal steps around a frequency. The span is in kHz. */
    static byte[] scope(Level level, Air.Antenna antenna, int khz, int span, int steps, java.util.Random random) {
        final double step = (double) span / steps;
        final double[] power = new double[steps];
        for (int i = 0; i < steps; i++) power[i] = Math.pow(10, random.nextGaussian() * 0.15);
        final double crash = Math.pow(10, Air.WORLD.crash(level.getGameTime(), antenna, khz, Air.Mode.AM) / 10);
        for (int i = 0; i < steps; i++) power[i] += crash * (0.5 + random.nextDouble());
        for (Air.Heard h : Air.WORLD.receive(level.getGameTime(), antenna, khz, span / 2 + 4500, AntennaBlockEntity::loss)) {
            if (h.what().burst() == null) { // Television: the carrier, everything else above it, and the color.
                final double carrier = (h.what().khz() - khz) / step + steps / 2;
                for (int i = 0; i < steps; i++) {
                    final double up = (i - carrier) * step;
                    if (up < -1000 || up > 4200) continue;
                    final double down = Math.abs(up) < step ? 0 : Math.abs(up - 3580) < 150 + step ? 16 : 24 + Math.abs(up) * 0.004;
                    power[i] += Math.pow(10, (h.strength() - down + random.nextGaussian() * 2) / 10);
                }
                continue;
            }
            final double at = (h.what().khz() - khz) / step + steps / 2, wide = Math.max(0.5, (h.what().mode() == Air.Mode.WFM ? 60 : h.what().mode() == Air.Mode.FM ? 5 : 2) / step);
            for (int i = (int) Math.max(0, Math.ceil(at - wide * 2)); i <= Math.min(steps - 1, at + wide * 2); i++) {
                final double off = (i - at) / wide;
                power[i] += Math.pow(10, (h.strength() - 8 * off * off + random.nextGaussian() * 2) / 10);
            }
        }
        final byte[] levels = new byte[steps];
        for (int i = 0; i < steps; i++) levels[i] = (byte) Math.clamp(10 * Math.log10(power[i]), 0, 90);
        return levels;
    }

    /** Everything that can be heard near a frequency, one per line, strongest first. */
    final String stations(int khz, int span) {
        return stations(level, ears(), khz, span);
    }

    static String stations(Level level, Air.Antenna antenna, int khz, int span) {
        final StringBuilder lines = new StringBuilder();
        for (Air.Heard h : Air.WORLD.receive(level.getGameTime(), antenna, khz, span, AntennaBlockEntity::loss)) {
            if (h.strength() < Air.AUDIBLE || lines.length() > 1500) continue;
            lines.append(h.what().khz()).append(' ').append(h.what().mode().name().toLowerCase(java.util.Locale.ROOT)).append(' ').append((int) h.strength()).append('\n');
        }
        return lines.toString();
    }

    /** Runs once per tick on the server, and on the client. */
    void serverTick(long now) {}

    void clientTick() {}

    /**
     * A player clicked it.
     *
     * @param point where, in model units
     * @return false to open its screen instead
     */
    boolean use(Player player, ItemStack stack, Vec3 point, boolean sneaking) {
        return true;
    }

    /** Something that a player did in its screen. */
    public void act(Player player, CompoundTag tag) {}

    /** Something that the server told only the players nearby. */
    public void hear(CompoundTag tag) {}

    final void tell(CompoundTag tag) {
        PacketDistributor.sendToPlayersNear((ServerLevel) level, null, worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5, 12, new GearPayload(worldPosition, tag));
    }

    /** What falls out when it is broken. */
    void spill() {}

    final void sound(SoundEvent sound, float volume, float pitch) {
        level.playSound(null, worldPosition, sound, SoundSource.BLOCKS, volume, pitch);
    }

    static void say(Player player, String key, Object... args) {
        player.displayClientMessage(Component.translatable("message.atrf." + key, args), true);
    }
}
