package kompsos.atrf.block;

import com.mojang.serialization.MapCodec;
import kompsos.atrf.AtRf;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Any piece of radio equipment. What it does is in its {@link GearBlockEntity}. */
public final class GearBlock extends BaseEntityBlock {
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    /** An antenna that hangs on the wall behind it. */
    public static final BooleanProperty WALL = BooleanProperty.create("wall");
    /** Opens the screen of a piece of equipment. Set on the client. */
    public static Consumer<GearBlockEntity> onOpen = gear -> {};

    public final Gear gear;
    private final Map<Direction, VoxelShape> shapes = new EnumMap<>(Direction.class), wallShapes = new EnumMap<>(Direction.class);

    public GearBlock(Gear gear, Properties properties) {
        super(properties);
        this.gear = gear;
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(WALL, false));
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            shapes.put(facing, Shapes.create(DeskBlock.toWorld(facing, gear.box)));
            wallShapes.put(facing, Shapes.create(DeskBlock.toWorld(facing, gear.wallBox)));
        }
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return simpleCodec(p -> new GearBlock(gear, p));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, WALL);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        final Direction side = context.getClickedFace();
        if (gear.antenna && side.getAxis().isHorizontal()) return defaultBlockState().setValue(FACING, side).setValue(WALL, true);
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        if (placer instanceof Player player && level.getBlockEntity(pos) instanceof VideoCameraBlockEntity camera) camera.aim(player);
        if (placer != null && level.getBlockEntity(pos) instanceof AntennaBlockEntity antenna) antenna.pointAlong(state.getValue(WALL) ? state.getValue(FACING).toYRot() : placer.getYRot());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return (state.getValue(WALL) ? wallShapes : shapes).get(state.getValue(FACING));
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return gear.create.apply(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, AtRf.GEAR_ENTITIES.get(gear).get(), (l, pos, s, entity) -> {
            if (l.isClientSide) {
                entity.moveCables();
                entity.clientTick();
            } else {
                entity.checkCables();
                entity.serverTick(l.getGameTime());
            }
        });
    }

    /** Sneaking players with something in their hand can still open the screen. */
    public static void onRightClick(PlayerInteractEvent.RightClickBlock event) {
        if (event.getLevel().getBlockState(event.getPos()).getBlock() instanceof GearBlock block && !block.gear.antenna && event.getEntity().isSecondaryUseActive()
                && !(event.getItemStack().getItem() instanceof CableItem)) event.setUseBlock(TriState.TRUE);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (stack.getItem() instanceof CableItem) return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
        if (hand != InteractionHand.MAIN_HAND || !(level.getBlockEntity(pos) instanceof GearBlockEntity entity)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (gear.antenna && !stack.isEmpty()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION; // So that blocks can be put against it.
        if (!entity.use(player, stack, DeskBlock.toModel(state, pos, hit.getLocation()), player.isSecondaryUseActive()) && level.isClientSide) onOpen.accept(entity);
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return InteractionResult.PASS;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof GearBlockEntity entity) {
            entity.unplugComputer();
            entity.spill();
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("tooltip.atrf.gear." + gear.id()).withStyle(ChatFormatting.GRAY));
        if (gear.antenna) {
            lines.add(AntennaBlockEntity.range(gear.aerial).withStyle(ChatFormatting.DARK_AQUA));
            lines.add(Component.translatable("tooltip.atrf.antenna.wall").withStyle(ChatFormatting.DARK_GRAY));
        }
    }
}
