package kompsos.atrf.client;

import com.mojang.blaze3d.platform.InputConstants;
import kompsos.atrf.block.DeskBlock;
import kompsos.atrf.block.DeskBlockEntity;
import kompsos.atrf.net.KeysPayload;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Sends what the player types to the keyboard of a computer. */
public abstract class KeyboardScreen extends Screen {
    /** The computer, and the space with the piece the player clicked. */
    protected final DeskBlockEntity computer, seat;

    protected KeyboardScreen(DeskBlockEntity computer, DeskBlockEntity seat) {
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
        if (computer.isRemoved() || seat.isRemoved() || !minecraft.player.canInteractWithBlock(seat.getBlockPos(), 2)) onClose();
    }

    protected boolean canType() {
        return computer.getBlockState().getValue(DeskBlock.ON) && computer.cable(DeskBlockEntity.KEYBOARD) != null;
    }

    protected Component hint() {
        if (!computer.getBlockState().getValue(DeskBlock.ON)) return Component.translatable("screen.atrf.off");
        return Component.translatable(computer.cable(DeskBlockEntity.KEYBOARD) == null ? "screen.atrf.no_keyboard" : "screen.atrf.keys");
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
        final BlockPos keyboard = computer.cable(DeskBlockEntity.KEYBOARD);
        if (keyboard == null) return;
        final byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        for (int i = 0; i < bytes.length; i += KeysPayload.MAX) {
            PacketDistributor.sendToServer(new KeysPayload(keyboard, Arrays.copyOfRange(bytes, i, Math.min(bytes.length, i + KeysPayload.MAX))));
        }
    }
}
