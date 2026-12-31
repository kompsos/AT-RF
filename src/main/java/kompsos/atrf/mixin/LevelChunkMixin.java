package kompsos.atrf.mixin;

import kompsos.atrf.block.Spot;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * A piece of gear in a shared block has a position with a number. A chunk doesn't know such positions: when the game or another
 * mod asked for what is there, it put a second and empty block entity beside the real one, which then was drawn, or saved, instead.
 */
@Mixin(LevelChunk.class)
abstract class LevelChunkMixin {
    @ModifyVariable(method = "getBlockEntity(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/chunk/LevelChunk$EntityCreationType;)Lnet/minecraft/world/level/block/entity/BlockEntity;",
            at = @At("HEAD"), argsOnly = true)
    private BlockPos atrf$block(BlockPos pos) {
        return pos instanceof Spot ? Spot.block(pos) : pos;
    }
}
