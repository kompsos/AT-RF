package kompsos.atrf.block;

import kompsos.atrf.AtRf;
import kompsos.atrf.vm.MachineSpec;
import kompsos.atrf.vm.Part;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** The pieces in one block space: any of a computer, a monitor, a keyboard and a mouse. */
public final class DeskBlockEntity extends ComputerBlockEntity {
    /** The computer that the monitor, keyboard and mouse here are plugged into. */
    final BlockPos[] hosts = new BlockPos[Piece.values().length];
    /** Which way the monitor looks: sixteenths of a turn to the right of the front, like a standing sign. */
    private int turn;

    public DeskBlockEntity(BlockPos pos, BlockState state) {
        super(AtRf.DESK_ENTITY.get(), pos, state);
        if (Piece.CASE.in(state)) parts = factoryParts();
    }

    @Override
    public MachineSpec.Model model() {
        return MachineSpec.Model.DELLSLATE_433D;
    }

    @Override
    public List<Slot> slots() {
        return Slot.DESKTOP;
    }

    @Override
    public boolean has(Piece piece) {
        return piece.in(getBlockState());
    }

    @Override
    public Part video() {
        final Slot slot = videoSlot();
        return slot == null ? null : PartItem.of(part(slot));
    }

    /** The slot with the graphics card that makes the picture, or null. */
    public Slot videoSlot() {
        for (Slot slot : slots()) if (slot.kind == Part.Kind.CARD && !part(slot).isEmpty()) return slot;
        return null;
    }

    @Override
    boolean hasPower() {
        return !part(Slot.POWER).isEmpty();
    }

    @Override
    public BlockPos keyboardAt() {
        return cable(KEYBOARD);
    }

    @Override
    public ComputerBlockEntity shownOn() {
        return externalMonitor();
    }

    @Override
    public Vec3 socket(int cable) {
        if (cable < DISPLAY) return new Vec3(4 + cable * 3, 1.5, 16);
        if (cable == KEYBOARD) return new Vec3(13.5, 3.3, 16);
        if (cable == MOUSE) return new Vec3(11.5, 3.3, 16);
        final Slot card = videoSlot();
        return new Vec3((card == null ? Slot.CARD1 : card).box.getCenter().x, 2.9, 16);
    }

    @Override
    public double front() {
        return 5;
    }

    @Override
    public double back() {
        return 16;
    }

    public int turn() {
        return turn;
    }

    /** The parts of a new Dellslate System 433D. */
    public static NonNullList<ItemStack> factoryParts() {
        final NonNullList<ItemStack> parts = NonNullList.withSize(Slot.DESKTOP.size(), ItemStack.EMPTY);
        parts.set(Slot.CPU.index, AtRf.stack(Part.INBLOCK_I486DX_33));
        parts.set(Slot.RAM1.index, AtRf.stack(Part.KINGSTONE_32));
        parts.set(Slot.CARD1.index, AtRf.stack(Part.OCS_BASALT_VGA));
        parts.set(Slot.POWER.index, AtRf.stack(Part.DELLSLATE_145W));
        final ItemStack disk = AtRf.stack(Part.SEAGRAVEL_ROCK_40);
        disk.set(AtRf.WITH_SYSTEM, Unit.INSTANCE);
        parts.set(Slot.DISK1.index, disk);
        return parts;
    }

    // ---------------------------------------------------------------- pieces

