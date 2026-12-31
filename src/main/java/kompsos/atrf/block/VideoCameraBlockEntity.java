package kompsos.atrf.block;

import kompsos.atrf.radio.Eye;
import kompsos.atrf.radio.Frame;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** A studio camera on a tripod. It only works while something on its video cable wants pictures. */
public final class VideoCameraBlockEntity extends GearBlockEntity {
    private static final double[] VIEWS = {75, 40, 18};
    /** Ticks between two pictures, and how long after the last request it goes on. */
    private static final int PACE = 3, WATCHED = 10;
    public static final double HIGH = 12.5 / 16;

    private float yaw, pitch;
    private int zoom;
    private boolean live;
    private long wanted = -WATCHED, last;
    private volatile Frame frame;
    private volatile boolean busy;

    public VideoCameraBlockEntity(BlockPos pos, BlockState state) {
        super(pos, state);
    }

    public float yaw() {
        return yaw;
    }

    public float pitch() {
        return pitch;
    }

    public int zoom() {
        return zoom;
    }

    /** Whether somebody uses its picture now. For the red light. */
    public boolean live() {
        return live;
    }

    void aim(Player player) {
        aim(player.getYRot(), player.getXRot());
    }

    public void aim(float yaw, float pitch) {
        this.yaw = Mth.wrapDegrees(yaw);
        this.pitch = Mth.clamp(pitch, -45, 60);
        changed();
    }

    @Override
    Frame videoOut() {
        wanted = level.getGameTime();
        return frame;
    }

    @Override
    void serverTick(long now) {
        final boolean on = now - wanted < WATCHED;
        if (on != live) {
            live = on;
            changed();
        }
        if (!on) {
            frame = null;
            return;
        }
        if (busy || now - last < PACE) return;
        busy = true;
        last = now;
        final Vec3 at = Spot.out(this, Vec3.atLowerCornerOf(worldPosition).add(0.5, HIGH, 0.5));
        new Eye((ServerLevel) level, Spot.block(worldPosition), at, yaw, pitch, VIEWS[zoom]).look(picture -> {
            final Frame before = frame;
            if (picture != null && (before == null || !before.picture.equals(picture))) frame = new Frame(picture);
            busy = false;
        });
    }

    @Override
    boolean use(Player player, ItemStack stack, Vec3 point, boolean sneaking) {
        if (level.isClientSide) return true;
        if (sneaking) {
            zoom = (zoom + 1) % VIEWS.length;
            changed();
            sound(SoundEvents.SPYGLASS_USE, 0.6F, 1.2F);
            say(player, "video_camera.zoom." + zoom);
        } else {
            aim(player);
            sound(SoundEvents.CHAIN_STEP, 0.4F, 1.5F);
            say(player, "video_camera." + (wired(CableItem.Kind.VIDEO) ? "aimed" : "no_cable"));
        }
        return true;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putFloat("yaw", yaw);
        tag.putFloat("pitch", pitch);
        tag.putInt("zoom", zoom);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        yaw = tag.getFloat("yaw");
        pitch = tag.getFloat("pitch");
        zoom = Math.floorMod(tag.getInt("zoom"), VIEWS.length);
        live = tag.getBoolean("live");
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        final CompoundTag tag = super.getUpdateTag(registries);
        tag.putBoolean("live", live);
        return tag;
    }
}
