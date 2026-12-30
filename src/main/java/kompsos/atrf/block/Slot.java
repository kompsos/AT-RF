package kompsos.atrf.block;

import kompsos.atrf.vm.Part;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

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
    POWER(Part.Kind.POWER, 10.5, 0.5, 11, 14.4, 3.4, 15.4, 0.1);

    public final Part.Kind kind;
    public final AABB box, reach;

    Slot(Part.Kind kind, double x0, double y0, double z0, double x1, double y1, double z1, double grow) {
        this.kind = kind;
        box = new AABB(x0, y0, z0, x1, y1, z1);
        reach = box.inflate(grow, 0, kind == Part.Kind.CARD ? 0 : grow);
    }

    /** The slot at a point in model units, or null. */
    static Slot at(Vec3 point) {
        for (Slot slot : values()) if (slot.reach.inflate(0.05).contains(point)) return slot;
        return null;
    }
}
