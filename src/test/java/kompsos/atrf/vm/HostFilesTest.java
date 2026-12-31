package kompsos.atrf.vm;

import li.cil.sedna.fs.Path;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HostFilesTest {
    private static Path path(String path) {
        return new Path(path.isEmpty() ? List.of() : List.of(path.split("/")));
    }

    @Test
    void knowsItsFolders() {
        final HostFiles files = new HostFiles().text("info", () -> "").text("one/two/file", () -> "text").drive("discs/floppy", () -> null, true);
        for (String folder : List.of("", "one", "one/two", "discs", "discs/floppy")) {
            assertTrue(files.isDirectory(path(folder)), folder);
            assertTrue(files.exists(path(folder)), folder);
        }
        for (String file : List.of("info", "one/two/file")) {
            assertFalse(files.isDirectory(path(file)), file);
            assertTrue(files.exists(path(file)), file);
        }
        // The start of a name is not a folder, and an empty drive has nothing in it.
        for (String nothing : List.of("on", "one/tw", "one/file", "disc", "discs/flop", "discs/floppy/file")) {
            assertFalse(files.isDirectory(path(nothing)), nothing);
            assertFalse(files.exists(path(nothing)), nothing);
        }
    }

    @Test
    void readsAFile() throws Exception {
        assertEquals(5, new HostFiles().text("one/file", () -> "text").getAttributes(path("one/file")).size());
    }
}
