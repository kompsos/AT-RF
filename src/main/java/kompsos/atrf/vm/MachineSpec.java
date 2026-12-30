package kompsos.atrf.vm;

/** The made-up parts of a computer and the real limits they stand for. */
public record MachineSpec(
        String brand, String model, String bios,
        String cpu, int cpuMhz,
        String ram, int ramMb,
        String disk, int diskMb,
        String gpu, String board) {

    /** The first computer in the mod: a 486-class pre-built home PC. */
    public static final MachineSpec DELLSLATE_433 = new MachineSpec(
            "Dellslate", "System 433D", "Dellslate BIOS A04",
            "Inblock i486DX", 33,
            "Kingstone", 32,
            "Seagravel ST-Rock", 40,
            "OCS Basalt VGA 512 KB", "Dellslate D433 system board");
}
