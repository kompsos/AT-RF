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
import kompsos.atrf.block.Monitor;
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
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import java.util.function.Function;
import java.util.stream.Collectors;

/** Everything on a computer that moves or glows: picture, power button, lights and cables. */
public final class DeskRenderer implements BlockEntityRenderer<DeskBlockEntity> {
    static final ResourceLocation WHITE = AtRf.id("textures/white.png");
    static final Map<Chassis, ModelResourceLocation> LIDS = Arrays.stream(Chassis.values()).collect(Collectors.toMap(
            Function.identity(), kind -> ModelResourceLocation.standalone(AtRf.id("block/" + kind.getSerializedName() + "_lid"))));
    static final Map<Monitor, ModelResourceLocation> MONITORS = Arrays.stream(Monitor.values()).collect(Collectors.toMap(
            Function.identity(), kind -> ModelResourceLocation.standalone(AtRf.id("block/" + kind.id()))));
    private static final int STEEL = 0xD9DCE0;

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
        if (Piece.CASE.in(state)) {
            stack.pushPose();
            stack.translate(0, 0, -Chassis.BEHIND); // The numbers in there are those inside a case.
            computer(desk, state, partial, stack, buffers, Math.max(light, frontLight), frontLight);
            stack.popPose();
        }
        if (Piece.KEYBOARD.in(state)) Hands.typing(desk, stack, 14.4F, 5.1F, 0.9F, 3.3F, 1.4F, partial, buffers, light);
        if (Piece.MOUSE.in(state)) Hands.mouse(desk, stack, new Vec3(2.2, 1.1, 2.4), partial, buffers, light);
        if (Piece.MONITOR.in(state)) {
            stack.pushPose();
            stack.translate(8, Piece.CASE.in(state) ? Piece.RAISED : 0, Piece.pivot(state, desk.turn()));
            stack.mulPose(Axis.YP.rotationDegrees(-22.5F * desk.turn()));
            stack.translate(-8, 0, -Piece.MIDDLE);
            final Monitor kind = desk.monitor();
            model(MONITORS.get(kind), stack, buffers, light);
            final VertexConsumer solid = buffers.getBuffer(RenderType.entitySolid(WHITE));
            Shapes3d.box(stack.last(), solid, kind.lampX, kind.lampY, kind.lampZ, kind.lampX + 0.8F, kind.lampY + 0.5F, kind.lampZ + 0.3F, desk.lit ? 0x9DFF5A : 0x24401A, desk.lit ? Shapes3d.GLOW : frontLight);
            picture(desk, partial, stack.last(), buffers);
            stack.popPose();
        }
        stack.popPose();

