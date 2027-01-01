package kompsos.atrf;

import kompsos.atrf.block.Uploads;
import kompsos.atrf.block.AntennaBlockEntity;
import kompsos.atrf.block.CamcorderItem;
import kompsos.atrf.block.CameraItem;
import kompsos.atrf.block.Gear;
import kompsos.atrf.block.GearBlock;
import kompsos.atrf.block.HeldLaptop;
import kompsos.atrf.block.GearBlockEntity;
import kompsos.atrf.block.PageItem;
import kompsos.atrf.block.PhotoItem;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import kompsos.atrf.block.CableItem;
import kompsos.atrf.block.Conditions;
import kompsos.atrf.radio.Air;
import kompsos.atrf.block.CableRoute;
import kompsos.atrf.block.Chassis;
import kompsos.atrf.block.ChunkKeeper;
import kompsos.atrf.block.Computers;
import kompsos.atrf.block.Media;
import kompsos.atrf.block.DeskBlock;
import kompsos.atrf.block.DeskBlockEntity;
import kompsos.atrf.block.HubBlock;
import kompsos.atrf.block.HubBlockEntity;
import kompsos.atrf.block.JackBlock;
import kompsos.atrf.block.JackBlockEntity;
import kompsos.atrf.block.LaptopBlock;
import kompsos.atrf.block.LaptopBlockEntity;
import kompsos.atrf.block.LaptopItem;
import kompsos.atrf.block.LaptopKind;
import kompsos.atrf.block.PartItem;
import kompsos.atrf.block.Microphones;
import kompsos.atrf.block.Photos;
import kompsos.atrf.block.Piece;
import kompsos.atrf.block.Monitor;
import kompsos.atrf.block.PieceItem;
import kompsos.atrf.block.TapeItem;
import kompsos.atrf.block.Tapes;
import kompsos.atrf.block.PlacedItem;
import kompsos.atrf.block.SerialPortBlock;
import kompsos.atrf.block.SerialPortBlockEntity;
import kompsos.atrf.block.SharedBlock;
import kompsos.atrf.block.SharedBlockEntity;
import kompsos.atrf.dev.TestBench;
import kompsos.atrf.net.Net;
import kompsos.atrf.vm.Part;
import kompsos.atrf.vm.Printer;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.Unit;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.world.chunk.RegisterTicketControllersEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Mod(AtRf.ID)
public final class AtRf {
    public static final String ID = "atrf";

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ID);
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ID);
    private static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, ID);

    public static final DeferredBlock<DeskBlock> DESK = BLOCKS.registerBlock("desk", DeskBlock::new,
            BlockBehaviour.Properties.of().mapColor(MapColor.SAND).strength(1.5F, 6).sound(SoundType.METAL).noOcclusion().dynamicShape()
                    .pushReaction(PushReaction.BLOCK).lightLevel(state -> state.getValue(DeskBlock.LIT) ? 5 : 0));
    public static final DeferredBlock<SerialPortBlock> SERIAL_PORT = BLOCKS.registerBlock("serial_port", SerialPortBlock::new,
            BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GRAY).strength(0.5F).sound(SoundType.METAL).noOcclusion().dynamicShape()
                    .noCollission().pushReaction(PushReaction.DESTROY));

    /** Several pieces of gear in one space. It has no item of its own. */
    public static final DeferredBlock<SharedBlock> SHARED = BLOCKS.registerBlock("shared", SharedBlock::new,
            BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GRAY).strength(1.5F, 6).sound(SoundType.METAL).noOcclusion().dynamicShape().noLootTable()
                    .pushReaction(PushReaction.BLOCK).lightLevel(state -> state.getValue(SharedBlock.LIGHT)));
    public static final DeferredBlock<HubBlock> HUB = BLOCKS.registerBlock("cobble_hub", HubBlock::new,
            BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GRAY).strength(0.8F).sound(SoundType.METAL).noOcclusion().pushReaction(PushReaction.BLOCK));
    public static final DeferredBlock<JackBlock> JACK = BLOCKS.registerBlock("phone_jack", JackBlock::new,
            BlockBehaviour.Properties.of().mapColor(MapColor.SNOW).strength(0.5F).sound(SoundType.METAL).noOcclusion().noCollission().pushReaction(PushReaction.DESTROY));

    /** Radios, antennas and what goes with them. */
    public static final Map<Gear, DeferredBlock<GearBlock>> GEAR = new EnumMap<>(Gear.class);
    public static final Map<Gear, DeferredItem<BlockItem>> GEAR_ITEMS = new EnumMap<>(Gear.class);
    public static final Map<Gear, DeferredHolder<BlockEntityType<?>, BlockEntityType<GearBlockEntity>>> GEAR_ENTITIES = new EnumMap<>(Gear.class);

    static {
        for (Gear gear : Gear.values()) {
            final DeferredBlock<GearBlock> block = BLOCKS.registerBlock(gear.id(), p -> new GearBlock(gear, p),
                    BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GRAY).strength(1, 6).sound(SoundType.METAL).noOcclusion().pushReaction(PushReaction.BLOCK));
            GEAR.put(gear, block);
            GEAR_ITEMS.put(gear, placed(block));
            GEAR_ENTITIES.put(gear, BLOCK_ENTITIES.register(gear.id(), () -> BlockEntityType.Builder.<GearBlockEntity>of((pos, state) -> gear.newEntity(pos, state), block.get()).build(null)));
        }
    }

    public static final Map<LaptopKind, DeferredBlock<LaptopBlock>> LAPTOPS = new EnumMap<>(LaptopKind.class);
    public static final Map<LaptopKind, DeferredItem<LaptopItem>> LAPTOP_ITEMS = new EnumMap<>(LaptopKind.class);
    public static final Map<Chassis, DeferredItem<PieceItem>> CASES = new EnumMap<>(Chassis.class);

    static {
        for (LaptopKind kind : LaptopKind.values()) {
            final DeferredBlock<LaptopBlock> block = BLOCKS.registerBlock(kind.id(), p -> new LaptopBlock(kind, p),
                    BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GRAY).strength(1, 6).sound(SoundType.METAL).noOcclusion()
                            .pushReaction(PushReaction.BLOCK).lightLevel(state -> state.getValue(DeskBlock.LIT) ? 4 : 0));
            LAPTOPS.put(kind, block);
            LAPTOP_ITEMS.put(kind, ITEMS.registerItem(kind.id(), p -> new LaptopItem(block.get(), p), new Item.Properties().stacksTo(1)));
        }
        for (Chassis chassis : Chassis.values()) {
            CASES.put(chassis, ITEMS.registerItem(chassis.getSerializedName(), p -> new PieceItem(Piece.CASE, chassis, Monitor.VIEWSCULK_14, p), new Item.Properties().stacksTo(1)));
        }
    }

    /** The first computer and the first laptop of the mod. */
    public static final DeferredItem<PieceItem> COMPUTER_ITEM = CASES.get(Chassis.DELLSLATE_433D);
    public static final DeferredItem<LaptopItem> LAPTOP_ITEM = LAPTOP_ITEMS.get(LaptopKind.TOSHIBAMBOO_425);
    public static final DeferredBlock<LaptopBlock> LAPTOP = LAPTOPS.get(LaptopKind.TOSHIBAMBOO_425);
    public static final Map<Monitor, DeferredItem<PieceItem>> MONITORS = new EnumMap<>(Monitor.class);

    static {
        for (Monitor monitor : Monitor.values()) MONITORS.put(monitor, ITEMS.registerItem(monitor.id(), p -> new PieceItem(Piece.MONITOR, Chassis.DELLSLATE_433D, monitor, p), new Item.Properties().stacksTo(1)));
    }

    public static final DeferredItem<PieceItem> MONITOR_ITEM = MONITORS.get(Monitor.VIEWSCULK_14);
    public static final DeferredItem<PieceItem> KEYBOARD_ITEM = piece("dellslate_keyboard", Piece.KEYBOARD);
    public static final DeferredItem<PieceItem> MOUSE_ITEM = piece("dellslate_mouse", Piece.MOUSE);
    public static final DeferredItem<BlockItem> SERIAL_PORT_ITEM = placed(SERIAL_PORT);
    public static final DeferredItem<CableItem> SERIAL_CABLE = cable("serial_cable", CableItem.Kind.SERIAL);
    public static final DeferredItem<CableItem> DISPLAY_CABLE = cable("display_cable", CableItem.Kind.DISPLAY);
    public static final DeferredItem<CableItem> PERIPHERAL_CABLE = cable("peripheral_cable", CableItem.Kind.PERIPHERAL);
    public static final DeferredItem<CableItem> NETWORK_CABLE = cable("network_cable", CableItem.Kind.NETWORK);
    public static final DeferredItem<CableItem> PHONE_CABLE = cable("phone_cable", CableItem.Kind.PHONE);
    public static final DeferredItem<CableItem> ANTENNA_CABLE = cable("antenna_cable", CableItem.Kind.ANTENNA);
    public static final DeferredItem<CableItem> AUDIO_CABLE = cable("audio_cable", CableItem.Kind.AUDIO);
    public static final DeferredItem<CableItem> USB_CABLE = cable("usb_cable", CableItem.Kind.USB);
    public static final DeferredItem<CableItem> VIDEO_CABLE = cable("video_cable", CableItem.Kind.VIDEO);
    public static final DeferredItem<CamcorderItem> CAMCORDER = ITEMS.registerItem("stony_handycart", CamcorderItem::new, new Item.Properties().stacksTo(1));
    public static final DeferredItem<CameraItem> CAMERA = ITEMS.registerItem("polarock_600", CameraItem::new, new Item.Properties().stacksTo(1));
    public static final DeferredItem<TapeItem> TAPE_ITEM = ITEMS.registerItem("memorock_cassette", TapeItem::new, new Item.Properties().stacksTo(1));
    public static final DeferredItem<PageItem> PAGE_ITEM = ITEMS.registerItem("page", PageItem::new, new Item.Properties().stacksTo(16));
    public static final DeferredItem<PhotoItem> PHOTO_ITEM = ITEMS.registerItem("photo", PhotoItem::new, new Item.Properties().stacksTo(16));
    public static final DeferredItem<BlockItem> HUB_ITEM = placed(HUB);
    public static final DeferredItem<BlockItem> JACK_ITEM = placed(JACK);
    public static final DeferredItem<Item> SCREWDRIVER = ITEMS.registerSimpleItem("screwdriver", new Item.Properties().stacksTo(1));
    /** Only the picture on the creative tab. */
    public static final DeferredItem<Item> LOGO = ITEMS.registerSimpleItem("logo", new Item.Properties());
    /** Only stands in the creative tab, see {@link BrandShelf}. */
    public static final DeferredItem<Item> BRAND_BANNER = ITEMS.registerSimpleItem("brand_banner", BrandShelf.properties());
    public static final Map<Part, DeferredItem<PartItem>> PARTS = new EnumMap<>(Part.class);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<DeskBlockEntity>> DESK_ENTITY = BLOCK_ENTITIES.register(
            "computer", () -> BlockEntityType.Builder.of(DeskBlockEntity::new, DESK.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<LaptopBlockEntity>> LAPTOP_ENTITY = BLOCK_ENTITIES.register(
            "laptop", () -> BlockEntityType.Builder.of(LaptopBlockEntity::new, LAPTOPS.values().stream().map(DeferredBlock::get).toArray(LaptopBlock[]::new)).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SharedBlockEntity>> SHARED_ENTITY = BLOCK_ENTITIES.register(
            "shared", () -> BlockEntityType.Builder.of(SharedBlockEntity::new, SHARED.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SerialPortBlockEntity>> SERIAL_PORT_ENTITY = BLOCK_ENTITIES.register(
            "serial_port", () -> BlockEntityType.Builder.of(SerialPortBlockEntity::new, SERIAL_PORT.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<HubBlockEntity>> HUB_ENTITY = BLOCK_ENTITIES.register(
            "cobble_hub", () -> BlockEntityType.Builder.of(HubBlockEntity::new, HUB.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<JackBlockEntity>> JACK_ENTITY = BLOCK_ENTITIES.register(
            "phone_jack", () -> BlockEntityType.Builder.of(JackBlockEntity::new, JACK.get()).build(null));

    /** Which disk image belongs to a disk. Blank disks get one when they are first used. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<UUID>> DISK = COMPONENTS.registerComponentType(
            "disk", b -> b.persistent(UUIDUtil.CODEC).networkSynchronized(UUIDUtil.STREAM_CODEC));
    /** On disks that leave the factory with Microbloc Minestone. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Unit>> WITH_SYSTEM = COMPONENTS.registerComponentType(
            "with_system", b -> b.persistent(Unit.CODEC).networkSynchronized(StreamCodec.unit(Unit.INSTANCE)));
    /** How a computer was when it was picked up. The flags are in {@link kompsos.atrf.block.ComputerBlockEntity}. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> LOOK = COMPONENTS.registerComponentType(
            "look", b -> b.persistent(ExtraCodecs.NON_NEGATIVE_INT).networkSynchronized(ByteBufCodecs.VAR_INT));
    /** How many ticks a battery still lasts. Missing on a new one, which is full. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> CHARGE = COMPONENTS.registerComponentType(
            "charge", b -> b.persistent(ExtraCodecs.NON_NEGATIVE_INT).networkSynchronized(ByteBufCodecs.VAR_INT));
    /** On a laptop that is open or on while someone carries it. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<UUID>> HELD = COMPONENTS.registerComponentType(
            "held", b -> b.persistent(UUIDUtil.CODEC).networkSynchronized(UUIDUtil.STREAM_CODEC));
    /** The place of a placeholder in the creative tab. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> SHELF = COMPONENTS.registerComponentType(
            "shelf", b -> b.persistent(ExtraCodecs.NON_NEGATIVE_INT).networkSynchronized(ByteBufCodecs.VAR_INT));
    /** Where the first end of a cable is plugged in. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<CableItem.End>> CABLE_START = COMPONENTS.registerComponentType(
            "cable_end", b -> b.persistent(CableItem.End.CODEC).networkSynchronized(CableItem.End.STREAM_CODEC));
    /** The picture on a photo. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<UUID>> PHOTO = COMPONENTS.registerComponentType(
            "photo", b -> b.persistent(UUIDUtil.CODEC).networkSynchronized(UUIDUtil.STREAM_CODEC));
    /** The text on a printed page. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<String>> PAGE = COMPONENTS.registerComponentType(
            "page", b -> b.persistent(com.mojang.serialization.Codec.string(0, Printer.MOST_TEXT)).networkSynchronized(ByteBufCodecs.stringUtf8(Printer.MOST_TEXT)));
    /** Which files are on a CD, a USB drive or a floppy disc. See {@link kompsos.atrf.block.Media}. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<UUID>> MEDIUM = COMPONENTS.registerComponentType(
            "medium", b -> b.persistent(UUIDUtil.CODEC).networkSynchronized(UUIDUtil.STREAM_CODEC));
    /** What is on a video cassette. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<TapeItem.Recording>> TAPE = COMPONENTS.registerComponentType(
            "tape", b -> b.persistent(TapeItem.Recording.CODEC).networkSynchronized(TapeItem.Recording.STREAM_CODEC));
    /** The channel of a camcorder. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> CHANNEL = COMPONENTS.registerComponentType(
            "channel", b -> b.persistent(ExtraCodecs.NON_NEGATIVE_INT).networkSynchronized(ByteBufCodecs.VAR_INT));
    /** On a camcorder that sends. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Unit>> LIVE = COMPONENTS.registerComponentType(
            "live", b -> b.persistent(Unit.CODEC).networkSynchronized(StreamCodec.unit(Unit.INSTANCE)));
    /** The points a player has pinned a cable to so far. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<CableRoute>> CABLE_ROUTE = COMPONENTS.registerComponentType(
            "cable_route", b -> b.persistent(CableRoute.CODEC).networkSynchronized(CableRoute.STREAM_CODEC));

    static {
        for (Part part : Part.values()) if (part.fit != Part.Fit.SOLDERED) PARTS.put(part, ITEMS.registerItem(part.id(), p -> new PartItem(part, p), new Item.Properties().stacksTo(part.kind == Part.Kind.RAM ? 16 : 1)));
        BLOCKS.addAlias(id("dellslate_433d"), id("desk")); // Its name in 0.1.0.
        TABS.register("main", () -> CreativeModeTab.builder()
                .title(Component.translatable("itemGroup.atrf"))
                .icon(() -> LOGO.get().getDefaultInstance())
                .withSearchBar()
                .displayItems((parameters, output) -> {
                    final List<ItemStack> all = new ArrayList<>();
                    CASES.values().forEach(item -> all.add(item.toStack()));
                    LAPTOP_ITEMS.values().forEach(item -> all.add(item.toStack()));
                    MONITORS.values().forEach(item -> all.add(item.toStack()));
                    for (var item : List.of(KEYBOARD_ITEM, MOUSE_ITEM, DISPLAY_CABLE, PERIPHERAL_CABLE,
                            SERIAL_PORT_ITEM, SERIAL_CABLE, HUB_ITEM, NETWORK_CABLE, JACK_ITEM, PHONE_CABLE, ANTENNA_CABLE, AUDIO_CABLE, USB_CABLE, VIDEO_CABLE, CAMERA, CAMCORDER, TAPE_ITEM, SCREWDRIVER)) all.add(new ItemStack(item.get()));
                    GEAR_ITEMS.values().forEach(item -> all.add(item.toStack()));
                    PARTS.values().forEach(item -> all.add(item.toStack()));
                    final ItemStack system = stack(Part.SEAGRAVEL_ROCK_40);
                    system.set(WITH_SYSTEM, Unit.INSTANCE);
                    all.add(system);
                    BrandShelf.fill(output, all);
                }).build());
    }

    public AtRf(IEventBus bus, ModContainer mod) {
        mod.registerConfig(ModConfig.Type.SERVER, Uploads.CONFIG);
        BLOCKS.register(bus);
        ITEMS.register(bus);
        BLOCK_ENTITIES.register(bus);
        TABS.register(bus);
        COMPONENTS.register(bus);
        bus.addListener(Net::register);
        bus.addListener((RegisterTicketControllersEvent event) -> event.register(ChunkKeeper.TICKETS));
        NeoForge.EVENT_BUS.addListener(ChunkKeeper::onTick);
        NeoForge.EVENT_BUS.addListener(ChunkKeeper::onServerStopped);
        Air.WORLD.conditions = new Conditions();
        NeoForge.EVENT_BUS.addListener(Conditions::onTick);
        NeoForge.EVENT_BUS.addListener(Conditions::onJoin);
        NeoForge.EVENT_BUS.addListener(Computers::onServerStopping);
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> {
            AntennaBlockEntity.forget();
            Microphones.forget();
            Photos.forget();
            Tapes.forget();
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (PlayLevelSoundEvent.AtPosition event) -> Microphones.onSound(event));
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (PlayLevelSoundEvent.AtEntity event) -> Microphones.onSound(event));
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, Microphones::onGameEvent);
        NeoForge.EVENT_BUS.addListener(Uploads::onTick);
        NeoForge.EVENT_BUS.addListener(Uploads::onLogout);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, Uploads::onServerStopped);
        NeoForge.EVENT_BUS.addListener(Media::onTick);
        NeoForge.EVENT_BUS.addListener(Media::onServerStopped);
        NeoForge.EVENT_BUS.addListener(CamcorderItem::onTick);
        NeoForge.EVENT_BUS.addListener(HeldLaptop::onTick);
        NeoForge.EVENT_BUS.addListener(HeldLaptop::onLogout);
        NeoForge.EVENT_BUS.addListener(HeldLaptop::onServerStopped);
        NeoForge.EVENT_BUS.addListener(DeskBlock::onRightClick);
        NeoForge.EVENT_BUS.addListener(GearBlock::onRightClick);
        if (TestBench.ENABLED) NeoForge.EVENT_BUS.addListener(TestBench::onLogin);
    }

    private static DeferredItem<BlockItem> placed(DeferredBlock<?> block) {
        return ITEMS.registerItem(block.getId().getPath(), p -> new PlacedItem(block.get(), p), new Item.Properties());
    }

    private static DeferredItem<PieceItem> piece(String name, Piece piece) {
        return ITEMS.registerItem(name, p -> new PieceItem(piece, Chassis.DELLSLATE_433D, Monitor.VIEWSCULK_14, p), new Item.Properties().stacksTo(1));
    }

    private static DeferredItem<CableItem> cable(String name, CableItem.Kind kind) {
        return ITEMS.registerItem(name, p -> new CableItem(kind, p));
    }

    /** One of a part. */
    public static ItemStack stack(Part part) {
        return new ItemStack(PARTS.get(part).get());
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(ID, path);
    }
}
