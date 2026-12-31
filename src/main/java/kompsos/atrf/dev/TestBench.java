package kompsos.atrf.dev;

import kompsos.atrf.AtRf;
import kompsos.atrf.block.Chassis;
import kompsos.atrf.block.DeskBlock;
import kompsos.atrf.block.ComputerBlockEntity;
import kompsos.atrf.block.DeskBlockEntity;
import kompsos.atrf.block.Gear;
import kompsos.atrf.block.GearBlock;
import kompsos.atrf.block.GearBlockEntity;
import kompsos.atrf.block.MicrophoneBlockEntity;
import kompsos.atrf.block.VideoCameraBlockEntity;
import kompsos.atrf.block.JackBlock;
import kompsos.atrf.block.Piece;
import kompsos.atrf.block.SerialPortBlock;
import kompsos.atrf.block.Slot;
import kompsos.atrf.vm.Part;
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
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;

/** Sets up the bench in the development test world. Does nothing in a normal game. */
public final class TestBench {
    public static final boolean ENABLED = Boolean.getBoolean("atrf.testworld");

    public static final BlockPos COMPUTER = new BlockPos(0, -59, 0);
    public static final BlockPos LAMP = new BlockPos(3, -59, 0), LAMP_PORT = LAMP.west();
    public static final BlockPos LEVER_BLOCK = new BlockPos(-3, -59, 0), LEVER = LEVER_BLOCK.north(), LEVER_PORT = LEVER_BLOCK.east();

    /** A setup with every piece in a space of its own. Nothing is plugged in yet. */
    public static final BlockPos SPREAD_CASE = new BlockPos(5, -60, -2), SPREAD_MONITOR = new BlockPos(5, -59, -4),
            SPREAD_KEYBOARD = new BlockPos(4, -59, -4), SPREAD_MOUSE = new BlockPos(4, -59, -3);
    /** A computer on the floor to work on, and a barrel with parts for it. */
    public static final BlockPos WORKSHOP = new BlockPos(-5, -60, -4), BARREL = new BlockPos(-5, -60, -2), BARREL2 = BARREL.south();
    /** An empty case for a computer of the player's own. */
    public static final BlockPos CUSTOM = new BlockPos(-5, -60, 1);

    /** A server with its keyboard, and a monitor on a table beside it. */
    public static final BlockPos SERVER = new BlockPos(5, -60, 1), SERVER_MONITOR = new BlockPos(5, -59, 2);

    /** A shut laptop on a table. The lever brings redstone power through the table. */
    public static final BlockPos LAPTOP = new BlockPos(0, -59, -5), LAPTOP_LEVER = new BlockPos(0, -60, -4);

    /** A hub beside the first computer, and two phone jacks. */
    public static final BlockPos HUB = new BlockPos(1, -59, 0), JACK = new BlockPos(3, -60, -3), SERVER_JACK = new BlockPos(4, -60, 2);

    /** Two radio stations in the north, with a teletype and a photo fax each, and an old receiver between them. */
    public static final BlockPos RADIO_A = new BlockPos(-4, -59, -10), RADIO_B = new BlockPos(4, -59, -10), RECEIVER = new BlockPos(0, -59, -10),
            TELETYPE_A = RADIO_A.east(), TELETYPE_B = RADIO_B.west(), FAX_A = RADIO_A.west(), FAX_B = RADIO_B.east(), BARREL3 = new BlockPos(2, -60, -10);
    /** A USB receiver beside the laptop, with an antenna of its own. */
    public static final BlockPos SDR = LAPTOP.east(), SDR_ANTENNA = new BlockPos(2, -58, -6);

    /** A television with an antenna, and in the east a television station whose camera looks at the bench. */
    public static final BlockPos TV = new BlockPos(-3, -59, -5), TV_ANTENNA = new BlockPos(-4, -57, -6),
            TV_SENDER = new BlockPos(10, -59, -10), TV_CAMERA = new BlockPos(8, -60, -7), TV_MAST = new BlockPos(12, -57, -11);

