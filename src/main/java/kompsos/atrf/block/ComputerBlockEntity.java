package kompsos.atrf.block;

import kompsos.atrf.AtRf;
import kompsos.atrf.net.ScreenPayload;
import kompsos.atrf.vm.Machine;
import kompsos.atrf.vm.MachineSpec;
import kompsos.atrf.vm.Ports;
import kompsos.atrf.vm.Terminal;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public final class ComputerBlockEntity extends BlockEntity {
    /** Players further away than this don't get screen updates. */
    private static final double VIEW_DISTANCE = 48;
    private static final int SCREEN_INTERVAL = 2;

    private final BlockPos[] cables = new BlockPos[Ports.COUNT];
    private UUID disk;

    // Server
    private final Ports ports = new Ports();
    private Machine machine;
    private Set<UUID> viewers = new HashSet<>();
    private long lastDiskAccesses;
    private boolean diskBusy;

    // Client
    public final ScreenState screen = new ScreenState();
    /** Ticks the picture tube has been on, or off when {@link #lit} is false. For animations. */
    public int tubeTicks = 1000;
    public boolean lit;
    public int buttonTicks = 1000;
    /** Ticks since each cable was plugged in. */
    public final int[] plugTicks = {1000, 1000, 1000, 1000};
    private boolean loaded;

    public ComputerBlockEntity(BlockPos pos, BlockState state) {
        super(AtRf.COMPUTER_ENTITY.get(), pos, state);
        lit = state.getValue(ComputerBlock.ON);
    }

    // ---------------------------------------------------------------- server

    static void serverTick(Level level, BlockPos pos, BlockState state, ComputerBlockEntity computer) {
        computer.tick(level, pos, state);
    }

    private void tick(Level level, BlockPos pos, BlockState state) {
        if (machine == null) {
            final UUID claimed = Computers.claim(disk, this);
            if (!claimed.equals(disk)) {
                disk = claimed;
                setChanged();
            }
            if (Computers.isClosing(disk)) return;
            machine = new Machine(MachineSpec.DELLSLATE_433, Computers.diskImage(level.getServer(), disk), ports);
            if (state.getValue(ComputerBlock.ON)) machine.switchOn(); // It was on when the world closed.
        }
        machine.tick();
        updatePorts(level);
        final boolean on = machine.isOn();
        if (on != state.getValue(ComputerBlock.ON)) level.setBlock(pos, state.setValue(ComputerBlock.ON, on), Block.UPDATE_ALL);
        if (machine.terminal().takeBells() > 0) {
            level.playSound(null, pos, SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.BLOCKS, 0.35F, 1.4F);
        }
        if (level.getGameTime() % SCREEN_INTERVAL == 0) sendScreen(level, pos);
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
        for (int i = 0; i < cables.length; i++) {
            final BlockPos at = cables[i];
            if (at == null) {
                ports.setDevice(i, null);
                ports.setIn(i, 0);
                continue;
            }
            if (!level.isLoaded(at)) continue;
            final BlockState port = level.getBlockState(at);
            if (!(port.getBlock() instanceof SerialPortBlock)) {
                unplug(i);
                continue;
            }
            ports.setDevice(i, BuiltInRegistries.BLOCK.getKey(level.getBlockState(SerialPortBlock.support(at, port)).getBlock()).toString());
            ports.setIn(i, SerialPortBlock.read(level, at, port));
            SerialPortBlock.drive(level, at, port, ports.out(i));
        }
    }

    public void pressPower() {
        if (machine == null) return;
        level.playSound(null, worldPosition, SoundEvents.STONE_BUTTON_CLICK_ON, SoundSource.BLOCKS, 0.5F, 1.3F);
        level.blockEvent(worldPosition, getBlockState().getBlock(), 0, 0);
        if (machine.isOn()) machine.switchOff();
        else machine.switchOn();
    }

    @Override
    public boolean triggerEvent(int id, int param) {
        if (id != 0) return super.triggerEvent(id, param);
        buttonTicks = 0;
        return true;
    }

    public void type(byte[] keys) {
        if (machine != null) machine.type(keys);
    }

    /** Plugs a cable from the port at that position into the first free com port. Returns its index, or -1. */
    int plug(BlockPos port) {
        for (int i = 0; i < cables.length; i++) {
            if (cables[i] != null) continue;
            cables[i] = port.immutable();
            changed();
            return i;
        }
        return -1;
    }

    /** Pulls out a cable. Returns the index of the com port it was in, or -1. */
    int unplug(BlockPos port) {
        for (int i = 0; i < cables.length; i++) {
            if (!port.equals(cables[i])) continue;
            unplug(i);
            return i;
        }
        return -1;
    }

    private void unplug(int i) {
        final BlockPos at = cables[i];
        cables[i] = null;
        ports.setDevice(i, null);
        ports.setIn(i, 0);
        ports.setOut(i, 0);
        if (level.isLoaded(at) && level.getBlockEntity(at) instanceof SerialPortBlockEntity port) {
            port.setComputer(null);
            SerialPortBlock.drive(level, at, level.getBlockState(at), 0);
        }
        Block.popResource(level, worldPosition, new ItemStack(AtRf.SERIAL_CABLE.get()));
        changed();
    }

    void unplugAll() {
        for (int i = 0; i < cables.length; i++) if (cables[i] != null) unplug(i);
    }

    private void changed() {
        setChanged();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    CompletableFuture<Void> shutDown() {
        final Machine old = machine;
        machine = null;
        return old == null ? CompletableFuture.completedFuture(null) : old.close();
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        if (level == null) return;
        if (level.isClientSide) screen.close();
        else Computers.release(disk, this);
    }

    // ---------------------------------------------------------------- client

    static void clientTick(Level level, BlockPos pos, BlockState state, ComputerBlockEntity computer) {
        final boolean on = state.getValue(ComputerBlock.ON);
        if (on != computer.lit) {
            computer.lit = on;
            computer.tubeTicks = 0;
        } else if (computer.tubeTicks < 1000) computer.tubeTicks++;
        if (computer.buttonTicks < 1000) computer.buttonTicks++;
        for (int i = 0; i < computer.plugTicks.length; i++) if (computer.plugTicks[i] < 1000) computer.plugTicks[i]++;
    }

    /** Position of the serial port on the other end of a cable, or null. */
    public BlockPos cable(int com) {
        return cables[com];
    }

    // ---------------------------------------------------------------- saving

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (disk != null) tag.putUUID("disk", disk);
        saveCables(tag);
    }

    private void saveCables(CompoundTag tag) {
        for (int i = 0; i < cables.length; i++) if (cables[i] != null) tag.putLong("com" + (i + 1), cables[i].asLong());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.hasUUID("disk")) disk = tag.getUUID("disk");
        for (int i = 0; i < cables.length; i++) {
            final String key = "com" + (i + 1);
            final BlockPos at = tag.contains(key) ? BlockPos.of(tag.getLong(key)) : null;
            if (loaded && at != null && cables[i] == null) plugTicks[i] = 0;
            cables[i] = at;
        }
        loaded = true;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        final CompoundTag tag = new CompoundTag();
        saveCables(tag);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    protected void applyImplicitComponents(DataComponentInput input) {
        super.applyImplicitComponents(input);
        final UUID stored = input.get(AtRf.DISK);
        if (stored != null) disk = stored;
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        if (disk != null) components.set(AtRf.DISK, disk);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void removeComponentsFromTag(CompoundTag tag) {
        tag.remove("disk");
    }
}
