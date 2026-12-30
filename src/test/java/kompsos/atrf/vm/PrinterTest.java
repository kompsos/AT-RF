package kompsos.atrf.vm;

import kompsos.atrf.radio.Picture;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PrinterTest {
    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void cutsTextIntoPages() {
        assertEquals(List.of("one\ntwo"), Printer.pages("one\r\ntwo\n\n"));
        assertEquals(List.of("a       b"), Printer.pages("a\tb"));
        assertEquals(List.of("red"), Printer.pages("\033[1;31mred\033[0m\7"));
        assertEquals(List.of("one", "two"), Printer.pages("one\ftwo"));
        assertEquals(List.of(), Printer.pages("\n \n"));
        assertEquals(2, Printer.pages("line\n".repeat(37)).size());
        assertEquals(1, Printer.pages("line\n".repeat(36)).size());
        final String wide = Printer.pages("x".repeat(81)).getFirst();
        assertEquals("x".repeat(80) + "\nx", wide);
    }

    /** Whatever a program sends, every page fits on an item and only has things that can be shown. */
    @Test
    void neverMakesTooMuch() {
        final var random = new java.util.Random(4);
        for (int round = 0; round < 200; round++) {
            final byte[] junk = new byte[random.nextInt(20000)];
            random.nextBytes(junk);
            if (round % 2 == 0) for (int i = 0; i < junk.length; i++) junk[i] = (byte) "ab\t\n\f \033[".charAt((junk[i] & 255) % 8);
            for (String page : Printer.pages(new String(junk, StandardCharsets.UTF_8))) {
                assertTrue(page.length() <= Printer.MOST_TEXT);
                assertTrue(page.lines().count() <= Printer.LINES);
                assertTrue(page.lines().allMatch(line -> line.length() <= Printer.COLUMNS));
                assertTrue(page.chars().allMatch(c -> c == '\n' || !Character.isISOControl(c)));
            }
        }
        assertTrue(Printer.pages("\f".repeat(100_000)).size() <= Printer.MOST_PAGES + 1);
    }

    @Test
    void takesJobs() {
        final Printer printer = new Printer();
        assertEquals("none", printer.state());
        printer.fitted = true;
        printer.paper = 7;
        printer.load(bytes("he"));
        printer.load(bytes("llo"));
        printer.command("text");
        assertEquals("ready 7 1 ok", printer.state());
        assertEquals("hello", printer.next().text());
        assertNull(printer.next());
        for (int i = 0; i < 100; i++) printer.load(new byte[8192]);
        printer.command("text");
        assertEquals("ready 7 0 long", printer.state());
        printer.load(bytes("P6\n160 120\n255\nshort"));
        printer.command("photo");
        assertEquals("ready 7 0 bad", printer.state());
        printer.load(RadioCard.file(new byte[Picture.BYTES]));
        printer.command("photo");
        assertNotNull(printer.next().picture());
        for (int i = 0; i < 50; i++) {
            printer.load(bytes("page"));
            printer.command("text");
        }
        assertEquals("ready 7 " + Printer.MOST_PAGES + " full", printer.state());
        printer.command("stop");
        assertEquals("ready 7 0 ok", printer.state());
        assertTrue(printer.takeStop());
        assertTrue(!printer.takeStop());
    }
}
