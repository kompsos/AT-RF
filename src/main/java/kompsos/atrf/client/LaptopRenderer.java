package kompsos.atrf.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import kompsos.atrf.AtRf;
import kompsos.atrf.block.ComputerBlockEntity;
import kompsos.atrf.block.DeskBlock;
import kompsos.atrf.block.LaptopBlock;
import kompsos.atrf.block.LaptopBlockEntity;
import kompsos.atrf.block.LaptopKind;
import kompsos.atrf.block.Slot;
import kompsos.atrf.vm.Terminal;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Draws a laptop: base, folding screen, the parts in its bottom, and everything that moves or glows. */
public final class LaptopRenderer implements BlockEntityRenderer<LaptopBlockEntity> {
    private record Models(ModelResourceLocation base, ModelResourceLocation screen, ModelResourceLocation cover) {}

    private static final Map<LaptopKind, Models> MODELS = Arrays.stream(LaptopKind.values()).collect(Collectors.toMap(
            Function.identity(), kind -> new Models(model(kind, "base"), model(kind, "screen"), model(kind, "cover"))));

    static List<ModelResourceLocation> models() {
        return MODELS.values().stream().flatMap(m -> Stream.of(m.base, m.screen, m.cover)).toList();
    }

    /** The picture, measured from the hinge. Seen from the front, x runs right to left. */
    static final float LEFT = 13.6F, RIGHT = 2.4F, TOP = 9, BOTTOM = 2;
    private static final int FOLD_TICKS = 12;

    public LaptopRenderer(BlockEntityRendererProvider.Context context) {}

    private static ModelResourceLocation model(LaptopKind kind, String part) {
        return ModelResourceLocation.standalone(AtRf.id("block/" + kind.id() + "_" + part));
    }

