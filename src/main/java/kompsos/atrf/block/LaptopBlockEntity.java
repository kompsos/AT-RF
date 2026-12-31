package kompsos.atrf.block;

import kompsos.atrf.AtRf;
import kompsos.atrf.vm.MachineSpec;
import kompsos.atrf.vm.Part;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** A laptop: screen, keyboard and pointer are built in, and it runs on a battery or on redstone power. */
public class LaptopBlockEntity extends ComputerBlockEntity {
    public static final int FLIP_TICKS = 14;
    /** How much a battery takes up in the time it gives one. */
    private static final int CHARGE_SPEED = 10;
    private static final int LOW = 10, EMPTY = 3;

    /** Redstone power reaches the laptop. */
    private boolean mains;
    private int percent = -1;
    private int warned = 100;
    /** What the thing in the USB socket used, in hundredths of a tick. */
    private int drained;

    // Client
    public int screenTicks = 1000, flipTicks = 1000;
    private boolean wasOpen, wasFlipped;

    public LaptopBlockEntity(BlockPos pos, BlockState state) {
        super(AtRf.LAPTOP_ENTITY.get(), pos, state);
        parts = kind().factoryParts();
        wasOpen = state.getValue(LaptopBlock.OPEN);
        wasFlipped = state.getValue(LaptopBlock.FLIPPED);
    }

    public LaptopKind kind() {
        return ((LaptopBlock) getBlockState().getBlock()).kind;
    }

    @Override
    public MachineSpec.Model model() {
        return kind().model;
    }

    @Override
    public List<Slot> slots() {
        return Slot.LAPTOP;
    }

    @Override
    public boolean has(Piece piece) {
        return piece == Piece.CASE;
    }

    @Override
    public Part video() {
        return model().video();
    }

    @Override
    public BlockPos keyboardAt() {
        return worldPosition;
    }

    @Override
    public void typeOnKeyboard(byte[] keys) {
        if (machine != null) machine.type(keys);
    }

    @Override
    public BlockPos mouseAt() {
        return worldPosition;
    }

    @Override
    public ComputerBlockEntity shownOn() {
        return getBlockState().getValue(LaptopBlock.OPEN) ? this : externalMonitor();
    }

    @Override
    public Vec3 socket(int cable) {
        return new Vec3(cable < DISPLAY ? 3.5 + cable * 2.5 : cable == DISPLAY ? 8.5 : cable == NETWORK ? 13.6 : cable == USB || cable == USB2 ? 1.9 : 11.5, cable == USB2 ? 1.6 : 0.9, back());
    }

    @Override
    public double front() {
        return 2;
    }

    @Override
    public double back() {
        return 12.6;
    }

    final void put(ItemStack stack, HeldLaptop held) {
        if (held != null) held.write(stack);
        fill(stack, kind().factoryParts());
        if (held != null) {
            takeOver(held);
            held.end();
        }
        final int look = stack.getOrDefault(AtRf.LOOK, 0);
        show(getBlockState().setValue(LaptopBlock.OPEN, (look & SCREEN) != 0).setValue(LaptopBlock.FLIPPED, (look & FLIPPED) != 0)
                .setValue(LaptopBlock.COVER_OPEN, lidOpen));
        changed();
    }

    /** Changes how it looks. */
    void show(BlockState state) {
        Spot.set(level, worldPosition, state, Block.UPDATE_ALL);
    }

    /** The player who has it in the hands, or null when it stands somewhere. */
    public Player carrier() {
        return null;
    }

    boolean powered() {
        return level.hasNeighborSignal(worldPosition);
    }

    ItemStack toItem() {
        return pack(new ItemStack(getBlockState().getBlock()));
    }

    @Override
    int look() {
        return super.look() | (getBlockState().getValue(LaptopBlock.OPEN) ? SCREEN : 0) | (getBlockState().getValue(LaptopBlock.FLIPPED) ? FLIPPED : 0);
    }

