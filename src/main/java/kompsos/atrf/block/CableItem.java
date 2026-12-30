package kompsos.atrf.block;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import kompsos.atrf.AtRf;
import kompsos.atrf.vm.MachineSpec;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.Locale;

/** Joins a computer to something else. The player clicks one end, then the other, in any order. */
public final class CableItem extends Item {
    public enum Kind {
        SERIAL(16), DISPLAY(8), PERIPHERAL(8);

        final int length;

        Kind(int length) {
            this.length = length;
        }

        boolean fits(Piece piece) {
            return switch (this) {
                case SERIAL -> piece == null || piece == Piece.CASE;
                case DISPLAY -> piece == Piece.MONITOR || piece == Piece.CASE;
                case PERIPHERAL -> piece != null && piece != Piece.MONITOR;
            };
        }

        String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** One end of a cable. The piece is its number, or -1 for a serial port. */
    public record End(GlobalPos at, int piece) {
        public static final Codec<End> CODEC = RecordCodecBuilder.create(i -> i.group(
                GlobalPos.CODEC.fieldOf("at").forGetter(End::at), Codec.intRange(-1, 3).fieldOf("piece").forGetter(End::piece)).apply(i, End::new));
        public static final StreamCodec<RegistryFriendlyByteBuf, End> STREAM_CODEC = StreamCodec.composite(
                GlobalPos.STREAM_CODEC.cast(), End::at, ByteBufCodecs.VAR_INT, End::piece, End::new);

        Piece desk() {
            return piece < 0 ? null : Piece.values()[piece];
        }
    }

    public final Kind kind;

    public CableItem(Kind kind, Properties properties) {
        super(properties);
        this.kind = kind;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        final Level level = context.getLevel();
        final BlockPos pos = context.getClickedPos();
        final Player player = context.getPlayer();
        final Piece piece;
        if (level.getBlockEntity(pos) instanceof LaptopBlockEntity laptop) {
            if (laptop.getBlockState().getValue(LaptopBlock.FLIPPED)) return say(player, "upside_down");
            piece = Piece.CASE;
        } else if (level.getBlockEntity(pos) instanceof DeskBlockEntity desk) piece = Piece.at(desk, DeskBlock.toModel(desk.getBlockState(), pos, context.getClickLocation()));
        else if (level.getBlockEntity(pos) instanceof SerialPortBlockEntity) piece = null;
        else return InteractionResult.PASS;
        if (level.isClientSide || player == null) return InteractionResult.SUCCESS;
        if (!kind.fits(piece)) return say(player, "wrong." + kind.key());

        final ItemStack stack = context.getItemInHand();
        final End here = new End(GlobalPos.of(level.dimension(), pos.immutable()), piece == null ? -1 : piece.ordinal());
        if (isPlugged(level, here)) {
            if (piece == null) return say(player, "port_used");
            unplug(level, here); // The cable drops, and the player's own stays in hand.
            click(level, pos);
            return say(player, "pulled");
        }
        final End start = stack.get(AtRf.CABLE_START);
        if (start == null || start.at.dimension() != level.dimension() || start.equals(here) || !exists(level, start) || isPlugged(level, start)) {
            stack.set(AtRf.CABLE_START, here);
            click(level, pos);
            return say(player, "start." + (piece == Piece.CASE ? "computer." + kind.key() : "other"));
        }
        if ((start.desk() == Piece.CASE) == (piece == Piece.CASE)) return say(player, "same." + (piece == Piece.CASE ? kind.key() : "computer"));
        if (!start.at.pos().closerThan(pos, kind.length + 0.5)) return say(player, "too_far", kind.length);

        final End computer = piece == Piece.CASE ? here : start, other = piece == Piece.CASE ? start : here;
        final ComputerBlockEntity desk = (ComputerBlockEntity) level.getBlockEntity(computer.at.pos());
        if (desk.model() == MachineSpec.Model.NONE) return say(player, "no_board");
        if (kind == Kind.DISPLAY && desk.video() == null) return say(player, "no_card");
        final int port = desk.freePort(kind, other.desk());
        if (port < 0) return say(player, "full." + (kind == Kind.SERIAL ? "serial" : desk instanceof LaptopBlockEntity ? "laptop" : kind == Kind.PERIPHERAL ? other.desk().property.getName() : kind.key()));
        desk.plug(port, other.at.pos());
        stack.remove(AtRf.CABLE_START);
        stack.consume(1, player);
        click(level, pos);
        return port < DeskBlockEntity.DISPLAY ? say(player, "done.serial", port + 1) : say(player, "done");
    }

    private static boolean exists(Level level, End end) {
        if (!level.isLoaded(end.at.pos())) return false;
        final var entity = level.getBlockEntity(end.at.pos());
        return end.desk() == null ? entity instanceof SerialPortBlockEntity : entity instanceof ComputerBlockEntity desk && desk.has(end.desk());
    }

    /** True when this end can't take another cable. Computers have several ports, so they never count. */
    private static boolean isPlugged(Level level, End end) {
        final var entity = level.getBlockEntity(end.at.pos());
        if (entity instanceof SerialPortBlockEntity port) return port.computer() != null;
        return end.desk() != null && end.desk() != Piece.CASE && entity instanceof DeskBlockEntity desk && desk.host(end.desk()) != null;
    }

    private static void unplug(Level level, End end) {
        if (level.getBlockEntity(end.at.pos()) instanceof DeskBlockEntity desk) desk.unplugPiece(end.desk());
    }

    private static void click(Level level, BlockPos pos) {
        level.playSound(null, pos, SoundEvents.TRIPWIRE_CLICK_ON, SoundSource.BLOCKS, 0.6F, 1.4F);
    }

    private static InteractionResult say(Player player, String key, Object... args) {
        if (player == null || player.level().isClientSide) return InteractionResult.SUCCESS;
        player.displayClientMessage(Component.translatable("message.atrf.cable." + key, args), true);
        return InteractionResult.CONSUME;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        final End start = stack.get(AtRf.CABLE_START);
        lines.add((start == null ? Component.translatable("tooltip.atrf.cable." + kind.key())
                : Component.translatable("tooltip.atrf.cable.held", start.at.pos().toShortString())).withStyle(ChatFormatting.GRAY));
    }
}
