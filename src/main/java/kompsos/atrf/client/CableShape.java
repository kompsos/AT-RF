package kompsos.atrf.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import kompsos.atrf.AtRf;
import kompsos.atrf.block.CableItem;
import kompsos.atrf.block.CableRoute;
import kompsos.atrf.block.CabledBlockEntity;
import kompsos.atrf.block.ComputerBlockEntity;
import kompsos.atrf.block.DeskBlock;
import kompsos.atrf.block.HubBlock;
import kompsos.atrf.block.Piece;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.ArrayList;
import java.util.List;

/** Draws cables as one round tube that bends smoothly, with a plug on both ends. */
final class CableShape {
    private static final int PLUG_TICKS = 10, SIDES = 7, BEND = 6, HANG = 20, KEEP_TICKS = 20;
    /** How wide a cable bends around a corner, in blocks. */
    private static final double ROUND = 0.2;
    private static final int METAL = 0x9FA3AA, PIN = 0xE3E1D8;

    /** Colors and sizes, in model units. */
    private record Look(double thick, double plug, double plugLength, int color, int plugColor, boolean smallEnd) {
        static Look of(CableItem.Kind kind, int cable) {
            return switch (kind) {
                case SERIAL -> new Look(0.4, 0.95, 2, 0x3C3D45, METAL, false);
                case DISPLAY -> new Look(0.4, 0.8, 1.2, 0x55565C, 0x2F5FA8, false);
                case PERIPHERAL -> new Look(0.24, 0.5, 1.2, 0xB5B2A3, cable == ComputerBlockEntity.MOUSE ? 0x4FA66A : 0x8A5FC0, true);
                case NETWORK -> new Look(0.3, 0.55, 1.1, 0x4E7FC4, 0xD7E3EE, false);
                case PHONE -> new Look(0.2, 0.45, 0.9, 0xD8D4C4, 0xE8EEF0, false);
                case ANTENNA -> new Look(0.35, 0.6, 1.4, 0x1E1F23, 0xD6C27A, false);
                case AUDIO -> new Look(0.22, 0.42, 1.1, 0x2C2D33, 0xC9553C, false);
                case USB -> new Look(0.24, 0.5, 1.2, 0xD9D7CC, 0xB9BDC6, false);
                case VIDEO -> new Look(0.28, 0.5, 1.2, 0x26282E, 0xE8C832, false);
            };
        }
    }

    /** A finished cable. The rings are in the space of its block. */
    private static final class Shape {
        List<Vec3> line;
        Vec3[][] rings;
        int[] light;
        Vec3 a, a1, b, b1;
        long until;
    }

    private CableShape() {}

    /** Draws all cables that a block owns. The pose is that of the block. */
    static void draw(CabledBlockEntity from, float partial, PoseStack stack, MultiBufferSource buffers) {
        if (from.getLevel() == null) return;
        for (int i = 0; i < from.sockets(); i++) {
            if (!from.owns(i)) continue;
            final long now = from.getLevel().getGameTime();
            final boolean moving = from.plugTicks[i] <= PLUG_TICKS;
            Shape shape = from.shapes[i] instanceof Shape made && made.until > now && !moving ? made : null;
            if (shape == null) {
                shape = make(from, i, partial);
                if (shape == null) continue;
                shape.until = now + KEEP_TICKS;
                from.shapes[i] = shape;
            }
            final Look look = Look.of(from.kindOf(i), i);
            final PoseStack.Pose pose = stack.last();
            final VertexConsumer out = buffers.getBuffer(RenderType.entitySolid(DeskRenderer.WHITE));
            tube(pose, out, shape.rings, shape.line, look.color, shape.light);
            Shapes3d.segment(pose, out, shape.a, shape.a1, look.plug / 16, look.plugColor, shape.light[0]);
            if (!look.smallEnd) Shapes3d.segment(pose, out, shape.b, shape.b1, look.plug / 16, look.plugColor, shape.light[shape.light.length - 1]);
            if (from.route(i) != null && from.route(i).byHand()) pins(pose, out, from.route(i), from.getBlockPos(), look, shape.light[shape.light.length / 2]);
        }
    }

