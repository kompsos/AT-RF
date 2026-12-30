package kompsos.atrf.block;

import com.mojang.logging.LogUtils;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.server.MinecraftServer;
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

    /** Reserves a disk. Returns the wanted one, or a new one when another computer is using it. */
    static UUID claim(UUID wanted, ComputerBlockEntity computer) {
        final UUID disk = wanted == null || OPEN.getOrDefault(wanted, computer) != computer ? UUID.randomUUID() : wanted;
        OPEN.put(disk, computer);
        return disk;
    }

    static boolean isClosing(UUID disk) {
        final CompletableFuture<Void> closing = CLOSING.get(disk);
        if (closing == null) return false;
        if (!closing.isDone()) return true;
        CLOSING.remove(disk);
        return false;
    }

    static void release(UUID disk, ComputerBlockEntity computer) {
        if (disk == null || !OPEN.remove(disk, computer)) return;
        CLOSING.put(disk, computer.shutDown());
    }

    static Path diskImage(MinecraftServer server, UUID disk) {
        return server.getWorldPath(LevelResource.ROOT).resolve("atrf/disks/" + disk + ".img");
    }

    /** Lets every computer save its files before the world closes. */
    public static void onServerStopping(ServerStoppingEvent event) {
        List.copyOf(OPEN.entrySet()).forEach(e -> release(e.getKey(), e.getValue()));
        try {
            CompletableFuture.allOf(CLOSING.values().toArray(CompletableFuture[]::new)).get(20, TimeUnit.SECONDS);
        } catch (Exception e) {
            LOG.warn("Some computers did not shut down in time", e);
        }
        CLOSING.clear();
    }
}
