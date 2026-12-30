package kompsos.atrf.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import kompsos.atrf.AtRf;
import kompsos.atrf.block.ComputerBlock;
import kompsos.atrf.block.ComputerBlockEntity;
import kompsos.atrf.block.SerialPortBlock;
import kompsos.atrf.vm.Ports;
import kompsos.atrf.vm.Terminal;
import net.minecraft.Util;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.function.Function;

/** Everything on a computer that moves or glows: picture, power button, lights and cables. */
public final class ComputerRenderer implements BlockEntityRenderer<ComputerBlockEntity> {
    private static final ResourceLocation WHITE = AtRf.id("textures/white.png");
    // The glass in model units, for a computer facing north. Seen from the front, x runs right to left.
    private static final float LEFT = 13, RIGHT = 3, TOP = 14, BOTTOM = 7, GLASS = 5.97F;
    private static final int PLUG_TICKS = 10, SEGMENTS = 20;
    private static final int CABLE = 0x3C3D45, PLUG = 0x9FA3AA;

    private static final Function<ResourceLocation, RenderType> PICTURE = Util.memoize(id -> RenderType.create("atrf_picture",
            DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS, 1536, false, false,
            RenderType.CompositeState.builder()
                    .setShaderState(new RenderType.ShaderStateShard(GameRenderer::getPositionTexColorShader))
                    .setTextureState(new RenderType.TextureStateShard(id, true, true))
                    .createCompositeState(false)));
    private static final RenderType PLAIN_GLOW = RenderType.create("atrf_glow",
            DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 1536, false, false,
            RenderType.CompositeState.builder()
                    .setShaderState(new RenderType.ShaderStateShard(GameRenderer::getPositionColorShader))
                    .createCompositeState(false));

