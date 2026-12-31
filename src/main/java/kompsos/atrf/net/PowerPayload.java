package kompsos.atrf.net;

import kompsos.atrf.AtRf;
import kompsos.atrf.block.Spot;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** A player pressed the power button on the screen view. */
public record PowerPayload(BlockPos pos) implements CustomPacketPayload {
    public static final Type<PowerPayload> TYPE = new Type<>(AtRf.id("power"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PowerPayload> CODEC = StreamCodec.composite(
            Spot.SPOT_STREAM_CODEC, PowerPayload::pos, PowerPayload::new);

    @Override
    public Type<PowerPayload> type() {
        return TYPE;
    }
}
