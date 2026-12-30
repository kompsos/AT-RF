package kompsos.atrf.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import kompsos.atrf.AtRf;
import kompsos.atrf.block.AdapterBlockEntity;
import kompsos.atrf.block.AntennaBlockEntity;
import kompsos.atrf.block.FloppyDriveBlockEntity;
import kompsos.atrf.block.Gear;
import kompsos.atrf.block.GearBlock;
import kompsos.atrf.block.GearBlockEntity;
import kompsos.atrf.block.MicrophoneBlockEntity;
import kompsos.atrf.block.PhotoFaxBlockEntity;
import kompsos.atrf.block.RadioBlockEntity;
import kompsos.atrf.block.SdrBlockEntity;
import kompsos.atrf.block.TeletypeBlockEntity;
import kompsos.atrf.block.TelevisionBlockEntity;
import kompsos.atrf.block.TransmitterBlockEntity;
import kompsos.atrf.block.VideoCameraBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

import java.util.List;
import com.mojang.math.Axis;

/** The parts of radio equipment that move, glow or show something. */
public final class GearRenderer implements BlockEntityRenderer<GearBlockEntity> {
    private static final int PAPER = 0xF1EEE2, METAL = 0xC4C9D0;

    public GearRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(GearBlockEntity gear, float partial, PoseStack stack, MultiBufferSource buffers, int light, int overlay) {
        stack.pushPose();
        if (gear instanceof AntennaBlockEntity antenna) {
            if (antenna.gear == Gear.CACTUSCRAFT_BEAM) beam(antenna, stack, buffers, light);
        } else if (gear instanceof VideoCameraBlockEntity camera) {
            head(camera, stack, buffers, light);
        } else {
            DeskRenderer.toModel(stack, gear.getBlockState().getValue(GearBlock.FACING));
            if (gear instanceof RadioBlockEntity radio) {
                if (radio.canSend()) transceiver(radio, partial, stack, buffers, light);
                else receiver(radio, partial, stack, buffers, light);
            } else if (gear instanceof TeletypeBlockEntity teletype) teletype(teletype, partial, stack, buffers, light);
            else if (gear instanceof PhotoFaxBlockEntity fax) fax(fax, partial, stack, buffers, light);
            else if (gear instanceof TelevisionBlockEntity tv) television(tv, stack, buffers, light);
            else if (gear instanceof TransmitterBlockEntity sender) transmitter(sender, stack, buffers, light);
            else if (gear instanceof SdrBlockEntity sdr) lamp(stack, buffers, 7.7F, 1.0F, 5, 0.5F, sdr.cable(0) != null, 0x66B8FF, light);
            else if (gear instanceof MicrophoneBlockEntity microphone) lamp(stack, buffers, 7.7F, 0.6F, 5.5F, 0.6F, microphone.on(), microphone.live() ? 0xFF5040 : 0x6CE86C, light);
            else if (gear instanceof FloppyDriveBlockEntity drive) {
                lamp(stack, buffers, 5.2F, 0.45F, 3, 0.5F, !drive.disc().isEmpty() && drive.cable(0) != null, 0x6CE86C, light);
                if (!drive.disc().isEmpty()) DeskRenderer.item(drive.disc(), 8, 1.05F, 4.5F, stack, buffers, light);
            }
            else if (gear instanceof AdapterBlockEntity adapter) {
                final boolean on = adapter.alive();
                for (int i = 0; i < 3; i++) lamp(stack, buffers, 5.2F + i * 1.1F, 1.7F, 5, 0.5F, on && (i == 0 || (System.currentTimeMillis() / 130 + i * 3) % 7 < 2), i == 0 ? 0x6CE86C : 0xFFB840, light);
            }
        }
        stack.popPose();
        CableShape.draw(gear, partial, stack, buffers);
    }

    private static VertexConsumer white(MultiBufferSource buffers) {
        return buffers.getBuffer(RenderType.entitySolid(DeskRenderer.WHITE));
    }

    private static void lamp(PoseStack stack, MultiBufferSource buffers, float x, float y, float z, float size, boolean on, int rgb, int light) {
        Shapes3d.box(stack.last(), white(buffers), x, y, z - 0.08F, x + size, y + size * 0.6F, z, on ? rgb : (rgb >> 2 & 0x3F3F3F), on ? Shapes3d.GLOW : light);
    }

