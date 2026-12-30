package kompsos.atrf.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import kompsos.atrf.AtRf;
import kompsos.atrf.net.PhotoPayload;
import kompsos.atrf.net.PhotoRequestPayload;
import kompsos.atrf.net.ShotPayload;
import kompsos.atrf.radio.Picture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Takes the pictures of cameras, and keeps the pictures of the photos that were seen lately. */
final class PhotoPictures {
    private static final int KEPT = 200;
    private static final Map<UUID, ResourceLocation> PICTURES = new LinkedHashMap<>(16, 0.75F, true);
    /** When a photo was asked for, so that it isn't asked for in every frame. */
    private static final Map<UUID, Long> ASKED = new HashMap<>();
    private static int next;
    private static boolean shooting;

    private PhotoPictures() {}

    // ---------------------------------------------------------------- looking

    /** The picture of a photo, or null while it isn't here yet. */
    static ResourceLocation of(UUID photo) {
        if (photo == null) return null;
        final ResourceLocation known = PICTURES.get(photo);
        if (known != null) return known;
        final long now = System.currentTimeMillis();
        if (now - ASKED.getOrDefault(photo, 0L) > 5000) {
            ASKED.put(photo, now);
            PacketDistributor.sendToServer(new PhotoRequestPayload(photo));
        }
        return null;
    }

    static void arrive(PhotoPayload p) {
        final Picture picture = p.packed().length == 0 ? null : Picture.unpack(p.packed());
        if (picture == null || PICTURES.containsKey(p.photo())) return;
        final NativeImage image = new NativeImage(Picture.WIDTH, Picture.HEIGHT, false);
        for (int y = 0; y < Picture.HEIGHT; y++) for (int x = 0; x < Picture.WIDTH; x++) image.setPixelRGBA(x, y, 0xFF000000 | swap(picture.get(x, y)));
        final ResourceLocation id = AtRf.id("photo/" + next++);
        Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(image));
        PICTURES.put(p.photo(), id);
        ASKED.remove(p.photo());
        if (PICTURES.size() <= KEPT) return;
        final var oldest = PICTURES.entrySet().iterator();
        Minecraft.getInstance().getTextureManager().release(oldest.next().getValue());
        oldest.remove();
    }

    static void forget() {
        PICTURES.values().forEach(Minecraft.getInstance().getTextureManager()::release);
        PICTURES.clear();
        ASKED.clear();
    }

    private static int swap(int color) {
        return (color & 255) << 16 | color & 0xFF00 | color >> 16 & 255;
    }

    // ---------------------------------------------------------------- taking

    static void shoot() {
        shooting = true;
    }

    /** Whether this frame becomes a photo. Then outlines are left out. */
    static boolean shooting() {
        return shooting;
    }

    static void onRender(RenderLevelStageEvent event) {
        if (!shooting || event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        shooting = false;
        final RenderTarget target = Minecraft.getInstance().getMainRenderTarget();
        final Picture picture = new Picture();
        try (NativeImage image = Screenshot.takeScreenshot(target)) {
            // The middle of the view, as large as fits.
            final int wide = Math.min(image.getWidth(), image.getHeight() * Picture.WIDTH / Picture.HEIGHT), high = wide * Picture.HEIGHT / Picture.WIDTH;
            final int left = (image.getWidth() - wide) / 2, top = (image.getHeight() - high) / 2;
            for (int y = 0; y < Picture.HEIGHT; y++) {
                for (int x = 0; x < Picture.WIDTH; x++) {
                    final int x0 = left + x * wide / Picture.WIDTH, x1 = Math.max(x0 + 1, left + (x + 1) * wide / Picture.WIDTH);
                    final int y0 = top + y * high / Picture.HEIGHT, y1 = Math.max(y0 + 1, top + (y + 1) * high / Picture.HEIGHT);
                    int r = 0, g = 0, b = 0;
                    for (int j = y0; j < y1; j++) {
                        for (int i = x0; i < x1; i++) {
                            final int color = image.getPixelRGBA(i, j);
                            r += color & 255;
                            g += color >> 8 & 255;
                            b += color >> 16 & 255;
                        }
                    }
                    final int n = (x1 - x0) * (y1 - y0);
                    picture.set(x, y, r / n << 16 | g / n << 8 | b / n);
                }
            }
        }
        byte[] packed = null;
        for (int bits = 7; bits >= 3 && (packed == null || packed.length > ShotPayload.MOST); bits--) packed = picture.pack(bits);
        if (packed.length <= ShotPayload.MOST) PacketDistributor.sendToServer(new ShotPayload(packed));
    }

    // ---------------------------------------------------------------- drawing

    /** A picture from corner to corner. The first corner is its top left one, and right and down are its sides. */
    static void quad(PoseStack.Pose pose, MultiBufferSource buffers, ResourceLocation picture, float x, float y, float z, float rx, float ry, float rz, float dx, float dy, float dz, int light) {
        final VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(picture));
        final float nx = dy * rz - dz * ry, ny = dz * rx - dx * rz, nz = dx * ry - dy * rx, n = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        for (int i = 0; i < 4; i++) {
            final int right = i == 2 || i == 3 ? 1 : 0, down = i == 1 || i == 2 ? 1 : 0;
            out.addVertex(pose, x + right * rx + down * dx, y + right * ry + down * dy, z + right * rz + down * dz).setColor(-1).setUv(right, down)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx / n, ny / n, nz / n);
        }
    }

    /** A photo as an item: white paper with the picture on it. */
    static final class ItemRenderer extends BlockEntityWithoutLevelRenderer {
        ItemRenderer() {
            super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
        }

        @Override
        public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
            Shapes3d.box(pose.last(), buffers.getBuffer(RenderType.entitySolid(DeskRenderer.WHITE)), 0.06F, 0.1F, 0.49F, 0.94F, 0.9F, 0.51F, 0xF0EEE6, light);
            final ResourceLocation picture = of(stack.get(AtRf.PHOTO));
            if (picture != null) quad(pose.last(), buffers, picture, 0.11F, 0.85F, 0.512F, 0.78F, 0, 0, 0, -0.585F, 0, light);
            else Shapes3d.box(pose.last(), buffers.getBuffer(RenderType.entitySolid(DeskRenderer.WHITE)), 0.11F, 0.265F, 0.51F, 0.89F, 0.85F, 0.512F, 0x33363C, light);
        }
    }
}
