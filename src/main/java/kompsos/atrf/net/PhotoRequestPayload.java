package kompsos.atrf.net;

import kompsos.atrf.AtRf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.UUID;

/** Asks for the picture on a photo. */
public record PhotoRequestPayload(UUID photo) implements CustomPacketPayload {
    public static final Type<PhotoRequestPayload> TYPE = new Type<>(AtRf.id("photo_request"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PhotoRequestPayload> CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, PhotoRequestPayload::photo, PhotoRequestPayload::new);

    @Override
    public Type<PhotoRequestPayload> type() {
        return TYPE;
    }
}
