package kompsos.atrf.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * How a serial port sits on the side of a block. Its plate covers the largest flat part of that side, however far back it is,
 * and the socket is in the middle. In pixels, for a port that lies on top of a block: y is 0 on the border between the
 * two spaces, and negative inside the block.
 *
 * @param scale of the socket. It only gets smaller where there is no room for it
 * @param turned the socket stands across, on a high and narrow face
 */
public record PortFit(double x0, double z0, double x1, double z1, double y, float scale, boolean turned) {
    /** How thick the plate is. */
    public static final double PLATE = 1;
    private static final double WIDE = 6.8, DEEP = 6.6, HIGH = 2.1;
    /** The face of a block that has no shape, such as a plant that a port was put on. */
    private static final PortFit PLAIN = of(4, 4, 12, 12, 0);

    private record Face(VoxelShape shape, Direction side) {}

    private static final Map<Face, PortFit> KNOWN = new ConcurrentHashMap<>();

    private static PortFit of(double x0, double z0, double x1, double z1, double y) {
        final double w = x1 - x0, d = z1 - z0;
        final boolean turned = w < WIDE && d > w;
        return new PortFit(x0, z0, x1, z1, y, (float) Math.clamp(turned ? Math.min(w / DEEP, d / WIDE) : Math.min(w / WIDE, d / DEEP), 0.6, 1), turned);
    }

    /** The largest flat part of a shape, seen from one side. */
    static PortFit of(BlockGetter level, BlockPos block, BlockState state, Direction side) {
        final VoxelShape shape = state.getShape(level, block);
        if (shape.isEmpty()) return PLAIN;
        if (KNOWN.size() > 2000) KNOWN.clear(); // Some blocks make a new shape each time.
        return KNOWN.computeIfAbsent(new Face(shape, side), PortFit::look);
    }

    private static PortFit look(Face face) {
        final double[] tops = new double[256];
        java.util.Arrays.fill(tops, -99);
        for (AABB box : face.shape.toAabbs()) {
            final Vec3 a = lay(face.side, box.getMinPosition()), b = lay(face.side, box.getMaxPosition());
            final double top = Math.min(0, Math.round(Math.max(a.y, b.y) * 16) / 16.0);
            if (top <= -16) continue;
            final double x0 = Math.min(a.x, b.x), x1 = Math.max(a.x, b.x), z0 = Math.min(a.z, b.z), z1 = Math.max(a.z, b.z);
            for (int z = Mth.clamp((int) Math.ceil(z0 - 0.5), 0, 16); z < 16 && z + 0.5 <= z1; z++)
                for (int x = Mth.clamp((int) Math.ceil(x0 - 0.5), 0, 16); x < 16 && x + 0.5 <= x1; x++) tops[z * 16 + x] = Math.max(tops[z * 16 + x], top);
        }
        PortFit best = null;
        double most = 0;
        // Every rectangle that starts in a pixel and has the same height all over.
        for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            final double top = tops[z * 16 + x];
            if (top <= -16) continue;
            int wide = 16 - x;
            for (int d = 0; z + d < 16 && wide > 0; d++) {
                int w = 0;
                while (w < wide && tops[(z + d) * 16 + x + w] == top) w++;
                wide = w;
                final double area = wide * (d + 1);
                if (area > most || area == most && best != null && area > 0 && top > best.y) {
                    most = area;
                    best = of(x, z, x + wide, z + d + 1, top);
                }
            }
        }
        return best == null ? PLAIN : best;
    }

    // ---------------------------------------------------------------- from lying on top of a block to any side

    /** The same turn that the block state gives the model. */
    public static Quaternionf turn(Direction side) {
        final float half = (float) Math.PI / 2;
        return switch (side) {
            case UP -> new Quaternionf();
            case DOWN -> new Quaternionf().rotationX(-2 * half);
            case NORTH -> new Quaternionf().rotationX(-half);
            case SOUTH -> new Quaternionf().rotationYXZ(-2 * half, -half, 0);
            case EAST -> new Quaternionf().rotationYXZ(-half, -half, 0);
            case WEST -> new Quaternionf().rotationYXZ(-3 * half, -half, 0);
        };
    }

    private static Vec3 rotate(Quaternionf by, double x, double y, double z) {
        final Vector3f to = by.transform(new Vector3f((float) x, (float) y, (float) z));
        return new Vec3(Math.round(to.x * 1024) / 1024.0, Math.round(to.y * 1024) / 1024.0, Math.round(to.z * 1024) / 1024.0);
    }

    /** From blocks in the space of the port to where that is in the world. */
    private static Vec3 stand(Direction side, double x, double y, double z) {
        return rotate(turn(side), x - 8, y - 8, z - 8).scale(1 / 16.0).add(0.5, 0.5, 0.5);
    }

    /** A point of the block behind the port, as if the port lay on top of it. */
    private static Vec3 lay(Direction side, Vec3 at) {
        return rotate(turn(side).conjugate(), at.x * 16 - 8, at.y * 16 - 8, at.z * 16 - 8).add(8, -8, 8);
    }

    private static VoxelShape box(Direction side, double x0, double y0, double z0, double x1, double y1, double z1) {
        return Shapes.create(new AABB(stand(side, x0, y0, z0), stand(side, x1, y1, z1)));
    }

    // ---------------------------------------------------------------- what others need of it

    public double x() {
        return (x0 + x1) / 2;
    }

    public double z() {
        return (z0 + z1) / 2;
    }

    CableRoute.Plug plug(Direction side, Vec3 corner) {
        return new CableRoute.Plug(corner.add(stand(side, x(), y + PLATE + 2 * scale, z())), Vec3.atLowerCornerOf(side.getNormal()));
    }

    /** The middle of the face that the plate is on, in the world, a little way into the block. */
    Vec3 behind(Direction side) {
        return stand(side, x(), y - 0.2, z());
    }

    private record Side(PortFit fit, Direction side) {}

    private static final Map<Side, VoxelShape> SHAPES = new ConcurrentHashMap<>();

    VoxelShape shape(Direction side) {
        return SHAPES.computeIfAbsent(new Side(this, side), s -> s.fit.outline(side));
    }

    private VoxelShape outline(Direction side) {
        return Shapes.or(box(side, x0, y, z0, x1, y + PLATE, z1), socket(side));
    }

    private VoxelShape socket(Direction side) {
        final double w = (turned ? DEEP : WIDE) * scale / 2, d = (turned ? WIDE : DEEP) * scale / 2;
        return box(side, x() - w, y, z() - d, x() + w, y + PLATE + HIGH * scale, z() + d);
    }

    /** The space it needs for itself. The edge of the plate doesn't count, so that ports on two walls fit into a corner. */
    VoxelShape room(Direction side) {
        return x1 - x0 <= 4 || z1 - z0 <= 4 ? socket(side) : Shapes.or(box(side, x0 + 1, y, z0 + 1, x1 - 1, y + PLATE, z1 - 1), socket(side));
    }

    /** The parts of the plate where its four screws go. */
    public List<Vec3> screws() {
        if (x1 - x0 < 6 || z1 - z0 < 6) return List.of();
        return List.of(new Vec3(x0 + 1, y, z0 + 1), new Vec3(x1 - 1, y, z0 + 1), new Vec3(x0 + 1, y, z1 - 1), new Vec3(x1 - 1, y, z1 - 1));
    }
}
