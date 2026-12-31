package kompsos.atrf.radio;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * What a camera in the world sees. It follows a ray for every dot, without a graphics card and without anyone being there,
 * so it also works on a server. The constructor runs on the thread of the game, and {@link #look} on another one.
 */
public final class Eye {
    /** One rectangle of a block. The corner is its top left one, and right and down are its sides. */
    public record Face(Vector3f corner, Vector3f right, Vector3f down, Vector3f out, int[] dots, int wide, float u, float v, float ru, float rv, float du, float dv, int tint) {
        public static Face of(Vector3f corner, Vector3f right, Vector3f down, int[] dots, int wide, float u, float v, float ru, float rv, float du, float dv, int tint) {
            return new Face(corner, right, down, new Vector3f(down).cross(right).normalize(), dots, wide, u, v, ru, rv, du, dv, tint);
        }
    }

    private static final Face[] NOTHING = {};
    private static final double FAR = 80, CLEAR = 45;
    private static final int CHUNKS = 5;
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(task -> {
        final Thread thread = new Thread(task, "AT/RF cameras");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    });

    /** How blocks look. The client puts them here when the world runs in the same game. */
    public static final Map<BlockState, Face[]> LOOKS = new ConcurrentHashMap<>();
    /** Asks the client for one of them. Null on a server, which has no pictures of blocks. */
    public static Consumer<BlockState> wanted;

    /** What a player wears, 64 by 64 dots. */
    public record Skin(int[] dots, boolean slim) {}

    /** The skins of players. The client puts them here, too. */
    public static final Map<UUID, Skin> SKINS = new ConcurrentHashMap<>();
    /** Asks the client for one of them. Null on a server. */
    public static Consumer<UUID> wantedSkin;

    /**
     * A box of a creature, with the middle of the creature's feet at zero and its front to the south.
     *
     * @param skin null for a plain color. Otherwise the box has its picture at u and v, for a box of the size w, h and d
     */
    private record Box(double x0, double y0, double z0, double x1, double y1, double z1, int color, int[] skin, int u, int v, int w, int h, int d) {
        Box(double x0, double y0, double z0, double x1, double y1, double z1, int color) {
            this(x0, y0, z0, x1, y1, z1, color, null, 0, 0, 0, 0, 0);
        }

        /** The dot where something meets this box. The side is 0 for the sides, 1 for the top or bottom, and 2 for the front or back. */
        int dot(int side, boolean first, double x, double y, double z) {
            if (skin == null) return 0xFF000000 | color;
            final double a = (x - x0) / (x1 - x0), b = (y1 - y) / (y1 - y0), c = (z - z0) / (z1 - z0);
            final int du = switch (side) {
                case 0 -> first ? part(c, d) : d + w + part(1 - c, d);
                case 1 -> (first ? d + w : d) + part(a, w);
                default -> first ? d * 2 + w + part(1 - a, w) : d + part(a, w);
            };
            return skin[(v + (side == 1 ? part(c, d) : d + part(b, h))) * 64 + u + du];
        }

        private static int part(double at, int size) {
            return Math.clamp((int) (at * size), 0, size - 1);
        }
    }

    private record Body(double x, double y, double z, double sin, double cos, double wide, double tall, double light, List<Box> boxes) {}

    private final ServerLevel level;
    private final Vec3 at;
    private final BlockPos own;
    private final double yaw, pitch, zoom;
    private final int left, front, bottom;
    private final LevelChunkSection[][] chunks = new LevelChunkSection[(CHUNKS * 2 + 1) * (CHUNKS * 2 + 1)][];
    private final List<Body> bodies = new ArrayList<>();
    private final double day, ambient;
    private final int zenith, horizon;

    /** @param view how wide it sees, in degrees */
    public Eye(ServerLevel level, BlockPos own, Vec3 at, double yaw, double pitch, double view) {
        this.level = level;
        this.own = own;
        this.at = at;
        this.yaw = Math.toRadians(yaw);
        this.pitch = Math.toRadians(pitch);
        zoom = Math.tan(Math.toRadians(view / 2));
        left = SectionPos.blockToSectionCoord(at.x) - CHUNKS;
        front = SectionPos.blockToSectionCoord(at.z) - CHUNKS;
        bottom = level.getMinSection();
        for (int i = 0; i < chunks.length; i++) {
            final LevelChunk chunk = level.getChunkSource().getChunkNow(left + i % (CHUNKS * 2 + 1), front + i / (CHUNKS * 2 + 1));
            if (chunk != null) chunks[i] = chunk.getSections();
        }
        ambient = level.dimensionType().ambientLight();
        if (level.dimensionType().hasSkyLight() && !level.dimensionType().hasFixedTime()) {
            day = Mth.clamp(Math.cos(level.getTimeOfDay(1) * Math.PI * 2) * 2 + 0.5, 0, 1) * (1 - level.getRainLevel(1) * 0.3);
            zenith = mix(0x05060C, 0x78A7FF, day);
            horizon = mix(0x0C0E18, 0xC0D8FF, day);
        } else {
            day = 0;
            zenith = horizon = level.getBiome(own).value().getFogColor();
        }
        for (Entity entity : level.getEntities((Entity) null, new AABB(at, at).inflate(48), e -> e instanceof LivingEntity && !e.isInvisible() && !e.isSpectator())) bodies.add(body((LivingEntity) entity));
    }

    /** Makes the picture elsewhere and hands it over there. Null when something went wrong on the way. */
    public void look(Consumer<Picture> done) {
        WORKER.execute(() -> {
            Picture picture = null;
            try {
                picture = draw();
            } catch (RuntimeException e) {
                // The world changes while this reads it. The next picture will be fine.
            }
            done.accept(picture);
        });
    }

    private static int mix(int a, int b, double part) {
        int c = 0;
        for (int s = 0; s <= 16; s += 8) c |= (int) ((a >> s & 255) + ((b >> s & 255) - (a >> s & 255)) * part) << s;
        return c;
    }

    // ---------------------------------------------------------------- creatures

    private Body body(LivingEntity entity) {
        final double wide = entity.getBbWidth(), tall = entity.getBbHeight(), step = Math.sin(entity.walkDist * 3) * Math.min(1, entity.getDeltaMovement().horizontalDistance() * 12) * tall * 0.12;
        final SpawnEggItem egg = SpawnEggItem.byId(entity.getType());
        final int skin = egg == null ? 0x9A8C7C : egg.getColor(0) & 0xFFFFFF, spots = egg == null ? 0x5A5048 : egg.getColor(1) & 0xFFFFFF;
        final List<Box> boxes = new ArrayList<>();
        final Skin worn = entity instanceof Player ? SKINS.get(entity.getUUID()) : null;
        if (entity instanceof Player && wantedSkin != null) wantedSkin.accept(entity.getUUID());
        if (worn != null) {
            final double u = tall / 32, o = 0.3 * u, arm = worn.slim ? 3 : 4;
            for (int layer = 0; layer < 2; layer++) {
                final double m = o * layer;
                boxes.add(new Box(-4 * u - m, 24 * u - m, -4 * u - m, 4 * u + m, 32 * u + m, 4 * u + m, 0, worn.dots, layer * 32, 0, 8, 8, 8));
                boxes.add(new Box(-4 * u - m, 12 * u - m, -2 * u - m, 4 * u + m, 24 * u + m, 2 * u + m, 0, worn.dots, 16, 16 + layer * 16, 8, 12, 4));
                for (int side = -1; side <= 1; side += 2) {
                    final double x = side < 0 ? -(4 + arm) * u : 4 * u, swing = step * side;
                    boxes.add(new Box(x - m, 12 * u - m, -2 * u - swing - m, x + arm * u + m, 24 * u + m, 2 * u - swing + m, 0, worn.dots, side < 0 ? 40 : 32 + layer * 16, side < 0 ? 16 + layer * 16 : 48, (int) arm, 12, 4));
                    boxes.add(new Box((side * 2 - 2) * u - m, -m, -2 * u + swing - m, (side * 2 + 2) * u + m, 12 * u + m, 2 * u + swing + m, 0, worn.dots, side < 0 ? 0 : 16 - layer * 16, side < 0 ? 16 + layer * 16 : 48, 4, 12, 4));
                }
            }
        } else if (entity instanceof Player || tall > wide * 2.4) {
            final boolean player = entity instanceof Player, arms = entity.getType() != EntityType.CREEPER;
            final double u = tall / 32, legs = arms ? 12 * u : 6 * u;
            final int face = player ? 0xC09070 : skin, shirt = player ? 0x00A8A8 : mix(skin, spots, 0.3), pants = player ? 0x3A3A9A : mix(skin, 0, 0.3), arm = player ? 0xB48464 : skin;
            boxes.add(new Box(-4 * u, 24 * u, -4 * u, 4 * u, 32 * u, 4 * u, face));
            boxes.add(new Box(-4.2 * u, player ? 29.5 * u : 31.8 * u, -4.2 * u, 4.2 * u, 32.2 * u, 4.2 * u, player ? 0x3A281A : spots));
            boxes.add(new Box(-4.2 * u, 24 * u, -4.2 * u, 4.2 * u, 31 * u, player ? -1 * u : -4.1 * u, player ? 0x3A281A : spots));
            for (int side = -1; side <= 1; side += 2) boxes.add(new Box(side * 2 * u - u, 27 * u, 3.9 * u, side * 2 * u + u, 28.2 * u, 4.1 * u, player ? 0x4A3A9A : 0x101010));
            boxes.add(new Box(-4 * u, legs, -2 * u, 4 * u, 24 * u, 2 * u, shirt));
            for (int side = -1; side <= 1; side += 2) {
                final double x = side * 6 * u, swing = step * side;
                if (arms) boxes.add(new Box(x - 2 * u, 12 * u, -2 * u - swing, x + 2 * u, 24 * u, 2 * u - swing, arm));
                boxes.add(new Box(side * 2 * u - 2 * u, 0, -2 * u + swing, side * 2 * u + 2 * u, legs, 2 * u + swing, pants));
            }
        } else {
            final double w = wide / 2, leg = tall * (entity.getType() == EntityType.SLIME ? 0 : 0.4), top = tall * 0.85;
            boxes.add(new Box(-w * 0.75, leg, -w * 1.1, w * 0.75, top, w * 0.9, skin));
            boxes.add(new Box(-w * 0.77, leg + (top - leg) * 0.35, -w * 0.5, w * 0.77, top + 0.01, w * 0.2, mix(skin, spots, 0.7)));
            boxes.add(new Box(-w * 0.45, tall * 0.6, w * 0.9, w * 0.45, tall, w * 1.6, mix(skin, spots, 0.15)));
            for (int side = -1; side <= 1; side += 2) {
                boxes.add(new Box(side * w * 0.3 - w * 0.08, tall * 0.8, w * 1.58, side * w * 0.3 + w * 0.08, tall * 0.88, w * 1.63, 0x101010));
                for (int end = -1; end <= 1; end += 2) boxes.add(new Box(side * w * 0.5 - w * 0.22, 0, end * w * 0.7 - w * 0.22 + step * side * end, side * w * 0.5 + w * 0.22, leg, end * w * 0.7 + w * 0.22 + step * side * end, mix(skin, 0, 0.15)));
            }
        }
        final double turn = Math.toRadians(entity.yBodyRot);
        return new Body(entity.getX(), entity.getY(), entity.getZ(), Math.sin(turn), Math.cos(turn), Math.max(wide, tall * 0.55) * 1.2, tall * 1.02, light(BlockPos.containing(entity.getEyePosition())), boxes);
    }

    // ---------------------------------------------------------------- blocks

    private BlockState state(int x, int y, int z) {
        final int cx = (x >> 4) - left, cz = (z >> 4) - front, cy = (y >> 4) - bottom;
        if (cx < 0 || cz < 0 || cx > CHUNKS * 2 || cz > CHUNKS * 2) return null;
        final LevelChunkSection[] chunk = chunks[cz * (CHUNKS * 2 + 1) + cx];
        if (chunk == null || cy < 0 || cy >= chunk.length || chunk[cy].hasOnlyAir()) return null;
        return chunk[cy].getBlockState(x & 15, y & 15, z & 15);
    }

    private static Face[] faces(BlockState state) {
        Face[] faces = LOOKS.get(state);
        if (faces != null) return faces;
        faces = plain(state);
        LOOKS.put(state, faces);
        if (wanted != null) wanted.accept(state);
        return faces;
    }

    /** A block in the color that it has on a map, with some grain. */
    public static Face[] plain(BlockState state) {
        if (state.getRenderShape() == RenderShape.INVISIBLE && !state.hasBlockEntity()) return NOTHING;
        final MapColor map = state.getMapColor(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        if (map == MapColor.NONE && state.canBeReplaced()) return NOTHING;
        final int color = map == MapColor.NONE ? 0xB0C0C8 : map.col;
        final int[] dots = new int[256];
        for (int i = 0; i < 256; i++) {
            final double shade = 0.86 + ((i * 7919 + (i >> 3) * 104729 >>> 3) % 16) / 16.0 * 0.22;
            dots[i] = 0xFF000000 | mix(0, color, Math.min(1, shade));
        }
        final List<Face> faces = new ArrayList<>();
        for (AABB box : state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).toAabbs()) box(faces, box, dots);
        return faces.toArray(Face[]::new);
    }

    private static void box(List<Face> to, AABB b, int[] dots) {
        final float x0 = (float) b.minX, y0 = (float) b.minY, z0 = (float) b.minZ, x = (float) b.getXsize(), y = (float) b.getYsize(), z = (float) b.getZsize();
        to.add(face(x0 + x, y0 + y, z0, -x, 0, 0, 0, -y, 0, dots, x, y));
        to.add(face(x0, y0 + y, z0 + z, x, 0, 0, 0, -y, 0, dots, x, y));
        to.add(face(x0, y0 + y, z0, 0, 0, z, 0, -y, 0, dots, z, y));
        to.add(face(x0 + x, y0 + y, z0 + z, 0, 0, -z, 0, -y, 0, dots, z, y));
        to.add(face(x0, y0 + y, z0, x, 0, 0, 0, 0, z, dots, x, z));
        to.add(face(x0, y0, z0 + z, x, 0, 0, 0, 0, -z, dots, x, z));
    }

    private static Face face(float x, float y, float z, float rx, float ry, float rz, float dx, float dy, float dz, int[] dots, float wide, float high) {
        return Face.of(new Vector3f(x, y, z), new Vector3f(rx, ry, rz), new Vector3f(dx, dy, dz), dots, 16, 0, 0, wide, 0, 0, high, 0xFFFFFF);
    }

    /** From 0 to 1. */
    private double light(BlockPos pos) {
        final double sky = level.getBrightness(LightLayer.SKY, pos) * (0.27 + 0.73 * day), block = level.getBrightness(LightLayer.BLOCK, pos);
        final double l = Math.max(level.dimensionType().hasSkyLight() ? sky : 0, block) / 15;
        return Math.clamp(0.05 + ambient + 0.95 * l / (4 - 3 * l), 0, 1);
    }

    /** The light at a point of a side, from the four places around it. Corners get darker, because blocks have no light in them. */
    private double smooth(BlockPos.MutableBlockPos beside, double x, double y, double z, int axis) {
        final int bx = beside.getX(), by = beside.getY(), bz = beside.getZ();
        final double middle = light(beside), p = (axis == 0 ? y - by : x - bx) - 0.5, q = (axis == 2 ? y - by : z - bz) - 0.5;
        final int sp = p < 0 ? -1 : 1, sq = q < 0 ? -1 : 1;
        final double a = Math.min(0.5, Math.abs(p)), b = Math.min(0.5, Math.abs(q));
        double sum = middle * (1 - a) * (1 - b);
        for (int i = 1; i < 4; i++) {
            final int ap = (i & 1) * sp, aq = (i >> 1) * sq;
            beside.set(bx + (axis == 0 ? 0 : ap), by + (axis == 0 ? ap : axis == 2 ? aq : 0), bz + (axis == 2 ? 0 : aq));
            final BlockState there = state(beside.getX(), beside.getY(), beside.getZ());
            sum += (there != null && there.canOcclude() ? middle * 0.45 : light(beside)) * ((i & 1) == 1 ? a : 1 - a) * (i > 1 ? b : 1 - b);
        }
        return sum;
    }

    // ---------------------------------------------------------------- the picture

    private Picture draw() {
        final Picture picture = new Picture();
        final double sy = Math.sin(yaw), cy = Math.cos(yaw), sp = Math.sin(pitch), cp = Math.cos(pitch);
        // Ahead, to the right and up, as Minecraft turns things.
        final double ax = -sy * cp, ay = -sp, az = cy * cp, rx = -cy, rz = -sy, ux = -sy * sp, uy = cp, uz = cy * sp;
        for (int y = 0; y < Picture.HEIGHT; y++) for (int x = 0; x < Picture.WIDTH; x++) {
            final double h = ((x + 0.5) / Picture.WIDTH * 2 - 1) * zoom, v = (1 - (y + 0.5) / Picture.HEIGHT * 2) * zoom * Picture.HEIGHT / Picture.WIDTH;
            final double dx = ax + rx * h + ux * v, dy = ay + uy * v, dz = az + rz * h + uz * v, n = Math.sqrt(dx * dx + dy * dy + dz * dz);
            picture.set(x, y, ray(dx / n, dy / n, dz / n));
        }
        return picture;
    }

    private int ray(double dx, double dy, double dz) {
        final int sky = mix(horizon, zenith, Math.clamp(dy * 2.2, 0, 1));
        double end = FAR;
        int seen = -1;
        for (Body body : bodies) {
            final double t = body(body, dx, dy, dz, end);
            if (t >= end) continue;
            end = t;
            seen = bodyColor;
        }
        int x = Mth.floor(at.x), y = Mth.floor(at.y), z = Mth.floor(at.z);
        final int sx = dx < 0 ? -1 : 1, sy = dy < 0 ? -1 : 1, sz = dz < 0 ? -1 : 1;
        final double tx = Math.abs(1 / dx), ty = Math.abs(1 / dy), tz = Math.abs(1 / dz);
        double nx = tx * (dx < 0 ? at.x - x : x + 1 - at.x), ny = ty * (dy < 0 ? at.y - y : y + 1 - at.y), nz = tz * (dz < 0 ? at.z - z : z + 1 - at.z), t = 0;
        double water = -1;
        final BlockPos.MutableBlockPos beside = new BlockPos.MutableBlockPos();
        double waterLight = 1;
        while (t < end) {
            final BlockState state = x == own.getX() && y == own.getY() && z == own.getZ() ? null : state(x, y, z);
            if (state != null && !state.isAir()) {
                if (!state.getFluidState().isEmpty()) {
                    if (state.getFluidState().is(FluidTags.LAVA)) {
                        seen = 0xE8641A;
                        end = t;
                        break;
                    }
                    if (water < 0) {
                        water = t;
                        waterLight = light(beside.set(x, y + 1, z));
                    }
                }
                final double px = at.x - x, py = at.y - y, pz = at.z - z;
                double near = end;
                int color = 0;
                Face hit = null;
                for (Face f : faces(state)) {
                    final double toward = dx * f.out.x + dy * f.out.y + dz * f.out.z;
                    if (toward > -1e-6) continue;
                    final double d = ((f.corner.x - px) * f.out.x + (f.corner.y - py) * f.out.y + (f.corner.z - pz) * f.out.z) / toward;
                    if (d < 0 || d > near + 1e-4) continue;
                    final double qx = px + dx * d - f.corner.x, qy = py + dy * d - f.corner.y, qz = pz + dz * d - f.corner.z;
                    final double a = (qx * f.right.x + qy * f.right.y + qz * f.right.z) / f.right.lengthSquared(), b = (qx * f.down.x + qy * f.down.y + qz * f.down.z) / f.down.lengthSquared();
                    if (a < 0 || b < 0 || a > 1 || b > 1) continue;
                    final int u = Math.clamp((int) ((f.u + a * f.ru + b * f.du) * f.wide), 0, f.wide - 1), v = Math.clamp((int) ((f.v + a * f.rv + b * f.dv) * f.wide), 0, f.dots.length / f.wide - 1);
                    final int dot = f.dots[v * f.wide + u];
                    if (dot >>> 24 < 100) continue;
                    near = d;
                    hit = f;
                    color = f.tint == 0xFFFFFF ? dot & 0xFFFFFF : times(dot, f.tint);
                }
                if (hit != null) {
                    final Vector3f o = hit.out;
                    final boolean full = state.canOcclude();
                    beside.set(x + (full ? Math.round(o.x) : 0), y + (full ? Math.round(o.y) : 0), z + (full ? Math.round(o.z) : 0));
                    final double shade = Math.abs(o.y) > 0.7 ? o.y > 0 ? 1 : 0.5 : Math.abs(o.z) > Math.abs(o.x) ? 0.8 : 0.6;
                    seen = mix(0, color, Math.max(full ? smooth(beside, at.x + dx * near, at.y + dy * near, at.z + dz * near, Math.abs(o.x) > 0.7 ? 0 : Math.abs(o.y) > 0.7 ? 1 : 2) : light(beside), state.getLightEmission() / 15.0) * shade);
                    end = near;
                    break;
                }
            }
            if (nx < ny && nx < nz) {
                x += sx;
                t = nx;
                nx += tx;
            } else if (ny < nz) {
                y += sy;
                t = ny;
                ny += ty;
            } else {
                z += sz;
                t = nz;
                nz += tz;
            }
        }
        int color = seen < 0 ? sky : end > CLEAR ? mix(seen, horizon, Math.min(1, (end - CLEAR) / (FAR - CLEAR))) : seen;
        if (water >= 0 && water < end) color = mix(color, mix(0, 0x3F76E4, waterLight), Math.min(0.9, 0.5 + (end - water) * 0.06));
        return color;
    }

    private static int times(int a, int b) {
        return (a >> 16 & 255) * (b >> 16 & 255) / 255 << 16 | (a >> 8 & 255) * (b >> 8 & 255) / 255 << 8 | (a & 255) * (b & 255) / 255;
    }

    private int bodyColor;

    private double body(Body body, double dx, double dy, double dz, double end) {
        final double wx = at.x - body.x, wz = at.z - body.z, py = at.y - body.y;
        // Far from the line? Most creatures are, for most dots.
        final double along = -(wx * dx + (py - body.tall / 2) * dy + wz * dz), size = body.wide + body.tall / 2;
        if (along < -size) return end;
        final double mx = wx + dx * along, my = py - body.tall / 2 + dy * along, mz = wz + dz * along;
        if (mx * mx + my * my + mz * mz > size * size) return end;
        // Turned so that the creature looks to the south.
        final double px = wx * body.cos + wz * body.sin, pz = -wx * body.sin + wz * body.cos, qx = dx * body.cos + dz * body.sin, qz = -dx * body.sin + dz * body.cos;
        for (Box box : body.boxes) {
            final double x0 = (box.x0 - px) / qx, x1 = (box.x1 - px) / qx, y0 = (box.y0 - py) / dy, y1 = (box.y1 - py) / dy, z0 = (box.z0 - pz) / qz, z1 = (box.z1 - pz) / qz;
            final double nx = Math.min(x0, x1), ny = Math.min(y0, y1), nz = Math.min(z0, z1), in = Math.max(nx, Math.max(ny, nz));
            if (in < 0 || in >= end || in > Math.min(Math.max(x0, x1), Math.min(Math.max(y0, y1), Math.max(z0, z1)))) continue;
            final int dot = box.dot(in == nx ? 0 : in == ny ? 1 : 2, in == ny ? dy > 0 : in == nx ? qx > 0 : qz > 0, px + qx * in, py + dy * in, pz + qz * in);
            if (dot >>> 24 < 100) continue;
            end = in;
            bodyColor = mix(0, dot & 0xFFFFFF, body.light * (in == ny ? dy < 0 ? 1 : 0.5 : in == nz ? 0.85 : 0.68));
        }
        return end;
    }
}
