package kompsos.atrf.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import kompsos.atrf.AtRf;
import kompsos.atrf.block.AdapterBlockEntity;
import kompsos.atrf.block.Aerial;
import kompsos.atrf.block.Deck;
import kompsos.atrf.block.AnalyzerBlockEntity;
import kompsos.atrf.block.AntennaBlockEntity;
import kompsos.atrf.block.FloppyDriveBlockEntity;
import kompsos.atrf.block.Gear;
import kompsos.atrf.block.GearBlock;
import kompsos.atrf.block.FeedBlockEntity;
import kompsos.atrf.block.GearBlockEntity;
import kompsos.atrf.block.MicrophoneBlockEntity;
import kompsos.atrf.block.PhotoFaxBlockEntity;
import kompsos.atrf.block.PrinterBlockEntity;
import kompsos.atrf.block.RadioBlockEntity;
import kompsos.atrf.block.Rig;
import kompsos.atrf.block.SdrBlockEntity;
import kompsos.atrf.block.TeletypeBlockEntity;
import kompsos.atrf.block.TelevisionBlockEntity;
import kompsos.atrf.block.TransmitterBlockEntity;
import kompsos.atrf.block.TvSet;
import kompsos.atrf.block.BoomboxBlockEntity;
import kompsos.atrf.block.BroadcasterBlockEntity;
import kompsos.atrf.radio.Broadcast;
import kompsos.atrf.block.VideoCameraBlockEntity;
import kompsos.atrf.vm.Printer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import com.mojang.math.Axis;

/** The parts of radio equipment that move, glow or show something. */
public final class GearRenderer implements BlockEntityRenderer<GearBlockEntity> {
    private static final int PAPER = 0xF1EEE2, METAL = 0xC4C9D0;

