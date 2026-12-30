package kompsos.atrf.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import kompsos.atrf.AtRf;
import kompsos.atrf.block.Chassis;
import kompsos.atrf.block.ComputerBlockEntity;
import kompsos.atrf.block.DeskBlock;
import kompsos.atrf.block.DeskBlockEntity;
import kompsos.atrf.block.Piece;
import kompsos.atrf.block.SerialPortBlock;
import kompsos.atrf.block.Slot;
import kompsos.atrf.vm.Terminal;
import com.mojang.math.Axis;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Everything on a computer that moves or glows: picture, power button, lights and cables. */
public final class DeskRenderer implements BlockEntityRenderer<DeskBlockEntity> {
    static final ResourceLocation WHITE = AtRf.id("textures/white.png");
    // The glass in model units, for a computer facing north. Seen from the front, x runs right to left.
    private static final float LEFT = 13, RIGHT = 3, TOP = 10, BOTTOM = 3, GLASS = 5.97F;
    private static final int PLUG_TICKS = 10, SEGMENTS = 14;
    static final Map<Chassis, ModelResourceLocation> LIDS = Arrays.stream(Chassis.values()).collect(Collectors.toMap(
            Function.identity(), kind -> ModelResourceLocation.standalone(AtRf.id("block/" + kind.getSerializedName() + "_lid"))));
    static final ModelResourceLocation MONITOR = ModelResourceLocation.standalone(AtRf.id("block/viewsculk_14"));
    private static final int PLUG = 0x9FA3AA, STEEL = 0xD9DCE0;

    static final Function<ResourceLocation, RenderType> PICTURE = Util.memoize(id -> RenderType.create("atrf_picture",
            DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS, 1536, false, false,
            RenderType.CompositeState.builder()
                    .setShaderState(new RenderType.ShaderStateShard(GameRenderer::getPositionTexColorShader))
                    .setTextureState(new RenderType.TextureStateShard(id, true, true))
                    .createCompositeState(false)));
    static final RenderType PLAIN_GLOW = RenderType.create("atrf_glow",
            DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 1536, false, false,
            RenderType.CompositeState.builder()
                    .setShaderState(new RenderType.ShaderStateShard(GameRenderer::getPositionColorShader))
                    .createCompositeState(false));

    public DeskRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(DeskBlockEntity desk, float partial, PoseStack stack, MultiBufferSource buffers, int light, int overlay) {
        final BlockState state = desk.getBlockState();
        final Direction facing = state.getValue(DeskBlock.FACING);
        final int frontLight = desk.getLevel() == null ? light : LevelRenderer.getLightColor(desk.getLevel(), desk.getBlockPos().relative(facing));

        stack.pushPose();
        toModel(stack, facing);
        if (Piece.CASE.in(state)) computer(desk, state, partial, stack, buffers, Math.max(light, frontLight), frontLight);
        if (Piece.MONITOR.in(state)) {
            stack.pushPose();
            stack.translate(8, Piece.CASE.in(state) ? Piece.RAISED : 0, Piece.pivot(state, desk.turn()));
            stack.mulPose(Axis.YP.rotationDegrees(-22.5F * desk.turn()));
            stack.translate(-8, 0, -Piece.MIDDLE);
            model(MONITOR, stack, buffers, light);
            final VertexConsumer solid = buffers.getBuffer(RenderType.entitySolid(WHITE));
            Shapes3d.box(stack.last(), solid, 3, 1.6F, 5.2F, 3.8F, 2.1F, 5.5F, desk.lit ? 0x9DFF5A : 0x24401A, desk.lit ? Shapes3d.GLOW : frontLight);
            picture(desk, partial, stack.last(), buffers);
            stack.popPose();
        }
        stack.popPose();

        for (int i = 0; i < DeskBlockEntity.CABLES; i++) if (desk.cable(i) != null) cable(desk, i, facing, partial, stack, buffers);
    }

    /** From the space of the block to model units, with the front to the north. */
    static void toModel(PoseStack stack, Direction facing) {
        stack.translate(0.5, 0, 0.5);
        stack.mulPose(Axis.YP.rotationDegrees(180 - facing.toYRot()));
        stack.translate(-0.5, 0, -0.5);
        stack.scale(1 / 16F, 1 / 16F, 1 / 16F);
    }

