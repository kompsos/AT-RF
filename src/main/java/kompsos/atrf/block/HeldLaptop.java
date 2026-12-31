package kompsos.atrf.block;

import kompsos.atrf.AtRf;
import kompsos.atrf.net.HeldActPayload;
import kompsos.atrf.net.HeldPayload;
import kompsos.atrf.vm.Part;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * A laptop in someone's hands. It is no block: its position is only a name, below every world, with the number of its player in it.
 * The item stays in the inventory, and everything that has to last is written on it. A laptop that is on goes on with its lid shut
 * for as long as the player carries it. When the item leaves the inventory, it saves its files and stops, unless it was put down
 * as a block, which then goes on with the same machine.
 */
public final class HeldLaptop extends LaptopBlockEntity {
    /** The height of every name. No world reaches down there. */
    public static final int NAME_Y = -2048;
    /** What a player does, and what everyone sees: 0 to 2 are the movements of {@link ComputerBlockEntity#triggerEvent}. */
    public static final int SHUT = 9;
    public static final int RAISE_TICKS = 6;
    private static final int WRITE_EVERY = 20, FOLDED = 11;
    /** Players further away than this have stopped hearing of it. */
    private static final double FORGET = 50;

    private static final Map<BlockPos, HeldLaptop> RUNNING = new HashMap<>();
    /** The ones that this client draws. */
    public static final Map<BlockPos, HeldLaptop> SHOWN = new HashMap<>();
    /** The own laptop is open now. */
    public static Consumer<HeldLaptop> onOpen = laptop -> {};
    private static int names;

    // Server
    private final UUID id;
    private ServerPlayer player;
    private boolean dirty, news, written;

    // Client
    private int raise, raisedBefore;

    private HeldLaptop(BlockPos name, BlockState state, Level level, UUID id, ServerPlayer player) {
        super(name, state);
        this.id = id;
        this.player = player;
        setLevel(level);
    }

    private static BlockState shut(LaptopKind kind) {
        return AtRf.LAPTOPS.get(kind).get().defaultBlockState();
    }

    public static boolean isName(BlockPos pos) {
        return pos.getY() == NAME_Y;
    }

    /** The computer that a message is about: a block, or a laptop in someone's hands. */
    public static ComputerBlockEntity find(Level level, BlockPos pos) {
        if (isName(pos)) return (level.isClientSide ? SHOWN : RUNNING).get(pos);
        return level.isLoaded(pos) && Spot.at(level, pos) instanceof ComputerBlockEntity computer ? computer : null;
    }

    public boolean open() {
        return getBlockState().getValue(LaptopBlock.OPEN);
    }

    @Override
    public Player carrier() {
        return level.isClientSide ? level.getEntity(worldPosition.getX()) instanceof Player at ? at : null : player;
    }

    @Override
    BlockPos place() {
        final Player at = carrier();
        return at == null ? worldPosition : BlockPos.containing(at.getEyePosition());
    }

    // ---------------------------------------------------------------- server

    /** The one that runs from this item, or null. */
    static HeldLaptop of(ItemStack stack, Player player) {
        final UUID id = stack.get(AtRf.HELD);
        if (id == null) return null;
        for (HeldLaptop laptop : RUNNING.values()) if (laptop.id.equals(id) && laptop.player == player) return laptop;
        return null;
    }

    /** Opens the laptop that a player holds. */
    static void open(ServerPlayer player, ItemStack stack) {
        final int look = stack.getOrDefault(AtRf.LOOK, 0);
        if ((look & LID) != 0) {
            DeskBlock.say(player, "close_cover");
            return;
        }
        if ((look & (SCREW | SCREW << 1)) != 0) {
            DeskBlock.say(player, "tighten_first");
            return;
        }
        for (HeldLaptop other : RUNNING.values()) if (other.player == player && other.open()) other.shut();
        HeldLaptop laptop = of(stack, player);
        if (laptop == null) {
            final LaptopKind kind = ((LaptopBlock) ((LaptopItem) stack.getItem()).getBlock()).kind;
            laptop = new HeldLaptop(new BlockPos(player.getId(), NAME_Y, ++names % 1_000_000), shut(kind), player.level(), UUID.randomUUID(), player);
            laptop.fill(stack, kind.factoryParts());
            RUNNING.put(laptop.worldPosition, laptop);
        }
        laptop.worker = player.getId();
        laptop.show(laptop.getBlockState().setValue(LaptopBlock.OPEN, true));
        laptop.write(stack);
        laptop.sound(SoundEvents.WOODEN_TRAPDOOR_OPEN, 0.4F, 1.8F);
    }