    public GearRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(GearBlockEntity gear, float partial, PoseStack stack, MultiBufferSource buffers, int light, int overlay) {
        stack.pushPose();
        if (gear instanceof AntennaBlockEntity antenna) {
            antenna(antenna, partial, stack, buffers, light);
        } else if (gear instanceof VideoCameraBlockEntity camera) {
            head(camera, stack, buffers, light);
        } else {
            DeskRenderer.toModel(stack, gear.getBlockState().getValue(GearBlock.FACING));
            if (gear instanceof RadioBlockEntity radio) {
                if (radio.rig.small()) small(radio, partial, stack, buffers, light);
                else if (radio.canSend()) transceiver(radio, partial, stack, buffers, light);
                else receiver(radio, partial, stack, buffers, light);
            } else if (gear instanceof TeletypeBlockEntity teletype) teletype(teletype, partial, stack, buffers, light);
            else if (gear instanceof PhotoFaxBlockEntity fax) fax(fax, partial, stack, buffers, light);
            else if (gear instanceof TelevisionBlockEntity tv) television(tv, stack, buffers, light);
            else if (gear instanceof TransmitterBlockEntity sender) transmitter(sender, stack, buffers, light);
            else if (gear instanceof BroadcasterBlockEntity sender) broadcaster(sender, stack, buffers, light);
            else if (gear instanceof BoomboxBlockEntity box) boombox(box, stack, buffers, light);
            else if (gear instanceof PrinterBlockEntity printer) printer(printer, partial, stack, buffers, light);
            else if (gear instanceof AnalyzerBlockEntity analyzer) analyzer(analyzer, stack, buffers, light);
            else if (gear instanceof SdrBlockEntity sdr) lamp(stack, buffers, 7.7F, 1.0F, 5, 0.5F, sdr.cable(0) != null, 0x66B8FF, light);
            else if (gear instanceof MicrophoneBlockEntity microphone) lamp(stack, buffers, 7.7F, 0.6F, 5.5F, 0.6F, microphone.on(), microphone.live() ? 0xFF5040 : 0x6CE86C, light);
            else if (gear instanceof FloppyDriveBlockEntity drive) {
                lamp(stack, buffers, 5.2F, 0.45F, 3, 0.5F, !drive.disc().isEmpty() && drive.cable(0) != null, 0x6CE86C, light);
                if (!drive.disc().isEmpty()) DeskRenderer.item(drive.disc(), 8, 1.05F, 4.5F, stack, buffers, light);
            }
            else if (gear instanceof FeedBlockEntity feed) feed(feed, partial, stack, buffers, light);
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
        final String digits = String.format(Locale.ROOT, "%d.%03d", radio.khz() / 1000, radio.khz() % 1000);
        final boolean fine = radio.mode().fine();
        final String shown = fine ? digits + String.format(Locale.ROOT, ".%02d", radio.hz() / 10) : digits;
        final float size = fine ? 0.09F : 0.13F, wide = Minecraft.getInstance().font.width(shown) * size;
        text(stack, buffers, shown, 16 - 11.4 + wide, 5.95, 3.17, size, 0x7FF6FF, Shapes3d.GLOW);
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

    /** The front that all small radios share. */
    private static void small(RadioBlockEntity radio, float partial, PoseStack stack, MultiBufferSource buffers, int light) {
        final int color = radio.rig == Rig.MIDLANTERN ? 0xFF7A30 : radio.rig == Rig.ICOAL ? 0xFFB84A : 0x9CF07A;
        mark(stack, buffers, 16 - RadioBlockEntity.SMALL_KNOB_X, 2.1, 3.32, 0.6, radio.khz(), radio.rig == Rig.MIDLANTERN ? 0.035 : 0.35, 0xD8DADF, light);
        if (!radio.on()) return;
        final String digits = String.format(Locale.ROOT, "%d.%03d", radio.khz() / 1000, radio.khz() % 1000);
        text(stack, buffers, digits, 16 - 3.9, 3.35, 3.95, 0.12F, color, Shapes3d.GLOW);
        text(stack, buffers, radio.sending() ? "TX" : radio.mode().name(), 16 - 8.0, 2.2, 3.95, 0.06F, radio.sending() ? 0xFF5040 : color, Shapes3d.GLOW);
        final int bars = Math.round(Mth.lerp(partial, radio.lastNeedle, radio.needle) / 60 * 9);
        for (int i = 0; i < bars; i++) Shapes3d.box(stack.last(), white(buffers), 16 - 4.2F - i * 0.4F, 1.9F, 3.92F, 16 - 3.9F - i * 0.4F, 2.2F, 3.97F, i > 6 ? 0xFF6040 : color, Shapes3d.GLOW);
        lamp(stack, buffers, 10.05F, 0.9F, 3.98F, 0.35F, true, radio.sending() ? 0xFF5040 : 0x6CE86C, light);
    }

    private static void feed(FeedBlockEntity feed, float partial, PoseStack stack, MultiBufferSource buffers, int light) {
        if (feed.gear == Gear.AMETHYTRON_SWITCH) {
            for (int i = 0; i < 3; i++) lamp(stack, buffers, 16 - 6F - i * 2, 2.2F, 6, 0.5F, i == feed.choice(), feed.busy() ? 0xFF5040 : 0x6CE86C, light);
            return;
        }
        final boolean big = feed.gear == Gear.AMETHYTRON_AMPLIFIER;
        lamp(stack, buffers, big ? 2.4F : 4, big ? 1.4F : 0.9F, big ? 3 : 4, 0.6F, feed.on(), feed.warm() ? 0xFF7A2A : 0x8A3E16, light);
        // The needle of the meter
        stack.pushPose();
        stack.translate(big ? 11.5 : 10.5, big ? 3.5 : 1.75, big ? 2.94 : 3.94);
        stack.mulPose(Axis.ZP.rotationDegrees(48 - 96 * Mth.lerp(partial, feed.lastNeedle, feed.needle)));
        Shapes3d.box(stack.last(), white(buffers), -0.07F, 0, -0.03F, 0.07F, big ? 1.9F : 1.3F, 0, 0xC03A28, feed.on() ? Shapes3d.GLOW : light);
        stack.popPose();
        if (big && feed.on()) for (int i = 0; i < 2; i++) // The tubes behind their window
            Shapes3d.box(stack.last(), white(buffers), 4.6F - i * 2, 3.4F, 2.92F, 5.4F - i * 2, 5.2F, 2.98F, !feed.warm() ? 0x7A2A10 : feed.busy() ? 0xFFB060 : 0xE07A30, Shapes3d.GLOW);
    }

    /** What sits on the mast of an antenna, as models with their front to the south. The first one and those that slide have none. */
    static final Map<Gear, ModelResourceLocation> HEADS = Arrays.stream(Gear.values()).filter(g -> g.antenna && g.aerial != Aerial.WHIP && !g.aerial.slides())
            .collect(Collectors.toMap(Function.identity(), g -> ModelResourceLocation.standalone(AtRf.id("block/" + g.id() + "_head"))));

    /** The studio camera without its tripod, and the end of its lens. Their front is at the north. */
    static final List<ModelResourceLocation> CAMERA = Stream.of("head", "lens").map(part -> ModelResourceLocation.standalone(AtRf.id("block/stony_studiocam_" + part))).toList();

    private static void antenna(AntennaBlockEntity antenna, float partial, PoseStack stack, MultiBufferSource buffers, int light) {
        final Aerial aerial = antenna.gear.aerial;
        if (aerial == Aerial.WHIP) return;
        stack.scale(1 / 16F, 1 / 16F, 1 / 16F);
        stack.translate(8, 0, 8);
        if (antenna.getBlockState().getValue(GearBlock.WALL)) {
            final var out = antenna.getBlockState().getValue(GearBlock.FACING).getNormal();
            stack.translate(out.getX() * (8 - aerial.wallZ), 0, out.getZ() * (8 - aerial.wallZ));
        }
        stack.mulPose(Axis.YP.rotationDegrees(-antenna.turn() * 360F / AntennaBlockEntity.TURNS));
        if (!aerial.slides()) {
            stack.translate(-8, 0, -8);
            DeskRenderer.model(HEADS.get(antenna.gear), stack, buffers, light);
            return;
        }
        final float out = (antenna.shown < 0 ? antenna.length() : Mth.lerp(partial, antenna.lastShown, antenna.shown)) / (aerial.lengths() - 1);
        if (aerial == Aerial.TELESCOPE) {
            stack.translate(0, antenna.getBlockState().getValue(GearBlock.WALL) ? 11 : 6.5, 0);
            rod(stack, buffers, 9, 7 + out * 34, light);
        } else for (int side = -1; side <= 1; side += 2) {
            stack.pushPose();
            stack.translate(side * 1.2, antenna.getBlockState().getValue(GearBlock.WALL) ? 11.2 : 3.4, 0);
            stack.mulPose(Axis.ZP.rotationDegrees(-side * (28 + out * 12)));
            rod(stack, buffers, 7, 1 + out * 17, light);
            stack.popPose();
        }
    }

    /** Four tubes inside each other. */
    private static void rod(PoseStack stack, MultiBufferSource buffers, float first, float more, int light) {
        final VertexConsumer out = white(buffers);
        float y = 0;
        for (int i = 0; i < 4; i++) {
            final float r = 0.5F - i * 0.1F, to = y + (i == 0 ? first : more / 3);
            Shapes3d.box(stack.last(), out, -r, y - (i == 0 ? 0 : 0.3F), -r, r, to, r, i % 2 == 0 ? METAL : 0xAEB4BD, light);
            if (i < 3) Shapes3d.box(stack.last(), out, -r - 0.08F, to - 0.35F, -r - 0.08F, r + 0.08F, to, r + 0.08F, 0x8E949D, light);
            y = to;
        }
        Shapes3d.box(stack.last(), out, -0.45F, y, -0.45F, 0.45F, y + 0.9F, 0.45F, 0xD63C2E, light);
    }

    /** The studio camera on its tripod, that turns to where somebody aimed it. */
    private static void head(VideoCameraBlockEntity camera, PoseStack stack, MultiBufferSource buffers, int light) {
        stack.scale(1 / 16F, 1 / 16F, 1 / 16F);
        stack.translate(8, VideoCameraBlockEntity.HIGH * 16, 8);
        stack.mulPose(Axis.YP.rotationDegrees(-camera.yaw()));
        stack.mulPose(Axis.XP.rotationDegrees(camera.pitch()));
        stack.mulPose(Axis.YP.rotationDegrees(180));
        stack.translate(-8, -12.5, -5);
        DeskRenderer.model(CAMERA.get(0), stack, buffers, light);
        Shapes3d.box(stack.last(), white(buffers), 8.5F, 14.7F, 3.6F, 9.5F, 15.2F, 4.6F, camera.live() ? 0xFF3828 : 0x6A1C18, camera.live() ? Shapes3d.GLOW : light);
        stack.translate(0, 0, camera.zoom() * -0.7F); // A longer lens looks closer.
        DeskRenderer.model(CAMERA.get(1), stack, buffers, light);
    }

    private static void transmitter(TransmitterBlockEntity sender, PoseStack stack, MultiBufferSource buffers, int light) {
        lamp(stack, buffers, 13.1F, 6.4F, 3, 0.6F, sender.on(), 0x6CE86C, light);
        lamp(stack, buffers, 11.7F, 6.4F, 3, 0.6F, sender.sending(), 0xFF5040, light);
        // Two needles: what goes out and what comes back.
        final double[] turns = {sender.sending() ? sender.watts() == 100 ? 0.62 : -0.2 : -0.9, sender.sending() ? -0.7 : -0.9};
        for (int i = 0; i < 2; i++) {
            stack.pushPose();
            stack.translate(12 - i * 3.5, 2.1, 2.95);
            stack.mulPose(Axis.ZP.rotation((float) -turns[i]));
            Shapes3d.box(stack.last(), white(buffers), -0.05F, 0, -0.03F, 0.05F, 1.7F, 0, 0x202024, light);
            stack.popPose();
        }
        if (!sender.on()) return;
        final String channel = String.valueOf(sender.channel());
        text(stack, buffers, channel, 4 + Minecraft.getInstance().font.width(channel) * 0.11, 6.75, 2.95, 0.22F, 0xFF6A3A, Shapes3d.GLOW);
    }

    private static void broadcaster(BroadcasterBlockEntity sender, PoseStack stack, MultiBufferSource buffers, int light) {
        lamp(stack, buffers, 12.55F, 4.0F, 3, 0.6F, sender.on(), 0x6CE86C, light);
        lamp(stack, buffers, 13.75F, 4.0F, 3, 0.6F, sender.sending(), 0xFF5040, light);
        for (int i = 0; i < BroadcasterBlockEntity.LAMPS; i++) lamp(stack, buffers, 10.0F - i * 0.62F, 1.6F, 3, 0.45F, sender.sending() && i < sender.loud(), i < 5 ? 0x6CE86C : i < 7 ? 0xFFB840 : 0xFF5040, light);
        mark(stack, buffers, 16 - 12.7, 3, 2.22, 0.75, sender.khz(), 0.002, 0xE8EAF0, light);
        if (!sender.on()) return;
        final String digits = Broadcast.name(sender.khz());
        text(stack, buffers, digits, 8 + Minecraft.getInstance().font.width(digits) * 0.075, 4.55, 2.95, 0.15F, 0x6CF0E0, Shapes3d.GLOW);
    }

    private static void boombox(BoomboxBlockEntity box, PoseStack stack, MultiBufferSource buffers, int light) {
        lamp(stack, buffers, 13.9F, 5.4F, 5.5F, 0.4F, box.on(), 0xFF5040, light);
        final float hand = 10.9F - (float) box.dial() * 4.6F;
        Shapes3d.box(stack.last(), white(buffers), hand - 0.1F, 5.95F, 5.36F, hand + 0.1F, 7.35F, 5.42F, box.on() ? 0xFF6A3A : 0x9C3322, box.on() ? Shapes3d.GLOW : light);
        text(stack, buffers, box.fm() ? "FM" : "AM", 16 - 3.1, 7.1, 5.25, 0.1F, 0xE8EAF0, box.on() ? Shapes3d.GLOW : light);
        mark(stack, buffers, 16 - 13.3, 6.65, 4.74, 0.45, box.khz(), box.fm() ? 0.002 : 0.04, 0x303238, light);
    }

    /** What a television writes over the picture for a while, or null. */
    static String label(TelevisionBlockEntity tv) {
        if (tv.set.portable() || tv.ticks - tv.changedAt > 60) return null;
        return (tv.channel() == 0 ? "VIDEO" : "CH " + tv.channel()) + "  VOL " + tv.volume();
    }

    /** The same for its video recorder. */
    static String deckLabel(TelevisionBlockEntity tv) {
        final String label = tv.deckLabel;
        return label.isEmpty() || (label.startsWith("STOP") || label.startsWith("PLAY")) && tv.ticks - tv.deckAt > 80 ? null : label;
    }

    /** The color of what it writes. */
    static int ink(TelevisionBlockEntity tv) {
        return tv.set == TvSet.TRINIBRICK ? 0x5CFF5C : 0xF4F4F4;
    }

    private static void television(TelevisionBlockEntity tv, PoseStack stack, MultiBufferSource buffers, int light) {
        final TvSet set = tv.set;
        switch (set) {
            case TRINIBRICK -> lamp(stack, buffers, 2.0F, 10.85F, 2, 0.5F, true, tv.on() ? 0x6CE86C : 0x801C14, light);
            case VEGAROCK -> lamp(stack, buffers, 7.75F, 1.1F, 1.5F, 0.5F, true, tv.on() ? 0x6CE86C : 0x801C14, light);
            case DAEWOOD -> {
                lamp(stack, buffers, 12.0F, 1.2F, 2, 0.5F, true, tv.on() ? 0x6CE86C : 0x801C14, light);
                lamp(stack, buffers, 4.4F, 3.2F, 2, 0.5F, tv.deck().mode() == Deck.Mode.REC, 0xFF3828, light);
                lamp(stack, buffers, 3.5F, 3.2F, 2, 0.5F, !tv.deck().tape().isEmpty(), 0xFFB840, light);
            }
            case PORTAVISION -> { // The hand is on the scale of the band.
                final int row = tv.channel() < 7 ? 0 : tv.channel() < 14 ? 1 : 2;
                final float hand = 9.65F - (float) tv.dial() * 3.05F, y = 1.72F - row * 0.5F;
                Shapes3d.box(stack.last(), white(buffers), hand - 0.09F, y - 0.05F, 4.9F, hand + 0.09F, y + 0.4F, 4.97F, tv.on() ? 0xFF6A3A : 0xB03A24, tv.on() ? Shapes3d.GLOW : light);
                Shapes3d.box(stack.last(), white(buffers), 5.45F - row * 0.55F, 0.95F, 4.7F, 5.75F - row * 0.55F, 1.45F, 5, 0xC4C9D0, light);
                mark(stack, buffers, 4.85, 5.8, 4.6, 0.55, tv.volume(), 1.1, 0xE8EAF0, light);
                mark(stack, buffers, 11.25, 1.4, 4.6, 0.55, tv.channel(), 0.4, 0xE8EAF0, light);
            }
            case MULESTANG -> {
                final float hand = 6.2F - (float) tv.dial() * 3.5F;
                Shapes3d.box(stack.last(), white(buffers), hand - 0.09F, 4.95F, 4.88F, hand + 0.09F, 6.65F, 4.95F, tv.on() ? 0xFF6A3A : 0xB03A24, tv.on() ? Shapes3d.GLOW : light);
                final float slide = 6.2F - tv.volume() * 0.28F, band = (tv.band() == TelevisionBlockEntity.Band.TV ? tv.channel() < 14 ? 0 : 1 : tv.band() == TelevisionBlockEntity.Band.FM ? 2 : 3) * 0.42F;
                Shapes3d.box(stack.last(), white(buffers), slide - 0.2F, 3.0F, 4.55F, slide + 0.2F, 3.7F, 5, 0xD4D8DE, light);
                Shapes3d.box(stack.last(), white(buffers), 3.75F - band, 3.0F, 4.55F, 4.1F - band, 3.7F, 5, 0xD4D8DE, light);
            }
        }
        if (!tv.shows()) return;
        TvPictures.quad(stack.last(), buffers, TvPictures.of(tv), set.left, set.top, set.front, set.wide, set.high);
        final String label = label(tv), deck = deckLabel(tv);
        final double x = set.left - 0.045 * set.wide, y = set.top - 0.4, z = set.front - 0.21;
        final float dot = set.wide * 0.0085F;
        if (label != null) text(stack, buffers, label, x, y, z, dot, ink(tv), Shapes3d.GLOW);
        if (deck != null) text(stack, buffers, deck, x, y - 11 * dot, z, dot, ink(tv), Shapes3d.GLOW);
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

    /** The paper comes up out of the case, and what is on it with it. */
    private static void printer(PrinterBlockEntity printer, float partial, PoseStack stack, MultiBufferSource buffers, int light) {
        final boolean cable = printer.cable(0) != null;
        lamp(stack, buffers, 4.1F, 4.35F, 3, 0.5F, cable, 0x6CE86C, light);
        lamp(stack, buffers, 3.1F, 4.35F, 3, 0.5F, printer.paper() == 0, 0xFF5040, light);
        final float head = 11.6F - printer.head(partial) * 8.4F;
        Shapes3d.box(stack.last(), white(buffers), head, 6.6F, 6, head + 1.2F, 7.25F, 7.3F, 0x9AA0A8, light);
        Shapes3d.box(stack.last(), white(buffers), head + 0.2F, 7.25F, 6.2F, head + 1, 7.35F, 7.1F, 0x2A2B30, light);
        final int done = printer.pages();
        if (done > 0) upright(printer.last(), 6.95F, 8.6F, Math.min(done, 24) * 0.04F, stack, buffers, light);
        if (!printer.page().isEmpty()) upright(printer.page(), 0.1F + printer.progress(partial) * 6.85F, 8.2F, 0.03F, stack, buffers, light);
        if (printer.paper() > 0) Shapes3d.box(stack.last(), white(buffers), 3.6F, 5.7F, 9.8F, 12.4F, 8.4F, 9.85F + printer.paper() * 0.022F, 0xE4E1D4, light); // The paper that waits
    }

    /** A page that stands in the slot, with its lower end at a height. */
    private static void upright(ItemStack page, float y, float z, float thick, PoseStack stack, MultiBufferSource buffers, int light) {
        final float high = 6.8F;
        final String text = page.get(AtRf.PAGE);
        if (text == null) {
            Shapes3d.box(stack.last(), white(buffers), 3.6F, y, z, 12.4F, y + high, z + thick, PAPER, light);
            final ResourceLocation picture = PhotoPictures.of(page.get(AtRf.PHOTO));
            if (picture != null) PhotoPictures.quad(stack.last(), buffers, picture, 12, y + high - 0.4F, z - 0.02F, -8, 0, 0, 0, -6, 0, light);
            return;
        }
        Shapes3d.box(stack.last(), white(buffers), 3.6F, y, z, 12.4F, y + high, z + thick, PAPER, light);
        // From this far away, words are only dark bars.
        final float cell = 8F / Printer.COLUMNS, row = 6.2F / Printer.LINES;
        int line = 0;
        for (String words : (Iterable<String>) text.lines().limit(Printer.LINES)::iterator) {
            final float at = y + high - 0.3F - line++ * row;
            if (at < 7) continue; // Still inside the case
            for (int from = 0, n = Math.min(words.length(), Printer.COLUMNS); from < n; from++) {
                if (words.charAt(from) == ' ') continue;
                int to = from + 1;
                while (to < n && (words.charAt(to) != ' ' || to + 1 < n && words.charAt(to + 1) != ' ' && (to - from) % 13 != 0)) to++;
                Shapes3d.box(stack.last(), white(buffers), 12 - to * cell, at - row * 0.55F, z - 0.02F, 12 - from * cell, at, z, 0x55555E, light);
                from = to;
            }
        }
    }

    private static void analyzer(AnalyzerBlockEntity analyzer, PoseStack stack, MultiBufferSource buffers, int light) {
        mark(stack, buffers, 16 - 12.5, 6.6, 1.5, 0.7, analyzer.khz() / Math.max(1, analyzer.span() / 10), 0.35, 0x3A3A34, light);
        lamp(stack, buffers, 16 - 13.9F, 1.6F, 2, 0.5F, analyzer.on(), 0x6CE86C, light);
        if (!analyzer.on()) return;
        final PoseStack.Pose pose = stack.last();
        final float left = 14, wide = 8, floor = 2.5F, high = 5.5F;
        for (int i = 0; i <= 4; i++) {
            Shapes3d.box(pose, white(buffers), left - wide, floor + i * high / 4, 1.98F, left, floor + 0.04F + i * high / 4, 1.99F, 0x1E4A3C, Shapes3d.GLOW);
            Shapes3d.box(pose, white(buffers), left - i * wide / 4 - 0.02F, floor, 1.98F, left - i * wide / 4 + 0.02F, floor + high, 1.99F, 0x1E4A3C, Shapes3d.GLOW);
        }
        final byte[] levels = analyzer.levels;
        final int columns = 64, each = AnalyzerBlockEntity.STEPS / columns;
        if (levels.length != AnalyzerBlockEntity.STEPS) return;
        float before = -1;
        for (int i = 0; i < columns; i++) {
            int most = 0;
            for (int k = 0; k < each; k++) most = Math.max(most, levels[i * each + k]);
            final float y = floor + most * high / 95, last = before < 0 ? y : before, x = left - i * wide / columns;
            Shapes3d.box(pose, white(buffers), x - wide / columns, Math.min(y, last), 1.95F, x, Math.max(y, last) + 0.09F, 1.97F, 0x7CFF9A, Shapes3d.GLOW);
            before = y;
        }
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
        return gear.gear.antenna ? box.minmax(new AABB(gear.getBlockPos()).inflate(3)) : box.minmax(new AABB(gear.getBlockPos()).inflate(0.5));
    }

    @Override
    public int getViewDistance() {
        return DETAILS;
    }

    /** How far away lamps, needles and cables show. */
    static final int DETAILS = 128;
    /** How far away something shows that would be gone without its renderer. It is part of the world for whoever looks at it. */
    static final int WHOLE = 256;

    /** How far away an antenna is still whole. Its mast is part of the world, and can be seen as far as that. */
    static final int FAR = 512;

    /**
     * An antenna reaches out of its block, and is often high up. So it is drawn even when the part of the world with its block is out
     * of sight, and mods that leave out what is hidden don't leave out its top while the mast can be seen.
     */
    @Override
    public boolean shouldRenderOffScreen(GearBlockEntity gear) {
        return gear.gear.antenna;
    }

    @Override
    public boolean shouldRender(GearBlockEntity gear, Vec3 camera) {
        return Vec3.atCenterOf(gear.getBlockPos()).closerThan(camera, gear.gear.antenna ? FAR : getViewDistance());
    }
}
