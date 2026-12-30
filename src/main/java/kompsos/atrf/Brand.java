package kompsos.atrf;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;

import java.util.List;
import java.util.Locale;

/** The makers in the order of the creative tab, each with its colors. The logos are in textures/gui/brands.png, one below the other. */
public enum Brand {
    DELLSLATE("Dellslate", "Computers that just work", 0x2F5C9E, 0xFFFFFF, "dellslate"),
    BLOCKWAY("Blockway 2000", "The friendly computer company", 0xF2F0EA, 0x1E1E22, "blockway"),
    TOSHIBAMBOO("Toshibamboo", "Computers that travel", 0xC42B28, 0xFFFFFF, "toshibamboo"),
    COMPICK("Compick", "Dig deeper", 0x1D8A80, 0xFFFFFF, "compick"),
    PICKAXE("Hewlett-Pickaxe", "Servers for serious mining", 0x1C74B8, 0xFFFFFF, "netherserver", "pickaxe"),
    SUNFLOWER("Sunflower Microsystems", "The network is the garden", 0x5A3F94, 0xFFD23C, "ultra_petal", "sunflower"),
    CHESTEC("Chestec", "Cases with room for more", 0x8A5A2B, 0xFFE3B0, "chestec"),
    GIGABLOCK("Gigablock", "Boards to build on", 0x1F49B0, 0xFFFFFF, "gigablock"),
    MINESTAR("MineStar", "Boards with bite", 0xB01722, 0xFFFFFF, "minestar"),
    ASUSTONE("Asustone", "In search of incredible stone", 0x1B3F7A, 0xFFFFFF, "asustone"),
    INBLOCK("Inblock", "Processors inside", 0x1168B4, 0xFFFFFF, "inblock"),
    OCS("OCS", "Obsidian Chip Systems", 0x2B1F42, 0xC79BFF, "ocs"),
    CYROCK("Cyrock", "Fast enough, for less", 0xB8472A, 0xFFFFFF, "cyrock"),
    MVIDIBLOC("Mvidibloc", "Pictures with depth", 0x4C8F1E, 0xFFFFFF, "mvidibloc"),
    MATROCKS("Matrocks", "Sharp to the last dot", 0x23356B, 0xFFFFFF, "matrocks"),
    TRIDENTITE("Tridentite", "Thrown and caught again", 0x1E6F78, 0xFFFFFF, "tridentite"),
    BLAZE("3Dblaze", "Worlds on fire", 0x20120A, 0xFFB02E, "blaze"),
    KINGSTONE("Kingstone", "Memory fit for a king", 0x9E1E1E, 0xFFFFFF, "kingstone"),
    MINECRON("Minecron", "Memory that lasts", 0x1C5EA8, 0xD9F0FF, "minecron"),
    CORSALT("Corsalt", "A pinch more speed", 0x20242C, 0xF2D34A, "corsalt"),
    SEAGRAVEL("Seagravel", "Disks solid as rock", 0x2E8B57, 0xFFFFFF, "seagravel"),
    WESTERN_DIGGITAL("Western Diggital", "Dig up your data", 0x20386E, 0xF5C542, "western_diggital"),
    MAXTORCH("Maxtorch", "A light in every file", 0xC7641A, 0xFFFFFF, "maxtorch"),
    QUANTUMINE("Quantumine", "Small steps, big disks", 0x4B2E83, 0xFFFFFF, "quantumine"),
    REDSONIC("Redsonic", "Power you can feel", 0x7A1414, 0xFFB9A0, "redsonic"),
    ENERMINER("Enerminer", "Never runs dry", 0x35373D, 0xF0B429, "enerminer"),
    COBBLE("3Cobble", "Networks from solid blocks", 0x3E7F88, 0xFFFFFF, "cobble", "network_cable", "phone"),
    REALTUFF("Realtuff", "Plain and tough", 0x5C6660, 0xFFFFFF, "realtuff"),
    GOLEM("Golem Robotics", "Carries every message", 0xB98A5E, 0x2A1C10, "golem"),
    ADLITH("Adlith", "The first song of the PC", 0x3D3F8F, 0xFFE9A8, "adlith"),
    CREEPTIVE("Creeptive", "Sound with a hiss", 0x2F9E3A, 0xFFFFFF, "creeptive"),
    VIEWSCULK("ViewSculk", "See more in the dark", 0x0B3B45, 0x38E0D8, "viewsculk"),
    HOLLOWCRAFTERS("Hollowcrafters", "The world in a wooden room", 0x5B2A1E, 0xF3D9A4, "hollowcrafters"),
    KENWOODLAND("Kenwoodland", "Heard beyond the forest", 0x23262C, 0xFF7A2A, "kenwoodland"),
    ICOAL("Icoal", "Burns through the noise", 0x1F1F22, 0xFF4A3A, "icoal"),
    MIDLANTERN("Midlantern", "Lights up the road", 0x8C4A12, 0xFFE2A0, "midlantern"),
    AMETHYTRON("Amethytron", "Power that rings", 0x6A3FA0, 0xF2E6FF, "amethytron"),
    VIBROBLOCK("Vibroblock", "Dots without effort", 0xB08A2E, 0x1E1608, "vibroblock"),
    CACTUSCRAFT("Cactuscraft", "Antennas with a point", 0x3C7A3A, 0xFFFFFF, "cactuscraft"),
    SKYHOPPER("Skyhopper", "Catches what falls from the sky", 0x2A6FB0, 0xFFFFFF, "skyhopper"),
    REDSTONE_SHACK("Redstone Shack", "You have questions, we have wires", 0xB3261E, 0xFFFFFF, "redstone_shack"),
    TELLYSTONE("Tellystone", "Write it once, read it far away", 0x8E8A7C, 0x1E1E22, "tellystone"),
    XEROCKS("Xerocks", "Every rock looks the same", 0xC23B2E, 0xFFFFFF, "xerocks"),
    QUARTZTRONICS("Quartztronics", "Where radio meets data", 0x8E3B8C, 0xFFFFFF, "quartztronics"),
    NETHERELEC("Netherelec", "Hear it all, even down here", 0x6E1423, 0xFFB36B, "netherelec"),
    POLAROCK("Polarock", "Set in stone in a second", 0xF2F2EE, 0x1E1E22, "polarock", "photo"),
    STONY("Stony", "It rocks in color", 0x2B3A57, 0xFFFFFF, "stony"),
    HARRISITE("Harrisite", "Pictures for everyone", 0xB45428, 0xFFFFFF, "harrisite"),
    HOPPERAUGE("Hopperauge", "Catches every channel", 0x28606C, 0xFFE27A, "hopperauge"),
    SHURESTONE("Shurestone", "Hears a pebble drop", 0x4A4E57, 0xE8D9A8, "shurestone"),
    VERBATLITH("Verbatlith", "Written in light", 0x2A3F8F, 0xFFFFFF, "verbatlith"),
    SANDSTONE("Sandstone", "Holds more than it looks", 0xC9A85C, 0x3A2A12, "sandstone"),
    MAXSHELL("Maxshell", "Survives any explosion", 0x16181C, 0xE8B23A, "maxshell"),
    IOMEGALITH("Iomegalith", "Big blocks of data", 0x2C6E8E, 0xFFFFFF, "iomegalith"),
    EPSTONE("Epstone", "Every dot in its place", 0x1D3F8C, 0xFFFFFF, "epstone", "page"),
    MICROBLOC("Microbloc", "Makers of Minestone", 0x3A7D44, 0xFFFFFF, "minestone"),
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
