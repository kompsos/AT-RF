package kompsos.atrf.vm;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.Closeable;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.AccessDeniedException;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.NotDirectoryException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * What is on a CD, a USB drive or a floppy disc. Computers in the game and the upload menu both go through this class.
 *
 * <p>On the real computer it is a folder with a list and one file for each file on the disc. Those files are only ever
 * named with a number that is counted here, so no name that comes from a player or from a program in the game can point
 * at anything else. The names and folders that a computer in the game sees exist in the list alone, and nothing in this
 * folder is ever run or opened as anything but plain bytes.
 */
public final class Medium implements Closeable {
    private static final Logger LOG = LoggerFactory.getLogger("AT/RF discs");
    private static final int FORMAT = 1;
    public static final int MOST_ENTRIES = 2000, LONGEST_NAME = 120, DEEPEST = 16;
    /** Every file and folder takes this much, so that a disc can't hold endless empty ones. */
    private static final int ENTRY = 512;
    private static final String LIST = "list";
    /** A list that could not be read. While it is there, no file of the disc is thrown away, so that somebody can still save them. */
    private static final String DAMAGED = "list.damaged";

    /** Keeps count of all discs together. */
    public interface Budget {
        /** Takes room, or gives it back when it is negative. Returns false when there isn't that much. */
        boolean take(long bytes);
    }

    /** A file, or a folder when it has a list of what is in it. */
    private static final class Node {
        final Map<String, Node> inside;
        final int number;
        long size, time;
        FileChannel channel;
        int users;
        boolean gone;

        Node(boolean folder, int number, long time) {
            inside = folder ? new TreeMap<>() : null;
            this.number = number;
            this.time = time;
        }
    }

    /** A name with what the files window shows about it. */
    public record Entry(String name, boolean folder, long size) {}

    private final Path folder;
    private final long capacity;
    private final Budget budget;
    private final Node root = new Node(true, -1, 0);
    private int next = 1, entries;
    private long used;
    private boolean changed, damaged;

