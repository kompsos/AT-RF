package kompsos.atrf.block;

import kompsos.atrf.AtRf;
import kompsos.atrf.vm.MachineSpec;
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

    /** How full a battery is, from 0 to 100. */
    static int percent(ItemStack battery) {
        return (int) Math.ceilDiv(LaptopBlockEntity.charge(battery) * 100L, LaptopBlockEntity.capacity(battery));
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return part.kind == Part.Kind.BATTERY && percent(stack) < 100;
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        return Math.round(percent(stack) * 13 / 100F);
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return percent(stack) > 10 ? 0x7DE05A : 0xE0503A;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        final boolean own = part.kind == Part.Kind.POWER && MachineSpec.Model.values().stream().anyMatch(model -> model.preBuilt() && model.brand().equals(part.brand));
        lines.add(Component.translatable("tooltip.atrf.kind." + (part.fit == Part.Fit.LAPTOP ? "laptop." : "") + (part.kind == Part.Kind.CARD ? "card." + part.role.name() : part.kind.name()).toLowerCase(Locale.ROOT)
                + (part.fit == Part.Fit.SOCKET_5 ? ".socket_5" : own ? ".own" : part.fit == Part.Fit.SERVER ? ".server" : ""), part.brand).withStyle(ChatFormatting.GRAY));
        if (part.kind == Part.Kind.BOARD && MachineSpec.Model.of(part).preBuilt()) lines.add(Component.translatable("tooltip.atrf.kind.board.own", part.brand).withStyle(ChatFormatting.GRAY));
        if (part.kind == Part.Kind.BATTERY) lines.add(Component.translatable("tooltip.atrf.charge", percent(stack)).withStyle(ChatFormatting.DARK_GREEN));
        if (part.kind == Part.Kind.DISK) {
            final String state = stack.has(AtRf.WITH_SYSTEM) ? "system" : stack.has(AtRf.DISK) ? "used" : "blank";
            lines.add(Component.translatable("tooltip.atrf.disk." + state).withStyle(ChatFormatting.DARK_GREEN));
        }
    }
}
