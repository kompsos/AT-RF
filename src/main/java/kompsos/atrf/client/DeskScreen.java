package kompsos.atrf.client;

import kompsos.atrf.block.ComputerBlockEntity;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Using a computer in the world. The player leans in to its monitor and types, without a window in between. */
public final class DeskScreen extends KeyboardScreen {
    /** Part of the view that the picture fills, and how long it takes to lean in, in ticks. */
    private static final double FILL_HEIGHT = 0.62, FILL_WIDTH = 0.72;
    /** The angle of view it has then, and how straight ahead of the picture the eyes come, from 0 to 1. */
    private static final double VIEW = Math.toRadians(48), STRAIGHT = 0.8;
    private static final float LEAN_TICKS = 8;
    private static final int HINT_TICKS = 80;

    /** The picture, or null when there is none to look at. */
    private final Glass picture;
    private final float startYaw, startPitch;
    /** Where the eyes go. */
    private final Vec3 place;
    private int ticks;
    private int hintUntil = HINT_TICKS, escapedAt = -100;

    public DeskScreen(ComputerBlockEntity computer, ComputerBlockEntity seat, ComputerBlockEntity monitor, LocalPlayer player) {
        super(computer, seat);
        picture = monitor == null ? null : pictureInFrontOf(player, monitor);
        startYaw = player.getYRot();
        startPitch = player.getXRot();
        place = picture == null ? null : inFrontOf(picture, player);
    }

    /** A place to look at the picture from, so that it isn't seen from high above or from the side. Walls are in the way. */
    private static Vec3 inFrontOf(Glass picture, LocalPlayer player) {
        final Vec3 eye = player.getEyePosition(), way = eye.subtract(picture.middle());
        final double far = Math.min(way.length(), Math.max(0.5, picture.height() / FILL_HEIGHT / 2 / Math.tan(VIEW / 2)));
        final Vec3 to = picture.middle().add(way.normalize().lerp(picture.way(), STRAIGHT).normalize().scale(far));
        final HitResult wall = player.level().clip(new ClipContext(eye, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player));
        if (wall.getType() == HitResult.Type.MISS) return to;
        final Vec3 path = to.subtract(eye);
        return eye.add(path.normalize().scale(Math.max(0, wall.getLocation().distanceTo(eye) - 0.3)));
    }

    /** Where the eyes are now. */
    public Vec3 eye(Vec3 usual, float partial) {
        return picture == null ? usual : usual.lerp(place, lean(partial));
    }

    /** From a place to the picture: yaw and pitch. */
    private float[] toward(Vec3 from, float partial) {
        final Vec3 way = picture.middle().subtract(from);
        final float t = lean(partial), yaw = (float) Math.toDegrees(Math.atan2(-way.x, way.z)), pitch = (float) -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance()));
        return new float[]{Mth.rotLerp(t, startYaw, yaw), Mth.lerp(t, startPitch, pitch)};
    }

    /** Where the camera looks from there, or null when it does as usual. */
    public float[] angles(Vec3 from, float partial) {
        return picture == null ? null : toward(from, partial);
    }

    private static Glass pictureInFrontOf(LocalPlayer player, ComputerBlockEntity monitor) {
        final Glass glass = Glass.of(monitor);
        final Vec3 way = player.getEyePosition().subtract(glass.middle());
        return way.dot(glass.way()) > 0.15 && way.length() < 8 ? glass : null;
    }

    private float lean(float partial) {
        final float t = Mth.clamp((ticks + partial) / LEAN_TICKS, 0, 1);
        return t * t * (3 - 2 * t);
    }

    @Override
    public void tick() {
        super.tick();
        ticks++;
    }

    /** Twice in a row, the player probably wants to leave. */
    @Override
    protected void escaped() {
        if (ticks - escapedAt < 20) hintUntil = ticks + HINT_TICKS;
        escapedAt = ticks;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {} // The world stays in view.

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.render(g, mouseX, mouseY, partial);
        if (ticks > hintUntil && canType()) return; // By then the player knows.
        final int w = font.width(hint());
        g.fill(width / 2 - w / 2 - 4, height - 16, width / 2 + w / 2 + 4, height - 3, 0x90000000);
        g.drawCenteredString(font, hint(), width / 2, height - 13, 0xFFD8D8D8);
    }

    /** Follows the line of sight through the mouse cursor to the glass. */
    @Override
    protected double[] onPicture(double x, double y) {
        final LocalPlayer player = minecraft.player;
        if (picture == null || ticks < LEAN_TICKS) return null;
        final double w = minecraft.getWindow().getWidth(), h = minecraft.getWindow().getHeight();
        final double tan = Math.tan(Math.toRadians(fov(minecraft.options.fov().get(), player, 1)) / 2);
        final Vec3 eye = eye(player.getEyePosition(), 1);
        final float[] at = toward(eye, 1);
        final Vec3 ahead = Vec3.directionFromRotation(at[1], at[0]), up = Vec3.directionFromRotation(at[1] - 90, at[0]);
        final Vec3 ray = ahead.add(ahead.cross(up).scale((x / w * 2 - 1) * tan * w / h)).add(up.scale((1 - y / h * 2) * tan));
        final double toward = -ray.dot(picture.way());
        if (toward < 0.01) return null;
        final Vec3 hit = eye.add(ray.scale(eye.subtract(picture.middle()).dot(picture.way()) / toward)).subtract(picture.middle());
        final Vec3 side = new Vec3(0, 1, 0).cross(picture.way()).normalize(), top = picture.way().cross(side);
        return new double[]{0.5 + hit.dot(side) / picture.width(), 0.5 - hit.dot(top) / picture.height()};
    }

    /** Turns the player's head to the monitor. Called before each frame. */
    void look(LocalPlayer player, float partial) {
        if (picture == null) return;
        final float[] to = toward(player.getEyePosition(partial), partial);
        player.setYRot(to[0]);
        player.setXRot(to[1]);
        player.yRotO = player.getYRot();
        player.xRotO = player.getXRot();
    }

    /** Field of view, in degrees from top to bottom, that brings the picture close. */
    double fov(double normal, LocalPlayer player, float partial) {
        if (picture == null) return normal;
        final double distance = picture.middle().distanceTo(eye(player.getEyePosition(partial), partial));
        final double tall = Math.max(picture.height() / FILL_HEIGHT, picture.width() / FILL_WIDTH * height / width);
        final double close = Math.toDegrees(2 * Math.atan(tall / 2 / distance));
        return Mth.lerp(lean(partial), normal, Math.min(normal, close));
    }
}
