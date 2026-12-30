package kompsos.atrf.net;

import kompsos.atrf.AtRf;
import kompsos.atrf.radio.Picture;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.UUID;

/** The picture on a photo.. */
public record PhotoPayload(UUID photo, byte[] packed) implements CustomPacketPayload {
    public static final Type<PhotoPayload> TYPE = new Type<>(AtRf.id("photo"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PhotoPayload> CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, PhotoPayload::photo, ByteBufCodecs.byteArray(Picture.MOST_PACKED), PhotoPayload::packed, PhotoPayload::new);

    @Override
    public Type<PhotoPayload> type() {
        return TYPE;
    }
}
