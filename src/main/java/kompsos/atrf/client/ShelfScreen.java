package kompsos.atrf.client;

import kompsos.atrf.AtRf;
import kompsos.atrf.Brand;
import kompsos.atrf.BrandShelf;
import kompsos.atrf.block.CableItem;
import kompsos.atrf.block.Gear;
import kompsos.atrf.block.LaptopItem;
import kompsos.atrf.block.PartItem;
import kompsos.atrf.block.PieceItem;
import kompsos.atrf.vm.Part;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.ItemLike;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ScreenEvent;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * What the creative tab has more than others: buttons on the left for the kinds of things, the logos of all brands on the right
 * to jump to them, and a search field that also knows brands and what a thing is for. The banners stay with what is found.
 */
final class ShelfScreen {
    /** The kinds of things. Some things are in more than one. */
    enum Aisle {
        ALL(AtRf.LOGO::get, stack -> true),
        COMPUTERS(AtRf.COMPUTER_ITEM::get, stack -> stack.getItem() instanceof PieceItem || stack.getItem() instanceof LaptopItem || gear(stack, Gear.EPSTONE_LX300) || cable(stack, CableItem.Kind.DISPLAY, CableItem.Kind.PERIPHERAL)),
        PARTS(() -> AtRf.PARTS.get(Part.INBLOCK_I486DX_33).get(), stack -> stack.is(AtRf.SCREWDRIVER) || PartItem.of(stack) instanceof Part part && switch (part.kind) {
            case DISC, USB, FLOPPY -> false;
            default -> true;
        }),
        STORAGE(() -> AtRf.PARTS.get(Part.MAXSHELL_FLOPPY).get(), stack -> gear(stack, Gear.IOMEGALITH_SLAB) || cable(stack, CableItem.Kind.USB) || PartItem.of(stack) instanceof Part part && switch (part.kind) {
            case USB -> part.role == Part.Role.NONE;
            case DISK, DISC, FLOPPY -> true;
            default -> false;
        }),
        NETWORK(AtRf.HUB_ITEM::get, stack -> stack.is(AtRf.HUB_ITEM) || stack.is(AtRf.JACK_ITEM) || stack.is(AtRf.SERIAL_PORT_ITEM) || card(stack, Part.Role.NETWORK, Part.Role.MODEM)
                || cable(stack, CableItem.Kind.NETWORK, CableItem.Kind.PHONE, CableItem.Kind.SERIAL)),
        RADIO(() -> AtRf.GEAR_ITEMS.get(Gear.HOLLOWCRAFTERS_S38).get(), stack -> card(stack, Part.Role.RADIO) || cable(stack, CableItem.Kind.ANTENNA, CableItem.Kind.AUDIO, CableItem.Kind.USB)
                || antenna(stack) || gear(stack, Gear.HOLLOWCRAFTERS_S38, Gear.KENWOODLAND_TS440, Gear.MIDLANTERN_CB, Gear.ICOAL_MOBILE, Gear.REDSTONE_SHACK_SCANNER, Gear.AMETHYTRON_AMPLIFIER, Gear.AMETHYTRON_TUNER, Gear.AMETHYTRON_SWITCH,
                        Gear.VIBROBLOCK_PADDLE, Gear.REDSTONE_SHACK_SPEAKER, Gear.TELLYSTONE_33, Gear.XEROCKS_TELECOPIER, Gear.QUARTZTRONICS_TNC, Gear.NETHERELEC_SDR, Gear.PICKAXE_8591, Gear.SHURESTONE_55, Gear.STONY_FM98, Gear.STONY_BOOMBOX, Gear.MULESTANG_DELUXE)),
        PICTURES(() -> AtRf.GEAR_ITEMS.get(Gear.STONY_TRINIBRICK).get(), stack -> stack.is(AtRf.CAMERA) || stack.is(AtRf.CAMCORDER) || stack.is(AtRf.TAPE_ITEM) || card(stack, Part.Role.TV) || cable(stack, CableItem.Kind.VIDEO, CableItem.Kind.ANTENNA)
                || antenna(stack) || gear(stack, Gear.STONY_STUDIOCAM, Gear.STONY_TRINIBRICK, Gear.STONY_VEGAROCK, Gear.DAEWOOD_COMBO, Gear.MEMOROCK_PORTAVISION, Gear.MULESTANG_DELUXE, Gear.HARRISITE_TRANSMITTER, Gear.XEROCKS_TELECOPIER)),
        CABLES(AtRf.NETWORK_CABLE::get, stack -> stack.getItem() instanceof CableItem || stack.is(AtRf.SCREWDRIVER));

