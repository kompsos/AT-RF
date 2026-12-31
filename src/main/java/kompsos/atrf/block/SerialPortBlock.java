package kompsos.atrf.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/**
 * Sits on any side of a block, as large as that side is. Powers that block the way a repeater would, and reads the
 * signal the block gives off the way a comparator would. {@link #FACING} points away from the block.
 */
public final class SerialPortBlock extends BaseEntityBlock implements Spot.Shareable {
    public static final DirectionProperty FACING = DirectionalBlock.FACING;
    public static final IntegerProperty POWER = BlockStateProperties.POWER;

    /** True while a port reads its block, so that it doesn't read back what it sends itself. */
    private static boolean reading;

    public SerialPortBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.UP).setValue(POWER, 0));
    }

    /** The block the port is attached to. */
    public static BlockPos support(BlockPos pos, BlockState state) {
        return Spot.block(pos).relative(state.getValue(FACING).getOpposite());
    }

    /** What it is attached to: the block, or one of the pieces of gear in a shared one. */
    public static BlockPos device(Level level, BlockPos pos, BlockState state) {
        final BlockPos support = support(pos, state);
        return level.getBlockEntity(support) instanceof SharedBlockEntity shared
                ? shared.nearest(fit(level, pos, state).behind(state.getValue(FACING)).add(Vec3.atLowerCornerOf(state.getValue(FACING).getNormal()))) : support;
    }

    /** How it fits on the side of its block. */
    public static PortFit fit(BlockGetter level, BlockPos pos, BlockState state) {
        final BlockPos support = support(pos, state);
        return PortFit.of(level, support, level.getBlockState(support), state.getValue(FACING));
    }

    @Override
    public boolean moves(BlockState state) {
        return false;
    }

    @Override
    public VoxelShape room(BlockState state, BlockGetter level, BlockPos pos) {
        return fit(level, pos, state).room(state.getValue(FACING));
    }

    /** Signal from 0 to 15 that the block behind the port gives off. */
    static int read(Level level, BlockPos pos, BlockState state) {
        final BlockPos support = support(pos, state);
        final BlockState block = level.getBlockState(support);
        reading = true;
        try {
            final int signal = level.getSignal(support, state.getValue(FACING).getOpposite());
            return block.hasAnalogOutputSignal() ? Math.max(signal, block.getAnalogOutputSignal(level, support)) : signal;
        } finally {
            reading = false;
        }
    }

    static void drive(Level level, BlockPos pos, BlockState state, int power) {
        if (!(state.getBlock() instanceof SerialPortBlock) || state.getValue(POWER) == power) return; // It may be gone already.
        Spot.set(level, pos, state.setValue(POWER, power), UPDATE_ALL);
        level.updateNeighborsAt(support(pos, state), state.getBlock());
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return simpleCodec(SerialPortBlock::new);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, POWER);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        final BlockState state = defaultBlockState().setValue(FACING, context.getClickedFace());
        return state.canSurvive(context.getLevel(), context.getClickedPos()) ? state : null;
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        final BlockState block = level.getBlockState(support(pos, state));
        return !block.canBeReplaced() && !(block.getBlock() instanceof SerialPortBlock);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        return direction == state.getValue(FACING).getOpposite() && !state.canSurvive(level, pos)
                ? Blocks.AIR.defaultBlockState() : super.updateShape(state, direction, neighbor, level, pos, neighborPos);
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
    protected boolean isSignalSource(BlockState state) {
        return true;
    }

    @Override
    protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return !reading && direction == state.getValue(FACING) ? state.getValue(POWER) : 0;
    }

    @Override
    protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return getSignal(state, level, pos, direction);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.ENTITYBLOCK_ANIMATED; // Its plate has the size of the block behind it.
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return fit(level, pos, state).shape(state.getValue(FACING));
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SerialPortBlockEntity(pos, state);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!player.isSecondaryUseActive()) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!(Spot.at(level, pos) instanceof SerialPortBlockEntity port) || port.computer() == null) return InteractionResult.PASS;
        if (!level.isLoaded(port.computer()) || !(Spot.at(level, port.computer()) instanceof ComputerBlockEntity computer)) {
            port.setComputer(null);
            return InteractionResult.CONSUME;
        }
        final int com = computer.unplug(port.getBlockPos());
        level.playSound(null, pos, SoundEvents.TRIPWIRE_CLICK_OFF, SoundSource.BLOCKS, 0.6F, 1.2F);
        player.displayClientMessage(Component.translatable("message.atrf.cable.unplugged", com + 1), true);
        return InteractionResult.CONSUME;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock())) {
            if (Spot.at(level, pos) instanceof SerialPortBlockEntity port && port.computer() != null
                    && level.isLoaded(port.computer()) && Spot.at(level, port.computer()) instanceof ComputerBlockEntity computer) {
                computer.unplug(port.getBlockPos());
            }
            if (state.getValue(POWER) > 0) level.updateNeighborsAt(support(pos, state), this);
        }
        if (!(pos instanceof Spot)) super.onRemove(state, level, pos, newState, movedByPiston); // A piece in a shared block has no block entity of its own there.
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("tooltip.atrf.serial_port").withStyle(ChatFormatting.GRAY));
    }
}
