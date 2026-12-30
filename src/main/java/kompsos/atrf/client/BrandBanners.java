package kompsos.atrf.client;

import com.mojang.blaze3d.systems.RenderSystem;
import kompsos.atrf.AtRf;
import kompsos.atrf.Brand;
import kompsos.atrf.BrandShelf;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ContainerScreenEvent;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

/** Draws a banner over the row of placeholders above the items of each brand, and keeps players from picking those up. */
final class BrandBanners {
    private static final ResourceLocation LOGOS = AtRf.id("textures/gui/brands.png");
    private static final int WIDTH = 162, HEIGHT = 18, LOGO = 16, SHELF = 0xFFC6C6C6;

    private BrandBanners() {}

    static void register(IEventBus bus) {
        bus.addListener(BrandBanners::draw);
        bus.addListener((RenderTooltipEvent.Pre event) -> {
            if (BrandShelf.is(event.getItemStack())) event.setCanceled(true);
        });
        bus.addListener((ScreenEvent.MouseButtonPressed.Pre event) -> {
            if (event.getScreen() instanceof CreativeModeInventoryScreen screen && pointsAtOne(screen)) event.setCanceled(true);
        });
        bus.addListener((ScreenEvent.KeyPressed.Pre event) -> {
            if (!(event.getScreen() instanceof CreativeModeInventoryScreen screen) || !pointsAtOne(screen)) return;
            final var options = Minecraft.getInstance().options; // Everything else goes to the search field.
            if (options.keySwapOffhand.matches(event.getKeyCode(), event.getScanCode()) && !ShelfScreen.open()) event.setCanceled(true);
            for (var key : options.keyHotbarSlots) if (key.matches(event.getKeyCode(), event.getScanCode())) event.setCanceled(true);
        });
    }

    private static boolean pointsAtOne(CreativeModeInventoryScreen screen) {
        final Slot slot = screen.getSlotUnderMouse();
        return slot != null && BrandShelf.is(slot.getItem());
    }

    private static void draw(ContainerScreenEvent.Render.Foreground event) {
        if (!(event.getContainerScreen() instanceof CreativeModeInventoryScreen screen)) return;
        final GuiGraphics g = event.getGuiGraphics();
        g.pose().pushPose();
        g.pose().translate(0, 0, 100); // Below what the player carries.
        for (Slot slot : screen.getMenu().slots) {
            final ItemStack stack = slot.getItem();
            if (!BrandShelf.is(stack)) continue;
            final Brand brand = BrandShelf.starts(stack);
            if (brand != null) banner(g, brand, slot.x - 1, slot.y - 1);
            else if (stack.getOrDefault(AtRf.SHELF, 0) % 32 >= 9) g.fill(slot.x - 1, slot.y - 1, slot.x + 17, slot.y + 17, SHELF);
        }
        g.pose().popPose();
    }

    private static void banner(GuiGraphics g, Brand brand, int x, int y) {
        final var font = Minecraft.getInstance().font;
        final int color = 0xFF000000 | brand.color, ink = 0xFF000000 | brand.ink;
        g.fill(x, y, x + WIDTH, y + HEIGHT, shade(color, 0.6F));
        g.fill(x, y, x + WIDTH, y + HEIGHT - 1, shade(color, 1.25F));
        g.fill(x, y + 1, x + WIDTH, y + HEIGHT - 1, color);
        // Slanted stripes at the end
        for (int row = 1; row < HEIGHT - 1; row++) {
            for (int i = 0; i < 3; i++) {
                final int at = x + WIDTH - 14 - i * 7 + (HEIGHT - row) / 2;
                g.fill(at, y + row, Math.min(at + 3, x + WIDTH), y + row + 1, shade(color, 0.85F - i * 0.03F));
            }
        }
        logo(g, brand, x + 1, y + 1, LOGO);
        final int left = x + LOGO + 5, wide = font.width(brand.label);
        g.drawString(font, brand.label, left + 1, y + 5, shade(color, 0.6F), false);
        g.drawString(font, brand.label, left, y + 5, ink, false);
        if (brand.slogan.isEmpty()) return;
        final float small = 0.5F;
        final int room = (int) ((x + WIDTH - 4 - left - wide - 6) / small);
        if (font.width(brand.slogan) > room) return;
        g.pose().pushPose();
        g.pose().translate(left + wide + 6, y + 8, 0);
        g.pose().scale(small, small, 1);
        g.drawString(font, brand.slogan, 0, 0, ink, false);
        g.pose().popPose();
    }

    static void logo(GuiGraphics g, Brand brand, int x, int y, int size) {
        RenderSystem.enableBlend();
        g.blit(LOGOS, x, y, size, size, 0, brand.ordinal() * LOGO, LOGO, LOGO, LOGO, LOGO * Brand.values().length);
    }

    private static int shade(int color, float by) {
        int out = 0xFF000000;
        for (int i = 0; i < 24; i += 8) out |= Math.min(255, (int) ((color >> i & 255) * by)) << i;
        return out;
    }
}
