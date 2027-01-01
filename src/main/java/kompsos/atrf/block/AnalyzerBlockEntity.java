package kompsos.atrf.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.Random;

/** Shows how strong everything on the air is, from a few kHz around one station to all frequencies at once. It only measures and makes no sound. */
public final class AnalyzerBlockEntity extends GearBlockEntity {
    public static final int STEPS = 256, LOWEST = 100, HIGHEST = 1_800_000;
    /** How many kHz the screen can show from left to right. */
    public static final int[] SPANS = {50, 100, 200, 500, 1000, 2000, 5000, 10_000, 20_000, 50_000, 100_000, 200_000, 500_000, 1_000_000, 1_799_900};
    private static final double REACH = 12;

    private int khz = 25_100, span = 9;
    private boolean on;
    private final Random random = new Random();

    // Client
    /** Decibels from 0 to 90 for each step, and how often new ones came. */
    public byte[] levels = new byte[0];
    public int scopes;
    /** The strongest signals on the screen, each with its frequency, decibels and mode. */
    public String signals = "";

    public AnalyzerBlockEntity(BlockPos pos, BlockState state) {
        super(pos, state);
    }

    public boolean on() {
        return on;
    }

    /** The frequency in the middle. */
    public int khz() {
        return khz;
    }

    public int span() {
        return SPANS[span];
    }

    public int spanStep() {
        return span;
    }

    public boolean hasAntenna() {
        return wired(CableItem.Kind.ANTENNA);
    }

    /** The frequency of a step. The one in the middle has the middle frequency. */
    public int at(double step) {
        return khz + (int) Math.round((step - STEPS / 2.0) * span() / STEPS);
    }

    @Override
    void serverTick(long now) {
        if (!on || now % 4 != 0 || !level.hasNearbyAlivePlayer(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5, REACH)) return;
        final CompoundTag tag = new CompoundTag();
        tag.putByteArray("levels", scope(khz, span(), STEPS, random));
        if (now % 20 == 0) {
            final StringBuilder top = new StringBuilder();
            stations(khz, span() / 2).lines().limit(8).forEach(line -> top.append(line).append('\n'));
            tag.putString("signals", top.toString());
        }
        tell(tag);
    }

    @Override
    public void hear(CompoundTag tag) {
        levels = tag.getByteArray("levels");
        scopes++;
        if (tag.contains("signals")) signals = tag.getString("signals");
    }

    /** Tunes and zooms so that nothing outside its range is on the screen. */
    private void show(int to, int zoom) {
        span = Math.clamp(zoom, 0, SPANS.length - 1);
        final int half = span() / 2;
        khz = Math.clamp(to, LOWEST + half, HIGHEST - half);
        changed();
    }

    @Override
    boolean use(Player player, ItemStack stack, Vec3 point, boolean sneaking) {
        final double x = 16 - point.x, y = point.y;
        if (sneaking || point.z > 3 || x < 10.6) return false; // The display and everything but the keys open the screen.
        if (level.isClientSide) return true;
        if (y > 5.2) { // The knob: left half down, right half up
            show(khz + (x < 12.5 ? -1 : 1) * Math.max(1, span() / 10), span);
            say(player, "analyzer.center", khz);
        } else if (y > 2.6) {
            show(khz, span + (x < 12.5 ? -1 : 1));
            say(player, "analyzer.span", span());
        } else {
            on = !on;
            changed();
            say(player, !on ? "analyzer.off" : hasAntenna() ? "analyzer.on" : "analyzer.no_antenna");
        }
        if (y > 2.6) sound(SoundEvents.LEVER_CLICK, 0.3F, 1.7F);
        else sound(SoundEvents.LEVER_CLICK, 0.4F, on ? 1.4F : 1.1F);
        return true;
    }

    @Override
    public void act(Player player, CompoundTag tag) {
        final int value = tag.getInt("value");
        switch (tag.getString("do")) {
            case "power" -> {
                on = !on;
                changed();
            }
            case "center" -> show(value, span);
            case "span" -> show(khz, value);
            case "zoom" -> show(value, span - 2);
            case "peak" -> {
                final String first = stations(khz, span() / 2).lines().findFirst().orElse("");
                if (first.isEmpty()) say(player, "analyzer.nothing");
                else show(Integer.parseInt(first.split(" ")[0]), span);
            }
            default -> {}
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("khz", khz);
        tag.putInt("span", span);
        tag.putBoolean("on", on);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (!tag.contains("khz")) return;
        khz = tag.getInt("khz");
        span = Math.clamp(tag.getInt("span"), 0, SPANS.length - 1);
        on = tag.getBoolean("on");
        if (!on) levels = new byte[0];
    }
}
