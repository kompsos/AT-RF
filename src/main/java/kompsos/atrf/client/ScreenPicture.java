package kompsos.atrf.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.TextureUtil;
import kompsos.atrf.AtRf;
import kompsos.atrf.block.ScreenState;
import kompsos.atrf.vm.Gpu;
import kompsos.atrf.vm.Terminal;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.lwjgl.opengl.GL30;


/** The picture on a monitor: 80 x 25 characters of 8 x 16 pixels, redrawn only where the text changed. Programs can show their own picture. */
public final class ScreenPicture extends AbstractTexture {
    public static final int WIDTH = Terminal.COLS * 8, HEIGHT = Terminal.ROWS * 16;
    private static final int MIP_LEVELS = 4;
    /** The mouse pointer: # is black and . is white. */
    private static final String[] POINTER = {
            "#", "##", "#.#", "#..#", "#...#", "#....#", "#.....#", "#......#", "#.......#", "#........#", "#.....#####", "#..#..#", "#.# #..#", "##  #..#", "#    #..#", "     #..#", "      ##"};
    private static int next;

    /** The sixteen text colors of a VGA card. */
    private static final int[] PALETTE = {
            0x000000, 0x0000AA, 0x00AA00, 0x00AAAA, 0xAA0000, 0xAA00AA, 0xAA5500, 0xAAAAAA,
            0x555555, 0x5555FF, 0x55FF55, 0x55FFFF, 0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF};

    private NativeImage image = new NativeImage(WIDTH, HEIGHT, true);
    private int drawnPointer = -1;
    public final ResourceLocation id = AtRf.id("screen/" + next++);

    private ScreenPicture() {
        TextureUtil.prepareImage(getId(), MIP_LEVELS, WIDTH, HEIGHT);
        Minecraft.getInstance().getTextureManager().register(id, this);
    }

    /** Up to date picture of a screen. Render thread only. */
    public static ScreenPicture of(ScreenState screen) {
        if (screen.picture == null) {
            final ScreenPicture created = new ScreenPicture();
            screen.picture = created;
            screen.discardPicture = () -> Minecraft.getInstance().execute(() -> Minecraft.getInstance().getTextureManager().release(created.id));
        }
        final ScreenPicture picture = (ScreenPicture) screen.picture;
        if (screen.graphics()) picture.drawDots(screen);
        else if (screen.dirtyRows != 0) picture.draw(screen);
        return picture;
    }

    private void size(int width, int height) {
        if (image.getWidth() == width && image.getHeight() == height) return;
        image.close();
        image = new NativeImage(width, height, true);
        TextureUtil.prepareImage(getId(), MIP_LEVELS, width, height);
    }

    public int width() {
        return image.getWidth();
    }

    public int height() {
        return image.getHeight();
    }

    /** The picture of a program, with the mouse pointer on top. */
    private void drawDots(ScreenState screen) {
        final int pointer = screen.ownPointer >= 0 ? screen.ownPointer : screen.pointer;
        if (screen.dirtyDots == null && pointer == drawnPointer) return;
        size(screen.width, screen.height);
        if (screen.dirtyDots != null) dots(screen, screen.dirtyDots[0], screen.dirtyDots[1], screen.dirtyDots[2], screen.dirtyDots[3]);
        if (drawnPointer >= 0) {
            final int x = drawnPointer & 0xFFFF, y = drawnPointer >> 16;
            dots(screen, x, y, x + 12, y + POINTER.length);
        }
        if (pointer >= 0) {
            for (int y = 0; y < POINTER.length; y++) {
                for (int x = 0; x < POINTER[y].length(); x++) {
                    final char c = POINTER[y].charAt(x);
                    final int px = (pointer & 0xFFFF) + x, py = (pointer >> 16) + y;
                    if (c != ' ' && px < screen.width && py < screen.height) image.setPixelRGBA(px, py, c == '#' ? 0xFF101010 : abgr(15, screen));
                }
            }
        }
        drawnPointer = pointer;
        screen.dirtyDots = null;
        upload();
    }

    private void dots(ScreenState screen, int x0, int y0, int x1, int y1) {
        for (int y = y0; y < Math.min(y1, screen.height); y++) {
            for (int x = x0; x < Math.min(x1, screen.width); x++) {
                final int color = screen.dots[y * screen.width + x] & 255;
                image.setPixelRGBA(x, y, screen.mono ? abgr(color == 0 ? 0 : 7, screen) : screen.amber ? glass(amber(light(Gpu.PALETTE[color]))) : glass(Gpu.PALETTE[color]));
            }
        }
    }

    private void draw(ScreenState screen) {
        if (image.getWidth() != WIDTH || image.getHeight() != HEIGHT) {
            size(WIDTH, HEIGHT);
            screen.dirtyRows = (1 << Terminal.ROWS) - 1;
        }
        drawnPointer = -1;
        for (int row = 0; row < Terminal.ROWS; row++) {
            if ((screen.dirtyRows >> row & 1) == 0) continue;
            for (int col = 0; col < Terminal.COLS; col++) {
                final int i = row * Terminal.COLS + col, attr = screen.attrs[i];
                drawChar(col * 8, row * 16, screen.chars[i], abgr(attr & 15, screen), abgr(attr >> 4 & 15, screen));
            }
        }
        screen.dirtyRows = 0;
        upload();
    }

    private void upload() {
        bind();
        image.upload(0, 0, 0, false);
        GL30.glGenerateMipmap(GL30.GL_TEXTURE_2D);
    }

    private void drawChar(int x0, int y0, char c, int ink, int paper) {
        final byte[] glyph = Gpu.glyph(c);
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 8; x++) image.setPixelRGBA(x0 + x, y0 + y, (glyph[y] >> 7 - x & 1) != 0 ? ink : paper);
        }
    }

    /** How bright a color is, from 0 to 1. */
    private static double light(int rgb) {
        return (0.3 * (rgb >> 16 & 255) + 0.59 * (rgb >> 8 & 255) + 0.11 * (rgb & 255)) / 255;
    }

    private static int amber(double bright) {
        return (int) (0xFF * bright) << 16 | (int) (0xA8 * bright) << 8 | (int) (0x1C * bright);
    }

    /** Text color as red, green and blue. A one-color card shows it in shades of green, and an amber monitor in its own. */
    public static int rgb(int color, ScreenState screen) {
        final int rgb = PALETTE[color];
        if (!screen.mono && !screen.amber) return rgb;
        final double bright = color == 0 ? 0 : 0.35 + 0.65 * light(rgb);
        if (screen.amber) return amber(bright);
        return (int) (0x40 * bright) << 16 | (int) (0xFF * bright) << 8 | (int) (0x70 * bright);
    }

    private static int abgr(int color, ScreenState screen) {
        return glass(rgb(color, screen));
    }

    private static int glass(int rgb) {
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
