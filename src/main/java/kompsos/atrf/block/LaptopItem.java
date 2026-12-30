package kompsos.atrf.block;

import kompsos.atrf.vm.Part;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.stream.Stream;

/** A laptop to carry around. Keeps its parts and the charge of its battery. */
public final class LaptopItem extends BlockItem {
    public LaptopItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    protected boolean updateCustomBlockEntityTag(BlockPos pos, Level level, Player player, ItemStack stack, BlockState state) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof LaptopBlockEntity laptop) laptop.put(stack);
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        final ItemContainerContents inside = stack.get(DataComponents.CONTAINER);
        final Stream<ItemStack> parts = inside == null ? ((LaptopBlock) getBlock()).kind.factoryParts().stream() : inside.stream();
        lines.add(Component.literal(((LaptopBlock) getBlock()).kind.model.cpu().label()).withStyle(ChatFormatting.GRAY));
        parts.filter(part -> PartItem.of(part) != null).forEach(part -> {
            final String label = PartItem.of(part).label();
            lines.add(Component.literal(PartItem.of(part).kind == Part.Kind.BATTERY ? label + ", " + PartItem.percent(part) + " %" : label).withStyle(ChatFormatting.GRAY));
        });
    }
}
