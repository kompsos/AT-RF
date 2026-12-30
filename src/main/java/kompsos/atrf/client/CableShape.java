package kompsos.atrf.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import kompsos.atrf.AtRf;
import kompsos.atrf.block.CableItem;
import kompsos.atrf.block.CablePath;
import kompsos.atrf.block.CableRoute;
import kompsos.atrf.block.CabledBlockEntity;
import kompsos.atrf.block.ComputerBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/** Draws cables as thin square bars that turn around sharp corners, with a plug on both ends. See {@link CablePath} for the way they take. */
final class CableShape {
    private static final int PLUG_TICKS = 10, KEEP_TICKS = 20;
    /** How far a plug comes in from. In blocks. */
    private static final double SLIDE = 2 / 16.0;
    private static final int METAL = 0x9FA3AA, PIN = 0xE3E1D8;

    /** Colors and sizes, in model units. Thick, wide and high count from the middle. */
    private record Look(double thick, double wide, double high, double length, int color, int plugColor) {
        static Look of(CableItem.Kind kind, int cable) {
            return switch (kind) {
                case SERIAL -> new Look(0.4, 1, 0.5, 1.4, 0x3C3D45, METAL);
                case DISPLAY -> new Look(0.4, 0.9, 0.5, 1.4, 0x55565C, 0x2F5FA8);
                case PERIPHERAL -> new Look(0.28, 0.45, 0.45, 1.1, 0xB5B2A3, cable == ComputerBlockEntity.MOUSE ? 0x4FA66A : 0x8A5FC0);
                case NETWORK -> new Look(0.32, 0.5, 0.42, 1.1, 0x4E7FC4, 0xD7E3EE);
                case PHONE -> new Look(0.25, 0.4, 0.35, 0.9, 0xD8D4C4, 0xE8EEF0);
                case ANTENNA -> new Look(0.38, 0.55, 0.55, 1.1, 0x26272C, 0xD6C27A);
                case AUDIO -> new Look(0.26, 0.4, 0.4, 1.1, 0x2C2D33, 0xC9553C);
                case USB -> new Look(0.28, 0.55, 0.3, 1.2, 0xD9D7CC, 0xB9BDC6);
                case VIDEO -> new Look(0.32, 0.45, 0.45, 1.1, 0x26282E, 0xE8C832);
            };
        }
    }

    /** A piece of a cable between two corners, in the space of its block. The ways are unit steps, and those before and after are null at an end. */
    private record Leg(Vec3 a, Vec3 b, Vec3 way, Vec3 before, Vec3 after, int[] light) {}

    /** A finished cable. */
    private static final class Shape {
        List<Leg> legs;
        CableRoute.Plug from, to;
        double fromLength, toLength;
        long until;
        AABB bounds;
        CablePath.Way way;
        CableRoute route;
        Map<BlockPos, BlockState> around;
        LongOpenHashSet dots;
    }

    /** Everything that has drawn a cable, to keep cables beside each other instead of inside each other. */
    private static final Set<CabledBlockEntity> OWNERS = Collections.newSetFromMap(new WeakHashMap<>());

    private CableShape() {}

    /** Draws all cables that a block owns. The pose is that of the block. */
    static void draw(CabledBlockEntity from, float partial, PoseStack stack, MultiBufferSource buffers) {
        if (from.getLevel() == null) return;
        for (int i = 0; i < from.sockets(); i++) {
            if (!from.owns(i)) continue;
            final CableRoute.Plug start = from.plug(i), end = from.farEnd(i);
            if (end == null) continue;
            final long now = from.getLevel().getGameTime();
            final Look look = Look.of(from.kindOf(i), i);
            final boolean moving = from.plugTicks[i] <= PLUG_TICKS;
            Shape shape = from.shapes[i] instanceof Shape made ? made : null;
            if (shape == null || !shape.from.equals(start) || !shape.to.equals(end) || !java.util.Objects.equals(shape.route, from.route(i)) || shape.until <= now && changed(from.getLevel(), shape)) {
                shape = find(from, i, look, start, end);
                from.shapes[i] = shape;
                OWNERS.add(from);
            }
            // The plugs slide the last bit into their sockets.
            final double t = Math.min(from.plugTicks[i] + partial, PLUG_TICKS) / PLUG_TICKS, out = moving ? (1 - t) * (1 - t) * SLIDE : 0;
            final Vec3 corner = Vec3.atLowerCornerOf(from.getBlockPos()), a = start.at().subtract(corner).add(start.way().scale(out)), b = end.at().subtract(corner).add(end.way().scale(out));
            if (shape.legs == null || shape.until <= now || moving) {
                shape.legs = legs(from.getLevel(), corner, look, shape.way.corners(), a.add(start.way().scale(shape.fromLength)), start.way(), b.add(end.way().scale(shape.toLength)), end.way(), out);
                shape.until = moving ? now : now + KEEP_TICKS;
            }
            final PoseStack.Pose pose = stack.last();
            final VertexConsumer solid = buffers.getBuffer(RenderType.entitySolid(DeskRenderer.WHITE));
            for (Leg leg : shape.legs) leg(pose, solid, leg, look.thick / 16, look.color);
            plug(pose, solid, a, start.way(), shape.fromLength, look, shape.legs.getFirst().light[0]);
            plug(pose, solid, b, end.way(), shape.toLength, look, shape.legs.getLast().light[shape.legs.getLast().light.length - 1]);
            if (from.route(i) != null && from.route(i).byHand()) pins(pose, solid, from.route(i), from.getBlockPos(), look, shape.legs.get(shape.legs.size() / 2).light[0]);
        }
    }

