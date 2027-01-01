package kompsos.atrf.block;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import kompsos.atrf.AtRf;
import net.minecraft.ChatFormatting;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;
import java.util.UUID;

/** A video cassette. */
public final class TapeItem extends Item {
    /**
     * What is on it.
     *
     * @param file the name of its file, see {@link Tapes}
     * @param seconds how much is recorded
     * @param at how far it is wound, in ticks
     */
    public record Recording(UUID file, int seconds, int at) {
        public static final Codec<Recording> CODEC = RecordCodecBuilder.create(i -> i.group(UUIDUtil.CODEC.fieldOf("file").forGetter(Recording::file),
                ExtraCodecs.NON_NEGATIVE_INT.fieldOf("seconds").forGetter(Recording::seconds), ExtraCodecs.NON_NEGATIVE_INT.fieldOf("at").forGetter(Recording::at)).apply(i, Recording::new));
        public static final StreamCodec<ByteBuf, Recording> STREAM_CODEC = StreamCodec.composite(UUIDUtil.STREAM_CODEC, Recording::file, ByteBufCodecs.VAR_INT, Recording::seconds, ByteBufCodecs.VAR_INT, Recording::at, Recording::new);
    }

    public TapeItem(Properties properties) {
        super(properties);
    }

    /** Minutes and seconds. */
    public static String time(int seconds) {
        return "%d:%02d".formatted(seconds / 60, seconds % 60);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        final Recording recording = stack.get(AtRf.TAPE);
        final int seconds = recording == null ? 0 : recording.seconds;
        lines.add((seconds == 0 ? Component.translatable("tooltip.atrf.tape.blank", time(Tapes.SECONDS)) : Component.translatable("tooltip.atrf.tape.recorded", time(seconds), time(Tapes.SECONDS), time(recording.at / 20)))
                .withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("tooltip.atrf.tape").withStyle(ChatFormatting.DARK_GRAY));
    }
}