    private static void computer(DeskBlockEntity desk, BlockState state, float partial, PoseStack stack, MultiBufferSource buffers, int light, int frontLight) {
        final boolean on = state.getValue(DeskBlock.ON);
        VertexConsumer solid = buffers.getBuffer(RenderType.entitySolid(WHITE));
        final float pressed = desk.buttonTicks + partial < 6 ? Mth.sin((desk.buttonTicks + partial) / 6 * Mth.PI) * 0.35F : 0;
        final Chassis kind = desk.kind();
        final AABB button = kind.button;
        Shapes3d.box(stack.last(), solid, (float) button.minX, (float) button.minY, 4.5F + pressed, (float) button.maxX, (float) button.maxY, 5.1F, kind.spec.preBuilt() ? 0x9A978A : 0xB9BBB6, frontLight);
        final float lift = kind.server ? (float) Chassis.LIFT : 0;
        light(stack.last(), solid, kind.tower ? 3.3F : 4.1F, kind.tower ? 6 : 2.3F + lift, on, 0x9DFF5A, 0x24401A, frontLight);
        light(stack.last(), solid, kind.tower ? 2.1F : 4.1F, kind.tower ? 6 : 1.1F + lift, on && desk.screen.diskBusy, 0xFFB52E, 0x4A3410, frontLight);
        disc(desk, kind.disc.getCenter().with(Direction.Axis.Z, 6.2), new Vec3(0, 0, -1), partial, stack, buffers, frontLight);

        final boolean open = state.getValue(DeskBlock.OPEN);
        stack.pushPose();
        if (kind.tower) { // From here on everything is measured in a case that lies flat.
            stack.translate(1, 15, 0);
            stack.mulPose(Axis.ZP.rotationDegrees(-90));
        }
        stack.translate(0, lift, 0);
        for (Slot slot : desk.slots()) if (slot.bay()) bay(desk, slot, on, partial, stack, buffers, frontLight);
        for (Slot slot : desk.slots()) { // Cards also show through the back.
            if (slot != Slot.DISC && !slot.bay() && (open || slot.kind == kompsos.atrf.vm.Part.Kind.CARD)) part(desk, slot, partial, stack, buffers, light);
        }
        solid = buffers.getBuffer(RenderType.entitySolid(WHITE));
        if (open && !desk.part(Slot.BOARD).isEmpty() && desk.partTicks[Slot.BOARD.index] >= DeskBlockEntity.PART_TICKS) { // The lever of the processor socket stands up while the socket is empty.
            final float t = Mth.clamp((desk.partTicks[Slot.CPU.index] + partial) / DeskBlockEntity.PART_TICKS, 0, 1);
            stack.pushPose();
            stack.translate(9.75, 1.1, 9.4);
            stack.mulPose(Axis.XP.rotationDegrees(80 * (desk.part(Slot.CPU).isEmpty() ? t : 1 - t)));
            Shapes3d.box(stack.last(), solid, -0.12F, -0.1F, -3, 0.12F, 0.14F, 0, STEEL, light);
            stack.popPose();
        }

        // The lid turns on its back edge and takes its screws along.
        final float t = Mth.clamp((desk.lidTicks + partial) / DeskBlockEntity.LID_TICKS, 0, 1), eased = t * t * (3 - 2 * t);
        stack.translate(0, 4, 16);
        stack.mulPose(Axis.XP.rotationDegrees(90 * (desk.lidOpen() ? eased : 1 - eased)));
        stack.translate(0, -4, -16);
        model(LIDS.get(kind), stack, buffers, light);
        if (!Piece.MONITOR.in(state)) for (int i = 0; i < DeskBlockEntity.SCREWS; i++) screw(desk, i, Chassis.screwInCase(i), partial, stack, buffers, light);
        stack.popPose();
    }