    /** Opens what is in a folder, or starts empty when there is nothing yet. */
    public Medium(Path folder, long capacity, Budget budget) {
        this.folder = folder;
        this.capacity = capacity;
        this.budget = budget;
        final Path list = folder.resolve(LIST);
        if (!Files.exists(list)) return;
        try (DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(Files.newInputStream(list)))) {
            if (in.readInt() != FORMAT) throw new IOException("Unknown format");
            next = in.readInt();
            read(in, root, 0);
        } catch (IOException | RuntimeException e) {
            LOG.error("Could not read all of the disc in {}. Its files are kept there.", folder, e);
            keepAll();
        }
    }

    /** Puts a damaged list aside, and counts on after the last file so that a new one never takes the place of an old one. */
    private void keepAll() {
        damaged = true;
        try (var files = Files.list(folder)) {
            Files.copy(folder.resolve(LIST), folder.resolve(DAMAGED), StandardCopyOption.REPLACE_EXISTING);
            for (Path file : files.toList()) {
                final String name = file.getFileName().toString();
                if (name.matches("\\d{1,9}")) next = Math.max(next, Integer.parseInt(name) + 1);
            }
        } catch (IOException e) {
            LOG.error("Could not put the damaged list in {} aside", folder, e);
        }
    }

    private void read(DataInputStream in, Node to, int depth) throws IOException {
        final int count = in.readInt();
        for (int i = 0; i < count; i++) {
            final String name = in.readUTF();
            final int number = in.readInt();
            final long time = in.readLong();
            if (depth > DEEPEST || entries >= MOST_ENTRIES || number >= next) throw new IOException("Damaged list");
            final Node node = new Node(number < 0, number, time);
            if (number < 0) read(in, node, depth + 1);
            else node.size = Files.exists(file(number)) ? Files.size(file(number)) : 0;
            to.inside.put(name, node);
            entries++;
            used += ENTRY + node.size;
        }
    }

    private void write(DataOutputStream out, Node from) throws IOException {
        out.writeInt(from.inside.size());
        for (Map.Entry<String, Node> e : from.inside.entrySet()) {
            out.writeUTF(e.getKey());
            out.writeInt(e.getValue().number);
            out.writeLong(e.getValue().time);
            if (e.getValue().inside != null) write(out, e.getValue());
        }
    }

    /** Writes the list when something changed. */
    public synchronized void save() {
        if (!changed) return;
        try {
            Files.createDirectories(folder);
            final Path part = folder.resolve(LIST + ".part");
            try (DataOutputStream out = new DataOutputStream(new java.io.BufferedOutputStream(Files.newOutputStream(part)))) {
                out.writeInt(FORMAT);
                out.writeInt(next);
                write(out, root);
            }
            Files.move(part, folder.resolve(LIST), StandardCopyOption.REPLACE_EXISTING);
            changed = false;
        } catch (IOException e) {
            LOG.error("Could not save the disc in {}", folder, e);
        }
    }

    @Override
    public synchronized void close() {
        save();
        close(root);
    }

    private static void close(Node node) {
        if (node.inside != null) node.inside.values().forEach(Medium::close);
        shut(node);
    }

    private static void shut(Node node) {
        try {
            if (node.channel != null) node.channel.close();
        } catch (IOException e) {
            LOG.warn("Could not close a file of a disc", e);
        }
        node.channel = null;
    }

    private Path file(int number) {
        return folder.resolve(Integer.toString(number));
    }

    public long capacity() {
        return capacity;
    }

    public synchronized long used() {
        return used;
    }

    public synchronized int entries() {
        return entries;
    }

    // ---------------------------------------------------------------- finding things

    private Node find(String[] path) {
        Node node = root;
        for (String part : path) {
            if (node.inside == null) return null;
            node = node.inside.get(part);
            if (node == null) return null;
        }
        return node;
    }

    private Node need(String[] path) throws IOException {
        final Node node = find(path);
        if (node == null) throw new NoSuchFileException(last(path));
        return node;
    }

    private static String last(String[] path) {
        return path.length == 0 ? "" : path[path.length - 1];
    }

    /** The folder that something is in or is about to be in. */
    private Node parent(String[] path) throws IOException {
        if (path.length == 0) throw new AccessDeniedException("");
        final Node node = need(java.util.Arrays.copyOf(path, path.length - 1));
        if (node.inside == null) throw new NotDirectoryException(last(path));
        return node;
    }

    private static void check(String[] path) throws IOException {
        final String name = last(path);
        if (path.length > DEEPEST || name.isEmpty() || name.length() > LONGEST_NAME || name.equals(".") || name.equals("..")
                || name.chars().anyMatch(c -> c == '/' || c < ' ' || c == 127)) throw new AccessDeniedException(name);
    }

    public synchronized boolean exists(String... path) {
        return find(path) != null;
    }

    public synchronized boolean isFolder(String... path) {
        final Node node = find(path);
        return node != null && node.inside != null;
    }

    public synchronized long size(String... path) {
        final Node node = find(path);
        return node == null ? 0 : node.size;
    }

    public synchronized long time(String... path) {
        final Node node = find(path);
        return node == null ? 0 : node.time;
    }

    public synchronized List<Entry> list(String... path) {
        final Node node = find(path);
        final List<Entry> found = new ArrayList<>();
        if (node != null && node.inside != null) node.inside.forEach((name, n) -> found.add(new Entry(name, n.inside != null, n.size)));
        return found;
    }

    // ---------------------------------------------------------------- changing things

    /** Takes room on this disc and in the world, or gives it back. */
    private boolean take(long bytes) {
        if (bytes > 0 && used + bytes > capacity || !budget.take(bytes)) return false;
        used += bytes;
        return true;
    }

    private Node add(String[] path, boolean folder) throws IOException {
        check(path);
        final Node parent = parent(path);
        if (parent.inside.containsKey(last(path))) throw new FileAlreadyExistsException(last(path));
        if (entries >= MOST_ENTRIES || !take(ENTRY)) throw new IOException("The disc is full");
        final Node node = new Node(folder, folder ? -1 : next++, System.currentTimeMillis());
        parent.inside.put(last(path), node);
        entries++;
        changed = true;
        return node;
    }

    public synchronized void makeFolder(String... path) throws IOException {
        add(path, true);
    }

    /** Takes away a file or an empty folder. A program that still has the file open can go on using it. */
    public synchronized void remove(String... path) throws IOException {
        final Node node = need(path);
        if (path.length == 0) throw new AccessDeniedException("");
        if (node.inside != null && !node.inside.isEmpty()) throw new DirectoryNotEmptyException(last(path));
        parent(path).inside.remove(last(path));
        drop(node);
    }

    /** Takes away a file or a folder with everything in it. */
    public synchronized void removeAll(String... path) throws IOException {
        final Node node = need(path);
        if (path.length == 0) throw new AccessDeniedException("");
        parent(path).inside.remove(last(path));
        dropAll(node);
    }

    private void dropAll(Node node) {
        if (node.inside != null) node.inside.values().forEach(this::dropAll);
        drop(node);
    }

    private void drop(Node node) {
        entries--;
        take(-ENTRY);
        changed = true;
        node.gone = true;
        if (node.inside == null && node.users == 0) erase(node);
    }

    private void erase(Node node) {
        take(-node.size);
        node.size = 0;
        shut(node);
        try {
            Files.deleteIfExists(file(node.number));
        } catch (IOException e) {
            LOG.warn("Could not delete a file of a disc", e);
        }
    }

    public synchronized void rename(String[] from, String[] to) throws IOException {
        final Node node = need(from);
        check(to);
        if (from.length == 0) throw new AccessDeniedException("");
        if (to.length >= from.length && java.util.Arrays.equals(from, java.util.Arrays.copyOf(to, from.length))) {
            if (to.length == from.length) return;
            throw new AccessDeniedException(last(to)); // A folder can't go into itself.
        }
        final Node there = find(to), target = parent(to);
        if (to.length + depth(node) > DEEPEST) throw new AccessDeniedException(last(to));
        if (there != null) {
            if ((there.inside == null) != (node.inside == null)) throw new FileAlreadyExistsException(last(to));
            remove(to);
        }
        parent(from).inside.remove(last(from));
        target.inside.put(last(to), node);
        changed = true;
    }

    private static int depth(Node node) {
        return node.inside == null ? 0 : 1 + node.inside.values().stream().mapToInt(Medium::depth).max().orElse(0);
    }

    /** Cuts a file off, or fills it up with zeros. */
    public synchronized void resize(long size, String... path) throws IOException {
        try (Open open = open(path)) {
            open.resize(size);
        }
    }

    /** Makes these the only files. */
    public synchronized void fill(Map<String, byte[]> files) throws IOException {
        for (Entry old : list()) removeAll(old.name());
        for (Map.Entry<String, byte[]> file : files.entrySet()) try (Open open = create(file.getKey())) {
            open.write(0, ByteBuffer.wrap(file.getValue()));
        }
    }

    public synchronized Open open(String... path) throws IOException {
        final Node node = need(path);
        if (node.inside != null) throw new AccessDeniedException(last(path));
        return new Open(node);
    }

    public synchronized Open create(String... path) throws IOException {
        return new Open(add(path, false));
    }

    /** A file that is in use. */
    public final class Open implements Closeable {
        private final Node node;
        private boolean closed;

        private Open(Node node) {
            this.node = node;
            node.users++;
        }

        private FileChannel channel() throws IOException {
            if (closed) throw new IOException("Closed");
            if (node.channel == null || !node.channel.isOpen()) {
                Files.createDirectories(folder);
                node.channel = FileChannel.open(file(node.number), StandardOpenOption.CREATE, StandardOpenOption.READ, StandardOpenOption.WRITE);
            }
            return node.channel;
        }

        /** Returns how many bytes were there to read, 0 at the end. */
        public int read(long at, ByteBuffer to) throws IOException {
            synchronized (Medium.this) {
                if (at < 0 || at >= node.size) return 0;
                return Math.max(0, channel().read(to, at));
            }
        }

        public int write(long at, ByteBuffer from) throws IOException {
            synchronized (Medium.this) {
                final int count = from.remaining();
                if (at < 0 || at > capacity) throw new IOException("Too far");
                grow(at + count);
                long to = at;
                while (from.hasRemaining()) to += channel().write(from, to);
                node.time = System.currentTimeMillis();
                changed = true;
                return count;
            }
        }

        private void grow(long size) throws IOException {
            if (size <= node.size) return;
            if (!take(size - node.size)) throw new IOException("The disc is full");
            node.size = size;
        }

        void resize(long size) throws IOException {
            synchronized (Medium.this) {
                if (size < 0 || size > capacity) throw new IOException("Too large");
                if (size < node.size) {
                    channel().truncate(size);
                    take(size - node.size);
                    node.size = size;
                } else if (size > node.size) {
                    grow(size);
                    channel().write(ByteBuffer.allocate(1), size - 1);
                }
                node.time = System.currentTimeMillis();
                changed = true;
            }
        }

        @Override
        public void close() {
            synchronized (Medium.this) {
                if (closed) return;
                closed = true;
                if (--node.users > 0) return;
                if (node.gone) erase(node);
                else shut(node);
            }
        }
    }

    // ---------------------------------------------------------------- uploads

    /** The characters that a file from outside may have in its name. Everything else becomes a line. */
    public static String cleanName(String name) {
        final String last = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
        String clean = last.replaceAll("[^A-Za-z0-9._-]+", "_").replaceAll("^[.-]+", "");
        final int dot = clean.lastIndexOf('.');
        final String end = dot > 0 && clean.length() - dot <= 10 ? clean.substring(dot) : "";
        if (clean.length() > 60) clean = clean.substring(0, 60 - end.length()) + end;
        return clean.isEmpty() ? "file" : clean;
    }

    /** Files that nothing in the list belongs to, left behind when the game stopped in the middle of something. */
    public synchronized void sweep() {
        final Set<String> known = new HashSet<>(Set.of(LIST));
        collect(root, known);
        if (damaged || !Files.isDirectory(folder) || Files.exists(folder.resolve(DAMAGED))) return;
        try (var files = Files.list(folder)) {
            for (Path file : files.toList()) {
                final String name = file.getFileName().toString();
                if (!known.contains(name) && (name.matches("\\d{1,10}") || name.equals(LIST + ".part"))) Files.delete(file);
            }
        } catch (IOException e) {
            LOG.warn("Could not clean up the disc in {}", folder, e);
        }
    }

    private static void collect(Node node, Set<String> names) {
        if (node.inside == null) names.add(Integer.toString(node.number));
        else node.inside.values().forEach(n -> collect(n, names));
    }
}
