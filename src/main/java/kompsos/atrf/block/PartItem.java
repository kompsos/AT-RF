package kompsos.atrf.block;

import kompsos.atrf.AtRf;
import kompsos.atrf.vm.MachineSpec;
import kompsos.atrf.vm.Part;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.Locale;

/** A part that goes inside a computer. */
public class PartItem extends Item {
    /** Opens the window for files on a disc or a USB drive. Set on the client. */
    public static java.util.function.Consumer<InteractionHand> onFiles = hand -> {};

    public final Part part;

    public PartItem(Part part, Properties properties) {
        super(properties);
        this.part = part;
    }

    /** The part a stack stands for, or null. */
    public static Part of(ItemStack stack) {
        return stack.getItem() instanceof PartItem item ? item.part : null;
    }

    /** The way computers and messages name it. */
    public String label() {
        return part.label();
    }

    /** How much faster it empties the battery of a laptop that is on, in percent, while it is in the USB socket. */
    public int drain() {
        return part.kind != Part.Kind.USB ? 0 : part.role == Part.Role.RADIO ? 50 : part.role == Part.Role.TV ? 100 : 0;
    }

    /** A line about that, when it does. */
    protected final void drains(List<Component> lines) {
        if (drain() > 0) lines.add(Component.translatable("tooltip.atrf.usb.drain", drain()).withStyle(ChatFormatting.DARK_GRAY));
    }

    /** How full a battery is, from 0 to 100. */
    static int percent(ItemStack battery) {
        return (int) Math.ceilDiv(LaptopBlockEntity.charge(battery) * 100L, LaptopBlockEntity.capacity(battery));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        final ItemStack stack = player.getItemInHand(hand);
        if (part.room() == 0) return InteractionResultHolder.pass(stack);
        if (level.isClientSide) onFiles.accept(hand);
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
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
        if (part.kind == Part.Kind.USB && part.role != Part.Role.NONE) {
            lines.add(Component.translatable("tooltip.atrf.kind.usb." + part.role.name().toLowerCase(Locale.ROOT)).withStyle(ChatFormatting.GRAY));
            lines.add(Component.translatable("tooltip.atrf.usb.small").withStyle(ChatFormatting.DARK_GRAY));
            drains(lines);
            return;
        }
        final boolean own = part.kind == Part.Kind.POWER && MachineSpec.Model.values().stream().anyMatch(model -> model.preBuilt() && model.brand().equals(part.brand));
        lines.add(Component.translatable("tooltip.atrf.kind." + (part.fit == Part.Fit.LAPTOP ? "laptop." : "") + (part.kind == Part.Kind.CARD ? "card." + part.role.name() : part.kind == Part.Kind.DISC && part.room() > 0 ? "cd" : part.kind.name()).toLowerCase(Locale.ROOT)
                + (part.fit == Part.Fit.SOCKET_5 ? ".socket_5" : own ? ".own" : part.fit == Part.Fit.SERVER ? ".server" : ""), part.brand).withStyle(ChatFormatting.GRAY));
        if (part.kind == Part.Kind.BOARD && MachineSpec.Model.of(part).preBuilt()) lines.add(Component.translatable("tooltip.atrf.kind.board.own", part.brand).withStyle(ChatFormatting.GRAY));
        if (part.kind == Part.Kind.BATTERY) lines.add(Component.translatable("tooltip.atrf.charge", percent(stack)).withStyle(ChatFormatting.DARK_GREEN));
        if (part.room() > 0) lines.add(Component.translatable("tooltip.atrf.medium." + (stack.has(AtRf.MEDIUM) ? "used" : "blank"), String.format(Locale.ROOT, part.room() < 2_000_000 ? "%.2f" : "%.0f", part.room() / (part.room() < 2_000_000 ? 1_024_000.0 : 1_048_576.0))).withStyle(ChatFormatting.DARK_GREEN));
        if (part.room() > 0) lines.add(Component.translatable("tooltip.atrf.medium.open").withStyle(ChatFormatting.DARK_GRAY));
        if (part.kind == Part.Kind.DISK) {
            final String state = stack.has(AtRf.WITH_SYSTEM) ? "system" : stack.has(AtRf.DISK) ? "used" : "blank";
            lines.add(Component.translatable("tooltip.atrf.disk." + state).withStyle(ChatFormatting.DARK_GREEN));
        }
    }
}