        CableShape.draw(desk, partial, stack, buffers);
    }

    /** Ways out of a case: to the front and up. */
    private static final Vec3 OUT = new Vec3(0, 0, -1), UP = new Vec3(0, 1, 0);

    /** From 0 to 1 and back while a finger pushes the power button. */
    static float pressed(ComputerBlockEntity desk, float partial) {
        final float time = desk.buttonTicks + partial;
        return time > 1 && time < 7 ? Mth.sin((time - 1) / 6 * Mth.PI) : 0;
    }

    /** From 0, shut, to 1, open. A lid that opens goes a little too far and falls back, and one that shuts bounces once. */
    static float swing(float t, boolean opens) {
        final float s = Mth.clamp(t / 0.72F, 0, 1), eased = s * s * (3 - 2 * s), after = Mth.sin(Mth.clamp((t - 0.72F) / 0.28F, 0, 1) * Mth.PI);
        return opens ? eased + 0.05F * after * after : 1 - eased + 0.03F * after * after;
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
        final float pressed = pressed(desk, partial) * 0.35F;
        final Chassis kind = desk.kind();
        final AABB button = kind.button;
        Shapes3d.box(stack.last(), solid, (float) button.minX, (float) button.minY, 4.5F + pressed, (float) button.maxX, (float) button.maxY, 5.1F, kind.spec.preBuilt() ? 0x9A978A : 0xB9BBB6, frontLight);
        Hands.one(desk, stack, new Vec3(button.getCenter().x, button.getCenter().y, 4.4 + pressed), OUT, 0, Hands.visit(desk.buttonTicks + partial, 2, 6, 4), 0, buffers, light);
        solid = buffers.getBuffer(RenderType.entitySolid(WHITE));
        final float lift = kind.server ? (float) Chassis.LIFT : 0;
        light(stack.last(), solid, kind.tower ? 3.3F : 4.1F, kind.tower ? 6 : 2.3F + lift, on, 0x9DFF5A, 0x24401A, frontLight);
        light(stack.last(), solid, kind.tower ? 2.1F : 4.1F, kind.tower ? 6 : 1.1F + lift, on && desk.screen.diskBusy, 0xFFB52E, 0x4A3410, frontLight);
        socket(stack.last(), solid, kind.usb.move(0, 0, Chassis.BEHIND), frontLight);
        disc(desk, desk.discSlot(), kind.disc.getCenter().with(Direction.Axis.Z, 6.2), OUT, partial, stack, buffers, frontLight);
        disc(desk, desk.usbSlot(), kind.usb.getCenter().with(Direction.Axis.Z, 3.7), OUT, partial, stack, buffers, frontLight);

        final boolean open = state.getValue(DeskBlock.OPEN);
        stack.pushPose();
        if (kind.tower) { // From here on everything is measured in a case that lies flat.
            stack.translate(1, 15, 0);
            stack.mulPose(Axis.ZP.rotationDegrees(-90));
        }
        stack.translate(0, lift, 0);
        for (Slot slot : desk.slots()) if (slot.bay()) bay(desk, slot, on, partial, stack, buffers, frontLight);
        for (Slot slot : desk.slots()) { // Cards also show through the back.
            if (!slot.outside() && !slot.bay() && (open || slot.kind == kompsos.atrf.vm.Part.Kind.CARD)) part(desk, slot, partial, stack, buffers, light);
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
        stack.translate(0, 4, 16);
        stack.mulPose(Axis.XP.rotationDegrees(90 * swing((desk.lidTicks + partial) / DeskBlockEntity.LID_TICKS, desk.lidOpen())));
        stack.translate(0, -4, -16);
        model(LIDS.get(kind), stack, buffers, light);
        Hands.one(desk, stack, new Vec3(9, 4.1, 7), UP, 0, Hands.lid(desk.lidTicks + partial, DeskBlockEntity.LID_TICKS, desk.lidOpen()), 0, buffers, light);
        if (!Piece.MONITOR.in(state)) for (int i = 0; i < DeskBlockEntity.SCREWS; i++) screw(desk, i, Chassis.screwInCase(i), partial, stack, buffers, light);
        stack.popPose();
    }

    /** A hard disk in a server stands in a tray, which slides out of the front. */
    private static void bay(DeskBlockEntity desk, Slot slot, boolean on, float partial, PoseStack stack, MultiBufferSource buffers, int light) {
        final float t = Mth.clamp((desk.partTicks[slot.index] + partial) / DeskBlockEntity.PART_TICKS, 0, 1);
        final boolean in = !desk.part(slot).isEmpty();
        final ItemStack item = in ? desk.part(slot) : desk.leaving[slot.index];
        final float reach = Hands.visit(desk.partTicks[slot.index] + partial, 3, DeskBlockEntity.PART_TICKS, 5);
        if (item.isEmpty() || !in && t >= 1 && reach <= 0) return;
        final Vec3 at = slot.box.getCenter();
        stack.pushPose();
        stack.translate(at.x, at.y, at.z + 0.2 - (in ? (1 - t) * (1 - t) : t * t) * 5);
        final Vector3f far = Hands.one(desk, stack, new Vec3(0, -0.3, -2.8), OUT, 1.5F, reach, 0, buffers, light);
        if (!in && t >= 1 && far.lengthSquared() == 0) {
            stack.popPose();
            return;
        }
        if (in == t < 0.5F) Hands.carried(stack, far);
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

    /** The metal frame of a USB socket with the white tongue in it. */
    static void socket(PoseStack.Pose pose, VertexConsumer solid, AABB at, int light) {
        final float x0 = (float) at.minX, y0 = (float) at.minY, z0 = (float) at.minZ, x1 = (float) at.maxX, y1 = (float) at.maxY, z1 = (float) at.maxZ;
        final boolean side = x1 - x0 < z1 - z0;
        Shapes3d.box(pose, solid, x0, y0, z0, x1, y1, z1, STEEL, light);
        if (side) Shapes3d.box(pose, solid, x0 - 0.02F, y0 + 0.1F, z0 + 0.12F, x1, y1 - 0.1F, z1 - 0.12F, 0x17181B, light);
        else Shapes3d.box(pose, solid, x0 + 0.12F, y0 + 0.1F, z0 - 0.02F, x1 - 0.12F, y1 - 0.1F, z1, 0x17181B, light);
        final float half = (y0 + y1) / 2;
        if (side) Shapes3d.box(pose, solid, x0 - 0.04F, half, z0 + 0.22F, x1, half + 0.1F, z1 - 0.22F, 0xE8E8E4, light);
        else Shapes3d.box(pose, solid, x0 + 0.22F, half, z0 - 0.04F, x1 - 0.22F, half + 0.1F, z1, 0xE8E8E4, light);
    }

    /** A disc slides into the drive until only its edge sticks out, and a USB drive into its socket. The way is the direction in which it comes out. */
    static void disc(ComputerBlockEntity desk, Slot slot, Vec3 inside, Vec3 way, float partial, PoseStack stack, MultiBufferSource buffers, int light) {
        final float t = Mth.clamp((desk.partTicks[slot.index] + partial) / DeskBlockEntity.PART_TICKS, 0, 1);
        final boolean in = !desk.part(slot).isEmpty();
        final ItemStack item = in ? desk.part(slot) : desk.leaving[slot.index];
        final float reach = Hands.visit(desk.partTicks[slot.index] + partial, 3, DeskBlockEntity.PART_TICKS - 1, 5);
        if (item.isEmpty() || !in && t >= 1 && reach <= 0) return;
        final Vec3 at = inside.add(way.scale((in ? (1 - t) * (1 - t) : t * t) * 5));
        stack.pushPose();
        final Vector3f far = Hands.one(desk, stack, at.add(way.scale(2)), way, 1, reach, 0, buffers, light);
        if (!in && t >= 1 && far.lengthSquared() == 0) {
            stack.popPose();
            return;
        }
        if (in == t < 0.5F) Hands.carried(stack, far);
        stack.translate(at.x, at.y, at.z);
        if (way.x != 0) stack.mulPose(Axis.YP.rotationDegrees(90));
        stack.translate(-8, -8, -8);
        model(Minecraft.getInstance().getItemRenderer().getItemModelShaper().getItemModel(item), stack, buffers, light);
        stack.popPose();
    }

    /** The part in a slot, and one that is on its way out. */
    static void part(ComputerBlockEntity desk, Slot slot, float partial, PoseStack stack, MultiBufferSource buffers, int light) {
        final int i = slot.index;
        final float t = Mth.clamp((desk.partTicks[i] + partial) / DeskBlockEntity.PART_TICKS, 0, 1);
        final boolean leaves = !desk.leaving[i].isEmpty();
        final ItemStack item = leaves ? desk.leaving[i] : desk.part(slot);
        final AABB box = slot.box;
        final boolean large = switch (slot.kind) {
            case BOARD, POWER, DISK, CARD -> true;
            default -> false;
        };
        float height = 0, tilt = 0; // In degrees
        if (leaves) { // It is rocked loose, then it comes out faster and faster.
            final float loose = Mth.clamp(t / 0.4F, 0, 1), away = Mth.clamp((t - 0.4F) / 0.6F, 0, 1);
            height = 0.5F * loose + 6.5F * away * away;
            tilt = Mth.sin(loose * Mth.TWO_PI) * 4 + 6 * away * away;
        } else if (t < 1) { // It glides down at an angle, stops just above its socket, and is pushed in.
            final float far = Mth.clamp(1 - t / 0.65F, 0, 1), push = Mth.clamp((t - 0.72F) / 0.2F, 0, 1);
            height = 0.8F * (1 - push * push) + 6 * far * far;
            tilt = 8 * far;
        }
        if (slot.kind == kompsos.atrf.vm.Part.Kind.CPU) tilt = 0; // Its pins go straight up and down.
        final boolean along = box.getZsize() >= box.getXsize();
        stack.pushPose();
        stack.translate(box.getCenter().x, box.minY + height, box.getCenter().z);
        if (tilt != 0) stack.mulPose((along ? Axis.XP : Axis.ZP).rotationDegrees(tilt));
        stack.translate(-box.getCenter().x, -box.minY, -box.getCenter().z);
        final float time = desk.partTicks[i] + partial;
        Vector3f far = new Vector3f();
        if (time < DeskBlockEntity.PART_TICKS * 1.5F && latest(desk.partTicks, i)) {
            final float reach = Hands.visit(time, 3, DeskBlockEntity.PART_TICKS, 5);
            final Vec3 top = new Vec3(box.getCenter().x, box.maxY, box.getCenter().z);
            final Vec3 end = along ? new Vec3(0, 0, box.getZsize() / 2 - 0.6) : new Vec3(box.getXsize() / 2 - 0.6, 0, 0);
            if (large) far = Hands.both(desk, stack, top.subtract(end), top.add(end), UP, 1.5F, reach, buffers, light);
            else far = Hands.one(desk, stack, top, UP, 1, reach, 0, buffers, light);
            if (leaves != t > 0.5F) far.zero(); // It is in its socket when the hand comes for it, and stays there when the hand has put it in.
        }
        if (!item.isEmpty() && !(leaves && t >= 1 && far.lengthSquared() == 0)) {
            final Vec3 center = box.getCenter();
            stack.pushPose();
            Hands.carried(stack, far);
            stack.translate(center.x - 8, center.y - 8, center.z - 8);
            model(Minecraft.getInstance().getItemRenderer().getItemModelShaper().getItemModel(item), stack, buffers, light);
            stack.popPose();
        }
        stack.popPose();
    }

    static void model(ModelResourceLocation model, PoseStack stack, MultiBufferSource buffers, int light) {
        model(Minecraft.getInstance().getModelManager().getModel(model), stack, buffers, light);
    }

    /** An item with its middle at a point. */
    static void item(ItemStack item, float x, float y, float z, PoseStack stack, MultiBufferSource buffers, int light) {
        stack.pushPose();
        stack.translate(x - 8, y - 8, z - 8);
        model(Minecraft.getInstance().getItemRenderer().getItemModelShaper().getItemModel(item), stack, buffers, light);
        stack.popPose();
    }

    /** Draws a model with its own units, so sixteen to a block. */
    private static void model(BakedModel model, PoseStack stack, MultiBufferSource buffers, int light) {
        stack.pushPose();
        stack.scale(16, 16, 16);
        Minecraft.getInstance().getBlockRenderer().getModelRenderer().renderModel(stack.last(), buffers.getBuffer(Sheets.cutoutBlockSheet()),
                null, model, 1, 1, 1, light, OverlayTexture.NO_OVERLAY);
        stack.popPose();
    }

    /** Whether this is what moved last. A player who works fast goes on to the next thing before the last one is done. */
    private static boolean latest(int[] ticks, int i) {
        for (int n = 0; n < ticks.length; n++) if (ticks[n] < ticks[i] || ticks[n] == ticks[i] && n < i) return false;
        return true;
    }

    /** A screw follows its thread while a screwdriver turns it. */
    static void screw(ComputerBlockEntity desk, int i, Vec3 at, float partial, PoseStack stack, MultiBufferSource buffers, int light) {
        // The hand turns, lets go, turns back and takes hold again, four times.
        final float time = desk.screwTicks[i] + partial, reach = Hands.visit(time, 4, DeskBlockEntity.SCREW_TICKS - 4, 4);
        final float stroke = Mth.clamp((time - 4) / 4, 0, 4), whole = Math.min(3, Mth.floor(stroke)), rest = stroke - whole;
        final float push = Mth.clamp(rest / 0.65F, 0, 1), eased = push * push * (3 - 2 * push), t = (whole + eased) / 4;
        final float wrist = rest < 0.65F ? eased - 0.5F : 0.5F - (rest - 0.65F) / 0.35F;
        final float out = desk.screwOut(i) ? t : 1 - t, turn = out * 600;
        VertexConsumer solid = buffers.getBuffer(RenderType.entitySolid(WHITE));
        stack.pushPose();
        stack.translate(at.x, at.y + out * 0.9, at.z);
        stack.mulPose(Axis.YP.rotationDegrees(turn));
        if (out > 0) Shapes3d.box(stack.last(), solid, -0.2F, -0.9F, -0.2F, 0.2F, 0, 0.2F, 0x8C9097, light);
        Shapes3d.box(stack.last(), solid, -0.5F, 0, -0.5F, 0.5F, 0.25F, 0.5F, STEEL, light);
        Shapes3d.box(stack.last(), solid, -0.4F, 0.25F, -0.09F, 0.4F, 0.27F, 0.09F, 0x55585E, light);
        Shapes3d.box(stack.last(), solid, -0.09F, 0.25F, -0.4F, 0.09F, 0.27F, 0.4F, 0x55585E, light);
        if (time < DeskBlockEntity.SCREW_TICKS && latest(desk.screwTicks, i)) {
            stack.translate(0, 0.27 + (1 - reach) * 4, 0);
            stack.pushPose();
            stack.mulPose(Axis.YP.rotationDegrees(-turn)); // The hand comes from the player, however far the screw has turned.
            final Vector3f far = Hands.one(desk, stack, new Vec3(0, 6, 0), UP, 2, reach, wrist * (desk.screwOut(i) ? -130 : 130), buffers, light);
            stack.popPose();
            Hands.carried(stack, far);
            solid = buffers.getBuffer(RenderType.entitySolid(WHITE)); // The arm was drawn in between.
            Shapes3d.box(stack.last(), solid, -0.22F, 0, -0.22F, 0.22F, 3.6F, 0.22F, 0xC9CCD1, light);
            Shapes3d.box(stack.last(), solid, -0.7F, 3.6F, -0.7F, 0.7F, 7, 0.7F, 0xB83A2E, light);
            Shapes3d.box(stack.last(), solid, -0.8F, 3.6F, -0.8F, 0.8F, 4.1F, 0.8F, 0x7C241C, light);
            stack.popPose();
            // The case doesn't move with the screw, and neither does the hand on it.
            Hands.other(desk, stack, new Vec3(1.4, at.y, at.z + 3), new Vec3(14.6, at.y, at.z + 3), UP, reach, buffers, light);
        } else stack.popPose();
    }

    private static void light(PoseStack.Pose pose, VertexConsumer out, float x, float y, boolean on, int bright, int dark, int light) {
        Shapes3d.box(pose, out, x, y, 4.8F, x + 0.6F, y + 0.6F, 5.1F, on ? bright : dark, on ? Shapes3d.GLOW : light);
    }

    /** The picture opens from a bright line when the tube warms up and collapses into one when it goes off. */
    private static void picture(DeskBlockEntity desk, float partial, PoseStack.Pose pose, MultiBufferSource buffers) {
        final float t = desk.tubeTicks + partial;
        final Monitor kind = desk.monitor();
        // In model units, for a computer facing north. Seen from the front, x runs right to left.
        final float left = kind.left, right = left - kind.wide, high = kind.high, middle = kind.top - high / 2, half = high / 2, glass = kind.glass;
        if (!desk.lit) {
            if (t >= 9 || kind.flat()) return;
            final float height = Math.max(0.12F, half * (1 - t / 3)), width = t < 4 ? 1 : Math.max(0.03F, 1 - (t - 4) / 3);
            final float center = (left + right) / 2, reach = kind.wide / 2 * width;
            final int v = (int) (255 * Mth.clamp((9 - t) / 4, 0, 1));
            glow(pose, buffers, glass, center + reach, middle + height, center - reach, middle - height, 0xFF000000 | v << 16 | v << 8 | v);
            return;
        }
        final ComputerBlockEntity computer = desk.computerOf(Piece.MONITOR);
        if (computer == null) return;
        computer.screen.setAmber(kind.amber());
        final float open = kind.flat() ? 1 : Mth.clamp((t - 3) / 5, 0.02F, 1), bright = Mth.clamp((t - 3) / 22, 0, 1);
        final int v = (int) (255 * (0.25F + 0.75F * bright)), color = 0xFF000000 | v << 16 | v << 8 | v;
        final float top = middle + half * open, bottom = middle - half * open;
        final VertexConsumer out = buffers.getBuffer(PICTURE.apply(ScreenPicture.of(computer.screen).id));
        out.addVertex(pose, left, top, glass).setUv(0, 0).setColor(color);
        out.addVertex(pose, left, bottom, glass).setUv(0, 1).setColor(color);
        out.addVertex(pose, right, bottom, glass).setUv(1, 1).setColor(color);
        out.addVertex(pose, right, top, glass).setUv(1, 0).setColor(color);

        final int cursor = computer.screen.graphics() ? -1 : computer.screen.cursor;
        if (cursor < 0 || open < 1 || !cursorVisible()) return;
        final float w = kind.wide / Terminal.COLS, h = high / Terminal.ROWS;
        final float x = left - cursor % Terminal.COLS * w, y = kind.top - cursor / Terminal.COLS * h;
        glow(pose, buffers, glass, x, y - h * 0.8F, x - w, y - h, 0xFF000000 | ScreenPicture.rgb(7, computer.screen));
    }

    static boolean cursorVisible() {
        return Util.getMillis() / 266 % 2 == 0;
    }

    private static void glow(PoseStack.Pose pose, MultiBufferSource buffers, float glass, float left, float top, float right, float bottom, int argb) {
        final VertexConsumer out = buffers.getBuffer(PLAIN_GLOW);
        final float z = glass - 0.02F;
        out.addVertex(pose, left, top, z).setColor(argb);
        out.addVertex(pose, left, bottom, z).setColor(argb);
        out.addVertex(pose, right, bottom, z).setColor(argb);
        out.addVertex(pose, right, top, z).setColor(argb);
    }

    @Override
    public AABB getRenderBoundingBox(DeskBlockEntity computer) {
        return CableShape.bounds(computer);
    }

    @Override
    public int getViewDistance() {
        return GearRenderer.WHOLE;
    }
}
