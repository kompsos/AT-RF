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

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The cases that a computer can be built in. Parts, screws and the lid are measured in units of a case that lies flat.
 * A tower is the same case standing on its side, so that its lid becomes a panel on the left. A server is the same
 * case on top of a row of drive bays.
 */
public enum Chassis implements StringRepresentable {
    DELLSLATE_433D(new MachineSpec.Chassis("Dellslate", "System 433D", true), Shape.FLAT, Map.of(
            Slot.BOARD, Part.DELLSLATE_D433, Slot.POWER, Part.DELLSLATE_145W, Slot.CPU, Part.INBLOCK_I486DX_33,
            Slot.RAM1, Part.KINGSTONE_32, Slot.CARD1, Part.OCS_BASALT_VGA, Slot.DISK1, Part.SEAGRAVEL_ROCK_40)),
    BLOCKWAY_P5(new MachineSpec.Chassis("Blockway", "2000 P5-75", true), Shape.TOWER, Map.of(
            Slot.BOARD, Part.BLOCKWAY_B5, Slot.POWER, Part.BLOCKWAY_200W, Slot.CPU, Part.INBLOCK_PENTABLOCK_75,
            Slot.RAM1, Part.KINGSTONE_32, Slot.CARD1, Part.MVIDIBLOC_PRISM_2M, Slot.DISK1, Part.WESTERN_DIGGITAL_CAVERN_80)),
    CHESTEC_PALLET(new MachineSpec.Chassis("Chestec", "Pallet 300", false), Shape.TOWER, Map.of()),
    NETHERSERVER_LC(new MachineSpec.Chassis("Hewlett-Pickaxe", "Netherserver LC", true), Shape.SERVER, Map.of(
            Slot.BOARD, Part.PICKAXE_D5, Slot.POWER, Part.PICKAXE_350W, Slot.CPU, Part.INBLOCK_PENTABLOCK_PRO_200,
            Slot.RAM1, Part.KINGSTONE_ECC_128, Slot.CARD1, Part.OCS_BASALT_VGA, Slot.BAY1, Part.SEAGRAVEL_ROCK_40,
            Slot.BAY2, Part.SEAGRAVEL_BOULDER_170, Slot.BAY3, Part.SEAGRAVEL_BOULDER_170)),
    ULTRA_PETAL(new MachineSpec.Chassis("Sunflower", "Ultra Petal 2", true), Shape.SERVER, Map.of(
            Slot.BOARD, Part.SUNFLOWER_U2, Slot.POWER, Part.SUNFLOWER_380W, Slot.CPU, Part.OCS_OBELISK_MP_266,
            Slot.RAM1, Part.KINGSTONE_ECC_128, Slot.RAM2, Part.KINGSTONE_ECC_128, Slot.CARD1, Part.MVIDIBLOC_PRISM_2M,
            Slot.BAY1, Part.SEAGRAVEL_ROCK_40, Slot.BAY2, Part.WESTERN_DIGGITAL_QUARRY_500));

    private enum Shape {FLAT, TOWER, SERVER}

    /** How far a server lifts the part of the case with the board in it, to make room for the drive bays. */
    public static final double LIFT = 10;

    /** The lid when it stands up, and where its two screws are. */
    static final AABB LID = new AABB(1, 4, 15.4, 15, 15, 16);
    static final Vec3[] SCREWS = {new Vec3(2.6, 4, 6.6), new Vec3(13.4, 4, 6.6)};

    public final MachineSpec.Chassis spec;
    public final boolean tower, server;
    /** These are where they are in the world, also on a tower. */
    public final AABB box, button, disc, usb;
    private final Map<Slot, Part> factory;
    private final List<Slot> slots;

    Chassis(MachineSpec.Chassis spec, Shape shape, Map<Slot, Part> factory) {
        this.spec = spec;
        tower = shape == Shape.TOWER;
        server = shape == Shape.SERVER;
        this.factory = factory;
        slots = Slot.DESKTOP.stream().filter(slot -> server ? slot != Slot.DISK1 && slot != Slot.DISK2 : !slot.bay()).toList();
        if (tower) {
            box = new AABB(1, 0, 5, 5, 14, 16);
            button = new AABB(2.1, 7, 4.5, 3.9, 8.6, 5.1);
            disc = new AABB(1.2, 11, 4.7, 4.8, 12.5, 5.1);
            usb = new AABB(2.3, 4.9, 4.8, 3.4, 5.4, 5.1);
        } else {
            final double lift = server ? LIFT : 0;
            box = new AABB(1, 0, 5, 15, 4 + lift, 16);
            button = new AABB(1.7, 1.1, 4.5, 3.3, 2.7, 5.1).move(0, lift, 0);
            disc = new AABB(5.9, 2.05, 4.7, 9.7, 3.45, 5.1).move(0, lift, 0);
            usb = new AABB(12.6, 0.45, 4.8, 13.7, 0.95, 5.1).move(0, lift, 0);
        }
    }

    /** Where parts go in this case. */
    public List<Slot> slots() {
        return slots;
    }

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Low enough for a monitor on top. */
    public boolean flat() {
        return !tower && !server;
    }

    /** From the units of the block to those of a case that lies flat. */
    public Vec3 toCase(Vec3 p) {
        return tower ? new Vec3(15 - p.y, p.x - 1, p.z) : server ? p.subtract(0, LIFT, 0) : p;
    }

    /** The other way around. */
    public Vec3 fromCase(Vec3 p) {
        return tower ? new Vec3(p.y + 1, 15 - p.x, p.z) : server ? p.add(0, LIFT, 0) : p;
    }

    public AABB fromCase(AABB box) {
        return new AABB(fromCase(box.getMinPosition()), fromCase(box.getMaxPosition()));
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
            if (part.kind == Part.Kind.DISK && (slot == Slot.DISK1 || slot == Slot.BAY1)) stack.set(AtRf.WITH_SYSTEM, Unit.INSTANCE);
            parts.set(slot.index, stack);
        });
        return parts;
    }
}
