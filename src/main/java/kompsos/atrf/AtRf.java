package kompsos.atrf;

import kompsos.atrf.block.ComputerBlock;
import kompsos.atrf.block.ComputerBlockEntity;
import kompsos.atrf.block.Computers;
import kompsos.atrf.block.SerialCableItem;
import kompsos.atrf.block.SerialPortBlock;
import kompsos.atrf.block.SerialPortBlockEntity;
import kompsos.atrf.dev.TestBench;
import kompsos.atrf.net.Net;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.UUID;

@Mod(AtRf.ID)
public final class AtRf {
    public static final String ID = "atrf";

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ID);
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ID);
    private static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, ID);

    public static final DeferredBlock<ComputerBlock> COMPUTER = BLOCKS.registerBlock("dellslate_433d", ComputerBlock::new,
            BlockBehaviour.Properties.of().mapColor(MapColor.SAND).strength(1.5F, 6).sound(SoundType.METAL).noOcclusion()
                    .pushReaction(PushReaction.BLOCK).lightLevel(state -> state.getValue(ComputerBlock.ON) ? 5 : 0));
    public static final DeferredBlock<SerialPortBlock> SERIAL_PORT = BLOCKS.registerBlock("serial_port", SerialPortBlock::new,
            BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GRAY).strength(0.5F).sound(SoundType.METAL).noOcclusion()
                    .noCollission().pushReaction(PushReaction.DESTROY));

    public static final DeferredItem<BlockItem> COMPUTER_ITEM = ITEMS.registerSimpleBlockItem(COMPUTER, new Item.Properties().stacksTo(1));
    public static final DeferredItem<BlockItem> SERIAL_PORT_ITEM = ITEMS.registerSimpleBlockItem(SERIAL_PORT);
    public static final DeferredItem<SerialCableItem> SERIAL_CABLE = ITEMS.registerItem("serial_cable", SerialCableItem::new);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ComputerBlockEntity>> COMPUTER_ENTITY = BLOCK_ENTITIES.register(
            "computer", () -> BlockEntityType.Builder.of(ComputerBlockEntity::new, COMPUTER.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SerialPortBlockEntity>> SERIAL_PORT_ENTITY = BLOCK_ENTITIES.register(
            "serial_port", () -> BlockEntityType.Builder.of(SerialPortBlockEntity::new, SERIAL_PORT.get()).build(null));

    /** Which disk image belongs to a computer that was picked up. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<UUID>> DISK = COMPONENTS.registerComponentType(
            "disk", b -> b.persistent(UUIDUtil.CODEC).networkSynchronized(UUIDUtil.STREAM_CODEC));
    /** Where the first end of a serial cable is plugged in. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<GlobalPos>> CABLE_START = COMPONENTS.registerComponentType(
            "cable_start", b -> b.persistent(GlobalPos.CODEC).networkSynchronized(GlobalPos.STREAM_CODEC));

    static {
        TABS.register("main", () -> CreativeModeTab.builder()
                .title(Component.translatable("itemGroup.atrf"))
                .icon(() -> COMPUTER_ITEM.get().getDefaultInstance())
                .displayItems((parameters, output) -> {
                    output.accept(COMPUTER_ITEM);
                    output.accept(SERIAL_PORT_ITEM);
                    output.accept(SERIAL_CABLE);
                }).build());
    }

    public AtRf(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        BLOCK_ENTITIES.register(bus);
        TABS.register(bus);
        COMPONENTS.register(bus);
        bus.addListener(Net::register);
        NeoForge.EVENT_BUS.addListener(Computers::onServerStopping);
        if (TestBench.ENABLED) NeoForge.EVENT_BUS.addListener(TestBench::onLogin);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(ID, path);
    }
}
