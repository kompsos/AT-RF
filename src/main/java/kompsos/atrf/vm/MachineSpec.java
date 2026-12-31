package kompsos.atrf.vm;

import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;

/**
 * What a computer is made of right now. Parts that aren't fitted are null or missing from their list.
 *
 * @param chassis what the case is called, or null when it comes with the board, as in a laptop
 * @param cards the cards that don't make a picture
 */
public record MachineSpec(Model model, Chassis chassis, Part power, Part cpu, List<Part> ram, List<Disk> disks, Part video, List<Part> cards) {
    public MachineSpec(Model model, Chassis chassis, Part power, Part cpu, List<Part> ram, List<Disk> disks, Part video) {
        this(model, chassis, power, cpu, ram, disks, video, List.of());
    }

    /** The first card with this use, or null. */
    public Part card(Part.Role role) {
        for (Part card : cards) if (card.role == role) return card;
        return null;
    }

    /** A case. The makers of pre-built computers only make them for their own boards and power supplies. */
    public record Chassis(String brand, String name, boolean preBuilt) {}


    /**
     * The things about a computer that the player can't change.
     *
     * @param preBuilt this board only works in the maker's own case, with the maker's own power supply
     * @param cpu the processor when it is soldered to the board, or null
     * @param video the same for the graphics chip
     * @param portable the keyboard and pointer are built in, and it runs on a battery
     */
    public record Model(String brand, String name, String bios, int year, String board, int maxRamMb, int serialPorts, boolean preBuilt, Part cpu, Part video, boolean portable) {
        /** The first computer in the mod: a 486-class pre-built home PC. */
        public static final Model DELLSLATE_433D = new Model(
                "Dellslate", "System 433D", "Dellslate BIOS A04", 1989, "Dellslate D433 system board", 128, 4, true, null, null, false);
        /** The first laptop: slower than the Dellslate, with a color screen. */
        public static final Model TOSHIBAMBOO_425 = new Model(
                "Toshibamboo", "Stalklite 425", "Toshibamboo BIOS V1.30", 1993, "Toshibamboo T425 main board", 64, 2, true,
                Part.INBLOCK_I486SL_25, Part.MVIDIBLOC_LCD, true);

        /** A faster laptop. */
        public static final Model COMPICK_PRISMARIO = new Model(
                "Compick", "Prismario 1075", "Compick ROM 7.09", 1995, "Compick P1075 main board", 96, 2, true,
                Part.OCS_SHARD_SL_75, Part.MVIDIBLOC_LCD, true);
        /** The Pentablock-class pre-built home PC. */
        public static final Model BLOCKWAY_P5 = new Model(
                "Blockway", "2000 P5-75", "Blockway BIOS 1.00.09", 1994, "Blockway B5 system board", 256, 4, true, null, null, false);
        public static final Model GIGABLOCK_GA486 = new Model(
                "Gigablock", "GA-486", "Gigablock AmberBIOS 2.10", 1992, "Gigablock GA-486", 128, 4, false, null, null, false);
        public static final Model MINESTAR_MS5 = new Model(
                "Gigablock", "MS-5 Creeper", "Gigablock AmberBIOS 4.51", 1995, "Gigablock MS-5 Creeper", 256, 4, false, null, null, false);
        public static final Model NETHERSERVER_LC = new Model(
                "Hewlett-Pickaxe", "Netherserver LC", "Hewlett-Pickaxe BIOS D.03.11", 1996, "Hewlett-Pickaxe D5 server board", 512, 4, true, null, null, false);
        public static final Model ULTRA_PETAL = new Model(
                "Sunflower", "Ultra Petal 2", "Sunflower OpenBloom 3.5", 1997, "Sunflower U2 server board", 512, 4, true, null, null, false);
        public static final Model ASUSTONE_PVI = new Model(
                "Asustone", "PVI-486", "Asustone AmberBIOS 2.05", 1993, "Asustone PVI-486", 256, 4, false, null, null, false);
        public static final Model ASUSTONE_P55 = new Model(
                "Asustone", "P55T", "Asustone AmberBIOS 4.60", 1997, "Asustone P55T", 512, 4, false, null, null, false);
        public static final Model GIGABLOCK_GA586 = new Model(
                "Gigablock", "GA-586", "Gigablock AmberBIOS 3.20", 1996, "Gigablock GA-586", 384, 4, false, null, null, false);
        /** A server board that fits any server case without a brand of its own. */
        public static final Model ASUSTONE_XG = new Model(
                "Asustone", "XG", "Asustone AmberBIOS 6.00", 1998, "Asustone XG server board", 512, 4, false, null, null, false);
        /** A case without a board in it. */
        public static final Model NONE = new Model("", "", "", 0, "", 0, 0, false, null, null, false);

