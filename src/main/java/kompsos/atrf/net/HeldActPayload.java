package kompsos.atrf.net;

import kompsos.atrf.AtRf;
import kompsos.atrf.block.Spot;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Something that a player does with a laptop in the hands. See {@link kompsos.atrf.block.HeldLaptop#act}. */
public record HeldActPayload(BlockPos pos, int id, int param) implements CustomPacketPayload {
    public static final Type<HeldActPayload> TYPE = new Type<>(AtRf.id("held_act"));
    public static final StreamCodec<RegistryFriendlyByteBuf, HeldActPayload> CODEC = StreamCodec.composite(
            Spot.SPOT_STREAM_CODEC, HeldActPayload::pos, ByteBufCodecs.VAR_INT, HeldActPayload::id, ByteBufCodecs.VAR_INT, HeldActPayload::param, HeldActPayload::new);

    @Override
    public Type<HeldActPayload> type() {
        return TYPE;
    }
}
