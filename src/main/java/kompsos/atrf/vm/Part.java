package kompsos.atrf.vm;

import java.util.Locale;

/** Every part that goes inside a computer, with the real limit it stands for. */
public enum Part {
    INBLOCK_I486DX_33(Kind.CPU, "Inblock", "i486DX", 33),
    INBLOCK_I486DX2_66(Kind.CPU, "Inblock", "i486DX2", 66),
    OCS_SHARD_DX4_100(Kind.CPU, "OCS", "Shard DX4", 100),
    INBLOCK_PENTABLOCK_75(Kind.CPU, Fit.SOCKET_5, "Inblock", "Pentablock", 75),
    INBLOCK_PENTABLOCK_133(Kind.CPU, Fit.SOCKET_5, "Inblock", "Pentablock", 133),
    OCS_OBELISK_100(Kind.CPU, Fit.SOCKET_5, "OCS", "Obelisk K5", 100),
    INBLOCK_PENTABLOCK_PRO_200(Kind.CPU, Fit.SERVER, "Inblock", "Pentablock Pro", 200),
    OCS_OBELISK_MP_266(Kind.CPU, Fit.SERVER, "OCS", "Obelisk MP", 266),
    KINGSTONE_16(Kind.RAM, "Kingstone", "", 16),
    KINGSTONE_32(Kind.RAM, "Kingstone", "", 32),
    MINECRON_64(Kind.RAM, "Minecron", "", 64),
    KINGSTONE_ECC_128(Kind.RAM, Fit.SERVER, "Kingstone", "ECC", 128),
    SEAGRAVEL_ROCK_40(Kind.DISK, "Seagravel", "ST-Rock", 40),
    WESTERN_DIGGITAL_CAVERN_80(Kind.DISK, "Western Diggital", "Cavern", 80),
    SEAGRAVEL_BOULDER_170(Kind.DISK, "Seagravel", "ST-Boulder", 170),
    WESTERN_DIGGITAL_QUARRY_500(Kind.DISK, "Western Diggital", "Quarry", 500),
    OCS_FLINT_MGA(Kind.CARD, "OCS", "Flint MGA 64 KB", 0),
    OCS_BASALT_VGA(Kind.CARD, "OCS", "Basalt VGA 512 KB", 0),
    MVIDIBLOC_PRISM_2M(Kind.CARD, "Mvidibloc", "Prism 2 MB", 0),
    OCS_OBSIDIAN_3D(Kind.CARD, "OCS", "Obsidian 3D 4 MB", 0),
    MVIDIBLOC_RIVET(Kind.CARD, "Mvidibloc", "Rivet 8 MB", 0),
    COBBLE_ETHERSTONE(Kind.CARD, Role.NETWORK, "3Cobble", "EtherStone 10", 62_500),
    GOLEM_IRONLINK(Kind.CARD, Role.NETWORK, "Golem Robotics", "IronLink 100", 625_000),
    COBBLE_DIALSTONE(Kind.CARD, Role.MODEM, "3Cobble", "Dialstone 14.4 modem", 90),
    GOLEM_COURIER(Kind.CARD, Role.MODEM, "Golem Robotics", "Courier 33.6 modem", 210),
    CREEPTIVE_NOTEBLASTER(Kind.CARD, Role.SOUND, "Creeptive", "Noteblaster 16", 0),
    DELLSLATE_145W(Kind.POWER, "Dellslate", "145 W", 145),
    BLOCKWAY_200W(Kind.POWER, "Blockway", "200 W", 200),
    REDSONIC_150W(Kind.POWER, "Redsonic", "Ember 150 W", 150),
    ENERMINER_250W(Kind.POWER, "Enerminer", "Motherlode 250 W", 250),
    PICKAXE_350W(Kind.POWER, Fit.SERVER, "Hewlett-Pickaxe", "350 W", 350),
    SUNFLOWER_380W(Kind.POWER, Fit.SERVER, "Sunflower", "380 W", 380),
    DELLSLATE_D433(Kind.BOARD, "Dellslate", "D433 system board", 0),
    BLOCKWAY_B5(Kind.BOARD, Fit.SOCKET_5, "Blockway", "B5 system board", 0),
    GIGABLOCK_GA486(Kind.BOARD, "Gigablock", "GA-486", 0),
    MINESTAR_MS5(Kind.BOARD, Fit.SOCKET_5, "MineStar", "MS-5 Creeper", 0),
    PICKAXE_D5(Kind.BOARD, Fit.SERVER, "Hewlett-Pickaxe", "D5 server board", 0),
    SUNFLOWER_U2(Kind.BOARD, Fit.SERVER, "Sunflower", "U2 server board", 0),
    MINESTONE_DISC(Kind.DISC, Fit.ANY, "Microbloc", "Minestone install disc", 0),
    VERBATLITH_CDRW(Kind.DISC, Fit.ANY, "Verbatlith", "CD-RW", 650),
    SANDSTONE_STICK(Kind.USB, Fit.ANY, "Sandstone", "Cruiser USB drive", 64),
    MAXSHELL_FLOPPY(Kind.FLOPPY, Fit.ANY, "Maxshell", "HD floppy disc", 0),
    QUARTZTRONICS_SKYLINK(Kind.CARD, Role.RADIO, "Quartztronics", "SkyLink radio card", RadioCard.BYTES_PER_TICK),
    HOPPERAUGE_WINTV(Kind.CARD, Role.TV, "Hopperauge", "WinTV card", 0),
    KINGSTONE_SLIM_16(Kind.RAM, Fit.LAPTOP, "Kingstone", "Slim", 16),
    MINECRON_SLIM_32(Kind.RAM, Fit.LAPTOP, "Minecron", "Slim", 32),
    SEAGRAVEL_PEBBLE_40(Kind.DISK, Fit.LAPTOP, "Seagravel", "ST-Pebble", 40),
    WESTERN_DIGGITAL_BURROW_120(Kind.DISK, Fit.LAPTOP, "Western Diggital", "Burrow", 120),
    TOSHIBAMBOO_PA24(Kind.BATTERY, Fit.LAPTOP, "Toshibamboo", "PA24", 40),
    COMPICK_CELL_60(Kind.BATTERY, Fit.LAPTOP, "Compick", "Cell 60", 60),
    OCS_SHARD_SL_75(Kind.CPU, Fit.SOLDERED, "OCS", "Shard SL", 75),
    INBLOCK_I486SL_25(Kind.CPU, Fit.SOLDERED, "Inblock", "i486SL", 25),
    MVIDIBLOC_LCD(Kind.CARD, Fit.SOLDERED, "Mvidibloc", "Pane LCD 512 KB", 0),
    COBBLE_ETHERSTONE_SLIM(Kind.CARD, Fit.SOLDERED, Role.NETWORK, "3Cobble", "EtherStone Slim", 62_500);

