package kompsos.atrf.client;

import com.mojang.blaze3d.platform.NativeImage;
import kompsos.atrf.AtRf;
import kompsos.atrf.block.AnalyzerBlockEntity;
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

/** The screen of the spectrum analyzer, close up: what is on the air now, the most there was, and how it went over time. */
public final class AnalyzerScreen extends Screen {
    private static final int BINS = AnalyzerBlockEntity.STEPS, ROWS = 48, TALL = 96, WIDE = BINS + 100, HIGH = 214;
    private static final int GRID = 0xFF1E3A34, TRACE = 0xFF7CFF9A, HOLD = 0xFFFFB84A, INK = 0xFFA8D8C0;
    private static final ResourceLocation WATERFALL = AtRf.id("analyzer");

    private final AnalyzerBlockEntity gear;
    private final List<Runnable> labels = new ArrayList<>();
    private final byte[] most = new byte[BINS];
    private NativeImage water;
    private DynamicTexture texture;
    private int left, top, drawn, lastKhz, lastSpan, wantedKhz, wantedSpan, marker = -1;
    private boolean hold;

    public AnalyzerScreen(AnalyzerBlockEntity gear) {
        super(gear.getBlockState().getBlock().getName());
        this.gear = gear;
        drawn = gear.scopes;
        lastKhz = wantedKhz = gear.khz();
        lastSpan = wantedSpan = gear.spanStep();
    }

    private void act(String what, int value) {
        final CompoundTag tag = new CompoundTag();
        tag.putString("do", what);
        tag.putInt("value", value);
        PacketDistributor.sendToServer(new GearPayload(gear.getBlockPos(), tag));
    }

    private static Component word(String key, Object... args) {
        return Component.translatable("screen.atrf.analyzer." + key, args);
    }

    private void button(int x, int y, int wide, Supplier<Component> label, Runnable press) {
        final AbstractWidget button = addRenderableWidget(Button.builder(label.get(), b -> press.run()).bounds(left + x, top + y, wide, 16).build());
        labels.add(() -> button.setMessage(label.get()));
    }

    @Override
    protected void init() {
        labels.clear();
        left = (width - WIDE) / 2;
        top = Math.max(4, (height - HIGH) / 2 - 7);
        final int x = BINS + 16;
        button(x, 8, 76, () -> word(gear.on() ? "on" : "off"), () -> act("power", 0));
        button(x, 30, 36, () -> word("closer"), () -> span(wantedSpan - 1));
        button(x + 40, 30, 36, () -> word("wider"), () -> span(wantedSpan + 1));
        button(x, 48, 76, () -> word("full"), () -> span(AnalyzerBlockEntity.SPANS.length - 1));
        button(x, 66, 76, () -> word("peak"), () -> act("peak", 0));
        button(x, 84, 76, () -> word(hold ? "hold_on" : "hold_off"), () -> {
            hold = !hold;
            java.util.Arrays.fill(most, (byte) 0);
        });
        if (texture != null) return;
        water = new NativeImage(BINS, ROWS, true);
        water.fillRect(0, 0, BINS, ROWS, 0xFF1A0E08);
        texture = new DynamicTexture(water);
        minecraft.getTextureManager().register(WATERFALL, texture);
    }

    @Override
    public void removed() {
        if (texture != null) minecraft.getTextureManager().release(WATERFALL);
        texture = null;
    }

    @Override
    public void tick() {
        if (gear.isRemoved() || !minecraft.player.canInteractWithBlock(gear.getBlockPos(), 2)) {
            onClose();
            return;
        }
        if (gear.khz() != lastKhz || gear.spanStep() != lastSpan) { // What was measured before belongs to other frequencies.
            lastKhz = wantedKhz = gear.khz();
            lastSpan = wantedSpan = gear.spanStep();
            java.util.Arrays.fill(most, (byte) 0);
            water.fillRect(0, 0, BINS, ROWS, 0xFF1A0E08);
            texture.upload();
        }
        labels.forEach(Runnable::run);
    }

    // ---------------------------------------------------------------- using it

    private void span(int step) {
        wantedSpan = Math.clamp(step, 0, AnalyzerBlockEntity.SPANS.length - 1);
        act("span", wantedSpan);
    }

    private void center(int khz) {
        wantedKhz = Math.clamp(khz, AnalyzerBlockEntity.LOWEST, AnalyzerBlockEntity.HIGHEST);
        act("center", wantedKhz);
    }

    private int step() {
        return Math.max(1, gear.span() / (hasShiftDown() ? 100 : 10));
    }

