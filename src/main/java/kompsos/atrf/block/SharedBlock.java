package kompsos.atrf.block;

import com.mojang.serialization.MapCodec;
import kompsos.atrf.AtRf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

/** The space of one block with several pieces of gear in it, see {@link SharedBlockEntity}. Everything that happens to it happens to one of them. */
public final class SharedBlock extends BaseEntityBlock {
    public static final IntegerProperty LIGHT = IntegerProperty.create("light", 0, 15);
    /** Goes on by one when something moves in here, so that whoever looks at block states notices. */
    public static final IntegerProperty SHAPE = IntegerProperty.create("shape", 0, 3);

    public SharedBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(LIGHT, 0).setValue(SHAPE, 0));
    }

    private static SharedBlockEntity here(BlockGetter level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof SharedBlockEntity shared ? shared : null;
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return simpleCodec(SharedBlock::new);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LIGHT, SHAPE);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.ENTITYBLOCK_ANIMATED;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        final SharedBlockEntity shared = here(level, pos);
        final VoxelShape shape = shared == null ? Shapes.empty() : shared.shape(false);
        return shape.isEmpty() ? box(7, 0, 7, 9, 1, 9) : shape;
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        final SharedBlockEntity shared = here(level, pos);
        return shared == null ? Shapes.empty() : shared.shape(true);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SharedBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, AtRf.SHARED_ENTITY.get(), (l, pos, s, shared) -> shared.tick());
    }

    // ---------------------------------------------------------------- using

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        final BlockHitResult aim = Spot.aim(level, hit);
        return aim == hit ? ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION : Spot.state(level, aim.getBlockPos()).useItemOn(stack, level, player, hand, aim);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        final BlockHitResult aim = Spot.aim(level, hit);
        return aim == hit ? InteractionResult.PASS : Spot.state(level, aim.getBlockPos()).useWithoutItem(level, player, aim);
    }

    // ---------------------------------------------------------------- taking away

    private static SharedBlockEntity.Piece aimed(BlockGetter level, BlockPos pos, Player player) {
        final SharedBlockEntity shared = here(level, pos);
        return shared == null ? null : shared.aimed(player);
    }

    @Override
    protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        final SharedBlockEntity.Piece piece = aimed(level, pos, player);
        return piece == null ? super.getDestroyProgress(state, player, level, pos) : piece.state().getDestroyProgress(player, level, pos);
    }

    @Override
    protected void spawnDestroyParticles(Level level, Player player, BlockPos pos, BlockState state) {
        final SharedBlockEntity.Piece piece = aimed(level, pos, player);
        super.spawnDestroyParticles(level, player, pos, piece == null ? state : piece.state());
    }

    /** Takes only the piece that the player looks at. */
    @Override
    public boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos pos, Player player, boolean willHarvest, FluidState fluid) {
        final SharedBlockEntity shared = here(level, pos);
        if (shared == null || shared.pieces().isEmpty()) return super.onDestroyedByPlayer(state, level, pos, player, willHarvest, fluid);
        final SharedBlockEntity.Piece piece = shared.aimed(player);
        if (piece == null || level.isClientSide) return false;
        final BlockPos at = shared.inside(piece);
        if (piece.state().getBlock() instanceof DeskBlock && DeskBlock.count(piece.state()) > 1) {
            piece.state().onDestroyedByPlayer(level, at, player, willHarvest, fluid);
            return false;
        }
        final List<ItemStack> drops = !player.isCreative() ? Block.getDrops(piece.state(), (net.minecraft.server.level.ServerLevel) level, at, piece.entity, player, player.getMainHandItem())
                : piece.state().getBlock() instanceof Spot.Shareable gear ? gear.kept(piece.entity) : List.of();
        shared.take(piece);
        for (ItemStack stack : drops) popResource(level, pos, stack);
        return false;
    }

    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder builder) {
        final List<ItemStack> drops = new ArrayList<>();
        if (!(builder.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof SharedBlockEntity shared)) return drops;
        for (SharedBlockEntity.Piece piece : shared.pieces()) drops.addAll(piece.state().getDrops(builder.withParameter(LootContextParams.BLOCK_ENTITY, piece.entity)));
        builder.withParameter(LootContextParams.BLOCK_ENTITY, shared);
        return drops;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        final SharedBlockEntity shared = here(level, pos);
        if (!state.is(newState.getBlock()) && shared != null)
            for (SharedBlockEntity.Piece piece : List.copyOf(shared.pieces())) piece.state().onRemove(level, shared.inside(piece), Blocks.AIR.defaultBlockState(), movedByPiston);
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    public ItemStack getCloneItemStack(BlockState state, HitResult target, LevelReader level, BlockPos pos, Player player) {
        if (!(target instanceof BlockHitResult hit)) return ItemStack.EMPTY;
        final BlockHitResult aim = Spot.aim(level, hit);
        return aim == hit ? ItemStack.EMPTY : Spot.state(level, aim.getBlockPos()).getCloneItemStack(aim, level, aim.getBlockPos(), player);
    }

    // ---------------------------------------------------------------- the blocks around it

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        final SharedBlockEntity shared = level.isClientSide() ? null : here(level, pos);
        if (shared != null) shared.lookAround();
        return super.updateShape(state, direction, neighbor, level, pos, neighborPos);
    }

    private static int signal(BlockGetter level, BlockPos pos, ToIntFunction<SharedBlockEntity.Piece> signal) {
        final SharedBlockEntity shared = here(level, pos);
        int most = 0;
        if (shared != null) for (SharedBlockEntity.Piece piece : shared.pieces()) most = Math.max(most, signal.applyAsInt(piece));
        return most;
    }

    @Override
    protected boolean isSignalSource(BlockState state) {
        return true;
    }

    @Override
    protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return signal(level, pos, piece -> piece.state().getSignal(level, Spot.inside(pos, piece.slot), direction));
    }

    @Override
    protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return signal(level, pos, piece -> piece.state().getDirectSignal(level, Spot.inside(pos, piece.slot), direction));
    }
}