    /** A hard disk in a server stands in a tray, which slides out of the front. */
    private static void bay(DeskBlockEntity desk, Slot slot, boolean on, float partial, PoseStack stack, MultiBufferSource buffers, int light) {
        final float t = Mth.clamp((desk.partTicks[slot.index] + partial) / DeskBlockEntity.PART_TICKS, 0, 1);
        final boolean in = !desk.part(slot).isEmpty();
        final ItemStack item = in ? desk.part(slot) : desk.leaving[slot.index];
        if (item.isEmpty() || !in && t >= 1) return;
        final Vec3 at = slot.box.getCenter();
        stack.pushPose();
        stack.translate(at.x, at.y, at.z + 0.2 - (in ? (1 - t) * (1 - t) : t * t) * 5);
        stack.pushPose();
        stack.mulPose(Axis.ZP.rotationDegrees(90));
        stack.translate(-8, -8, -8);
        model(Minecraft.getInstance().getItemRenderer().getItemModelShaper().getItemModel(item), stack, buffers, light);
        stack.popPose();
        final VertexConsumer solid = buffers.getBuffer(RenderType.entitySolid(WHITE));
        final PoseStack.Pose pose = stack.last();
        Shapes3d.box(pose, solid, -0.85F, -1.95F, -2.5F, 0.85F, 1.95F, -2.2F, 0x3A3C42, light);
        Shapes3d.box(pose, solid, -0.35F, -1.6F, -2.8F, 0.35F, 0.9F, -2.6F, 0x6B6E76, light); // The handle
        Shapes3d.box(pose, solid, -0.35F, 0.6F, -2.65F, 0.35F, 0.9F, -2.5F, 0x6B6E76, light);
        Shapes3d.box(pose, solid, -0.35F, -1.6F, -2.65F, 0.35F, -1.3F, -2.5F, 0x6B6E76, light);
        final boolean ready = on && in && t >= 1, busy = ready && desk.screen.diskBusy && (Util.getMillis() / 90 + slot.index * 3L) % 4 < 2;
        Shapes3d.box(pose, solid, -0.45F, 1.3F, -2.58F, -0.05F, 1.6F, -2.5F, ready ? 0x9DFF5A : 0x24401A, ready ? Shapes3d.GLOW : light);
        Shapes3d.box(pose, solid, 0.05F, 1.3F, -2.58F, 0.45F, 1.6F, -2.5F, busy ? 0xFFB52E : 0x4A3410, busy ? Shapes3d.GLOW : light);
        stack.popPose();
    }

    /** A disc slides into the drive until only its edge sticks out. The way is the direction in which it comes out. */
    static void disc(ComputerBlockEntity desk, Vec3 inside, Vec3 way, float partial, PoseStack stack, MultiBufferSource buffers, int light) {
        final Slot slot = desk.discSlot();
        final float t = Mth.clamp((desk.partTicks[slot.index] + partial) / DeskBlockEntity.PART_TICKS, 0, 1);
        final boolean in = !desk.part(slot).isEmpty();
        final ItemStack item = in ? desk.part(slot) : desk.leaving[slot.index];
        if (item.isEmpty() || !in && t >= 1) return;
        final Vec3 at = inside.add(way.scale((in ? (1 - t) * (1 - t) : t * t) * 5));
        stack.pushPose();
        stack.translate(at.x - 8, at.y - 8, at.z - 8);
        model(Minecraft.getInstance().getItemRenderer().getItemModelShaper().getItemModel(item), stack, buffers, light);
        stack.popPose();
    }

    /** The part in a slot, and one that is on its way out. */
    static void part(ComputerBlockEntity desk, Slot slot, float partial, PoseStack stack, MultiBufferSource buffers, int light) {
        final int i = slot.index;
        final float t = (desk.partTicks[i] + partial) / DeskBlockEntity.PART_TICKS;
        if (t < 1 && !desk.leaving[i].isEmpty()) part(desk.leaving[i], slot, t * t * 7, stack, buffers, light);
        // A new part glides down, stops just above its socket and clicks in.
        final float height = t >= 1 ? 0 : t < 0.7F ? 0.8F + 6 * (1 - t / 0.7F) * (1 - t / 0.7F) : 0.8F * (1 - (t - 0.7F) / 0.3F);
        if (!desk.part(slot).isEmpty()) part(desk.part(slot), slot, height, stack, buffers, light);
    }

    private static void part(ItemStack item, Slot slot, float height, PoseStack stack, MultiBufferSource buffers, int light) {
        final Vec3 center = slot.box.getCenter();
        stack.pushPose();
        stack.translate(center.x - 8, center.y - 8 + height, center.z - 8);
        model(Minecraft.getInstance().getItemRenderer().getItemModelShaper().getItemModel(item), stack, buffers, light);
        stack.popPose();
    }

