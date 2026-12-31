package kompsos.atrf.mixin;

import kompsos.atrf.client.DeskScreen;
import kompsos.atrf.client.Hands;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Leans over a computer that the player works on. */
@Mixin(Camera.class)
abstract class CameraMixin {
    @Shadow private Vec3 position;

    @Shadow protected abstract void setPosition(Vec3 position);

    @Shadow protected abstract void setRotation(float yaw, float pitch);

    @Inject(method = "setup", at = @At("TAIL"))
    private void atrf$lean(BlockGetter level, Entity entity, boolean detached, boolean reverse, float partial, CallbackInfo info) {
        if (detached || entity != Minecraft.getInstance().player) return;
        if (Minecraft.getInstance().screen instanceof DeskScreen desk) {
            setPosition(desk.eye(position, partial));
            final float[] to = desk.angles(position, partial);
            if (to != null) setRotation(to[0], to[1]);
            return;
        }
        final Vec3 lean = Hands.lean(position, entity, partial);
        if (lean != null) setPosition(position.add(lean));
    }
}
