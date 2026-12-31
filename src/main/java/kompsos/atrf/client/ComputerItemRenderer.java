package kompsos.atrf.client;

import com.mojang.blaze3d.vertex.PoseStack;
import kompsos.atrf.AtRf;
import kompsos.atrf.block.Chassis;
import kompsos.atrf.block.ComputerBlockEntity;
import kompsos.atrf.block.DeskBlock;
import kompsos.atrf.block.DeskBlockEntity;
import kompsos.atrf.block.LaptopBlock;
import kompsos.atrf.block.LaptopBlockEntity;
import kompsos.atrf.block.LaptopItem;
import kompsos.atrf.block.Piece;
import kompsos.atrf.block.PieceItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;

import java.util.LinkedHashMap;
import java.util.Map;

/** Draws a computer in the inventory or in a hand the way it was when it was picked up, with its parts, screws and lid. */
public final class ComputerItemRenderer extends BlockEntityWithoutLevelRenderer {
    private record Key(net.minecraft.world.item.Item item, DataComponentMap components) {}

    /** The last few items that were drawn. They never change, because a changed item is another key. */
    private final Map<Key, ComputerBlockEntity> shown = new LinkedHashMap<>(16, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Key, ComputerBlockEntity> eldest) {
            return size() > 64;
        }
    };

    public ComputerItemRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        final Minecraft game = Minecraft.getInstance();
        Key key = new Key(stack.getItem(), stack.getComponents());
        ComputerBlockEntity computer = shown.get(key);
        if (computer == null) shown.put(new Key(stack.getItem(), stack.copy().getComponents()), computer = create(stack));
        final BlockState state = computer.getBlockState();
        // The item model holds it for an open screen. Shut, it is so low that it would be below the picture.
        if (context.firstPerson() && state.getBlock() instanceof LaptopBlock && !state.getValue(LaptopBlock.OPEN)) pose.translate(0, 9 / 16.0, 0);
        if (state.getRenderShape() == RenderShape.MODEL) game.getBlockRenderer().renderSingleBlock(state, pose, buffers, light, overlay);
        if (computer instanceof DeskBlockEntity desk) game.getBlockEntityRenderDispatcher().getRenderer(desk).render(desk, 0, pose, buffers, light, overlay);
        else if (computer instanceof LaptopBlockEntity laptop) game.getBlockEntityRenderDispatcher().getRenderer(laptop).render(laptop, 0, pose, buffers, light, overlay);
    }

    private static ComputerBlockEntity create(ItemStack stack) {
        final int look = stack.getOrDefault(AtRf.LOOK, 0);
        final boolean lid = (look & ComputerBlockEntity.LID) != 0;
        final ComputerBlockEntity computer;
        if (stack.getItem() instanceof LaptopItem item) {
            final boolean fresh = !stack.has(AtRf.LOOK); // A new one shows its screen.
            computer = new LaptopBlockEntity(BlockPos.ZERO, item.getBlock().defaultBlockState()
                    .setValue(LaptopBlock.OPEN, fresh || (look & ComputerBlockEntity.SCREEN) != 0)
                    .setValue(LaptopBlock.FLIPPED, (look & ComputerBlockEntity.FLIPPED) != 0)
                    .setValue(LaptopBlock.COVER_OPEN, lid));
        } else {
            BlockState state = AtRf.DESK.get().defaultBlockState().setValue(DeskBlock.OPEN, lid)
                    .setValue(DeskBlock.CHASSIS, stack.getItem() instanceof PieceItem item ? item.chassis : Chassis.DELLSLATE_433D);
            for (Piece piece : Piece.values()) state = state.setValue(piece.property, piece == Piece.CASE);
            computer = new DeskBlockEntity(BlockPos.ZERO, state);
        }
        computer.showItem(stack);
        return computer;
    }
}
