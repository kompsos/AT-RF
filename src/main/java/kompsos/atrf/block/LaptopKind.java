package kompsos.atrf.block;

import kompsos.atrf.AtRf;
import kompsos.atrf.vm.MachineSpec;
import kompsos.atrf.vm.Part;
import net.minecraft.core.NonNullList;
import net.minecraft.util.Unit;
import net.minecraft.world.item.ItemStack;

import java.util.Locale;

/** The laptops that share one shape. */
public enum LaptopKind {
    TOSHIBAMBOO_425(MachineSpec.Model.TOSHIBAMBOO_425, Part.KINGSTONE_SLIM_16, Part.SEAGRAVEL_PEBBLE_40, Part.TOSHIBAMBOO_PA24),
    COMPICK_PRISMARIO(MachineSpec.Model.COMPICK_PRISMARIO, Part.MINECRON_SLIM_32, Part.WESTERN_DIGGITAL_BURROW_120, Part.COMPICK_CELL_60);

    public final MachineSpec.Model model;
    private final Part ram, disk, battery;

    LaptopKind(MachineSpec.Model model, Part ram, Part disk, Part battery) {
        this.model = model;
        this.ram = ram;
        this.disk = disk;
        this.battery = battery;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** What is inside a new one. */
    public NonNullList<ItemStack> factoryParts() {
        final NonNullList<ItemStack> parts = NonNullList.withSize(Slot.LAPTOP.size(), ItemStack.EMPTY);
        parts.set(Slot.LAPTOP_RAM1.index, AtRf.stack(ram));
        parts.set(Slot.LAPTOP_BATTERY.index, AtRf.stack(battery));
        final ItemStack system = AtRf.stack(disk);
        system.set(AtRf.WITH_SYSTEM, Unit.INSTANCE);
        parts.set(Slot.LAPTOP_DISK.index, system);
        return parts;
    }
}
