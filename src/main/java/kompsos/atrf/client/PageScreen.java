package kompsos.atrf.client;

import com.mojang.blaze3d.platform.NativeImage;
import kompsos.atrf.AtRf;
import kompsos.atrf.vm.Gpu;
import kompsos.atrf.vm.Printer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/** A printed page held close to the eyes: endless paper with green bars and holes at the sides. */
public final class PageScreen extends Screen {
    private static final ResourceLocation PAGE = AtRf.id("page");
    private static final int SIDE = 32, EDGE = 24, WIDE = Printer.COLUMNS * 8 + SIDE * 2, HIGH = Printer.LINES * 16 + EDGE * 2;

    private final String text;
    private DynamicTexture texture;

    public PageScreen(String text) {
        super(Component.translatable("item.atrf.page"));
        this.text = text;
    }

    @Override
    protected void init() {
        if (texture != null) return;
        final NativeImage image = new NativeImage(WIDE, HIGH, false);
        image.fillRect(0, 0, WIDE, HIGH, 0xFFE6F2F4);
        for (int line = 0; line < Printer.LINES; line += 6) image.fillRect(SIDE, EDGE + line * 16, WIDE - SIDE * 2, 48, 0xFFD4ECD6);
        for (int y = 12; y < HIGH; y += 24) for (int side = 0; side < 2; side++) image.fillRect(side == 0 ? 10 : WIDE - 18, y - 4, 8, 8, 0xFF6E7274);
        for (int y = 0; y < HIGH; y += 4) for (int side = 0; side < 2; side++) image.fillRect(side == 0 ? SIDE - 6 : WIDE - SIDE + 5, y, 1, 2, 0xFFB4C0C2);
        final List<String> lines = text.lines().limit(Printer.LINES).toList();
        for (int row = 0; row < lines.size(); row++) {
            final String line = lines.get(row);
            for (int column = 0; column < Math.min(line.length(), Printer.COLUMNS); column++) {
                final byte[] glyph = Gpu.glyph(line.charAt(column));
                for (int y = 0; y < 16; y++) for (int x = 0; x < 8; x++) {
                    if ((glyph[y] >> 7 - x & 1) != 0) image.setPixelRGBA(SIDE + column * 8 + x, EDGE + row * 16 + y, 0xFF4A2A30);
                }
            }
        }
        texture = new DynamicTexture(image);
        texture.setFilter(true, false);
        minecraft.getTextureManager().register(PAGE, texture);
    }

    @Override
    public void removed() {
        if (texture != null) minecraft.getTextureManager().release(PAGE);
        texture = null;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.render(g, mouseX, mouseY, partial);
        // Whole dots of the real screen for each dot of the paper, unless even one is too many.
        final double scale = minecraft.getWindow().getGuiScale(), room = Math.min((width - 12) * scale / WIDE, (height - 12) * scale / HIGH);
        final double dots = (room >= 1 ? Math.floor(room) : room) / scale;
        g.pose().pushPose();
        g.pose().translate(Math.round((width - WIDE * dots) / 2 * scale) / scale, Math.round((height - HIGH * dots) / 2 * scale) / scale, 0);
        g.pose().scale((float) dots, (float) dots, 1);
        g.blit(PAGE, 0, 0, 0, 0, WIDE, HIGH, WIDE, HIGH);
        g.pose().popPose();
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        onClose();
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