        private final Supplier<? extends ItemLike> icon;
        private final Predicate<ItemStack> has;

        Aisle(Supplier<? extends ItemLike> icon, Predicate<ItemStack> has) {
            this.icon = icon;
            this.has = has;
        }

        private static boolean cable(ItemStack stack, CableItem.Kind... kinds) {
            return stack.getItem() instanceof CableItem cable && List.of(kinds).contains(cable.kind);
        }

        private static boolean card(ItemStack stack, Part.Role... roles) {
            return PartItem.of(stack) instanceof Part part && part.role != null && List.of(roles).contains(part.role);
        }

        private static boolean gear(ItemStack stack, Gear... gears) {
            for (Gear gear : gears) if (stack.is(AtRf.GEAR_ITEMS.get(gear).get())) return true;
            return false;
        }

        private static boolean antenna(ItemStack stack) {
            for (Gear gear : Gear.values()) if (gear.antenna && gear(stack, gear)) return true;
            return false;
        }

        Component title() {
            return Component.translatable("screen.atrf.shelf." + name().toLowerCase(Locale.ROOT));
        }
    }

    private static final int PANEL = 0xFFC6C6C6, LIGHT = 0xFFFFFFFF, DARK = 0xFF555555, EDGE = 0xFF000000, COLUMNS = 9, ROWS = 5;
    private static Field tab, scroll;
    /** Stays as it is when the screen is closed, as Minecraft does with the tab. */
    private static Aisle aisle = Aisle.ALL;
    private static String asked = "";
    private static List<ItemStack> shown = List.of();
    private static final Map<Item, String> WORDS = new HashMap<>();

    private ShelfScreen() {}

    static void register(IEventBus bus) {
        try {
            tab = CreativeModeInventoryScreen.class.getDeclaredField("selectedTab");
            scroll = CreativeModeInventoryScreen.class.getDeclaredField("scrollOffs");
            tab.setAccessible(true);
            scroll.setAccessible(true);
        } catch (ReflectiveOperationException e) {
            com.mojang.logging.LogUtils.getLogger().warn("The creative tab stays without its buttons", e);
            return;
        }
        bus.addListener((ScreenEvent.Init.Post event) -> {
            if (!(event.getScreen() instanceof CreativeModeInventoryScreen screen)) return;
            WORDS.clear(); // The language may be another one now.
            shown = List.of();
            for (Aisle a : Aisle.values()) event.addListener(new AisleButton(screen, a));
            event.addListener(new BrandList(screen));
        });
        bus.addListener((ScreenEvent.Render.Pre event) -> {
            if (!(event.getScreen() instanceof CreativeModeInventoryScreen screen)) return;
            if (open()) sort(screen);
            for (var child : screen.children()) {
                if (child instanceof AisleButton button) button.visible = open();
                else if (child instanceof BrandList list) list.fit();
            }
        });
    }

    /** Whether the tab of this mod is open. */
    static boolean open() {
        try {
            return tab.get(null) == BuiltInRegistries.CREATIVE_MODE_TAB.get(AtRf.id("main"));
        } catch (IllegalAccessException e) {
            return false;
        }
    }

    static void choose(Aisle to) {
        aisle = to;
        shown = List.of();
    }

