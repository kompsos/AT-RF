package kompsos.atrf.block;

import kompsos.atrf.AtRf;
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
import java.util.function.Consumer;

/** A page of text from a printer. Using it in the air shows it large. */
public final class PageItem extends Item {
    /** Shows a page. Set on the client. */
    public static Consumer<String> onRead = text -> {};

    public PageItem(Properties properties) {
        super(properties);
    }

    public static ItemStack of(String text) {
        final ItemStack stack = new ItemStack(AtRf.PAGE_ITEM.get());
        stack.set(AtRf.PAGE, text);
        return stack;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        final ItemStack stack = player.getItemInHand(hand);
        if (!stack.has(AtRf.PAGE)) return InteractionResultHolder.pass(stack);
        if (level.isClientSide) onRead.accept(stack.get(AtRf.PAGE));
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        final String text = stack.get(AtRf.PAGE);
        if (text == null) return;
        text.lines().filter(line -> !line.isBlank()).limit(2)
                .forEach(line -> lines.add(Component.literal(line.strip().length() > 40 ? line.strip().substring(0, 40) : line.strip()).withStyle(ChatFormatting.GRAY)));
    }
}