    /**
     * Puts something in the USB socket of a laptop that a player holds, also when it is on with its lid shut, or takes out what
     * is in there when the other hand is empty. Returns false when there is nothing to do.
     */
    static boolean usb(ServerPlayer player, ItemStack stack, ItemStack other) {
        final Part part = PartItem.of(other);
        if (!other.isEmpty() && (part == null || part.kind != Part.Kind.USB)) return false;
        HeldLaptop laptop = of(stack, player);
        final boolean runs = laptop != null;
        if (!runs) { // Only for this, to work on the item with the same rules.
            final LaptopKind kind = ((LaptopBlock) ((LaptopItem) stack.getItem()).getBlock()).kind;
            laptop = new HeldLaptop(new BlockPos(player.getId(), NAME_Y, ++names % 1_000_000), shut(kind), player.level(), UUID.randomUUID(), player);
            laptop.fill(stack, kind.factoryParts());
        }
        if (other.isEmpty() && laptop.part(laptop.usbSlot()).isEmpty()) return false;
        laptop.useDrive(laptop.usbSlot(), other, player);
        if (runs) laptop.write(stack);
        else {
            final int look = stack.getOrDefault(AtRf.LOOK, 0);
            laptop.pack(stack).set(AtRf.LOOK, look);
        }
        return true;
    }

    /** Folds the screen down. */
    public void shut() {
        if (!open()) return;
        sound(SoundEvents.WOODEN_TRAPDOOR_CLOSE, 0.4F, 1.8F);
        show(getBlockState().setValue(LaptopBlock.OPEN, false).setValue(DeskBlock.LIT, false));
        final ItemStack stack = stack();
        if (!stack.isEmpty()) write(stack);
    }

    /** The item, wherever the player has it, or an empty stack. */
    private ItemStack stack() {
        for (List<ItemStack> part : List.of(player.getInventory().items, player.getInventory().offhand, player.getInventory().armor, List.of(player.containerMenu.getCarried()))) {
            for (ItemStack stack : part) if (id.equals(stack.get(AtRf.HELD))) return stack;
        }
        return ItemStack.EMPTY;
    }

    void write(ItemStack stack) {
        pack(stack).set(AtRf.HELD, id);
        dirty = false;
    }

    private void tick() {
        final ItemStack stack = stack();
        if (stack.isEmpty() || player.isSpectator()) {
            end();
            return;
        }
        if (player.level() != level) {
            setLevel(player.level());
            forgetViewers();
            news = true;
        }
        if (open() && (!player.isAlive() || player.getMainHandItem() != stack && player.getOffhandItem() != stack)) shut();
        serverTick(level, worldPosition, getBlockState(), this);
        if (dirty && (!refit && !written || level.getGameTime() % WRITE_EVERY == 0)) { // The names of new disks are written down at once.
            written |= !refit;
            write(stack);
        }
        if (news) tell(payload(false));
        news = false;
        if (!open() && (machine == null || !machine.isOn())) {
            write(stack);
            stack.remove(AtRf.HELD);
            end();
        }
    }

    /** Lets go of its disks. A machine that is still on saves its files first. */
    void end() {
        RUNNING.remove(worldPosition);
        tell(payload(true));
        setRemoved();
    }

    private HeldPayload payload(boolean gone) {
        return new HeldPayload(worldPosition, pack(new ItemStack(getBlockState().getBlock())), open(), getBlockState().getValue(DeskBlock.ON), percent(), gone);
    }

    private void tell(CustomPacketPayload payload) {
        PacketDistributor.sendToPlayer(player, payload);
        for (UUID viewer : viewers()) {
            final ServerPlayer other = viewer.equals(player.getUUID()) ? null : player.server.getPlayerList().getPlayer(viewer);
            if (other != null) PacketDistributor.sendToPlayer(other, payload);
        }
    }

    @Override
    void meet(ServerPlayer viewer) {
        PacketDistributor.sendToPlayer(viewer, payload(false));
    }

    @Override
    boolean seen() {
        return open();
    }

    @Override
    boolean powered() {
        return false;
    }

    @Override
    void show(BlockState state) {
        setBlockState(state);
        tell(payload(false));
    }

    @Override
    void event(int id, int param) {
        tell(new HeldActPayload(worldPosition, id, param));
    }

