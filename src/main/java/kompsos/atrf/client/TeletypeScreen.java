package kompsos.atrf.client;

import kompsos.atrf.block.TeletypeBlockEntity;
import kompsos.atrf.net.GearPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/** The paper of a teletype, close up. Every key goes out as it is pressed, so nothing can be taken back. */
final class TeletypeScreen extends Screen {
    private static final int CELL = 7, ROW = 10;

    private final TeletypeBlockEntity teletype;
    private final StringBuilder typed = new StringBuilder();

    TeletypeScreen(TeletypeBlockEntity teletype) {
        super(teletype.getBlockState().getBlock().getName());
        this.teletype = teletype;
    }

    @Override
    public void tick() {
        if (teletype.isRemoved() || !minecraft.player.canInteractWithBlock(teletype.getBlockPos(), 2)) {
            onClose();
            return;
        }
        send();
    }

    private void send() {
        if (typed.isEmpty()) return;
        final CompoundTag tag = new CompoundTag();
        final int most = Math.min(typed.length(), 400);
        tag.putString("type", typed.substring(0, most));
        typed.delete(0, most);
        PacketDistributor.sendToServer(new GearPayload(teletype.getBlockPos(), tag));
    }

    @Override
    public void removed() {
        send();
    }

    @Override
    public boolean charTyped(char c, int modifiers) {
        typed.append(c);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) typed.append('\n');
        else if (isPaste(key)) typed.append(minecraft.keyboardHandler.getClipboard());
        else return super.keyPressed(key, scan, modifiers);
        return true;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.render(g, mouseX, mouseY, partial);
        final int wide = TeletypeBlockEntity.WIDE * CELL + 48, x = (width - wide) / 2, bottom = height - 56, rows = (bottom - 24) / ROW;
        g.fill(x, 0, x + wide, bottom, 0xFFF1EEE2);
        for (int y = bottom % 18; y < bottom; y += 18) for (int side : new int[]{x + 5, x + wide - 11}) g.fill(side, y, side + 6, y + 6, 0xFFB9B5A6);
        final List<String> lines = teletype.lines();
        for (int i = 0; i < Math.min(rows, lines.size()); i++) {
            final String line = lines.get(lines.size() - 1 - i);
            final int y = bottom - 14 - i * ROW;
            for (int c = 0; c < line.length(); c++) g.drawString(font, String.valueOf(line.charAt(c)), x + 24 + c * CELL, y, 0xFF2A2A30, false);
        }
        final int column = Math.min(lines.getLast().length(), TeletypeBlockEntity.WIDE - 1);
        g.fill(x - 14, bottom, x + wide + 14, bottom + 12, 0xFF24252A);
        g.fill(x + 22 + column * CELL, bottom - 4, x + 31 + column * CELL, bottom + 4, 0xFF9AA0A8);
        g.drawCenteredString(font, Component.translatable(teletype.connected() ? "screen.atrf.teletype" : "screen.atrf.teletype.alone"), width / 2, bottom + 22, 0xD8D8D0);
        g.drawCenteredString(font, Component.translatable("screen.atrf.teletype.leave"), width / 2, bottom + 34, 0x9A9A94);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
