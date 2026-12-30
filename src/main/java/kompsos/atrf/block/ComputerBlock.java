package kompsos.atrf.block;

import com.mojang.serialization.MapCodec;
import kompsos.atrf.AtRf;
import kompsos.atrf.vm.MachineSpec;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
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
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** A desktop computer with its monitor and keyboard. The front faces {@link #FACING}. */
public final class ComputerBlock extends BaseEntityBlock {
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final BooleanProperty ON = BooleanProperty.create("on");

    /** Opens the screen. Set by the client. */
    public static Consumer<ComputerBlockEntity> openScreen = computer -> {};

    // Boxes in sixteenths of a block, for a computer facing north: keyboard, case, monitor.
    private static final double[][] BOXES = {{2, 0, 0, 14, 1, 4}, {1, 0, 5, 15, 4, 16}, {2, 4, 5.4, 14, 16, 15}};
    private static final Map<Direction, VoxelShape> SHAPES = new EnumMap<>(Direction.class);

    static {
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            VoxelShape shape = Shapes.empty();
            for (double[] b : BOXES) {
                final Vec3 p = toWorld(facing, b[0], b[1], b[2]), q = toWorld(facing, b[3], b[4], b[5]);
                shape = Shapes.or(shape, Shapes.create(new AABB(p, q)));
            }
            SHAPES.put(facing, shape);
        }
    }

    public ComputerBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(ON, false));
    }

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

    private static boolean isPowerButton(Direction facing, Vec3 hit) {
        final Vec3 corner = toWorld(facing, 0.8, 0, 4), other = toWorld(facing, 5, 4, 5.2);
        return new AABB(corner, other).inflate(0.01).contains(hit);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return simpleCodec(ComputerBlock::new);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, ON);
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
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ComputerBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, AtRf.COMPUTER_ENTITY.get(),
                level.isClientSide ? ComputerBlockEntity::clientTick : ComputerBlockEntity::serverTick);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        // Let the cable plug itself in instead of opening the screen.
        return stack.is(AtRf.SERIAL_CABLE) ? ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION : ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof ComputerBlockEntity computer)) return InteractionResult.PASS;
        if (isPowerButton(state.getValue(FACING), hit.getLocation().subtract(Vec3.atLowerCornerOf(pos)))) {
            if (!level.isClientSide) computer.pressPower();
        } else if (level.isClientSide) openScreen.accept(computer);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof ComputerBlockEntity computer) computer.unplugAll();
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> lines, TooltipFlag flag) {
        final MachineSpec spec = MachineSpec.DELLSLATE_433;
        for (String line : List.of(spec.cpu() + " " + spec.cpuMhz() + " MHz", spec.ram() + " " + spec.ramMb() + " MB",
                spec.disk() + " " + spec.diskMb() + " MB", spec.gpu())) {
            lines.add(Component.literal(line).withStyle(ChatFormatting.GRAY));
        }
        if (stack.has(AtRf.DISK)) lines.add(Component.translatable("tooltip.atrf.disk").withStyle(ChatFormatting.DARK_GREEN));
    }
}