    private static float smooth(float t) {
        t = Mth.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    @Override
    public void render(LaptopBlockEntity laptop, float partial, PoseStack stack, MultiBufferSource buffers, int light, int overlay) {
        final BlockState state = laptop.getBlockState();
        final Direction facing = state.getValue(DeskBlock.FACING);
        final boolean flipped = state.getValue(LaptopBlock.FLIPPED), up = state.getValue(LaptopBlock.OPEN);
        final float turn = (laptop.flipTicks + partial) / LaptopBlockEntity.FLIP_TICKS, over = smooth(flipped ? turn : 1 - turn);
        final boolean turning = turn < 1;

        stack.pushPose();
        DeskRenderer.toModel(stack, facing);
        // It is lifted, rolled over sideways and put down again.
        final float half = (float) LaptopBlock.HEIGHT / 2;
        stack.translate(8, half + (turning ? 7 * Mth.sin(turn * Mth.PI) : 0), 0);
        stack.mulPose(Axis.ZP.rotationDegrees(180 * over));
        stack.translate(-8, -half, 0);

        final Models models = MODELS.get(laptop.kind());
        DeskRenderer.model(models.base, stack, buffers, light);
        lights(laptop, partial, state, stack.last(), buffers.getBuffer(RenderType.entitySolid(DeskRenderer.WHITE)), light);

        final Vec3 top = new Vec3(0, 1, 0);
        final boolean carried = laptop.carrier() != null;
        if (carried) Hands.carry(laptop, stack, DeskRenderer.swing((laptop.screenTicks + partial) / FOLD_TICKS, up), FOLD_TICKS, partial, buffers, light);
        else if (up && !flipped) {
            Hands.typing(laptop, stack, 13.7F, 2.3F, 6.2F, 10, 1.8F, partial, buffers, light);
            Hands.mouse(laptop, stack, new Vec3(8, 1.8, 8.2), partial, buffers, light);
        }
        if (!carried) Hands.one(laptop, stack, new Vec3(2.5, 2, 11.4), top, 0, Hands.visit(laptop.buttonTicks + partial, 2, 6, 4), 0, buffers, light);
        Hands.one(laptop, stack, new Vec3(9, half, 2), new Vec3(0, 0, -1), 1, Hands.visit(laptop.flipTicks + partial, 3, LaptopBlockEntity.FLIP_TICKS, 4), 0, buffers, light);
        stack.pushPose();
        stack.translate(0, LaptopBlock.BASE, LaptopBlock.HINGE_Z);
        final float open = DeskRenderer.swing((laptop.screenTicks + partial) / FOLD_TICKS, up);
        stack.mulPose(Axis.XP.rotationDegrees((float) LaptopBlock.ANGLE * open));
        stack.pushPose();
        stack.translate(0, -LaptopBlock.BASE, -LaptopBlock.HINGE_Z);
        DeskRenderer.model(models.screen, stack, buffers, light);
        stack.popPose();
        picture(laptop, partial, stack.last(), buffers);
        // The hand holds the free edge of the screen, and slides on top of it on the way down.
        if (!carried) Hands.one(laptop, stack, new Vec3(8, Mth.lerp(open, 1.6, 0.5), Mth.lerp(open, 1.2, -0.8) - LaptopBlock.SCREEN), new Vec3(0, 1 - open, -open), 1, Hands.lid(laptop.screenTicks + partial, FOLD_TICKS, up), 0, buffers, light);
        stack.popPose();

        DeskRenderer.socket(stack.last(), buffers.getBuffer(RenderType.entitySolid(DeskRenderer.WHITE)), LaptopBlock.USB.move(0.15, 0, 0), light);
        DeskRenderer.disc(laptop, laptop.discSlot(), new Vec3(2.5, 0.9, 8.2), new Vec3(-1, 0, 0), partial, stack, buffers, light);
        DeskRenderer.disc(laptop, laptop.usbSlot(), new Vec3(-0.2, 0.8, 4.05), new Vec3(-1, 0, 0), partial, stack, buffers, light);
        // On a table nobody sees it. In a hand, as an item and from below it would be a hole with the board in it.
        if (flipped || turning || carried || laptop.getLevel() == null || eyes().y < laptop.getBlockPos().getY()) bottom(laptop, partial, half, stack, buffers, light);
        stack.popPose();

        CableShape.draw(laptop, partial, stack, buffers);
    }

    private static Vec3 eyes() {
        return Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
    }

    private static void lights(LaptopBlockEntity laptop, float partial, BlockState state, PoseStack.Pose pose, VertexConsumer out, int light) {
        final boolean on = state.getValue(DeskBlock.ON), blink = System.currentTimeMillis() / 400 % 2 == 0;
        lamp(pose, out, 12.6F, on, 0x9DFF5A, 0x24401A, light);
        lamp(pose, out, 11.4F, on && laptop.screen.diskBusy, 0xFFB52E, 0x4A3410, light);
        // Battery: orange while it charges, green when full, blinking red when nearly empty.
        final boolean low = laptop.batteryLow() && on;
        lamp(pose, out, 10.2F, low ? blink : laptop.onMains() && laptop.percent() >= 0, low ? 0xFF4A32 : laptop.charging() ? 0xFFB52E : 0x9DFF5A, 0x3A3A34, light);
        final float pressed = DeskRenderer.pressed(laptop, partial) * 0.15F;
        Shapes3d.box(pose, out, 1.9F, 1.6F, 11.1F, 3.1F, 2 - pressed, 11.8F, on ? 0x7FBF62 : 0x8B8E96, light);
    }

    private static void lamp(PoseStack.Pose pose, VertexConsumer out, float x, boolean on, int bright, int dark, int light) {
        Shapes3d.box(pose, out, x, 0.9F, 1.93F, x + 0.7F, 1.3F, 2.1F, on ? bright : dark, on ? Shapes3d.GLOW : light);
    }

    /** Parts, cover and screws. The space turns around once more, so that up is away from the bottom. */
    private static void bottom(LaptopBlockEntity laptop, float partial, float half, PoseStack stack, MultiBufferSource buffers, int light) {
        stack.pushPose();
        stack.translate(8, half, 0);
        stack.mulPose(Axis.ZP.rotationDegrees(180));
        stack.translate(-8, -half, 0);
        for (Slot slot : Slot.LAPTOP) {
            if (slot.outside()) continue;
            if (slot == Slot.LAPTOP_BATTERY || laptop.lidOpen() || laptop.lidTicks < ComputerBlockEntity.LID_TICKS) DeskRenderer.part(laptop, slot, partial, stack, buffers, light);
        }
        stack.pushPose();
        stack.translate(0, LaptopBlock.HEIGHT, 12.2);
        stack.mulPose(Axis.XP.rotationDegrees(90 * DeskRenderer.swing((laptop.lidTicks + partial) / ComputerBlockEntity.LID_TICKS, laptop.lidOpen())));
        stack.translate(0, -LaptopBlock.HEIGHT, -12.2);
        DeskRenderer.model(MODELS.get(laptop.kind()).cover, stack, buffers, light);
        Hands.one(laptop, stack, new Vec3(8, LaptopBlock.HEIGHT + 0.1, LaptopBlock.COVER.minZ + 1), new Vec3(0, 1, 0), 0, Hands.lid(laptop.lidTicks + partial, ComputerBlockEntity.LID_TICKS, laptop.lidOpen()), 0, buffers, light);
        for (int i = 0; i < ComputerBlockEntity.SCREWS; i++) DeskRenderer.screw(laptop, i, LaptopBlock.SCREWS[i], partial, stack, buffers, light);
        stack.popPose();
        stack.popPose();
    }

    /** A flat panel: the light behind it comes up slowly and goes out at once. The space starts at the hinge. */
    private static void picture(LaptopBlockEntity laptop, float partial, PoseStack.Pose pose, MultiBufferSource buffers) {
        if (!laptop.lit) return;
        final float bright = Mth.clamp((laptop.tubeTicks + partial - 1) / 14, 0, 1), y = 0.17F;
        final int v = (int) (255 * (0.1F + 0.9F * bright)), color = 0xFF000000 | v << 16 | v << 8 | v;
        final VertexConsumer out = buffers.getBuffer(DeskRenderer.PICTURE.apply(ScreenPicture.of(laptop.screen).id));
        out.addVertex(pose, LEFT, y, -TOP).setUv(0, 0).setColor(color);
        out.addVertex(pose, LEFT, y, -BOTTOM).setUv(0, 1).setColor(color);
        out.addVertex(pose, RIGHT, y, -BOTTOM).setUv(1, 1).setColor(color);
        out.addVertex(pose, RIGHT, y, -TOP).setUv(1, 0).setColor(color);

        final int cursor = laptop.screen.graphics() ? -1 : laptop.screen.cursor;
        if (cursor < 0 || bright < 1 || !DeskRenderer.cursorVisible()) return;
        final float w = (LEFT - RIGHT) / Terminal.COLS, h = (TOP - BOTTOM) / Terminal.ROWS;
        final float x = LEFT - cursor % Terminal.COLS * w, z = -TOP + cursor / Terminal.COLS * h;
        final int ink = 0xFF000000 | ScreenPicture.rgb(7, laptop.screen.mono);
        final VertexConsumer glow = buffers.getBuffer(DeskRenderer.PLAIN_GLOW);
        glow.addVertex(pose, x, y - 0.02F, z + h * 0.8F).setColor(ink);
        glow.addVertex(pose, x, y - 0.02F, z + h).setColor(ink);
        glow.addVertex(pose, x - w, y - 0.02F, z + h).setColor(ink);
        glow.addVertex(pose, x - w, y - 0.02F, z + h * 0.8F).setColor(ink);
    }

    @Override
    public AABB getRenderBoundingBox(LaptopBlockEntity laptop) {
        return CableShape.bounds(laptop);
    }

    @Override
    public int getViewDistance() {
        return GearRenderer.WHOLE;
    }
}
