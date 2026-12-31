package kompsos.atrf.client;

import kompsos.atrf.block.DeskBlock;
import kompsos.atrf.block.HeldLaptop;
import kompsos.atrf.block.LaptopBlock;
import kompsos.atrf.net.PowerPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/** Using a laptop in the own hands. {@link HeldView} draws it. */
public final class HeldScreen extends KeyboardScreen {
    private static final int HINT_TICKS = 80, READY = 16;
    /** The glass lies a little deeper than its frame. */
    private static final double GLASS = -0.17, RIM = 9.2;

    private final HeldLaptop laptop;
    /** The key for walking went down, and no other one since. It counts when it goes up, so that Alt+Tab does nothing here. */
    private boolean walkKey;
    private int ticks, hintUntil = HINT_TICKS, escapedAt = -100;

    public HeldScreen(HeldLaptop laptop) {
        super(laptop, laptop);
        this.laptop = laptop;
    }

    /** For checks in a window that is never the active one. */
    public static void walk() {
        HeldView.walk();
    }

    @Override
    public void tick() {
        super.tick();
        ticks++;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        walkKey = HeldView.WALK.matches(key, scan);
        return walkKey || super.keyPressed(key, scan, modifiers);
    }

    @Override
    public boolean keyReleased(int key, int scan, int modifiers) {
        if (!walkKey || !HeldView.WALK.matches(key, scan)) return super.keyReleased(key, scan, modifiers);
        walkKey = false;
        if (minecraft.isWindowActive()) HeldView.walk();
        return true;
    }

    @Override
    protected void escaped() {
        if (ticks - escapedAt < 20) hintUntil = ticks + HINT_TICKS;
        escapedAt = ticks;
    }

    @Override
    protected Component hint() {
        final boolean on = laptop.getBlockState().getValue(DeskBlock.ON);
        return on ? Component.translatable("screen.atrf.held", HeldView.WALK.getTranslatedKeyMessage()) : laptop.percent() <= 0 ? Component.translatable("message.atrf.use.no_power") : super.hint();
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {} // The world stays in view.

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.render(g, mouseX, mouseY, partial);
        if (ticks > hintUntil && canType()) return;
        final int w = font.width(hint());
        g.fill(width / 2 - w / 2 - 4, height - 16, width / 2 + w / 2 + 4, height - 3, 0x90000000);
        g.drawCenteredString(font, hint(), width / 2, height - 13, 0xFFD8D8D8);
    }

    /** A point of the open screen: how far from its left edge as the model has it, and how far from the hinge. */
    private double[] onLid(double x, double y) {
        final Vec3 hinge = LaptopBlock.onScreen(0, 0, GLASS), up = LaptopBlock.onScreen(0, 1, GLASS).subtract(hinge), out = LaptopBlock.onScreen(0, 0, GLASS + 1).subtract(hinge);
        final Vec3 hit = laptop.screenTicks < READY ? null : HeldView.meet(HeldView.ray(laptop, x, y), hinge, out);
        return hit == null ? null : new double[]{hit.x, hit.subtract(hinge).dot(up)};
    }

    @Override
    protected double[] onPicture(double x, double y) {
        final double[] at = onLid(x, y);
        return at == null ? null : new double[]{(LaptopRenderer.LEFT - at[0]) / (LaptopRenderer.LEFT - LaptopRenderer.RIGHT), (LaptopRenderer.TOP - at[1]) / (LaptopRenderer.TOP - LaptopRenderer.BOTTOM)};
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        final double gui = minecraft.getWindow().getGuiScale();
        final double[] lid = onLid(mouseX * gui, mouseY * gui);
        final boolean onLid = lid != null && lid[0] > 1 && lid[0] < 15 && lid[1] > 0 && lid[1] < LaptopBlock.SCREEN;
        if (button == 0 && hasShiftDown() && onLid) {
            minecraft.setScreen(new ComputerScreen(laptop, laptop));
            return true;
        }
        if (super.mouseClicked(mouseX, mouseY, button)) return true;
        if (button != 0 || lid == null) return false;
        if (onLid) {
            if (lid[1] > RIM) onClose();
            return true;
        }
        final Vec3 keys = HeldView.meet(HeldView.ray(laptop, mouseX * gui, mouseY * gui), new Vec3(0, LaptopBlock.BASE, 0), new Vec3(0, 1, 0));
        if (keys == null || !LaptopBlock.BUTTON.inflate(0.5, 1, 0.5).contains(keys)) return false;
        PacketDistributor.sendToServer(new PowerPayload(laptop.getBlockPos()));
        return true;
    }
}