    public enum Kind {CPU, RAM, DISK, CARD, POWER, BATTERY, BOARD, DISC, USB, FLOPPY}

    /** What a card is for. Everything that isn't a card has none. */
    public enum Role {NONE, VIDEO, NETWORK, MODEM, SOUND, RADIO, TV}

    /**
     * Where a part goes. Socket 5 is for Pentablock-class processors and the boards that take them, and those
     * marked with plain DESKTOP have a 486 socket. SERVER parts only go in servers. Soldered parts belong to a board and are never an item.
     */
    public enum Fit {DESKTOP, SOCKET_5, SERVER, LAPTOP, SOLDERED, ANY}

    public final Kind kind;
    public final Fit fit;
    public final Role role;
    public final String brand, model;
    /** MHz for processors, megabytes for memory, disks and discs, minutes for batteries, bytes in a tick for network cards and modems. */
    public final int amount;

    Part(Kind kind, String brand, String model, int amount) {
        this(kind, Fit.DESKTOP, brand, model, amount);
    }

    Part(Kind kind, Fit fit, String brand, String model, int amount) {
        this(kind, fit, kind == Kind.CARD ? Role.VIDEO : Role.NONE, brand, model, amount);
    }

    Part(Kind kind, Role role, String brand, String model, int amount) {
        this(kind, Fit.DESKTOP, role, brand, model, amount);
    }

    Part(Kind kind, Fit fit, Role role, String brand, String model, int amount) {
        this.kind = kind;
        this.fit = fit;
        this.role = role;
        this.brand = brand;
        this.model = model;
        this.amount = amount;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Cycles per second that the emulator runs. A Pentablock does more at the same speed than a 486. */
    public int hz() {
        return switch (fit) {
            case SOCKET_5 -> 80_000_000 + amount * 600_000;
            case SERVER -> 100_000_000 + amount * 450_000;
            default -> amount * 1_000_000;
        };
    }

    /** How many bytes of files a disc or a USB drive holds, or 0 for anything else. */
    public long room() {
        return switch (kind) {
            case DISC, USB -> (long) amount << 20;
            case FLOPPY -> 1_474_560;
            default -> 0;
        };
    }

    /** Watts that this part needs. */
    public int draw() {
        return switch (kind) {
            case CPU -> switch (fit) {
                case SERVER -> 40 + amount / 5;
                case SOCKET_5 -> 25 + amount / 4;
                default -> 5 + amount / 10;
            };
            case RAM -> 3;
            case DISK -> 18;
            case CARD -> role == Role.VIDEO ? 18 : 6;
            case BOARD -> 35;
            default -> 0;
        };
    }

    /** The way the BIOS and the system name this part. */
    public String label() {
        final String unit = switch (kind) {
            case CPU -> " MHz";
            case RAM, DISK -> " MB";
            default -> null;
        };
        final String name = model.isEmpty() ? brand : brand + " " + model;
        return unit == null ? name : name + " " + amount + unit;
    }

    /** A card that only knows one color. */
    public boolean monochrome() {
        return this == OCS_FLINT_MGA;
    }
}
