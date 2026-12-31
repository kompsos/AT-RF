package kompsos.atrf.net;

import kompsos.atrf.AtRf;
import kompsos.atrf.block.Spot;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Something about a piece of radio equipment: what a player does with it, or what only players nearby get to know. */
public record GearPayload(BlockPos pos, CompoundTag tag) implements CustomPacketPayload {
    public static final Type<GearPayload> TYPE = new Type<>(AtRf.id("gear"));
    public static final StreamCodec<RegistryFriendlyByteBuf, GearPayload> CODEC = StreamCodec.composite(
            Spot.SPOT_STREAM_CODEC, GearPayload::pos, ByteBufCodecs.COMPOUND_TAG, GearPayload::tag, GearPayload::new);

    @Override
    public Type<GearPayload> type() {
        return TYPE;
    }
}