    /** The clips a player fixed a cable with. */
    private static void pins(PoseStack.Pose pose, VertexConsumer out, CableRoute route, BlockPos origin, Look look, int light) {
        final Vec3 corner = Vec3.atLowerCornerOf(origin);
        for (CableRoute.Pin pin : route.pins()) {
            if (pin.side().isEmpty()) continue;
            final Vec3 away = Vec3.atLowerCornerOf(pin.side().get().getNormal()), at = pin.at().subtract(corner);
            Shapes3d.segment(pose, out, at.subtract(away.scale(CableRoute.LIFT)), at.add(away.scale(look.thick / 16 * 0.75)), look.thick / 16 * 1.5, PIN, light);
        }
    }

    private static Shape make(CabledBlockEntity from, int cable, float partial) {
        final CableRoute.Plug start = from.plug(cable), end = from.farEnd(cable);
        if (end == null) return null;
        final Vec3 corner = Vec3.atLowerCornerOf(from.getBlockPos());
        final Look look = Look.of(from.kindOf(cable), cable);
        // The plugs slide the last bit into their sockets, then the cable drops into its curve.
        final double t = Math.min(from.plugTicks[cable] + partial, PLUG_TICKS) / PLUG_TICKS, in = 1 - (1 - t) * (1 - t);
        final Shape shape = new Shape();
        shape.a = start.at().subtract(corner).add(start.way().scale((1 - in) * 0.35));
        shape.a1 = shape.a.add(start.way().scale(look.plugLength / 16));
        shape.b = end.at().subtract(corner);
        if (!look.smallEnd) shape.b = shape.b.add(end.way().scale((1 - in) * 0.35));
        shape.b1 = shape.b.add(end.way().scale((look.smallEnd ? 0.3 : look.plugLength) / 16));

        final List<Vec3> pins = new ArrayList<>();
        if (from.route(cable) != null) for (CableRoute.Pin pin : from.route(cable).pins()) pins.add(pin.at().subtract(corner));
        final List<Vec3> points = new ArrayList<>(List.of(shape.a1));
        Vec3 way = start.way();
        final Vec3 toward = pins.isEmpty() ? shape.b1 : pins.getFirst();
        if (around(from, cable, toward)) {
            final Direction facing = facing(from);
            final Vec3 socket = DeskBlock.toWorld(facing, 0, 0, 0), side = DeskBlock.toWorld(facing, 16, 0, 0).subtract(socket);
            final double at = toward.subtract(socket).dot(side) * 16, own = shape.a.subtract(socket).dot(side) * 16;
            final double x = ComputerBlockEntity.pieceOn(cable) == Piece.MOUSE || ComputerBlockEntity.pieceOn(cable) != Piece.KEYBOARD && at < 8 ? 0.45 : 15.55;
            points.add(DeskBlock.toWorld(facing, own, Math.max(0.5, shape.a.y * 16 - 1.2), from.back() + 1.8));
            points.add(DeskBlock.toWorld(facing, x, 0.5, from.back() + 1.2));
            points.add(DeskBlock.toWorld(facing, x, 0.5, from.front() - 0.3));
            way = start.way().scale(-1);
        } else if (!pins.isEmpty()) points.add(shape.a1.add(start.way().scale(0.1)));
        points.addAll(pins);
        shape.line = smooth(points);
        if (!pins.isEmpty() && shape.line.size() > 1) way = shape.line.getLast().subtract(shape.line.get(shape.line.size() - 2)).normalize();
        hang(from.getLevel(), corner, shape.line, way, shape.b1, end.way(), in, look.smallEnd && pins.isEmpty());
        shape.rings = rings(shape.line, look.thick / 16);
        shape.light = new int[shape.line.size()];
        for (int i = 0; i < shape.light.length; i++) shape.light[i] = lightAt(from.getLevel(), shape.line.get(i).add(corner));
        return shape;
    }

    private static Direction facing(CabledBlockEntity from) {
        final BlockState state = from.getBlockState();
        return state.getValue(state.hasProperty(DeskBlock.FACING) ? DeskBlock.FACING : HubBlock.FACING);
    }

    /** Whether the case itself is between its sockets and where the cable goes. */
    private static boolean around(CabledBlockEntity from, int cable, Vec3 toward) {
        if (ComputerBlockEntity.pieceOn(cable) == Piece.MONITOR && from.kindOf(cable) == CableItem.Kind.DISPLAY && from.getBlockPos().equals(from.cable(cable))) return false; // It stands on top.
        final Direction facing = facing(from);
        final Vec3 back = Vec3.atLowerCornerOf(facing.getOpposite().getNormal());
        return toward.subtract(DeskBlock.toWorld(facing, 8, 0, 0)).dot(back) < from.back() / 16 - 0.35;
    }

