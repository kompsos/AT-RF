package kompsos.atrf.client;

import com.mojang.blaze3d.platform.NativeImage;
import kompsos.atrf.AtRf;
import kompsos.atrf.block.RadioBlockEntity;
import kompsos.atrf.block.Rig;
import kompsos.atrf.net.GearPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/** The front of a radio, close up: tuning, signal meter, and for the transceiver a picture of all signals nearby. */
final class RadioScreen extends Screen {
    private static final int WIDE = 288, HIGH = 214, ROWS = 56, BINS = RadioBlockEntity.SCOPE;
    private static final ResourceLocation WATERFALL = AtRf.id("waterfall");

    private final RadioBlockEntity radio;
    private final List<Runnable> labels = new ArrayList<>();
    private NativeImage water;
    private DynamicTexture texture;
    private int left, top, drawn, ticks, last, wanted;
    private double wheel;

    RadioScreen(RadioBlockEntity radio) {
        super(radio.getBlockState().getBlock().getName());
        this.radio = radio;
        drawn = radio.scopes;
        last = wanted = hertz();
    }

    private void act(String what, int value) {
        final CompoundTag tag = new CompoundTag();
        tag.putString("do", what);
        tag.putInt("value", value);
        PacketDistributor.sendToServer(new GearPayload(radio.getBlockPos(), tag));
    }

    private void button(int x, int y, int wide, Supplier<Component> label, Runnable press) {
        final AbstractWidget button = addRenderableWidget(Button.builder(label.get(), b -> press.run()).bounds(left + x, top + y, wide, 16).build());
        labels.add(() -> button.setMessage(label.get()));
    }

    private static Component word(String key, Object... args) {
        return Component.translatable("screen.atrf.radio." + key, args);
    }

    /** Short wave bands go by their length, and everything else by its number. */
    private String band(int khz) {
        if (radio.rig.small()) return radio.rig == Rig.MIDLANTERN ? "ch " + Rig.channel(khz) : khz % 1000 == 0 ? khz / 1000 + "M" : String.format(Locale.ROOT, "%.1fM", khz / 1000.0);
        return khz < RadioBlockEntity.SHORT_WAVE ? Math.round(300_000F / khz / 5) * 5 + " m" : "2 m";
    }

    @Override
    protected void init() {
        labels.clear();
        left = (width - WIDE) / 2;
        top = Math.max(4, (height - HIGH) / 2 - 7);
        final int y = HIGH - 42;
        button(8, y, 50, () -> word(radio.on() ? "on" : "off"), () -> act("power", 0));
        button(62, y, 16, () -> Component.literal("-"), () -> act("volume", radio.volume() - 1));
        button(130, y, 16, () -> Component.literal("+"), () -> act("volume", radio.volume() + 1));
        button(150, y, 62, () -> word(radio.squelch() ? "quiet" : "open"), () -> act("squelch", 0));
        if (radio.rig.modes.size() > 1) button(216, y, 28, () -> Component.literal(radio.mode().name()), () -> act("mode", 0));
        if (radio.rig.watts != radio.rig.mostWatts) button(248, y, 32, () -> Component.literal(radio.watts() + "W"), () -> act("watts", 0));
        else if (radio.rig == Rig.SCANNER) button(248, y, 32, () -> word(radio.searching() ? "stop" : "scan"), () -> act("scan", 0));
        for (int i = 0; i < radio.rig.bands.size(); i++) {
            final int band = radio.rig.bands.get(i);
            final String name = band(band);
            button(8 + i * 46, HIGH - 22, 42, () -> Component.literal(name), () -> tune(band));
        }
        if (!radio.rig.old() && texture == null) {
            water = new NativeImage(BINS, ROWS, true);
            water.fillRect(0, 0, BINS, ROWS, 0xFF1A0E08);
            texture = new DynamicTexture(water);
            minecraft.getTextureManager().register(WATERFALL, texture);
        }
    }

    @Override
    public void removed() {
        if (texture != null) minecraft.getTextureManager().release(WATERFALL);
        texture = null;
    }

    @Override
    public void tick() {
        if (radio.isRemoved() || !minecraft.player.canInteractWithBlock(radio.getBlockPos(), 2)) {
            onClose();
            return;
        }
        if (ticks++ % 20 == 0) {
            final CompoundTag tag = new CompoundTag();
            tag.putBoolean("watch", true);
            PacketDistributor.sendToServer(new GearPayload(radio.getBlockPos(), tag));
        }
        if (hertz() != last) last = wanted = hertz();
        labels.forEach(Runnable::run);
    }

    // ---------------------------------------------------------------- tuning

    /** Several steps can be on their way to the server, so each starts from the last one that was asked for. */
    private void tune(int khz) {
        wanted = khz * 1000;
        act("tune", khz);
    }

    /** The same in Hz, for sideband and Morse. */
    private void tuneFinely(int hz) {
        wanted = hz;
        act("hz", hz);
    }

    private int hertz() {
        return radio.khz() * 1000 + radio.hz();
    }

