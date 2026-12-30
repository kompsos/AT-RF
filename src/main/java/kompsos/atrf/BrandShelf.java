package kompsos.atrf;

import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Unit;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Fills the creative tab with one shelf for each brand. A shelf starts with a banner, which is a row of nine placeholders
 * that the client draws over. Placeholders also fill the last row, so that the next banner starts on the left.
 */
public final class BrandShelf {
    private static final int COLUMNS = 9;

    private BrandShelf() {}

    /** Puts the items below the banners of their brands, in the order they come in. */
    static void fill(CreativeModeTab.Output output, List<ItemStack> items) {
        for (ItemStack stack : shelves(items)) output.accept(stack, is(stack) ? CreativeModeTab.TabVisibility.PARENT_TAB_ONLY : CreativeModeTab.TabVisibility.PARENT_AND_SEARCH_TABS);
    }

    /** The same as a list. */
    public static List<ItemStack> shelves(List<ItemStack> items) {
        final List<ItemStack> all = new ArrayList<>();
        final Map<Brand, List<ItemStack>> shelves = new TreeMap<>();
        for (ItemStack stack : items) {
            final Brand brand = Brand.of(stack.getItem());
            shelves.computeIfAbsent(brand == null ? Brand.NONE : brand, b -> new ArrayList<>()).add(stack);
        }
        shelves.forEach((brand, shelf) -> {
            for (int i = 0; i < COLUMNS; i++) all.add(placeholder(brand, i));
            all.addAll(shelf);
            for (int i = shelf.size(); i % COLUMNS != 0; i++) all.add(placeholder(brand, COLUMNS + i % COLUMNS));
        });
        return all;
    }

    private static ItemStack placeholder(Brand brand, int place) {
        final ItemStack stack = new ItemStack(AtRf.BRAND_BANNER.get());
        stack.set(AtRf.SHELF, brand.ordinal() * 32 + place);
        stack.set(DataComponents.HIDE_TOOLTIP, Unit.INSTANCE);
        return stack;
    }

    public static boolean is(ItemStack stack) {
        return stack.is(AtRf.BRAND_BANNER.get());
    }

    /** The brand whose banner starts at this placeholder, or null. */
    public static Brand starts(ItemStack stack) {
        final Integer place = is(stack) ? stack.get(AtRf.SHELF) : null;
        return place == null || place % 32 != 0 || place < 0 || place / 32 >= Brand.values().length ? null : Brand.values()[place / 32];
    }

    static Item.Properties properties() {
        return new Item.Properties().stacksTo(1);
    }
}
