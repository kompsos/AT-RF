package kompsos.atrf.client;

import kompsos.atrf.block.ComputerBlockEntity;
import kompsos.atrf.net.PowerPayload;
import kompsos.atrf.block.DeskBlock;
import kompsos.atrf.block.DeskBlockEntity;
import kompsos.atrf.block.LaptopBlockEntity;
import kompsos.atrf.block.Monitor;
import kompsos.atrf.vm.Terminal;
import net.minecraft.client.gui.GuiGraphics;
import net.neoforged.neoforge.network.PacketDistributor;

/** The close-up view: the monitor fills the screen. Opens when a player sneaks and clicks. */
public final class ComputerScreen extends KeyboardScreen {
    private static final int INNER = 0xFF2E2E33;
    private static final int W = ScreenPicture.WIDTH, H = ScreenPicture.HEIGHT;
    /** Frame around the picture, and the strip with the power button below it, in screen pixels. */
    private static final int FRAME = 28, INSET = 8, STRIP = 34, BUTTON = 22;

    /** A monitor, or the dark frame of a laptop. */
    private final boolean laptop;
    private final Monitor kind;
    private final int body, bright, shade;
    private double scale; // Window pixels per computer pixel.
    private double left, top; // Of the picture, in window pixels.

    public ComputerScreen(ComputerBlockEntity computer, ComputerBlockEntity seat) {
        super(computer, seat);
        laptop = computer.shownOn() instanceof LaptopBlockEntity;
        kind = computer.shownOn() instanceof DeskBlockEntity desk ? desk.monitor() : Monitor.VIEWSCULK_14;
        body = laptop ? 0xFF55585F : 0xFF000000 | kind.body;
        bright = laptop ? 0xFF6E727A : 0xFF000000 | kind.bright;
        shade = laptop ? 0xFF3B3D43 : 0xFF000000 | kind.shade;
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
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.render(g, mouseX, mouseY, partial);
        final float gui = (float) minecraft.getWindow().getGuiScale();
        g.pose().pushPose();
        g.pose().translate(left / gui, top / gui, 0);
        g.pose().scale((float) scale / gui, (float) scale / gui, 1);

        // Monitor
        final int bottom = H + FRAME + STRIP;
        g.fill(-FRAME, -FRAME, W + FRAME, bottom, shade);
        g.fill(-FRAME, -FRAME, W + FRAME - 4, bottom - 4, bright);
        g.fill(-FRAME + 4, -FRAME + 4, W + FRAME - 4, bottom - 4, body);
        g.fill(-INSET, -INSET, W + INSET, H + INSET, shade);
        g.fill(-INSET, -INSET, W + INSET - 3, H + INSET - 3, INNER);

        // Badge, button and lights
        final int middle = H + FRAME + (STRIP - FRAME) / 2;
        g.pose().pushPose();
        g.pose().translate(4, middle - 7, 0);
        g.pose().scale(2, 2, 1);
        g.drawString(font, computer.shownOn() instanceof LaptopBlockEntity portable ? portable.kind().model.brand().toUpperCase(java.util.Locale.ROOT) : kind.badge, 0, 0, laptop ? 0xFFC9CCD2 : 0xFF000000 | kind.ink, false);
        g.pose().popPose();
        final boolean on = computer.getBlockState().getValue(DeskBlock.ON);
        final ComputerBlockEntity monitor = computer.shownOn();
        final boolean pressed = computer.buttonTicks < 4;
        final int bx = W - BUTTON - 4, by = middle - BUTTON / 2;
        g.fill(bx, by, bx + BUTTON, by + BUTTON, 0xFF6E6C62);
        g.fill(bx, by, bx + BUTTON - 2, by + BUTTON - 2, pressed ? 0xFF807D71 : 0xFFB5B2A4);
        g.fill(bx + 2, by + 2, bx + BUTTON - 2, by + BUTTON - 2, pressed ? 0xFF8C897C : 0xFFA3A093);
        light(g, bx - 22, middle, on, 0xFF9DFF5A, 0xFF24401A);
        light(g, bx - 42, middle, on && computer.screen.diskBusy, 0xFFFFB52E, 0xFF4A3410);

        if (monitor != null && monitor.lit) picture(g, monitor, partial);
        g.pose().popPose();

        g.drawCenteredString(font, hint(), width / 2, height - 12, 0xFFB8B8B8);
    }

    private void light(GuiGraphics g, int x, int middle, boolean on, int bright, int dark) {
        g.fill(x, middle - 4, x + 12, middle + 4, shade);
        g.fill(x + 1, middle - 3, x + 11, middle + 3, on ? bright : dark);
    }

    private void picture(GuiGraphics g, ComputerBlockEntity monitor, float partial) {
        final float t = monitor.tubeTicks + partial, open = laptop || kind.flat() ? 1 : Math.clamp((t - 3) / 5, 0.01F, 1), bright = Math.clamp((t - 3) / 22, 0, 1);
        if (!laptop) computer.screen.setAmber(kind.amber());
        final ScreenPicture picture = ScreenPicture.of(computer.screen);
        picture.setFilter(scale % 1 != 0, false);
        g.pose().pushPose();
        g.pose().translate(0, H / 2F * (1 - open), 0);
        g.pose().scale(1, open, 1);
        g.blit(picture.id, 0, 0, W, H, 0, 0, picture.width(), picture.height(), picture.width(), picture.height());
        if (bright < 1) g.fill(0, 0, W, H, (int) (190 * (1 - bright)) << 24);
        final int cursor = computer.screen.graphics() ? -1 : computer.screen.cursor;
        if (cursor >= 0 && open == 1 && DeskRenderer.cursorVisible()) {
            final int x = cursor % Terminal.COLS * 8, y = cursor / Terminal.COLS * 16;
            g.fill(x, y + 13, x + 8, y + 15, 0xFF000000 | ScreenPicture.rgb(7, computer.screen));
        }
        g.pose().popPose();
    }

    @Override
    protected double[] onPicture(double x, double y) {
        return new double[]{(x - left) / scale / W, (y - top) / scale / H};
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
}
