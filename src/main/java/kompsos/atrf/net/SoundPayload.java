package kompsos.atrf.net;

import kompsos.atrf.AtRf;
import kompsos.atrf.block.Spot;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** What the sound card of a computer plays during one tick, packed by {@link kompsos.atrf.vm.SoundCard}. */
public record SoundPayload(BlockPos pos, byte[] packed) implements CustomPacketPayload {
    public static final Type<SoundPayload> TYPE = new Type<>(AtRf.id("sound"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SoundPayload> CODEC = StreamCodec.composite(
            Spot.SPOT_STREAM_CODEC, SoundPayload::pos, ByteBufCodecs.byteArray(4096), SoundPayload::packed, SoundPayload::new);

    @Override
    public Type<SoundPayload> type() {
        return TYPE;
    }
}
