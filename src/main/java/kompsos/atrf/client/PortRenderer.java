package kompsos.atrf.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import kompsos.atrf.AtRf;
import kompsos.atrf.block.PortFit;
import kompsos.atrf.block.SerialPortBlock;
import kompsos.atrf.block.SerialPortBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.stream.Stream;

/** A serial port: a plate as large as the side of the block it is on, with a socket in the middle and a screw in each corner. */
public final class PortRenderer implements BlockEntityRenderer<SerialPortBlockEntity> {
    /** All of them lie on the floor, in the middle of the block: the plate, a screw, and the socket without and with its lamp. */
    static final List<ModelResourceLocation> MODELS = Stream.of("plate", "screw", "socket", "socket_on").map(part -> ModelResourceLocation.standalone(AtRf.id("block/serial_port_" + part))).toList();

    public PortRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(SerialPortBlockEntity port, float partial, PoseStack stack, MultiBufferSource buffers, int light, int overlay) {
        if (port.getLevel() == null) return;
        final BlockState state = port.getBlockState();
        final PortFit fit = SerialPortBlock.fit(port.getLevel(), port.getBlockPos(), state);
        stack.pushPose();
        stack.translate(0.5, 0.5, 0.5);
        stack.mulPose(PortFit.turn(state.getValue(SerialPortBlock.FACING)));
        stack.scale(1 / 16F, 1 / 16F, 1 / 16F);
        stack.translate(-8, -8, -8);

        stack.pushPose();
        stack.translate(fit.x(), fit.y(), fit.z());
        stack.pushPose();
        stack.scale((float) (fit.x1() - fit.x0()) / 16, 1, (float) (fit.z1() - fit.z0()) / 16);
        stack.translate(-8, 0, -8);
        DeskRenderer.model(MODELS.get(0), stack, buffers, light);
        stack.popPose();
        stack.translate(0, PortFit.PLATE, 0);
        if (fit.turned()) stack.mulPose(Axis.YP.rotationDegrees(90));
        stack.scale(fit.scale(), fit.scale(), fit.scale());
        stack.translate(-8, 0, -8);
        DeskRenderer.model(MODELS.get(state.getValue(SerialPortBlock.POWER) > 0 ? 3 : 2), stack, buffers, light);
        stack.popPose();

        for (Vec3 screw : fit.screws()) {
            stack.pushPose();
            stack.translate(screw.x - 8, screw.y + PortFit.PLATE, screw.z - 8);
            DeskRenderer.model(MODELS.get(1), stack, buffers, light);
            stack.popPose();
        }
        stack.popPose();
    }

    /** On a block that is far back, the plate is in the space of that block. */
    @Override
    public AABB getRenderBoundingBox(SerialPortBlockEntity port) {
        return new AABB(port.getBlockPos()).inflate(1);
    }

    @Override
    public int getViewDistance() {
        return GearRenderer.WHOLE;
    }
}