    static void model(ModelResourceLocation model, PoseStack stack, MultiBufferSource buffers, int light) {
        model(Minecraft.getInstance().getModelManager().getModel(model), stack, buffers, light);
    }

    /** Draws a model with its own units, so sixteen to a block. */
    private static void model(BakedModel model, PoseStack stack, MultiBufferSource buffers, int light) {
        stack.pushPose();
        stack.scale(16, 16, 16);
        Minecraft.getInstance().getBlockRenderer().getModelRenderer().renderModel(stack.last(), buffers.getBuffer(Sheets.cutoutBlockSheet()),
                null, model, 1, 1, 1, light, OverlayTexture.NO_OVERLAY);
        stack.popPose();
    }

    /** A screw follows its thread while a screwdriver turns it. */
    static void screw(ComputerBlockEntity desk, int i, Vec3 at, float partial, PoseStack stack, MultiBufferSource buffers, int light) {
        final float time = desk.screwTicks[i] + partial, t = Mth.clamp((time - 2) / (DeskBlockEntity.SCREW_TICKS - 4), 0, 1);
        final float out = desk.screwOut(i) ? t : 1 - t, turn = out * 900;
        final VertexConsumer solid = buffers.getBuffer(RenderType.entitySolid(WHITE));
        stack.pushPose();
        stack.translate(at.x, at.y + out * 0.9, at.z);
        stack.mulPose(Axis.YP.rotationDegrees(turn));
        if (out > 0) Shapes3d.box(stack.last(), solid, -0.2F, -0.9F, -0.2F, 0.2F, 0, 0.2F, 0x8C9097, light);
        Shapes3d.box(stack.last(), solid, -0.5F, 0, -0.5F, 0.5F, 0.25F, 0.5F, STEEL, light);
        Shapes3d.box(stack.last(), solid, -0.4F, 0.25F, -0.09F, 0.4F, 0.27F, 0.09F, 0x55585E, light);
        Shapes3d.box(stack.last(), solid, -0.09F, 0.25F, -0.4F, 0.09F, 0.27F, 0.4F, 0x55585E, light);
        if (time < DeskBlockEntity.SCREW_TICKS) {
            final float away = time < 2 ? 2 - time : Math.max(0, time - DeskBlockEntity.SCREW_TICKS + 2);
            stack.translate(0, 0.27 + away * 1.5, 0);
            Shapes3d.box(stack.last(), solid, -0.22F, 0, -0.22F, 0.22F, 3.6F, 0.22F, 0xC9CCD1, light);
            Shapes3d.box(stack.last(), solid, -0.7F, 3.6F, -0.7F, 0.7F, 7, 0.7F, 0xB83A2E, light);
            Shapes3d.box(stack.last(), solid, -0.8F, 3.6F, -0.8F, 0.8F, 4.1F, 0.8F, 0x7C241C, light);
        }
        stack.popPose();
    }

    private static void light(PoseStack.Pose pose, VertexConsumer out, float x, float y, boolean on, int bright, int dark, int light) {
        Shapes3d.box(pose, out, x, y, 4.8F, x + 0.6F, y + 0.6F, 5.1F, on ? bright : dark, on ? Shapes3d.GLOW : light);
    }

