package kompsos.atrf.client;

import com.mojang.blaze3d.vertex.PoseStack;
import kompsos.atrf.block.HubBlock;
import kompsos.atrf.block.HubBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.phys.AABB;

/** The lights of a hub, one for each port, and the cables to other hubs. */
public final class HubRenderer implements BlockEntityRenderer<HubBlockEntity> {
    public HubRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(HubBlockEntity hub, float partial, PoseStack stack, MultiBufferSource buffers, int light, int overlay) {
        stack.pushPose();
        DeskRenderer.toModel(stack, hub.getBlockState().getValue(HubBlock.FACING));
        final var out = buffers.getBuffer(RenderType.entitySolid(DeskRenderer.WHITE));
        for (int i = 0; i < hub.sockets(); i++) {
            final boolean on = hub.alive(i);
            final float x = 3 + i;
            Shapes3d.box(stack.last(), out, x, 1.3F, 4.9F, x + 0.5F, 1.8F, 5.05F, on ? 0x9DFF5A : 0x24401A, on ? Shapes3d.GLOW : light);
        }
        stack.popPose();
        CableShape.draw(hub, partial, stack, buffers);
    }

    @Override
    public AABB getRenderBoundingBox(HubBlockEntity hub) {
        return CableShape.bounds(hub);
    }

    @Override
    public int getViewDistance() {
        return GearRenderer.DETAILS;
    }
}