    /** Text on the front of a thing. X is the left end as a player sees it, in model units like the size of one dot. */
    private static void text(PoseStack stack, MultiBufferSource buffers, String text, double x, double y, double z, float dot, int rgb, int light) {
        stack.pushPose();
        stack.translate(x, y, z);
        stack.scale(-dot, -dot, dot);
        Minecraft.getInstance().font.drawInBatch(text, 0, 0, 0xFF000000 | rgb, false, stack.last().pose(), buffers, Font.DisplayMode.POLYGON_OFFSET, 0, light);
        stack.popPose();
    }

    /** The mark on a tuning knob, that goes around while somebody tunes. */
    private static void mark(PoseStack stack, MultiBufferSource buffers, double x, double y, double z, double far, int khz, double step, int rgb, int light) {
        final double angle = khz * step;
        final float mx = (float) (x - Math.sin(angle) * far), my = (float) (y + Math.cos(angle) * far);
        Shapes3d.box(stack.last(), white(buffers), mx - 0.14F, my - 0.14F, (float) z - 0.05F, mx + 0.14F, my + 0.14F, (float) z, rgb, light);
    }

    private static void receiver(RadioBlockEntity radio, float partial, PoseStack stack, MultiBufferSource buffers, int light) {
        final float hand = 13.75F - Mth.lerp(partial, radio.lastDial, radio.dial) * 11.5F;
        if (radio.on()) { // The lamp behind the dial
            Shapes3d.box(stack.last(), white(buffers), hand - 0.1F, 4.2F, 3.9F, hand + 0.1F, 7.1F, 3.96F, 0xE03A24, Shapes3d.GLOW);
            for (int i = 0; i < 3; i++) Shapes3d.box(stack.last(), white(buffers), 4 + i * 3, 7.95F, 7 + i % 2, 4.8F + i * 3, 8.02F, 7.8F + i % 2, 0xFFA040, Shapes3d.GLOW);
        } else Shapes3d.box(stack.last(), white(buffers), hand - 0.1F, 4.2F, 3.9F, hand + 0.1F, 7.1F, 3.96F, 0x9C3322, light);
        mark(stack, buffers, 16 - 11.5, 2.05, 3.02, 0.55, radio.khz(), 0.08, 0x3A2A1C, light);
    }

    private static void transceiver(RadioBlockEntity radio, float partial, PoseStack stack, MultiBufferSource buffers, int light) {
        mark(stack, buffers, 8, 2.15, 2.42, 0.62, radio.khz(), 0.35, 0xB8BCC4, light);
        if (!radio.on()) return;
        final String digits = "%d.%03d".formatted(radio.khz() / 1000, radio.khz() % 1000);
        final float wide = Minecraft.getInstance().font.width(digits) * 0.13F;
        text(stack, buffers, digits, 16 - 11.4 + wide, 5.95, 3.17, 0.13F, 0x7FF6FF, Shapes3d.GLOW);
        text(stack, buffers, radio.mode().name(), 16 - 4.6, 5.95, 3.17, 0.06F, 0xFFC860, Shapes3d.GLOW);
        if (radio.sending()) text(stack, buffers, "TX", 16 - 5.9, 5.95, 3.17, 0.06F, 0xFF5040, Shapes3d.GLOW);
        final int bars = Math.round(Mth.lerp(partial, radio.lastNeedle, radio.needle) / 60 * 16);
        for (int i = 0; i < 16; i++) {
            final float x = 16 - 4.6F - i * 0.42F;
            final int color = i > 11 ? 0xFF6040 : 0x7FF6FF;
            Shapes3d.box(stack.last(), white(buffers), x - 0.3F, 4.4F, 3.14F, x, 4.7F, 3.18F, i < bars ? color : 0x17303A, Shapes3d.GLOW);
        }
        lamp(stack, buffers, 12.6F, 4.0F, 3.2F, 0.4F, true, radio.sending() ? 0xFF5040 : 0x6CE86C, light);
    }

    private static void beam(AntennaBlockEntity antenna, PoseStack stack, MultiBufferSource buffers, int light) {
        stack.scale(1 / 16F, 1 / 16F, 1 / 16F);
        stack.translate(8, 0, 8);
        stack.mulPose(Axis.YP.rotationDegrees(-antenna.turn() * 360F / AntennaBlockEntity.TURNS));
        final VertexConsumer out = white(buffers);
        // The front is at the south here, where a turn of zero looks. The shortest one is in front.
        Shapes3d.box(stack.last(), out, -0.4F, 15.4F, -17, 0.4F, 16.2F, 17, METAL, light);
        final float[] places = {-15, -7, 0, 8, 15}, halves = {13, 11.5F, 10.5F, 9.5F, 8.5F};
        for (int i = 0; i < 5; i++) Shapes3d.box(stack.last(), out, -halves[i], 16.2F, places[i] - 0.25F, halves[i], 16.7F, places[i] + 0.25F, i == 1 ? 0xD63C2E : METAL, light);
    }

