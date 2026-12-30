package kompsos.atrf.block;

import com.mojang.logging.LogUtils;
import kompsos.atrf.AtRf;
import kompsos.atrf.api.SoftwareDisc;
import kompsos.atrf.vm.Medium;
import kompsos.atrf.vm.Part;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

/**
 * What is on every CD, USB drive and floppy disc of a world. Items only have the name of their medium, and that is always
 * made here and never by a player. Two items with the same name, such as copies made in creative, share their files.
 */
public final class Media {
    private static final Logger LOG = LogUtils.getLogger();
    /** Everything on all discs of a world together. */
    public static final long MOST = 4L << 30;
    /** The same as the owner of the server set it. */
    static volatile long most = MOST;
    private static final int SAVE_EVERY = 40;

    private static final Map<UUID, Medium> OPEN = new HashMap<>();
    private static final AtomicLong USED = new AtomicLong();
    private static boolean counted;

    private Media() {}

    /** Whether files go on this. */
    public static boolean holdsFiles(ItemStack stack) {
        final Part part = PartItem.of(stack);
        return part != null && part.room() > 0;
    }

    /** What is on an item, or null when it doesn't hold files. A blank one gets its name here. Server thread only. */
    static Medium of(MinecraftServer server, ItemStack stack) {
        if (stack.getItem() instanceof SoftwareDisc disc) return disc.medium(server);
        if (!holdsFiles(stack)) return null;
        UUID name = stack.get(AtRf.MEDIUM);
        if (name == null) stack.set(AtRf.MEDIUM, name = UUID.randomUUID());
        count(server);
        final Path folder = Computers.file(server, "media/" + name);
        return OPEN.computeIfAbsent(name, n -> {
            final Medium medium = new Medium(folder, PartItem.of(stack).room(), Media::take);
            medium.sweep();
            return medium;
        });
    }

    /** The disc of another mod. It lies apart from the discs of players, and every world gets the files of the newest version. */
    public static Medium software(MinecraftServer server, SoftwareDisc disc) {
        final UUID name = UUID.nameUUIDFromBytes(BuiltInRegistries.ITEM.getKey(disc).toString().getBytes(StandardCharsets.UTF_8));
        return OPEN.computeIfAbsent(name, n -> {
            final Medium medium = new Medium(Computers.file(server, "software/" + n), 64 << 20, bytes -> true);
            try {
                medium.fill(disc.files());
            } catch (IOException e) {
                LOG.error("Could not write the files of {}", disc, e);
            }
            return medium;
        });
    }

    private static boolean take(long bytes) {
        if (bytes <= 0) {
            USED.addAndGet(bytes);
            return true;
        }
        for (; ; ) {
            final long now = USED.get();
            if (now + bytes > most) return false;
            if (USED.compareAndSet(now, now + bytes)) return true;
        }
    }

    /** Adds up what is on the real disk, once for every world. */
    private static void count(MinecraftServer server) {
        if (counted) return;
        counted = true;
        long total = 0;
        final Path all = Computers.file(server, "media");
        if (Files.isDirectory(all)) try (var files = Files.walk(all, 2)) {
            for (Path file : (Iterable<Path>) files.filter(Files::isRegularFile)::iterator) total += Files.size(file);
        } catch (IOException e) {
            LOG.warn("Could not count the files on all discs", e);
        }
        USED.set(total);
    }

    /** Writes the lists of what changed from time to time, so that a crash loses little. */
    public static void onTick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % SAVE_EVERY == 0) OPEN.values().forEach(Medium::save);
    }

    public static void onServerStopped(ServerStoppedEvent event) {
        OPEN.values().forEach(Medium::close);
        OPEN.clear();
        counted = false;
        USED.set(0);
    }
}
