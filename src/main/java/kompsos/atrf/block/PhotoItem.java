package kompsos.atrf.block;

import kompsos.atrf.AtRf;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.UUID;
import java.util.function.Consumer;

/** A printed photo. Using it in the air shows it large. It also goes into item frames. */
public final class PhotoItem extends Item {
    /** Shows a photo. Set on the client. */
    public static Consumer<UUID> onLook = photo -> {};

    public PhotoItem(Properties properties) {
        super(properties);
    }

    public static ItemStack of(UUID photo) {
        final ItemStack stack = new ItemStack(AtRf.PHOTO_ITEM.get());
        stack.set(AtRf.PHOTO, photo);
        return stack;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        final ItemStack stack = player.getItemInHand(hand);
        if (!stack.has(AtRf.PHOTO)) return InteractionResultHolder.pass(stack);
        if (level.isClientSide) onLook.accept(stack.get(AtRf.PHOTO));
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }
}