    /** Puts what belongs in the tab there, whenever Minecraft filled it or the player asked for something else. */
    private static void sort(CreativeModeInventoryScreen screen) {
        final List<ItemStack> now = screen.getMenu().items;
        String query = "";
        for (var child : screen.children()) if (child instanceof EditBox box) query = box.getValue().toLowerCase(Locale.ROOT).replace("#", "").strip();
        if (query.equals(asked) && !shown.isEmpty() && same(now, shown)) return;
        final boolean fresh = !query.equals(asked) || shown.isEmpty();
        asked = query;
        final String[] words = query.split("\\s+");
        final List<ItemStack> found = new ArrayList<>();
        for (ItemStack stack : BuiltInRegistries.CREATIVE_MODE_TAB.get(AtRf.id("main")).getDisplayItems()) {
            // Whoever searches looks through everything.
            if (!BrandShelf.is(stack) && (query.isEmpty() ? aisle.has.test(stack) : matches(stack, words))) found.add(stack);
        }
        shown = BrandShelf.shelves(found);
        if (shown.isEmpty()) shown = List.of(ItemStack.EMPTY);
        now.clear();
        now.addAll(shown);
        if (fresh) scrollTo(screen, 0);
        else screen.getMenu().scrollTo(at(screen));
    }

    private static boolean same(List<ItemStack> a, List<ItemStack> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) if (a.get(i) != b.get(i)) return false;
        return true;
    }

    private static boolean matches(ItemStack stack, String[] words) {
        final String all = WORDS.computeIfAbsent(stack.getItem(), item -> {
            final StringBuilder text = new StringBuilder();
            final Minecraft game = Minecraft.getInstance();
            for (Component line : stack.getTooltipLines(Item.TooltipContext.of(game.level), game.player, TooltipFlag.NORMAL)) text.append(line.getString()).append(' ');
            final Brand brand = Brand.of(item);
            if (brand != null) text.append(brand.label).append(' ');
            for (Aisle a : Aisle.values()) if (a != Aisle.ALL && a.has.test(stack)) text.append(a.title().getString()).append(' ');
            return text.toString().toLowerCase(Locale.ROOT);
        });
        for (String word : words) if (!all.contains(word)) return false;
        return true;
    }

    private static float at(CreativeModeInventoryScreen screen) {
        try {
            return scroll.getFloat(screen);
        } catch (IllegalAccessException e) {
            return 0;
        }
    }

    /** The rows that can go out of sight. */
    private static int hidden() {
        return Math.max(0, (shown.size() + COLUMNS - 1) / COLUMNS - ROWS);
    }

    private static void scrollTo(CreativeModeInventoryScreen screen, int row) {
        final float to = hidden() == 0 ? 0 : Math.min(1, row / (float) hidden());
        try {
            scroll.setFloat(screen, to);
        } catch (IllegalAccessException ignored) {
            return;
        }
        screen.getMenu().scrollTo(to);
    }

    /** The brands that are on the shelves now, with the row of their banners. */
    private static List<Map.Entry<Brand, Integer>> brands() {
        final List<Map.Entry<Brand, Integer>> brands = new ArrayList<>();
        for (int i = 0; i < shown.size(); i += COLUMNS) if (BrandShelf.starts(shown.get(i)) instanceof Brand brand) brands.add(Map.entry(brand, i / COLUMNS));
        return brands;
    }

    private static void frame(GuiGraphics g, int x0, int y0, int x1, int y1) {
        g.fill(x0 + 1, y0, x1 - 1, y1, EDGE);
        g.fill(x0, y0 + 1, x1, y1 - 1, EDGE);
        g.fill(x0 + 1, y0 + 1, x1 - 1, y1 - 1, DARK);
        g.fill(x0 + 1, y0 + 1, x1 - 2, y1 - 2, LIGHT);
        g.fill(x0 + 2, y0 + 2, x1 - 2, y1 - 2, PANEL);
    }

    /** One kind of things, as a tab on the left side. */
    private static final class AisleButton extends AbstractWidget {
        private static final int WIDE = 24, HIGH = 19;
        private final Aisle to;
        private final ItemStack icon;

        AisleButton(CreativeModeInventoryScreen screen, Aisle to) {
            super(screen.getGuiLeft() - WIDE, screen.getGuiTop() - 8 + to.ordinal() * HIGH, WIDE + 2, HIGH, to.title());
            this.to = to;
            icon = new ItemStack(to.icon.get());
            setTooltip(net.minecraft.client.gui.components.Tooltip.create(to.title()));
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partial) {
            final boolean on = to == aisle && asked.isEmpty();
            final int x = getX() + (on ? 0 : 3);
            frame(g, x, getY(), getX() + WIDE + 2, getY() + HIGH);
            if (on) g.fill(getX() + WIDE - 1, getY() + 2, getX() + WIDE + 3, getY() + HIGH - 2, PANEL);
            else g.fill(x + 2, getY() + 2, getX() + WIDE, getY() + HIGH - 2, isHovered() ? 0xFFB4B4C4 : 0xFF9A9A9A);
            g.renderItem(icon, x + 3, getY() + 1);
        }

        @Override
        public void onClick(double mouseX, double mouseY) {
            for (var child : Minecraft.getInstance().screen.children()) if (child instanceof EditBox box) box.setValue("");
            choose(to);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput out) {
            defaultButtonNarrationText(out);
        }
    }

    /** The logos of all brands. A click goes to their shelf. */
    private static final class BrandList extends AbstractWidget {
        private final CreativeModeInventoryScreen screen;
        private int cell = 18, columns = 1;

        BrandList(CreativeModeInventoryScreen screen) {
            super(screen.getGuiLeft() + screen.getXSize() + 3, screen.getGuiTop(), 1, 1, Component.translatable("screen.atrf.shelf.brands"));
            this.screen = screen;
        }

        void fit() {
            final int count = open() ? brands().size() : 0;
            visible = count > 1;
            if (!visible) return;
            // As large as the space beside the window allows.
            final int wide = Math.min(4 * 18, screen.width - getX() - 8), high = screen.height - 12;
            for (cell = 18; cell > 9; cell--) {
                columns = Math.max(1, Math.min(wide / cell, (count + 6) / 7));
                if ((count + columns - 1) / columns * cell <= high) break;
            }
            width = columns * cell + 6;
            height = (count + columns - 1) / columns * cell + 6;
            setY(Math.clamp(screen.getGuiTop(), 2, Math.max(2, screen.height - height - 2)));
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partial) {
            final var brands = brands();
            frame(g, getX(), getY(), getX() + width, getY() + height);
            final int row = Math.round(at(screen) * hidden());
            int now = 0; // The one at the top of the list
            for (int i = 0; i < brands.size(); i++) if (brands.get(i).getValue() <= row) now = i;
            for (int i = 0; i < brands.size(); i++) {
                final Brand brand = brands.get(i).getKey();
                final int x = getX() + 3 + i % columns * cell, y = getY() + 3 + i / columns * cell;
                final boolean over = mouseX >= x && mouseX < x + cell && mouseY >= y && mouseY < y + cell;
                if (over || i == now) g.fill(x, y, x + cell, y + cell, over ? 0xFFFFFFFF : 0xFF3A6EA5);
                BrandBanners.logo(g, brand, x + 1, y + 1, cell - 2);
                if (over) screen.setTooltipForNextRenderPass(Component.literal(brand.label));
            }
        }

        @Override
        public void onClick(double mouseX, double mouseY) {
            final int column = (int) (mouseX - getX() - 3) / cell, i = (int) (mouseY - getY() - 3) / cell * columns + column;
            final var brands = brands();
            if (column < columns && i >= 0 && i < brands.size()) scrollTo(screen, brands.get(i).getValue());
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput out) {
            defaultButtonNarrationText(out);
        }
    }
}
