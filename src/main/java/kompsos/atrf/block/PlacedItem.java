package kompsos.atrf.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** A piece of gear that can be put anywhere in a block, see {@link Placing}. Its block has to be {@link Spot.Shareable}. */
public class PlacedItem extends BlockItem implements Placing.Item {
    public PlacedItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public InteractionResult place(BlockPlaceContext context) {
        final InteractionResult exact = Placing.place(this, context);
        return exact == null ? super.place(context) : exact;
    }

    /** Whether it can stand anywhere, and not in one place only. */
    public boolean moves() {
        return getBlock() instanceof Spot.Shareable gear && gear.moves(getBlock().defaultBlockState());
    }

    @Override
    public BlockState gear(BlockPlaceContext context) {
        return getBlock().getStateForPlacement(context);
    }

    @Override
    public void fill(BlockPos pos, Level level, Player player, ItemStack stack, BlockState state) {
        updateCustomBlockEntityTag(pos, level, player, stack, state);
    }
}
