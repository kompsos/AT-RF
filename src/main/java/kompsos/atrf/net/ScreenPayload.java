package kompsos.atrf.net;

import kompsos.atrf.AtRf;
import kompsos.atrf.block.Spot;
import kompsos.atrf.vm.Terminal;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Rows of a computer's screen that changed, sent to players near it. */
public record ScreenPayload(BlockPos pos, int rows, int cursor, boolean appCursorKeys, boolean diskBusy, char[] chars, byte[] attrs)
        implements CustomPacketPayload {
    public static final Type<ScreenPayload> TYPE = new Type<>(AtRf.id("screen"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ScreenPayload> CODEC = StreamCodec.of(ScreenPayload::write, ScreenPayload::read);

    public static ScreenPayload of(BlockPos pos, Terminal.Update u, boolean diskBusy) {
        return new ScreenPayload(pos, u.rows(), u.cursor(), u.appCursorKeys(), diskBusy, u.chars(), u.attrs());
    }

    private static void write(RegistryFriendlyByteBuf buf, ScreenPayload p) {
        Spot.SPOT_STREAM_CODEC.encode(buf, p.pos);
        buf.writeInt(p.rows);
        buf.writeShort(p.cursor);
        buf.writeBoolean(p.appCursorKeys);
        buf.writeBoolean(p.diskBusy);
        for (char c : p.chars) buf.writeChar(c);
        buf.writeBytes(p.attrs);
    }

    private static ScreenPayload read(RegistryFriendlyByteBuf buf) {
        final BlockPos pos = Spot.SPOT_STREAM_CODEC.decode(buf);
        final int rows = buf.readInt() & (1 << Terminal.ROWS) - 1;
        final int cursor = buf.readShort();
        final boolean app = buf.readBoolean(), disk = buf.readBoolean();
        final char[] chars = new char[Integer.bitCount(rows) * Terminal.COLS];
        for (int i = 0; i < chars.length; i++) chars[i] = buf.readChar();
        final byte[] attrs = new byte[chars.length];
        buf.readBytes(attrs);
        return new ScreenPayload(pos, rows, cursor, app, disk, chars, attrs);
    }

    @Override
    public Type<ScreenPayload> type() {
        return TYPE;
    }
}
