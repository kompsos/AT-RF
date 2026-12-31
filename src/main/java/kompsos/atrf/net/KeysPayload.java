package kompsos.atrf.net;

import kompsos.atrf.AtRf;
import kompsos.atrf.block.Spot;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** What a player typed on a computer's keyboard. */
public record KeysPayload(BlockPos pos, byte[] keys) implements CustomPacketPayload {
    public static final int MAX = 4096;
    public static final Type<KeysPayload> TYPE = new Type<>(AtRf.id("keys"));
    public static final StreamCodec<RegistryFriendlyByteBuf, KeysPayload> CODEC = StreamCodec.composite(
            Spot.SPOT_STREAM_CODEC, KeysPayload::pos, ByteBufCodecs.byteArray(MAX), KeysPayload::keys, KeysPayload::new);

    @Override
    public Type<KeysPayload> type() {
        return TYPE;
    }
}
