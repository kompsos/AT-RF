package kompsos.atrf.client;

import com.mojang.blaze3d.platform.InputConstants;
import kompsos.atrf.block.ComputerBlockEntity;
import kompsos.atrf.net.KeysPayload;
import kompsos.atrf.net.PowerPayload;
import kompsos.atrf.vm.MachineSpec;
import kompsos.atrf.vm.Terminal;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Sitting at the computer: the monitor fills the view and the keyboard goes to the machine. */
public final class ComputerScreen extends Screen {
    private static final int CASE = 0xFFC9C6B6, LIGHT = 0xFFDEDBCD, SHADE = 0xFF9D9A8C, INNER = 0xFF2E2E33;
    private static final int W = ScreenPicture.WIDTH, H = ScreenPicture.HEIGHT;
    /** Frame around the picture, and the strip with the power button below it, in screen pixels. */
    private static final int FRAME = 28, INSET = 8, STRIP = 34, BUTTON = 22;

    private final ComputerBlockEntity computer;
    private double scale; // Window pixels per computer pixel.
    private double left, top; // Of the picture, in window pixels.

    public ComputerScreen(ComputerBlockEntity computer) {
        super(computer.getBlockState().getBlock().getName());
        this.computer = computer;
    }

    @Override
    protected void init() {
        final double w = minecraft.getWindow().getWidth(), h = minecraft.getWindow().getHeight();
        final double textRoom = 14 * minecraft.getWindow().getGuiScale();
        scale = Math.min(w / (W + 2 * FRAME), (h - textRoom) / (H + 2 * FRAME + STRIP));
        // Whole numbers keep the letters sharp. In a small window, readable wins over sharp.
        if (scale >= 1) scale = Math.floor(scale);
        left = Math.floor((w - W * scale) / 2);
        top = Math.floor((h - textRoom - (H + STRIP) * scale) / 2);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void tick() {
        if (computer.isRemoved() || !minecraft.player.canInteractWithBlock(computer.getBlockPos(), 2)) onClose();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.render(g, mouseX, mouseY, partial);
        final float gui = (float) minecraft.getWindow().getGuiScale();
        g.pose().pushPose();
        g.pose().translate(left / gui, top / gui, 0);
        g.pose().scale((float) scale / gui, (float) scale / gui, 1);

        // Monitor
        final int bottom = H + FRAME + STRIP;
        g.fill(-FRAME, -FRAME, W + FRAME, bottom, SHADE);
        g.fill(-FRAME, -FRAME, W + FRAME - 4, bottom - 4, LIGHT);
        g.fill(-FRAME + 4, -FRAME + 4, W + FRAME - 4, bottom - 4, CASE);
        g.fill(-INSET, -INSET, W + INSET, H + INSET, SHADE);
        g.fill(-INSET, -INSET, W + INSET - 3, H + INSET - 3, INNER);

        // Badge, button and lights
        final MachineSpec spec = MachineSpec.DELLSLATE_433;
        final int middle = H + FRAME + (STRIP - FRAME) / 2;
        g.pose().pushPose();
        g.pose().translate(4, middle - 7, 0);
        g.pose().scale(2, 2, 1);
        g.drawString(font, spec.brand().toUpperCase(java.util.Locale.ROOT), 0, 0, 0xFF2F5FA8, false);
        g.pose().popPose();
        final boolean pressed = computer.buttonTicks < 4;
        final int bx = W - BUTTON - 4, by = middle - BUTTON / 2;
        g.fill(bx, by, bx + BUTTON, by + BUTTON, 0xFF6E6C62);
        g.fill(bx, by, bx + BUTTON - 2, by + BUTTON - 2, pressed ? 0xFF807D71 : 0xFFB5B2A4);
        g.fill(bx + 2, by + 2, bx + BUTTON - 2, by + BUTTON - 2, pressed ? 0xFF8C897C : 0xFFA3A093);
        light(g, bx - 22, middle, computer.lit, 0xFF9DFF5A, 0xFF24401A);
        light(g, bx - 42, middle, computer.lit && computer.screen.diskBusy, 0xFFFFB52E, 0xFF4A3410);

        if (computer.lit) picture(g, partial);
        g.pose().popPose();

        final Component hint = Component.translatable(computer.lit ? "screen.atrf.keys" : "screen.atrf.off");
        g.drawCenteredString(font, hint, width / 2, height - 12, 0xFFB8B8B8);
    }

    private static void light(GuiGraphics g, int x, int middle, boolean on, int bright, int dark) {
        g.fill(x, middle - 4, x + 12, middle + 4, SHADE);
        g.fill(x + 1, middle - 3, x + 11, middle + 3, on ? bright : dark);
    }

    private void picture(GuiGraphics g, float partial) {
        final float t = computer.tubeTicks + partial, open = Math.clamp((t - 3) / 5, 0.01F, 1), bright = Math.clamp((t - 3) / 22, 0, 1);
        final ScreenPicture picture = ScreenPicture.of(computer.screen);
        picture.setFilter(scale % 1 != 0, false);
        g.pose().pushPose();
        g.pose().translate(0, H / 2F * (1 - open), 0);
        g.pose().scale(1, open, 1);
        g.blit(picture.id, 0, 0, 0, 0, W, H, W, H);
        if (bright < 1) g.fill(0, 0, W, H, (int) (190 * (1 - bright)) << 24);
        final int cursor = computer.screen.cursor;
        if (cursor >= 0 && open == 1 && ComputerRenderer.cursorVisible()) {
            final int x = cursor % Terminal.COLS * 8, y = cursor / Terminal.COLS * 16;
            g.fill(x, y + 13, x + 8, y + 15, 0xFF000000 | ScreenPicture.rgb(7));
        }
        g.pose().popPose();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        final double gui = minecraft.getWindow().getGuiScale();
        final double x = (mouseX * gui - left) / scale, y = (mouseY * gui - top) / scale;
        final int middle = H + FRAME + (STRIP - FRAME) / 2;
        if (button == 0 && x >= W - BUTTON - 4 && x < W - 4 && Math.abs(y - middle) <= BUTTON / 2.0) {
            PacketDistributor.sendToServer(new PowerPayload(computer.getBlockPos()));
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean charTyped(char c, int modifiers) {
        if (c >= ' ' && c != 127) send(String.valueOf(c));
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            if (hasShiftDown()) send("\u001b");
            else onClose();
            return true;
        }
        if (hasControlDown() && hasShiftDown() && key == GLFW.GLFW_KEY_V) {
            send(minecraft.keyboardHandler.getClipboard().replace("\r\n", "\r").replace('\n', '\r'));
            return true;
        }
        if (hasControlDown() && !hasAltDown() && key >= InputConstants.KEY_A && key <= InputConstants.KEY_Z) {
            send(String.valueOf((char) (key - InputConstants.KEY_A + 1)));
            return true;
        }
        final String arrow = computer.screen.appCursorKeys ? "\u001bO" : "\u001b[";
        final String keys = switch (key) {
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> "\r";
            case GLFW.GLFW_KEY_BACKSPACE -> "\u007f";
            case GLFW.GLFW_KEY_TAB -> "\t";
            case GLFW.GLFW_KEY_UP -> arrow + "A";
            case GLFW.GLFW_KEY_DOWN -> arrow + "B";
            case GLFW.GLFW_KEY_RIGHT -> arrow + "C";
            case GLFW.GLFW_KEY_LEFT -> arrow + "D";
            case GLFW.GLFW_KEY_HOME -> "\u001b[1~";
            case GLFW.GLFW_KEY_INSERT -> "\u001b[2~";
            case GLFW.GLFW_KEY_DELETE -> "\u001b[3~";
            case GLFW.GLFW_KEY_END -> "\u001b[4~";
            case GLFW.GLFW_KEY_PAGE_UP -> "\u001b[5~";
            case GLFW.GLFW_KEY_PAGE_DOWN -> "\u001b[6~";
            case GLFW.GLFW_KEY_F1 -> "\u001bOP";
            case GLFW.GLFW_KEY_F2 -> "\u001bOQ";
            case GLFW.GLFW_KEY_F3 -> "\u001bOR";
            case GLFW.GLFW_KEY_F4 -> "\u001bOS";
            case GLFW.GLFW_KEY_F5 -> "\u001b[15~";
            case GLFW.GLFW_KEY_F6 -> "\u001b[17~";
            case GLFW.GLFW_KEY_F7 -> "\u001b[18~";
            case GLFW.GLFW_KEY_F8 -> "\u001b[19~";
            case GLFW.GLFW_KEY_F9 -> "\u001b[20~";
            case GLFW.GLFW_KEY_F10 -> "\u001b[21~";
            default -> null;
        };
        if (keys != null) send(keys);
        return keys != null; // Letters go on to charTyped.
    }

    private void send(String text) {
        final byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        for (int i = 0; i < bytes.length; i += KeysPayload.MAX) {
            PacketDistributor.sendToServer(new KeysPayload(computer.getBlockPos(), Arrays.copyOfRange(bytes, i, Math.min(bytes.length, i + KeysPayload.MAX))));
        }
    }
}
