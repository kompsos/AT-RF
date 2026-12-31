package kompsos.atrf.vm;

import li.cil.sedna.buildroot.Buildroot;
import li.cil.sedna.device.block.ByteBufferBlockDevice;

import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.zip.Deflater;
import java.util.zip.GZIPOutputStream;

/**
 * Makes the Microbloc Minestone disk. It starts the stock Linux image in the emulator and lets Linux
 * itself format a new disk and copy the system over, so no other tools are needed.
 */
public final class MinestoneBuilder {
    private static final Set<String> NAMES_VERSION = Set.of("os-release", "motd", "issue");
    private static final int DISK_MB = Part.SEAGRAVEL_ROCK_40.amount;

    public static void main(String[] args) throws Exception {
        final Path overlay = Path.of(args[0]), output = Path.of(args[1]);
        final HostFiles files = new HostFiles().bytes("build.sh", Files.readAllBytes(overlay.resolveSibling("build.sh")));
        final List<Path> sources;
        try (var walk = Files.walk(overlay)) {
            sources = walk.filter(Files::isRegularFile).toList();
        }
        for (Path file : sources) {
            byte[] bytes = Files.readAllBytes(file);
            if (NAMES_VERSION.contains(file.getFileName().toString())) bytes = new String(bytes, StandardCharsets.UTF_8).replace("@VERSION@", args[2]).getBytes(StandardCharsets.UTF_8);
            files.bytes("overlay/" + overlay.relativize(file).toString().replace('\\', '/'), bytes);
        }

        final Path released = overlay.resolveSibling("released");
        final TreeSet<String> fingerprints = new TreeSet<>(Files.readAllLines(released));
        files.bytes("released", (String.join("\n", fingerprints) + "\n").getBytes(StandardCharsets.UTF_8));

        final byte[] firmware;
        try (var in = Buildroot.getSednaFirmware()) {
            firmware = in.readAllBytes();
        }
        if (Buildroot.getSednaFirmwareRegionSize() != 8192) throw new IllegalStateException("Firmware region size changed");
        final byte[] disk = new byte[DISK_MB * 1024 * 1024];
        final StringBuilder log = new StringBuilder();
        final ByteQueue keyboard = new ByteQueue();
        try (Board board = new Board(firmware, 8192, 100_000_000, 64, files, 0, "", null, new Nic[0],
                ByteBufferBlockDevice.createFromStream(Buildroot.getRootFilesystem(), false),
                ByteBufferBlockDevice.wrap(ByteBuffer.wrap(disk), false))) {
            await(board, keyboard, log, "login:");
            keyboard.add("root\n".getBytes());
            await(board, keyboard, log, "# ");
            keyboard.add("sh /mnt/atrf/build.sh; echo EXIT-$?; poweroff\n".getBytes());
            await(board, keyboard, log, "BUILD-OK\r\nEXIT-0");
            while (board.run(1_000_000, b -> log.append((char) b), keyboard)) ;
        }

        final int before = fingerprints.size();
        final List<String> built = log.toString().lines().filter(line -> line.startsWith("FINGERPRINT ")).map(line -> line.substring(12).strip()).toList();
        if (built.size() < 500) throw new IllegalStateException("Only " + built.size() + " fingerprints");
        fingerprints.addAll(built);
        Files.writeString(released, String.join("\n", fingerprints) + "\n");
        System.out.println(fingerprints.size() - before + " new fingerprints");

        Files.createDirectories(output);
        Files.write(output.resolve("firmware.bin"), firmware);
        try (OutputStream out = new GZIPOutputStream(Files.newOutputStream(output.resolve("disk.img.gz"))) {
            { def.setLevel(Deflater.BEST_COMPRESSION); }
        }) {
            out.write(disk);
        }
        System.out.println("Built " + output + ", " + Files.size(output.resolve("disk.img.gz")) / 1024 + " KB");
    }

    private static void await(Board board, ByteQueue keyboard, StringBuilder log, String text) throws Exception {
        final int from = log.length();
        for (int i = 0; i < 20_000; i++) {
            if (!board.run(1_000_000, b -> log.append((char) b), keyboard)) break;
            if (log.indexOf(text, from) >= 0) return;
            if (log.indexOf("\nEXIT-1", from) >= 0 || log.indexOf("\nEXIT-2", from) >= 0) break;
        }
        throw new IllegalStateException("Never saw [" + text + "]. Output:\n" + log);
    }
}
