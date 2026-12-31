package kompsos.atrf.client;

import kompsos.atrf.block.Spot;
import com.mojang.blaze3d.vertex.PoseStack;
import kompsos.atrf.AtRf;
import kompsos.atrf.block.ComputerBlockEntity;
import kompsos.atrf.block.DeskBlock;
import kompsos.atrf.block.Keyboard;
import kompsos.atrf.block.LaptopBlock;
import kompsos.atrf.block.LaptopBlockEntity;
import kompsos.atrf.block.PartItem;
import net.minecraft.Util;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;

/**
 * The hands of players who work on a computer. The renderers say where a hand holds on to something that moves. In first
 * person an arm is drawn from there to the shoulder. Seen from outside, the player bends over and the own arms point there.
 */
public final class Hands {
    private static final Minecraft GAME = Minecraft.getInstance();
    /** Work that no renderer has mentioned for this long is over, in milliseconds. */
    private static final long FORGET = 120;
    private static final double REACH = 7, NEAREST = 1, LEAN = 0.4;
    /** Size of the arms in first person, where whole ones would hide the work. */
    private static final float ARM = 0.62F;

    /** What a player does with each hand: where it is, and from 0 to 1 how far it has got there. */
    private static final class Work {
        final Vec3[] at = new Vec3[2];
        final float[] reach = new float[2];
        final long[] seen = new long[2];
        /** How far a typing hand is lifted off its keys, from 0 to 1. Seen from outside this is drawn larger than it is. */
        final float[] lifted = new float[2];
        /** The hand that does the work. It stays the same until the work is over. */
        HumanoidArm main;
        /** Whether the other hand took the second of its two places. It doesn't change its mind while it holds on. */
        boolean second;
        /** It carries something and stands upright. */
        boolean standing;

        float reach(int side) {
            return at[side] == null || Util.getMillis() - seen[side] > FORGET ? 0 : reach[side];
        }
    }

    private static final Map<Integer, Work> WORK = new HashMap<>();
    /** How far the camera leans in, in blocks, and how far the usual hands are lowered, from 0 to 1. */
    private static double lean, leanBefore;
    private static float lowered, loweredBefore;

    /** What is drawn now is in front of the camera, in its own space, and not in the world. */
    static boolean inView;

    private Hands() {}

    static void register(IEventBus bus) {
        bus.addListener((ClientTickEvent.Post event) -> tick());
        bus.addListener((RenderHandEvent event) -> {
            if (busy(GAME.player)) event.setCanceled(true);
            else if (event.getHand() == InteractionHand.MAIN_HAND) event.getPoseStack().translate(0, -Mth.lerp(event.getPartialTick(), loweredBefore, lowered) * 0.7F, 0);
        });
    }

    public static boolean busy(Entity player) {
        final Work work = player == null ? null : WORK.get(player.getId());
        return work != null && (work.reach(0) > 0 || work.reach(1) > 0);
    }

    private static void tick() {
        leanBefore = lean;
        loweredBefore = lowered;
        if (GAME.player == null) {
            WORK.clear();
            lean = 0;
            return;
        }
        WORK.values().removeIf(work -> work.reach(0) == 0 && work.reach(1) == 0 && Util.getMillis() - Math.max(work.seen[0], work.seen[1]) > 1000);
        final boolean busy = busy(GAME.player);
        lowered = busy ? 1 : Math.max(0, lowered - 0.2F);
        double wanted = 0;
        if (GAME.screen == null && GAME.options.bobView().get() && GAME.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                && Spot.at(GAME.level, Spot.aim(GAME.level, hit).getBlockPos()) instanceof ComputerBlockEntity computer && (busy || worksOn(computer))) {
            final double distance = hit.getLocation().distanceTo(GAME.player.getEyePosition());
            wanted = Math.max(0, Math.min(distance * LEAN, distance - NEAREST));
        }
        lean += (wanted - lean) * 0.3;
        if (lean < 0.002) lean = 0;
    }