    /** The studio camera on its tripod, that turns to where somebody aimed it. */
    private static void head(VideoCameraBlockEntity camera, PoseStack stack, MultiBufferSource buffers, int light) {
        stack.scale(1 / 16F, 1 / 16F, 1 / 16F);
        stack.translate(8, VideoCameraBlockEntity.HIGH * 16, 8);
        stack.mulPose(Axis.YP.rotationDegrees(-camera.yaw()));
        stack.mulPose(Axis.XP.rotationDegrees(camera.pitch()));
        final VertexConsumer out = white(buffers);
        final PoseStack.Pose pose = stack.last();
        final int body = 0xD4D2C8, dark = 0x2A2B30;
        Shapes3d.box(pose, out, -1.9F, -1.9F, -5, 1.9F, 2.1F, 2, body, light);
        Shapes3d.box(pose, out, -1.95F, -0.9F, -4.6F, 1.95F, -0.4F, 1.6F, 0x24549C, light);
        Shapes3d.box(pose, out, -1.3F, -1.3F, 2, 1.3F, 1.3F, 4, dark, light);
        // A longer lens looks closer.
        final float far = 4.8F + camera.zoom() * 0.7F;
        Shapes3d.box(pose, out, -1.6F, -1.6F, far - 1, 1.6F, 1.6F, far, 0x3C3E46, light);
        Shapes3d.box(pose, out, -1.0F, -1.0F, far, 1.0F, 1.0F, far + 0.05F, 0x1A2A50, light);
        Shapes3d.box(pose, out, -0.7F, 0.2F, far + 0.05F, -0.2F, 0.7F, far + 0.08F, 0x9CC0E8, light);
        Shapes3d.box(pose, out, 0.6F, 2.1F, -5.6F, 1.8F, 3.4F, -1.4F, dark, light);
        Shapes3d.box(pose, out, -1.6F, 2.1F, 0.6F, -0.6F, 2.8F, 1.6F, camera.live() ? 0xFF3828 : 0x6A1C18, camera.live() ? Shapes3d.GLOW : light);
    }

    private static void transmitter(TransmitterBlockEntity sender, PoseStack stack, MultiBufferSource buffers, int light) {
        lamp(stack, buffers, 13.1F, 6.4F, 3, 0.6F, sender.on(), 0x6CE86C, light);
        lamp(stack, buffers, 11.7F, 6.4F, 3, 0.6F, sender.sending(), 0xFF5040, light);
        // Two needles: what goes out and what comes back.
        final double[] turns = {sender.sending() ? sender.watts() == 100 ? 0.62 : -0.2 : -0.9, sender.sending() ? -0.7 : -0.9};
        for (int i = 0; i < 2; i++) {
            stack.pushPose();
            stack.translate(12.8 - i * 3.6, 2.2, 2.95);
            stack.mulPose(Axis.ZP.rotation((float) -turns[i]));
            Shapes3d.box(stack.last(), white(buffers), -0.05F, 0, -0.03F, 0.05F, 1.7F, 0, 0x202024, light);
            stack.popPose();
        }
        if (!sender.on()) return;
        final String channel = String.valueOf(sender.channel());
        text(stack, buffers, channel, 4 + Minecraft.getInstance().font.width(channel) * 0.11, 6.75, 2.95, 0.22F, 0xFF6A3A, Shapes3d.GLOW);
    }

    /** What a television writes over the picture for a while, or null. */
    static String label(TelevisionBlockEntity tv) {
        if (tv.ticks - tv.changedAt > 60) return null;
        return (tv.channel() == 0 ? "VIDEO" : "CH " + tv.channel()) + "  VOL " + tv.volume();
    }

    private static void television(TelevisionBlockEntity tv, PoseStack stack, MultiBufferSource buffers, int light) {
        lamp(stack, buffers, 2.0F, 10.85F, 2, 0.5F, true, tv.on() ? 0x6CE86C : 0x801C14, light);
        if (!tv.on()) return;
        TvPictures.quad(stack.last(), buffers, TvPictures.of(tv), 13.75F, 11F, 1.96F, 10F, 7.5F);
        final String label = label(tv);
        if (label != null) text(stack, buffers, label, 13.3, 10.6, 1.75, 0.085F, 0x5CFF5C, Shapes3d.GLOW);
    }

