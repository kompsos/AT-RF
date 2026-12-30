package kompsos.atrf.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** Plain colored boxes and tubes for the moving parts that aren't in a block model. */
final class Shapes3d {
    static final int GLOW = LightTexture.FULL_BRIGHT;

    private Shapes3d() {}

    /** A box in the space of the pose, drawn with an entity render type and a white texture. */
    static void box(PoseStack.Pose pose, VertexConsumer out, float x0, float y0, float z0, float x1, float y1, float z1, int rgb, int light) {
        final Vector3f[] p = new Vector3f[8];
        for (int i = 0; i < 8; i++) p[i] = new Vector3f((i & 1) == 0 ? x0 : x1, (i & 2) == 0 ? y0 : y1, (i & 4) == 0 ? z0 : z1);
        box(pose, out, p, rgb, light);
    }

    /** Six faces from eight corners. Bits of the corner number are x, y and z. */
    private static void box(PoseStack.Pose pose, VertexConsumer out, Vector3f[] p, int rgb, int light) {
        quad(pose, out, p[2], p[3], p[1], p[0], rgb, light);
        quad(pose, out, p[7], p[6], p[4], p[5], rgb, light);
        quad(pose, out, p[6], p[2], p[0], p[4], rgb, light);
        quad(pose, out, p[3], p[7], p[5], p[1], rgb, light);
        quad(pose, out, p[6], p[7], p[3], p[2], rgb, light);
        quad(pose, out, p[0], p[1], p[5], p[4], rgb, light);
    }

    /** A straight square bar. */
    static void segment(PoseStack.Pose pose, VertexConsumer out, Vec3 a, Vec3 b, double radius, int rgb, int light) {
        final Vec3 along = b.subtract(a).normalize();
        final Vec3 side = (Math.abs(along.y) > 0.95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).cross(along).normalize().scale(radius);
        final Vec3 up = along.cross(side).normalize().scale(radius);
        final Vector3f[] p = new Vector3f[8];
        for (int i = 0; i < 8; i++) {
            p[i] = ((i & 4) == 0 ? a : b).add(side.scale((i & 1) == 0 ? -1 : 1)).add(up.scale((i & 2) == 0 ? -1 : 1)).toVector3f();
        }
        box(pose, out, p, rgb, light);
    }

    /** The same with a height and a width of its own. The side is one step along its width. */
    static void bar(PoseStack.Pose pose, VertexConsumer out, Vec3 a, Vec3 b, Vec3 side, double wide, double high, int rgb, int light) {
        final Vec3 up = b.subtract(a).normalize().cross(side).scale(high), across = side.scale(wide);
        final Vector3f[] p = new Vector3f[8];
        for (int i = 0; i < 8; i++) p[i] = ((i & 4) == 0 ? a : b).add(across.scale((i & 1) == 0 ? -1 : 1)).add(up.scale((i & 2) == 0 ? -1 : 1)).toVector3f();
        box(pose, out, p, rgb, light);
    }

    /** One corner of a flat side. */
    static void flat(PoseStack.Pose pose, VertexConsumer out, Vec3 at, Vec3 normal, int rgb, int light) {
        out.addVertex(pose, (float) at.x, (float) at.y, (float) at.z).setColor(0xFF000000 | rgb).setUv(0.5F, 0.5F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, (float) normal.x, (float) normal.y, (float) normal.z);
    }

    private static void quad(PoseStack.Pose pose, VertexConsumer out, Vector3f a, Vector3f b, Vector3f c, Vector3f d, int rgb, int light) {
        final Vector3f n = new Vector3f(b).sub(a).cross(new Vector3f(d).sub(a)).normalize();
        for (Vector3f v : new Vector3f[]{a, b, c, d}) {
            out.addVertex(pose, v.x, v.y, v.z).setColor(0xFF000000 | rgb).setUv(0.5F, 0.5F)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, n.x, n.y, n.z);
        }
    }
}
