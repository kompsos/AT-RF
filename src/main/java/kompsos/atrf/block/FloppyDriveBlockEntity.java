package kompsos.atrf.block;

import kompsos.atrf.AtRf;
import kompsos.atrf.vm.Medium;
import kompsos.atrf.vm.Part;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** A drive for floppy discs that stands beside a computer, on a USB cable. */
public final class FloppyDriveBlockEntity extends GearBlockEntity {
    private ItemStack disc = ItemStack.EMPTY;

    public FloppyDriveBlockEntity(BlockPos pos, BlockState state) {
        super(pos, state);
    }

    public ItemStack disc() {
        return disc;
    }

    /** What is on the disc in it, or null. */
    Medium medium() {
        if (disc.isEmpty()) return null;
        final boolean blank = !disc.has(AtRf.MEDIUM);
        final Medium medium = Media.of(level.getServer(), disc);
        if (blank) setChanged();
        return medium;
    }

    @Override
    boolean use(Player player, ItemStack stack, Vec3 point, boolean sneaking) {
        if (level.isClientSide) return true;
        final Part part = PartItem.of(stack);
        if (stack.isEmpty()) {
            if (disc.isEmpty()) {
                say(player, "floppy." + (cables[0] == null ? "no_cable" : "empty"));
                return true;
            }
            final ItemStack out = disc;
            disc = ItemStack.EMPTY;
            DeskBlock.handOver(player, out);
        } else if (part == null || part.kind != Part.Kind.FLOPPY) {
            say(player, "floppy.wrong");
            return true;
        } else if (!disc.isEmpty()) {
            say(player, "floppy.full");
            return true;
        } else {
            disc = stack.copyWithCount(1);
            if (disc.has(AtRf.MEDIUM)) stack.shrink(1); // Also in creative, so that no two hold the same files.
            else stack.consume(1, player);
        }
        sound(disc.isEmpty() ? SoundEvents.UI_STONECUTTER_TAKE_RESULT : SoundEvents.IRON_TRAPDOOR_CLOSE, 0.3F, 1.8F);
        changed();
        return true;
    }

    @Override
    void spill() {
        if (!disc.isEmpty()) Block.popResource(level, worldPosition, disc);
        disc = ItemStack.EMPTY;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!disc.isEmpty()) tag.put("disc", disc.save(registries));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        disc = ItemStack.parseOptional(registries, tag.getCompound("disc"));
    }
}