    /** Batteries only come from the maker of the laptop. */
    @Override
    String refuses(Part part) {
        return part.kind == Part.Kind.BATTERY && !part.brand.equals(model().brand()) ? "wrong_battery" : super.refuses(part);
    }

    boolean hasCables() {
        for (BlockPos cable : cables) if (cable != null) return true;
        return false;
    }

    // ---------------------------------------------------------------- power

    /** How full a battery is, in ticks that it still lasts. */
    public static int charge(ItemStack battery) {
        return battery.getOrDefault(AtRf.CHARGE, capacity(battery));
    }

    public static int capacity(ItemStack battery) {
        final Part part = PartItem.of(battery);
        return part == null || part.kind != Part.Kind.BATTERY ? 0 : part.amount * 1200;
    }

    /** From 0 to 100, or -1 without a battery. */
    public int percent() {
        return percent;
    }

    final void showPercent(int now) {
        percent = now;
    }

    public boolean onMains() {
        return mains;
    }

    public boolean charging() {
        return mains && percent >= 0 && percent < 100;
    }

    public boolean batteryLow() {
        return !mains && percent >= 0 && percent <= LOW;
    }

    @Override
    boolean hasPower() {
        return mains || charge(part(Slot.LAPTOP_BATTERY)) > 0;
    }

    private void power(Level level, boolean on) {
        final boolean mainsNow = powered();
        final ItemStack battery = part(Slot.LAPTOP_BATTERY);
        int left = -1;
        if (!battery.isEmpty()) {
            final int full = capacity(battery), before = charge(battery);
            drained = on && part(Slot.LAPTOP_USB).getItem() instanceof PartItem usb ? drained % 100 + usb.drain() : 0;
            final int now = Math.clamp(before + (mainsNow ? CHARGE_SPEED : on ? -1 - drained / 100 : 0), 0, full);
            if (now != before) {
                battery.set(AtRf.CHARGE, now);
                setChanged();
            }
            left = (int) Math.ceilDiv(now * 100L, full);
        }
        final boolean told = left != percent || mainsNow != mains;
        percent = left;
        mains = mainsNow;
        ports.battery = left < 0 ? "none" : PartItem.of(battery).label() + ", " + left + " %" + (mains ? left < 100 ? ", charging" : ", full" : "");
        if (told) changed();

        if (!on || mains) warned = 100;
        else if (!hasPower()) machine.pullPlug();
        else if (left <= EMPTY && warned > EMPTY) { // Time to save everything and stop.
            warned = EMPTY;
            machine.switchOff();
        } else if (left <= LOW && warned > LOW) {
            warned = LOW;
            sound(SoundEvents.NOTE_BLOCK_BIT.value(), 0.4F, 0.8F);
        }
    }

    static void serverTick(Level level, BlockPos pos, BlockState state, LaptopBlockEntity laptop) {
        laptop.power(level, laptop.machine != null && laptop.machine.isOn());
        if (!laptop.run(state)) return;
        final boolean on = laptop.isOn();
        final BlockState now = state.setValue(DeskBlock.ON, on).setValue(DeskBlock.LIT, on && state.getValue(LaptopBlock.OPEN));
        if (now != state) laptop.show(now);
    }

    // ---------------------------------------------------------------- client

    @Override
    void animate() {
        screenTicks++;
        flipTicks++;
    }

    @Override
    void notice(BlockState state) {
        super.notice(state);
        if (state.getValue(LaptopBlock.OPEN) != wasOpen) screenTicks = 0;
        if (state.getValue(LaptopBlock.FLIPPED) != wasFlipped) flipTicks = 0;
        wasOpen = state.getValue(LaptopBlock.OPEN);
        wasFlipped = state.getValue(LaptopBlock.FLIPPED);
    }

    // ---------------------------------------------------------------- saving

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putBoolean("mains", mains);
        tag.putByte("percent", (byte) percent);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        mains = tag.getBoolean("mains");
        percent = tag.contains("percent") ? tag.getByte("percent") : -1;
    }
}