    /** Turns the knob so many steps. The least step is the one of the wheel or the keys. */
    private void turn(int steps, int least) {
        if (radio.rig == Rig.MIDLANTERN) tune(radio.rig.step(wanted / 1000, steps, hasControlDown() ? 10 : 1));
        else if (!radio.mode().fine()) tune(wanted / 1000 + steps * (hasControlDown() ? 100 : hasShiftDown() ? 10 : least));
        else tuneFinely(wanted + steps * (hasAltDown() ? 10 : hasControlDown() ? 100_000 : hasShiftDown() ? 10_000 : 1000));
    }

    @Override
    public boolean mouseScrolled(double x, double y, double sideways, double up) {
        wheel += up;
        final int steps = (int) wheel;
        wheel -= steps;
        if (steps != 0) turn(steps, radio.rig.step);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_DOWN) turn(-1, 1);
        else if (key == GLFW.GLFW_KEY_RIGHT || key == GLFW.GLFW_KEY_UP) turn(1, 1);
        else return super.keyPressed(key, scan, modifiers);
        return true;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (super.mouseClicked(x, y, button)) return true;
        final double bin = (x - left - 16) / 2;
        if (radio.rig.old() || bin < 0 || bin >= BINS || y < top + 52 || y > top + 166) return false;
        tune(radio.khz() + (int) Math.round(bin) - BINS / 2);
        return true;
    }

    // ---------------------------------------------------------------- drawing

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.render(g, mouseX, mouseY, partial);
        if (!radio.rig.old()) modern(g, mouseX, mouseY);
        else old(g);
        g.drawCenteredString(font, word("volume", radio.volume()), left + 104, top + HIGH - 38, 0xE0E0DC);
        final String missing = !radio.on() ? null : radio.warming() ? "warming" : !radio.hasAntenna() ? "no_antenna" : null;
        if (missing != null) g.drawCenteredString(font, word(missing), width / 2, top + HIGH + 4, 0xFFB050);
        else g.drawCenteredString(font, word(radio.rig == Rig.MIDLANTERN ? "channels" : radio.mode().fine() ? "help_fine" : "help"), width / 2, top + HIGH + 4, 0x9A9A94);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.renderBackground(g, mouseX, mouseY, partial);
        final int body = radio.rig.old() ? 0xFF3E3E42 : 0xFF2B2D32;
        g.fill(left - 2, top - 2, left + WIDE + 2, top + HIGH + 2, 0xFF17181B);
        g.fill(left, top, left + WIDE, top + HIGH, body);
        g.fill(left, top, left + WIDE, top + 1, 0xFF5A5D64);
    }

    private void modern(GuiGraphics g, int mouseX, int mouseY) {
        g.fill(left + 8, top + 6, left + WIDE - 8, top + 44, 0xFF0C1418);
        if (radio.on()) {
            g.pose().pushPose();
            g.pose().translate(left + 16, top + 12, 0);
            g.pose().scale(3, 3, 1);
            g.drawString(font, String.format(Locale.ROOT, "%d.%03d", radio.khz() / 1000, radio.khz() % 1000), 0, 0, 0xFF7FF6FF, false);
            g.pose().popPose();
            if (radio.mode().fine() && radio.rig != Rig.MIDLANTERN) {
                g.pose().pushPose();
                g.pose().translate(left + 18 + 3 * font.width(String.format(Locale.ROOT, "%d.%03d", radio.khz() / 1000, radio.khz() % 1000)), top + 12, 0);
                g.pose().scale(2, 2, 1);
                g.drawString(font, String.format(Locale.ROOT, "%02d", radio.hz() / 10), 0, 0, 0xFF4FB4BE, false);
                g.pose().popPose();
            }
            g.drawString(font, "MHz", left + 136, top + 28, 0xFF4FB4BE, false);
            g.drawString(font, radio.mode().name(), left + 170, top + 12, 0xFFFFC860, false);
            if (radio.sending()) g.drawString(font, "TX", left + 190, top + 12, 0xFFFF5040, false);
            if (radio.rig == Rig.MIDLANTERN) g.drawString(font, "CH " + Rig.channel(radio.khz()), left + 214, top + 12, 0xFFFFC860, false);
            meter(g, left + 170, top + 26);
        }
        final int x = left + 16, y = top + 52;
        g.fill(x - 1, y - 1, x + BINS * 2 + 1, y + 115, 0xFF0C1418);
        if (texture != null && drawn != radio.scopes && radio.scope.length == BINS) {
            drawn = radio.scopes;
            for (int row = ROWS - 1; row > 0; row--) for (int i = 0; i < BINS; i++) water.setPixelRGBA(i, row, water.getPixelRGBA(i, row - 1));
            for (int i = 0; i < BINS; i++) water.setPixelRGBA(i, 0, heat(radio.scope[i]));
            texture.upload();
        }
        if (!radio.on() || radio.scope.length != BINS) return;
        g.fill(x + BINS, y, x + BINS + 1, y + 114, 0x60FF6040);
        for (int i = 0; i < BINS; i++) {
            final int tall = 2 + radio.scope[i] * 44 / 90;
            g.fill(x + i * 2, y + 48 - tall, x + i * 2 + 2, y + 48, 0xFF2C7A84);
            g.fill(x + i * 2, y + 48 - tall, x + i * 2 + 2, y + 49 - tall, 0xFF9DF8FF);
        }
        if (texture != null) g.blit(WATERFALL, x, y + 50, BINS * 2, 54, 0, 0, BINS, ROWS, BINS, ROWS);
        for (int i = 0; i <= 4; i++) {
            final String at = String.format(Locale.ROOT, "%.3f", (radio.khz() - BINS / 2 + i * BINS / 4) / 1000.0);
            g.drawString(font, at, Math.clamp(x + i * BINS / 2 - font.width(at) / 2, x, x + BINS * 2 - font.width(at)), y + 106, 0xFF6FA8AE, false);
        }
        if (mouseX >= x && mouseX < x + BINS * 2 && mouseY >= y && mouseY < y + 104) {
            g.fill(mouseX, y, mouseX + 1, y + 104, 0x80FFFFFF);
            g.renderTooltip(font, Component.literal(radio.khz() + (int) Math.round((mouseX - x) / 2.0) - BINS / 2 + " kHz"), mouseX, mouseY);
        }
    }

    private void meter(GuiGraphics g, int x, int y) {
        final int lit = Math.round(radio.needle * 32 / 60);
        for (int i = 0; i < 32; i++) g.fill(x + i * 3, y, x + i * 3 + 2, y + 6, i < lit ? i > 22 ? 0xFFFF6040 : 0xFF7FF6FF : 0xFF17303A);
        g.drawString(font, radio.sending() ? radio.watts() + " W" : radio.meter() + " dB", x, y + 9, 0xFF4FB4BE, false);
        if (radio.swr() == 0) return;
        final String swr = radio.swr() == RadioBlockEntity.NO_ANTENNA ? "HI" : String.format(Locale.ROOT, "%.1f", radio.swr());
        g.drawString(font, "SWR " + swr, x + 40, y + 9, radio.swr() > 3 ? 0xFFFF5040 : 0xFF4FB4BE, false);
    }

    /** From black through blue and yellow to white, with blue and red swapped as pictures want it. */
    static int heat(int level) {
        final double t = level / 60.0;
        final int r = (int) (255 * Math.clamp(t * 2.4 - 0.6, 0, 1)), g = (int) (255 * Math.clamp(t * 1.8 - 0.4, 0, 1)), b = (int) (255 * Math.clamp(t < 0.5 ? t * 2 + 0.1 : 2.2 - t * 2.4 + Math.max(0, t - 0.8) * 5, 0, 1));
        return 0xFF000000 | b << 16 | g << 8 | r;
    }

    /** The dial of the old receiver, with everything from medium wave to 30 MHz on one scale. */
    private void old(GuiGraphics g) {
        final int x0 = left + 14, x1 = left + WIDE - 14, y0 = top + 12, y1 = top + 92;
        g.fill(x0 - 4, y0 - 4, x1 + 4, y1 + 4, 0xFF26211B);
        g.fill(x0, y0, x1, y1, radio.on() ? 0xFFF6DCA0 : 0xFFB9A67C);
        final int ink = 0xFF60381F;
        g.fill(x0 + 10, y0 + 40, x1 - 10, y0 + 41, ink);
        for (int khz : new int[]{540, 1000, 1500, 2000, 3000, 4000, 5000, 7000, 10000, 14000, 20000, 30000}) {
            final int x = on(khz, x0, x1);
            g.fill(x, y0 + 32, x + 1, y0 + 41, ink);
            final String name = khz < 1000 ? "" + khz : khz % 1000 == 0 ? khz / 1000 + "M" : String.format(Locale.ROOT, "%.1fM", khz / 1000.0);
            g.drawString(font, name, x - font.width(name) / 2, y0 + 20, ink, false);
        }
        g.drawString(font, "KENWOODLAND", x0 + 10, y1 - 14, 0xFF96321F, false);
        final int hand = x0 + 10 + (int) (radio.dial * (x1 - x0 - 20));
        g.fill(hand, y0 + 14, hand + 2, y1 - 20, 0xFFD8341E);
        g.drawCenteredString(font, Component.literal(radio.khz() + (radio.mode().fine() ? String.format(Locale.ROOT, ".%02d kHz  ", radio.hz() / 10) : " kHz  ") + radio.mode().name()), width / 2, top + 108, radio.on() ? 0xF6DCA0 : 0x8A7C60);
        g.fill(left + 94, top + 124, left + 194, top + 142, 0xFF0C1418);
        if (radio.on()) meter(g, left + 97, top + 127);
    }

    private static int on(int khz, int x0, int x1) {
        return x0 + 10 + (int) (Math.log((double) khz / RadioBlockEntity.LOWEST) / Math.log((double) RadioBlockEntity.SHORT_WAVE / RadioBlockEntity.LOWEST) * (x1 - x0 - 20));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