    private static void teletype(TeletypeBlockEntity teletype, float partial, PoseStack stack, MultiBufferSource buffers, int light) {
        final List<String> lines = teletype.lines();
        // The head jumps to where it prints.
        final int column = Math.min(lines.getLast().length(), TeletypeBlockEntity.WIDE);
        final float head = 12.6F - column * 9.2F / TeletypeBlockEntity.WIDE, hit = teletype.printTicks < 2 ? 0.25F : 0;
        Shapes3d.box(stack.last(), white(buffers), head - 0.5F, 5.4F + hit, 6.6F, head + 0.5F, 6.5F + hit, 6.98F, 0x9AA0A8, light);
        // The paper comes up from the roller and leans back.
        stack.pushPose();
        stack.translate(0, 8.9, 9.6);
        stack.mulPose(Axis.XP.rotationDegrees(14));
        final int shown = Math.min(lines.size(), 14);
        final float dot = 9.2F / (TeletypeBlockEntity.WIDE * 6), row = 9 * dot, tall = 0.9F + shown * row;
        Shapes3d.box(stack.last(), white(buffers), 3, -0.6F, 0, 13, tall, 0.06F, PAPER, light);
        for (int i = 0; i < shown; i++) {
            final String line = lines.get(lines.size() - shown + i);
            // Every letter has the same space, as on the real one.
            for (int c = 0; c < line.length(); c++) if (line.charAt(c) != ' ') text(stack, buffers, String.valueOf(line.charAt(c)), 12.6 - c * 6 * dot, tall - 0.35 - i * row, -0.02, dot, 0x2A2A30, light);
        }
        stack.popPose();
    }

    private static void fax(PhotoFaxBlockEntity fax, float partial, PoseStack stack, MultiBufferSource buffers, int light) {
        if (!fax.photo().isEmpty()) sheet(stack, buffers, fax.photo(), 13.4F, 4.66F, 12, -10.8F, 0, 0, 0, 0, -8.1F, light);
        final float bar = Mth.lerp(partial, fax.lastBar, fax.bar);
        if (fax.done() > 0) {
            final float z = 11.8F - bar * 7.8F;
            Shapes3d.box(stack.last(), white(buffers), 2.4F, 4.68F, z - 0.2F, 13.6F, 4.9F, z + 0.2F, 0xE8FFF4, Shapes3d.GLOW);
        }
        // A photo that comes in slides out of the slit in the front.
        if (fax.done() < 0) Shapes3d.box(stack.last(), white(buffers), 4, 2.8F, 2 - bar * 5, 12, 2.86F, 2.1F, PAPER, light);
        else if (!fax.print().isEmpty()) sheet(stack, buffers, fax.print(), 12, 2.86F, 2.1F, -8, 0, 0, 0, -0.9F, -5.9F, light);
        lamp(stack, buffers, 13, 4.98F, 2.9F, 0.4F, fax.done() != 0, fax.done() < 0 ? 0xFFB840 : 0x6CE86C, light);
    }

    /** A photo that lies somewhere: its white border, and on it the picture. */
    private static void sheet(PoseStack stack, MultiBufferSource buffers, ItemStack photo, float x, float y, float z, float rx, float ry, float rz, float dx, float dy, float dz, int light) {
        PhotoPictures.quad(stack.last(), buffers, DeskRenderer.WHITE, x, y, z, rx, ry, rz, dx, dy, dz, light);
        final ResourceLocation picture = PhotoPictures.of(photo.get(AtRf.PHOTO));
        if (picture == null) return;
        final float in = 0.05F, size = 1 - in * 2;
        PhotoPictures.quad(stack.last(), buffers, picture, x + (rx + dx) * in, y + (ry + dy) * in + 0.03F, z + (rz + dz) * in, rx * size, ry * size, rz * size, dx * size, dy * size, dz * size, light);
    }

    @Override
    public AABB getRenderBoundingBox(GearBlockEntity gear) {
        final AABB box = CableShape.bounds(gear);
        return gear.gear.antenna ? box.minmax(new AABB(gear.getBlockPos()).inflate(1.5)) : box.minmax(new AABB(gear.getBlockPos()).inflate(0.5));
    }

    @Override
    public int getViewDistance() {
        return 128;
    }
}