    private static boolean changed(Level level, Shape shape) {
        for (var entry : shape.around.entrySet()) if (level.getBlockState(entry.getKey()) != entry.getValue()) return true;
        return false;
    }

    /** Adds where a cable and its plugs are. */
    private static void take(LongOpenHashSet taken, CabledBlockEntity other, int cable) {
        if (other.shapes[cable] instanceof Shape shape) taken.addAll(shape.dots);
        CablePath.plug(taken, other.plug(cable));
        final CableRoute.Plug end = other.farEnd(cable);
        if (end != null) CablePath.plug(taken, end);
    }

    private static Shape find(CabledBlockEntity from, int cable, Look look, CableRoute.Plug start, CableRoute.Plug end) {
        final LongOpenHashSet taken = new LongOpenHashSet();
        for (CabledBlockEntity other : OWNERS) {
            if (other.isRemoved() || other.getLevel() != from.getLevel() || !other.getBlockPos().closerThan(from.getBlockPos(), 96)) continue;
            for (int i = 0; i < other.sockets(); i++) if (other.owns(i) && (other != from || i != cable)) take(taken, other, i);
        }
        if (!OWNERS.contains(from)) for (int i = 0; i < from.sockets(); i++) if (from.owns(i) && i != cable) take(taken, from, i);
        final CablePath path = new CablePath(from.getLevel(), taken);
        final Shape shape = new Shape();
        shape.from = start;
        shape.to = end;
        shape.route = from.route(cable);
        shape.fromLength = path.room(start, look.length / 16);
        shape.toLength = path.room(end, look.length / 16);
        shape.way = path.find(start, shape.fromLength, end, shape.toLength, shape.route == null ? List.of() : shape.route.points());
        shape.around = path.around(shape.way);
        shape.dots = CablePath.dots(shape.way);
        AABB bounds = new AABB(start.at(), end.at());
        for (Vec3 at : shape.way.corners()) bounds = bounds.minmax(new AABB(at, at));
        shape.bounds = bounds.inflate(0.1);
        return shape;
    }

    // ---------------------------------------------------------------- the bars

    /**
     * The straight pieces of a cable. The way goes through the middles of dots, but sockets can be anywhere. So up to its first turn
     * a cable stays exactly in line with the socket, and after its last turn with the one on the other end.
     */
    private static List<Leg> legs(Level level, Vec3 corner, Look look, List<Vec3> way, Vec3 a, Vec3 aWay, Vec3 b, Vec3 bWay, double slide) {
        final List<double[]> points = new ArrayList<>();
        final List<Vec3> ways = new ArrayList<>();
        final double down = (0.5 - look.thick) / 16; // It lies on the floor.
        points.add(numbers(a));
        ways.add(aWay);
        for (int i = 0; i < way.size(); i++) {
            points.add(numbers(way.get(i).subtract(corner).add(0, -down, 0)));
            if (i > 0) ways.add(unit(way.get(i).subtract(way.get(i - 1))));
        }
        points.add(numbers(b));
        ways.add(bWay.scale(-1));
        final int count = ways.size();
        final double[] first = points.getFirst(), last = points.getLast();
        for (int c = 0; c < 3; c++) {
            int from = -1, to = -1, second = -1, longest = 0;
            for (int i = 0; i < count; i++) {
                if (Math.abs(axis(ways.get(i), c)) > 0.01) {
                    if (from < 0) from = i;
                    else if (second < 0) second = i;
                    to = i;
                }
                if (distance(points.get(i), points.get(i + 1)) > distance(points.get(longest), points.get(longest + 1))) longest = i;
            }
            if (from < 0) from = to = longest;
            for (int i = 1; i <= from; i++) points.get(i)[c] = first[c];
            for (int i = count - 1; i > to; i--) points.get(i)[c] = last[c];
            if (slide > 0 && from == 0 && second > 0) for (int i = 1; i <= second; i++) points.get(i)[c] += axis(aWay, c) * slide;
        }
        for (int i = count - 1; i > 0; i--) { // Straight on
            if (ways.get(i).distanceToSqr(ways.get(i - 1)) > 1e-6) continue;
            points.remove(i);
            ways.remove(i);
        }
        final List<Leg> legs = new ArrayList<>();
        for (int i = 0; i < ways.size(); i++) {
            final Vec3 p = point(points.get(i)), q = point(points.get(i + 1));
            final int parts = Math.max(1, (int) Math.ceil(p.distanceTo(q)));
            final int[] light = new int[parts + 1];
            for (int j = 0; j <= parts; j++) light[j] = LevelRenderer.getLightColor(level, BlockPos.containing(p.lerp(q, j / (double) parts).add(corner)));
            legs.add(new Leg(p, q, ways.get(i), i == 0 ? null : ways.get(i - 1), i == ways.size() - 1 ? null : ways.get(i + 1), light));
        }
        return legs;
    }