    /** Puts a piece in this space. A monitor looks at the player who places it. */
    void put(Piece piece, ItemStack stack, Player player) {
        if (piece == Piece.CASE) {
            fill(stack, factoryParts());
            if (!stack.has(DataComponents.CONTAINER) && stack.has(AtRf.DISK)) part(Slot.DISK1).set(AtRf.DISK, stack.get(AtRf.DISK)); // Picked up in 0.1.0.
        } else if (piece == Piece.MONITOR) {
            final float front = getBlockState().getValue(DeskBlock.FACING).toYRot();
            turn = player == null ? 0 : Math.round((player.getYRot() + 180 - front) / 22.5F) & 15;
        }
        if (!has(piece)) level.setBlock(worldPosition, getBlockState().setValue(piece.property, true), Block.UPDATE_ALL);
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

    // ---------------------------------------------------------------- server

    static void serverTick(Level level, BlockPos pos, BlockState state, DeskBlockEntity desk) {
        desk.tick(level, pos, state);
    }

    private void tick(Level level, BlockPos pos, BlockState state) {
        checkHosts(level);
        boolean on = false;
        if (Piece.CASE.in(state)) {
            if (!run(state)) return;
            on = isOn();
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
        return level.getBlockEntity(host) instanceof ComputerBlockEntity computer && computer.isOn() && computer.video() != null;
    }

    /** Keys go to the computer that the keyboard here is plugged into. */
    @Override
    public void typeOnKeyboard(byte[] keys) {
        final ComputerBlockEntity computer = computerOf(Piece.KEYBOARD);
        if (computer != null && computer.machine != null) computer.machine.type(keys);
    }

    // ---------------------------------------------------------------- cables

    /** Where the computer is that a piece here is plugged into, or null. */
    public BlockPos host(Piece piece) {
        return hosts[piece.ordinal()];
    }

    /** The computer that a piece here belongs to, or null when it isn't plugged in or isn't loaded. */
    public ComputerBlockEntity computerOf(Piece piece) {
        if (piece == Piece.CASE) return has(Piece.CASE) ? this : null;
        final BlockPos host = host(piece);
        return host != null && level.isLoaded(host) && level.getBlockEntity(host) instanceof ComputerBlockEntity desk && desk.has(Piece.CASE) ? desk : null;
    }

    /** Pulls the cable out of the monitor, keyboard or mouse in this space. */
    void unplugPiece(Piece piece) {
        final BlockPos host = host(piece);
        if (host == null) return;
        final int cable = DISPLAY + piece.ordinal() - Piece.MONITOR.ordinal();
        hosts[piece.ordinal()] = null;
        if (level.isLoaded(host) && level.getBlockEntity(host) instanceof ComputerBlockEntity computer && worldPosition.equals(computer.cables[cable])) computer.unplug(cable);
        else changed();
    }

    void unplugAll() {
        unplugComputer();
        for (Piece piece : Piece.values()) unplugPiece(piece);
    }

    /** Forgets computers that no longer have a cable to this space. */
    private void checkHosts(Level level) {
        for (Piece piece : Piece.values()) {
            final BlockPos host = host(piece);
            if (host == null || !level.isLoaded(host)) continue;
            if (level.getBlockEntity(host) instanceof ComputerBlockEntity computer
                    && worldPosition.equals(computer.cables[DISPLAY + piece.ordinal() - Piece.MONITOR.ordinal()])) continue;
            hosts[piece.ordinal()] = null;
            changed();
        }
    }

    // ---------------------------------------------------------------- saving

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putByte("turn", (byte) turn);
        for (Piece piece : Piece.values()) if (host(piece) != null) tag.putLong("host_" + piece.property.getName(), host(piece).asLong());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        turn = tag.getByte("turn") & 15;
        for (Piece piece : Piece.values()) hosts[piece.ordinal()] = position(tag, "host_" + piece.property.getName());
        if (tag.hasUUID("disk") && !tag.contains("parts")) { // From 0.1.0, when everything was one piece.
            parts = factoryParts();
            part(Slot.DISK1).set(AtRf.DISK, tag.getUUID("disk"));
            for (Piece piece : List.of(Piece.MONITOR, Piece.KEYBOARD)) {
                hosts[piece.ordinal()] = worldPosition;
                cables[DISPLAY + piece.ordinal() - Piece.MONITOR.ordinal()] = worldPosition;
            }
        }
    }
}
