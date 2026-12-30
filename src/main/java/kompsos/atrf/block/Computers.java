package kompsos.atrf.block;

import com.mojang.logging.LogUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import org.slf4j.Logger;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Keeps track of which computer uses which disk image, so that two computers never write to the same
 * one and a disk is only opened again after its last machine has shut down. Server thread only.
 */
public final class Computers {
    private static final Logger LOG = LogUtils.getLogger();
    private static final Map<UUID, ComputerBlockEntity> OPEN = new HashMap<>();
    private static final Map<UUID, CompletableFuture<Void>> CLOSING = new HashMap<>();

    private Computers() {}

    /** Reserves a disk. Returns the wanted one, or a new one when it is already in use. */
    static UUID claim(UUID wanted, ComputerBlockEntity computer) {
        final UUID disk = wanted == null || OPEN.getOrDefault(wanted, computer) != computer ? UUID.randomUUID() : wanted;
        OPEN.put(disk, computer);
        return disk;
    }

    /** Another block goes on with the machine that uses these disks. */
    static void move(ComputerBlockEntity from, ComputerBlockEntity to) {
        OPEN.replaceAll((disk, computer) -> computer == from ? to : computer);
    }

    static boolean isClosing(UUID disk) {
        final CompletableFuture<Void> closing = CLOSING.get(disk);
        if (closing == null) return false;
        if (!closing.isDone()) return true;
        CLOSING.remove(disk);
        return false;
    }

    /** Gives back every disk of a computer once it has shut down. */
    static void release(ComputerBlockEntity computer) {
        final CompletableFuture<Void> off = computer.shutDown();
        OPEN.entrySet().removeIf(e -> {
            if (e.getValue() != computer) return false;
            CLOSING.put(e.getKey(), off);
            return true;
        });
    }

    static Path diskImage(MinecraftServer server, UUID disk) {
        return server.getWorldPath(LevelResource.ROOT).resolve("atrf/disks/" + disk + ".img");
    }

    /** A file that belongs to the world, not to one disk. */
    static Path file(MinecraftServer server, String name) {
        return server.getWorldPath(LevelResource.ROOT).resolve("atrf/" + name);
    }

    /** Lets every computer save its files before the world closes. */
    public static void onServerStopping(ServerStoppingEvent event) {
        List.copyOf(OPEN.values()).stream().distinct().forEach(Computers::release);
        try {
            CompletableFuture.allOf(CLOSING.values().toArray(CompletableFuture[]::new)).get(20, TimeUnit.SECONDS);
        } catch (Exception e) {
            LOG.warn("Some computers did not shut down in time", e);
        }
        CLOSING.clear();
    }
}
