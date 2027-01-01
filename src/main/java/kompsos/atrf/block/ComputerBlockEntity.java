package kompsos.atrf.block;

import it.unimi.dsi.fastutil.longs.LongSet;
import kompsos.atrf.AtRf;
import kompsos.atrf.api.ComputerAddon;
import kompsos.atrf.net.MousePayload;
import kompsos.atrf.net.PicturePayload;
import kompsos.atrf.net.ScreenPayload;
import kompsos.atrf.vm.TvCard;
import kompsos.atrf.vm.SoundCard;
import kompsos.atrf.radio.Picture;
import kompsos.atrf.radio.Frame;
import kompsos.atrf.vm.Gpu;
import kompsos.atrf.vm.Machine;
import kompsos.atrf.vm.MachineSpec;
import kompsos.atrf.radio.Air;
import kompsos.atrf.vm.Nic;
import kompsos.atrf.vm.RadioCard;
import kompsos.atrf.vm.Part;
import kompsos.atrf.vm.Ports;
import kompsos.atrf.vm.Terminal;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Everything a block with a computer in it has: parts, cables, the running machine and its screen. */
public abstract class ComputerBlockEntity extends CabledBlockEntity implements ChunkKeeper.Keeper {
    /** Cable numbers after the four com ports. */
    public static final int DISPLAY = Ports.COUNT, KEYBOARD = DISPLAY + 1, MOUSE = DISPLAY + 2, NETWORK = DISPLAY + 3, PHONE = DISPLAY + 4, AUDIO = DISPLAY + 5, USB = DISPLAY + 6, ANTENNA = DISPLAY + 7, VIDEO = DISPLAY + 8, USB2 = DISPLAY + 9, CABLES = DISPLAY + 10;
    public static final int LID_TICKS = 14, PART_TICKS = 14, SCREW_TICKS = 24, SCREWS = 2;
    /** Players further away than this don't get screen updates. */
    private static final double VIEW_DISTANCE = 48;
    private static final int SCREEN_INTERVAL = 2, NETWORK_INTERVAL = 10;
    /** Players further away than this don't hear the sound card. */
    private static final double HEARING_DISTANCE = 24;

    NonNullList<ItemStack> parts;
    final boolean[] screwOut = new boolean[SCREWS];
    boolean lidOpen;

    // Server
    Ports ports = new Ports();
    Machine machine;
    boolean refit = true;
    private Set<UUID> viewers = new HashSet<>();
    private int lastPointer = -1;
    long lastDiskAccesses, lidMoved = -LONG_AGO;
    private boolean diskBusy;

    /** The player who did something here last, whose hands are drawn doing it. */
    public int worker = -1;

    // Client
    public final ScreenState screen = new ScreenState();
    /** Ticks the picture of the monitor or laptop here has been on, or off when {@link #lit} is false. For animations. */
    public int tubeTicks = LONG_AGO;
    public boolean lit;
    public int buttonTicks = LONG_AGO, lidTicks = LONG_AGO;
    /** Ticks since each part was moved and each screw was turned. */
    public final int[] screwTicks = longAgo(SCREWS);
    public final int[] partTicks;
    /** Parts that are on their way out. */
    public final ItemStack[] leaving;
    private boolean loaded;
    /** Ticks since each hand pressed a key, since anything here was typed, and since the player began to. */
    public final int[] keyTicks = longAgo(2);
    public final char[] keys = new char[2];
    public int typeTicks = LONG_AGO, typeFor = LONG_AGO, mouseTicks = LONG_AGO, mouseFor = LONG_AGO;
    /** Without a new key or movement for this long, the hands go home. */
    public static final int HANDS_REST = 40;

    ComputerBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state, CABLES);
        lit = state.getValue(DeskBlock.LIT);
        partTicks = longAgo(allSlots().size());
        leaving = new ItemStack[allSlots().size()];
        Arrays.fill(leaving, ItemStack.EMPTY);
        parts = NonNullList.withSize(allSlots().size(), ItemStack.EMPTY);
    }

    // ---------------------------------------------------------------- what kind of computer this is

    public abstract MachineSpec.Model model();

    /** Where parts go in this computer. */
    public abstract List<Slot> slots();

    /** The slots of every computer that can stand in this block. */
    List<Slot> allSlots() {
        return slots();
    }

    /** Whether this piece is here. A laptop counts as a {@link Piece#CASE}. */
    public abstract boolean has(Piece piece);

    /** What makes the picture, or null. */
    public abstract Part video();

    abstract boolean hasPower();

    /** The case, or null when there is no choice. */
    MachineSpec.Chassis chassis() {
        return null;
    }

    /** Why this part can't go in here, as the end of a message key, or null when it can. */
    String refuses(Part part) {
        return slots().stream().anyMatch(slot -> slot.fits(part)) ? null : "wrong_size";
    }

    /** The slot of the disc drive. */
    public final Slot discSlot() {
        return model().portable() ? Slot.LAPTOP_DISC : Slot.DISC;
    }

    /** The slot of the USB socket for drives. */
    public final Slot usbSlot() {
        return model().portable() ? Slot.LAPTOP_USB : Slot.USB;
    }

    /** Where the keyboard is, or null when there is none. */
    public abstract BlockPos keyboardAt();

    /** Where the mouse of this computer is, or null when it has none. */
    public abstract BlockPos mouseAt();

    /** Keys pressed on the keyboard in this space. */
    public abstract void typeOnKeyboard(byte[] keys);

    /** The block that shows the picture of this computer, or null. */
    public abstract ComputerBlockEntity shownOn();

    /** Where a cable leaves the back, in model units. */
    public abstract Vec3 socket(int cable);

    /** Whether a card for this is fitted or built in. */
    public final boolean hasCard(Part.Role role) {
        return cardSlot(role) != null || model().cards().stream().anyMatch(card -> card.role == role);
    }

    /** The slot with the card for something, or null. */
    public final Slot cardSlot(Part.Role role) {
        for (Slot slot : slots()) if (slot.kind == Part.Kind.CARD && PartItem.of(part(slot)) instanceof Part part && part.role == role) return slot;
        return null;
    }

    /** The cable that is plugged into a card, or -1. */
    final int cableOf(Slot slot) {
        final Part part = PartItem.of(part(slot));
        if (part == null || slot.kind != Part.Kind.CARD || cardSlot(part.role) != slot) return -1;
        final int cable = switch (part.role) {
            case VIDEO -> DISPLAY;
            case NETWORK -> NETWORK;
            case MODEM -> PHONE;
            case RADIO -> AUDIO;
            case TV -> cables[ANTENNA] != null ? ANTENNA : VIDEO;
            default -> -1;
        };
        return cable < 0 || cables[cable] == null ? -1 : cable;
    }

    /** Counts the ticks of movements that only one kind of computer has. */
    void animate() {}

    /** Starts the movements that a change of the block calls for. */
    void notice(BlockState state) {
        final boolean now = state.getValue(DeskBlock.LIT);
        if (now != lit) tubeTicks = 0;
        lit = now;
    }

    /** Runs as soon as the change arrives. A tick later would be too late, because the end of the movement would show until then. */
    @Override
    @SuppressWarnings("deprecation")
    public void setBlockState(BlockState state) {
        super.setBlockState(state);
        if (level != null && level.isClientSide) notice(state);
    }

    /** The monitor or serial port on the other end of the display cable, or null when it isn't there. */
    ComputerBlockEntity externalMonitor() {
        final BlockPos at = cable(DISPLAY);
        return at != null && level.isLoaded(at) && Spot.at(level, at) instanceof ComputerBlockEntity desk && desk.has(Piece.MONITOR) ? desk : null;
    }

    /** How it was when it was picked up, as flags on the item. */
    public static final int LID = 1, SCREW = 2, SCREEN = 8, FLIPPED = 16;

    int look() {
        return (lidOpen ? LID : 0) | (screwOut[0] ? SCREW : 0) | (screwOut[1] ? SCREW << 1 : 0);
    }

    /** The parts and the condition of this computer on an item. */
    ItemStack pack(ItemStack stack) {
        stack.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(parts));
        stack.set(AtRf.LOOK, look());
        return stack;
    }

    /** Takes over the condition of an item without being in a world, so that the item can be drawn. */
    public void showItem(ItemStack stack) {
        final int look = stack.getOrDefault(AtRf.LOOK, 0);
        final ItemContainerContents inside = stack.get(DataComponents.CONTAINER);
        if (inside != null) {
            parts = NonNullList.withSize(allSlots().size(), ItemStack.EMPTY);
            inside.copyInto(parts);
            if (!stack.has(AtRf.LOOK)) upgrade();
        }
        lidOpen = (look & LID) != 0;
        for (int i = 0; i < SCREWS; i++) screwOut[i] = (look & SCREW << i) != 0;
    }

    /** Puts the parts of an item in, or factory parts when it is new. */
    void fill(ItemStack stack, NonNullList<ItemStack> factory) {
        final int look = stack.getOrDefault(AtRf.LOOK, 0);
        final ItemContainerContents inside = stack.get(DataComponents.CONTAINER);
        parts = factory;
        if (inside != null) {
            parts = NonNullList.withSize(allSlots().size(), ItemStack.EMPTY);
            inside.copyInto(parts);
        }
        lidOpen = (look & LID) != 0;
        for (int i = 0; i < SCREWS; i++) screwOut[i] = (look & SCREW << i) != 0;
        refit = true;
    }

    private static int[] longAgo(int count) {
        final int[] ticks = new int[count];
        Arrays.fill(ticks, LONG_AGO);
        return ticks;
    }

    boolean hasUsedDisk() {
        return parts.stream().anyMatch(stack -> stack.has(AtRf.DISK) || stack.has(AtRf.MEDIUM));
    }

    // ---------------------------------------------------------------- parts

    public ItemStack part(Slot slot) {
        return parts.get(slot.index);
    }

    public boolean lidOpen() {
        return lidOpen;
    }

    public boolean screwOut(int screw) {
        return screwOut[screw];
    }

    public boolean screwsOut() {
        return screwOut[0] && screwOut[1];
    }

    /** Tells the players around whose hands are at work. */
    void by(Player player) {
        if (worker == player.getId()) return;
        worker = player.getId();
        changed();
    }

    public void turnScrew(int screw) {
        screwOut[screw] = !screwOut[screw];
        changed();
    }

    public void moveLid() {
        lidOpen = !lidOpen;
        lidMoved = level.getGameTime();
        sound(lidOpen ? SoundEvents.IRON_TRAPDOOR_OPEN : SoundEvents.IRON_TRAPDOOR_CLOSE, 0.5F, 1.5F);
        changed();
    }

    public void setPart(Slot slot, ItemStack stack) {
        parts.set(slot.index, stack);
        if (!slot.outside()) refit = true; // The drives notice what is in them by themselves, also when the computer is on.
        else loadDrives();
        changed();
    }

    /** Tells the machine what is in its drives now. */
    private void loadDrives() {
        final ItemStack disc = part(discSlot()), usb = part(usbSlot());
        final boolean blank = Media.holdsFiles(disc) && !disc.has(AtRf.MEDIUM) || Media.holdsFiles(usb) && !usb.has(AtRf.MEDIUM);
        ports.cd = Media.of(level.getServer(), disc);
        ports.usb = Media.of(level.getServer(), usb);
        ports.usbName = usb.isEmpty() ? "none" : ((PartItem) usb.getItem()).label();
        if (blank) setChanged();
        if (machine != null) machine.setDisc(PartItem.of(disc) == Part.MINESTONE_DISC ? Computers.file(level.getServer(), Machine.discFile()) : null);
    }

    boolean discInUse() {
        return machine != null && machine.discInUse();
    }

    /** Puts a disc or a USB drive in from outside, or takes it out when the stack is empty. */
    ItemInteractionResult useDrive(Slot slot, ItemStack stack, Player player) {
        final String socket = slot == usbSlot() ? "usb_" : "drive_";
        if (part(slot).isEmpty() == stack.isEmpty()) return DeskBlock.say(player, socket + (stack.isEmpty() ? "empty" : "full"));
        if (stack.isEmpty()) {
            if (slot == discSlot() && discInUse()) return DeskBlock.say(player, "disc_in_use");
            DeskBlock.handOver(player, takePart(slot));
        } else {
            setPart(slot, stack.copyWithCount(1));
            if (part(slot).has(AtRf.MEDIUM)) stack.shrink(1); // Also in creative, so that no two hold the same files.
            else stack.consume(1, player);
            DeskBlock.told(player, "fitted", part(slot));
        }
        return ItemInteractionResult.CONSUME;
    }

    /** Takes a part out. */
    ItemStack takePart(Slot slot) {
        final ItemStack stack = part(slot);
        setPart(slot, ItemStack.EMPTY);
        if (stack.has(AtRf.DISK)) Computers.release(this); // The rest is claimed again right away.
        if (slot.bay()) sound(SoundEvents.IRON_DOOR_OPEN, 0.3F, 2);
        if (slot.outside()) sound(SoundEvents.UI_STONECUTTER_TAKE_RESULT, 0.3F, 1.8F);
        return stack;
    }

    /** Fits the machine with the parts that are in the case. Returns false while a disk is still being closed. */
    private boolean assemble(Level level) {
        Part cpu = model().cpu(), video = model().video(), power = null;
        final List<Part> ram = new ArrayList<>();
        final List<Part> cards = new ArrayList<>(model().cards());
        final List<MachineSpec.Disk> disks = new ArrayList<>();
        boolean ready = true;
        for (Slot slot : slots()) {
            final ItemStack stack = part(slot);
            final Part part = PartItem.of(stack);
            if (part == null) continue;
            switch (slot.kind) {
                case CPU -> cpu = part;
                case RAM -> ram.add(part);
                case CARD -> {
                    if (part.role != Part.Role.VIDEO) cards.add(part);
                    else if (video == null) video = part;
                }
                case DISK -> {
                    final UUID disk = Computers.claim(stack.get(AtRf.DISK), this);
                    if (!disk.equals(stack.set(AtRf.DISK, disk))) setChanged();
                    ready &= !Computers.isClosing(disk);
                    disks.add(new MachineSpec.Disk(part, Computers.diskImage(level.getServer(), disk), stack.has(AtRf.WITH_SYSTEM)));
                }
                case POWER -> power = part;
                case BATTERY, BOARD, DISC, USB, FLOPPY -> {}
            }
        }
        if (!ready) return false;
        final MachineSpec spec = new MachineSpec(model(), chassis(), power, cpu, ram, disks, video, cards);
        if (machine == null) {
            if (addons.isEmpty()) for (ComputerAddon addon : ComputerAddon.ALL) addons.add(addon.create(site));
            final List<ComputerAddon.Device> all = addons;
            machine = new Machine(spec, ports, files -> all.forEach(addon -> addon.files(files)));
        }
        else machine.fit(spec);
        loadDrives();
        refit = false;
        return true;
    }

    // ---------------------------------------------------------------- server

    @Override
    public LongSet chunks() {
        return isOn() ? chunksToAntenna() : LongSet.of();
    }

    /** Runs the computer for one tick. Returns false while it isn't ready. */
    boolean run(BlockState state) {
        checkCables();
        if (isOn() && !(this instanceof HeldLaptop)) ChunkKeeper.look(this); // The player who holds a laptop keeps the chunk.
        if (level.getGameTime() % NETWORK_INTERVAL == 0) joinNetwork();
        if (refit && (machine == null || !machine.isOn())) {
            final boolean restart = machine == null && (startWhenReady || state.getValue(DeskBlock.ON)); // It was on when the world closed.
            if (!assemble(level)) return false;
            startWhenReady = false;
            if (restart && hasPower()) machine.switchOn();
        }
        if (machine == null) return false;
        machine.tick();
        updatePorts(level);
        ports.modem.tick(JackBlockEntity::modem);
        runRadio();
        runTv();
        runPrinter();
        for (ComputerAddon.Device addon : addons) addon.tick();
        sendSound();
        if (machine.terminal().takeBells() > 0) sound(SoundEvents.NOTE_BLOCK_BIT.value(), 0.35F, 1.4F);
        if (level.getGameTime() % SCREEN_INTERVAL == 0) sendScreen(level, worldPosition, place());
        return true;
    }

    boolean isOn() {
        return machine != null ? machine.isOn() : getBlockState().getValue(DeskBlock.ON);
    }

    /** Finds out which computers are on the same wires. */
    private void joinNetwork() {
        ports.networkCable = cables[NETWORK] != null;
        ports.network.join(cables[NETWORK] == null ? List.of() : network());
        final int here = worldPosition.hashCode() * 0x9E3779B1 ^ level.dimension().location().hashCode();
        final String place = (here >>> 16 & 0xFF) % 254 + 1 + "." + ((here >>> 24) % 254 + 1);
        ports.network.address = "10.0." + place;
        ports.modem.address = "10.1." + place;
        ports.radio.address = "10.2." + place;
        ports.modem.number = cables[PHONE] != null && level.isLoaded(cables[PHONE]) && Spot.at(level, cables[PHONE]) instanceof JackBlockEntity jack ? jack.number() : null;
    }

    @Override
    Nic nic() {
        return ports.network;
    }

    /** The first printer on a serial cable gets everything. */
    private void runPrinter() {
        PrinterBlockEntity printer = null;
        for (int i = 0; i < Ports.COUNT && printer == null; i++) if (cables[i] != null && level.isLoaded(cables[i]) && Spot.at(level, cables[i]) instanceof PrinterBlockEntity box) printer = box;
        if (printer == null) ports.printer.fitted = ports.printer.busy = false;
        else printer.serve(ports.printer);
    }

    private void sendSound() {
        final byte[] sound = machine.sound();
        if (sound == null) return;
        Microphones.speak(level, worldPosition, place(), HEARING_DISTANCE, sound);
    }

    /** Where it is right now. A laptop in someone's hands has a position that is only its name. */
    BlockPos place() {
        return worldPosition;
    }

    final Set<UUID> viewers() {
        return viewers;
    }

    final void forgetViewers() {
        viewers = new HashSet<>();
    }

    /** Whether anyone could see its screen. */
    boolean seen() {
        return true;
    }

    /** A player who came near gets the whole screen next. */
    void meet(ServerPlayer player) {}

    private void sendScreen(Level level, BlockPos pos, BlockPos place) {
        final boolean busy = machine.diskAccesses() != lastDiskAccesses;
        lastDiskAccesses = machine.diskAccesses();
        final boolean lightChanged = busy != diskBusy;
        diskBusy = busy;

        Terminal.Update update = machine.terminal().poll();
        if (update == null && lightChanged) update = machine.terminal().none();
        final Gpu.Frame frame = machine.takeFrame();
        final PicturePayload picture = frame != null || machine.pointer() != lastPointer ? new PicturePayload(pos, machine.pointer(), frame) : null;
        lastPointer = machine.pointer();
        ScreenPayload changes = null, everything = null;
        final Set<UUID> present = new HashSet<>();
        for (ServerPlayer player : ((ServerLevel) level).getChunkSource().chunkMap.getPlayers(new ChunkPos(place), false)) {
            if (!seen() || player.distanceToSqr(place.getCenter()) > VIEW_DISTANCE * VIEW_DISTANCE) continue;
            present.add(player.getUUID());
            if (!viewers.contains(player.getUUID())) { // Just arrived, so they need the whole screen.
                meet(player);
                if (everything == null) everything = ScreenPayload.of(pos, machine.terminal().full(), busy);
                PacketDistributor.sendToPlayer(player, everything);
                if (machine.graphics()) machine.wantFullFrame();
            } else if (update != null) {
                if (changes == null) changes = ScreenPayload.of(pos, update, busy);
                PacketDistributor.sendToPlayer(player, changes);
            }
            if (picture != null) PacketDistributor.sendToPlayer(player, picture);
        }
        viewers = present;
    }

    /** The mouse may be plugged into another block than the one that a player clicked. */
    public void moveMouse(MousePayload p) {
        final ComputerBlockEntity computer = this instanceof DeskBlockEntity desk ? desk.computerOf(Piece.MOUSE) : this;
        if (computer != null && computer.machine != null) computer.machine.mouse(p.x(), p.y(), p.buttons(), p.wheel());
    }

    private void updatePorts(Level level) {
        ports.keyboard = model().portable() || cables[KEYBOARD] != null;
        ports.mouse = model().portable() || cables[MOUSE] != null;
        final FloppyDriveBlockEntity drive = usb(FloppyDriveBlockEntity.class);
        ports.floppy = drive == null ? null : drive.medium();
        ports.floppyName = drive == null ? "none" : "Verbatlith Slab floppy drive";
        for (int i = 0; i < Ports.COUNT; i++) {
            final BlockPos at = cables[i];
            if (at == null) {
                ports.setDevice(i, null);
                ports.setIn(i, 0);
                continue;
            }
            if (!level.isLoaded(at)) continue;
            final BlockState port = Spot.state(level, at);
            if (!(port.getBlock() instanceof SerialPortBlock)) continue;
            final BlockPos behind = SerialPortBlock.device(level, at, port);
            if (!level.isLoaded(behind)) continue; // Looking at it would load the next chunk, in every tick.
            ports.setDevice(i, BuiltInRegistries.BLOCK.getKey(Spot.state(level, behind).getBlock()).toString());
            ports.setIn(i, SerialPortBlock.read(level, at, port));
            SerialPortBlock.drive(level, at, port, ports.out(i));
        }
    }

    private boolean startWhenReady;
    private List<ComputerAddon.Device> addons = new ArrayList<>();
    private Site site = new Site(this);

    /** Goes on with the machine of another one, which has the same parts, while that runs: a laptop from someone's hands was put down. */
    final void takeOver(ComputerBlockEntity from) {
        if (from.machine == null || from.refit) return;
        ports = from.ports;
        machine = from.machine;
        addons = from.addons;
        site = from.site;
        site.computer = this;
        refit = false;
        from.machine = null;
        from.ports = new Ports();
        from.addons = new ArrayList<>();
        from.site = new Site(from);
        Computers.move(from, this);
    }

    /** What other mods see of this computer. */
    private static final class Site implements ComputerAddon.Computer {
        private ComputerBlockEntity computer;

        Site(ComputerBlockEntity computer) {
            this.computer = computer;
        }

        @Override
        public ServerLevel level() {
            return (ServerLevel) computer.level;
        }

        @Override
        public BlockPos pos() {
            return computer.place();
        }

        @Override
        public boolean on() {
            return computer.isOn();
        }

        @Override
        public MachineSpec spec() {
            return computer.machine.spec();
        }

        @Override
        public BlockPos device(int port) {
            final BlockPos at = computer.cables[port];
            if (at == null || !computer.level.isLoaded(at)) return null;
            final BlockState state = Spot.state(computer.level, at);
            return state.getBlock() instanceof SerialPortBlock ? SerialPortBlock.device(computer.level, at, state) : null;
        }

        @Override
        public int ports() {
            return Math.min(Ports.COUNT, computer.model().serialPorts());
        }

        @Override
        public ItemStack usb() {
            return computer.part(computer.usbSlot());
        }
    }

    /** Presses the power button. */
    public void pressPower() {
        sound(SoundEvents.STONE_BUTTON_CLICK_ON, 0.5F, 1.3F);
        event(0, 0);
        if (machine == null) startWhenReady = !startWhenReady; // Its disk is still being closed after a move.
        else if (machine.isOn()) machine.switchOff();
        else if (hasPower() && !refit) machine.switchOn();
    }

    /** Starts a movement for everyone around. */
    void event(int id, int param) {
        if (Spot.home(this) == null) level.blockEvent(worldPosition, getBlockState().getBlock(), id, param);
        else if (triggerEvent(id, param) && level instanceof ServerLevel here) // The block there is another one, which doesn't know this.
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayersNear(here, null, worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5, 64, new kompsos.atrf.net.HeldActPayload(worldPosition, id, param));
    }

    @Override
    public boolean triggerEvent(int id, int param) {
        switch (id) {
            case 0 -> buttonTicks = 0;
            case 1 -> {
                if (!level.isClientSide) return true;
                if (typeTicks > HANDS_REST) typeFor = 0;
                typeTicks = 0;
                final int hand = Keyboard.hand((char) param);
                keys[hand] = (char) param;
                keyTicks[hand] = 0;
                click(level, place().getCenter(), SoundEvents.BAMBOO_WOOD_BUTTON_CLICK_ON, 0.12F, (param == '\r' || param == ' ' ? 1.3F : 1.7F) + level.random.nextFloat() * 0.15F);
            }
            case 2 -> {
                if (mouseTicks > HANDS_REST) mouseFor = 0;
                mouseTicks = 0;
            }
            default -> {
                return super.triggerEvent(id, param);
            }
        }
        return true;
    }

    private long lastKey, lastMouse;

    /** Lets everyone around see that a player uses the keyboard (1) or the mouse (2) here. */
    public void touched(Player player, int what, int param) {
        final long now = level.getGameTime();
        if (what == 1 ? now == lastKey : now < lastMouse + 5) return;
        if (what == 1) lastKey = now;
        else lastMouse = now;
        by(player);
        event(what, param);
    }

    void sound(SoundEvent sound, float volume, float pitch) {
        level.playSound(null, place(), sound, SoundSource.BLOCKS, volume, pitch);
    }

    // ---------------------------------------------------------------- cables

    @Override
    public CableItem.Kind kindOf(int cable) {
        return cable < DISPLAY ? CableItem.Kind.SERIAL : cable == DISPLAY ? CableItem.Kind.DISPLAY : cable == NETWORK ? CableItem.Kind.NETWORK : cable == PHONE ? CableItem.Kind.PHONE : cable == AUDIO ? CableItem.Kind.AUDIO : cable == USB || cable == USB2 ? CableItem.Kind.USB : cable == ANTENNA ? CableItem.Kind.ANTENNA : cable == VIDEO ? CableItem.Kind.VIDEO : CableItem.Kind.PERIPHERAL;
    }

    @Override
    CableRoute.Plug ownPlug(int cable) {
        final Direction facing = getBlockState().getValue(DeskBlock.FACING);
        final Vec3 socket = socket(cable);
        return new CableRoute.Plug(DeskBlock.toWorld(facing, socket.x, socket.y, socket.z).add(Vec3.atLowerCornerOf(worldPosition)), Vec3.atLowerCornerOf(facing.getOpposite().getNormal()));
    }

    @Override
    CableRoute.Plug otherEnd(int cable, BlockPos at) {
        return end(level, at, pieceOn(cable));
    }

    /** The socket of a monitor, a keyboard or a mouse, or without a piece that of a serial port or a phone jack. Null when it isn't there. */
    static CableRoute.Plug end(net.minecraft.world.level.Level level, BlockPos at, Piece piece) {
        return Spot.out(Spot.at(level, at), ownEnd(level, at, piece));
    }

    private static CableRoute.Plug ownEnd(net.minecraft.world.level.Level level, BlockPos at, Piece piece) {
        final BlockState other = Spot.state(level, at);
        final Vec3 corner = Vec3.atLowerCornerOf(at);
        if (piece == null) {
            if (other.getBlock() instanceof SerialPortBlock) return SerialPortBlock.fit(level, at, other).plug(other.getValue(SerialPortBlock.FACING), corner);
            if (!(other.getBlock() instanceof JackBlock)) return null;
            final Vec3 way = Vec3.atLowerCornerOf(other.getValue(JackBlock.FACING).getNormal());
            return new CableRoute.Plug(corner.add(0.5, 0.5, 0.5).add(way.scale(-6.5 / 16)), way);
        }
        if (!(other.getBlock() instanceof DeskBlock) || !piece.in(other)) return null;
        final Direction facing = other.getValue(DeskBlock.FACING);
        final Monitor monitor = Spot.at(level, at) instanceof DeskBlockEntity desk ? desk.monitor() : Monitor.VIEWSCULK_14;
        final AABB box = piece.box(other, monitor);
        if (piece != Piece.MONITOR) return new CableRoute.Plug(corner.add(DeskBlock.toWorld(facing, box.getCenter().x, 0.5, box.maxZ)), Vec3.atLowerCornerOf(facing.getOpposite().getNormal()));
        final int turn = Spot.at(level, at) instanceof DeskBlockEntity desk ? desk.turn() : 0;
        final Vec3 plug = Piece.fromMonitor(other, turn, new Vec3(8, box.minY + 3, monitor.plug)), behind = Piece.fromMonitor(other, turn, new Vec3(8, box.minY + 3, monitor.plug + 16));
        final Vec3 socket = DeskBlock.toWorld(facing, plug.x, plug.y, plug.z);
        return new CableRoute.Plug(corner.add(socket), DeskBlock.toWorld(facing, behind.x, behind.y, behind.z).subtract(socket));
    }

    /** The piece on the other end of a cable, or null when that isn't one. */
    public static Piece pieceOn(int cable) {
        return cable < DISPLAY || cable > MOUSE ? null : Piece.values()[Piece.MONITOR.ordinal() + cable - DISPLAY];
    }

    /** The first free port for a cable, or -1. */
    int freePort(CableItem.Kind kind, Piece other) {
        if (model() == MachineSpec.Model.NONE) return -1;
        if (kind == CableItem.Kind.SERIAL) {
            for (int i = 0; i < model().serialPorts(); i++) if (cables[i] == null) return i;
            return -1;
        }
        if (kind == CableItem.Kind.NETWORK || kind == CableItem.Kind.PHONE || kind == CableItem.Kind.AUDIO || kind == CableItem.Kind.USB || kind == CableItem.Kind.ANTENNA || kind == CableItem.Kind.VIDEO) {
            final int port = kind == CableItem.Kind.PHONE ? PHONE : kind == CableItem.Kind.AUDIO ? AUDIO : kind == CableItem.Kind.USB ? USB : kind == CableItem.Kind.ANTENNA ? ANTENNA : kind == CableItem.Kind.VIDEO ? VIDEO : NETWORK;
            return cables[port] == null ? port : port == USB && cables[USB2] == null ? USB2 : -1;
        }
        if (model().portable() && kind == CableItem.Kind.PERIPHERAL && (cables[KEYBOARD] != null || cables[MOUSE] != null)) return -1; // They share one port.
        final int port = DISPLAY + other.ordinal() - Piece.MONITOR.ordinal();
        return cables[port] == null ? port : -1;
    }

    @Override
    int freeSocket(CableItem.Kind kind) {
        if (kind == CableItem.Kind.SERIAL) return freePort(kind, null);
        return kind == CableItem.Kind.NETWORK && !hasCard(Part.Role.NETWORK) || kind == CableItem.Kind.AUDIO && !hasCard(Part.Role.RADIO) || (kind == CableItem.Kind.ANTENNA || kind == CableItem.Kind.VIDEO) && !hasCard(Part.Role.TV) ? -1 : super.freeSocket(kind);
    }

    @Override
    Air.Burst audioOut(long tick) {
        return radioOut.at(tick - 1);
    }

    private final Random noise = new Random();
    private final SoundCard.Packer tvSpeaker = new SoundCard.Packer();
    private Frame screenshot;
    private long screenshotAt = -100;

    /** What is on the screen, for a video cable on the TV card. */
    @Override
    Frame videoOut() {
        if (machine == null || !hasCard(Part.Role.TV)) return null;
        final long now = level.getGameTime();
        if (now - screenshotAt >= 4) {
            screenshotAt = now;
            final Picture picture = machine.screenshot();
            if (picture == null) screenshot = null;
            else if (screenshot == null || !screenshot.picture.equals(picture)) screenshot = new Frame(picture);
        }
        return screenshot;
    }

    /** The first thing of a kind on a USB cable, or null. */
    private <T> T usb(Class<T> kind) {
        for (int cable : new int[]{USB, USB2}) {
            if (cables[cable] != null && level.isLoaded(cables[cable]) && kind.isInstance(Spot.at(level, cables[cable]))) return kind.cast(Spot.at(level, cables[cable]));
        }
        return null;
    }

    /** Decibels of the stub antenna of a stick, compared to a whip: a signal is heard over a quarter of the way. */
    private static final double STUB = -12;
    /** How many blocks away the small speaker of a stick is heard, which also works without a sound card. */
    private static final double STICK_REACH = 8;
    private StickTuner stick;

    /** The receiver in the USB socket. It remembers its station on the item. */
    private final class StickTuner extends SdrTuner {
        private final ItemStack item;

        StickTuner(ItemStack item) {
            super(1024, STICK_REACH);
            this.item = item;
            load(item.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag());
        }

        @Override
        Level level() {
            return level;
        }

        @Override
        Air.Antenna aerial() {
            return stub();
        }

        @Override
        void changed() {
            CustomData.update(DataComponents.CUSTOM_DATA, item, this::save);
            setChanged();
        }
    }

    private Air.Antenna stub() {
        final Vec3 at = place().getCenter();
        return new Air.Antenna(level, at.x, at.y, at.z, STUB, Double.NaN);
    }

    /** Whether a stick of a kind is in the USB socket. */
    private boolean hasStick(Part.Role role) {
        final Part part = PartItem.of(part(usbSlot()));
        return part != null && part.role == role;
    }

    /** Lets the TV card work for one tick, or else the USB receiver, which gets television too, or the stick in the USB socket. */
    private void runTv() {
        final TvCard tv = ports.tv;
        final long now = level.getGameTime();
        final Part card = machine.spec().card(Part.Role.TV);
        final SdrBlockEntity sdr = card == null ? usb(SdrBlockEntity.class) : null;
        final boolean pocket = card == null && sdr == null && hasStick(Part.Role.TV);
        tv.kind = card != null ? card.label() : sdr != null ? "Redstone Shack SmartStone USB receiver" : pocket ? Part.HOPPERAUGE_POCKETTV.label() : "";
        final Feed feed = sdr == null && card != null ? Feed.from(level, worldPosition, cables[ANTENNA]) : null;
        final Air.Antenna antenna = pocket ? stub() : sdr != null ? sdr.ears() : feed != null ? feed.antenna() : card != null ? GearBlockEntity.bare(level, place().getCenter()) : null;
        final boolean in = card != null && cables[VIDEO] != null;
        final Frame direct = in && tv.wantsVideo() ? videoIn() : null;
        final short[] sound = tv.tick(now, antenna, in, direct, AntennaBlockEntity::loss, noise);
        if (sound != null && (pocket || hasCard(Part.Role.SOUND))) {
            Microphones.speak(level, worldPosition, place(), pocket ? STICK_REACH : HEARING_DISTANCE, tvSpeaker.pack(sound, 0.3));
        }
    }

    private final AudioLine radioOut = new AudioLine();

    /** Lets the radio card do its work for one tick, or else the USB receiver, the stick in the USB socket or the adapter box. A card without a cable steps back for them. */
    private void runRadio() {
        final RadioCard radio = ports.radio;
        final long now = level.getGameTime();
        CabledBlockEntity holder = null;
        int cable = AUDIO;
        final Part card = machine.spec().card(Part.Role.RADIO);
        final SdrBlockEntity sdr = card == null || cables[AUDIO] == null ? usb(SdrBlockEntity.class) : null;
        if (sdr != null) {
            radio.kind = "Redstone Shack SmartStone USB receiver";
            radio.fitted = true;
            radio.cable = true;
            radio.tick(now, sdr.tuner.receive(now, worldPosition, worldPosition, hasCard(Part.Role.SOUND)), sdr.tuner);
            return;
        }
        if ((card == null || cables[AUDIO] == null) && hasStick(Part.Role.RADIO)) {
            final ItemStack item = part(usbSlot());
            if (stick == null || stick.item != item) stick = new StickTuner(item);
            radio.kind = Part.NETHERELEC_PEBBLE.label();
            radio.fitted = radio.cable = true;
            radio.tick(now, stick.receive(now, worldPosition, place(), isOn()), stick);
            return;
        }
        stick = null;
        if (card != null) {
            holder = this;
            radio.kind = card.label();
        } else for (int i = 0; i < Ports.COUNT; i++) {
            if (cables[i] == null || !level.isLoaded(cables[i]) || !(Spot.at(level, cables[i]) instanceof AdapterBlockEntity box)) continue;
            holder = box;
            cable = AdapterBlockEntity.AUDIO;
            radio.kind = "Redstone Shack TNC-1200 radio adapter";
            break;
        }
        radio.fitted = holder != null;
        final BlockPos at = holder == null ? null : holder.cables[cable];
        radio.cable = at != null;
        final RadioCard.Tuner tuner = at != null && level.isLoaded(at) && Spot.at(level, at) instanceof RadioBlockEntity set && set.on() ? set : null;
        final Air.Burst out = radio.tick(now, at == null ? null : holder.audioIn(cable), tuner);
        if (out == null) return;
        if (holder instanceof AdapterBlockEntity box) box.out.send(now, out);
        else radioOut.send(now, out);
    }

    @Override
    void attach(int cable, BlockPos other) {
        super.attach(cable, other);
        final Piece piece = pieceOn(cable);
        if (Spot.at(level, other) instanceof SerialPortBlockEntity port) port.setComputer(worldPosition);
        else if (Spot.at(level, other) instanceof JackBlockEntity jack) jack.setComputer(worldPosition);
        else if (piece != null && Spot.at(level, other) instanceof DeskBlockEntity desk) {
            desk.hosts[piece.ordinal()] = worldPosition;
            desk.changed();
        }
    }

    /** Pulls out the cable of a serial port. Returns the index of the com port it was in, or -1. */
    int unplug(BlockPos port) {
        for (int i = 0; i < Ports.COUNT; i++) {
            if (!Spot.same(port, cables[i])) continue;
            unplug(i);
            return i;
        }
        return -1;
    }

    @Override
    boolean pull(int cable) {
        final boolean whole = super.pull(cable);
        if (cable < Ports.COUNT) {
            ports.setDevice(cable, null);
            ports.setIn(cable, 0);
            ports.setOut(cable, 0);
        } else if (cable == PHONE) {
            ports.modem.number = null;
            ports.modem.unplug();
        } else if (cable == NETWORK) joinNetwork();
        return whole;
    }

    @Override
    void detach(int cable, BlockPos at) {
        super.detach(cable, at);
        final Piece piece = pieceOn(cable);
        if (Spot.at(level, at) instanceof SerialPortBlockEntity port) {
            port.setComputer(null);
            SerialPortBlock.drive(level, at, Spot.state(level, at), 0);
        } else if (Spot.at(level, at) instanceof JackBlockEntity jack) jack.setComputer(null);
        else if (piece != null && Spot.at(level, at) instanceof DeskBlockEntity desk) {
            desk.hosts[piece.ordinal()] = null;
            desk.changed();
        }
    }

    @Override
    boolean connected(int cable, BlockPos at) {
        final Piece piece = pieceOn(cable);
        if (cable == NETWORK || cable == AUDIO || cable >= USB) return super.connected(cable, at);
        if (cable == PHONE) return Spot.at(level, at) instanceof JackBlockEntity jack && Spot.same(worldPosition, jack.computer());
        return piece == null ? Spot.at(level, at) instanceof SerialPortBlockEntity || super.connected(cable, at)
                : Spot.at(level, at) instanceof DeskBlockEntity desk && Spot.same(worldPosition, desk.host(piece)) && desk.has(piece);
    }

    CompletableFuture<Void> shutDown() {
        final Machine old = machine;
        machine = null;
        refit = true;
        viewers = new HashSet<>();
        return old == null ? CompletableFuture.completedFuture(null) : old.close();
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        if (level == null) return;
        if (level.isClientSide) screen.close();
        else Computers.release(this);
    }

    // ---------------------------------------------------------------- client

    static void clientTick(Level level, BlockPos pos, BlockState state, ComputerBlockEntity desk) {
        desk.tubeTicks++;
        desk.notice(state);
        desk.buttonTicks++;
        desk.lidTicks++;
        desk.typeTicks++;
        desk.typeFor++;
        desk.mouseTicks++;
        desk.mouseFor++;
        for (int i = 0; i < 2; i++) desk.keyTicks[i]++;
        for (int[] ticks : new int[][]{desk.partTicks, desk.screwTicks}) for (int i = 0; i < ticks.length; i++) ticks[i]++;
        desk.moveCables();
        desk.animate();
        final Vec3 at = desk.place().getCenter();
        for (int i = 0; i < SCREWS; i++) {
            if (desk.screwTicks[i] > 3 && desk.screwTicks[i] < SCREW_TICKS - 4 && desk.screwTicks[i] % 4 == 1) click(level, at, SoundEvents.CHAIN_STEP, 0.5F, 1.9F);
        }
        for (int i = 0; i < desk.partTicks.length; i++) {
            final boolean in = desk.leaving[i].isEmpty();
            if (desk.partTicks[i] == (in ? PART_TICKS - 2 : 1)) click(level, at, SoundEvents.LEVER_CLICK, 0.5F, in ? 1.9F : 1.3F);
        }
    }

    static void click(Level level, Vec3 at, SoundEvent sound, float volume, float pitch) {
        level.playLocalSound(at.x, at.y, at.z, sound, SoundSource.BLOCKS, volume, pitch, false);
    }

    private void animateFrom(NonNullList<ItemStack> oldParts, boolean oldLid, boolean[] oldScrews) {
        for (int i = 0; i < oldParts.size(); i++) {
            if (oldParts.get(i).getItem() == parts.get(i).getItem()) continue;
            leaving[i] = parts.get(i).isEmpty() ? oldParts.get(i) : ItemStack.EMPTY;
            partTicks[i] = 0;
        }
        if (oldLid != lidOpen) lidTicks = 0;
        for (int i = 0; i < SCREWS; i++) if (oldScrews[i] != screwOut[i]) screwTicks[i] = 0;
    }

    // ---------------------------------------------------------------- saving

    /** Goes up when older worlds need a change. */
    private static final byte FORMAT = 2;

    /** Changes a computer from an older version of the mod. */
    void upgrade() {}

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        final ListTag list = new ListTag();
        for (int i = 0; i < parts.size(); i++) {
            if (parts.get(i).isEmpty()) continue;
            final CompoundTag part = (CompoundTag) parts.get(i).save(registries);
            part.putByte("slot", (byte) i);
            list.add(part);
        }
        tag.put("parts", list);
        tag.putByte("format", FORMAT);
        tag.putBoolean("lid", lidOpen);
        for (int i = 0; i < SCREWS; i++) tag.putBoolean("screw" + i, screwOut[i]);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        final NonNullList<ItemStack> oldParts = parts;
        final boolean oldLid = lidOpen;
        final boolean[] oldScrews = screwOut.clone();
        if (tag.contains("parts")) {
            parts = NonNullList.withSize(allSlots().size(), ItemStack.EMPTY);
            for (Tag entry : tag.getList("parts", Tag.TAG_COMPOUND)) {
                final int slot = ((CompoundTag) entry).getByte("slot");
                if (slot >= 0 && slot < parts.size()) parts.set(slot, ItemStack.parse(registries, entry).orElse(ItemStack.EMPTY));
            }
        }
        if (tag.getByte("format") < FORMAT) upgrade();
        if (tag.contains("worker")) worker = tag.getInt("worker");
        lidOpen = tag.getBoolean("lid");
        for (int i = 0; i < SCREWS; i++) screwOut[i] = tag.getBoolean("screw" + i);
        final Part video = video();
        screen.setMono(video != null && video.monochrome());
        if (loaded) animateFrom(oldParts, oldLid, oldScrews);
        loaded = true;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        final CompoundTag tag = super.getUpdateTag(registries);
        tag.putInt("worker", worker);
        return tag;
    }

    @Override
    protected void applyImplicitComponents(DataComponentInput input) {
        super.applyImplicitComponents(input);
        // The item has already put these in place, so they shouldn't be stored a second time.
        input.get(DataComponents.CONTAINER);
        input.get(AtRf.DISK);
    }
}
