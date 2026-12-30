package kompsos.atrf.vm;

import java.util.Locale;

/** Every part that goes inside a computer, with the real limit it stands for. */
public enum Part {
    INBLOCK_I486DX_33(Kind.CPU, "Inblock", "i486DX", 33),
    INBLOCK_I486DX2_66(Kind.CPU, "Inblock", "i486DX2", 66),
    OCS_SHARD_DX4_100(Kind.CPU, "OCS", "Shard DX4", 100),
    KINGSTONE_16(Kind.RAM, "Kingstone", "", 16),
    KINGSTONE_32(Kind.RAM, "Kingstone", "", 32),
    MINECRON_64(Kind.RAM, "Minecron", "", 64),
    SEAGRAVEL_ROCK_40(Kind.DISK, "Seagravel", "ST-Rock", 40),
    WESTERN_DIGGITAL_CAVERN_80(Kind.DISK, "Western Diggital", "Cavern", 80),
    SEAGRAVEL_BOULDER_170(Kind.DISK, "Seagravel", "ST-Boulder", 170),
    OCS_FLINT_MGA(Kind.CARD, "OCS", "Flint MGA 64 KB", 0),
    OCS_BASALT_VGA(Kind.CARD, "OCS", "Basalt VGA 512 KB", 0),
    DELLSLATE_145W(Kind.POWER, "Dellslate", "145 W", 145),
    KINGSTONE_SLIM_16(Kind.RAM, Fit.LAPTOP, "Kingstone", "Slim", 16),
    MINECRON_SLIM_32(Kind.RAM, Fit.LAPTOP, "Minecron", "Slim", 32),
    SEAGRAVEL_PEBBLE_40(Kind.DISK, Fit.LAPTOP, "Seagravel", "ST-Pebble", 40),
    WESTERN_DIGGITAL_BURROW_120(Kind.DISK, Fit.LAPTOP, "Western Diggital", "Burrow", 120),
    TOSHIBAMBOO_PA24(Kind.BATTERY, Fit.LAPTOP, "Toshibamboo", "PA24", 40),
    INBLOCK_I486SL_25(Kind.CPU, Fit.SOLDERED, "Inblock", "i486SL", 25),
    MVIDIBLOC_LCD(Kind.CARD, Fit.SOLDERED, "Mvidibloc", "Pane LCD 512 KB", 0);

    public enum Kind {CPU, RAM, DISK, CARD, POWER, BATTERY}

    /** Where a part goes. Soldered parts belong to a board and are never an item. */
    public enum Fit {DESKTOP, LAPTOP, SOLDERED}

    public final Kind kind;
    public final Fit fit;
    public final String brand, model;
    /** MHz for processors, megabytes for memory and disks, minutes for batteries. */
    public final int amount;

    Part(Kind kind, String brand, String model, int amount) {
        this(kind, Fit.DESKTOP, brand, model, amount);
    }

    Part(Kind kind, Fit fit, String brand, String model, int amount) {
        this.kind = kind;
        this.fit = fit;
        this.brand = brand;
        this.model = model;
        this.amount = amount;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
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
