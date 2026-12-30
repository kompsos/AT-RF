package kompsos.atrf.block;

import kompsos.atrf.vm.Part;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Places for parts inside a computer. Boxes are where the part sits, in sixteenths, with the front to the north. */
public enum Slot {
    CPU(Part.Kind.CPU, 6.2, 0.9, 6.2, 9.4, 2.5, 9.4, 0.2),
    RAM1(Part.Kind.RAM, 1.8, 0.9, 6, 5.6, 2.7, 6.5, 0.38),
    RAM2(Part.Kind.RAM, 1.8, 0.9, 7.3, 5.6, 2.7, 7.8, 0.38),
    RAM3(Part.Kind.RAM, 1.8, 0.9, 8.6, 5.6, 2.7, 9.1, 0.38),
    RAM4(Part.Kind.RAM, 1.8, 0.9, 9.9, 5.6, 2.7, 10.4, 0.38),
    CARD1(Part.Kind.CARD, 7.9, 0.9, 11, 8.3, 3.4, 15.5, 0.9),
    CARD2(Part.Kind.CARD, 5.4, 0.9, 11, 5.8, 3.4, 15.5, 0.9),
    CARD3(Part.Kind.CARD, 2.9, 0.9, 11, 3.3, 3.4, 15.5, 0.9),
    DISK1(Part.Kind.DISK, 10.7, 0.5, 5.8, 14.1, 1.9, 10.2, 0.1),
    DISK2(Part.Kind.DISK, 10.7, 2, 5.8, 14.1, 3.4, 10.2, 0.1),
    POWER(Part.Kind.POWER, 10.5, 0.5, 11, 14.4, 3.4, 15.4, 0.1),
    /** Under everything that is plugged into it, so it comes last. */
    BOARD(Part.Kind.BOARD, 1.6, 0.5, 5.7, 10.2, 1.3, 15.5, 0),
    /** In the front, not inside. See {@link Chassis#disc}. */
    DISC(Part.Kind.DISC, 0, 0, 0, 0, 0, 0, 0),
    /** The drive bays of a server, below the rest of its case. Disks stand up in them and slide out of the front. */
    BAY1(12.35), BAY2(10.25), BAY3(8.15), BAY4(6.05), BAY5(3.95), BAY6(1.85),

    // In the bottom of the laptop. The boxes are for a laptop that lies on its closed screen.
    LAPTOP_RAM1(Part.Kind.RAM, 2.8, 1.5, 7.3, 6.4, 1.9, 8.9, 0.2),
    LAPTOP_RAM2(Part.Kind.RAM, 2.8, 1.5, 9.7, 6.4, 1.9, 11.3, 0.2),
    LAPTOP_DISK(Part.Kind.DISK, 10, 1.3, 7.2, 13.2, 2.2, 11.6, 0.2),
    LAPTOP_BATTERY(Part.Kind.BATTERY, 8.4, 1.4, 2.6, 14.2, 2.8, 6, 0),
    /** In the right side, while the laptop stands on its feet. */
    LAPTOP_DISC(Part.Kind.DISC, 0, 0, 0, 0, 0, 0, 0),
    /** The USB sockets on the outside, for USB drives. See {@link Chassis#usb}. */
    LAPTOP_USB(Part.Kind.USB, 0, 0, 0, 0, 0, 0, 0),
    USB(Part.Kind.USB, 0, 0, 0, 0, 0, 0, 0);

    /** The slots of each kind of computer. */
    public static final List<Slot> DESKTOP = of(false), LAPTOP = of(true);

    public final Part.Kind kind;
    public final AABB box, reach;
    /** Number of this slot in its own computer. Saved with worlds. */
    public final int index;
    private final boolean laptop;

    Slot(Part.Kind kind, double x0, double y0, double z0, double x1, double y1, double z1, double grow) {
        this.kind = kind;
        laptop = name().startsWith("LAPTOP");
        // The first nineteen belong to desktops and servers, and so does the last, which came later.
        index = laptop ? ordinal() - 19 : name().equals("USB") ? 19 : ordinal();
        box = new AABB(x0, y0, z0, x1, y1, z1);
        reach = box.inflate(grow, 0, kind == Part.Kind.CARD ? 0 : grow);
    }

    Slot(double x) {
        this(Part.Kind.DISK, x, -4.7, 4.7, x + 1.8, -0.8, 9.4, 0.1);
    }

    /** A bay in the front of a server. */
    public boolean bay() {
        return name().startsWith("BAY");
    }

    /** On the outside of a computer, where things go in and out while it is on. */
    public boolean outside() {
        return kind == Part.Kind.DISC || kind == Part.Kind.USB;
    }

    private static List<Slot> of(boolean laptop) {
        return java.util.Arrays.stream(values()).filter(slot -> slot.laptop == laptop).toList();
    }

    public boolean fits(Part part) {
        return part.kind == kind && (part.fit == Part.Fit.ANY || (part.fit == Part.Fit.LAPTOP) == laptop);
    }

    /** This slot is part of the board. */
    public boolean onBoard() {
        return !laptop && (kind == Part.Kind.CPU || kind == Part.Kind.RAM || kind == Part.Kind.CARD);
    }

    /** The bay whose front is at a point, or null. */
    public static Slot bayAt(List<Slot> slots, Vec3 point) {
        for (Slot slot : slots) if (slot.bay() && point.z < slot.box.minZ + 0.8 && slot.reach.inflate(0.05).contains(point.x, point.y, slot.box.minZ)) return slot;
        return null;
    }

    /** The slot at a point in model units, or null. */
    public static Slot at(List<Slot> slots, Vec3 point) {
        for (Slot slot : slots) if (!slot.outside() && slot.reach.inflate(0.05).contains(point)) return slot;
        return null;
    }
}
