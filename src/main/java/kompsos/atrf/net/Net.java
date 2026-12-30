package kompsos.atrf.net;

import kompsos.atrf.block.DeskBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.function.Consumer;

public final class Net {
    private static final double EXTRA_REACH = 8;

    private Net() {}

    public static void register(RegisterPayloadHandlersEvent event) {
        final PayloadRegistrar registrar = event.registrar("2");
        registrar.playToClient(ScreenPayload.TYPE, ScreenPayload.CODEC, (p, context) -> {
            if (context.player().level().getBlockEntity(p.pos()) instanceof DeskBlockEntity desk) desk.screen.apply(p);
        });
        registrar.playToServer(KeysPayload.TYPE, KeysPayload.CODEC, (p, context) -> withDesk(context, p.pos(), d -> d.typeOnKeyboard(p.keys())));
        registrar.playToServer(PowerPayload.TYPE, PowerPayload.CODEC, (p, context) -> withDesk(context, p.pos(), DeskBlockEntity::pressPower));
    }

    /** Players can only use what is near them. The other end of a cable may be a bit further away. */
    private static void withDesk(IPayloadContext context, BlockPos pos, Consumer<DeskBlockEntity> action) {
        final Player player = context.player();
        if (player.level().isLoaded(pos) && player.canInteractWithBlock(pos, EXTRA_REACH) && !player.isSpectator()
                && player.level().getBlockEntity(pos) instanceof DeskBlockEntity desk) action.accept(desk);
    }
}
