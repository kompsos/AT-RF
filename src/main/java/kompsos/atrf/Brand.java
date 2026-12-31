package kompsos.atrf;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;

import java.util.List;
import java.util.Locale;

/**
 * The makers in the order of the creative tab, each with its colors. Every maker has one job. The names at the end are how the ids of
 * its things start. Many of those are names of older makers, and they stay, because worlds are saved with them.
 * The logos are in textures/gui/brands.png, one below the other.
 */
public enum Brand {
    // Computers
    DELLSLATE("Dellslate", "Computers that just work", 0x2F5C9E, 0xFFFFFF, "dellslate", "viewsculk", "wysestone", "necrite"),
    BLOCKWAY("Blockway 2000", "The friendly computer company", 0xF2F0EA, 0x1E1E22, "blockway"),
    TOSHIBAMBOO("Toshibamboo", "Computers that travel", 0xC42B28, 0xFFFFFF, "toshibamboo"),
    COMPICK("Compick", "Dig deeper", 0x1D8A80, 0xFFFFFF, "compick"),
    PICKAXE("Hewlett-Pickaxe", "Servers for serious mining", 0x1C74B8, 0xFFFFFF, "netherserver", "pickaxe"),
    SUNFLOWER("Sunflower Microsystems", "The network is the garden", 0x5A3F94, 0xFFD23C, "ultra_petal", "sunflower"),
    // Parts
    CHESTEC("Chestec", "Room and power for more", 0x8A5A2B, 0xFFE3B0, "chestec", "redsonic", "enerminer", "corsalt_400w"),
    GIGABLOCK("Gigablock", "Boards to build on", 0x1F49B0, 0xFFFFFF, "gigablock", "minestar"),
    ASUSTONE("Asustone", "In search of incredible stone", 0x1B3F7A, 0xFFFFFF, "asustone"),
    INBLOCK("Inblock", "Processors inside", 0x1168B4, 0xFFFFFF, "inblock"),
    OCS("OCS", "Obsidian Chip Systems", 0x2B1F42, 0xC79BFF, "ocs", "cyrock", "tridentite"),
    MVIDIBLOC("Mvidibloc", "Pictures with depth", 0x4C8F1E, 0xFFFFFF, "mvidibloc", "matrocks", "blaze"),
    KINGSTONE("Kingstone", "Memory fit for a king", 0x9E1E1E, 0xFFFFFF, "kingstone", "corsalt_128"),
    MINECRON("Minecron", "Memory that lasts", 0x1C5EA8, 0xD9F0FF, "minecron"),
    SEAGRAVEL("Seagravel", "Disks solid as rock", 0x2E8B57, 0xFFFFFF, "seagravel", "maxtorch", "quantumine"),
    WESTERN_DIGGITAL("Western Diggital", "Dig up your data", 0x20386E, 0xF5C542, "western_diggital"),
    // Network, sound and discs
    COBBLE("3Cobble", "Networks from solid blocks", 0x3E7F88, 0xFFFFFF, "cobble", "network_cable", "phone", "realtuff", "golem"),
    CREEPTIVE("Creeptive", "Sound with a hiss", 0x2F9E3A, 0xFFFFFF, "creeptive", "adlith"),
    VERBATLITH("Verbatlith", "Your data, set in stone", 0x2A3F8F, 0xFFFFFF, "verbatlith", "maxshell", "sandstone", "iomegalith"),
    MICROBLOC("Microbloc", "Makers of Minestone", 0x3A7D44, 0xFFFFFF, "minestone"),
    // Radio
    KENWOODLAND("Kenwoodland", "Heard beyond the forest", 0x23262C, 0xFF7A2A, "kenwoodland", "hollowcrafters", "icoal", "midlantern", "amethytron", "vibroblock"),
    CACTUSCRAFT("Cactuscraft", "Antennas with a point", 0x3C7A3A, 0xFFFFFF, "cactuscraft", "skyhopper"),
    REDSTONE_SHACK("Redstone Shack", "You have questions, we have wires", 0xB3261E, 0xFFFFFF, "redstone_shack", "quartztronics", "netherelec"),
    // Pictures and paper
    STONY("Stony", "It rocks in color", 0x2B3A57, 0xFFFFFF, "stony", "polarock", "photo", "harrisite", "hopperauge", "shurestone", "daewood", "memorock", "mulestang"),
    XEROCKS("Xerocks", "Every rock looks the same", 0xC23B2E, 0xFFFFFF, "xerocks", "tellystone", "epstone", "page"),
    NONE("Cables and tools", "", 0x6B6E76, 0xFFFFFF, "serial", "display", "peripheral", "antenna", "audio", "usb", "video", "screwdriver");

    public final String label, slogan;
    /** The main color of the brand, and that of its name on it. */
    public final int color, ink;
    private final List<String> names;

    Brand(String label, String slogan, int color, int ink, String... names) {
        this.label = label;
        this.slogan = slogan;
        this.color = color;
        this.ink = ink;
        this.names = List.of(names);
    }

    /** The maker of an item of this mod, or null. */
    public static Brand of(Item item) {
        final var id = BuiltInRegistries.ITEM.getKey(item);
        if (!id.getNamespace().equals(AtRf.ID)) return null;
        for (Brand brand : values()) for (String name : brand.names) if (id.getPath().toLowerCase(Locale.ROOT).startsWith(name)) return brand;
        return null;
    }
}
