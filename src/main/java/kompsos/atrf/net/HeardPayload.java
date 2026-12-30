package kompsos.atrf.net;

import kompsos.atrf.AtRf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** One tick of the game sounds at a microphone, made from what {@link HearPayload} named. It never has anything from a real microphone. */
public record HeardPayload(int microphone, byte[] packed) implements CustomPacketPayload {
    public static final Type<HeardPayload> TYPE = new Type<>(AtRf.id("heard"));
    public static final StreamCodec<RegistryFriendlyByteBuf, HeardPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, HeardPayload::microphone, ByteBufCodecs.byteArray(1024), HeardPayload::packed, HeardPayload::new);

    @Override
    public Type<HeardPayload> type() {
        return TYPE;
    }
}
