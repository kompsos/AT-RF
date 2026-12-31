package kompsos.atrf.client;

import kompsos.atrf.block.Placing;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;

/** Shows where a piece of gear will stand when it goes exactly where the player points. */
final class PlaceHints {
    private static final Minecraft GAME = Minecraft.getInstance();
    private static Placing.Plan plan;
    private static long at;

    private PlaceHints() {}

    static void draw(RenderHighlightEvent.Block event) {
        final InteractionHand hand = GAME.player.getMainHandItem().getItem() instanceof Placing.Item ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        final ItemStack stack = GAME.player.getItemInHand(hand);
        if (!(stack.getItem() instanceof Placing.Item item)) return;
        final long now = GAME.level.getGameTime();
        if (now != at) plan = Placing.plan(item, new BlockPlaceContext(GAME.player, hand, stack, event.getTarget()));
        at = now;
        if (plan == null || plan.room() == null) return;
        final BlockPos pos = plan.pos();
        final Vec3 offset = Vec3.atLowerCornerOf(pos).subtract(event.getCamera().getPosition());
        LevelRenderer.renderVoxelShape(event.getPoseStack(), event.getMultiBufferSource().getBuffer(RenderType.lines()), plan.room(), offset.x, offset.y, offset.z, 0.75F, 0.95F, 1, 0.7F, true);
    }
}
