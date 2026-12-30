package kompsos.atrf.block;

import kompsos.atrf.AtRf;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.List;

/** Joins a serial port and a computer. The player clicks one, then the other, in any order. */
public final class SerialCableItem extends Item {
    public static final int LENGTH = 16;

    public SerialCableItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        final Level level = context.getLevel();
        final BlockPos pos = context.getClickedPos();
        final BlockEntity here = level.getBlockEntity(pos);
        if (!(here instanceof ComputerBlockEntity) && !(here instanceof SerialPortBlockEntity)) return InteractionResult.PASS;
        if (level.isClientSide || context.getPlayer() == null) return InteractionResult.SUCCESS;

        final Player player = context.getPlayer();
        final ItemStack stack = context.getItemInHand();
        final GlobalPos start = stack.get(AtRf.CABLE_START);
        if (here instanceof SerialPortBlockEntity port && port.computer() != null) return say(player, "port_used");

        final BlockEntity other = start != null && start.dimension() == level.dimension() && level.isLoaded(start.pos())
                ? level.getBlockEntity(start.pos()) : null;
        final boolean otherIsEnd = other instanceof ComputerBlockEntity || other instanceof SerialPortBlockEntity port && port.computer() == null;
        if (!otherIsEnd || start.pos().equals(pos)) {
            stack.set(AtRf.CABLE_START, GlobalPos.of(level.dimension(), pos.immutable()));
            click(level, pos);
            return say(player, "start");
        }
        if (other.getClass() == here.getClass()) {
            return say(player, "same", (here instanceof ComputerBlockEntity ? AtRf.SERIAL_PORT.get() : AtRf.COMPUTER.get()).getName());
        }
        if (!start.pos().closerThan(pos, LENGTH + 0.5)) return say(player, "too_far", LENGTH);

        final ComputerBlockEntity computer = (ComputerBlockEntity) (here instanceof ComputerBlockEntity ? here : other);
        final SerialPortBlockEntity port = (SerialPortBlockEntity) (here instanceof ComputerBlockEntity ? other : here);
        final int com = computer.plug(port.getBlockPos());
        if (com < 0) return say(player, "computer_full");
        port.setComputer(computer.getBlockPos());
        stack.remove(AtRf.CABLE_START);
        stack.consume(1, player);
        click(level, pos);
        return say(player, "done", com + 1);
    }

    private static void click(Level level, BlockPos pos) {
        level.playSound(null, pos, SoundEvents.TRIPWIRE_CLICK_ON, SoundSource.BLOCKS, 0.6F, 1.4F);
    }

    private static InteractionResult say(Player player, String key, Object... args) {
        player.displayClientMessage(Component.translatable("message.atrf.cable." + key, args), true);
        return InteractionResult.CONSUME;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        final GlobalPos start = stack.get(AtRf.CABLE_START);
        lines.add((start == null ? Component.translatable("tooltip.atrf.serial_cable")
                : Component.translatable("tooltip.atrf.serial_cable.held", start.pos().toShortString())).withStyle(ChatFormatting.GRAY));
    }
}
