package kompsos.atrf.block;

import com.mojang.serialization.MapCodec;
import kompsos.atrf.AtRf;
import kompsos.atrf.vm.Part;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A laptop. The screen folds, and the whole thing can lie upside down to be worked on. Model units are
 * sixteenths with the front to the north, and stay the same when it is upside down.
 */
public final class LaptopBlock extends BaseEntityBlock implements Spot.Shareable {
    /** The screen is up. */
    public static final BooleanProperty OPEN = DeskBlock.OPEN;
    /** It lies on its closed screen. */
    public static final BooleanProperty FLIPPED = BooleanProperty.create("flipped");
    /** The cover on the bottom is up. */
    public static final BooleanProperty COVER_OPEN = BooleanProperty.create("cover_open");

    public static final double BASE = 1.8, HEIGHT = 2.8, HINGE_Z = 12.4, SCREEN = 10.4, ANGLE = 105;
    private static final double RISE = Math.sin(Math.toRadians(ANGLE)), LEAN = -Math.cos(Math.toRadians(ANGLE));
    public static final AABB BODY = new AABB(1, 0, 2, 15, HEIGHT, 12.6), LOWER = BODY.setMaxY(BASE);
    /** The cover on the bottom, shut and standing up, and its screws. */
    public static final AABB COVER = new AABB(2, 2.5, 6.6, 14, HEIGHT, 12.2), COVER_UP = new AABB(2, HEIGHT, 12.2, 14, 8.4, 12.5);
    public static final Vec3[] SCREWS = {new Vec3(3, HEIGHT, 7.4), new Vec3(13, HEIGHT, 7.4)};
    public static final AABB BUTTON = new AABB(1.8, BASE, 11, 3.2, BASE + 0.3, 11.9);
    /** The disc drive, in the right side. */
    public static final AABB DRIVE = new AABB(0.8, 0.3, 6, 1.1, 1.5, 10.4);
    /** The USB socket, in front of it. */
    public static final AABB USB = new AABB(0.8, 0.5, 3.4, 1.1, 1.1, 4.7);
    /** Above this height a click is on the edge of the screen. */
    private static final double RIM = BASE + 9 * RISE;

    private static final Map<BlockState, VoxelShape> OUTLINES = new ConcurrentHashMap<>();

    public final LaptopKind kind;

    public LaptopBlock(LaptopKind kind, Properties properties) {
        super(properties);
        this.kind = kind;
        registerDefaultState(defaultBlockState().setValue(DeskBlock.FACING, Direction.NORTH).setValue(DeskBlock.ON, false).setValue(DeskBlock.LIT, false)
                .setValue(OPEN, false).setValue(FLIPPED, false).setValue(COVER_OPEN, false));
    }

    // ---------------------------------------------------------------- shape

    /** A point on the open screen: how far from the hinge, and how far in front of the glass. */
    public static Vec3 onScreen(double x, double up, double out) {
        return new Vec3(x, BASE + up * RISE + out * LEAN, HINGE_Z + up * LEAN - out * RISE);
    }

    private static VoxelShape shape(BlockState state) {
        final List<AABB> boxes = new ArrayList<>();
        if (state.getValue(OPEN)) {
            boxes.add(LOWER);
            for (int i = 0; i < 5; i++) {
                final Vec3 low = onScreen(1, SCREEN * i / 5, 0), high = onScreen(15, SCREEN * (i + 1) / 5, 0);
                boxes.add(new AABB(low.x, low.y, low.z, high.x, high.y, Math.min(16, high.z + 1)));
            }
        } else if (state.getValue(COVER_OPEN)) {
            boxes.add(BODY.setMaxY(1.2));
            boxes.add(new AABB(1, 0, 2, 15, HEIGHT, 6.6));
            boxes.add(new AABB(1, 0, 12.2, 15, HEIGHT, 12.6));
            boxes.add(new AABB(1, 0, 6.6, 2, HEIGHT, 12.2));
            boxes.add(new AABB(14, 0, 6.6, 15, HEIGHT, 12.2));
            boxes.add(COVER_UP);
            for (Slot slot : Slot.LAPTOP) if (slot != Slot.LAPTOP_BATTERY) boxes.add(slot.reach);
        } else boxes.add(BODY);
        VoxelShape shape = Shapes.empty();
        for (AABB box : boxes) shape = Shapes.or(shape, Shapes.create(DeskBlock.toWorld(state.getValue(DeskBlock.FACING), box)));
        return shape;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return OUTLINES.computeIfAbsent(state, LaptopBlock::shape);
    }

