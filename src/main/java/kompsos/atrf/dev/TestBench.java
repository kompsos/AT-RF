package kompsos.atrf.dev;

import kompsos.atrf.AtRf;
import kompsos.atrf.block.ComputerBlock;
import kompsos.atrf.block.SerialPortBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.List;

/** Sets up the bench in the development test world. Does nothing in a normal game. */
public final class TestBench {
    public static final boolean ENABLED = Boolean.getBoolean("atrf.testworld");

    public static final BlockPos COMPUTER = new BlockPos(0, -59, 0);
    public static final BlockPos LAMP = new BlockPos(3, -59, 0), LAMP_PORT = LAMP.west();
    public static final BlockPos LEVER_BLOCK = new BlockPos(-3, -59, 0), LEVER = LEVER_BLOCK.north(), LEVER_PORT = LEVER_BLOCK.east();

    private TestBench() {}

    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        final ServerLevel level = player.server.overworld();
        final BlockPos marker = new BlockPos(0, -61, 0);
        if (level.getBlockState(marker).is(Blocks.POLISHED_ANDESITE)) return; // Already built.

        final GameRules rules = level.getGameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, level.getServer());
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, level.getServer());
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, level.getServer());
        level.setDayTime(6000);

        for (BlockPos at : BlockPos.betweenClosed(-6, -61, -7, 6, -61, 4)) {
            final boolean edge = Math.abs(at.getX()) == 6 || at.getZ() == -7 || at.getZ() == 4;
            put(level, at, (edge ? Blocks.POLISHED_DEEPSLATE : Blocks.POLISHED_ANDESITE).defaultBlockState());
        }
        for (int x = -3; x <= 3; x++) put(level, new BlockPos(x, -60, 0), Blocks.SPRUCE_PLANKS.defaultBlockState());
        put(level, COMPUTER, AtRf.COMPUTER.get().defaultBlockState().setValue(ComputerBlock.FACING, Direction.NORTH));
        put(level, LAMP, Blocks.REDSTONE_LAMP.defaultBlockState());
        put(level, LAMP_PORT, port(Direction.WEST));
        put(level, LEVER_BLOCK, Blocks.IRON_BLOCK.defaultBlockState());
        put(level, LEVER, Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACING, Direction.NORTH));
        put(level, LEVER_PORT, port(Direction.EAST));

        player.teleportTo(level, 0.5, -60, -2.2, 0, 12);
        player.getInventory().clearContent();
        player.getInventory().add(guide());
        player.getInventory().add(new ItemStack(AtRf.SERIAL_CABLE.get(), 16));
        player.getInventory().add(new ItemStack(AtRf.SERIAL_PORT_ITEM.get(), 16));
        player.getInventory().add(new ItemStack(AtRf.COMPUTER_ITEM.get()));
        for (var item : List.of(Items.LEVER, Items.REDSTONE_LAMP, Items.IRON_DOOR, Items.PISTON)) {
            player.getInventory().add(new ItemStack(item, 16));
        }
    }

    private static BlockState port(Direction facing) {
        return AtRf.SERIAL_PORT.get().defaultBlockState().setValue(SerialPortBlock.FACING, facing);
    }

    private static void put(ServerLevel level, BlockPos pos, BlockState state) {
        level.setBlock(pos, state, Block.UPDATE_ALL);
    }

    private static ItemStack guide() {
        final ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
        final List<Filterable<Component>> pages = java.util.stream.Stream.of(
                "AT/RF test bench\n\n1. Hold the serial cable. Click the port on the lamp, then the computer. That is com1.\n\n2. Do the same for the port on the iron block. That is com2.",
                "3. Click the power button on the right of the case, or click the monitor and use the button there.\n\n4. Wait for the prompt, about 20 seconds.",
                "5. Type:\n\ndriver list\ndriver install lamp\ndriver attach lamp com1\nlamp on\nlamp off",
                "6. Type:\n\ndriver install lever\ndriver attach lever com2\nlever\n\nPull the lever and run lever again.",
                "minestone-help lists the other commands.\n\npoweroff shuts down.\n\nSneak and click a port with an empty hand to unplug its cable."
        ).map(text -> Filterable.passThrough((Component) Component.literal(text))).toList();
        book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough("AT/RF test bench"), "Kompsos", 0, pages, true));
        return book;
    }
}
