package kompsos.atrf.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.TextureUtil;
import kompsos.atrf.AtRf;
import kompsos.atrf.block.ScreenState;
import kompsos.atrf.vm.Terminal;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.lwjgl.opengl.GL30;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Objects;

/** The picture on a monitor: 80 x 25 characters of 8 x 16 pixels, redrawn only where the text changed. */
public final class ScreenPicture extends AbstractTexture {
    public static final int WIDTH = Terminal.COLS * 8, HEIGHT = Terminal.ROWS * 16;
    private static final int MIP_LEVELS = 4;
    private static final byte[][] FONT = loadFont();
    private static int next;

    /** The sixteen text colors of a VGA card. */
    private static final int[] PALETTE = {
            0x000000, 0x0000AA, 0x00AA00, 0x00AAAA, 0xAA0000, 0xAA00AA, 0xAA5500, 0xAAAAAA,
            0x555555, 0x5555FF, 0x55FF55, 0x55FFFF, 0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF};

    private final NativeImage image = new NativeImage(WIDTH, HEIGHT, true);
    public final ResourceLocation id = AtRf.id("screen/" + next++);

    private ScreenPicture() {
        TextureUtil.prepareImage(getId(), MIP_LEVELS, WIDTH, HEIGHT);
        Minecraft.getInstance().getTextureManager().register(id, this);
    }

    private static byte[][] loadFont() {
        final byte[][] font = new byte[65536][];
        try (InputStream file = Objects.requireNonNull(ScreenPicture.class.getResourceAsStream("/assets/atrf/font/spleen.bin"));
             DataInputStream in = new DataInputStream(file)) {
            while (in.available() > 0) in.readFully(font[in.readUnsignedShort()] = new byte[16]);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return font;
    }

    /** Up to date picture of a screen. Render thread only. */
    public static ScreenPicture of(ScreenState screen) {
        if (screen.picture == null) {
            final ScreenPicture created = new ScreenPicture();
            screen.picture = created;
            screen.discardPicture = () -> Minecraft.getInstance().execute(() -> Minecraft.getInstance().getTextureManager().release(created.id));
        }
        final ScreenPicture picture = (ScreenPicture) screen.picture;
        if (screen.dirtyRows != 0) picture.draw(screen);
        return picture;
    }

    private void draw(ScreenState screen) {
        for (int row = 0; row < Terminal.ROWS; row++) {
            if ((screen.dirtyRows >> row & 1) == 0) continue;
            for (int col = 0; col < Terminal.COLS; col++) {
                final int i = row * Terminal.COLS + col, attr = screen.attrs[i];
                drawChar(col * 8, row * 16, screen.chars[i], abgr(attr & 15, screen.mono), abgr(attr >> 4 & 15, screen.mono));
            }
        }
        screen.dirtyRows = 0;
        bind();
        image.upload(0, 0, 0, false);
        GL30.glGenerateMipmap(GL30.GL_TEXTURE_2D);
    }

    private void drawChar(int x0, int y0, char c, int ink, int paper) {
        byte[] glyph = FONT[c];
        if (glyph == null) glyph = FONT['?'];
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 8; x++) image.setPixelRGBA(x0 + x, y0 + y, (glyph[y] >> 7 - x & 1) != 0 ? ink : paper);
        }
    }

    /** Text color as red, green and blue. A one-color card shows it in shades of green. */
    public static int rgb(int color, boolean mono) {
        final int rgb = PALETTE[color];
        if (!mono) return rgb;
        final double bright = color == 0 ? 0 : 0.35 + 0.65 * (0.3 * (rgb >> 16) + 0.59 * (rgb >> 8 & 255) + 0.11 * (rgb & 255)) / 255;
        return (int) (0x40 * bright) << 16 | (int) (0xFF * bright) << 8 | (int) (0x70 * bright);
    }

    private static int abgr(int color, boolean mono) {
        final int rgb = rgb(color, mono);
        // Black glows a little, as on a real picture tube.
        final int r = Math.max(rgb >> 16, 10), g = Math.max(rgb >> 8 & 255, 12), b = Math.max(rgb & 255, 14);
        return 0xFF000000 | b << 16 | g << 8 | r;
    }

    @Override
    public void load(ResourceManager manager) {}

    /** Called by the texture manager. */
    @Override
    public void close() {
        image.close();
        releaseId();
    }
}
