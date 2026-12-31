package kompsos.atrf.net;

import kompsos.atrf.AtRf;
import kompsos.atrf.block.Spot;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.ItemStack;

/** How a laptop in someone's hands is now. */
public record HeldPayload(BlockPos pos, ItemStack stack, boolean open, boolean on, int percent, boolean gone) implements CustomPacketPayload {
    public static final Type<HeldPayload> TYPE = new Type<>(AtRf.id("held"));
    public static final StreamCodec<RegistryFriendlyByteBuf, HeldPayload> CODEC = StreamCodec.composite(
            Spot.SPOT_STREAM_CODEC, HeldPayload::pos, ItemStack.STREAM_CODEC, HeldPayload::stack, ByteBufCodecs.BOOL, HeldPayload::open,
            ByteBufCodecs.BOOL, HeldPayload::on, ByteBufCodecs.VAR_INT, HeldPayload::percent, ByteBufCodecs.BOOL, HeldPayload::gone, HeldPayload::new);

    @Override
    public Type<HeldPayload> type() {
        return TYPE;
    }
}
