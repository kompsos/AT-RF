package kompsos.atrf.client;

import kompsos.atrf.net.MediumPayload;
import kompsos.atrf.net.UploadPayload;
import kompsos.atrf.net.UploadStatePayload;
import kompsos.atrf.vm.Medium;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

import java.io.IOException;
import java.io.InputStream;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

/**
 * The window for the files on a disc in the player's hand. Files get in here only when the player picks them in the
 * file window of their own system or drops them on this one. Nothing that a server sends can add a file to the list.
 */
final class DiscScreen extends Screen {
    private static final int ROW = 12;
    private static boolean convert = true;
    private static int counter;

    private final InteractionHand hand;
    private final ItemStack disc;
    private final ArrayDeque<Path> waiting = new ArrayDeque<>();
    private MediumPayload content;
    private int first, sure = -1;
    private boolean choosing, preparing;
    private Component message = Component.empty();
    private int color = 0xFFB0B0B0;

    /** The file that is on its way. */
    private InputStream in;
    private String name;
    private long size, sent, allowed;
    private int number;
    private Button add;

    DiscScreen(InteractionHand hand, ItemStack disc) {
        super(disc.getHoverName());
        this.hand = hand;
        this.disc = disc;
    }

    private boolean busy() {
        return in != null || preparing;
    }

    private void send(UploadPayload p) {
        PacketDistributor.sendToServer(p);
    }

    private void act(int action, String name, long size, byte[] data) {
        send(new UploadPayload(action, hand == InteractionHand.OFF_HAND, number, name, size, data));
    }

    private int left() {
        return width / 2 - 150;
    }

    private int rows() {
        return Math.max(1, (height - 144) / ROW);
    }

