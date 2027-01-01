package kompsos.atrf.block;

import com.mojang.serialization.MapCodec;
import kompsos.atrf.AtRf;
import kompsos.atrf.vm.Part;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** One block space with any of a computer, monitor, keyboard and mouse. The front faces {@link #FACING}. */
public final class DeskBlock extends BaseEntityBlock implements Spot.Shareable {
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    /** The computer here is on. */
    public static final BooleanProperty ON = BooleanProperty.create("on");
    /** The monitor here shows a picture. */
    public static final BooleanProperty LIT = BooleanProperty.create("lit");
    /** The lid of the computer here is up or moving. */
    public static final BooleanProperty OPEN = BooleanProperty.create("open");

    /** Which case the computer here is in. */
    public static final EnumProperty<Chassis> CHASSIS = EnumProperty.create("chassis", Chassis.class);

    /** What the client does when a player uses a piece, or a laptop when the piece is null. */
    public interface Use {
        void use(ComputerBlockEntity seat, Piece piece, boolean closeUp);
    }

    public static Use onUse = (seat, piece, closeUp) -> {};

    private record Form(BlockState state, int turn, Monitor monitor) {}

    private static final Map<Form, VoxelShape> OUTLINES = new ConcurrentHashMap<>(), COLLISIONS = new ConcurrentHashMap<>();

    public DeskBlock(Properties properties) {
        super(properties);
        BlockState state = defaultBlockState().setValue(FACING, Direction.NORTH).setValue(ON, false).setValue(LIT, false).setValue(OPEN, false).setValue(CHASSIS, Chassis.DELLSLATE_433D);
        // Computers from 0.1.0 were a computer, monitor and keyboard in one.
        for (Piece piece : Piece.values()) state = state.setValue(piece.property, piece != Piece.MOUSE);
        registerDefaultState(state);
    }

    // ---------------------------------------------------------------- shape

    /** Turns model coordinates (sixteenths, front to the north) into a position inside the block. */
    public static Vec3 toWorld(Direction facing, double x, double y, double z) {
        x /= 16;
        y /= 16;
        z /= 16;
        return switch (facing) {
            case EAST -> new Vec3(1 - z, y, x);
            case SOUTH -> new Vec3(1 - x, y, 1 - z);
            case WEST -> new Vec3(z, y, 1 - x);
            default -> new Vec3(x, y, z);
        };
    }

    /** The other way around, for a point in the world. */
    public static Vec3 toModel(BlockState state, BlockPos pos, Vec3 point) {
        final Vec3 p = point.subtract(Vec3.atLowerCornerOf(pos)).scale(16);
        return switch (state.getValue(FACING)) {
            case EAST -> new Vec3(p.z, p.y, 16 - p.x);
            case SOUTH -> new Vec3(16 - p.x, p.y, 16 - p.z);
            case WEST -> new Vec3(16 - p.z, p.y, p.x);
            default -> p;
        };
    }

    public static AABB toWorld(Direction facing, AABB box) {
        return new AABB(toWorld(facing, box.minX, box.minY, box.minZ), toWorld(facing, box.maxX, box.maxY, box.maxZ));
    }

    private static VoxelShape shape(Form form, boolean detailed) {
        final BlockState state = form.state;
        final List<AABB> boxes = new ArrayList<>();
        for (Piece piece : Piece.values()) {
            if (!piece.in(state)) continue;
            if (piece == Piece.MONITOR) {
                boxes.addAll(Piece.monitorBoxes(state, form.monitor, form.turn));
                continue;
            }
            if (piece != Piece.CASE || !state.getValue(OPEN) || !detailed) {
                boxes.add(piece.box(state, form.monitor));
                continue;
            }
            // An open case is hollow, so that players can reach the parts.
            final AABB box = Chassis.FLAT;
            final List<AABB> inside = new ArrayList<>();
            inside.add(new AABB(box.minX, 0, box.minZ, box.maxX, 0.9, box.maxZ));
            inside.add(new AABB(box.minX, 0, box.minZ, box.maxX, 4, box.minZ + 0.5));
            inside.add(new AABB(box.minX, 0, box.maxZ - 0.5, box.maxX, 4, box.maxZ));
            inside.add(new AABB(box.minX, 0, box.minZ, box.minX + 0.5, 4, box.maxZ));
            inside.add(new AABB(box.maxX - 0.5, 0, box.minZ, box.maxX, 4, box.maxZ));
            inside.add(Chassis.LID);
            final Chassis kind = state.getValue(CHASSIS);
            if (kind.server) inside.add(new AABB(box.minX, -Chassis.LIFT, box.minZ, box.maxX, 0.5, box.maxZ));
            for (Slot slot : kind.slots()) if (!slot.outside() && !slot.bay()) inside.add(slot.reach);
            for (AABB flat : inside) boxes.add(kind.fromCase(flat));
        }
        VoxelShape shape = Shapes.empty();
        for (AABB box : boxes) shape = Shapes.or(shape, Shapes.create(toWorld(state.getValue(FACING), box)));
        return shape;
    }

    private static Form form(BlockState state, BlockGetter level, BlockPos pos) {
        return Piece.MONITOR.in(state) && Spot.at(level, pos) instanceof DeskBlockEntity desk ? new Form(state, desk.turn(), desk.monitor()) : new Form(state, 0, Monitor.VIEWSCULK_14);
    }

    /** The outline of pieces that aren't there yet. */
    static VoxelShape outline(BlockState state, Monitor monitor) {
        return OUTLINES.computeIfAbsent(new Form(state, 0, Piece.MONITOR.in(state) ? monitor : Monitor.VIEWSCULK_14), s -> shape(s, true));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return OUTLINES.computeIfAbsent(form(state, level, pos), s -> shape(s, true));
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return COLLISIONS.computeIfAbsent(form(state, level, pos), s -> shape(s, false));
    }

    // ---------------------------------------------------------------- state

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return simpleCodec(DeskBlock::new);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, ON, LIT, OPEN, CHASSIS);
        for (Piece piece : Piece.values()) builder.add(piece.property);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new DeskBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, AtRf.DESK_ENTITY.get(), level.isClientSide ? DeskBlockEntity::clientTick : DeskBlockEntity::serverTick);
    }

    // ---------------------------------------------------------------- using

    /** Sneaking and clicking opens the close-up view, also with something in hand. */
    public static void onRightClick(PlayerInteractEvent.RightClickBlock event) {
        final ItemStack stack = event.getItemStack();
        final BlockState state = Spot.state(event.getLevel(), Spot.aim(event.getLevel(), event.getHitVec()).getBlockPos());
        if ((state.getBlock() instanceof DeskBlock || state.getBlock() instanceof LaptopBlock && state.getValue(OPEN)) && event.getEntity().isSecondaryUseActive()
                && !(stack.getItem() instanceof Placing.Item) && !(stack.getItem() instanceof CableItem)) event.setUseBlock(TriState.TRUE);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(Spot.at(level, pos) instanceof DeskBlockEntity desk)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (stack.getItem() instanceof CableItem) return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION; // It plugs itself in.
        final ItemInteractionResult done = ItemInteractionResult.sidedSuccess(level.isClientSide);
        if (stack.getItem() instanceof PieceItem item) {
            if (item.piece.in(state) || player.isSecondaryUseActive()) return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION; // Next to it instead.
            if (level.isClientSide) return done;
            if (item.piece == Piece.MONITOR && state.getValue(OPEN)) return say(player, "close_first");
            if (item.piece == Piece.MONITOR) desk.expect(item.monitor);
            if (!Piece.together(item.piece, item.chassis, state, desk.monitor())) return say(player, desk.monitor().stacks() ? "tower" : "too_large");
            final SharedBlockEntity home = Spot.home(desk);
            if (home != null && !home.canGrow(Spot.slot(pos), (item.piece == Piece.CASE ? state.setValue(CHASSIS, item.chassis) : state).setValue(item.piece.property, true))) return say(player, "no_space");
            desk.put(item.piece, stack, player);
            stack.consume(1, player);
            level.playSound(null, pos, soundType.getPlaceSound(), SoundSource.BLOCKS, 0.8F, 1);
            return done;
        }
        final Vec3 point = toModel(state, pos, hit.getLocation());
        final boolean tool = stack.is(AtRf.SCREWDRIVER);
        final Part part = PartItem.of(stack);
        if (player.isSecondaryUseActive() || !tool && part == null || Piece.at(desk, point) != Piece.CASE && !desk.kind().lid().inflate(0.1).contains(point)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (level.isClientSide) return done;
        desk.by(player);
        final Vec3 inCase = desk.kind().toCase(point);
        if (tool) return useScrewdriver(state, player, desk, inCase);
        if (part.kind == Part.Kind.DISC) return desk.useDrive(desk.discSlot(), stack, player);
        if (part.kind == Part.Kind.USB) return desk.useDrive(desk.usbSlot(), stack, player);
        if (part.kind == Part.Kind.FLOPPY) return say(player, "floppy");

        if (!desk.lidOpen() && !(part.kind == Part.Kind.DISK && desk.kind().server)) return say(player, "open_first");
        if (state.getValue(ON)) return say(player, "switch_off");
        return fit(desk, stack, part, inCase, player);
    }

    /** Puts a part from the hand into the slot the player points at, or the first one that it fits. */
    static ItemInteractionResult fit(ComputerBlockEntity desk, ItemStack stack, Part part, Vec3 point, Player player) {
        final String refused = desk.refuses(part);
        if (refused != null) return say(player, refused);
        final Slot slot = freeSlot(desk, part, Slot.at(desk.slots(), point));
        if (slot == null) return say(player, "no_room");
        desk.setPart(slot, stack.copyWithCount(1));
        if (stack.has(AtRf.DISK)) stack.shrink(1); // Also in creative, so that no two disks hold the same files.
        else stack.consume(1, player);
        told(player, "fitted", desk.part(slot));
        return ItemInteractionResult.CONSUME;
    }

    private static ItemInteractionResult useScrewdriver(BlockState state, Player player, DeskBlockEntity desk, Vec3 point) {
        if (Piece.MONITOR.in(state)) return say(player, "monitor_first");
        if (desk.lidOpen()) return say(player, "close_first");
        desk.turnScrew(nearestScrew(point));
        return ItemInteractionResult.CONSUME;
    }

    /** @param point in the units of a case that lies flat, as for everything inside */
    public static int nearestScrew(Vec3 point) {
        return point.distanceToSqr(Chassis.SCREWS[0]) < point.distanceToSqr(Chassis.SCREWS[1]) ? 0 : 1;
    }

    /** The slot the player points at when this part fits there, or else the first free one of its kind. */
    private static Slot freeSlot(ComputerBlockEntity desk, Part part, Slot wanted) {
        if (wanted != null && wanted.fits(part) && desk.part(wanted).isEmpty()) return wanted;
        for (Slot slot : desk.slots()) if (slot.fits(part) && desk.part(slot).isEmpty()) return slot;
        return null;
    }

    /** The slot with a part in it that a player points at. In the disk bay the upper disk comes first. */
    public static Slot aimedPart(DeskBlockEntity desk, Vec3 point) {
        final Slot bay = Slot.bayAt(desk.slots(), point), slot = Slot.at(desk.slots(), point);
        if (bay != null) return bay;
        if (slot != null && slot.bay()) return null; // Its front is the only way in.
        if (slot == null || slot.kind != Part.Kind.DISK) return slot;
        return desk.part(Slot.DISK2).isEmpty() ? Slot.DISK1 : slot;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(Spot.at(level, pos) instanceof DeskBlockEntity desk)) return InteractionResult.PASS;
        final InteractionResult done = InteractionResult.sidedSuccess(level.isClientSide);
        final Vec3 point = toModel(state, pos, hit.getLocation());
        final boolean closeUp = player.isSecondaryUseActive();
        final Vec3 inCase = desk.kind().toCase(point);
        final boolean lid = state.getValue(OPEN) && desk.kind().lid().inflate(0.1).contains(point);
        final Piece piece = lid ? Piece.CASE : Piece.at(desk, point);
        if (piece == null) return InteractionResult.PASS;
        if (piece == Piece.CASE && !closeUp) {
            if (!level.isClientSide) desk.by(player);
            final boolean top = !desk.lidOpen() && !Piece.MONITOR.in(state) && inCase.y > 3.9 && desk.screwsOut();
            final Slot slot = lid ? null : desk.lidOpen() ? aimedPart(desk, inCase) : Slot.bayAt(desk.slots(), inCase);
            if (!lid && slot == null && desk.kind().usb.inflate(0.3, 0.3, desk.part(desk.usbSlot()).isEmpty() ? 0.3 : 3).contains(point)) {
                if (!level.isClientSide) desk.useDrive(desk.usbSlot(), ItemStack.EMPTY, player);
                return done;
            }
            if (!lid && slot == null && desk.kind().disc.inflate(0.3).contains(point)) {
                if (!level.isClientSide) desk.useDrive(desk.discSlot(), ItemStack.EMPTY, player);
                return done;
            }
            if (!lid && slot == null && desk.kind().button.inflate(0.6, 0.6, 0.3).contains(point)) {
                if (!level.isClientSide) desk.pressPower();
                return done;
            }
            if (lid || top) {
                if (!level.isClientSide) desk.moveLid();
                return done;
            }
            if (state.getValue(OPEN) || slot != null) {
                if (!level.isClientSide && slot != null && !desk.part(slot).isEmpty()) takePart(state, player, desk, slot);
                return done;
            }
        }
        if (level.isClientSide) onUse.use(desk, piece, closeUp);
        return done;
    }

    private static void takePart(BlockState state, Player player, DeskBlockEntity desk, Slot slot) {
        if (state.getValue(ON)) {
            say(player, "switch_off");
            return;
        }
        if (desk.cableOf(slot) >= 0) {
            say(player, desk.cableOf(slot) == DeskBlockEntity.DISPLAY ? "unplug_display" : "unplug_card");
            return;
        }
        if (slot == Slot.BOARD && desk.holdsBoard() != null) {
            say(player, desk.holdsBoard());
            return;
        }
        handOver(player, desk.takePart(slot));
    }

    static void handOver(Player player, ItemStack stack) {
        told(player, "taken", stack);
        if (player.getMainHandItem().isEmpty()) player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        else if (!player.addItem(stack)) player.drop(stack, false);
    }

    static void told(Player player, String key, ItemStack part) {
        player.displayClientMessage(Component.translatable("message.atrf.case." + key, ((PartItem) part.getItem()).label()), true);
    }

    static ItemInteractionResult say(Player player, String key) {
        player.displayClientMessage(Component.translatable("message.atrf.case." + key), true);
        return ItemInteractionResult.CONSUME;
    }

    // ---------------------------------------------------------------- taking away

    /** The piece a player looks at. */
    private static Piece aimed(DeskBlockEntity desk, BlockState state, BlockPos pos, Player player) {
        final Vec3 eye = player.getEyePosition(), end = eye.add(player.getViewVector(1).scale(player.blockInteractionRange() + 1));
        Piece best = null;
        double nearest = Double.MAX_VALUE;
        for (Piece piece : Piece.values()) {
            if (!piece.in(state)) continue;
            final AABB box = piece.box(state, desk.monitor());
            Vec3 from = toModel(state, pos, Spot.in(desk, eye)), to = toModel(state, pos, Spot.in(desk, end));
            if (piece == Piece.MONITOR) {
                from = Piece.toMonitor(state, desk.turn(), from);
                to = Piece.toMonitor(state, desk.turn(), to);
            }
            final double distance = box.contains(from) ? 0 : box.clip(from, to).map(from::distanceToSqr).orElse(Double.MAX_VALUE);
            if (distance < nearest) {
                nearest = distance;
                best = piece;
            }
        }
        return best;
    }

    @Override
    public boolean turns(BlockState state) {
        return !Piece.MONITOR.in(state); // It already looks at the player who places it.
    }

    @Override
    public List<ItemStack> kept(BlockEntity entity) {
        return entity instanceof DeskBlockEntity desk && desk.hasUsedDisk() ? List.of(desk.stackOf(Piece.CASE)) : List.of();
    }

    static int count(BlockState state) {
        int count = 0;
        for (Piece piece : Piece.values()) if (piece.in(state)) count++;
        return count;
    }

    /** Takes only the piece the player looks at, when there are more in this space. */
    @Override
    public boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos pos, Player player, boolean willHarvest, FluidState fluid) {
        if (!(Spot.at(level, pos) instanceof DeskBlockEntity desk)) return super.onDestroyedByPlayer(state, level, pos, player, willHarvest, fluid);
        // In creative nothing drops, but files shouldn't get lost.
        final boolean keep = player.isCreative() && desk.hasUsedDisk();
        if (count(state) == 1) {
            if (!level.isClientSide) for (ItemStack stack : player.isCreative() ? kept(desk) : List.<ItemStack>of()) popResource(level, pos, stack);
            return super.onDestroyedByPlayer(state, level, pos, player, willHarvest, fluid);
        }
        final Piece piece = aimed(desk, state, pos, player);
        if (piece == null || level.isClientSide) return false;
        final ItemStack stack = desk.remove(piece);
        if (!player.isCreative() || keep && piece == Piece.CASE) popResource(level, pos, stack);
        return false;
    }

    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder builder) {
        final List<ItemStack> drops = new ArrayList<>();
        if (builder.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof DeskBlockEntity desk) {
            for (Piece piece : Piece.values()) if (piece.in(state)) drops.add(desk.stackOf(piece));
        }
        return drops;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && Spot.at(level, pos) instanceof DeskBlockEntity desk) desk.unplugAll();
        if (!(pos instanceof Spot)) super.onRemove(state, level, pos, newState, movedByPiston); // A piece in a shared block has no block entity of its own there.
    }

    @Override
    public ItemStack getCloneItemStack(BlockState state, HitResult target, LevelReader level, BlockPos pos, Player player) {
        final DeskBlockEntity there = Spot.at(level, pos) instanceof DeskBlockEntity desk ? desk : null;
        final Piece piece = there == null ? null : Piece.at(there, toModel(state, pos, target.getLocation()));
        if (piece == Piece.MONITOR) return there.stackOf(piece);
        return new ItemStack(piece == null || piece == Piece.CASE ? AtRf.CASES.get(state.getValue(CHASSIS)).get() : piece.item());
    }
}
