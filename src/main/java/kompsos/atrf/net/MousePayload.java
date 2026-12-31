package kompsos.atrf.net;

import kompsos.atrf.AtRf;
import kompsos.atrf.block.Spot;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Where a player holds the mouse of a computer, and which buttons are down. */
public record MousePayload(BlockPos pos, int x, int y, int buttons, int wheel) implements CustomPacketPayload {
    public static final Type<MousePayload> TYPE = new Type<>(AtRf.id("mouse"));
    public static final StreamCodec<RegistryFriendlyByteBuf, MousePayload> CODEC = StreamCodec.composite(
            Spot.SPOT_STREAM_CODEC, MousePayload::pos, ByteBufCodecs.VAR_INT, MousePayload::x, ByteBufCodecs.VAR_INT, MousePayload::y,
            ByteBufCodecs.VAR_INT, MousePayload::buttons, ByteBufCodecs.VAR_INT, MousePayload::wheel, MousePayload::new);

    @Override
    public Type<MousePayload> type() {
        return TYPE;
    }
}
