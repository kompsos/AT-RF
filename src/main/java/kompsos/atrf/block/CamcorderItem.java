package kompsos.atrf.block;

import kompsos.atrf.AtRf;
import kompsos.atrf.radio.Air;
import kompsos.atrf.radio.Frame;
import kompsos.atrf.radio.Tv;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Unit;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** A camcorder with a small transmitter of its own. It sends what the player who holds it sees on a television channel. */
public final class CamcorderItem extends Item {
    public static final int FIRST = 3, LAST = 13;
    /** A picture that is older than this many ticks isn't sent any more. */
    private static final int KEEP = 40;

    private record Shot(Frame frame, long when) {}

    private static final Map<ServerPlayer, Shot> SHOTS = new WeakHashMap<>();

    public CamcorderItem(Properties properties) {
        super(properties);
    }

    public static int channel(ItemStack stack) {
        return Math.clamp(stack.getOrDefault(AtRf.CHANNEL, FIRST), FIRST, LAST);
    }

    /** The camcorder that a player holds and that sends, or an empty stack. */
    public static ItemStack live(Player player) {
        for (InteractionHand hand : InteractionHand.values()) {
            final ItemStack stack = player.getItemInHand(hand);
            if (stack.is(AtRf.CAMCORDER.get()) && stack.has(AtRf.LIVE)) return stack;
        }
        return ItemStack.EMPTY;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        final ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) return InteractionResultHolder.consume(stack);
        if (player.isSecondaryUseActive()) stack.set(AtRf.CHANNEL, Tv.next(channel(stack), 1, FIRST, LAST));
        else if (stack.has(AtRf.LIVE)) stack.remove(AtRf.LIVE);
        else stack.set(AtRf.LIVE, Unit.INSTANCE);
        level.playSound(null, player, SoundEvents.LEVER_CLICK, SoundSource.PLAYERS, 0.3F, stack.has(AtRf.LIVE) ? 1.8F : 1.5F);
        player.displayClientMessage(Component.translatable("message.atrf.camcorder." + (stack.has(AtRf.LIVE) ? "live" : "off"), channel(stack)), true);
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public boolean shouldCauseReequipAnimation(ItemStack before, ItemStack now, boolean other) {
        return other || !now.is(before.getItem());
    }

    /** A picture has arrived from the player who holds it. */
    public static void shot(ServerPlayer player, byte[] packed) {
        if (live(player).isEmpty()) return;
        final Shot last = SHOTS.get(player);
        if (last != null && last.when == player.level().getGameTime()) return; // One in a tick is plenty, and unpacking is work.
        final Frame frame = Frame.unpack(packed);
        if (frame != null) SHOTS.put(player, new Shot(frame, player.level().getGameTime()));
    }

    public static void onTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !SHOTS.containsKey(player)) return;
        final Shot shot = SHOTS.get(player);
        final long now = player.level().getGameTime();
        final ItemStack stack = live(player);
        if (stack.isEmpty() || Math.abs(now - shot.when) > KEEP) {
            SHOTS.remove(player);
            return;
        }
        final Air.Antenna antenna = new Air.Antenna(player.level(), player.getX(), player.getEyeY(), player.getZ(), 0, Double.NaN);
        Air.WORLD.send(now, new Air.Emission(antenna, Tv.khz(channel(stack)), Air.Mode.TV, 0, null, shot.frame));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("tooltip.atrf.camcorder", channel(stack)).withStyle(ChatFormatting.GRAY));
    }
}
