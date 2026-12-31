package kompsos.atrf.block;

import kompsos.atrf.radio.Air;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** What the sun, the sea and thunderstorms of a world do to radio. */
public final class Conditions implements Air.Conditions {
    /** How loud lightning is, how much louder near a bolt, and how many blocks near is. */
    private static final double LOUD = 45, LOUDER = 10, NEAR = 500;
    /** One crash in so many ticks while there is thunder, and how much quieter one gets until it ends. */
    private static final int OFTEN = 60, FADES = 30;

    /** @param at where it struck, or null for one somewhere */
    private record Crash(Vec3 at, long from, int ticks) {}

    private static final Map<ResourceKey<Level>, List<Crash>> CRASHES = new HashMap<>();

    @Override
    public double day(Object world) {
        final Level level = (Level) world;
        if (!level.dimensionType().hasSkyLight() || level.dimensionType().hasFixedTime()) return Double.NaN;
        return Mth.clamp(Math.cos(level.getSunAngle(1)) * 3 + 0.5, 0, 1);
    }

    @Override
    public boolean dayAndNight() {
        return Uploads.DAY_AND_NIGHT.get();
    }

    @Override
    public double sea(Object world) {
        return world instanceof ServerLevel level ? level.getChunkSource().getGenerator().getSeaLevel() : 63;
    }

    @Override
    public double roof(Air.Antenna antenna, int khz) {
        return Ground.roof(antenna, khz);
    }

    @Override
    public double reach() {
        return Uploads.REACH.get();
    }

    @Override
    public boolean interference() {
        return Uploads.INTERFERENCE.get();
    }

    @Override
    public boolean hiss() {
        return Uploads.WEATHER.get();
    }

    static boolean estimates() {
        return Uploads.ESTIMATE_LAND.get();
    }

    @Override
    public double crash(Air.Antenna at, long tick) {
        double loudest = -100;
        for (Crash crash : CRASHES.getOrDefault(((Level) at.world()).dimension(), List.of())) {
            final long age = tick - crash.from;
            if (age < 0 || age >= crash.ticks) continue;
            final boolean near = crash.at != null && crash.at.distanceToSqr(at.x(), at.y(), at.z()) < NEAR * NEAR;
            loudest = Math.max(loudest, LOUD + (near ? LOUDER : 0) - (double) FADES * age / crash.ticks);
        }
        return loudest;
    }

    private static void crash(Level level, Vec3 at) {
        if (!Uploads.WEATHER.get()) return;
        final List<Crash> all = CRASHES.computeIfAbsent(level.dimension(), k -> new ArrayList<>());
        final long now = level.getGameTime();
        all.removeIf(old -> old.from + old.ticks < now);
        if (all.size() < 20) all.add(new Crash(at, now, 3 + level.random.nextInt(10)));
    }

    /** Lightning struck. Every receiver on short wave in this world hears it, long before the thunder. For storms that other mods make. */
    public static void lightning(ServerLevel level, Vec3 at) {
        crash(level, at);
    }

    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.getEntity() instanceof LightningBolt bolt && event.getLevel() instanceof ServerLevel level) crash(level, bolt.position());
    }

    public static void onTick(ServerTickEvent.Post event) {
        Ground.tick(event.getServer());
        for (ServerLevel level : event.getServer().getAllLevels()) if (level.isThundering() && level.random.nextInt(OFTEN) == 0) crash(level, null);
    }

    static void forget() {
        CRASHES.clear();
        Ground.forget();
    }
}