    @Override
    public boolean mouseScrolled(double x, double y, double sideways, double up) {
        if (up == 0) return true;
        if (hasControlDown()) span(wantedSpan - (int) Math.signum(up));
        else center(wantedKhz + (int) Math.signum(up) * step());
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_LEFT) center(wantedKhz - step());
        else if (key == GLFW.GLFW_KEY_RIGHT) center(wantedKhz + step());
        else if (key == GLFW.GLFW_KEY_UP) span(wantedSpan - 1);
        else if (key == GLFW.GLFW_KEY_DOWN) span(wantedSpan + 1);
        else return super.keyPressed(key, scan, modifiers);
        return true;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (super.mouseClicked(x, y, button)) return true;
        final int bin = (int) (x - left - 8);
        if (bin < 0 || bin >= BINS || y < top + 18 || y > top + 18 + TALL + 4 + ROWS) return false;
        if (button == 1) act("zoom", gear.at(bin));
        else marker = marker == gear.at(bin) ? -1 : gear.at(bin);
        return true;
    }

    // ---------------------------------------------------------------- drawing

    static String frequency(int khz) {
        return khz < 1000 ? khz + " kHz" : khz % 1000 == 0 ? khz / 1000 + " MHz" : String.format(Locale.ROOT, "%d.%03d MHz", khz / 1000, khz % 1000);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.renderBackground(g, mouseX, mouseY, partial);
        g.fill(left - 2, top - 2, left + WIDE + 2, top + HIGH + 2, 0xFF17181B);
        g.fill(left, top, left + WIDE, top + HIGH, 0xFFCFC9B8);
        g.fill(left, top, left + WIDE, top + 1, 0xFFF0ECDE);
        g.fill(left + 5, top + 5, left + BINS + 11, top + HIGH - 6, 0xFF0A1412);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.render(g, mouseX, mouseY, partial);
        final int x = left + 8, y = top + 18, floor = y + TALL;
        final String missing = !gear.on() ? null : !gear.hasAntenna() ? "no_antenna" : null;
        g.drawCenteredString(font, word(missing == null ? "help" : missing), width / 2, top + HIGH + 4, missing == null ? 0x9A9A94 : 0xFFB050);
        if (!gear.on()) return;
        for (int i = 0; i <= 10; i++) g.fill(x + i * (BINS - 1) / 10, y, x + i * (BINS - 1) / 10 + 1, floor, GRID);
        for (int i = 0; i <= 90; i += 15) g.fill(x, floor - i * TALL / 90, x + BINS, floor - i * TALL / 90 + 1, GRID);
        for (int i = 30; i <= 90; i += 30) g.drawString(font, i + "", x + 1, floor - i * TALL / 90 + 2, 0xFF4C7A6C, false);
        g.drawString(font, frequency(gear.khz()), x, top + 8, INK, false);
        final Component span = word("span", frequency(gear.span()));
        g.drawString(font, span, x + BINS - font.width(span), top + 8, INK, false);

        final byte[] levels = gear.levels;
        if (levels.length != BINS) return;
        if (texture != null && drawn != gear.scopes) {
            drawn = gear.scopes;
            for (int row = ROWS - 1; row > 0; row--) for (int i = 0; i < BINS; i++) water.setPixelRGBA(i, row, water.getPixelRGBA(i, row - 1));
            for (int i = 0; i < BINS; i++) {
                water.setPixelRGBA(i, 0, RadioScreen.heat(levels[i]));
                most[i] = (byte) Math.max(most[i], levels[i]);
            }
            texture.upload();
        }
        if (hold) trace(g, most, x, floor, HOLD);
        trace(g, levels, x, floor, TRACE);
        g.blit(WATERFALL, x, floor + 4, BINS, ROWS, 0, 0, BINS, ROWS, BINS, ROWS);

        final int under = floor + ROWS + 7;
        g.drawString(font, frequency(gear.at(0)), x, under, INK, false);
        final String end = frequency(gear.at(BINS));
        g.drawString(font, end, x + BINS - font.width(end), under, INK, false);
        final double at = (marker - gear.khz()) * (double) BINS / gear.span() + BINS / 2.0;
        if (marker >= 0 && at >= 0 && at < BINS) {
            final int bin = (int) at, high = floor - levels[bin] * TALL / 90;
            g.fill(x + bin, y, x + bin + 1, floor + ROWS + 4, 0x70FFFFFF);
            for (int i = 0; i < 4; i++) g.fill(x + bin - i, high - 3 - i, x + bin + i + 1, high - 2 - i, 0xFFFFFFFF);
            g.drawString(font, word("marker", frequency(marker), levels[bin]), x, under + 11, 0xFFFFFFFF, false);
        } else g.drawString(font, word("click"), x, under + 11, 0xFF5C8A7C, false);

        // The strongest signals, on the case below the buttons
        final int listX = left + BINS + 16;
        g.drawString(font, word("signals"), listX, top + 106, 0xFF3A3A34, false);
        int row = 0;
        for (String line : gear.signals.split("\n")) {
            final String[] parts = line.split(" ");
            if (parts.length < 3) continue;
            g.drawString(font, String.format(Locale.ROOT, "%.3f", Integer.parseInt(parts[0]) / 1000.0), listX, top + 118 + row * 10, 0xFF26262A, false);
            final String strong = parts[2] + " dB";
            g.drawString(font, strong, listX + 78 - font.width(strong), top + 118 + row++ * 10, 0xFF7A3A20, false);
        }
        if (mouseX >= x && mouseX < x + BINS && mouseY >= y && mouseY < floor + 4 + ROWS) g.renderTooltip(font, Component.literal(frequency(gear.at(mouseX - x))), mouseX, mouseY);
    }

    /** One line through all levels, without gaps where it goes up and down. */
    private static void trace(GuiGraphics g, byte[] levels, int x, int floor, int color) {
        int before = floor - levels[0] * TALL / 90;
        for (int i = 0; i < BINS; i++) {
            final int now = floor - levels[i] * TALL / 90;
            g.fill(x + i, Math.min(before, now), x + i + 1, Math.max(before, now) + 1, color);
            before = now;
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
