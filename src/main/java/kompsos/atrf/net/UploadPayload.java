package kompsos.atrf.net;

import kompsos.atrf.AtRf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * What a player does in the window for files on a disc.
 *
 * @param offhand which hand holds the disc
 * @param number counts the files of this player, so that late answers aren't taken for another file
 * @param name of the file, for START and DELETE
 * @param size of the file, for START
 * @param data the next bytes, for DATA
 */
public record UploadPayload(int action, boolean offhand, int number, String name, long size, byte[] data) implements CustomPacketPayload {
    public static final int LOOK = 0, START = 1, DATA = 2, STOP = 3, DELETE = 4;
    /** Bytes in one message. */
    public static final int MOST = 30_000;
    private static final int LONGEST_NAME = 255;

    public static final Type<UploadPayload> TYPE = new Type<>(AtRf.id("upload"));
    public static final StreamCodec<RegistryFriendlyByteBuf, UploadPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, UploadPayload::action, ByteBufCodecs.BOOL, UploadPayload::offhand, ByteBufCodecs.VAR_INT, UploadPayload::number,
            ByteBufCodecs.stringUtf8(LONGEST_NAME), UploadPayload::name, ByteBufCodecs.VAR_LONG, UploadPayload::size, ByteBufCodecs.byteArray(MOST), UploadPayload::data, UploadPayload::new);

    public UploadPayload(int action, boolean offhand, int number) {
        this(action, offhand, number, "", 0, new byte[0]);
    }

    @Override
    public Type<UploadPayload> type() {
        return TYPE;
    }
}
