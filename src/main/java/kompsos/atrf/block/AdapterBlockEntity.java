package kompsos.atrf.block;

import kompsos.atrf.radio.Air;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Does for a computer without a radio card what that card does, on a serial port. The computer does the work, see {@link ComputerBlockEntity}. */
public final class AdapterBlockEntity extends GearBlockEntity {
    static final int SERIAL = 0, AUDIO = 1;

    final AudioLine out = new AudioLine();

    public AdapterBlockEntity(BlockPos pos, BlockState state) {
        super(pos, state);
    }

    @Override
    Air.Burst audioOut(long tick) {
        return out.at(tick - 1);
    }

    @Override
    boolean use(Player player, ItemStack stack, Vec3 point, boolean sneaking) {
        if (!level.isClientSide) say(player, "adapter." + (cables[SERIAL] == null ? "serial" : cables[AUDIO] == null ? "audio" : "ready"));
        return true;
    }

    /** Whether the computer on its cable is on. For the light. */
    public boolean alive() {
        if (cables[SERIAL] == null || !level.isLoaded(cables[SERIAL])) return false;
        final BlockState state = level.getBlockState(cables[SERIAL]);
        return state.hasProperty(DeskBlock.ON) && state.getValue(DeskBlock.ON);
    }
}