    // ---------------------------------------------------------------- state

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return simpleCodec(p -> new LaptopBlock(kind, p));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(DeskBlock.FACING, DeskBlock.ON, DeskBlock.LIT, OPEN, FLIPPED, COVER_OPEN);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(DeskBlock.FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(DeskBlock.FACING, rotation.rotate(state.getValue(DeskBlock.FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(DeskBlock.FACING)));
    }

    /** Everything on a laptop moves, so its renderer draws all of it. */
    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.ENTITYBLOCK_ANIMATED;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new LaptopBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, AtRf.LAPTOP_ENTITY.get(), level.isClientSide ? ComputerBlockEntity::clientTick : LaptopBlockEntity::serverTick);
    }

    // ---------------------------------------------------------------- using

    /** What a player points at. */
    public enum Aim {SCREEN, EDGE, KEYS, BUTTON, SHUT, SCREW, COVER, PART, BOTTOM, DRIVE, USB}

    public static Aim aim(LaptopBlockEntity laptop, Vec3 point) {
        final BlockState state = laptop.getBlockState();
        if (!state.getValue(FLIPPED) && DRIVE.contains(point)) return Aim.DRIVE;
        if (!state.getValue(FLIPPED) && USB.contains(point)) return Aim.USB;
        if (state.getValue(OPEN)) {
            if (BUTTON.inflate(0.1).contains(point)) return Aim.BUTTON;
            if (point.y < BASE + 0.1) return Aim.KEYS;
            final boolean behind = point.z - HINGE_Z - (point.y - BASE) * LEAN / RISE > 0.75;
            return behind || point.y > RIM ? Aim.EDGE : Aim.SCREEN;
        }
        if (!state.getValue(FLIPPED)) return Aim.SHUT;
        if (Slot.LAPTOP_BATTERY.box.inflate(0.05).contains(point)) return Aim.PART;
        if (state.getValue(COVER_OPEN)) {
            if (COVER_UP.inflate(0.1).contains(point)) return Aim.COVER;
            return Slot.at(Slot.LAPTOP, point) == null ? Aim.BOTTOM : Aim.PART;
        }
        if (!COVER.inflate(0.05).contains(point)) return Aim.BOTTOM;
        return nearScrew(point) >= 0 ? Aim.SCREW : Aim.COVER;
    }

    /** The screw a player points at, or -1. */
    public static int nearScrew(Vec3 point) {
        for (int i = 0; i < SCREWS.length; i++) if (Math.abs(point.x - SCREWS[i].x) < 1.8 && Math.abs(point.z - SCREWS[i].z) < 1.5) return i;
        return -1;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(Spot.at(level, pos) instanceof LaptopBlockEntity laptop)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (stack.getItem() instanceof CableItem) return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION; // It plugs itself in.
        final boolean tool = stack.is(AtRf.SCREWDRIVER);
        final Part part = PartItem.of(stack);
        if (!tool && part == null || player.isSecondaryUseActive()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (level.isClientSide) return ItemInteractionResult.SUCCESS;
        laptop.by(player);
        final Vec3 point = DeskBlock.toModel(state, pos, hit.getLocation());
        if (part != null && !state.getValue(FLIPPED)) {
            if (part.kind == Part.Kind.DISC) return laptop.useDrive(laptop.discSlot(), stack, player);
            if (part.kind == Part.Kind.USB) return laptop.useDrive(laptop.usbSlot(), stack, player);
        }
        if (part != null && part.kind == Part.Kind.FLOPPY) return DeskBlock.say(player, "floppy");
        if (!state.getValue(FLIPPED)) {
            if (part != null) return DeskBlock.say(player, "turn_over");
            if (state.getValue(OPEN)) return DeskBlock.say(player, "shut_laptop");
            if (laptop.hasCables()) return DeskBlock.say(player, "unplug_first");
            turnOver(state, level, pos);
            return ItemInteractionResult.CONSUME;
        }
        final Aim aim = aim(laptop, point);
        if (tool) {
            if (state.getValue(COVER_OPEN)) return DeskBlock.say(player, "close_cover");
            if (aim == Aim.SCREW || aim == Aim.COVER) laptop.turnScrew(point.x < 8 ? 0 : 1);
            else return turnBack(state, level, pos, player, laptop);
            return ItemInteractionResult.CONSUME;
        }
        if (part.kind != Part.Kind.BATTERY && !state.getValue(COVER_OPEN)) return DeskBlock.say(player, "open_cover");
        return DeskBlock.fit(laptop, stack, part, point, player);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(Spot.at(level, pos) instanceof LaptopBlockEntity laptop)) return InteractionResult.PASS;
        final InteractionResult done = InteractionResult.sidedSuccess(level.isClientSide);
        final Vec3 point = DeskBlock.toModel(state, pos, hit.getLocation());
        final Aim aim = aim(laptop, point);
        final boolean closeUp = player.isSecondaryUseActive();
        if (aim == Aim.SCREEN || aim == Aim.KEYS || closeUp && state.getValue(OPEN)) {
            if (level.isClientSide) DeskBlock.onUse.use(laptop, null, closeUp);
            return done;
        }
        if (level.isClientSide) return done;
        laptop.by(player);
        switch (aim) {
            case BUTTON -> {
                laptop.pressPower();
                if (!laptop.isOn() && !laptop.hasPower()) player.displayClientMessage(Component.translatable("message.atrf.use.no_power"), true);
            }
            case DRIVE -> laptop.useDrive(laptop.discSlot(), ItemStack.EMPTY, player);
            case USB -> laptop.useDrive(laptop.usbSlot(), ItemStack.EMPTY, player);
            case SHUT, EDGE -> {
                final SharedBlockEntity home = Spot.home(laptop);
                if (home != null && !state.getValue(OPEN) && !home.canGrow(Spot.slot(pos), state.setValue(OPEN, true))) {
                    DeskBlock.say(player, "no_space");
                    return done;
                }
                Spot.set(level, pos, state.cycle(OPEN).setValue(DeskBlock.LIT, false), Block.UPDATE_ALL);
                level.playSound(null, pos, aim == Aim.SHUT ? SoundEvents.WOODEN_TRAPDOOR_OPEN : SoundEvents.WOODEN_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.4F, 1.8F);
            }
            case SCREW, COVER -> {
                if (!state.getValue(COVER_OPEN) && !laptop.screwsOut()) DeskBlock.say(player, "cover_screws");
                else {
                    laptop.moveLid();
                    Spot.set(level, pos, laptop.getBlockState().setValue(COVER_OPEN, laptop.lidOpen()), Block.UPDATE_ALL);
                }
            }
            case PART -> {
                final Slot slot = Slot.at(Slot.LAPTOP, point);
                if (slot != null && !laptop.part(slot).isEmpty()) take(state, player, laptop, slot);
            }
            default -> turnBack(state, level, pos, player, laptop);
        }
        return done;
    }

    /** The battery comes out at any time. Without redstone power the laptop then stops at once. */
    private static void take(BlockState state, Player player, LaptopBlockEntity laptop, Slot slot) {
        if (slot != Slot.LAPTOP_BATTERY && state.getValue(DeskBlock.ON)) DeskBlock.say(player, "switch_off");
        else DeskBlock.handOver(player, laptop.takePart(slot));
    }

    private static ItemInteractionResult turnBack(BlockState state, Level level, BlockPos pos, Player player, LaptopBlockEntity laptop) {
        if (state.getValue(COVER_OPEN)) return DeskBlock.say(player, "close_cover");
        if (laptop.screwOut(0) || laptop.screwOut(1)) return DeskBlock.say(player, "tighten_first");
        turnOver(state, level, pos);
        return ItemInteractionResult.CONSUME;
    }

    private static void turnOver(BlockState state, Level level, BlockPos pos) {
        Spot.set(level, pos, state.cycle(FLIPPED), Block.UPDATE_ALL);
        level.playSound(null, pos, SoundEvents.ARMOR_EQUIP_GENERIC.value(), SoundSource.BLOCKS, 0.8F, 1.2F);
    }

    // ---------------------------------------------------------------- taking away

    @Override
    public List<ItemStack> kept(BlockEntity entity) {
        return entity instanceof LaptopBlockEntity laptop && laptop.hasUsedDisk() ? List.of(laptop.toItem()) : List.of();
    }

    @Override
    public boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos pos, Player player, boolean willHarvest, FluidState fluid) {
        // In creative nothing drops, but files shouldn't get lost.
        if (!level.isClientSide && player.isCreative()) for (ItemStack stack : kept(Spot.at(level, pos))) popResource(level, pos, stack);
        return super.onDestroyedByPlayer(state, level, pos, player, willHarvest, fluid);
    }

    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder builder) {
        return builder.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof LaptopBlockEntity laptop ? List.of(laptop.toItem()) : List.of();
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && Spot.at(level, pos) instanceof LaptopBlockEntity laptop) laptop.unplugComputer();
        if (!(pos instanceof Spot)) super.onRemove(state, level, pos, newState, movedByPiston); // A piece in a shared block has no block entity of its own there.
    }
}
