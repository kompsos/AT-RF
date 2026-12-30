package kompsos.atrf.block;

import kompsos.atrf.AtRf;
import kompsos.atrf.vm.MachineSpec;
import kompsos.atrf.vm.Part;
import net.minecraft.core.NonNullList;
import net.minecraft.util.StringRepresentable;
import net.minecraft.util.Unit;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;
import java.util.Map;

/**
 * The cases that a computer can be built in. Parts, screws and the lid are measured in units of a case that lies flat.
 * A tower is the same case standing on its side, so that its lid becomes a panel on the left.
 */
public enum Chassis implements StringRepresentable {
    DELLSLATE_433D(new MachineSpec.Chassis("Dellslate", "System 433D", true), false, Map.of(
            Slot.BOARD, Part.DELLSLATE_D433, Slot.POWER, Part.DELLSLATE_145W, Slot.CPU, Part.INBLOCK_I486DX_33,
            Slot.RAM1, Part.KINGSTONE_32, Slot.CARD1, Part.OCS_BASALT_VGA, Slot.DISK1, Part.SEAGRAVEL_ROCK_40)),
    BLOCKWAY_P5(new MachineSpec.Chassis("Blockway", "2000 P5-75", true), true, Map.of(
            Slot.BOARD, Part.BLOCKWAY_B5, Slot.POWER, Part.BLOCKWAY_200W, Slot.CPU, Part.INBLOCK_PENTABLOCK_75,
            Slot.RAM1, Part.KINGSTONE_32, Slot.CARD1, Part.MVIDIBLOC_PRISM_2M, Slot.DISK1, Part.WESTERN_DIGGITAL_CAVERN_80)),
    CHESTEC_PALLET(new MachineSpec.Chassis("Chestec", "Pallet 300", false), true, Map.of());

    /** The lid when it stands up, and where its two screws are. */
    static final AABB LID = new AABB(1, 4, 15.4, 15, 15, 16);
    static final Vec3[] SCREWS = {new Vec3(2.6, 4, 6.6), new Vec3(13.4, 4, 6.6)};

    public final MachineSpec.Chassis spec;
    public final boolean tower;
    /** These are where they are in the world, also on a tower. */
    public final AABB box, button, disc;
    private final Map<Slot, Part> factory;

    Chassis(MachineSpec.Chassis spec, boolean tower, Map<Slot, Part> factory) {
        this.spec = spec;
        this.tower = tower;
        this.factory = factory;
        box = tower ? new AABB(1, 0, 5, 5, 14, 16) : new AABB(1, 0, 5, 15, 4, 16);
        button = tower ? new AABB(2.1, 7, 4.5, 3.9, 8.6, 5.1) : new AABB(1.7, 1.1, 4.5, 3.3, 2.7, 5.1);
        disc = tower ? new AABB(1.2, 11, 4.7, 4.8, 12.5, 5.1) : new AABB(5.9, 2.05, 4.7, 9.7, 3.45, 5.1);
    }

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** From the units of the block to those of a case that lies flat. */
    public Vec3 toCase(Vec3 p) {
        return tower ? new Vec3(15 - p.y, p.x - 1, p.z) : p;
    }

    /** The other way around. */
    public Vec3 fromCase(Vec3 p) {
        return tower ? new Vec3(p.y + 1, 15 - p.x, p.z) : p;
    }

    public AABB fromCase(AABB box) {
        return tower ? new AABB(fromCase(box.getMinPosition()), fromCase(box.getMaxPosition())) : box;
    }

    public AABB lid() {
        return fromCase(LID);
    }

    public static Vec3 screwInCase(int i) {
        return SCREWS[i];
    }

    public Vec3 screw(int i) {
        return fromCase(SCREWS[i]);
    }

    /** What is inside a new one. */
    public NonNullList<ItemStack> factoryParts() {
        final NonNullList<ItemStack> parts = NonNullList.withSize(Slot.DESKTOP.size(), ItemStack.EMPTY);
        factory.forEach((slot, part) -> {
            final ItemStack stack = AtRf.stack(part);
            if (part.kind == Part.Kind.DISK) stack.set(AtRf.WITH_SYSTEM, Unit.INSTANCE);
            parts.set(slot.index, stack);
        });
        return parts;
    }
}
