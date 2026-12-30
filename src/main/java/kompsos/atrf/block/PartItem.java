package kompsos.atrf.block;

import kompsos.atrf.AtRf;
import kompsos.atrf.vm.Part;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;
import java.util.Locale;

/** A part that goes inside a computer. */
public final class PartItem extends Item {
    public final Part part;

    public PartItem(Part part, Properties properties) {
        super(properties);
        this.part = part;
    }

    /** The part a stack stands for, or null. */
    public static Part of(ItemStack stack) {
        return stack.getItem() instanceof PartItem item ? item.part : null;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("tooltip.atrf.kind." + part.kind.name().toLowerCase(Locale.ROOT)).withStyle(ChatFormatting.GRAY));
        if (part.kind == Part.Kind.DISK) {
            final String state = stack.has(AtRf.WITH_SYSTEM) ? "system" : stack.has(AtRf.DISK) ? "used" : "blank";
            lines.add(Component.translatable("tooltip.atrf.disk." + state).withStyle(ChatFormatting.DARK_GREEN));
        }
    }
}
