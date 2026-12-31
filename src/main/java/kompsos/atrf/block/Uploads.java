package kompsos.atrf.block;

import com.mojang.logging.LogUtils;
import kompsos.atrf.AtRf;
import kompsos.atrf.net.MediumPayload;
import kompsos.atrf.net.UploadPayload;
import kompsos.atrf.net.UploadStatePayload;
import kompsos.atrf.vm.Medium;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Takes the files that players put on discs. A player can only send to the disc in their own hand, and what they send
 * is kept as plain bytes in {@link Medium}. The server decides the name, the size and the speed.
 */
public final class Uploads {
    private static final Logger LOG = LogUtils.getLogger();
    private static final ModConfigSpec.Builder SPEC = new ModConfigSpec.Builder();
    private static final ModConfigSpec.BooleanValue ENABLED = SPEC.comment("Whether players may put files from their real computer on discs and USB drives.").define("uploads.enabled", true);
    private static final ModConfigSpec.IntValue LEVEL = SPEC.comment("The permission level a player needs for it. 0 is everybody, 2 is operators.").defineInRange("uploads.permissionLevel", 0, 0, 4);
    private static final ModConfigSpec.IntValue LARGEST = SPEC.comment("The largest file in megabytes.").defineInRange("uploads.largestFileMb", 100, 1, 650);
    private static final ModConfigSpec.IntValue SPEED = SPEC.comment("Kilobytes per second for each player. A world without other players is faster.").defineInRange("uploads.kilobytesPerSecond", 1024, 16, 65_536);
    private static final ModConfigSpec.IntValue TOTAL = SPEC.comment("Megabytes for all discs of the world together.").defineInRange("discs.totalMb", (int) (Media.MOST >> 20), 16, 1 << 20);
    /** For {@link ChunkKeeper}. All settings are in one file. */
    static final ModConfigSpec.BooleanValue KEEP_LOADED = SPEC.comment("Whether running computers, and radios and transmitters that are on, keep their chunk loaded while nobody is near.").define("chunks.keepLoaded", true);
    /** For {@link Conditions}. */
    static final ModConfigSpec.DoubleValue REACH = SPEC.comment("How far radio and television reach. 2 is twice as far.").defineInRange("radio.reach", 1.0, 0.25, 20);
    static final ModConfigSpec.BooleanValue DAY_AND_NIGHT = SPEC.comment("Whether short waves come back from the sky, low ones at night and high ones by day.").define("radio.dayAndNight", true);
    static final ModConfigSpec.BooleanValue ESTIMATE_LAND = SPEC.comment("Whether hills count where nothing is loaded.").define("radio.estimateLand", true);
    static final ModConfigSpec.BooleanValue WEATHER = SPEC.comment("Whether there is noise and lightning on short waves.").define("radio.weather", true);
    static final ModConfigSpec.BooleanValue INTERFERENCE = SPEC.comment("Whether a radio that sends disturbs televisions and other radios next to it.").define("radio.interference", true);
    public static final ModConfigSpec CONFIG = SPEC.build();

    /** Ticks without a byte after which a file is given up. */
    private static final int PATIENCE = 600;
    /** Ticks of data that may be on their way. */
    private static final int AHEAD = 10;

    private static final class Upload {
        final int number;
        final InteractionHand hand;
        final UUID disc;
        final Medium medium;
        final Medium.Open file;
        final String name;
        final long size;
        long got, allowed;
        int idle;

        Upload(UploadPayload p, InteractionHand hand, UUID disc, Medium medium, String name) throws IOException {
            number = p.number();
            this.hand = hand;
            this.disc = disc;
            this.medium = medium;
            this.name = name;
            size = p.size();
            file = medium.create(name);
        }
    }

    private static final Map<UUID, Upload> RUNNING = new HashMap<>();

    private Uploads() {}

    private static boolean allowed(ServerPlayer player) {
        return ENABLED.get() && !player.isSpectator() && player.hasPermissions(LEVEL.get());
    }

    public static void take(ServerPlayer player, UploadPayload p) {
        final InteractionHand hand = p.offhand() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        final ItemStack stack = player.getItemInHand(hand);
        if (p.action() == UploadPayload.STOP) {
            final Upload upload = RUNNING.get(player.getUUID());
            if (upload != null && upload.number == p.number()) end(player, upload, "stopped");
            return;
        }
        if (p.action() == UploadPayload.DATA) {
            data(player, p);
            return;
        }
        if (!player.isAlive() || player.isSpectator() || !Media.holdsFiles(stack)) return;
        Media.most = (long) TOTAL.get() << 20;
        final Medium medium = Media.of(player.server, stack);
        switch (p.action()) {
            case UploadPayload.LOOK -> show(player, medium);
            case UploadPayload.START -> start(player, p, hand, stack.get(AtRf.MEDIUM), medium);
            case UploadPayload.DELETE -> {
                try {
                    if (allowed(player) && !RUNNING.containsKey(player.getUUID()) && medium.exists(p.name())) medium.removeAll(p.name());
                } catch (IOException e) {
                    LOG.warn("Could not delete a file of a disc", e);
                }
                show(player, medium);
            }
            default -> {}
        }
    }

