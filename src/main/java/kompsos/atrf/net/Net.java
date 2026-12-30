package kompsos.atrf.net;

import kompsos.atrf.block.ComputerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.function.Consumer;

public final class Net {
    private static final double EXTRA_REACH = 4;

    private Net() {}

    public static void register(RegisterPayloadHandlersEvent event) {
        final PayloadRegistrar registrar = event.registrar("1");
        registrar.playToClient(ScreenPayload.TYPE, ScreenPayload.CODEC, (p, context) -> {
            if (context.player().level().getBlockEntity(p.pos()) instanceof ComputerBlockEntity computer) computer.screen.apply(p);
        });
        registrar.playToServer(KeysPayload.TYPE, KeysPayload.CODEC, (p, context) -> withComputer(context, p.pos(), c -> c.type(p.keys())));
        registrar.playToServer(PowerPayload.TYPE, PowerPayload.CODEC, (p, context) -> withComputer(context, p.pos(), ComputerBlockEntity::pressPower));
    }

    /** Players can only use computers they can reach. */
    private static void withComputer(IPayloadContext context, BlockPos pos, Consumer<ComputerBlockEntity> action) {
        final Player player = context.player();
        if (player.level().isLoaded(pos) && player.canInteractWithBlock(pos, EXTRA_REACH) && !player.isSpectator()
                && player.level().getBlockEntity(pos) instanceof ComputerBlockEntity computer) action.accept(computer);
    }
}
