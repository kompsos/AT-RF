package kompsos.atrf.block;

import kompsos.atrf.AtRf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Remembers which computer the cable of a serial port goes to. */
public final class SerialPortBlockEntity extends BlockEntity {
    private BlockPos computer;

    public SerialPortBlockEntity(BlockPos pos, BlockState state) {
        super(AtRf.SERIAL_PORT_ENTITY.get(), pos, state);
    }

    /** Position of the computer this port is plugged into, or null. */
    public BlockPos computer() {
        return computer;
    }

    void setComputer(BlockPos pos) {
        computer = pos;
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    /** Players see whether it is plugged in, for the other mods that ask {@link kompsos.atrf.api.ComputerAddon#plugged}. */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        final CompoundTag tag = saveCustomOnly(registries);
        tag.putBoolean("plugged", computer != null); // An empty tag would be ignored.
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (computer != null) tag.putLong("computer", computer.asLong());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        computer = tag.contains("computer") ? BlockPos.of(tag.getLong("computer")) : null;
    }
}
