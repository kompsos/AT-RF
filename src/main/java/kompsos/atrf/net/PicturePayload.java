package kompsos.atrf.net;

import kompsos.atrf.AtRf;
import kompsos.atrf.block.Spot;
import kompsos.atrf.vm.Gpu;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * A part of the picture on a computer's screen that changed, and where the mouse pointer is.
 *
 * @param frame null when only the pointer moved
 */
public record PicturePayload(BlockPos pos, int pointer, Gpu.Frame frame) implements CustomPacketPayload {
    /** Larger than any picture of these cards, even one that can't be packed. */
    private static final int MAX = 900_000;
    public static final Type<PicturePayload> TYPE = new Type<>(AtRf.id("picture"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PicturePayload> CODEC = StreamCodec.of(PicturePayload::write, PicturePayload::read);

    private static void write(RegistryFriendlyByteBuf buf, PicturePayload p) {
        Spot.SPOT_STREAM_CODEC.encode(buf, p.pos);
        buf.writeInt(p.pointer);
        buf.writeBoolean(p.frame != null);
        if (p.frame == null) return;
        for (int n : new int[]{p.frame.width(), p.frame.height(), p.frame.x(), p.frame.y(), p.frame.w(), p.frame.h()}) buf.writeShort(n);
        buf.writeByteArray(p.frame.packed());
    }

    private static PicturePayload read(RegistryFriendlyByteBuf buf) {
        final BlockPos pos = Spot.SPOT_STREAM_CODEC.decode(buf);
        final int pointer = buf.readInt();
        if (!buf.readBoolean()) return new PicturePayload(pos, pointer, null);
        return new PicturePayload(pos, pointer, new Gpu.Frame(buf.readShort(), buf.readShort(), buf.readShort(), buf.readShort(), buf.readShort(), buf.readShort(), buf.readByteArray(MAX)));
    }

    @Override
    public Type<PicturePayload> type() {
        return TYPE;
    }
}
