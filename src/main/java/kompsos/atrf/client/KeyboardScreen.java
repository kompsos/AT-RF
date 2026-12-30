package kompsos.atrf.client;

import com.mojang.blaze3d.platform.InputConstants;
import kompsos.atrf.block.DeskBlock;
import kompsos.atrf.block.ComputerBlockEntity;
import kompsos.atrf.block.HeldLaptop;
import kompsos.atrf.net.KeysPayload;
import kompsos.atrf.net.MousePayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Sends what the player types to the keyboard of a computer. */
public abstract class KeyboardScreen extends Screen {
    /** The computer, and the space with the piece the player clicked. */
    protected final ComputerBlockEntity computer, seat;

    protected KeyboardScreen(ComputerBlockEntity computer, ComputerBlockEntity seat) {
        super(Component.translatable("item.atrf.dellslate_433d"));
        this.computer = computer;
        this.seat = seat;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void tick() {
        if (computer.isRemoved() || seat.isRemoved() || !(seat instanceof HeldLaptop held ? held.open() : minecraft.player.canInteractWithBlock(seat.getBlockPos(), 2))) onClose();
        if (computer.screen.ownPointer != sent) sendMouse(0);
    }

    // ------------------------------------------------------------------ mouse

    private int buttons, sent = -1;
    /** The real cursor is left alone after {@link #press}. */
    private boolean scripted;

    /** Where a point of the window, in its own pixels, is on the picture. From 0 to 1, or null when it isn't in sight. */
    protected abstract double[] onPicture(double x, double y);

    private boolean usesMouse() {
        return computer.screen.graphics() && computer.mouseAt() != null;
    }

    /** Moves the pointer on the picture along. Returns false when the cursor is somewhere else. */
    private boolean point() {
        if (!usesMouse()) return false;
        final var mouse = minecraft.mouseHandler;
        final double toPixels = (double) minecraft.getWindow().getWidth() / minecraft.getWindow().getScreenWidth();
        return pointAt(onPicture(mouse.xpos() * toPixels, mouse.ypos() * toPixels));
    }

    private boolean pointAt(double[] at) {
        if (at == null) return false;
        final boolean inside = at[0] >= 0 && at[0] < 1 && at[1] >= 0 && at[1] < 1;
        if (!inside && buttons == 0) return false;
        final int x = Mth.clamp((int) (at[0] * computer.screen.width), 0, computer.screen.width - 1), y = Mth.clamp((int) (at[1] * computer.screen.height), 0, computer.screen.height - 1);
        computer.screen.ownPointer = y << 16 | x;
        return true;
    }

    private void sendMouse(int wheel) {
        final BlockPos mouse = computer.mouseAt();
        final int at = computer.screen.ownPointer;
        if (mouse == null || at < 0) return;
        sent = at;
        PacketDistributor.sendToServer(new MousePayload(mouse, at & 0xFFFF, at >> 16, buttons, wheel));
    }

    /** Moves the mouse to a dot of the picture and clicks, for checks that have no real mouse. */
    public void press(int x, int y, boolean down) {
        scripted = true;
        computer.screen.ownPointer = y << 16 | x;
        buttons = down ? 1 : 0;
        sendMouse(0);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        final boolean over = !scripted && minecraft.isWindowActive() && point();
        GLFW.glfwSetInputMode(minecraft.getWindow().getWindow(), GLFW.GLFW_CURSOR, over ? GLFW.GLFW_CURSOR_HIDDEN : GLFW.GLFW_CURSOR_NORMAL);
        super.render(g, mouseX, mouseY, partial);
    }

    @Override
    public void removed() {
        if (buttons != 0) {
            buttons = 0;
            sendMouse(0);
        }
        computer.screen.ownPointer = -1;
        GLFW.glfwSetInputMode(minecraft.getWindow().getWindow(), GLFW.GLFW_CURSOR, GLFW.GLFW_CURSOR_NORMAL);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (button > 2 || !point()) return super.mouseClicked(x, y, button);
        buttons |= 1 << button;
        sendMouse(0);
        return true;
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (button > 2 || (buttons >> button & 1) == 0) return super.mouseReleased(x, y, button);
        point();
        buttons &= ~(1 << button);
        sendMouse(0);
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double sideways, double wheel) {
        if (!point()) return false;
        sendMouse(wheel > 0 ? 1 : -1);
        return true;
    }

    // ------------------------------------------------------------------ keyboard

    protected boolean canType() {
        return computer.getBlockState().getValue(DeskBlock.ON) && computer.keyboardAt() != null;
    }

    /** Escape went to the computer. */
    protected void escaped() {}

    protected Component hint() {
        if (!computer.getBlockState().getValue(DeskBlock.ON)) return Component.translatable("screen.atrf.off");
        return Component.translatable(computer.keyboardAt() == null ? "screen.atrf.no_keyboard" : "screen.atrf.keys");
    }

    @Override
    public boolean charTyped(char c, int modifiers) {
        if (c >= ' ' && c != 127) send(String.valueOf(c));
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            // Programs get plain Escape. When there is nothing to type on it steps away too.
            if ((modifiers & GLFW.GLFW_MOD_SHIFT) != 0 || !canType()) onClose();
            else {
                send("\u001b");
                escaped();
            }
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
        final BlockPos keyboard = computer.keyboardAt();
        if (keyboard == null) return;
        final byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        for (int i = 0; i < bytes.length; i += KeysPayload.MAX) {
            PacketDistributor.sendToServer(new KeysPayload(keyboard, Arrays.copyOfRange(bytes, i, Math.min(bytes.length, i + KeysPayload.MAX))));
        }
    }
}
