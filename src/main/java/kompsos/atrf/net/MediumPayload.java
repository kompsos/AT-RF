package kompsos.atrf.net;

import kompsos.atrf.AtRf;
import kompsos.atrf.vm.Medium;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.List;

/** What is on the disc in a player's hand: only the names and sizes, never what is in the files. */
public record MediumPayload(long room, long used, long largest, boolean allowed, List<Medium.Entry> files) implements CustomPacketPayload {
    public static final int MOST = 400;
    private static final StreamCodec<RegistryFriendlyByteBuf, Medium.Entry> FILE = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(Medium.LONGEST_NAME), Medium.Entry::name, ByteBufCodecs.BOOL, Medium.Entry::folder, ByteBufCodecs.VAR_LONG, Medium.Entry::size, Medium.Entry::new);
    public static final Type<MediumPayload> TYPE = new Type<>(AtRf.id("medium"));
    public static final StreamCodec<RegistryFriendlyByteBuf, MediumPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_LONG, MediumPayload::room, ByteBufCodecs.VAR_LONG, MediumPayload::used, ByteBufCodecs.VAR_LONG, MediumPayload::largest,
            ByteBufCodecs.BOOL, MediumPayload::allowed, FILE.apply(ByteBufCodecs.list(MOST)), MediumPayload::files, MediumPayload::new);

    @Override
    public Type<MediumPayload> type() {
        return TYPE;
    }
}