    /** Rounds off the corners between straight pieces. */
    private static List<Vec3> smooth(List<Vec3> points) {
        final List<Vec3> line = new ArrayList<>(List.of(points.getFirst()));
        for (int i = 1; i < points.size() - 1; i++) {
            final Vec3 p = points.get(i), before = points.get(i - 1).subtract(p), after = points.get(i + 1).subtract(p);
            final double r = Math.min(ROUND, Math.min(before.length(), after.length()) * 0.48);
            if (r < 1e-4 || before.normalize().dot(after.normalize()) < -0.999) {
                add(line, p);
                continue;
            }
            final Vec3 a = p.add(before.normalize().scale(r)), b = p.add(after.normalize().scale(r));
            for (int s = 0; s <= BEND; s++) {
                final double t = s / (double) BEND;
                add(line, a.lerp(p, t).lerp(p.lerp(b, t), t));
            }
        }
        if (points.size() > 1) add(line, points.getLast());
        return line;
    }

    private static void add(List<Vec3> line, Vec3 point) {
        if (line.getLast().distanceToSqr(point) > 1e-6) line.add(point);
    }

    /** The last piece hangs between where the cable is and the plug. */
    private static void hang(Level level, Vec3 corner, List<Vec3> line, Vec3 way, Vec3 to, Vec3 toWay, double in, boolean straight) {
        final Vec3 from = line.getLast();
        final double distance = from.distanceTo(to);
        if (straight && distance < 0.8) {
            add(line, to);
            return;
        }
        final double reach = Mth.clamp(distance * 0.45, 0.1, 1.2), sag = distance < 0.8 ? 0 : Math.min(0.05 + distance * 0.12, 1) * in;
        final Vec3 c1 = from.add(way.scale(reach)).add(0, -sag, 0), c2 = to.add(toWay.scale(reach)).add(0, -sag, 0);
        final int steps = Mth.clamp((int) (distance * 12), 10, HANG * 2);
        for (int i = 1; i <= steps; i++) {
            final double s = i / (double) steps, r = 1 - s;
            final Vec3 point = from.scale(r * r * r).add(c1.scale(3 * r * r * s)).add(c2.scale(3 * r * s * s)).add(to.scale(s * s * s));
            final Vec3 free = i == steps ? point : above(level, corner, point);
            if (Math.abs(free.y - point.y) > 0.05 && line.getLast().y < free.y - 0.1) add(line, new Vec3(line.getLast().x, free.y, line.getLast().z)); // Up the side of a block, then over its edge.
            add(line, free);
        }
    }

    /** Cables lie on blocks instead of going through them. */
    private static Vec3 above(Level level, Vec3 corner, Vec3 point) {
        final Vec3 at = point.add(corner);
        final BlockPos pos = BlockPos.containing(at);
        if (level.getBlockEntity(pos) instanceof CabledBlockEntity) return point; // The plugs are in there.
        final VoxelShape shape = level.getBlockState(pos).getCollisionShape(level, pos);
        if (shape.isEmpty() || !shape.bounds().move(pos).contains(at)) return point;
        return new Vec3(point.x, pos.getY() + shape.max(Direction.Axis.Y) + CableRoute.LIFT - corner.y, point.z);
    }

    // ---------------------------------------------------------------- the tube

