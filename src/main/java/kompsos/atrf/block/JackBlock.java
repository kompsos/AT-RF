package kompsos.atrf.block;

import com.mojang.serialization.MapCodec;
import kompsos.atrf.vm.Modem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.InteractionHand;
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
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/** A phone jack on any side of a block. Click it to see its number. */
public final class JackBlock extends BaseEntityBlock implements Spot.Shareable {
    public static final DirectionProperty FACING = DirectionalBlock.FACING;

    public JackBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return simpleCodec(JackBlock::new);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        final BlockState state = defaultBlockState().setValue(FACING, context.getClickedFace());
        return state.canSurvive(context.getLevel(), context.getClickedPos()) ? state : null;
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        final Direction facing = state.getValue(FACING);
        return level.getBlockState(Spot.block(pos).relative(facing.getOpposite())).isFaceSturdy(level, Spot.block(pos).relative(facing.getOpposite()), facing);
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
    public Direction wall(BlockState state) {
        return state.getValue(FACING);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(FACING)) {
            case UP -> box(5.5, 0, 5.5, 10.5, 1.5, 10.5);
            case DOWN -> box(5.5, 14.5, 5.5, 10.5, 16, 10.5);
            case NORTH -> box(5.5, 5.5, 14.5, 10.5, 10.5, 16);
            case SOUTH -> box(5.5, 5.5, 0, 10.5, 10.5, 1.5);
            case WEST -> box(14.5, 5.5, 5.5, 16, 10.5, 10.5);
            case EAST -> box(0, 5.5, 5.5, 1.5, 10.5, 10.5);
        };
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new JackBlockEntity(pos, state);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        return stack.getItem() instanceof CableItem ? ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION : super.useItemOn(stack, state, level, pos, player, hand, hit);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!(Spot.at(level, pos) instanceof JackBlockEntity jack)) return InteractionResult.PASS;
        if (player.isSecondaryUseActive() && pull(level, pos)) level.playSound(null, pos, SoundEvents.TRIPWIRE_CLICK_OFF, SoundSource.BLOCKS, 0.6F, 1.2F);
        player.displayClientMessage(Component.translatable("message.atrf.jack", Modem.pretty(jack.number())), true);
        return InteractionResult.CONSUME;
    }

    /** Pulls the cable out. Returns false when there was none. */
    static boolean pull(Level level, BlockPos pos) {
        if (!(Spot.at(level, pos) instanceof JackBlockEntity jack) || jack.computer() == null || !level.isLoaded(jack.computer())) return false;
        if (Spot.at(level, jack.computer()) instanceof ComputerBlockEntity computer && Spot.same(jack.getBlockPos(), computer.cable(ComputerBlockEntity.PHONE))) computer.unplug(ComputerBlockEntity.PHONE);
        jack.setComputer(null);
        return true;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock())) pull(level, pos);
        if (!(pos instanceof Spot)) super.onRemove(state, level, pos, newState, movedByPiston); // A piece in a shared block has no block entity of its own there.
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("tooltip.atrf.jack").withStyle(ChatFormatting.GRAY));
    }
}
