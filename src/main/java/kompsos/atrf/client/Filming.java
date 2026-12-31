package kompsos.atrf.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import kompsos.atrf.block.CamcorderItem;
import kompsos.atrf.net.ShotPayload;
import kompsos.atrf.net.VideoPayload;
import kompsos.atrf.radio.Eye;
import kompsos.atrf.radio.Frame;
import kompsos.atrf.radio.Picture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/** The client's part of video: what a camcorder sees, and how blocks look to the studio cameras of a world in this game. */
final class Filming {
    private static final Minecraft GAME = Minecraft.getInstance();
    /** Ticks between two pictures of a camcorder. */
    private static final int PACE = 3;
    private static final ExecutorService PACKER = Executors.newSingleThreadExecutor(task -> {
        final Thread thread = new Thread(task, "AT/RF camcorder");
        thread.setDaemon(true);
        return thread;
    });
    private static final AtomicBoolean PACKING = new AtomicBoolean();
    private static RenderTarget half, small;
    private static long last;

    private Filming() {}

    // ---------------------------------------------------------------- camcorder

    static boolean live() {
        return GAME.player != null && !CamcorderItem.live(GAME.player).isEmpty();
    }

    static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || !live()) return;
        final long now = GAME.level.getGameTime();
        if (Math.abs(now - last) < PACE || !PACKING.compareAndSet(false, true)) return;
        last = now;
        final RenderTarget main = GAME.getMainRenderTarget();
        if (small == null) {
            half = new TextureTarget(Picture.WIDTH * 2, Picture.HEIGHT * 2, false, Minecraft.ON_OSX);
            small = new TextureTarget(Picture.WIDTH, Picture.HEIGHT, false, Minecraft.ON_OSX);
        }
        // The middle of the view, as large as fits. In two steps, so that every dot counts.
        final int wide = Math.min(main.width, main.height * Picture.WIDTH / Picture.HEIGHT), high = wide * Picture.HEIGHT / Picture.WIDTH;
        shrink(main, (main.width - wide) / 2, (main.height - high) / 2, wide, high, half);
        shrink(half, 0, 0, half.width, half.height, small);
        final NativeImage image = new NativeImage(Picture.WIDTH, Picture.HEIGHT, false);
        small.bindRead();
        image.downloadTexture(0, true);
        small.unbindRead();
        main.bindWrite(true);
        PACKER.execute(() -> {
            try (image) {
                final Picture picture = new Picture();
                for (int y = 0; y < Picture.HEIGHT; y++) for (int x = 0; x < Picture.WIDTH; x++) {
                    final int c = image.getPixelRGBA(x, Picture.HEIGHT - 1 - y);
                    picture.set(x, y, (c & 255) << 16 | c & 0xFF00 | c >> 16 & 255);
                }
                final byte[] packed = new Frame(picture).packed();
                if (packed.length <= ShotPayload.MOST) GAME.execute(() -> {
                    if (GAME.getConnection() != null) PacketDistributor.sendToServer(new VideoPayload(packed));
                });
            } finally {
                PACKING.set(false);
            }
        });
    }

    private static void shrink(RenderTarget from, int x, int y, int wide, int high, RenderTarget to) {
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, from.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, to.frameBufferId);
        GlStateManager._glBlitFrameBuffer(x, y, x + wide, y + high, 0, 0, to.width, to.height, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_LINEAR);
    }

    /** What the viewfinder says. */
    static void onGui(RenderGuiEvent.Post event) {
        if (!live() || GAME.options.hideGui || GAME.screen != null) return;
        final ItemStack stack = CamcorderItem.live(GAME.player);
        final var g = event.getGuiGraphics();
        final int w = g.guiWidth(), h = g.guiHeight(), high = Math.min(h, w * 3 / 4), wide = high * 4 / 3, x = (w - wide) / 2 + 6, y = (h - high) / 2 + 6, r = (w + wide) / 2 - 6, b = (h + high) / 2 - 6;
        if (System.currentTimeMillis() / 600 % 2 == 0) g.fill(x + 6, y + 7, x + 12, y + 13, 0xFFE0322A);
        g.drawString(GAME.font, Component.translatable("screen.atrf.camcorder", CamcorderItem.channel(stack)), x + 17, y + 6, 0xFFFFFFFF);
        for (int[] c : new int[][]{{x, y, 1, 1}, {r, y, -1, 1}, {x, b, 1, -1}, {r, b, -1, -1}}) {
            g.fill(c[0], c[1], c[0] + c[2] * 16, c[1] + c[3], 0xB0FFFFFF);
            g.fill(c[0], c[1], c[0] + c[2], c[1] + c[3] * 16, 0xB0FFFFFF);
        }
    }

    // ---------------------------------------------------------------- blocks for the studio cameras

    private static final Map<UUID, ResourceLocation> WORN = new ConcurrentHashMap<>();

    static void forget() {
        WORN.clear();
        Eye.SKINS.clear();
    }

    /** Gives {@link Eye} the skin of a player, again when it changed. */
    static void wantedSkin(UUID player) {
        GAME.execute(() -> {
            if (GAME.level == null || !(GAME.level.getPlayerByUUID(player) instanceof AbstractClientPlayer seen)) return;
            final PlayerSkin skin = seen.getSkin();
            if (skin.texture().equals(WORN.get(player))) return;
            GAME.getTextureManager().getTexture(skin.texture()).bind();
            final int wide = GlStateManager._getTexLevelParameter(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH), high = GlStateManager._getTexLevelParameter(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
            if (wide < 64 || wide != high || wide > 1024) return;
            WORN.put(player, skin.texture());
            final int[] dots = new int[64 * 64];
            try (NativeImage image = new NativeImage(wide, high, false)) {
                image.downloadTexture(0, false);
                for (int i = 0; i < dots.length; i++) {
                    final int c = image.getPixelRGBA(i % 64 * wide / 64, i / 64 * high / 64);
                    dots[i] = c & 0xFF00FF00 | (c & 255) << 16 | c >> 16 & 255;
                }
            }
            Eye.SKINS.put(player, new Eye.Skin(dots, skin.model() == PlayerSkin.Model.SLIM));
        });
    }

    /** Gives {@link Eye} the real look of a block, from its model. */
    static void wanted(BlockState state) {
        GAME.execute(() -> {
            if (state.getRenderShape() != RenderShape.MODEL) return;
            final BakedModel model = GAME.getBlockRenderer().getBlockModel(state);
            final Map<TextureAtlasSprite, int[]> sprites = new HashMap<>();
            final List<Eye.Face> faces = new ArrayList<>();
            for (int i = 0; i < 7; i++) {
                final Direction side = i == 6 ? null : Direction.from3DDataValue(i);
                for (BakedQuad quad : model.getQuads(state, side, RandomSource.create(42), ModelData.EMPTY, null)) {
                    final TextureAtlasSprite sprite = quad.getSprite();
                    final int wide = sprite.contents().width(), high = sprite.contents().height();
                    final int[] dots = sprites.computeIfAbsent(sprite, s -> {
                        final int[] all = new int[wide * high];
                        for (int k = 0; k < all.length; k++) {
                            final int c = s.getPixelRGBA(0, k % wide, k / wide);
                            all[k] = c & 0xFF00FF00 | (c & 255) << 16 | c >> 16 & 255;
                        }
                        return all;
                    });
                    final int[] v = quad.getVertices();
                    final int n = v.length / 4;
                    final Vector3f[] p = new Vector3f[4];
                    final float[] us = new float[4], vs = new float[4];
                    for (int k = 0; k < 4; k++) {
                        p[k] = new Vector3f(Float.intBitsToFloat(v[k * n]), Float.intBitsToFloat(v[k * n + 1]), Float.intBitsToFloat(v[k * n + 2]));
                        us[k] = (Float.intBitsToFloat(v[k * n + 4]) - sprite.getU0()) / (sprite.getU1() - sprite.getU0());
                        vs[k] = (Float.intBitsToFloat(v[k * n + 5]) - sprite.getV0()) / (sprite.getV1() - sprite.getV0()) * high / wide;
                    }
                    int tint = 0xFFFFFF;
                    if (quad.isTinted()) {
                        final int color = GAME.getBlockColors().getColor(state, null, null, quad.getTintIndex());
                        if (color != -1) tint = color & 0xFFFFFF;
                    }
                    faces.add(Eye.Face.of(p[0], p[3].sub(p[0], new Vector3f()), p[1].sub(p[0], new Vector3f()), dots, wide, us[0], vs[0], us[3] - us[0], vs[3] - vs[0], us[1] - us[0], vs[1] - vs[0], tint));
                }
            }
            if (!faces.isEmpty()) Eye.LOOKS.put(state, faces.toArray(Eye.Face[]::new));
        });
    }
}