    @Override
    void changed() {
        dirty = news = true;
    }

    @Override
    public void setChanged() {
        dirty = true;
    }

    public static void onTick(ServerTickEvent.Post event) {
        for (HeldLaptop laptop : List.copyOf(RUNNING.values())) {
            final ServerPlayer now = event.getServer().getPlayerList().getPlayer(laptop.player.getUUID());
            if (now != null) laptop.player = now; // Another one after a respawn.
            laptop.tick();
        }
    }

    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        for (HeldLaptop laptop : List.copyOf(RUNNING.values())) {
            if (laptop.player != event.getEntity()) continue;
            final ItemStack stack = laptop.stack();
            laptop.setBlockState(laptop.getBlockState().setValue(LaptopBlock.OPEN, false));
            if (!stack.isEmpty()) {
                laptop.write(stack);
                stack.remove(AtRf.HELD);
            }
            RUNNING.remove(laptop.worldPosition);
            laptop.setRemoved();
        }
    }

    public static void onServerStopped(ServerStoppedEvent event) {
        RUNNING.clear();
    }

    /** A player did something with a laptop, or a client hears that one did. */
    public static void act(Player player, HeldActPayload p) {
        final ComputerBlockEntity computer = find(player.level(), p.pos());
        if (!(computer instanceof HeldLaptop laptop)) {
            if (computer != null && player.level().isClientSide) computer.triggerEvent(p.id(), p.param()); // One that shares its block with other gear.
            return;
        }
        if (player.level().isClientSide) laptop.triggerEvent(p.id(), p.param());
        else if (p.id() == SHUT && laptop.player == player) laptop.shut();
    }

    // ---------------------------------------------------------------- client

    public static void hear(Level level, HeldPayload p) {
        HeldLaptop laptop = SHOWN.get(p.pos());
        if (laptop == null) {
            if (p.gone() || !p.open() || !(p.stack().getItem() instanceof LaptopItem item)) return;
            laptop = new HeldLaptop(p.pos(), shut(((LaptopBlock) item.getBlock()).kind), level, null, null);
            SHOWN.put(p.pos(), laptop);
        }
        final boolean open = p.open() && !p.gone(), opens = open && !laptop.open();
        laptop.showItem(p.stack());
        laptop.worker = p.pos().getX();
        laptop.showPercent(p.percent());
        laptop.screen.setMono(laptop.video() != null && laptop.video().monochrome());
        laptop.setBlockState(laptop.getBlockState().setValue(LaptopBlock.OPEN, open).setValue(DeskBlock.ON, p.on()).setValue(DeskBlock.LIT, open && p.on()));
        if (opens && level.isClientSide) onOpen.accept(laptop);
    }

    /** Moves everything that is drawn on by one tick. */
    public static void tickShown(Level level, Player viewer) {
        for (final Iterator<HeldLaptop> all = SHOWN.values().iterator(); all.hasNext(); ) {
            final HeldLaptop laptop = all.next();
            final Player carrier = level == laptop.level ? laptop.carrier() : null;
            if (carrier == null || viewer == null || carrier.distanceToSqr(viewer) > FORGET * FORGET || !laptop.open() && laptop.raise == 0 && laptop.screenTicks > 0) {
                laptop.setRemoved();
                all.remove();
                continue;
            }
            clientTick(level, laptop.worldPosition, laptop.getBlockState(), laptop);
            carrier.yBodyRot = Mth.rotLerp(0.4F, carrier.yBodyRot, carrier.getYHeadRot()); // It is held straight ahead.
            laptop.raisedBefore = laptop.raise;
            if (laptop.open()) laptop.raise = Math.min(RAISE_TICKS, laptop.raise + 1);
            else if (laptop.screenTicks > FOLDED) laptop.raise = Math.max(0, laptop.raise - 1);
        }
    }

    /** From 0, where it is carried, to 1 in front of the player. */
    public float raised(float partial) {
        return (raisedBefore + (raise - raisedBefore) * partial) / RAISE_TICKS;
    }

    /** Lets go of everything that is drawn, with the textures of the screens, when the player leaves the world. */
    public static void forgetShown() {
        SHOWN.values().forEach(HeldLaptop::setRemoved);
        SHOWN.clear();
    }

    /** The one that a player has in the hands, or null. */
    public static HeldLaptop shownBy(Player player) {
        for (HeldLaptop laptop : SHOWN.values()) if (laptop.worldPosition.getX() == player.getId()) return laptop;
        return null;
    }
}