    private static void show(ServerPlayer player, Medium medium) {
        final List<Medium.Entry> files = medium.list();
        PacketDistributor.sendToPlayer(player, new MediumPayload(medium.capacity(), medium.used(), (long) LARGEST.get() << 20, allowed(player), files.subList(0, Math.min(files.size(), MediumPayload.MOST))));
    }

    private static void start(ServerPlayer player, UploadPayload p, InteractionHand hand, UUID disc, Medium medium) {
        final Upload before = RUNNING.get(player.getUUID());
        if (before != null) end(player, before, "stopped");
        final String wrong = !allowed(player) ? "not_allowed" : p.size() < 0 || p.size() > (long) LARGEST.get() << 20 ? "too_large" : medium.used() + p.size() > medium.capacity() ? "no_room" : null;
        if (wrong != null) {
            tell(player, p.number(), 0, wrong);
            return;
        }
        try {
            final Upload upload = new Upload(p, hand, disc, medium, free(medium, Medium.cleanName(p.name())));
            RUNNING.put(player.getUUID(), upload);
            if (upload.size == 0) end(player, upload, "done");
            else grant(player, upload);
        } catch (IOException e) {
            tell(player, p.number(), 0, "no_room");
        }
    }

    /** The name, or one with a number when it is taken. */
    private static String free(Medium medium, String name) {
        final int dot = name.lastIndexOf('.');
        final String front = dot > 0 ? name.substring(0, dot) : name, end = dot > 0 ? name.substring(dot) : "";
        String free = name;
        for (int i = 2; medium.exists(free); i++) free = front + "-" + i + end;
        return free;
    }

    private static void data(ServerPlayer player, UploadPayload p) {
        final Upload upload = RUNNING.get(player.getUUID());
        if (upload == null || upload.number != p.number()) return; // It was stopped, and this was already on its way.
        final long after = upload.got + p.data().length;
        if (p.data().length == 0 || after > upload.size || after > upload.allowed) {
            end(player, upload, "stopped");
            return;
        }
        if (!holds(player, upload)) {
            end(player, upload, "put_away");
            return;
        }
        try {
            upload.file.write(upload.got, ByteBuffer.wrap(p.data()));
        } catch (IOException e) {
            end(player, upload, "no_room");
            return;
        }
        upload.got = after;
        upload.idle = 0;
        if (after == upload.size) end(player, upload, "done");
    }

    private static boolean holds(ServerPlayer player, Upload upload) {
        return player.isAlive() && allowed(player) && upload.disc.equals(player.getItemInHand(upload.hand).get(AtRf.MEDIUM));
    }

    /** Lets a player send a bit more. */
    private static void grant(ServerPlayer player, Upload upload) {
        final long tick = SPEED.get() * 1024L / 20 * (player.server.isSingleplayer() && player.server.getPlayerCount() == 1 ? 16 : 1);
        upload.allowed = Math.min(upload.size, Math.min(upload.allowed + tick, upload.got + tick * AHEAD));
        tell(player, upload.number, upload.allowed, "");
    }

    /** Ends a file. One that isn't complete is taken away again. */
    private static void end(ServerPlayer player, Upload upload, String result) {
        close(upload, result.equals("done"));
        RUNNING.remove(player.getUUID());
        tell(player, upload.number, upload.got, result);
        if (upload.disc.equals(player.getItemInHand(upload.hand).get(AtRf.MEDIUM))) show(player, upload.medium);
    }

    private static void close(Upload upload, boolean whole) {
        upload.file.close();
        try {
            if (!whole && upload.medium.exists(upload.name)) upload.medium.removeAll(upload.name);
        } catch (IOException e) {
            LOG.warn("Could not take back a file that didn't arrive", e);
        }
    }

    private static void tell(ServerPlayer player, int number, long allowed, String result) {
        PacketDistributor.sendToPlayer(player, new UploadStatePayload(number, allowed, result));
    }

    public static void onTick(ServerTickEvent.Post event) {
        for (final UUID id : List.copyOf(RUNNING.keySet())) {
            final Upload upload = RUNNING.get(id);
            final ServerPlayer player = event.getServer().getPlayerList().getPlayer(id);
            if (player == null) continue; // Logging out takes care of it.
            if (!holds(player, upload)) end(player, upload, "put_away");
            else if (++upload.idle > PATIENCE) end(player, upload, "stopped");
            else if (upload.allowed < upload.size) grant(player, upload);
        }
    }

    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        final Upload upload = RUNNING.remove(event.getEntity().getUUID());
        if (upload != null) close(upload, false);
    }

    /** Runs before the discs are closed. */
    public static void onServerStopped(ServerStoppedEvent event) {
        for (final Iterator<Upload> all = RUNNING.values().iterator(); all.hasNext(); all.remove()) close(all.next(), false);
    }
}