    /** The picture opens from a bright line when the tube warms up and collapses into one when it goes off. */
    private static void picture(DeskBlockEntity desk, float partial, PoseStack.Pose pose, MultiBufferSource buffers) {
        final float t = desk.tubeTicks + partial;
        final float middle = (TOP + BOTTOM) / 2, half = (TOP - BOTTOM) / 2;
        if (!desk.lit) {
            if (t >= 9) return;
            final float height = Math.max(0.12F, half * (1 - t / 3)), width = t < 4 ? 1 : Math.max(0.03F, 1 - (t - 4) / 3);
            final float center = (LEFT + RIGHT) / 2, reach = (LEFT - RIGHT) / 2 * width;
            final int v = (int) (255 * Mth.clamp((9 - t) / 4, 0, 1));
            glow(pose, buffers, center + reach, middle + height, center - reach, middle - height, 0xFF000000 | v << 16 | v << 8 | v);
            return;
        }
        final ComputerBlockEntity computer = desk.computerOf(Piece.MONITOR);
        if (computer == null) return;
        final float open = Mth.clamp((t - 3) / 5, 0.02F, 1), bright = Mth.clamp((t - 3) / 22, 0, 1);
        final int v = (int) (255 * (0.25F + 0.75F * bright)), color = 0xFF000000 | v << 16 | v << 8 | v;
        final float top = middle + half * open, bottom = middle - half * open;
        final VertexConsumer out = buffers.getBuffer(PICTURE.apply(ScreenPicture.of(computer.screen).id));
        out.addVertex(pose, LEFT, top, GLASS).setUv(0, 0).setColor(color);
        out.addVertex(pose, LEFT, bottom, GLASS).setUv(0, 1).setColor(color);
        out.addVertex(pose, RIGHT, bottom, GLASS).setUv(1, 1).setColor(color);
        out.addVertex(pose, RIGHT, top, GLASS).setUv(1, 0).setColor(color);

        final int cursor = computer.screen.graphics() ? -1 : computer.screen.cursor;
        if (cursor < 0 || open < 1 || !cursorVisible()) return;
        final float w = (LEFT - RIGHT) / Terminal.COLS, h = (TOP - BOTTOM) / Terminal.ROWS;
        final float x = LEFT - cursor % Terminal.COLS * w, y = TOP - cursor / Terminal.COLS * h;
        glow(pose, buffers, x, y - h * 0.8F, x - w, y - h, 0xFF000000 | ScreenPicture.rgb(7, computer.screen.mono));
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

    /** Draws one cable, from its socket on the computer to whatever it goes to. */
    static void cable(ComputerBlockEntity computer, int cable, Direction facing, float partial, PoseStack stack, MultiBufferSource buffers) {
        final BlockPos here = computer.getBlockPos(), there = computer.cable(cable);
        final Piece piece = DeskBlockEntity.pieceOn(cable);
        final BlockState other = computer.getLevel().getBlockState(there);
        final Vec3 offset = Vec3.atLowerCornerOf(there.subtract(here));
        final Vec3 end, outwards;
        if (piece == null) {
            if (!(other.getBlock() instanceof SerialPortBlock)) return;
            outwards = Vec3.atLowerCornerOf(other.getValue(SerialPortBlock.FACING).getNormal());
            end = offset.add(0.5, 0.5, 0.5).add(outwards.scale(-5 / 16.0));
        } else {
            if (!(other.getBlock() instanceof DeskBlock) || !piece.in(other)) return;
            final Direction way = other.getValue(DeskBlock.FACING);
            final AABB box = piece.box(other);
            if (piece == Piece.MONITOR) {
                final int turn = computer.getLevel().getBlockEntity(there) instanceof DeskBlockEntity desk ? desk.turn() : 0;
                final Vec3 plug = Piece.fromMonitor(other, turn, new Vec3(8, box.minY + 3, box.maxZ)), behind = Piece.fromMonitor(other, turn, new Vec3(8, box.minY + 3, box.maxZ + 16));
                final Vec3 at = DeskBlock.toWorld(way, plug.x, plug.y, plug.z);
                end = offset.add(at);
                outwards = DeskBlock.toWorld(way, behind.x, behind.y, behind.z).subtract(at);
            } else {
                end = offset.add(DeskBlock.toWorld(way, box.getCenter().x, 0.5, box.maxZ));
                outwards = Vec3.atLowerCornerOf(way.getOpposite().getNormal());
            }
        }

        // The plugs slide the last bit into their sockets, then the cable drops into its curve.
        final float t = Math.min(computer.plugTicks[cable] + partial, PLUG_TICKS) / PLUG_TICKS;
        final float in = 1 - (1 - t) * (1 - t);
        final boolean serial = piece == null, small = piece == Piece.KEYBOARD || piece == Piece.MOUSE;
        final Vec3 backwards = Vec3.atLowerCornerOf(facing.getOpposite().getNormal());
        final Vec3 from = computer.socket(cable);
        final Vec3 a = DeskBlock.toWorld(facing, from.x, from.y, from.z).add(backwards.scale((1 - in) * 0.35));
        final Vec3 b = small ? end : end.add(outwards.scale((1 - in) * 0.35));
        final VertexConsumer out = buffers.getBuffer(RenderType.entitySolid(WHITE));
        final PoseStack.Pose pose = stack.last();
        final Vec3 a1 = a.add(backwards.scale((serial ? 2 : 1.2) / 16)), b1 = b.add(outwards.scale((serial ? 2 : small ? 0.3 : 1.2) / 16));
        final int plug = cable == DeskBlockEntity.KEYBOARD ? 0x8A5FC0 : cable == DeskBlockEntity.MOUSE ? 0x4FA66A : cable == DeskBlockEntity.DISPLAY ? 0x2F5FA8 : PLUG;
        final int color = serial ? 0x3C3D45 : cable == DeskBlockEntity.DISPLAY ? 0x55565C : 0xB5B2A3;
        final double thick = (small ? 0.22 : 0.4) / 16;
        Shapes3d.segment(pose, out, a, a1, (small ? 0.5 : 0.8) / 16, plug, lightAt(computer, a1));
        if (!small) Shapes3d.segment(pose, out, b, b1, (serial ? 1.1 : 0.8) / 16, plug, lightAt(computer, b1));

        // A cable to the front goes around the case instead of through it.
        final List<Vec3> route = new ArrayList<>(List.of(a1));
        Vec3 last = a1, lastWay = backwards;
        final Vec3 forward = backwards.scale(-1);
        if (computer.back() / 16 - 0.35 > along(b1, facing)) {
            final double middle = DeskBlock.toWorld(facing, 8, 0, 8).dot(side(facing)), at = b1.dot(side(facing));
            final double x = piece == Piece.MOUSE || piece != Piece.KEYBOARD && at < middle ? 0.55 : 15.45;
            if (piece != Piece.MONITOR || !there.equals(here)) {
                route.add(DeskBlock.toWorld(facing, from.x, Math.max(0.4, from.y - 1.2), computer.back() + 1.6));
                route.add(DeskBlock.toWorld(facing, x, 0.35, computer.back() + 0.8));
                last = DeskBlock.toWorld(facing, x, 0.35, computer.front() - 0.3);
                lastWay = forward;
                route.add(last);
            }
        }
        final double distance = last.distanceTo(b1);
        if (small && distance < 0.8) {
            route.add(b1);
        } else {
            final double reach = Mth.clamp(distance * 0.45, 0.12, 1.2), sag = Math.min(0.05 + distance * 0.12, 1) * in;
            final Vec3 down = new Vec3(0, distance < 0.8 ? 0 : -sag, 0);
            final Vec3 c1 = last.add(lastWay.scale(reach)).add(down), c2 = b1.add(outwards.scale(reach)).add(down);
            for (int i = 1; i <= SEGMENTS; i++) {
                final double s = i / (double) SEGMENTS, r = 1 - s;
                route.add(last.scale(r * r * r).add(c1.scale(3 * r * r * s)).add(c2.scale(3 * r * s * s)).add(b1.scale(s * s * s)));
            }
        }
        for (int i = 1; i < route.size(); i++) Shapes3d.segment(pose, out, route.get(i - 1), route.get(i), thick, color, lightAt(computer, route.get(i)));
    }

    /** How far back a point is, counted from the front of the block. */
    private static double along(Vec3 point, Direction facing) {
        final Vec3 back = Vec3.atLowerCornerOf(facing.getOpposite().getNormal());
        return point.subtract(DeskBlock.toWorld(facing, 8, 0, 0)).dot(back);
    }

    /** Direction in which model x grows. */
    private static Vec3 side(Direction facing) {
        return DeskBlock.toWorld(facing, 16, 0, 0).subtract(DeskBlock.toWorld(facing, 0, 0, 0));
    }

    private static int lightAt(ComputerBlockEntity computer, Vec3 p) {
        return LevelRenderer.getLightColor(computer.getLevel(), BlockPos.containing(p.add(Vec3.atLowerCornerOf(computer.getBlockPos()))));
    }

    @Override
    public AABB getRenderBoundingBox(DeskBlockEntity computer) {
        return bounds(computer);
    }

    static AABB bounds(ComputerBlockEntity computer) {
        AABB box = new AABB(computer.getBlockPos());
        for (int i = 0; i < DeskBlockEntity.CABLES; i++) {
            if (computer.cable(i) != null) box = box.minmax(new AABB(computer.cable(i)).inflate(1));
        }
        return box;
    }
}