        /** What a board turns a case into. */
        public static Model of(Part board) {
            return switch (board) {
                case DELLSLATE_D433 -> DELLSLATE_433D;
                case BLOCKWAY_B5 -> BLOCKWAY_P5;
                case GIGABLOCK_GA486 -> GIGABLOCK_GA486;
                case MINESTAR_MS5 -> MINESTAR_MS5;
                case ASUSTONE_PVI -> ASUSTONE_PVI;
                case ASUSTONE_P55 -> ASUSTONE_P55;
                case GIGABLOCK_GA586 -> GIGABLOCK_GA586;
                case ASUSTONE_XG -> ASUSTONE_XG;
                case PICKAXE_D5 -> NETHERSERVER_LC;
                case SUNFLOWER_U2 -> ULTRA_PETAL;
                case null, default -> NONE;
            };
        }

        public static List<Model> values() {
            return List.of(DELLSLATE_433D, TOSHIBAMBOO_425, COMPICK_PRISMARIO, BLOCKWAY_P5, GIGABLOCK_GA486, MINESTAR_MS5, NETHERSERVER_LC, ULTRA_PETAL, ASUSTONE_PVI, ASUSTONE_P55, GIGABLOCK_GA586, ASUSTONE_XG);
        }

        /** What is soldered to the board besides the graphics chip. */
        public List<Part> cards() {
            return portable ? List.of(Part.COBBLE_ETHERSTONE_SLIM) : List.of();
        }

        /** A new one comes with the server installation instead of a workstation. */
        public boolean server() {
            return this == NETHERSERVER_LC || this == ULTRA_PETAL || this == ASUSTONE_XG;
        }

        @Override
        public String toString() {
            return brand + " " + name;
        }
    }

    /** @param withSystem the disk comes from the factory with Microbloc Minestone on it */
    public record Disk(Part part, Path image, boolean withSystem) {}

    /** What this computer is called: the brand and model of a pre-built one, or the case of a custom one. */
    public String name() {
        return chassis == null || model.preBuilt ? model.toString() : "Custom computer, " + chassis.brand + " " + chassis.name;
    }

    /** Watts that all parts need together. */
    public int draw() {
        int watts = Part.DELLSLATE_D433.draw() + (cpu == null ? 0 : cpu.draw()) + (video == null ? 0 : video.draw());
        for (Part part : ram) watts += part.draw();
        for (Part card : cards) watts += card.draw();
        for (Disk disk : disks) watts += disk.part.draw();
        return watts;
    }

    /** Why the BIOS refuses to go on, in words, or null when everything belongs together. */
    public String problem() {
        if (chassis == null) return null; // A laptop, where nothing else fits.
        if (chassis.preBuilt && !model.brand.equals(chassis.brand)) return "This " + chassis.brand + " case needs a " + chassis.brand + " board.";
        if (model.preBuilt && !model.brand.equals(chassis.brand)) return "This " + model.brand + " board needs a " + model.brand + " case.";
        if (model.preBuilt && power != null && !power.brand.equals(model.brand)) return "This computer needs a " + model.brand + " power supply.";
        if (power != null && draw() > power.amount) return "The parts need " + draw() + " W. This power supply gives " + power.amount + " W.";
        return null;
    }

    /** Memory the computer can use. The board ignores what is above its limit. */
    public int ramMb() {
        return Math.min(model.maxRamMb, ram.stream().mapToInt(p -> p.amount).sum());
    }

    /** The memory sticks by name, such as "2 x Kingstone 32 MB". */
    public String ramLabel() {
        return ram.stream().distinct().map(p -> {
            final long count = ram.stream().filter(q -> q == p).count();
            return (count > 1 ? count + " x " : "") + p.label();
        }).collect(Collectors.joining(", "));
    }

    /** The Toshibamboo the way it leaves the factory. */
    public static MachineSpec laptop(Path disk) {
        final Model model = Model.TOSHIBAMBOO_425;
        return new MachineSpec(model, null, null, model.cpu, List.of(Part.KINGSTONE_SLIM_16), List.of(new Disk(Part.SEAGRAVEL_PEBBLE_40, disk, true)), model.video, model.cards());
    }

    /** The Dellslate the way it leaves the factory. */
    public static MachineSpec factory(Path disk) {
        return new MachineSpec(Model.DELLSLATE_433D, new Chassis("Dellslate", "System 433D", true), Part.DELLSLATE_145W, Part.INBLOCK_I486DX_33, List.of(Part.KINGSTONE_32),
                List.of(new Disk(Part.SEAGRAVEL_ROCK_40, disk, true)), Part.OCS_BASALT_VGA);
    }
}
