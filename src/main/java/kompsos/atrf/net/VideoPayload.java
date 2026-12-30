package kompsos.atrf.net;

import kompsos.atrf.AtRf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** One picture of what a player films with a camcorder. */
public record VideoPayload(byte[] packed) implements CustomPacketPayload {
    public static final Type<VideoPayload> TYPE = new Type<>(AtRf.id("video"));
    public static final StreamCodec<RegistryFriendlyByteBuf, VideoPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.byteArray(ShotPayload.MOST), VideoPayload::packed, VideoPayload::new);

    @Override
    public Type<VideoPayload> type() {
        return TYPE;
    }
}
