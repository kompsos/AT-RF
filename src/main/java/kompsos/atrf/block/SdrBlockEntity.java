package kompsos.atrf.block;

import kompsos.atrf.radio.Air;
import kompsos.atrf.radio.Quality;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** A receiver without knobs. An antenna goes in on one side and USB comes out on the other. The computer tunes it, see {@link ComputerBlockEntity}. */
public final class SdrBlockEntity extends GearBlockEntity {
    static final int USB = 0;

    final SdrTuner tuner = new SdrTuner(8192, 20, Quality.CLEAR) {
        @Override
        Level level() {
            return level;
        }

        @Override
        Air.Antenna aerial() {
            return SdrBlockEntity.this.aerial();
        }

        @Override
        void changed() {
            setChanged();
        }
    };

    public SdrBlockEntity(BlockPos pos, BlockState state) {
        super(pos, state);
    }

    @Override
    boolean use(Player player, ItemStack stack, Vec3 point, boolean sneaking) {
        if (!level.isClientSide) say(player, "sdr." + (cables[USB] == null ? "usb" : !wired(CableItem.Kind.ANTENNA) ? "antenna" : "ready"));
        return true;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tuner.save(tag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        tuner.load(tag);
    }
}
