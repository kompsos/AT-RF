package kompsos.atrf.client;

import kompsos.atrf.radio.Picture;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/** A photo held close to the eyes. */
final class PhotoScreen extends Screen {
    private final UUID photo;

    PhotoScreen(UUID photo) {
        super(Component.translatable("item.atrf.photo"));
        this.photo = photo;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.render(g, mouseX, mouseY, partial);
        final int high = Math.min(height - 60, (width - 40) * Picture.HEIGHT / Picture.WIDTH), wide = high * Picture.WIDTH / Picture.HEIGHT;
        final int x = (width - wide) / 2, y = (height - high) / 2 - 6, edge = Math.max(4, high / 24);
        g.fill(x - edge, y - edge, x + wide + edge, y + high + edge * 3, 0xFFF0EEE6);
        final ResourceLocation picture = PhotoPictures.of(photo);
        if (picture == null) g.fill(x, y, x + wide, y + high, 0xFF33363C);
        else g.blit(picture, x, y, wide, high, 0, 0, Picture.WIDTH, Picture.HEIGHT, Picture.WIDTH, Picture.HEIGHT);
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