    public ComputerRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(ComputerBlockEntity computer, float partial, PoseStack stack, MultiBufferSource buffers, int light, int overlay) {
        final BlockState state = computer.getBlockState();
        final Direction facing = state.getValue(ComputerBlock.FACING);
        final BlockPos front = computer.getBlockPos().relative(facing);
        final int frontLight = LevelRenderer.getLightColor(computer.getLevel(), front);

        stack.pushPose();
        stack.translate(0.5, 0, 0.5);
        stack.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180 - facing.toYRot()));
        stack.translate(-0.5, 0, -0.5);
        stack.scale(1 / 16F, 1 / 16F, 1 / 16F);
        final PoseStack.Pose pose = stack.last();

        final VertexConsumer solid = buffers.getBuffer(RenderType.entitySolid(WHITE));
        final float pressed = computer.buttonTicks + partial < 6 ? Mth.sin((computer.buttonTicks + partial) / 6 * Mth.PI) * 0.35F : 0;
        Shapes3d.box(pose, solid, 1.7F, 1.1F, 4.5F + pressed, 3.3F, 2.7F, 5.1F, 0x9A978A, frontLight);
        light(pose, solid, 4.1F, 2.3F, computer.lit, 0x9DFF5A, 0x24401A, frontLight);
        light(pose, solid, 4.1F, 1.1F, computer.lit && computer.screen.diskBusy, 0xFFB52E, 0x4A3410, frontLight);
        picture(computer, partial, pose, buffers);
        stack.popPose();

        for (int i = 0; i < Ports.COUNT; i++) if (computer.cable(i) != null) cable(computer, i, facing, partial, stack, buffers);
    }

    private static void light(PoseStack.Pose pose, VertexConsumer out, float x, float y, boolean on, int bright, int dark, int light) {
        Shapes3d.box(pose, out, x, y, 4.8F, x + 0.6F, y + 0.6F, 5.1F, on ? bright : dark, on ? Shapes3d.GLOW : light);
    }

    /** The picture opens from a bright line when the tube warms up and collapses into one when it goes off. */
    private static void picture(ComputerBlockEntity computer, float partial, PoseStack.Pose pose, MultiBufferSource buffers) {
        final float t = computer.tubeTicks + partial;
        final float middle = (TOP + BOTTOM) / 2, half = (TOP - BOTTOM) / 2;
        if (!computer.lit) {
            if (t >= 9) return;
            final float height = Math.max(0.12F, half * (1 - t / 3)), width = t < 4 ? 1 : Math.max(0.03F, 1 - (t - 4) / 3);
            final float center = (LEFT + RIGHT) / 2, reach = (LEFT - RIGHT) / 2 * width;
            final int v = (int) (255 * Mth.clamp((9 - t) / 4, 0, 1));
            glow(pose, buffers, center + reach, middle + height, center - reach, middle - height, 0xFF000000 | v << 16 | v << 8 | v);
            return;
        }
        final float open = Mth.clamp((t - 3) / 5, 0.02F, 1), bright = Mth.clamp((t - 3) / 22, 0, 1);
        final int v = (int) (255 * (0.25F + 0.75F * bright)), color = 0xFF000000 | v << 16 | v << 8 | v;
        final float top = middle + half * open, bottom = middle - half * open;
        final VertexConsumer out = buffers.getBuffer(PICTURE.apply(ScreenPicture.of(computer.screen).id));
        out.addVertex(pose, LEFT, top, GLASS).setUv(0, 0).setColor(color);
        out.addVertex(pose, LEFT, bottom, GLASS).setUv(0, 1).setColor(color);
        out.addVertex(pose, RIGHT, bottom, GLASS).setUv(1, 1).setColor(color);
        out.addVertex(pose, RIGHT, top, GLASS).setUv(1, 0).setColor(color);

        final int cursor = computer.screen.cursor;
        if (cursor < 0 || open < 1 || !cursorVisible()) return;
        final float w = (LEFT - RIGHT) / Terminal.COLS, h = (TOP - BOTTOM) / Terminal.ROWS;
        final float x = LEFT - cursor % Terminal.COLS * w, y = TOP - cursor / Terminal.COLS * h;
        glow(pose, buffers, x, y - h * 0.8F, x - w, y - h, 0xFF000000 | ScreenPicture.rgb(7));
    }

    static boolean cursorVisible() {
        return Util.getMillis() / 266 % 2 == 0;
    }

    private static void glow(PoseStack.Pose pose, MultiBufferSource buffers, float left, float top, float right, float bottom, int argb) {
        final VertexConsumer out = buffers.getBuffer(PLAIN_GLOW);
        final float z = GLASS - 0.02F;
        out.addVertex(pose, left, top, z).setColor(argb);
        out.addVertex(pose, left, bottom, z).setColor(argb);
        out.addVertex(pose, right, bottom, z).setColor(argb);
        out.addVertex(pose, right, top, z).setColor(argb);
    }

    private static void cable(ComputerBlockEntity computer, int com, Direction facing, float partial, PoseStack stack, MultiBufferSource buffers) {
        final BlockPos here = computer.getBlockPos(), there = computer.cable(com);
        final BlockState port = computer.getLevel().getBlockState(there);
        if (!(port.getBlock() instanceof SerialPortBlock)) return;

        // The plugs slide the last bit into their sockets, then the cable drops into its curve.
        final float t = Math.min(computer.plugTicks[com] + partial, PLUG_TICKS) / PLUG_TICKS;
        final float in = 1 - (1 - t) * (1 - t);
        final Vec3 backwards = Vec3.atLowerCornerOf(facing.getOpposite().getNormal());
        final Vec3 outwards = Vec3.atLowerCornerOf(port.getValue(SerialPortBlock.FACING).getNormal());
        final Vec3 a = ComputerBlock.toWorld(facing, 4 + com * 3, 1.5, 16).add(backwards.scale((1 - in) * 0.35));
        final Vec3 b = Vec3.atLowerCornerOf(there.subtract(here)).add(0.5, 0.5, 0.5).add(outwards.scale(-5 / 16.0 + (1 - in) * 0.35));

        final VertexConsumer out = buffers.getBuffer(RenderType.entitySolid(WHITE));
        final PoseStack.Pose pose = stack.last();
        final double plug = 2 / 16.0;
        final Vec3 a1 = a.add(backwards.scale(plug)), b1 = b.add(outwards.scale(plug));
        final int lightA = LevelRenderer.getLightColor(computer.getLevel(), here.relative(facing.getOpposite()));
        final int lightB = LevelRenderer.getLightColor(computer.getLevel(), there);
        Shapes3d.segment(pose, out, a, a1, 0.9 / 16, PLUG, lightA);
        Shapes3d.segment(pose, out, b, b1, 1.1 / 16, PLUG, lightB);

        final double distance = a1.distanceTo(b1), reach = Mth.clamp(distance * 0.45, 0.2, 1.2);
        final double sag = Math.min(0.05 + distance * 0.12, 1) * in;
        final Vec3 down = new Vec3(0, -sag, 0);
        final Vec3 c1 = a1.add(backwards.scale(reach)).add(down), c2 = b1.add(outwards.scale(reach)).add(down);
        Vec3 last = a1;
        for (int i = 1; i <= SEGMENTS; i++) {
            final double s = i / (double) SEGMENTS, r = 1 - s;
            final Vec3 p = a1.scale(r * r * r).add(c1.scale(3 * r * r * s)).add(c2.scale(3 * r * s * s)).add(b1.scale(s * s * s));
            final BlockPos at = BlockPos.containing(p.x + here.getX(), p.y + here.getY(), p.z + here.getZ());
            Shapes3d.segment(pose, out, last, p, 0.45 / 16, CABLE, LevelRenderer.getLightColor(computer.getLevel(), at));
            last = p;
        }
    }

    @Override
    public AABB getRenderBoundingBox(ComputerBlockEntity computer) {
        AABB box = new AABB(computer.getBlockPos());
        for (int i = 0; i < Ports.COUNT; i++) {
            if (computer.cable(i) != null) box = box.minmax(new AABB(computer.cable(i)).inflate(1));
        }
        return box;
    }
}
