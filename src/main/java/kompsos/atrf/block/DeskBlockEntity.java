package kompsos.atrf.block;

import kompsos.atrf.AtRf;
import kompsos.atrf.net.ScreenPayload;
import kompsos.atrf.vm.Machine;
import kompsos.atrf.vm.MachineSpec;
import kompsos.atrf.vm.Part;
import kompsos.atrf.vm.Ports;
import kompsos.atrf.vm.Terminal;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Unit;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** The pieces in one block space: any of a computer, a monitor, a keyboard and a mouse. */
public final class DeskBlockEntity extends BlockEntity {
    /** Cable numbers after the four com ports. */
    public static final int DISPLAY = Ports.COUNT, KEYBOARD = DISPLAY + 1, MOUSE = DISPLAY + 2, CABLES = DISPLAY + 3;
    public static final int LID_TICKS = 10, PART_TICKS = 8, SCREW_TICKS = 14, SCREWS = 2;
    /** Players further away than this don't get screen updates. */
    private static final double VIEW_DISTANCE = 48;
    private static final int SCREEN_INTERVAL = 2, LONG_AGO = 1000;

    /** What each cable of this computer goes to. */
    private final BlockPos[] cables = new BlockPos[CABLES];
    /** The computer that the monitor, keyboard and mouse here are plugged into. */
    private final BlockPos[] hosts = new BlockPos[Piece.values().length];
    private NonNullList<ItemStack> parts = NonNullList.withSize(Slot.values().length, ItemStack.EMPTY);
    private final boolean[] screwOut = new boolean[SCREWS];
    private boolean lidOpen;

    // Server
    private final Ports ports = new Ports();
    private Machine machine;
    private boolean refit = true;
    private Set<UUID> viewers = new HashSet<>();
    private long lastDiskAccesses, lidMoved = -LONG_AGO;
    private boolean diskBusy;

    // Client
    public final ScreenState screen = new ScreenState();
    /** Ticks the picture has been on, or off when {@link #lit} is false. For animations. */
    public int tubeTicks = LONG_AGO;
    public boolean lit;
    public int buttonTicks = LONG_AGO, lidTicks = LONG_AGO;
    /** Ticks since each cable was plugged in, each part was moved and each screw was turned. */
    public final int[] plugTicks = longAgo(CABLES), partTicks = longAgo(Slot.values().length), screwTicks = longAgo(SCREWS);
    /** Parts that are on their way out. */
    public final ItemStack[] leaving = new ItemStack[Slot.values().length];
    private boolean loaded;

    public DeskBlockEntity(BlockPos pos, BlockState state) {
        super(AtRf.DESK_ENTITY.get(), pos, state);
        lit = state.getValue(DeskBlock.LIT);
        Arrays.fill(leaving, ItemStack.EMPTY);
        if (Piece.CASE.in(state)) parts = factoryParts();
    }

    private static int[] longAgo(int count) {
        final int[] ticks = new int[count];
        Arrays.fill(ticks, LONG_AGO);
        return ticks;
    }

    /** The parts of a new Dellslate System 433D. */
    public static NonNullList<ItemStack> factoryParts() {
        final NonNullList<ItemStack> parts = NonNullList.withSize(Slot.values().length, ItemStack.EMPTY);
        parts.set(Slot.CPU.ordinal(), AtRf.stack(Part.INBLOCK_I486DX_33));
        parts.set(Slot.RAM1.ordinal(), AtRf.stack(Part.KINGSTONE_32));
        parts.set(Slot.CARD1.ordinal(), AtRf.stack(Part.OCS_BASALT_VGA));
        parts.set(Slot.POWER.ordinal(), AtRf.stack(Part.DELLSLATE_145W));
        final ItemStack disk = AtRf.stack(Part.SEAGRAVEL_ROCK_40);
        disk.set(AtRf.WITH_SYSTEM, Unit.INSTANCE);
        parts.set(Slot.DISK1.ordinal(), disk);
        return parts;
    }

    // ---------------------------------------------------------------- pieces

    /** Puts a piece in this space. */
    void put(Piece piece, ItemStack stack) {
        if (piece == Piece.CASE) {
            final ItemContainerContents inside = stack.get(DataComponents.CONTAINER);
            parts = factoryParts();
            if (inside != null) {
                parts = NonNullList.withSize(parts.size(), ItemStack.EMPTY);
                inside.copyInto(parts);
            } else if (stack.has(AtRf.DISK)) parts.get(Slot.DISK1.ordinal()).set(AtRf.DISK, stack.get(AtRf.DISK)); // Picked up in 0.1.0.
            lidOpen = false;
            Arrays.fill(screwOut, false);
            refit = true;
        }
        if (!piece.in(getBlockState())) level.setBlock(worldPosition, getBlockState().setValue(piece.property, true), Block.UPDATE_ALL);
        changed();
    }

