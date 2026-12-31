package kompsos.atrf.net;

import io.netty.buffer.ByteBuf;
import kompsos.atrf.AtRf;
import kompsos.atrf.block.Spot;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * A player pulls a plug.
 *
 * @param pos   the block that owns the cable
 * @param far   the plug on the other end of the cable, not the one in this block
 * @param whole both ends come out
 */
public record PlugPayload(BlockPos pos, int cable, boolean far, boolean whole) implements CustomPacketPayload {
    public static final Type<PlugPayload> TYPE = new Type<>(AtRf.id("plug"));
    public static final StreamCodec<ByteBuf, PlugPayload> CODEC = StreamCodec.composite(Spot.SPOT_STREAM_CODEC, PlugPayload::pos, ByteBufCodecs.VAR_INT, PlugPayload::cable,
            ByteBufCodecs.BOOL, PlugPayload::far, ByteBufCodecs.BOOL, PlugPayload::whole, PlugPayload::new);

    @Override
    public Type<PlugPayload> type() {
        return TYPE;
    }
}
