package kompsos.atrf.block;

import kompsos.atrf.AtRf;
import kompsos.atrf.vm.Part;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.stream.Stream;

/** A computer, monitor, keyboard or mouse. Goes in a space of its own, or next to other pieces in one space. */
public final class PieceItem extends PlacedItem {
    public final Piece piece;
    /** Which case this is. Only means something for a {@link Piece#CASE}. */
    public final Chassis chassis;

    public PieceItem(Piece piece, Chassis chassis, Properties properties) {
        super(AtRf.DESK.get(), properties);
        this.piece = piece;
        this.chassis = chassis;
    }

    @Override
    public String getDescriptionId() {
        return getOrCreateDescriptionId();
    }

    @Override
    protected BlockState getPlacementState(BlockPlaceContext context) {
        final BlockState state = super.getPlacementState(context);
        return state == null ? null : only(state);
    }

    @Override
    public BlockState gear(BlockPlaceContext context) {
        return only(super.gear(context));
    }

    private BlockState only(BlockState state) {
        for (Piece other : Piece.values()) state = state.setValue(other.property, other == piece);
        return state.setValue(DeskBlock.CHASSIS, chassis);
    }

    @Override
    protected boolean updateCustomBlockEntityTag(BlockPos pos, Level level, Player player, ItemStack stack, BlockState state) {
        if (!level.isClientSide && Spot.at(level, pos) instanceof DeskBlockEntity desk) desk.put(piece, stack, player);
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        if (piece == Piece.CASE) {
            final ItemContainerContents inside = stack.get(DataComponents.CONTAINER);
            final Stream<ItemStack> parts = inside == null ? chassis.factoryParts().stream() : inside.stream();
            parts.map(PartItem::of).filter(java.util.Objects::nonNull).map(Part::label)
                    .forEach(label -> lines.add(Component.literal(label).withStyle(ChatFormatting.GRAY)));
            if (inside == null && !chassis.spec.preBuilt()) lines.add(Component.translatable("tooltip.atrf.case.empty").withStyle(ChatFormatting.GRAY));
        } else lines.add(Component.translatable("tooltip.atrf." + piece.property.getName()).withStyle(ChatFormatting.GRAY));
    }

    /** Lets several items share one block. */
    @Override
    public void registerBlocks(java.util.Map<net.minecraft.world.level.block.Block, net.minecraft.world.item.Item> map, net.minecraft.world.item.Item item) {
        if (piece == Piece.CASE && chassis == Chassis.DELLSLATE_433D) super.registerBlocks(map, item);
    }
}
