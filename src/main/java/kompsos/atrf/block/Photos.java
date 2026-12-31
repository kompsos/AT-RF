package kompsos.atrf.block;

import com.mojang.logging.LogUtils;
import kompsos.atrf.radio.Picture;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** The pictures on photos. They are files of the world, and a photo only has the name of its file. */
public final class Photos {
    private static final Logger LOG = LogUtils.getLogger();
    /** Shades of red, green and blue that are kept. */
    private static final int BITS = 6;

    private static final int KEEP = 64;
    /** The pictures that were read last, packed. Every player who sees a photo asks for it. Only for the thread of the server. */
    private static final Map<UUID, byte[]> READ = new LinkedHashMap<>(16, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<UUID, byte[]> eldest) {
            return size() > KEEP;
        }
    };

    private Photos() {}

    /** Forgets everything about a world that closes. */
    public static void forget() {
        READ.clear();
    }

    private static Path file(MinecraftServer server, UUID photo) {
        return Computers.file(server, "photos/" + photo + ".photo");
    }

    public static UUID save(MinecraftServer server, Picture picture) {
        final UUID photo = UUID.randomUUID();
        try {
            final Path file = file(server, photo);
            Files.createDirectories(file.getParent());
            Files.write(file, picture.pack(BITS));
        } catch (IOException e) {
            LOG.error("Could not save photo {}", photo, e);
        }
        return photo;
    }

    /** The packed picture for a player, or null. */
    public static byte[] read(MinecraftServer server, UUID photo) {
        if (photo == null) return null;
        final byte[] known = READ.get(photo);
        if (known != null) return known;
        try {
            final Path file = file(server, photo);
            if (!Files.exists(file)) return null;
            final byte[] packed = Files.readAllBytes(file);
            READ.put(photo, packed);
            return packed;
        } catch (IOException e) {
            LOG.error("Could not read photo {}", photo, e);
            return null;
        }
    }

    static Picture load(MinecraftServer server, UUID photo) {
        final byte[] packed = read(server, photo);
        return packed == null ? null : Picture.unpack(packed);
    }
}
