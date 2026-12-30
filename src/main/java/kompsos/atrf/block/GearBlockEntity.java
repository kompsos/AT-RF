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
    public CableRoute.Plug plug(int cable) {
        final Direction facing = getBlockState().getValue(GearBlock.FACING);
        final Gear.Socket socket = gear.sockets.get(cable);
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
