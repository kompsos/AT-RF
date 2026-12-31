package kompsos.atrf.block;

import kompsos.atrf.vm.Part;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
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
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof LaptopBlockEntity laptop) laptop.put(stack, player == null ? null : HeldLaptop.of(stack, player));
        return true;
    }

    /**
     * In the air it opens in the hands. On something it is put down, which {@link BlockItem} does. When its player sneaks, what
     * is in the other hand goes into its USB socket, and an empty hand takes out what is in there.
     */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        final ItemStack stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer at && !(player.isSecondaryUseActive() && HeldLaptop.usb(at, stack, player.getItemInHand(hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND)))) HeldLaptop.open(at, stack);
        return InteractionResultHolder.consume(stack);
    }

    /** The battery runs down all the time, which is no reason to take the laptop out again. */
    @Override
    public boolean shouldCauseReequipAnimation(ItemStack before, ItemStack now, boolean other) {
        return other || before.getItem() != now.getItem();
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        final ItemContainerContents inside = stack.get(DataComponents.CONTAINER);
        final Stream<ItemStack> parts = inside == null ? ((LaptopBlock) getBlock()).kind.factoryParts().stream() : inside.stream();
        lines.add(Component.literal(((LaptopBlock) getBlock()).kind.model.cpu().label()).withStyle(ChatFormatting.GRAY));
        parts.filter(part -> PartItem.of(part) != null).forEach(part -> {
            final String label = ((PartItem) part.getItem()).label();
            lines.add(Component.literal(PartItem.of(part).kind == Part.Kind.BATTERY ? label + ", " + PartItem.percent(part) + " %" : label).withStyle(ChatFormatting.GRAY));
        });
        lines.add(Component.translatable("tooltip.atrf.laptop.usb").withStyle(ChatFormatting.DARK_GRAY));
    }
}