    /** A printer beside the first computer, and a spectrum analyzer beside the television. */
    public static final BlockPos PRINTER = COMPUTER.west(), ANALYZER = TV.east(), ANALYZER_ANTENNA = new BlockPos(-2, -58, -6);

    /** A microphone for the first station. It is off, because that radio would send whenever somebody walks by. */
    public static final BlockPos MICROPHONE = RADIO_A.east(2);

    private static final List<Part> DISCS = List.of(Part.SANDSTONE_STICK, Part.VERBATLITH_CDRW, Part.MAXSHELL_FLOPPY);

    private TestBench() {}

    private static BlockState gear(Gear gear) {
        return AtRf.GEAR.get(gear).get().defaultBlockState().setValue(GearBlock.FACING, Direction.SOUTH);
    }

    private static void radios(ServerLevel level) {
        for (BlockPos at : BlockPos.betweenClosed(-6, -61, -13, 6, -61, -8)) {
            final boolean edge = Math.abs(at.getX()) == 6 || at.getZ() == -13;
            put(level, at, (edge ? Blocks.POLISHED_DEEPSLATE : Blocks.POLISHED_ANDESITE).defaultBlockState());
        }
        for (int x : new int[]{-5, -4, -3, 0, 3, 4, 5}) put(level, new BlockPos(x, -60, -10), Blocks.SPRUCE_PLANKS.defaultBlockState());
        for (BlockPos radio : List.of(RADIO_A, RADIO_B, RECEIVER)) {
            for (int y = 0; y < 3; y++) put(level, radio.offset(0, y - 1, -2), Blocks.COBBLESTONE_WALL.defaultBlockState());
            put(level, radio.offset(0, 2, -2), gear(Gear.CACTUSCRAFT_WHIP));
            put(level, radio, gear(radio == RECEIVER ? Gear.HOLLOWCRAFTERS_S38 : Gear.KENWOODLAND_TS440));
            if (!(level.getBlockEntity(radio) instanceof GearBlockEntity set)) continue;
            set.plug(0, radio.offset(0, 2, -2));
            if (radio == RECEIVER) continue;
            final int side = radio == RADIO_A ? 1 : -1;
            put(level, radio.east(side), gear(Gear.TELLYSTONE_33));
            put(level, radio.east(-side), gear(Gear.XEROCKS_TELECOPIER));
            // The first audio socket is nearest to the one side, and the last to the other.
            set.plug(side > 0 ? 1 : 3, radio.west());
            set.plug(side > 0 ? 3 : 1, radio.east());
        }
        put(level, MICROPHONE.below(), Blocks.SPRUCE_PLANKS.defaultBlockState());
        put(level, MICROPHONE, gear(Gear.SHURESTONE_55));
        if (level.getBlockEntity(MICROPHONE) instanceof MicrophoneBlockEntity microphone) microphone.turn(false);
        if (level.getBlockEntity(RADIO_A) instanceof GearBlockEntity set) set.plug(2, MICROPHONE);
        for (int y = 1; y < 3; y++) put(level, SDR_ANTENNA.below(y), Blocks.COBBLESTONE_WALL.defaultBlockState());
        put(level, SDR_ANTENNA, gear(Gear.CACTUSCRAFT_WHIP));
        put(level, SDR, gear(Gear.NETHERELEC_SDR));
        if (level.getBlockEntity(SDR) instanceof GearBlockEntity sdr) sdr.plug(1, SDR_ANTENNA);
        if (level.getBlockEntity(LAPTOP) instanceof ComputerBlockEntity laptop) laptop.plug(ComputerBlockEntity.USB, SDR);
        put(level, ANALYZER.below(), Blocks.SPRUCE_PLANKS.defaultBlockState());
        for (int y = 1; y < 3; y++) put(level, ANALYZER_ANTENNA.below(y), Blocks.COBBLESTONE_WALL.defaultBlockState());
        put(level, ANALYZER_ANTENNA, gear(Gear.CACTUSCRAFT_WHIP));
        put(level, ANALYZER, gear(Gear.PICKAXE_8591));
        if (level.getBlockEntity(ANALYZER) instanceof GearBlockEntity analyzer) analyzer.plug(0, ANALYZER_ANTENNA);
        put(level, PRINTER, gear(Gear.EPSTONE_LX300).setValue(GearBlock.FACING, Direction.NORTH));
        if (level.getBlockEntity(COMPUTER) instanceof DeskBlockEntity desk) desk.plug(3, PRINTER); // com4, so that the guide can use com1 and com2
        for (BlockPos at : BlockPos.betweenClosed(8, -61, -12, 13, -61, -7)) put(level, at, Blocks.POLISHED_ANDESITE.defaultBlockState());
        for (BlockPos table : List.of(TV.below(), TV_SENDER.below())) put(level, table, Blocks.SPRUCE_PLANKS.defaultBlockState());
        for (int y = 1; y < 4; y++) for (BlockPos mast : List.of(TV_ANTENNA, TV_MAST)) put(level, mast.below(y), Blocks.COBBLESTONE_WALL.defaultBlockState());
        for (BlockPos mast : List.of(TV_ANTENNA, TV_MAST)) put(level, mast, gear(Gear.CACTUSCRAFT_WHIP));
        put(level, TV, gear(Gear.STONY_TRINIBRICK));
        put(level, TV_SENDER, gear(Gear.HARRISITE_TRANSMITTER));
        put(level, TV_CAMERA, gear(Gear.STONY_STUDIOCAM));
        if (level.getBlockEntity(TV_CAMERA) instanceof VideoCameraBlockEntity camera) camera.aim(58, 12);
        if (level.getBlockEntity(TV) instanceof GearBlockEntity tv) tv.plug(0, TV_ANTENNA);
        if (level.getBlockEntity(TV_SENDER) instanceof GearBlockEntity sender) {
            sender.plug(0, TV_MAST);
            sender.plug(1, TV_CAMERA);
        }
        final List<ItemStack> items = new ArrayList<>(List.of(new ItemStack(AtRf.CAMERA.get()), new ItemStack(Items.PAPER, 64), AtRf.stack(Part.QUARTZTRONICS_SKYLINK), AtRf.stack(Part.QUARTZTRONICS_SKYLINK),
                AtRf.CAMCORDER.toStack(), AtRf.stack(Part.HOPPERAUGE_WINTV)));
        for (Part part : DISCS) items.add(AtRf.stack(part));
        for (var item : AtRf.GEAR_ITEMS.values()) items.add(item.toStack(2));
        for (var item : List.of(AtRf.ANTENNA_CABLE, AtRf.AUDIO_CABLE, AtRf.SERIAL_CABLE, AtRf.USB_CABLE, AtRf.VIDEO_CABLE)) items.add(item.toStack(16));
        for (int i = 0; i * 27 < items.size(); i++) {
            final BlockPos at = BARREL3.north(i);
            put(level, at, Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP));
            fill(level, at, items.subList(i * 27, Math.min(items.size(), i * 27 + 27)));
        }
    }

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
        put(level, COMPUTER, desk(Direction.NORTH, Piece.values()));
        if (level.getBlockEntity(COMPUTER) instanceof DeskBlockEntity desk) {
            for (int cable : new int[]{DeskBlockEntity.DISPLAY, DeskBlockEntity.KEYBOARD, DeskBlockEntity.MOUSE}) desk.plug(cable, COMPUTER);
            cards(desk, Part.COBBLE_ETHERSTONE, Part.CREEPTIVE_NOTEBLASTER);
        }
        put(level, LAMP, Blocks.REDSTONE_LAMP.defaultBlockState());
        put(level, LAMP_PORT, port(Direction.WEST));
        put(level, LEVER_BLOCK, Blocks.IRON_BLOCK.defaultBlockState());
        put(level, LEVER, Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACING, Direction.NORTH));
        put(level, LEVER_PORT, port(Direction.EAST));

        for (BlockPos at : BlockPos.betweenClosed(4, -60, -4, 5, -60, -3)) put(level, at, Blocks.SPRUCE_PLANKS.defaultBlockState());
        put(level, SPREAD_CASE, desk(Direction.WEST, Piece.CASE));
        put(level, SPREAD_MONITOR, desk(Direction.WEST, Piece.MONITOR));
        if (level.getBlockEntity(SPREAD_CASE) instanceof DeskBlockEntity desk) cards(desk, Part.COBBLE_DIALSTONE);
        put(level, SPREAD_KEYBOARD, desk(Direction.WEST, Piece.KEYBOARD));
        put(level, SPREAD_MOUSE, desk(Direction.WEST, Piece.MOUSE));

        for (int x = -1; x <= 1; x++) put(level, new BlockPos(x, -60, -5), Blocks.SPRUCE_PLANKS.defaultBlockState());
        put(level, LAPTOP, AtRf.LAPTOP.get().defaultBlockState().setValue(DeskBlock.FACING, Direction.SOUTH));
        put(level, LAPTOP_LEVER, Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACING, Direction.SOUTH));

        put(level, SERVER, desk(Direction.WEST, Piece.CASE, Piece.KEYBOARD).setValue(DeskBlock.CHASSIS, Chassis.NETHERSERVER_LC));
        put(level, SERVER_MONITOR.below(), Blocks.SPRUCE_PLANKS.defaultBlockState());
        put(level, SERVER_MONITOR, desk(Direction.WEST, Piece.MONITOR));
        if (level.getBlockEntity(SERVER) instanceof DeskBlockEntity desk) {
            desk.plug(DeskBlockEntity.DISPLAY, SERVER_MONITOR);
            desk.plug(DeskBlockEntity.KEYBOARD, SERVER);
            cards(desk, Part.GOLEM_IRONLINK, Part.GOLEM_COURIER);
        }
        put(level, HUB, AtRf.HUB.get().defaultBlockState());
        put(level, JACK, AtRf.JACK.get().defaultBlockState().setValue(JackBlock.FACING, Direction.WEST));
        put(level, SERVER_JACK, AtRf.JACK.get().defaultBlockState().setValue(JackBlock.FACING, Direction.WEST));

        put(level, WORKSHOP, desk(Direction.EAST, Piece.CASE));
        put(level, CUSTOM, desk(Direction.EAST, Piece.CASE).setValue(DeskBlock.CHASSIS, Chassis.CHESTEC_PALLET));
        final List<ItemStack> parts = new ArrayList<>(), others = new ArrayList<>();
        for (var items : List.of(AtRf.CASES.values(), AtRf.LAPTOP_ITEMS.values(), List.of(AtRf.MONITOR_ITEM, AtRf.KEYBOARD_ITEM, AtRf.MOUSE_ITEM))) {
            for (var item : items) others.add(new ItemStack(item.get()));
        }
        for (Part part : AtRf.PARTS.keySet()) {
            if (DISCS.contains(part)) continue; // These are with the radios.
            final ItemStack stack = AtRf.stack(part);
            stack.setCount(Math.min(4, stack.getMaxStackSize()));
            (part.fit == Part.Fit.LAPTOP || part.fit == Part.Fit.SERVER ? others : parts).add(stack);
        }
        parts.addAll(others);
        for (int i = 0; i * 27 < parts.size(); i++) {
            final BlockPos at = i < 2 ? BARREL.south(i) : BARREL.offset(-1, 0, i - 2);
            put(level, at, Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.EAST));
            fill(level, at, parts.subList(i * 27, Math.min(parts.size(), i * 27 + 27)));
        }

        radios(level);

        player.teleportTo(level, 0.5, -60, -2.2, 0, 12);
        player.getInventory().clearContent();
        player.getInventory().add(guide());
        for (var item : List.of(AtRf.SERIAL_CABLE, AtRf.DISPLAY_CABLE, AtRf.PERIPHERAL_CABLE, AtRf.NETWORK_CABLE, AtRf.PHONE_CABLE)) player.getInventory().add(new ItemStack(item.get(), 16));
        player.getInventory().add(new ItemStack(AtRf.SCREWDRIVER.get()));
        player.getInventory().add(new ItemStack(AtRf.SERIAL_PORT_ITEM.get(), 16));
        int slot = 9;
        for (var item : List.of(Items.LEVER, Items.REDSTONE_LAMP, Items.IRON_DOOR, Items.PISTON, Items.OAK_BUTTON, Items.DAYLIGHT_DETECTOR, Items.PAPER)) {
            player.getInventory().setItem(slot++, new ItemStack(item, 16));
        }
    }

    private static void fill(ServerLevel level, BlockPos pos, List<ItemStack> items) {
        if (!(level.getBlockEntity(pos) instanceof BarrelBlockEntity barrel)) return;
        for (int i = 0; i < Math.min(items.size(), barrel.getContainerSize()); i++) barrel.setItem(i, items.get(i));
    }

    private static BlockState desk(Direction facing, Piece... pieces) {
        BlockState state = AtRf.DESK.get().defaultBlockState().setValue(DeskBlock.FACING, facing);
        for (Piece piece : Piece.values()) state = state.setValue(piece.property, Arrays.asList(pieces).contains(piece));
        return state;
    }

    /** Fits cards into free slots. */
    private static void cards(DeskBlockEntity desk, Part... cards) {
        for (Part card : cards) {
            for (Slot slot : desk.slots()) {
                if (slot.kind != Part.Kind.CARD || !desk.part(slot).isEmpty()) continue;
                desk.setPart(slot, AtRf.stack(card));
                break;
            }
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
                "AT/RF test bench\n\nIn front of you: a setup in one block, already plugged in.\n\nOn your left: the same pieces in blocks of their own, not plugged in.\n\nOn your right: a computer to open, barrels of parts and an empty case.\n\nBehind you: a laptop.",
                "Start it\n\n1. Click the power button on the case.\n\n2. Click the monitor or the keyboard to use it. Shift+Esc steps away.\n\n3. Sneak and click for the close-up screen.\n\nThe prompt takes about 20 seconds.",
                "Redstone\n\nWith a serial cable, click the port on the lamp, then the case. That is com1. Do the same for the port on the iron block, which gets com2. Then type:\n\ndriver install lamp\ndriver attach lamp com1\nlamp on",
                "driver install lever\ndriver attach lever com2\nlever\n\nPull the lever and run lever again.\n\nminestone-help lists the other commands. poweroff shuts down.",
                "Plug in the setup on your left\n\nDisplay cable: click the monitor, then the case.\n\nPeripheral cable: click the keyboard, then the case. The mouse works the same way.\n\nClick a plugged-in piece with the cable to unplug it.",
                "Open the case\n\n1. Click the lid near each screw with the screwdriver.\n\n2. Click the lid.\n\n3. Click a part with an empty hand to take it out. Click with a part to fit it.\n\nThe computer has to be off, and no monitor on top.",
                "The desktop\n\nThe computer starts to a desktop. Move the mouse over the monitor and double-click an icon.\n\nF10 goes to the command line, and exit comes back.\n\nFor Caves, fit the Obsidian 3D or the Rivet from the barrel first.",
                "The network\n\nWith a network cable, click the computer, then the hub beside it. Do the same with the server and the laptop. On the server type:\n\nfiles share\n\nThe others then see its files in the Network window.",
                "The phone\n\nThe computer on your left and the server have a modem. Join each to a jack with a phone cable. Click a jack for its number. Then type:\n\ndial NUMBER\nnetwork",
                "Laying cables\n\nA cable finds its own way over floors and walls.\n\nUse it in the air to lay it by hand: click one end, then points on walls and floors, then the other end. Sneak and click takes the last point away.",
                "Sound\n\nThe first computer has a sound card. Type:\n\nplay\nplay lantern",
                "The laptop\n\nClick it to open it, then click the power button beside the keyboard. Click the keys or the screen to use it. Click the edge of the screen to shut it.\n\nThe lever on its table brings redstone power, which charges it.",
                "Inside the laptop\n\n1. Shut it and click it with the screwdriver to turn it over.\n\n2. Loosen both screws of the cover and click the cover.\n\n3. Swap memory and disk by hand. The battery lifts right out.",
                "Aim a monitor\n\nA monitor looks at you when you place it, in 16 directions like a sign. That also works on top of a computer.",
                "Build your own\n\nOpen the empty case behind the barrels. It takes a motherboard, a power supply, a processor for its socket, memory and a hard disk. A graphics card holds the display port.\n\nBrand name boards only work in their own cases.",
                "Install Minestone\n\nClick the drive in the front with the install disc and start the computer. Setup asks for the disk, the type and a name.\n\nThen type package list, service list or system.\n\nClick the drive with an empty hand to eject.",
                "Radio\n\nBehind the laptop stand two radio stations. Switch both radios on with the button at their top left.\n\nClick a teletype and type. The other one prints it.\n\nThe old radio in the middle hears both. Its left knob is the switch.",
                "Tuning\n\nRadios hear each other on the same frequency and mode. Click the left or right half of the big knob, or sneak and click for the close-up with all signals nearby.\n\nHigh antennas reach farther, and a beam where it points.",
                "Antennas\n\nEvery antenna has frequencies it is made for. Point at one in your inventory to see them.\n\nClick the side of a block to hang one on a wall. Click a telescoping one to pull it out, sneak and click to push it in.",
                "Between radio and antenna\n\nThe Kenwoodland boxes go in the antenna cable: an amplifier, a tuner that makes a wrong antenna fit, and a switch for three antennas.\n\nThe Kenwoodland paddle sends Morse: left half for dots, right half for dashes.",
                "Unplugging\n\nLook at the plug of a cable and click it. You then hold that end and can plug it in somewhere else.\n\nSneak and click takes the whole cable.",
                "Microphone\n\nThe microphone beside the teletype is joined to the left radio, and is off. Click it, switch both radios on, and play a note block or a jukebox near it.\n\nThe radio sends while there is something to hear.",
                "Photos\n\nThe camera is in the barrel. Lay a photo on the fax and it goes out as sound, for about 20 seconds.\n\nThe teletype on the other side prints nonsense while it hears a photo. So did real ones.",
                "Computers and radio\n\nFit a SkyLink radio card, or join the TNC-1200 to a serial port. Then an audio cable to a radio, and type:\n\nradio\nradio screen\nradio say Hello\nradio network on",
                "Printer\n\nThe Xerocks beside the first computer is plugged into com4. Click it with paper. Then type:\n\nminestone-help | print -\nprint photo.png\n\nClick it with an empty hand to take a page.",
                "Spectrum analyzer\n\nThe Pickaxe 8591 beside the television only needs an antenna. The knob moves along the air, the two keys below it zoom, and the blue one is the switch.\n\nClick its screen for the close-up. Hold keeps the strongest there was.",
                "Your own files\n\nThe barrel behind the laptop has a USB drive, a CD, a floppy disc and its drive. Use a disc in the air to put files from your real computer on it.\n\nThen click the front of the computer with it. The files are in /drives, or behind Drives in Files.",
                "USB receiver\n\nThe small Redstone Shack box needs no radio, only an antenna, and a USB cable to a computer. The one beside the laptop is plugged in.\n\nradio scan\nlists all that is on the air.\nradio screen\nshows it. Click a signal to hear it.",
                "Television\n\nThe station is behind the spare setup. Switch the transmitter on at its left, then the television beside the laptop.\n\nClick the camera to aim it where you look, sneak and click to zoom. The buttons on the right of the television change channel and volume.",
                "Filming\n\nThe camcorder is in the barrel behind the laptop. Use it and what you see goes out on channel 3. It doesn't reach far.\n\nOn a computer with the WinTV card or the USB receiver, open Television or type tv.",
                "The server\n\nIt stands past the lamp and is already plugged in. The first start sets it up with its services running.\n\nIts disks sit in the front. Switch it off, then click one to slide it out, or an empty bay with a disk to slide it in.",
                "Second disk\n\nFit one from the barrel, start the computer and type:\n\ndisk list\ndisk format\n\nIt then opens at /disk1 or /disk2, by its number.\n\nPieces can share a block: click a computer with a monitor, keyboard or mouse in hand."
        ).map(text -> Filterable.passThrough((Component) Component.literal(text))).toList();
        book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough("AT/RF test bench"), "Kompsos", 0, pages, true));
        return book;
    }
}
