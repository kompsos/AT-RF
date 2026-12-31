package kompsos.atrf.block;

import kompsos.atrf.radio.Picture;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

/** An instant camera. It takes a photo of what the player sees and prints it on paper. */
public final class CameraItem extends Item {
    private static final int WAIT = 20;
    /** Takes the picture. Set on the client. */
    public static Runnable onShot = () -> {};

    public CameraItem(Properties properties) {
        super(properties);
    }

    private static ItemStack paper(Player player) {
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            final ItemStack stack = player.getInventory().getItem(i);
            if (stack.is(Items.PAPER) && stack.getComponentsPatch().isEmpty()) return stack;
        }
        return ItemStack.EMPTY;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        final ItemStack stack = player.getItemInHand(hand);
        if (!player.hasInfiniteMaterials() && paper(player).isEmpty()) {
            if (!level.isClientSide) player.displayClientMessage(Component.translatable("message.atrf.camera.paper"), true);
            return InteractionResultHolder.fail(stack);
        }
        if (level.isClientSide) onShot.run();
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    /** The picture has arrived from the player who took it. */
    public static void shot(ServerPlayer player, byte[] packed) {
        final Item camera = kompsos.atrf.AtRf.CAMERA.get();
        if (!player.getMainHandItem().is(camera) && !player.getOffhandItem().is(camera) || player.getCooldowns().isOnCooldown(camera)) return;
        final Picture picture = Picture.unpack(packed);
        if (picture == null) {
            player.getCooldowns().addCooldown(camera, WAIT); // Whoever sends nonsense waits too.
            return;
        }
        if (!player.hasInfiniteMaterials()) {
            final ItemStack paper = paper(player);
            if (paper.isEmpty()) return;
            paper.shrink(1);
        }
        player.getCooldowns().addCooldown(camera, WAIT);
        player.level().playSound(null, player, SoundEvents.PISTON_CONTRACT, SoundSource.PLAYERS, 0.25F, 1.8F);
        final ItemStack photo = PhotoItem.of(Photos.save(player.server, picture));
        if (!player.addItem(photo)) player.drop(photo, false);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("tooltip.atrf.camera").withStyle(ChatFormatting.GRAY));
    }
}
