package kompsos.atrf.block;

import com.mojang.logging.LogUtils;
import kompsos.atrf.radio.Picture;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/** The pictures on photos. They are files of the world, and a photo only has the name of its file. */
public final class Photos {
    private static final Logger LOG = LogUtils.getLogger();
    /** Shades of red, green and blue that are kept. */
    private static final int BITS = 6;

    private Photos() {}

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
        try {
            final Path file = file(server, photo);
            return photo != null && Files.exists(file) ? Files.readAllBytes(file) : null;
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
