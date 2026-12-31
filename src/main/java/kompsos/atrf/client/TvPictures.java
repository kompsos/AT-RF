package kompsos.atrf.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import kompsos.atrf.AtRf;
import kompsos.atrf.block.TelevisionBlockEntity;
import kompsos.atrf.radio.Air;
import kompsos.atrf.radio.Picture;
import kompsos.atrf.radio.Tv;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Random;

/** What the televisions nearby show. The noise is made here, because it wouldn't fit through the network. */
final class TvPictures {
    /** Milliseconds between two pictures on the glass, and how long a set that nobody looks at is kept. */
    private static final int PACE = 66, KEPT = 5000;
    private static final Map<TelevisionBlockEntity, Set> SETS = new IdentityHashMap<>();
    private static final Random RANDOM = new Random();
    private static int next;

    private TvPictures() {}

    private static final class Set {
        final ResourceLocation id = AtRf.id("tv/" + next++);
        final NativeImage image = new NativeImage(Tv.GLASS_WIDTH, Tv.GLASS_HEIGHT, false);
        final DynamicTexture texture = new DynamicTexture(image);
        final Picture picture = new Picture();
        final int[] glass = new int[Tv.GLASS_WIDTH * Tv.GLASS_HEIGHT];
        long drawn, looked;
    }

    static ResourceLocation of(TelevisionBlockEntity tv) {
        final long now = System.currentTimeMillis();
        Set set = SETS.get(tv);
        if (set == null) {
            SETS.entrySet().removeIf(e -> {
                if (now - e.getValue().looked < KEPT) return false;
                Minecraft.getInstance().getTextureManager().release(e.getValue().id);
                return true;
            });
            SETS.put(tv, set = new Set());
            Minecraft.getInstance().getTextureManager().register(set.id, set.texture);
        }
        set.looked = now;
        final Air.Show show = tv.seen;
        if (now - set.drawn >= PACE) {
            set.drawn = now;
            // Without anything plugged in, the video channel is only blue. Better sets hide the noise of an empty one that way too.
            if ((tv.channel() == 0 || tv.set.blue()) && (show.frame() == null || show.strength() < Air.AUDIBLE)) for (int y = 0; y < Picture.HEIGHT; y++) for (int x = 0; x < Picture.WIDTH; x++) set.picture.set(x, y, 0x1420A0);
            else Tv.show(show.frame(), show.strength(), show.clash(), RANDOM, set.picture);
            Tv.glass(tv.set.tube, set.picture, now % 5200 / 5200.0, RANDOM, set.glass);
            for (int i = 0; i < set.glass.length; i++) {
                final int c = set.glass[i];
                set.image.setPixelRGBA(i % Tv.GLASS_WIDTH, i / Tv.GLASS_WIDTH, 0xFF000000 | (c & 255) << 16 | c & 0xFF00 | c >> 16 & 255);
            }
            set.texture.upload();
        }
        return set.id;
    }

    static void forget() {
        SETS.values().forEach(set -> Minecraft.getInstance().getTextureManager().release(set.id));
        SETS.clear();
    }

    /** A picture that glows, seen from the north. X and y are its top left corner as a player sees it. */
    static void quad(PoseStack.Pose pose, MultiBufferSource buffers, ResourceLocation picture, float x, float y, float z, float wide, float high) {
        final VertexConsumer out = buffers.getBuffer(RenderType.text(picture));
        for (int i = 0; i < 4; i++) {
            final int right = i == 2 || i == 3 ? 1 : 0, down = i == 1 || i == 2 ? 1 : 0;
            out.addVertex(pose, x - right * wide, y - down * high, z).setColor(-1).setUv(right, down).setLight(Shapes3d.GLOW);
        }
    }
}
