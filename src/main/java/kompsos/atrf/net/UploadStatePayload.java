package kompsos.atrf.net;

import kompsos.atrf.AtRf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * How a file is getting on.
 *
 * @param allowed how many bytes of it the player may have sent by now
 * @param result empty while it goes on, "done", or why it stopped
 */
public record UploadStatePayload(int number, long allowed, String result) implements CustomPacketPayload {
    public static final Type<UploadStatePayload> TYPE = new Type<>(AtRf.id("upload_state"));
    public static final StreamCodec<RegistryFriendlyByteBuf, UploadStatePayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, UploadStatePayload::number, ByteBufCodecs.VAR_LONG, UploadStatePayload::allowed, ByteBufCodecs.stringUtf8(40), UploadStatePayload::result, UploadStatePayload::new);

    @Override
    public Type<UploadStatePayload> type() {
        return TYPE;
    }
}
