package kompsos.atrf.client;

import kompsos.atrf.block.DeskBlock;
import kompsos.atrf.block.DeskBlockEntity;
import kompsos.atrf.block.Piece;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Using a computer in the world. The player leans in to its monitor and types, without a window in between. */
public final class DeskScreen extends KeyboardScreen {
    /** Part of the view that the picture fills, and how long it takes to lean in, in ticks. */
    private static final double FILL_HEIGHT = 0.74, FILL_WIDTH = 0.8, WIDTH = 10 / 16.0, HEIGHT = 7 / 16.0;
    private static final float LEAN_TICKS = 8;
    private static final int HINT_TICKS = 80;

    /** Middle of the picture, or null when there is none to look at. */
    private final Vec3 picture;
    private final float startYaw, startPitch;
    private int ticks;

    public DeskScreen(DeskBlockEntity computer, DeskBlockEntity seat, DeskBlockEntity monitor, LocalPlayer player) {
        super(computer, seat);
        picture = monitor == null ? null : pictureInFrontOf(player, monitor);
        startYaw = player.getYRot();
        startPitch = player.getXRot();
    }

    private static Vec3 pictureInFrontOf(LocalPlayer player, DeskBlockEntity monitor) {
        final BlockState state = monitor.getBlockState();
        final var box = Piece.MONITOR.box(state);
        final Vec3 middle = DeskBlock.toWorld(state.getValue(DeskBlock.FACING), 8, box.minY + 6.5, 6).add(Vec3.atLowerCornerOf(monitor.getBlockPos()));
        final Vec3 way = player.getEyePosition().subtract(middle);
        final boolean front = way.dot(Vec3.atLowerCornerOf(state.getValue(DeskBlock.FACING).getNormal())) > 0.15;
        return front && way.length() < 8 ? middle : null;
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

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {} // The world stays in view.

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.render(g, mouseX, mouseY, partial);
        if (ticks > HINT_TICKS && canType()) return; // By then the player knows.
        final int w = font.width(hint());
        g.fill(width / 2 - w / 2 - 4, height - 16, width / 2 + w / 2 + 4, height - 3, 0x90000000);
        g.drawCenteredString(font, hint(), width / 2, height - 13, 0xFFD8D8D8);
    }

    /** Turns the player's head to the monitor. Called before each frame. */
    void look(LocalPlayer player, float partial) {
        if (picture == null) return;
        final Vec3 way = picture.subtract(player.getEyePosition(partial));
        final float yaw = (float) Math.toDegrees(Math.atan2(-way.x, way.z)), pitch = (float) -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance()));
        final float t = lean(partial);
        player.setYRot(Mth.rotLerp(t, startYaw, yaw));
        player.setXRot(Mth.lerp(t, startPitch, pitch));
        player.yRotO = player.getYRot();
        player.xRotO = player.getXRot();
    }

    /** Field of view, in degrees from top to bottom, that brings the picture close. */
    double fov(double normal, LocalPlayer player, float partial) {
        if (picture == null) return normal;
        final double distance = picture.distanceTo(player.getEyePosition(partial));
        final double tall = Math.max(HEIGHT / FILL_HEIGHT, WIDTH / FILL_WIDTH * height / width);
        final double close = Math.toDegrees(2 * Math.atan(tall / 2 / distance));
        return Mth.lerp(lean(partial), normal, Math.min(normal, close));
    }
}
