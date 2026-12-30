package kompsos.atrf.net;

import kompsos.atrf.block.ComputerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.function.Consumer;

public final class Net {
    private static final double EXTRA_REACH = 8;

    /** Set on the client, because a server has no speakers. */
    public static Consumer<SoundPayload> onSound = p -> {};

    private Net() {}

    public static void register(RegisterPayloadHandlersEvent event) {
        final PayloadRegistrar registrar = event.registrar("5");
        registrar.playToClient(ScreenPayload.TYPE, ScreenPayload.CODEC, (p, context) -> {
            if (context.player().level().getBlockEntity(p.pos()) instanceof ComputerBlockEntity desk) desk.screen.apply(p);
        });
        registrar.playToClient(PicturePayload.TYPE, PicturePayload.CODEC, (p, context) -> {
            if (context.player().level().getBlockEntity(p.pos()) instanceof ComputerBlockEntity desk) desk.screen.apply(p);
        });
        registrar.playToClient(SoundPayload.TYPE, SoundPayload.CODEC, (p, context) -> onSound.accept(p));
        registrar.playToServer(MousePayload.TYPE, MousePayload.CODEC, (p, context) -> withComputer(context, p.pos(), d -> {
            d.moveMouse(p);
            d.touched(context.player(), 2, 0);
        }));
        registrar.playToServer(KeysPayload.TYPE, KeysPayload.CODEC, (p, context) -> withComputer(context, p.pos(), d -> {
            d.typeOnKeyboard(p.keys());
            if (p.keys().length > 0) d.touched(context.player(), 1, p.keys()[0] & 0x7F);
        }));
        registrar.playToServer(PowerPayload.TYPE, PowerPayload.CODEC, (p, context) -> withComputer(context, p.pos(), ComputerBlockEntity::pressPower));
    }

    /** Players can only use what is near them. The other end of a cable may be a bit further away. */
    private static void withComputer(IPayloadContext context, BlockPos pos, Consumer<ComputerBlockEntity> action) {
        final Player player = context.player();
        if (player.level().isLoaded(pos) && player.canInteractWithBlock(pos, EXTRA_REACH) && !player.isSpectator()
                && player.level().getBlockEntity(pos) instanceof ComputerBlockEntity desk) action.accept(desk);
    }
}
