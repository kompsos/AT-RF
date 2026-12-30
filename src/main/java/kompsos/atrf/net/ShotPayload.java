package kompsos.atrf.net;

import kompsos.atrf.AtRf;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** A picture that a player took with a camera. */
public record ShotPayload(byte[] packed) implements CustomPacketPayload {
    /** Players can send less at once than the server can. */
    public static final int MOST = 32_000;
    public static final Type<ShotPayload> TYPE = new Type<>(AtRf.id("shot"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ShotPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.byteArray(ShotPayload.MOST), ShotPayload::packed, ShotPayload::new);

    @Override
    public Type<ShotPayload> type() {
        return TYPE;
    }
}