    @Override
    protected void init() {
        final int y = height - 48;
        add = addRenderableWidget(Button.builder(Component.translatable("screen.atrf.disc.add"), b -> choose()).bounds(left(), y, 96, 20).build());
        addRenderableWidget(Button.builder(mode(), b -> {
            convert = !convert;
            b.setMessage(mode());
        }).bounds(left() + 102, y, 118, 20).tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("screen.atrf.disc.convert.what"))).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose()).bounds(left() + 226, y, 74, 20).build());
        if (content == null) act(UploadPayload.LOOK, "", 0, new byte[0]);
    }

    private static Component mode() {
        return Component.translatable("screen.atrf.disc.convert." + (convert ? "on" : "off"));
    }

    private void tell(int color, String key, Object... args) {
        message = Component.translatable("screen.atrf.disc." + key, args);
        this.color = color;
    }

    // ---------------------------------------------------------------- picking files

    private void choose() {
        if (choosing) return;
        choosing = true;
        final String title = Component.translatable("screen.atrf.disc.pick").getString().replaceAll("[\"'`$\\\\]", "");
        final java.util.function.Supplier<String> ask = () -> TinyFileDialogs.tinyfd_openFileDialog(title, null, null, null, true);
        // The game goes on behind the window. On a Mac only the main thread may open one.
        final CompletableFuture<String> answer = Util.getPlatform() == Util.OS.OSX ? CompletableFuture.completedFuture(ask.get()) : CompletableFuture.supplyAsync(ask, task -> {
            final Thread thread = new Thread(task, "AT/RF file window");
            thread.setDaemon(true);
            thread.start();
        });
        answer.whenCompleteAsync((picked, error) -> {
            choosing = false;
            if (picked == null || minecraft.screen != this) return;
            final List<Path> files = new ArrayList<>();
            for (String file : picked.split("\\|")) if (!file.isBlank()) files.add(Path.of(file));
            onFilesDrop(files);
        }, minecraft);
    }

    @Override
    public void onFilesDrop(List<Path> files) {
        if (content == null || !content.allowed()) return;
        for (Path file : files) {
            if (Files.isRegularFile(file)) waiting.add(file);
            else tell(0xFFFF8080, "only_files");
        }
    }

    // ---------------------------------------------------------------- sending

    @Override
    public void tick() {
        final ItemStack held = minecraft.player.getItemInHand(hand);
        if (!held.is(disc.getItem())) {
            onClose();
            return;
        }
        if (!busy() && !waiting.isEmpty() && content != null) prepare(waiting.poll());
        for (int i = 0; i < 64 && in != null && sent < allowed; i++) push();
        add.active = !choosing && content != null && content.allowed();
    }

    private void prepare(Path file) {
        preparing = true;
        name = file.getFileName().toString();
        final long room = content.room() - content.used();
        final boolean convert = DiscScreen.convert;
        CompletableFuture.supplyAsync(() -> {
            try {
                final Converter.Ready ready = convert ? Converter.convert(file, room) : null;
                return ready != null ? ready : file;
            } catch (IOException | OutOfMemoryError e) {
                return e;
            }
        }, Util.ioPool()).whenCompleteAsync((ready, error) -> {
            preparing = false;
            if (minecraft.screen != this) return;
            try {
                if (ready instanceof Converter.Ready made) begin(made.name(), made.data().length, new ByteArrayInputStream(made.data()));
                else if (ready instanceof Path path) begin(name, Files.size(path), Files.newInputStream(path));
                else tell(0xFFFF8080, "unreadable", name);
            } catch (IOException e) {
                tell(0xFFFF8080, "unreadable", name);
            }
        }, minecraft);
    }

    private void begin(String name, long size, InputStream in) {
        this.name = name.length() > 80 ? name.substring(name.length() - 80) : name;
        this.size = size;
        this.in = in;
        sent = allowed = 0;
        number = ++counter;
        act(UploadPayload.START, this.name, size, new byte[0]);
    }

    private void push() {
        try {
            final byte[] data = in.readNBytes((int) Math.min(UploadPayload.MOST, allowed - sent));
            if (data.length == 0) throw new IOException("The file got shorter");
            sent += data.length;
            act(UploadPayload.DATA, "", 0, data);
        } catch (IOException e) {
            act(UploadPayload.STOP, "", 0, new byte[0]);
            shut();
            tell(0xFFFF8080, "unreadable", name);
        }
    }

    private void shut() {
        if (in != null) try {
            in.close();
        } catch (IOException ignored) {
            // It was only read.
        }
        in = null;
    }

    static void hear(UploadStatePayload p) {
        if (!(net.minecraft.client.Minecraft.getInstance().screen instanceof DiscScreen screen) || screen.in == null || p.number() != screen.number) return;
        if (p.result().isEmpty()) {
            screen.allowed = Math.min(p.allowed(), screen.size);
            return;
        }
        screen.shut();
        final boolean done = p.result().equals("done");
        screen.tell(done ? 0xFF80E080 : 0xFFFF8080, done ? "done" : p.result(), screen.name);
        if (!done) screen.waiting.clear();
    }

    static void hear(MediumPayload p) {
        if (!(net.minecraft.client.Minecraft.getInstance().screen instanceof DiscScreen screen)) return;
        screen.content = p;
        screen.sure = -1;
        screen.first = Mth.clamp(screen.first, 0, Math.max(0, p.files().size() - screen.rows()));
        if (!p.allowed()) screen.tell(0xFFFFC060, "not_allowed");
    }

    @Override
    public void removed() {
        if (in != null) act(UploadPayload.STOP, "", 0, new byte[0]);
        shut();
        waiting.clear();
    }

    // ---------------------------------------------------------------- drawing

    static String amount(long bytes) {
        return bytes < 1024 ? bytes + " B" : bytes < 1 << 20 ? bytes / 1024 + " KB" : String.format(Locale.ROOT, "%.1f MB", bytes / 1048576.0);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.render(g, mouseX, mouseY, partial);
        final int x = left(), top = 44, end = top + rows() * ROW;
        g.renderItem(disc, x, 8);
        g.drawString(font, title, x + 22, 8, 0xFFFFFFFF);
        g.fill(x - 2, top - 2, x + 302, end + 2, 0xC0101216);
        if (content == null) return;
        g.drawString(font, Component.translatable("screen.atrf.disc.used", amount(content.used()), amount(content.room())), x + 22, 19, 0xFFB0B0B0);
        g.fill(x, 33, x + 300, 38, 0xFF303339);
        g.fill(x, 33, x + (int) Math.ceil(300.0 * content.used() / content.room()), 38, 0xFF4C9BE0);
        final List<Medium.Entry> files = content.files();
        if (files.isEmpty()) g.drawCenteredString(font, Component.translatable("screen.atrf.disc.empty"), width / 2, top + 6, 0xFF909090);
        for (int i = 0; i < rows() && first + i < files.size(); i++) {
            final Medium.Entry file = files.get(first + i);
            final int y = top + i * ROW;
            final boolean over = mouseY >= y && mouseY < y + ROW && mouseX >= x && mouseX < x + 300;
            if (over) g.fill(x, y, x + 300, y + ROW, 0x30FFFFFF);
            g.drawString(font, font.plainSubstrByWidth(file.name(), 190), x + 4, y + 2, file.folder() ? 0xFFFFD878 : 0xFFE8E8E8);
            final Component right = file.folder() ? Component.translatable("screen.atrf.disc.folder") : Component.literal(amount(file.size()));
            g.drawString(font, right, x + 236 - font.width(right), y + 2, 0xFFA0A0A0);
            if (content.allowed() && (over || sure == first + i)) {
                final Component delete = Component.translatable("screen.atrf.disc." + (sure == first + i ? "sure" : "delete"));
                g.drawString(font, delete, x + 296 - font.width(delete), y + 2, 0xFFFF8080);
            }
        }
        final int y = height - 88;
        if (busy()) {
            g.drawString(font, preparing ? Component.translatable("screen.atrf.disc.preparing", name) : Component.translatable("screen.atrf.disc.sending", name, amount(sent), amount(size)), x, y, 0xFFE8E8E8);
            if (!preparing) {
                g.fill(x, y + 11, x + 300, y + 14, 0xFF303339);
                g.fill(x, y + 11, x + (int) (300 * sent / Math.max(1, size)), y + 14, 0xFF6CE86C);
            }
        } else g.drawString(font, message, x, y, color);
        g.drawWordWrap(font, Component.translatable("screen.atrf.disc.safe"), x, height - 70, 300, 0xFF909090);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        final int row = (int) Math.floor((y - 44) / ROW) + first;
        if (content != null && content.allowed() && !busy() && y >= 44 && row - first < rows() && row < content.files().size() && x >= left() + 240 && x < left() + 300) {
            if (sure == row) act(UploadPayload.DELETE, content.files().get(row).name(), 0, new byte[0]);
            sure = sure == row ? -1 : row;
            return true;
        }
        sure = -1;
        return super.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double across, double up) {
        if (content != null) first = Mth.clamp(first - (int) Math.signum(up) * 3, 0, Math.max(0, content.files().size() - rows()));
        return true;
    }

    /** The world has to go on, because the server does the other half. */
    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
