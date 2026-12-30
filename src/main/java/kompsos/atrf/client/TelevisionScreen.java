package kompsos.atrf.client;

import kompsos.atrf.block.TelevisionBlockEntity;
import kompsos.atrf.net.GearPayload;
import kompsos.atrf.radio.Picture;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/** A television from close by. */
final class TelevisionScreen extends Screen {
    private final TelevisionBlockEntity tv;

    TelevisionScreen(TelevisionBlockEntity tv) {
        super(Component.translatable("block.atrf.stony_trinibrick"));
        this.tv = tv;
    }

    private void press(String what, int value) {
        final CompoundTag tag = new CompoundTag();
        tag.putString("do", what);
        tag.putInt("value", value);
        PacketDistributor.sendToServer(new GearPayload(tv.getBlockPos(), tag));
    }

    @Override
    protected void init() {
        final String[] what = {"power", "channel", "channel", "volume", "volume"};
        final int[] value = {0, -1, 1, -1, 1};
        for (int i = 0; i < 5; i++) {
            final int k = i;
            addRenderableWidget(Button.builder(Component.translatable("screen.atrf.tv." + what[i] + (value[i] == 0 ? "" : value[i] < 0 ? ".down" : ".up")), b -> press(what[k], value[k]))
                    .bounds(width / 2 - 155 + i * 63, height - 26, 58, 20).build());
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.render(g, mouseX, mouseY, partial);
        final int high = Math.min(height - 48, (width - 30) * Picture.HEIGHT / Picture.WIDTH), wide = high * Picture.WIDTH / Picture.HEIGHT, x = (width - wide) / 2, y = (height - 28 - high) / 2;
        g.fill(x - 8, y - 8, x + wide + 8, y + high + 8, 0xFF1C1D21);
        g.fill(x - 2, y - 2, x + wide + 2, y + high + 2, 0xFF08080A);
        if (!tv.on()) return;
        g.blit(TvPictures.of(tv), x, y, wide, high, 0, 0, Picture.WIDTH, Picture.HEIGHT, Picture.WIDTH, Picture.HEIGHT);
        final String label = GearRenderer.label(tv);
        if (label == null) return;
        g.pose().pushPose();
        g.pose().translate(x + 10, y + 10, 0);
        g.pose().scale(2, 2, 1);
        g.drawString(font, label, 0, 0, 0xFF5CFF5C);
        g.pose().popPose();
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        switch (key) {
            case GLFW.GLFW_KEY_UP -> press("channel", 1);
            case GLFW.GLFW_KEY_DOWN -> press("channel", -1);
            case GLFW.GLFW_KEY_RIGHT -> press("volume", 1);
            case GLFW.GLFW_KEY_LEFT -> press("volume", -1);
            default -> {
                return super.keyPressed(key, scan, modifiers);
            }
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double across, double up) {
        press("channel", up > 0 ? 1 : -1);
        return true;
    }

    @Override
    public void tick() {
        if (tv.isRemoved() || minecraft.player.distanceToSqr(tv.getBlockPos().getCenter()) > 100) onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
