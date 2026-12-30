package kompsos.atrf.vm;

import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;

/** What a computer is made of right now. Parts that aren't fitted are null or missing from their list. */
public record MachineSpec(Model model, Part cpu, List<Part> ram, List<Disk> disks, Part video) {

    /**
     * The things about a computer that the player can't change.
     *
     * @param cpu the processor when it is soldered to the board, or null
     * @param video the same for the graphics chip
     * @param portable the keyboard and pointer are built in, and it runs on a battery
     */
    public record Model(String brand, String name, String bios, int year, String board, int maxRamMb, int serialPorts, Part cpu, Part video, boolean portable) {
        /** The first computer in the mod: a 486-class pre-built home PC. */
        public static final Model DELLSLATE_433D = new Model(
                "Dellslate", "System 433D", "Dellslate BIOS A04", 1989, "Dellslate D433 system board", 128, 4, null, null, false);
        /** The first laptop: slower than the Dellslate, with a color screen. */
        public static final Model TOSHIBAMBOO_425 = new Model(
                "Toshibamboo", "Stalklite 425", "Toshibamboo BIOS V1.30", 1993, "Toshibamboo T425 main board", 64, 2,
                Part.INBLOCK_I486SL_25, Part.MVIDIBLOC_LCD, true);

        @Override
        public String toString() {
            return brand + " " + name;
        }
    }

    /** @param withSystem the disk comes from the factory with Microbloc Minestone on it */
    public record Disk(Part part, Path image, boolean withSystem) {}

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
        return new MachineSpec(model, model.cpu, List.of(Part.KINGSTONE_SLIM_16), List.of(new Disk(Part.SEAGRAVEL_PEBBLE_40, disk, true)), model.video);
    }

    /** The Dellslate the way it leaves the factory. */
    public static MachineSpec factory(Path disk) {
        return new MachineSpec(Model.DELLSLATE_433D, Part.INBLOCK_I486DX_33, List.of(Part.KINGSTONE_32),
                List.of(new Disk(Part.SEAGRAVEL_ROCK_40, disk, true)), Part.OCS_BASALT_VGA);
    }
}
