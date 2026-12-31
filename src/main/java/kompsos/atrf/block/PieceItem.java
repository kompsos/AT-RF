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
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;
import java.util.stream.Stream;

/** A computer, monitor, keyboard or mouse. Goes in a space of its own, or next to other pieces in one space. */
public final class PieceItem extends PlacedItem {
    public final Piece piece;
    /** Which case this is. Only means something for a {@link Piece#CASE}. */
    public final Chassis chassis;
    /** Which monitor this is. Only means something for a {@link Piece#MONITOR}. */
    public final Monitor monitor;

    public PieceItem(Piece piece, Chassis chassis, Monitor monitor, Properties properties) {
        super(AtRf.DESK.get(), properties);
        this.piece = piece;
        this.chassis = chassis;
        this.monitor = monitor;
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

    @Override
    public VoxelShape room(BlockState state, Level level, BlockPos pos) {
        return DeskBlock.outline(state, monitor);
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
        } else {
            if (piece == Piece.MONITOR) lines.add(Component.translatable("tooltip.atrf.monitor." + monitor.id()).withStyle(ChatFormatting.GRAY));
            lines.add(Component.translatable("tooltip.atrf." + piece.property.getName()).withStyle(piece == Piece.MONITOR ? ChatFormatting.DARK_GRAY : ChatFormatting.GRAY));
        }
    }

    /** Lets several items share one block. */
    @Override
    public void registerBlocks(java.util.Map<net.minecraft.world.level.block.Block, net.minecraft.world.item.Item> map, net.minecraft.world.item.Item item) {
        if (piece == Piece.CASE && chassis == Chassis.DELLSLATE_433D) super.registerBlocks(map, item);
    }
}