    private static double[] numbers(Vec3 v) {
        return new double[]{v.x, v.y, v.z};
    }

    private static Vec3 point(double[] p) {
        return new Vec3(p[0], p[1], p[2]);
    }

    private static double axis(Vec3 v, int c) {
        return c == 0 ? v.x : c == 1 ? v.y : v.z;
    }

    private static double distance(double[] a, double[] b) {
        return point(a).distanceTo(point(b));
    }

    /** The straight way that this points in. */
    private static Vec3 unit(Vec3 v) {
        final double x = Math.abs(v.x), y = Math.abs(v.y), z = Math.abs(v.z);
        return x >= y && x >= z ? new Vec3(Math.signum(v.x), 0, 0) : y >= z ? new Vec3(0, Math.signum(v.y), 0) : new Vec3(0, 0, Math.signum(v.z));
    }

    /** One straight piece. Its ends are cut at an angle, so that it meets the next one without a gap. */
    private static void leg(PoseStack.Pose pose, VertexConsumer out, Leg leg, double thick, int rgb) {
        final Vec3 u = (Math.abs(leg.way.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)), v = leg.way.cross(u).normalize();
        final Vec3[] around = {u.add(v), u.subtract(v), u.add(v).scale(-1), v.subtract(u)};
        final Vec3[] a = new Vec3[4], b = new Vec3[4];
        for (int i = 0; i < 4; i++) {
            final Vec3 side = around[i].scale(thick);
            a[i] = leg.a.add(side).add(leg.way.scale(leg.before == null ? 0 : cut(leg.before, leg.way, -side.dot(leg.before))));
            b[i] = leg.b.add(side).add(leg.way.scale(leg.after == null ? 0 : cut(leg.after, leg.way, side.dot(leg.after))));
        }
        final int parts = leg.light.length - 1;
        for (int i = 0; i < 4; i++) {
            final int k = (i + 1) % 4;
            final Vec3 normal = around[i].add(around[k]).scale(0.5);
            for (int j = 0; j < parts; j++) {
                final double s = j / (double) parts, t = (j + 1) / (double) parts;
                Shapes3d.flat(pose, out, a[i].lerp(b[i], s), normal, rgb, leg.light[j]);
                Shapes3d.flat(pose, out, a[i].lerp(b[i], t), normal, rgb, leg.light[j + 1]);
                Shapes3d.flat(pose, out, a[k].lerp(b[k], t), normal, rgb, leg.light[j + 1]);
                Shapes3d.flat(pose, out, a[k].lerp(b[k], s), normal, rgb, leg.light[j]);
            }
        }
    }

    /** How far to move a corner for a cut halfway between two pieces. Behind a turned monitor they don't meet at a right angle, so there they simply overlap. */
    private static double cut(Vec3 other, Vec3 way, double right) {
        return Math.abs(other.dot(way)) < 1e-4 ? right : 0;
    }