    ItemStack stackOf(Piece piece) {
        final ItemStack stack = new ItemStack(piece.item());
        if (piece == Piece.CASE) stack.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(parts));
        return stack;
    }

    /** Takes a piece away while others stay. Its cables drop. */
    ItemStack remove(Piece piece) {
        final ItemStack stack = stackOf(piece);
        if (piece == Piece.CASE) {
            unplugComputer();
            Computers.release(this);
            parts.clear();
        } else unplugPiece(piece);
        BlockState state = getBlockState().setValue(piece.property, false);
        if (piece == Piece.CASE) state = state.setValue(DeskBlock.ON, false).setValue(DeskBlock.OPEN, false);
        level.setBlock(worldPosition, state, Block.UPDATE_ALL);
        changed();
        return stack;
    }

    boolean hasUsedDisk() {
        return parts.stream().anyMatch(stack -> stack.has(AtRf.DISK));
    }

    // ---------------------------------------------------------------- parts

    public ItemStack part(Slot slot) {
        return parts.get(slot.ordinal());
    }

    /** The slot with the graphics card that makes the picture, or null. */
    public Slot videoSlot() {
        for (Slot slot : Slot.values()) if (slot.kind == Part.Kind.CARD && !part(slot).isEmpty()) return slot;
        return null;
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

    void turnScrew(int screw) {
        screwOut[screw] = !screwOut[screw];
        changed();
    }

    void moveLid() {
        lidOpen = !lidOpen;
        lidMoved = level.getGameTime();
        sound(lidOpen ? SoundEvents.IRON_TRAPDOOR_OPEN : SoundEvents.IRON_TRAPDOOR_CLOSE, 0.5F, 1.5F);
        changed();
    }

    void setPart(Slot slot, ItemStack stack) {
        parts.set(slot.ordinal(), stack);
        refit = true;
        changed();
    }

    /** Takes a part out. */
    ItemStack takePart(Slot slot) {
        final ItemStack stack = part(slot);
        setPart(slot, ItemStack.EMPTY);
        if (stack.has(AtRf.DISK)) Computers.release(this); // The rest is claimed again right away.
        return stack;
    }

    /** Fits the machine with the parts that are in the case. Returns false while a disk is still being closed. */
    private boolean assemble(Level level) {
        Part cpu = null, video = null;
        final List<Part> ram = new ArrayList<>();
        final List<MachineSpec.Disk> disks = new ArrayList<>();
        boolean ready = true;
        for (Slot slot : Slot.values()) {
            final ItemStack stack = part(slot);
            final Part part = PartItem.of(stack);
            if (part == null) continue;
            switch (slot.kind) {
                case CPU -> cpu = part;
                case RAM -> ram.add(part);
                case CARD -> video = video == null ? part : video;
                case DISK -> {
                    final UUID disk = Computers.claim(stack.get(AtRf.DISK), this);
                    if (!disk.equals(stack.set(AtRf.DISK, disk))) setChanged();
                    ready &= !Computers.isClosing(disk);
                    disks.add(new MachineSpec.Disk(part, Computers.diskImage(level.getServer(), disk), stack.has(AtRf.WITH_SYSTEM)));
                }
                case POWER -> {}
            }
        }
        if (!ready) return false;
        final MachineSpec spec = new MachineSpec(MachineSpec.Model.DELLSLATE_433D, cpu, ram, disks, video);
        if (machine == null) machine = new Machine(spec, ports);
        else machine.fit(spec);
        refit = false;
        return true;
    }

    // ---------------------------------------------------------------- server

    static void serverTick(Level level, BlockPos pos, BlockState state, DeskBlockEntity desk) {
        desk.tick(level, pos, state);
    }

    private void tick(Level level, BlockPos pos, BlockState state) {
        checkHosts(level);
        boolean on = false;
        if (Piece.CASE.in(state)) {
            checkCables(level);
            if (refit && (machine == null || !machine.isOn())) {
                final boolean restart = machine == null && state.getValue(DeskBlock.ON); // It was on when the world closed.
                if (!assemble(level)) return;
                if (restart) machine.switchOn();
            }
            if (machine == null) return;
            machine.tick();
            updatePorts(level);
            on = machine.isOn();
            if (machine.terminal().takeBells() > 0) sound(SoundEvents.NOTE_BLOCK_BIT.value(), 0.35F, 1.4F);
            if (level.getGameTime() % SCREEN_INTERVAL == 0) sendScreen(level, pos);
        }
        final BlockState now = state.setValue(DeskBlock.ON, on)
                .setValue(DeskBlock.OPEN, lidOpen || level.getGameTime() - lidMoved < LID_TICKS + 2)
                .setValue(DeskBlock.LIT, Piece.MONITOR.in(state) && showsPicture(level));
        if (now != state) level.setBlock(pos, now, Block.UPDATE_ALL);
    }

    private boolean showsPicture(Level level) {
        final BlockPos host = hosts[Piece.MONITOR.ordinal()];
        if (host == null) return false;
        if (!level.isLoaded(host)) return getBlockState().getValue(DeskBlock.LIT);
        return level.getBlockEntity(host) instanceof DeskBlockEntity computer && computer.isOn() && computer.videoSlot() != null;
    }

    private boolean isOn() {
        return machine != null ? machine.isOn() : getBlockState().getValue(DeskBlock.ON);
    }

    private void sendScreen(Level level, BlockPos pos) {
        final boolean busy = machine.diskAccesses() != lastDiskAccesses;
        lastDiskAccesses = machine.diskAccesses();
        final boolean lightChanged = busy != diskBusy;
        diskBusy = busy;

        Terminal.Update update = machine.terminal().poll();
        if (update == null && lightChanged) update = machine.terminal().none();
        ScreenPayload changes = null, everything = null;
        final Set<UUID> present = new HashSet<>();
        for (ServerPlayer player : ((ServerLevel) level).getChunkSource().chunkMap.getPlayers(new ChunkPos(pos), false)) {
            if (player.distanceToSqr(pos.getCenter()) > VIEW_DISTANCE * VIEW_DISTANCE) continue;
            present.add(player.getUUID());
            if (!viewers.contains(player.getUUID())) { // Just arrived, so they need the whole screen.
                if (everything == null) everything = ScreenPayload.of(pos, machine.terminal().full(), busy);
                PacketDistributor.sendToPlayer(player, everything);
            } else if (update != null) {
                if (changes == null) changes = ScreenPayload.of(pos, update, busy);
                PacketDistributor.sendToPlayer(player, changes);
            }
        }
        viewers = present;
    }

    private void updatePorts(Level level) {
        ports.keyboard = cables[KEYBOARD] != null;
        ports.mouse = cables[MOUSE] != null;
        for (int i = 0; i < Ports.COUNT; i++) {
            final BlockPos at = cables[i];
            if (at == null) {
                ports.setDevice(i, null);
                ports.setIn(i, 0);
                continue;
            }
            if (!level.isLoaded(at)) continue;
            final BlockState port = level.getBlockState(at);
            if (!(port.getBlock() instanceof SerialPortBlock)) continue;
            ports.setDevice(i, BuiltInRegistries.BLOCK.getKey(level.getBlockState(SerialPortBlock.support(at, port)).getBlock()).toString());
            ports.setIn(i, SerialPortBlock.read(level, at, port));
            SerialPortBlock.drive(level, at, port, ports.out(i));
        }
    }

    /** Presses the power button. */
    public void pressPower() {
        if (machine == null) return;
        sound(SoundEvents.STONE_BUTTON_CLICK_ON, 0.5F, 1.3F);
        level.blockEvent(worldPosition, getBlockState().getBlock(), 0, 0);
        if (machine.isOn()) machine.switchOff();
        else if (!part(Slot.POWER).isEmpty() && !refit) machine.switchOn();
    }

    @Override
    public boolean triggerEvent(int id, int param) {
        if (id != 0) return super.triggerEvent(id, param);
        buttonTicks = 0;
        return true;
    }

    /** Keys pressed on the keyboard in this space. They go to the computer it is plugged into. */
    public void typeOnKeyboard(byte[] keys) {
        final DeskBlockEntity computer = computerOf(Piece.KEYBOARD);
        if (computer != null && computer.machine != null) computer.machine.type(keys);
    }

    private void sound(SoundEvent sound, float volume, float pitch) {
        level.playSound(null, worldPosition, sound, SoundSource.BLOCKS, volume, pitch);
    }

    // ---------------------------------------------------------------- cables

    /** What a cable of this computer goes to, or null. */
    public BlockPos cable(int cable) {
        return cables[cable];
    }

    /** The piece on the other end of a cable, or null for a serial port. */
    public static Piece pieceOn(int cable) {
        return cable < Ports.COUNT ? null : Piece.values()[Piece.MONITOR.ordinal() + cable - DISPLAY];
    }

    /** Where the computer is that a piece here is plugged into, or null. */
    public BlockPos host(Piece piece) {
        return hosts[piece.ordinal()];
    }

    /** The computer that a piece here belongs to, or null when it isn't plugged in or isn't loaded. */
    public DeskBlockEntity computerOf(Piece piece) {
        if (piece == Piece.CASE) return Piece.CASE.in(getBlockState()) ? this : null;
        final BlockPos host = host(piece);
        return host != null && level.isLoaded(host) && level.getBlockEntity(host) instanceof DeskBlockEntity desk && Piece.CASE.in(desk.getBlockState()) ? desk : null;
    }

    /** The first free port for a cable, or -1. */
    int freePort(CableItem.Kind kind, Piece other) {
        if (kind == CableItem.Kind.SERIAL) {
            for (int i = 0; i < Ports.COUNT; i++) if (cables[i] == null) return i;
            return -1;
        }
        final int port = DISPLAY + other.ordinal() - Piece.MONITOR.ordinal();
        return cables[port] == null ? port : -1;
    }

    /** Plugs a cable into this computer. */
    public void plug(int cable, BlockPos other) {
        cables[cable] = other.immutable();
        final Piece piece = pieceOn(cable);
        if (level.getBlockEntity(other) instanceof SerialPortBlockEntity port) port.setComputer(worldPosition);
        else if (piece != null && level.getBlockEntity(other) instanceof DeskBlockEntity desk) {
            desk.hosts[piece.ordinal()] = worldPosition;
            desk.changed();
        }
        changed();
    }

    /** Pulls out the cable of a serial port. Returns the index of the com port it was in, or -1. */
    int unplug(BlockPos port) {
        for (int i = 0; i < Ports.COUNT; i++) {
            if (!port.equals(cables[i])) continue;
            unplug(i);
            return i;
        }
        return -1;
    }

    /** Pulls the cable out of the monitor, keyboard or mouse in this space. */
    void unplugPiece(Piece piece) {
        final BlockPos host = host(piece);
        if (host == null) return;
        final int cable = DISPLAY + piece.ordinal() - Piece.MONITOR.ordinal();
        hosts[piece.ordinal()] = null;
        if (level.isLoaded(host) && level.getBlockEntity(host) instanceof DeskBlockEntity computer && worldPosition.equals(computer.cables[cable])) computer.unplug(cable);
        else changed();
    }

    void unplug(int cable) {
        final BlockPos at = cables[cable];
        if (at == null) return;
        cables[cable] = null;
        final Piece piece = pieceOn(cable);
        if (cable < Ports.COUNT) {
            ports.setDevice(cable, null);
            ports.setIn(cable, 0);
            ports.setOut(cable, 0);
        }
        if (level.isLoaded(at)) {
            if (level.getBlockEntity(at) instanceof SerialPortBlockEntity port) {
                port.setComputer(null);
                SerialPortBlock.drive(level, at, level.getBlockState(at), 0);
            } else if (piece != null && level.getBlockEntity(at) instanceof DeskBlockEntity desk) {
                desk.hosts[piece.ordinal()] = null;
                desk.changed();
            }
        }
        final var item = cable < Ports.COUNT ? AtRf.SERIAL_CABLE : cable == DISPLAY ? AtRf.DISPLAY_CABLE : AtRf.PERIPHERAL_CABLE;
        Block.popResource(level, worldPosition, new ItemStack(item.get()));
        changed();
    }

    private void unplugComputer() {
        for (int i = 0; i < CABLES; i++) unplug(i);
    }

    void unplugAll() {
        unplugComputer();
        for (Piece piece : Piece.values()) unplugPiece(piece);
    }

    /** Drops cables whose other end is gone. */
    private void checkCables(Level level) {
        for (int i = 0; i < CABLES; i++) {
            final BlockPos at = cables[i];
            if (at == null || !level.isLoaded(at)) continue;
            final Piece piece = pieceOn(i);
            final boolean there = piece == null ? level.getBlockEntity(at) instanceof SerialPortBlockEntity
                    : level.getBlockEntity(at) instanceof DeskBlockEntity desk && worldPosition.equals(desk.host(piece)) && piece.in(desk.getBlockState());
            if (!there) unplug(i);
        }
    }

    /** Forgets computers that no longer have a cable to this space. */
    private void checkHosts(Level level) {
        for (Piece piece : Piece.values()) {
            final BlockPos host = host(piece);
            if (host == null || !level.isLoaded(host)) continue;
            if (level.getBlockEntity(host) instanceof DeskBlockEntity computer
                    && worldPosition.equals(computer.cables[DISPLAY + piece.ordinal() - Piece.MONITOR.ordinal()])) continue;
            hosts[piece.ordinal()] = null;
            changed();
        }
    }

    private void changed() {
        setChanged();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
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

    static void clientTick(Level level, BlockPos pos, BlockState state, DeskBlockEntity desk) {
        final boolean lit = state.getValue(DeskBlock.LIT);
        if (lit != desk.lit) {
            desk.lit = lit;
            desk.tubeTicks = 0;
        } else desk.tubeTicks++;
        desk.buttonTicks++;
        desk.lidTicks++;
        for (int[] ticks : new int[][]{desk.plugTicks, desk.partTicks, desk.screwTicks}) for (int i = 0; i < ticks.length; i++) ticks[i]++;
        final Vec3 at = pos.getCenter();
        for (int i = 0; i < SCREWS; i++) {
            if (desk.screwTicks[i] < SCREW_TICKS - 2 && desk.screwTicks[i] % 3 == 2) click(level, at, SoundEvents.CHAIN_STEP, 0.5F, 1.9F);
        }
        for (int i = 0; i < desk.partTicks.length; i++) {
            final boolean in = desk.leaving[i].isEmpty();
            if (desk.partTicks[i] == (in ? PART_TICKS - 2 : 1)) click(level, at, SoundEvents.LEVER_CLICK, 0.5F, in ? 1.9F : 1.3F);
        }
    }

    private static void click(Level level, Vec3 at, SoundEvent sound, float volume, float pitch) {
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
        tag.putBoolean("lid", lidOpen);
        for (int i = 0; i < SCREWS; i++) tag.putBoolean("screw" + i, screwOut[i]);
        for (int i = 0; i < CABLES; i++) if (cables[i] != null) tag.putLong("com" + (i + 1), cables[i].asLong());
        for (Piece piece : Piece.values()) if (host(piece) != null) tag.putLong("host_" + piece.property.getName(), host(piece).asLong());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        final NonNullList<ItemStack> oldParts = parts;
        final boolean oldLid = lidOpen;
        final boolean[] oldScrews = screwOut.clone();
        for (int i = 0; i < CABLES; i++) {
            final BlockPos at = position(tag, "com" + (i + 1));
            if (loaded && at != null && cables[i] == null) plugTicks[i] = 0;
            cables[i] = at;
        }
        for (Piece piece : Piece.values()) hosts[piece.ordinal()] = position(tag, "host_" + piece.property.getName());
        if (tag.contains("parts")) {
            parts = NonNullList.withSize(Slot.values().length, ItemStack.EMPTY);
            for (Tag entry : tag.getList("parts", Tag.TAG_COMPOUND)) {
                final int slot = ((CompoundTag) entry).getByte("slot");
                if (slot >= 0 && slot < parts.size()) parts.set(slot, ItemStack.parse(registries, entry).orElse(ItemStack.EMPTY));
            }
        } else if (tag.hasUUID("disk")) { // From 0.1.0, when everything was one piece.
            parts = factoryParts();
            parts.get(Slot.DISK1.ordinal()).set(AtRf.DISK, tag.getUUID("disk"));
            for (Piece piece : List.of(Piece.MONITOR, Piece.KEYBOARD)) {
                hosts[piece.ordinal()] = worldPosition;
                cables[DISPLAY + piece.ordinal() - Piece.MONITOR.ordinal()] = worldPosition;
            }
        }
        lidOpen = tag.getBoolean("lid");
        for (int i = 0; i < SCREWS; i++) screwOut[i] = tag.getBoolean("screw" + i);
        final Slot card = videoSlot();
        screen.setMono(card != null && PartItem.of(part(card)).monochrome());
        if (loaded) animateFrom(oldParts, oldLid, oldScrews);
        loaded = true;
    }

    private static BlockPos position(CompoundTag tag, String key) {
        return tag.contains(key) ? BlockPos.of(tag.getLong(key)) : null;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveCustomOnly(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    protected void applyImplicitComponents(DataComponentInput input) {
        super.applyImplicitComponents(input);
        // The item has already put these in place, so they shouldn't be stored a second time.
        input.get(DataComponents.CONTAINER);
        input.get(AtRf.DISK);
    }
}
