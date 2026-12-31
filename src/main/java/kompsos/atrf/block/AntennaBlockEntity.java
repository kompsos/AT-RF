package kompsos.atrf.block;

import kompsos.atrf.radio.Air;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;

/** Any antenna. What it is good at is in its {@link Aerial}. The higher it stands, the better. */
public final class AntennaBlockEntity extends GearBlockEntity {
    public static final int TURNS = 16;
    private static final double BEAM_GAIN = 9;
    private static final String[] NAMES = {"south", "south_west", "west", "north_west", "north", "north_east", "east", "south_east"};
    /** How much every block in the way takes away, in decibels, and the most that all of them can. */
    private static final double PER_BLOCK = 0.35, MOST = 40;
    private static final int KEEP = 100, MOST_WAYS = 4000;

    /** Sixteenths of a full turn, as Minecraft counts them. */
    private int turn;
    /** How far it is pulled out, for one that slides. */
    private int length = -1;
    /** The same on its way there, as the client shows it. */
    public float shown = -1, lastShown = -1;
    private Air.Antenna antenna;
    private long looked = -KEEP;

    public AntennaBlockEntity(BlockPos pos, BlockState state) {
        super(pos, state);
    }

    public int turn() {
        return turn;
    }

    public int length() {
        return length < 0 ? gear.aerial.lengths() * 3 / 4 : Math.min(length, gear.aerial.lengths() - 1);
    }

    @Override
    void clientTick() {
        if (!gear.aerial.slides()) return;
        lastShown = shown < 0 ? length() : shown;
        shown = lastShown + Mth.clamp(length() - lastShown, -0.2F, 0.2F);
    }

    void pointAlong(float yaw) {
        turn = Mth.floor(yaw * TURNS / 360 + 0.5) & TURNS - 1;
        antenna = null;
        changed();
    }

    public Air.Antenna antenna() {
        if (antenna == null || level.getGameTime() - looked > KEEP) {
            looked = level.getGameTime();
            double ground = 0;
            for (int i = 0; i < 4; i++) {
                final BlockPos beside = worldPosition.offset((i & 1) * 16 - 8, 0, (i >> 1) * 16 - 8);
                ground += level.isLoaded(beside) ? level.getHeight(Heightmap.Types.MOTION_BLOCKING, beside.getX(), beside.getZ()) : worldPosition.getY();
            }
            final double high = Mth.clamp((worldPosition.getY() - ground / 4) * 0.3, 0, 6);
            antenna = new Air.Antenna(level, worldPosition.getX() + 0.5, worldPosition.getY() + 1, worldPosition.getZ() + 0.5, high + (gear.aerial == Aerial.BEAM ? BEAM_GAIN : 0),
                    gear.aerial.directed() ? turn * 360.0 / TURNS : Double.NaN, gear.aerial.at(length()));
        }
        return antenna;
    }

    @Override
    boolean use(Player player, ItemStack stack, Vec3 point, boolean sneaking) {
        if (level.isClientSide) return true;
        if (gear.aerial.slides()) {
            final int to = Mth.clamp(length() + (sneaking ? -1 : 1), 0, gear.aerial.lengths() - 1);
            if (to != length()) sound(to > length() ? SoundEvents.SPYGLASS_USE : SoundEvents.SPYGLASS_STOP_USING, 0.8F, 1.3F - to * 0.06F);
            length = to;
            antenna = null;
            changed();
            say(player, "antenna.tuned", mhz(gear.aerial.tuned(to)), (to + 1) * 100 / gear.aerial.lengths());
            return true;
        }
        if (!gear.aerial.turns) {
            player.displayClientMessage(range(gear.aerial), true);
            return true;
        }
        turn = turn + (sneaking ? TURNS - 1 : 1) & TURNS - 1;
        antenna = null;
        changed();
        sound(SoundEvents.CHAIN_STEP, 0.7F, 1.2F);
        say(player, "antenna.points", Component.translatable("direction.atrf." + NAMES[(turn + 1) / 2 % 8]));
        return true;
    }

    /** A frequency in MHz, as people write it. */
    private static String mhz(int khz) {
        return khz % 1000 == 0 || khz > 100_000 ? String.valueOf(khz / 1000) : String.valueOf(khz / 1000.0);
    }

    /** What frequencies an antenna is for, in words. */
    static MutableComponent range(Aerial aerial) {
        if (aerial.slides()) return Component.translatable("message.atrf.antenna.slides", mhz(aerial.tuned(aerial.lengths() - 1)), mhz(aerial.tuned(0)));
        final Air.Pattern pattern = aerial.pattern;
        return pattern == null ? Component.translatable("message.atrf.antenna.any") : Component.translatable("message.atrf.antenna.range", mhz(pattern.low()), mhz(pattern.high()));
    }

    // ---------------------------------------------------------------- what is in the way

    private record Way(ResourceKey<Level> world, BlockPos from, BlockPos to) {}

    private record Loss(double blocks, long until) {}

    private static final Map<Way, Loss> WAYS = new HashMap<>();

    /** Forgets everything about a world that closes. */
    public static void forget() {
        WAYS.clear();
        Air.WORLD.clear();
    }

    /** The ground and buildings between two antennas. Low frequencies go around and through them much better. */
    public static double loss(Air.Antenna from, Air.Antenna to, int khz) {
        final Level level = (Level) from.world();
        final BlockPos a = BlockPos.containing(from.x(), from.y(), from.z()), b = BlockPos.containing(to.x(), to.y(), to.z());
        final Way way = a.compareTo(b) < 0 ? new Way(level.dimension(), a, b) : new Way(level.dimension(), b, a);
        final long now = level.getGameTime();
        Loss loss = WAYS.get(way);
        if (loss == null || loss.until < now) {
            if (WAYS.size() > MOST_WAYS) WAYS.values().removeIf(old -> old.until < now);
            if (WAYS.size() > MOST_WAYS) WAYS.clear();
            WAYS.put(way, loss = new Loss(blocked(level, new Vec3(from.x(), from.y(), from.z()), new Vec3(to.x(), to.y(), to.z())), now + KEEP));
        }
        return Math.min(MOST, loss.blocks * PER_BLOCK * (khz < 30_000 ? 0.5 : 1.5));
    }

    /** How many blocks of the straight line are solid. Where nothing is loaded, the way counts as free. */
    private static double blocked(Level level, Vec3 a, Vec3 b) {
        final double far = a.distanceTo(b);
        final int steps = Mth.clamp((int) far, 1, 96);
        int solid = 0;
        for (int i = 1; i < steps; i++) {
            final BlockPos at = BlockPos.containing(a.lerp(b, (double) i / steps));
            if (level.isLoaded(at) && level.getBlockState(at).isSolidRender(level, at)) solid++;
        }
        return solid * far / steps;
    }

    // ---------------------------------------------------------------- saving

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("turn", turn);
        if (gear.aerial.slides()) tag.putInt("length", length());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        turn = tag.getInt("turn") & TURNS - 1;
        length = tag.contains("length") ? tag.getInt("length") : -1;
        antenna = null;
    }
}
