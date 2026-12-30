package kompsos.atrf.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import kompsos.atrf.block.HeldLaptop;
import kompsos.atrf.net.HeldActPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Direction;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Draws laptops in the hands of players: the own one in front of the camera, the ones of others in front of them. */
final class HeldView {
    private static final Minecraft GAME = Minecraft.getInstance();
    /** Where the laptop is in front of the camera when it is in use, in blocks, and how far away it still is while its lid moves. */
    private static final float DOWN = -0.264F, AHEAD = 0.281F, FAR = -0.55F, FAR_DOWN = -0.12F, FAR_PITCH = 22;
    /** From the camera to the picture, and half the width of the picture. */
    private static final float TO_PICTURE = 0.583F, HALF_PICTURE = 0.35F;
    private static final float SIZE = 0.75F;

    /** The angle of view that the hands are drawn with. */
    private static double fov = 70;

    private HeldView() {}

    static void register(IEventBus bus) {
        HeldLaptop.onOpen = laptop -> {
            if (laptop.carrier() == GAME.player && GAME.screen == null) GAME.setScreen(new HeldScreen(laptop));
        };
        bus.addListener((ClientTickEvent.Post event) -> {
            HeldLaptop.tickShown(GAME.level, GAME.player);
            final HeldLaptop own = GAME.player == null ? null : HeldLaptop.shownBy(GAME.player);
            // However the player got away from it, it is shut then.
            if (own != null && own.open() && own.screenTicks % 5 == 1 && !(GAME.screen instanceof KeyboardScreen screen && screen.computer == own)) {
                PacketDistributor.sendToServer(new HeldActPayload(own.getBlockPos(), HeldLaptop.SHUT, 0));
            }
        });
        bus.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> HeldLaptop.SHOWN.clear());
        bus.addListener(EventPriority.LOWEST, (ViewportEvent.ComputeFov event) -> {
            if (!event.usedConfiguredFov()) fov = event.getFOV();
        });
        bus.addListener(EventPriority.HIGHEST, (RenderHandEvent event) -> {
            final HeldLaptop own = GAME.player == null ? null : HeldLaptop.shownBy(GAME.player);
            if (own == null) return;
            event.setCanceled(true);
            if (event.getHand() != InteractionHand.MAIN_HAND || GAME.screen instanceof ComputerScreen) return;
            final PoseStack stack = event.getPoseStack();
            stack.pushPose();
            place(own, event.getPartialTick(), stack);
            Hands.inView = true;
            try {
                draw(own, event.getPartialTick(), stack, event.getMultiBufferSource(), event.getPackedLight());
            } finally {
                Hands.inView = false;
            }
            stack.popPose();
        });
        bus.addListener((RenderPlayerEvent.Post event) -> {
            final HeldLaptop laptop = HeldLaptop.shownBy(event.getEntity());
            if (laptop == null || event.getEntity().isInvisible()) return;
            final float partial = event.getPartialTick(), up = smooth(laptop.raised(partial));
            final PoseStack stack = event.getPoseStack();
            stack.pushPose();
            stack.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(partial, event.getEntity().yBodyRotO, event.getEntity().yBodyRot)));
            stack.translate(0, Mth.lerp(up, 0.5, 0.92) - (event.getEntity().isCrouching() ? 0.2 : 0), Mth.lerp(up, 0.1, 0.3));
            stack.mulPose(Axis.XP.rotationDegrees(-12));
            stack.scale(SIZE, SIZE, SIZE);
            stack.translate(-0.5, 0, -2 / 16F);
            draw(laptop, partial, stack, event.getMultiBufferSource(), event.getPackedLight());
            stack.popPose();
        });
    }

    private static float smooth(float t) {
        t = Mth.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static void draw(HeldLaptop laptop, float partial, PoseStack stack, net.minecraft.client.renderer.MultiBufferSource buffers, int light) {
        GAME.getBlockEntityRenderDispatcher().getRenderer(laptop).render(laptop, partial, stack, buffers, light, OverlayTexture.NO_OVERLAY);
    }

    /** From the space of the camera, which looks along -z, to the block space of the laptop. */
    private static void place(HeldLaptop laptop, float partial, PoseStack stack) {
        final float t = laptop.screenTicks + partial, up = smooth(laptop.raised(partial));
        final float near = laptop.open() ? smooth((t - 6) / 10) : 1 - smooth(t / 6); // Nobody wants the lid in the face.
        final float aspect = (float) GAME.getWindow().getWidth() / GAME.getWindow().getHeight();
        final float narrow = Math.max(0, HALF_PICTURE / (0.7F * 0.8F * aspect) - TO_PICTURE);
        stack.translate(0, DOWN + FAR_DOWN * (1 - near) - 0.7F * (1 - up), AHEAD + FAR * (1 - near) - narrow);
        stack.mulPose(Axis.XP.rotationDegrees(FAR_PITCH * (1 - near)));
        stack.mulPose(Axis.YP.rotationDegrees(180));
        stack.translate(-0.5, 0, 0);
    }

    /** The line of sight through a point of the window, in model units of the laptop: where it starts and where it goes. */
    static Vec3[] ray(HeldLaptop laptop, double x, double y) {
        final PoseStack stack = new PoseStack();
        place(laptop, 1, stack);
        DeskRenderer.toModel(stack, Direction.NORTH);
        final Matrix4f back = new Matrix4f(stack.last().pose()).invert();
        final double w = GAME.getWindow().getWidth(), h = GAME.getWindow().getHeight(), tan = Math.tan(Math.toRadians(fov) / 2);
        final Vector3f way = back.transformDirection(new Vector3f((float) ((x / w * 2 - 1) * tan * w / h), (float) ((1 - y / h * 2) * tan), -1));
        return new Vec3[]{new Vec3(back.transformPosition(new Vector3f())), new Vec3(way)};
    }

    /** Where a line meets a flat surface, or null. */
    static Vec3 meet(Vec3[] ray, Vec3 at, Vec3 way) {
        final double toward = ray[1].dot(way), far = at.subtract(ray[0]).dot(way) / toward;
        return Math.abs(toward) < 1e-6 || far < 0 ? null : ray[0].add(ray[1].scale(far));
    }
}
