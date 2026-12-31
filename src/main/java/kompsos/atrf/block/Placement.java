package kompsos.atrf.block;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/**
 * How a piece of gear stands in its block, compared to the usual place: moved by a number of pixels, and turned a little
 * around the middle of the block. Its block state already has the nearest of the four directions.
 *
 * @param turn in steps of 22.5 degrees, like the yaw of a player: clockwise when seen from above
 */
public record Placement(int x, int y, int z, int turn) {
    public static final Placement NONE = new Placement(0, 0, 0, 0);
    /** Degrees in one step. */
    public static final float STEP = 22.5F;

    public boolean isNone() {
        return x == 0 && y == 0 && z == 0 && turn == 0;
    }

    /** The turn as an angle in radians, the way a point goes around the y axis. */
    private double angle() {
        return Math.toRadians(-turn * STEP);
    }

    /** Turns a direction the way the gear is turned. */
    public Vec3 turn(Vec3 way) {
        return turn == 0 ? way : way.yRot((float) angle());
    }

    /** From the usual place to the real one, in blocks from the corner of the block. */
    public Vec3 out(Vec3 at) {
        return turn(at.subtract(0.5, 0, 0.5)).add(0.5 + x / 16.0, y / 16.0, 0.5 + z / 16.0);
    }

    /** From the real place back to the usual one. */
    public Vec3 in(Vec3 at) {
        final Vec3 moved = at.subtract(0.5 + x / 16.0, y / 16.0, 0.5 + z / 16.0);
        return (turn == 0 ? moved : moved.yRot((float) -angle())).add(0.5, 0, 0.5);
    }

    /** Draws from here on as if the gear stood at its usual place. */
    public void apply(PoseStack stack) {
        if (isNone()) return;
        stack.translate(0.5 + x / 16.0, y / 16.0, 0.5 + z / 16.0);
        stack.mulPose(Axis.YP.rotationDegrees(-turn * STEP));
        stack.translate(-0.5, 0, -0.5);
    }

    /** Takes {@link #apply} back. */
    public void undo(PoseStack stack) {
        if (isNone()) return;
        stack.translate(0.5, 0, 0.5);
        stack.mulPose(Axis.YP.rotationDegrees(turn * STEP));
        stack.translate(-0.5 - x / 16.0, -y / 16.0, -0.5 - z / 16.0);
    }

    /** The shape at its real place. Turned boxes become rows of small ones. */
    public VoxelShape out(VoxelShape shape) {
        if (isNone() || shape.isEmpty()) return shape;
        if (turn == 0) return shape.move(x / 16.0, y / 16.0, z / 16.0);
        VoxelShape all = Shapes.empty();
        for (AABB box : shape.toAabbs()) all = Shapes.joinUnoptimized(all, turned(box), BooleanOp.OR);
        return all.optimize().move(x / 16.0, y / 16.0, z / 16.0);
    }

    private VoxelShape turned(AABB box) {
        final Vec3[] corners = {corner(box.minX, box.minZ), corner(box.maxX, box.minZ), corner(box.maxX, box.maxZ), corner(box.minX, box.maxZ)};
        double from = 99, to = -99;
        for (Vec3 c : corners) {
            from = Math.min(from, c.x);
            to = Math.max(to, c.x);
        }
        VoxelShape all = Shapes.empty();
        final int first = (int) Math.round(from), last = Math.max(first + 1, (int) Math.round(to));
        for (int i = first; i < last; i++) {
            final double at = Math.clamp(i + 0.5, from, to);
            double near = 99, far = -99;
            for (int j = 0; j < 4; j++) {
                final Vec3 a = corners[j], b = corners[(j + 1) % 4];
                if (at < Math.min(a.x, b.x) || at > Math.max(a.x, b.x)) continue;
                final double z = Math.abs(a.x - b.x) < 1e-6 ? a.z : a.z + (b.z - a.z) * (at - a.x) / (b.x - a.x);
                near = Math.min(near, z);
                far = Math.max(far, z);
            }
            if (far < near) continue;
            final int start = (int) Math.round(near), end = Math.max(start + 1, (int) Math.round(far));
            all = Shapes.joinUnoptimized(all, Shapes.create(new AABB(i / 16.0, box.minY, start / 16.0, (i + 1) / 16.0, box.maxY, end / 16.0)), BooleanOp.OR);
        }
        return all;
    }

    /** A corner of a box in pixels, turned around the middle. */
    private Vec3 corner(double x, double z) {
        return turn(new Vec3(x - 0.5, 0, z - 0.5)).scale(16).add(8, 0, 8);
    }

    CompoundTag save() {
        final CompoundTag tag = new CompoundTag();
        tag.putIntArray("at", List.of(x, y, z, turn));
        return tag;
    }

    static Placement load(CompoundTag tag) {
        final int[] at = tag.getIntArray("at");
        return at.length != 4 ? NONE : new Placement(Math.clamp(at[0], -16, 16), Math.clamp(at[1], -16, 16), Math.clamp(at[2], -16, 16), Math.clamp(at[3], -8, 8));
    }
}
