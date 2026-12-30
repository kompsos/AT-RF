package kompsos.atrf.vm;

import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;

/** What a computer is made of right now. Parts that aren't fitted are null or missing from their list. */
public record MachineSpec(Model model, Part cpu, List<Part> ram, List<Disk> disks, Part video) {

    /** The things about a computer that the player can't change. */
    public record Model(String brand, String name, String bios, String board, int maxRamMb) {
        /** The first computer in the mod: a 486-class pre-built home PC. */
        public static final Model DELLSLATE_433D = new Model(
                "Dellslate", "System 433D", "Dellslate BIOS A04", "Dellslate D433 system board", 128);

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

    /** The Dellslate the way it leaves the factory. */
    public static MachineSpec factory(Path disk) {
        return new MachineSpec(Model.DELLSLATE_433D, Part.INBLOCK_I486DX_33, List.of(Part.KINGSTONE_32),
                List.of(new Disk(Part.SEAGRAVEL_ROCK_40, disk, true)), Part.OCS_BASALT_VGA);
    }
}