    /** The way outwards at every corner of every ring. Each ring turns as little as possible from the one before, so nothing twists. */
    private static Vec3[][] rings(List<Vec3> line, double radius) {
        final Vec3[][] rings = new Vec3[line.size()][SIDES];
        Vec3 up = null;
        for (int i = 0; i < line.size(); i++) {
            final Vec3 along = line.get(Math.min(i + 1, line.size() - 1)).subtract(line.get(Math.max(i - 1, 0))).normalize();
            if (up == null) up = Math.abs(along.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
            up = up.subtract(along.scale(up.dot(along)));
            up = up.lengthSqr() < 1e-6 ? new Vec3(along.y, along.z, along.x).cross(along).normalize() : up.normalize();
            final Vec3 side = along.cross(up);
            for (int j = 0; j < SIDES; j++) {
                final double angle = Math.PI * 2 * j / SIDES;
                rings[i][j] = up.scale(Math.cos(angle) * radius).add(side.scale(Math.sin(angle) * radius));
            }
        }
        return rings;
    }

    private static void tube(PoseStack.Pose pose, VertexConsumer out, Vec3[][] rings, List<Vec3> line, int rgb, int[] light) {
        for (int i = 0; i + 1 < rings.length; i++) {
            for (int j = 0; j < SIDES; j++) {
                final int k = (j + 1) % SIDES;
                Shapes3d.vertex(pose, out, line.get(i), rings[i][j], rgb, light[i]);
                Shapes3d.vertex(pose, out, line.get(i), rings[i][k], rgb, light[i]);
                Shapes3d.vertex(pose, out, line.get(i + 1), rings[i + 1][k], rgb, light[i + 1]);
                Shapes3d.vertex(pose, out, line.get(i + 1), rings[i + 1][j], rgb, light[i + 1]);
            }
        }
    }

    private static int lightAt(Level level, Vec3 at) {
        return LevelRenderer.getLightColor(level, BlockPos.containing(at));
    }

    static AABB bounds(CabledBlockEntity from) {
        AABB box = new AABB(from.getBlockPos());
        for (int i = 0; i < from.sockets(); i++) {
            if (from.cable(i) == null) continue;
            box = box.minmax(new AABB(from.cable(i)).inflate(1));
            if (from.route(i) != null) for (CableRoute.Pin pin : from.route(i).pins()) box = box.minmax(AABB.ofSize(pin.at(), 0.5, 0.5, 0.5));
        }
        return box;
    }

    // ---------------------------------------------------------------- the cable in the player's hand

    /** Shows where a cable goes while it is being laid. */
    static void onRender(RenderLevelStageEvent event) {
        final Minecraft game = Minecraft.getInstance();
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES || game.player == null) return;
        final ItemStack stack = game.player.getMainHandItem();
        final CableItem.End start = stack.get(AtRf.CABLE_START);
        if (start == null || !(stack.getItem() instanceof CableItem item) || start.at().dimension() != game.level.dimension() || !start.at().pos().closerThan(game.player.blockPosition(), 64)) return;
        final HitResult hit = game.hitResult;
        final float partial = event.getPartialTick().getGameTimeDeltaPartialTick(true);
        final Vec3 to = hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK
                ? hit.getLocation().add(Vec3.atLowerCornerOf(block.getDirection().getNormal()).scale(CableRoute.LIFT))
                : game.player.getEyePosition(partial).add(game.player.getViewVector(partial).scale(1.6)).add(0, -0.3, 0);
        final CableRoute route = stack.getOrDefault(AtRf.CABLE_ROUTE, CableRoute.HANGING);
        final Vec3 origin = Vec3.atLowerCornerOf(start.at().pos());
        final List<Vec3> points = new ArrayList<>(List.of(new Vec3(0.5, 0.25, 0.5)));
        for (CableRoute.Pin pin : route.pins()) points.add(pin.at().subtract(origin));
        final List<Vec3> line = smooth(points);
        final Vec3 end = to.subtract(origin), way = end.subtract(line.getLast()).normalize();
        if (end.distanceTo(line.getLast()) < 0.05) return;
        hang(game.level, origin, line, way, end, way.scale(-1), 1, false);
        if (line.size() < 2) return;

        final Look look = Look.of(item.kind, ComputerBlockEntity.KEYBOARD);
        final Vec3 camera = event.getCamera().getPosition();
        final PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(origin.x - camera.x, origin.y - camera.y, origin.z - camera.z);
        final int[] light = new int[line.size()];
        for (int i = 0; i < light.length; i++) light[i] = lightAt(game.level, line.get(i).add(origin));
        final var buffers = game.renderBuffers().bufferSource();
        final VertexConsumer out = buffers.getBuffer(RenderType.entitySolid(DeskRenderer.WHITE));
        tube(pose.last(), out, rings(line, look.thick / 16), line, look.color, light);
        pins(pose.last(), out, route, start.at().pos(), look, light[light.length - 1]);
        buffers.endBatch(RenderType.entitySolid(DeskRenderer.WHITE));
        pose.popPose();
    }
}
