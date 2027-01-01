package kompsos.atrf.client;

import com.mojang.blaze3d.vertex.PoseStack;
import kompsos.atrf.block.AntennaBlockEntity;
import kompsos.atrf.block.DeskBlockEntity;
import kompsos.atrf.block.Piece;
import kompsos.atrf.block.SharedBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.model.data.ModelData;

/** Draws every piece of gear in a shared block the way it looks on its own, where it stands. */
public final class SharedRenderer implements BlockEntityRenderer<SharedBlockEntity> {
    private final BlockEntityRenderDispatcher all;
    private final BlockRenderDispatcher blocks;

    public SharedRenderer(BlockEntityRendererProvider.Context context) {
        all = context.getBlockEntityRenderDispatcher();
        blocks = context.getBlockRenderDispatcher();
    }

    @Override
    public void render(SharedBlockEntity shared, float partial, PoseStack stack, MultiBufferSource buffers, int light, int overlay) {
        final boolean near = shared.getLevel() != Minecraft.getInstance().level || Vec3.atCenterOf(shared.getBlockPos()).closerThan(all.camera.getPosition(), GearRenderer.DETAILS);
        for (SharedBlockEntity.Piece piece : shared.pieces()) {
            stack.pushPose();
            piece.placement().apply(stack);
            if (piece.state().getRenderShape() == RenderShape.MODEL) blocks.renderSingleBlock(piece.state(), stack, buffers, light, overlay, ModelData.EMPTY, null);
            if (near || piece.state().getRenderShape() != RenderShape.MODEL || piece.entity instanceof AntennaBlockEntity || piece.entity instanceof DeskBlockEntity && Piece.MONITOR.in(piece.state())) draw(piece.entity, partial, stack, buffers, light, overlay);
            stack.popPose();
        }
    }

    private <T extends BlockEntity> void draw(T entity, float partial, PoseStack stack, MultiBufferSource buffers, int light, int overlay) {
        final BlockEntityRenderer<T> renderer = all.getRenderer(entity);
        if (renderer != null) renderer.render(entity, partial, stack, buffers, light, overlay);
    }

    private <T extends BlockEntity> AABB box(T entity) {
        final BlockEntityRenderer<T> renderer = all.getRenderer(entity);
        return renderer == null ? new AABB(entity.getBlockPos()) : renderer.getRenderBoundingBox(entity);
    }

    @Override
    public AABB getRenderBoundingBox(SharedBlockEntity shared) {
        AABB box = new AABB(shared.getBlockPos());
        for (SharedBlockEntity.Piece piece : shared.pieces()) box = box.minmax(box(piece.entity));
        return box.inflate(0.5);
    }

    @Override
    public int getViewDistance() {
        return GearRenderer.WHOLE;
    }

    /** Antennas can be in it. What is in it isn't known yet when this is asked, so it is the same for all. */
    @Override
    public boolean shouldRenderOffScreen(SharedBlockEntity shared) {
        return true;
    }

    @Override
    public boolean shouldRender(SharedBlockEntity shared, Vec3 camera) {
        int far = getViewDistance();
        for (SharedBlockEntity.Piece piece : shared.pieces()) if (piece.entity instanceof AntennaBlockEntity) far = GearRenderer.FAR;
        return Vec3.atCenterOf(shared.getBlockPos()).closerThan(camera, far);
    }
}