    /** A plug that is in its socket: most of it is hidden there. A thinner part holds the cable. */
    private static void plug(PoseStack.Pose pose, VertexConsumer out, Vec3 at, Vec3 way, double length, Look look, int light) {
        final Vec3 side = way.y > 0.9 || way.y < -0.9 ? new Vec3(1, 0, 0) : way.cross(new Vec3(0, 1, 0)).normalize(), in = at.subtract(way.scale(0.4 / 16));
        final double head = length > 0.8 / 16 ? length * 0.62 : length;
        Shapes3d.bar(pose, out, in, at.add(way.scale(head)), side, look.wide / 16, look.high / 16, look.plugColor, light);
        if (head < length) Shapes3d.bar(pose, out, at.add(way.scale(head)), at.add(way.scale(length)), side, Math.min(look.wide, look.thick + 0.12) / 16, Math.min(look.high, look.thick + 0.1) / 16, look.color, light);
    }

    /** The clips a player fixed a cable with. */
    private static void pins(PoseStack.Pose pose, VertexConsumer out, CableRoute route, BlockPos origin, Look look, int light) {
        final Vec3 corner = Vec3.atLowerCornerOf(origin);
        for (CableRoute.Pin pin : route.pins()) {
            if (pin.side().isEmpty()) continue;
            final Vec3 away = Vec3.atLowerCornerOf(pin.side().get().getNormal()), at = pin.at().subtract(corner).subtract(away.scale(CableRoute.LIFT));
            final double x = (Math.floor(pin.at().x * 16) + 0.5) / 16 - corner.x, y = (Math.floor(pin.at().y * 16) + 0.5) / 16 - corner.y, z = (Math.floor(pin.at().z * 16) + 0.5) / 16 - corner.z;
            final Vec3 foot = new Vec3(away.x != 0 ? at.x : x, away.y != 0 ? at.y : y, away.z != 0 ? at.z : z);
            Shapes3d.segment(pose, out, foot, foot.add(away.scale((look.thick * 2 + 0.2) / 16)), (look.thick + 0.25) / 16, PIN, light);
        }
    }

    static AABB bounds(CabledBlockEntity from) {
        AABB box = new AABB(from.getBlockPos());
        for (int i = 0; i < from.sockets(); i++) {
            if (from.cable(i) == null) continue;
            box = box.minmax(new AABB(from.cable(i)).inflate(1));
            if (from.shapes[i] instanceof Shape shape) box = box.minmax(shape.bounds);
        }
        return box;
    }

    // ---------------------------------------------------------------- the cable in the player's hand

    /** The last one that was worked out: for this start and end, at this time. */
    private static BlockPos heldFrom = BlockPos.ZERO, heldTo = BlockPos.ZERO;
    private static CableRoute heldRoute;
    private static long heldAt;
    private static List<Leg> heldLegs;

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
        final CableRoute route = stack.getOrDefault(AtRf.CABLE_ROUTE, CableRoute.AUTOMATIC);
        final BlockPos from = start.at().pos();
        final Vec3 origin = Vec3.atLowerCornerOf(from);
        final BlockPos dot = BlockPos.containing(to.scale(16));
        final Look look = Look.of(item.kind, ComputerBlockEntity.KEYBOARD);
        final long now = game.level.getGameTime();
        if (heldLegs == null || !from.equals(heldFrom) || !route.equals(heldRoute) || now != heldAt && !dot.equals(heldTo)) {
            final var shape = game.level.getBlockState(from).getShape(game.level, from);
            final Vec3 up = new Vec3(0, 1, 0), top = origin.add(0.5, shape.isEmpty() ? 0.5 : shape.max(net.minecraft.core.Direction.Axis.Y), 0.5);
            final CableRoute.Plug a = new CableRoute.Plug(top, up), b = new CableRoute.Plug(to, up);
            final CablePath path = new CablePath(game.level, new LongOpenHashSet());
            final List<Vec3> corners = path.find(a, 0, b, 0, route.points()).corners();
            heldLegs = corners.size() < 2 ? List.of() : legs(game.level, origin, look, corners, top.subtract(origin), up, corners.getLast().subtract(origin), unit(corners.get(corners.size() - 2).subtract(corners.getLast())), 0);
            heldFrom = from;
            heldRoute = route;
            heldTo = dot;
            heldAt = now;
        }
        final Vec3 camera = event.getCamera().getPosition();
        final PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(origin.x - camera.x, origin.y - camera.y, origin.z - camera.z);
        final var buffers = game.renderBuffers().bufferSource();
        final VertexConsumer out = buffers.getBuffer(RenderType.entitySolid(DeskRenderer.WHITE));
        for (Leg leg : heldLegs) leg(pose.last(), out, leg, look.thick / 16, look.color);
        pins(pose.last(), out, route, from, look, heldLegs.isEmpty() ? Shapes3d.GLOW : heldLegs.getLast().light[0]);
        buffers.endBatch(RenderType.entitySolid(DeskRenderer.WHITE));
        pose.popPose();
    }
}
