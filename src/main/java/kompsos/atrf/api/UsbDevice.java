package kompsos.atrf.api;

import kompsos.atrf.block.PartItem;
import kompsos.atrf.vm.Part;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * Something of another mod that goes in the USB socket of a computer, also of a laptop in someone's hands. A
 * {@link ComputerAddon} finds it with {@link ComputerAddon.Computer#usb()} and does the work. Its model has the metal plug at
 * the south, as that of a USB drive.
 */
public class UsbDevice extends PartItem {
    private final String label;
    private final int drain;

    /**
     * @param label how computers name it
     * @param drain how much faster it empties the battery of a laptop that is on, in percent. 100 is twice as fast
     */
    public UsbDevice(Properties properties, String label, int drain) {
        super(Part.USB_DEVICE, properties.stacksTo(1));
        this.label = label;
        this.drain = drain;
    }

    @Override
    public final String label() {
        return label;
    }

    @Override
    public final int drain() {
        return drain;
    }

    /** Shows the text "item.MOD.NAME.tooltip". */
    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable(getDescriptionId() + ".tooltip").withStyle(ChatFormatting.GRAY));
        drains(lines);
    }
}
