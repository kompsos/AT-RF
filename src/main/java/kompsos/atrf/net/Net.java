package kompsos.atrf.net;

import kompsos.atrf.block.Spot;
import kompsos.atrf.block.CableItem;
import kompsos.atrf.block.CamcorderItem;
import kompsos.atrf.block.CameraItem;
import kompsos.atrf.block.ComputerBlockEntity;
import kompsos.atrf.block.GearBlockEntity;
import kompsos.atrf.block.HeldLaptop;
import kompsos.atrf.block.Microphones;
import kompsos.atrf.block.Photos;
import kompsos.atrf.block.Uploads;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.function.Consumer;

public final class Net {
    private static final double EXTRA_REACH = 8;

    /** Set on the client, because a server has no speakers. */
    public static Consumer<SoundPayload> onSound = p -> {};

    public static Consumer<PhotoPayload> onPhoto = p -> {};

    public static Consumer<HearPayload> onHear = p -> {};

    public static Consumer<MediumPayload> onMedium = p -> {};

    public static Consumer<UploadStatePayload> onUpload = p -> {};

    private Net() {}

    public static void register(RegisterPayloadHandlersEvent event) {
        final PayloadRegistrar registrar = event.registrar("13");
        registrar.playToClient(ScreenPayload.TYPE, ScreenPayload.CODEC, (p, context) -> {
            final ComputerBlockEntity computer = HeldLaptop.find(context.player().level(), p.pos());
            if (computer != null) computer.screen.apply(p);
        });
        registrar.playToClient(PicturePayload.TYPE, PicturePayload.CODEC, (p, context) -> {
            final ComputerBlockEntity computer = HeldLaptop.find(context.player().level(), p.pos());
            if (computer != null) computer.screen.apply(p);
        });
        registrar.playToClient(SoundPayload.TYPE, SoundPayload.CODEC, (p, context) -> onSound.accept(p));
        registrar.playToClient(PhotoPayload.TYPE, PhotoPayload.CODEC, (p, context) -> onPhoto.accept(p));
        registrar.playBidirectional(GearPayload.TYPE, GearPayload.CODEC, (p, context) -> {
            final Player player = context.player();
            if (!player.level().isLoaded(p.pos()) || !(Spot.at(player.level(), p.pos()) instanceof GearBlockEntity gear)) return;
            if (context.flow().isClientbound()) gear.hear(p.tag());
            else if (player.canInteractWithBlock(p.pos(), EXTRA_REACH) && !player.isSpectator()) gear.act(player, p.tag());
        });
        registrar.playToClient(HearPayload.TYPE, HearPayload.CODEC, (p, context) -> onHear.accept(p));
        registrar.playToServer(HeardPayload.TYPE, HeardPayload.CODEC, (p, context) -> Microphones.take((ServerPlayer) context.player(), p));
        // Files only ever go from a player to the server. Nothing in this mod asks a player's game for a file or sends one back.
        registrar.playToClient(MediumPayload.TYPE, MediumPayload.CODEC, (p, context) -> onMedium.accept(p));
        registrar.playToClient(UploadStatePayload.TYPE, UploadStatePayload.CODEC, (p, context) -> onUpload.accept(p));
        registrar.playToServer(UploadPayload.TYPE, UploadPayload.CODEC, (p, context) -> Uploads.take((ServerPlayer) context.player(), p));
        registrar.playToServer(ShotPayload.TYPE, ShotPayload.CODEC, (p, context) -> CameraItem.shot((ServerPlayer) context.player(), p.packed()));
        registrar.playToServer(VideoPayload.TYPE, VideoPayload.CODEC, (p, context) -> CamcorderItem.shot((ServerPlayer) context.player(), p.packed()));
        registrar.playToServer(PhotoRequestPayload.TYPE, PhotoRequestPayload.CODEC, (p, context) -> {
            final byte[] packed = Photos.read(((ServerPlayer) context.player()).server, p.photo());
            context.reply(new PhotoPayload(p.photo(), packed == null ? new byte[0] : packed));
        });
        registrar.playToServer(PlugPayload.TYPE, PlugPayload.CODEC, (p, context) -> CableItem.pull((ServerPlayer) context.player(), p));
        registrar.playToServer(MousePayload.TYPE, MousePayload.CODEC, (p, context) -> withComputer(context, p.pos(), d -> {
            d.moveMouse(p);
            d.touched(context.player(), 2, 0);
        }));
        registrar.playToServer(KeysPayload.TYPE, KeysPayload.CODEC, (p, context) -> withComputer(context, p.pos(), d -> {
            d.typeOnKeyboard(p.keys());
            if (p.keys().length > 0) d.touched(context.player(), 1, p.keys()[0] & 0x7F);
        }));
        registrar.playToClient(HeldPayload.TYPE, HeldPayload.CODEC, (p, context) -> HeldLaptop.hear(context.player().level(), p));
        registrar.playBidirectional(HeldActPayload.TYPE, HeldActPayload.CODEC, (p, context) -> HeldLaptop.act(context.player(), p));
        registrar.playToServer(PowerPayload.TYPE, PowerPayload.CODEC, (p, context) -> withComputer(context, p.pos(), ComputerBlockEntity::pressPower));
    }

    /** Players can only use what is near them. The other end of a cable may be a bit further away. */
    private static void withComputer(IPayloadContext context, BlockPos pos, Consumer<ComputerBlockEntity> action) {
        final Player player = context.player();
        final ComputerBlockEntity computer = HeldLaptop.find(player.level(), pos);
        if (computer == null || player.isSpectator()) return;
        if (computer instanceof HeldLaptop held ? held.carrier() == player && held.open() : player.canInteractWithBlock(pos, EXTRA_REACH)) action.accept(computer);
    }
}
