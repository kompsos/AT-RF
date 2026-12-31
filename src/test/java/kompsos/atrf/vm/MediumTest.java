package kompsos.atrf.vm;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

class MediumTest {
    @TempDir
    Path dir;

    private static ByteBuffer bytes(String text) {
        return ByteBuffer.wrap(text.getBytes(StandardCharsets.UTF_8));
    }

    private static String read(Medium disc, String... path) throws IOException {
        try (Medium.Open file = disc.open(path)) {
            final ByteBuffer to = ByteBuffer.allocate(100);
            file.read(0, to);
            return new String(to.array(), 0, to.position(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void keepsFilesAndCountsThem() throws IOException {
        final AtomicLong total = new AtomicLong();
        final Medium.Budget budget = n -> total.addAndGet(n) >= 0;
        final Path folder = dir.resolve("disc");
        final Medium disc = new Medium(folder, 10_000, budget);
        disc.makeFolder("a");
        try (Medium.Open file = disc.create("a", "one.txt")) {
            file.write(0, bytes("hello"));
            file.write(5, bytes(" there"));
        }
        assertEquals("hello there", read(disc, "a", "one.txt"));
        disc.rename(new String[]{"a", "one.txt"}, new String[]{"two.txt"});
        assertFalse(disc.exists("a", "one.txt"));
        disc.resize(5, "two.txt");
        assertEquals("hello", read(disc, "two.txt"));
        assertEquals(disc.used(), total.get());
        disc.close();

        final Medium again = new Medium(folder, 10_000, budget);
        assertEquals("hello", read(again, "two.txt"));
        assertEquals(disc.used(), again.used());
        assertThrows(IOException.class, () -> again.rename(new String[]{"a"}, new String[]{"a", "b"}));

        // Full is full, and what is deleted gives its room back.
        try (Medium.Open file = again.open("two.txt")) {
            assertThrows(IOException.class, () -> file.write(9_000, bytes("x".repeat(500))));
            again.remove("two.txt");
            assertEquals(5, file.read(0, ByteBuffer.allocate(5))); // Still open
        }
        again.removeAll("a");
        assertEquals(0, again.used());
        assertEquals(0, total.get());
        again.close();
        try (var files = Files.list(folder)) {
            assertEquals(1, files.count());
        }
    }

    @Test
    void namesNeverReachTheRealDisk() throws IOException {
        final Path folder = dir.resolve("inner/disc");
        final Medium disc = new Medium(folder, 100_000, n -> true);
        for (String bad : new String[]{"..", ".", "", "a/b", "../x", "a\0b", "x".repeat(200)}) assertThrows(IOException.class, () -> disc.create(bad), bad);
        for (String odd : new String[]{"..\\..\\up.txt", "C:\\up", "CON", "a:b", "list", "7"}) {
            try (Medium.Open file = disc.create(odd)) {
                file.write(0, bytes(odd));
            }
            assertEquals(odd, read(disc, odd));
        }
        disc.close();
        try (var files = Files.walk(dir)) {
            assertTrue(files.filter(Files::isRegularFile).allMatch(f -> f.getParent().equals(folder) && f.getFileName().toString().matches("\\d+|list")));
        }
        assertEquals("song.wav", Medium.cleanName("C:\\Users\\me\\..\\song.wav"));
        assertEquals("my_song_1_.mp3", Medium.cleanName("../my song (1).mp3"));
        assertEquals("file", Medium.cleanName("..."));
        assertEquals("hidden", Medium.cleanName("/etc/.hidden"));
    }

    /** A list that was cut off, as after a power cut, must not cost the files. */
    @Test
    void damagedListKeepsTheFiles() throws IOException {
        final Path folder = dir.resolve("damaged");
        final Medium disc = new Medium(folder, 10_000, n -> true);
        for (String name : new String[]{"a", "b"}) try (Medium.Open file = disc.create(name)) {
            file.write(0, bytes("old " + name));
        }
        disc.close();
        Files.write(folder.resolve("list"), new byte[6]);

        for (int i = 0; i < 2; i++) { // The second time, the new list is fine.
            final Medium again = new Medium(folder, 10_000, n -> true);
            again.sweep();
            try (Medium.Open file = again.create("new" + i)) {
                file.write(0, bytes("new"));
            }
            assertEquals("new", read(again, "new" + i));
            again.close();
        }
        assertEquals("old a", Files.readString(folder.resolve("1")));
        assertEquals("old b", Files.readString(folder.resolve("2")));
    }
}
