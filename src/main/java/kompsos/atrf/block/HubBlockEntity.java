package kompsos.atrf.block;

import kompsos.atrf.AtRf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Passes everything on between the computers and hubs that are plugged into it. */
public final class HubBlockEntity extends CabledBlockEntity {
    public static final int PORTS = 8;

    public HubBlockEntity(BlockPos pos, BlockState state) {
        super(AtRf.HUB_ENTITY.get(), pos, state, PORTS);
    }

    @Override
    public CableItem.Kind kindOf(int cable) {
        return CableItem.Kind.NETWORK;
    }

    @Override
    public CableRoute.Plug plug(int cable) {
        final Direction facing = getBlockState().getValue(HubBlock.FACING);
        return new CableRoute.Plug(DeskBlock.toWorld(facing, 2.75 + cable * 1.5, 1.4, back()).add(Vec3.atLowerCornerOf(worldPosition)), Vec3.atLowerCornerOf(facing.getOpposite().getNormal()));
    }

    @Override
    public double front() {
        return 5;
    }

    @Override
    public double back() {
        return 12;
    }

    int used() {
        int used = 0;
        for (BlockPos at : cables) if (at != null) used++;
        return used;
    }

    void unplugLast() {
        for (int i = PORTS - 1; i >= 0; i--) {
            if (cables[i] == null) continue;
            unplug(i);
            return;
        }
    }

    /** Whether there is a computer that is on, or another hub, on the other end. For the lights. */
    public boolean alive(int port) {
        final BlockPos at = cables[port];
        if (at == null || !level.isLoaded(at)) return false;
        final BlockState state = level.getBlockState(at);
        return state.getBlock() instanceof HubBlock || state.hasProperty(DeskBlock.ON) && state.getValue(DeskBlock.ON);
    }
}
