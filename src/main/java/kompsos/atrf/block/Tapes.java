package kompsos.atrf.block;

import com.mojang.logging.LogUtils;
import kompsos.atrf.radio.Frame;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * What is on video cassettes. Each has a file of the world: one second after the other, and before each how long it is.
 * Only for the thread of the server.
 */
public final class Tapes {
    private static final Logger LOG = LogUtils.getLogger();
    /** How long a cassette is. */
    public static final int SECONDS = 300;
    /** The most bytes on one cassette, and on all of a world. */
    private static final long MOST = 24L << 20, MOST_ALL = 1L << 30;
    private static final int MOST_SECOND = 1 << 20;
    /** Ticks between two pictures on a tape. */
    static final int PACE = 4;

    private static final Map<UUID, Tape> OPEN = new HashMap<>();

    private Tapes() {}

    /** Forgets everything about a world that closes. */
    public static void forget() {
        OPEN.clear();
    }

    static Tape of(MinecraftServer server, UUID id) {
        return OPEN.computeIfAbsent(id, i -> new Tape(Computers.file(server, "tapes/" + i + ".tape")));
    }

    /** Whether the world has no room for more. */
    static boolean full(MinecraftServer server) {
        final Path folder = Computers.file(server, "tapes");
        if (!Files.isDirectory(folder)) return false;
        try (Stream<Path> files = Files.list(folder)) {
            return files.mapToLong(file -> file.toFile().length()).sum() > MOST_ALL;
        } catch (IOException e) {
            LOG.error("Could not look at the video cassettes", e);
            return true;
        }
    }

    /**
     * One second of video.
     *
     * @param frames five pictures. Null where there was none
     * @param strength how clear they arrived, in decibels
     * @param sounds one for each tick, packed. Empty where there was none
     */
    record Second(Frame[] frames, int strength, byte[][] sounds) {
        private byte[] pack() throws IOException {
            final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            final DataOutputStream out = new DataOutputStream(bytes);
            out.writeByte(strength);
            Frame last = null;
            for (Frame frame : frames) { // A picture that stays is there only once.
                final byte[] packed = frame == null || frame == last ? new byte[0] : frame.packed();
                out.writeInt(frame == null ? -1 : packed.length);
                out.write(packed);
                last = frame;
            }
            for (byte[] sound : sounds) {
                out.writeShort(sound.length);
                out.write(sound);
            }
            return bytes.toByteArray();
        }

        private static Second unpack(byte[] data) throws IOException {
            final DataInputStream in = new DataInputStream(new ByteArrayInputStream(data));
            final int strength = in.readByte();
            final Frame[] frames = new Frame[20 / PACE];
            Frame last = null;
            for (int i = 0; i < frames.length; i++) {
                final int length = in.readInt();
                if (length > 0) {
                    if (length > Frame.MOST_PACKED) throw new IOException("A picture is too large");
                    last = Frame.unpack(in.readNBytes(length));
                } else if (length < 0) last = null;
                frames[i] = last;
            }
            final byte[][] sounds = new byte[20][];
            for (int i = 0; i < sounds.length; i++) sounds[i] = in.readNBytes(in.readUnsignedShort());
            return new Second(frames, strength, sounds);
        }
    }

    static final class Tape {
        private final Path file;
        /** Where each second starts in the file, and where the last one ends. */
        private final List<Long> starts = new ArrayList<>();
        private long end;

        private Tape(Path file) {
            this.file = file;
            if (!Files.exists(file)) return;
            try (RandomAccessFile in = new RandomAccessFile(file.toFile(), "r")) {
                while (end + 4 <= in.length() && starts.size() < SECONDS) {
                    in.seek(end);
                    final int length = in.readInt();
                    if (length < 0 || length > MOST_SECOND || end + 4 + length > in.length()) break; // The game was killed while it wrote.
                    starts.add(end);
                    end += 4 + length;
                }
            } catch (IOException e) {
                LOG.error("Could not read video cassette {}", file, e);
            }
        }

        int seconds() {
            return starts.size();
        }

        /** One second of it, or null. */
        Second read(int second) {
            if (second < 0 || second >= starts.size()) return null;
            try (RandomAccessFile in = new RandomAccessFile(file.toFile(), "r")) {
                in.seek(starts.get(second));
                final byte[] data = new byte[in.readInt()];
                in.readFully(data);
                return Second.unpack(data);
            } catch (IOException e) {
                LOG.error("Could not read video cassette {}", file, e);
                return null;
            }
        }

        /** Records over one second and wipes everything after it. False when it doesn't fit. */
        boolean write(int second, Second what) {
            if (second > starts.size() || second >= SECONDS) return false;
            final long at = second == starts.size() ? end : starts.get(second);
            try {
                final byte[] data = what.pack();
                if (data.length > MOST_SECOND || at + 4 + data.length > MOST) return false;
                Files.createDirectories(file.getParent());
                try (RandomAccessFile out = new RandomAccessFile(file.toFile(), "rw")) {
                    out.setLength(at);
                    out.seek(at);
                    final byte[] all = new byte[4 + data.length];
                    java.nio.ByteBuffer.wrap(all).putInt(data.length).put(data);
                    out.write(all);
                }
                starts.subList(second, starts.size()).clear();
                starts.add(at);
                end = at + 4 + data.length;
                return true;
            } catch (IOException e) {
                LOG.error("Could not write video cassette {}", file, e);
                return false;
            }
        }
    }
}
