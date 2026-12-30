package kompsos.atrf.net;

import kompsos.atrf.AtRf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * A sound of the game that a microphone picks up. Only clients have the sound files, so one of them works out how it sounds.
 *
 * @param key   what a later one with an empty sound stops. Zero can't be stopped alone, and an empty sound with zero stops everything
 * @param sound the name of a sound event
 * @param skip  how many ticks of it are over already
 */
public record HearPayload(int microphone, long key, String sound, float gain, float pitch, int skip) implements CustomPacketPayload {
    public static final Type<HearPayload> TYPE = new Type<>(AtRf.id("hear"));
    public static final StreamCodec<RegistryFriendlyByteBuf, HearPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, HearPayload::microphone, ByteBufCodecs.VAR_LONG, HearPayload::key, ByteBufCodecs.stringUtf8(256), HearPayload::sound,
            ByteBufCodecs.FLOAT, HearPayload::gain, ByteBufCodecs.FLOAT, HearPayload::pitch, ByteBufCodecs.VAR_INT, HearPayload::skip, HearPayload::new);

    @Override
    public Type<HearPayload> type() {
        return TYPE;
    }
}