    /** Whether it looks like the player is about to do something inside this computer. */
    private static boolean worksOn(ComputerBlockEntity computer) {
        if (computer.lidOpen()) return true;
        final ItemStack held = GAME.player.getMainHandItem();
        if (computer.getBlockState().getBlock() instanceof LaptopBlock) return computer.getBlockState().getValue(LaptopBlock.FLIPPED);
        return !computer.getBlockState().getValue(DeskBlock.ON) && (held.is(AtRf.SCREWDRIVER) || PartItem.of(held) != null);
    }

    /** How the camera moves for a player who leans in, or null. It stays on the line of sight, so that the crosshair still points at the same spot. */
    public static Vec3 lean(Vec3 eye, Entity player, float partial) {
        final double by = Mth.lerp(partial, leanBefore, lean);
        if (by <= 0) return null;
        final Vec3 way = player.getViewVector(partial);
        final HitResult wall = player.level().clip(new ClipContext(eye, eye.add(way.scale(by + 0.4)), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player));
        final double free = wall.getType() == HitResult.Type.MISS ? by : Math.min(by, wall.getLocation().distanceTo(eye) - 0.4);
        return free <= 0 ? null : way.scale(free);
    }

    // ---------------------------------------------------------------- holding on

    private static float smooth(float t) {
        t = Mth.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    /** From 0 to 1 and back: a hand that arrives in the first ticks and leaves in the last. */
    static float visit(float time, float in, float until, float out) {
        return smooth(Math.min(time / in, (until + out - time) / out));
    }

    /** A hand that lifts a lid and lets it fall open, or shuts it all the way. */
    static float lid(float time, int ticks, boolean opens) {
        return visit(time, 3, ticks * (opens ? 0.5F : 0.75F), 4);
    }

    private static AbstractClientPlayer worker(ComputerBlockEntity computer) {
        return computer.getLevel() != null && computer.getLevel().getEntity(computer.worker) instanceof AbstractClientPlayer player && !player.isSpectator() && !player.isInvisible()
                && player.distanceToSqr(computer.getBlockPos().getCenter()) < REACH * REACH ? player : null;
    }

    /** The hand that is on the side of a point, so that its arm doesn't cross the view. In the middle it is the main hand. */
    private static HumanoidArm nearest(AbstractClientPlayer player, PoseStack stack, Vec3 at) {
        final Work work = WORK.computeIfAbsent(player.getId(), id -> new Work());
        if (work.main != null && (work.reach(0) > 0 || work.reach(1) > 0)) return work.main;
        final Camera camera = GAME.gameRenderer.getMainCamera();
        final Vec3 way = camera.getPosition().add(new Vec3(stack.last().pose().transformPosition(at.toVector3f()))).subtract(player.getEyePosition());
        final double right = way.dot(Vec3.directionFromRotation(0, player.getYRot() + 90));
        return work.main = Math.abs(right) < 0.06 ? player.getMainArm() : right > 0 ? HumanoidArm.RIGHT : HumanoidArm.LEFT;
    }

    /** One hand of the player who works on a computer holds on to a point. See {@link #hold(AbstractClientPlayer, HumanoidArm, PoseStack, Vec3, Vec3, float, float, float, MultiBufferSource, int)}. */
    static Vector3f one(ComputerBlockEntity computer, PoseStack stack, Vec3 at, Vec3 away, float inside, float reach, float roll, MultiBufferSource buffers, int light) {
        final AbstractClientPlayer player = reach <= 0 ? null : worker(computer);
        return player == null ? new Vector3f() : hold(player, nearest(player, stack, at), stack, at, away, inside, reach, roll, buffers, light);
    }

    /** The other hand steadies something that doesn't move, at the point that is closer to its side. When one is above the other, as on a tower, it takes the upper one. */
    static void other(ComputerBlockEntity computer, PoseStack stack, Vec3 a, Vec3 b, Vec3 away, float reach, MultiBufferSource buffers, int light) {
        final AbstractClientPlayer player = reach <= 0 ? null : worker(computer);
        if (player == null) return;
        final HumanoidArm side = nearest(player, stack, a).getOpposite(); // The other one is at work already.
        final Work work = WORK.get(player.getId());
        if (work.reach(side == HumanoidArm.RIGHT ? 1 : 0) <= 0) {
            final Vector3f across = stack.last().pose().transformDirection(b.subtract(a).toVector3f()).normalize();
            work.second = Math.abs(across.y) > 0.7F ? across.y > 0 : right(player, stack, a, b) == (side == HumanoidArm.RIGHT);
        }
        hold(player, side, stack, work.second ? b : a, away, 0, reach, 0, buffers, light);
    }

    /** Whether the second point is further to the right for this player. */
    private static boolean right(AbstractClientPlayer player, PoseStack stack, Vec3 a, Vec3 b) {
        return stack.last().pose().transformDirection(b.subtract(a).toVector3f()).dot(Vec3.directionFromRotation(0, player.getYRot() + 90).toVector3f()) > 0;
    }

    /** Both hands hold on to something large. The right one takes the end that is further to the right. */
    static Vector3f both(ComputerBlockEntity computer, PoseStack stack, Vec3 a, Vec3 b, Vec3 away, float inside, float reach, MultiBufferSource buffers, int light) {
        final AbstractClientPlayer player = reach <= 0 ? null : worker(computer);
        if (player == null) return new Vector3f();
        final Vector3f across = stack.last().pose().transformDirection(b.subtract(a).toVector3f()).normalize();
        if (Math.abs(across.dot(Vec3.directionFromRotation(0, player.getYRot() + 90).toVector3f())) < 0.5F) { // One end is behind the other, so a second arm would only be in the way.
            return hold(player, nearest(player, stack, a.add(b).scale(0.5)), stack, a.add(b).scale(0.5), away, inside, reach, 0, buffers, light);
        }
        final boolean swapped = !right(player, stack, a, b);
        final Vector3f from = hold(player, HumanoidArm.LEFT, stack, swapped ? b : a, away, inside, reach, 0, buffers, light);
        return from.add(hold(player, HumanoidArm.RIGHT, stack, swapped ? a : b, away, inside, reach, 0, buffers, light)).mul(0.5F);
    }

    /**
     * Hands on a keyboard and a mouse, for everyone who looks on.
     *
     * @param left,right,near,far where the keys are
     */
    static void typing(ComputerBlockEntity computer, PoseStack stack, float left, float right, float near, float far, float top, float partial, MultiBufferSource buffers, int light) {
        final float reach = visiting(computer.typeFor, computer.typeTicks, partial);
        final AbstractClientPlayer player = reach <= 0 ? null : seated(computer);
        if (player == null) return;
        for (int hand = 0; hand < 2; hand++) {
            if (hand == Keyboard.RIGHT && computer.mouseTicks < computer.typeTicks) continue; // It is on the mouse.
            final float press = visit(computer.keyTicks[hand] + partial, 1.5F, 1.5F, 2.5F);
            final float[] key = Keyboard.place(computer.keys[hand]);
            final float x = Mth.lerp(press, hand == Keyboard.LEFT ? 0.27F : 0.73F, key[0]), z = Mth.lerp(press, 0.5F, key[1]);
            hold(player, hand == Keyboard.LEFT ? HumanoidArm.LEFT : HumanoidArm.RIGHT, stack, new Vec3(Mth.lerp(x, left, right), top + 0.7F * (1 - press), Mth.lerp(z, near, far)),
                    new Vec3(0, 1, 0), 0, reach, 0, buffers, light);
            WORK.get(player.getId()).lifted[hand] = 1 - press;
        }
    }

    static void mouse(ComputerBlockEntity computer, PoseStack stack, Vec3 at, float partial, MultiBufferSource buffers, int light) {
        final float reach = visiting(computer.mouseFor, computer.mouseTicks, partial);
        final AbstractClientPlayer player = reach <= 0 ? null : seated(computer);
        if (player != null) hold(player, HumanoidArm.RIGHT, stack, at, new Vec3(0, 1, 0), 0, reach, 0, buffers, light);
    }

    /**
     * A player carries an open laptop: the left hand holds it, and the right one does everything else.
     *
     * @param open how far the lid is up, from 0 to 1
     */
    static void carry(LaptopBlockEntity laptop, PoseStack stack, float open, int foldTicks, float partial, MultiBufferSource buffers, int light) {
        if (!(laptop.carrier() instanceof AbstractClientPlayer player)) return;
        final boolean up = laptop.getBlockState().getValue(LaptopBlock.OPEN);
        hold(player, HumanoidArm.LEFT, stack, new Vec3(15.2, 0.9, 6), new Vec3(1, -0.4, 0), 1.5F, 1, 0, buffers, light);

        Vec3 at = new Vec3(0.8, 0.9, 6), away = new Vec3(-1, -0.4, 0);
        final Vec3 above = new Vec3(0, 1, 0);
        final float mouse = visiting(laptop.mouseFor, laptop.mouseTicks, partial);
        at = at.lerp(new Vec3(8, 1.8, 8.2), mouse);
        final int hand = laptop.keyTicks[Keyboard.LEFT] < laptop.keyTicks[Keyboard.RIGHT] ? Keyboard.LEFT : Keyboard.RIGHT;
        final float type = laptop.mouseTicks < laptop.typeTicks ? 0 : visiting(laptop.typeFor, laptop.typeTicks, partial), press = visit(laptop.keyTicks[hand] + partial, 1.5F, 1.5F, 2.5F);
        final float[] key = Keyboard.place(laptop.keys[hand]);
        final float home = smooth((laptop.keyTicks[hand] + partial - 6) / 8); // After the last key it goes back to its own side, not stretched out over the keys.
        at = at.lerp(new Vec3(Mth.lerp(Mth.lerp(home, key[0], 0.73F), 13.7, 2.3), 1.8 + 0.7 * (1 - press), Mth.lerp(Mth.lerp(home, key[1], 0.4F), 6.2, 10)), type);
        final float moved = Math.max(mouse, type);
        at = at.add(0, 6 * moved * (1 - moved), 0); // Over the edge of the laptop, not through it.
        final float button = visit(laptop.buttonTicks + partial, 2, 6, 4);
        at = at.lerp(new Vec3(2.5, 2, 11.4), button);
        final float lid = lid(laptop.screenTicks + partial, foldTicks, up);
        final double angle = Math.toRadians(LaptopBlock.ANGLE * open), edge = LaptopBlock.SCREEN + 0.8 * open;
        final Vec3 rim = new Vec3(5, LaptopBlock.BASE + edge * Math.sin(angle) + (1 - open), LaptopBlock.HINGE_Z - edge * Math.cos(angle) + 1.2 * (1 - open));
        at = at.lerp(rim, lid);
        final float busy = Math.max(Math.max(mouse, type), Math.max(button, lid));
        away = away.lerp(above, busy);
        hold(player, HumanoidArm.RIGHT, stack, at, away, 1.5F * (1 - busy), 1, 0, buffers, light);
        final Work work = WORK.get(player.getId());
        if (work == null || inView) return;
        work.standing = true;
        work.lifted[1] = type * (1 - press);
    }

    private static float visiting(int since, int last, float partial) {
        return smooth(Math.min((since + partial) / 5, (ComputerBlockEntity.HANDS_REST + 6 - last - partial) / 6));
    }

    private static AbstractClientPlayer seated(ComputerBlockEntity computer) {
        final AbstractClientPlayer player = worker(computer);
        return player == GAME.player && !(GAME.screen instanceof KeyboardScreen) ? null : player; // The own hands are free again at once.
    }

    /**
     * @param at     the point, in the space of the stack
     * @param away   the way out of there, from which the arm comes in part
     * @param inside how deep the point is inside the fist, in pixels
     * @param reach  from 0, at the body, to 1, at the point
     * @param roll   how far the hand is turned around its arm, in degrees
     * @return how far the hand still is from the point, for {@link #carried}. Nothing for those who look on.
     */
    private static Vector3f hold(AbstractClientPlayer player, HumanoidArm side, PoseStack stack, Vec3 at, Vec3 away, float inside, float reach, float roll, MultiBufferSource buffers, int light) {
        if (inView) {
            final Vector3f grip = stack.last().pose().transformPosition(at.toVector3f()), out = stack.last().pose().transformDirection(away.toVector3f()).normalize();
            return arm(player, side, grip, out, new Vector3f(-1, 0, 0), new Vector3f(0, 1, 0), new Vector3f(0, 0, -1), inside, reach, roll, buffers, light);
        }
        final Camera camera = GAME.gameRenderer.getMainCamera();
        final Vector3f grip = stack.last().pose().transformPosition(at.toVector3f());
        final Vector3f out = stack.last().pose().transformDirection(away.toVector3f()).normalize();
        final int hand = side == HumanoidArm.RIGHT ? 1 : 0;
        final Work work = WORK.computeIfAbsent(player.getId(), id -> new Work());
        work.at[hand] = camera.getPosition().add(new Vec3(grip));
        work.reach[hand] = reach;
        work.lifted[hand] = 0;
        work.standing = false;
        work.seen[hand] = Util.getMillis();
        if (player != GAME.player || camera.isDetached() || camera.getEntity() != player || GAME.screen instanceof KeyboardScreen) return new Vector3f();
        return arm(player, side, grip, out, camera.getLeftVector(), camera.getUpVector(), camera.getLookVector(), inside, reach, roll, buffers, light);
    }

    /** An arm in first person. Left, up and look are the ways of the camera, which is where the space begins. */
    private static Vector3f arm(AbstractClientPlayer player, HumanoidArm side, Vector3f grip, Vector3f out, Vector3f left, Vector3f up, Vector3f look, float inside, float reach, float roll, MultiBufferSource buffers, int light) {
        final float across = side == HumanoidArm.RIGHT ? -0.42F : 0.42F;
        final Vector3f shoulder = new Vector3f(left).mul(across).add(new Vector3f(up).mul(-0.62F));
        final Vector3f rest = new Vector3f(shoulder).add(new Vector3f(look).mul(0.3F)).add(new Vector3f(up).mul(-0.35F));
        final Vector3f place = rest.lerp(grip, reach, new Vector3f());
        final Vector3f along = new Vector3f(place).sub(shoulder), far = new Vector3f(place).sub(grip);
        final float stretch = Mth.clamp(along.length() / 0.45F, 1, 2.2F);
        final boolean beyond = along.length() / 0.45F > 2.2F;
        along.normalize().sub(out.mul(0.15F * reach)).normalize(); // The elbow is up.
        final Vector3f x = new Vector3f(along).cross(up);
        if (x.lengthSquared() < 0.001F) x.set(left).negate();
        x.normalize();
        final Vector3f z = new Vector3f(x).cross(along);

        final PoseStack arm = new PoseStack();
        arm.mulPose(new Matrix4f(x.x, x.y, x.z, 0, along.x, along.y, along.z, 0, z.x, z.y, z.z, 0, place.x, place.y, place.z, 1).rotateY(roll * Mth.DEG_TO_RAD));
        arm.scale(ARM, ARM * stretch, ARM);
        final boolean slim = player.getSkin().model() == PlayerSkin.Model.SLIM;
        arm.translate((side == HumanoidArm.RIGHT ? 1 : -1) * (slim ? 0.5F : 1) / 16, -(10 - inside / stretch) / 16, 0);
        if (!(GAME.getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer renderer)) return far;
        final PlayerModel<AbstractClientPlayer> model = renderer.getModel();
        final boolean right = side == HumanoidArm.RIGHT;
        final boolean sleeve = player.isModelPartShown(right ? PlayerModelPart.RIGHT_SLEEVE : PlayerModelPart.LEFT_SLEEVE);
        whole(player, right ? model.rightArm : model.leftArm, sleeve ? right ? model.rightSleeve : model.leftSleeve : null, arm, buffers, light);
        if (!beyond) return far;
        // Too far away for one arm: its upper end would hang in the air. A second one starts inside the first and goes on out of sight.
        arm.translate(0, -7 / 16F, 0);
        arm.scale(0.88F, 1, 0.88F); // So thin that even its sleeve, with the cuff, stays inside the first arm.
        whole(player, right ? model.rightArm : model.leftArm, sleeve ? right ? model.rightSleeve : model.leftSleeve : null, arm, buffers, light);
        return far;
    }

    private static void whole(AbstractClientPlayer player, ModelPart arm, ModelPart sleeve, PoseStack stack, MultiBufferSource buffers, int light) {
        part(arm, stack, buffers, RenderType.entitySolid(player.getSkin().texture()), light);
        if (sleeve != null) part(sleeve, stack, buffers, RenderType.entityTranslucent(player.getSkin().texture()), light);
    }

    /** What the hand carries comes and goes with it: everything on the stack is moved by what {@link #one} or {@link #both} gave back. */
    static void carried(PoseStack stack, Vector3f far) {
        stack.last().pose().translateLocal(far);
    }

    private static void part(ModelPart part, PoseStack stack, MultiBufferSource buffers, RenderType type, int light) {
        final PartPose pose = part.storePose();
        final boolean visible = part.visible;
        part.loadPose(PartPose.ZERO);
        part.visible = true;
        part.render(stack, buffers.getBuffer(type), light, OverlayTexture.NO_OVERLAY);
        part.visible = visible;
        part.loadPose(pose);
    }

    // ---------------------------------------------------------------- seen from outside

    public static void pose(PlayerModel<?> model, net.minecraft.world.entity.LivingEntity player) {
        final Work work = WORK.get(player.getId());
        if (work == null) return;
        final float left = work.reach(0), right = work.reach(1), bend = Math.max(left, right);
        if (bend <= 0) return;
        if (work.standing) model.head.xRot = Mth.lerp(bend, model.head.xRot, 0.45F);
        else if (!model.crouching) {
            model.body.xRot = Mth.lerp(bend, model.body.xRot, 0.5F);
            model.body.y += 3.2F * bend;
            model.head.y += 4.2F * bend;
            for (ModelPart arm : new ModelPart[]{model.leftArm, model.rightArm}) arm.y += 3.2F * bend;
            for (ModelPart leg : new ModelPart[]{model.leftLeg, model.rightLeg}) {
                leg.y += 0.2F * bend;
                leg.z += 4 * bend;
            }
        }
        if (left > 0) point(model.leftArm, player, work.at[0], -1, left);
        if (right > 0) point(model.rightArm, player, work.at[1], 1, right);
        model.leftArm.xRot -= work.lifted[0] * left * 0.35F;
        model.rightArm.xRot -= work.lifted[1] * right * 0.35F;
        model.hat.copyFrom(model.head);
        model.jacket.copyFrom(model.body);
        model.leftSleeve.copyFrom(model.leftArm);
        model.rightSleeve.copyFrom(model.rightArm);
        model.leftPants.copyFrom(model.leftLeg);
        model.rightPants.copyFrom(model.rightLeg);
    }

    private static void point(ModelPart arm, net.minecraft.world.entity.LivingEntity player, Vec3 at, int side, float reach) {
        final Vec3 shoulder = player.position().add(0, WORK.get(player.getId()).standing ? 1.35 : 1.1, 0).add(Vec3.directionFromRotation(0, player.yBodyRot + 90).scale(side * 0.3));
        final Vec3 way = at.subtract(shoulder);
        final float yaw = (float) Math.toDegrees(Math.atan2(-way.x, way.z));
        final float turn = Mth.clamp(Mth.wrapDegrees(yaw - player.yBodyRot), -100, 100) * Mth.DEG_TO_RAD;
        final float down = (float) Math.atan2(-way.y, way.horizontalDistance());
        arm.xRot = Mth.lerp(reach, arm.xRot, down - Mth.HALF_PI);
        arm.yRot = Mth.lerp(reach, arm.yRot, turn);
        arm.zRot = Mth.lerp(reach, arm.zRot, 0);
    }
}
