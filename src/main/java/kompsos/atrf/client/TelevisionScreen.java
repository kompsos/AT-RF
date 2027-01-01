package kompsos.atrf.client;

import kompsos.atrf.block.TelevisionBlockEntity;
import kompsos.atrf.net.GearPayload;
import kompsos.atrf.radio.Broadcast;
import kompsos.atrf.radio.Picture;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/** A television from close by. */
final class TelevisionScreen extends Screen {
    private final TelevisionBlockEntity tv;

    TelevisionScreen(TelevisionBlockEntity tv) {
        super(tv.getBlockState().getBlock().getName());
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
        final List<String> keys = new ArrayList<>(List.of("power", "channel.down", "channel.up", "volume.down", "volume.up"));
        if (tv.set.portable()) keys.add("band");
        row(keys, height - 26);
        if (tv.deck() != null) row(List.of("eject", "stop", "rew", "play", "ff", "rec"), height - 48);
    }

    private void row(List<String> keys, int y) {
        final int each = Math.min(63, (width - 6) / keys.size());
        for (int i = 0; i < keys.size(); i++) {
            final String key = keys.get(i), what = key.split("\\.")[0];
            final int value = key.endsWith(".down") ? -1 : key.endsWith(".up") ? 1 : 0;
            addRenderableWidget(Button.builder(Component.translatable("screen.atrf.tv." + key), b -> press(what, value))
                    .bounds((width - each * keys.size()) / 2 + i * each + 2, y, each - 4, 20).build());
        }
    }

    /** How high the buttons below the picture are. */
    private int below() {
        return tv.deck() == null ? 28 : 50;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.render(g, mouseX, mouseY, partial);
        final int high = Math.min(height - 20 - below(), (width - 30) * Picture.HEIGHT / Picture.WIDTH), wide = high * Picture.WIDTH / Picture.HEIGHT, x = (width - wide) / 2, y = (height - below() - high) / 2;
        g.fill(x - 8, y - 8, x + wide + 8, y + high + 8, 0xFF1C1D21);
        g.fill(x - 2, y - 2, x + wide + 2, y + high + 2, 0xFF08080A);
        if (!tv.shows()) {
            if (tv.on()) g.drawCenteredString(font, tv.band() == TelevisionBlockEntity.Band.FM ? "FM " + Broadcast.name(tv.khz()) : "AM " + tv.khz(), width / 2, y + high / 2 - 4, 0xFFB8B8B8);
            return;
        }
        g.blit(TvPictures.of(tv), x, y, wide, high, 0, 0, Picture.WIDTH, Picture.HEIGHT, Picture.WIDTH, Picture.HEIGHT);
        final String label = GearRenderer.label(tv), deck = GearRenderer.deckLabel(tv);
        g.pose().pushPose();
        g.pose().translate(x + 10, y + 10, 0);
        g.pose().scale(2, 2, 1);
        final int ink = 0xFF000000 | GearRenderer.ink(tv);
        if (label != null) g.drawString(font, label, 0, 0, ink);
        if (deck != null) g.drawString(font, deck, 0, 11, ink);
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
