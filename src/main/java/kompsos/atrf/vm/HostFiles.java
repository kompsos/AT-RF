package kompsos.atrf.vm;

import li.cil.sedna.fs.DirectoryEntry;
import li.cil.sedna.fs.FileHandle;
import li.cil.sedna.fs.FileMode;
import li.cil.sedna.fs.FileSystem;
import li.cil.sedna.fs.FileSystemStats;
import li.cil.sedna.fs.FileType;
import li.cil.sedna.fs.Path;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.NoSuchFileException;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The folder the computer shares with Linux at /mnt/atrf. Every file is made up on the spot:
 * reading one asks the mod, writing one tells the mod.
 */
public final class HostFiles implements FileSystem {
    /** @param size what the file claims to hold, without reading it */
    private record Entry(Supplier<byte[]> read, Consumer<byte[]> write, java.util.function.IntSupplier size) {}

    private final Map<String, Entry> files = new TreeMap<>();

    public HostFiles text(String path, Supplier<String> read) {
        return add(path, read, null);
    }

    public HostFiles add(String path, Supplier<String> read, Consumer<String> write) {
        final Supplier<byte[]> bytes = () -> (read.get() + "\n").getBytes(StandardCharsets.UTF_8);
        files.put(path, new Entry(bytes, write == null ? null : data -> write.accept(new String(data, StandardCharsets.UTF_8).trim()), () -> bytes.get().length));
        return this;
    }

    public HostFiles bytes(String path, byte[] data) {
        files.put(path, new Entry(() -> data, null, () -> data.length));
        return this;
    }

    /** A stream of bytes. Reading at the start takes what is there. */
    public HostFiles stream(String path, Supplier<byte[]> take, Consumer<byte[]> write) {
        files.put(path, new Entry(take, write, () -> 0));
        return this;
    }

    private Entry entry(Path path) throws IOException {
        final Entry entry = files.get(path.toString());
        if (entry == null) throw new NoSuchFileException(path.toString());
        return entry;
    }

    @Override
    public FileSystemStats statfs() {
        return new FileSystemStats();
    }

    @Override
    public long getUniqueId(Path path) {
        return path.toString().hashCode() & 0xFFFFFFFFL;
    }

    @Override
    public boolean exists(Path path) {
        return files.containsKey(path.toString()) || isDirectory(path);
    }

    @Override
    public boolean isDirectory(Path path) {
        final String name = path.toString();
        return name.isEmpty() || files.keySet().stream().anyMatch(k -> k.startsWith(name + "/"));
    }

    @Override
    public boolean isWritable(Path path) {
        final Entry entry = files.get(path.toString());
        return entry != null && entry.write != null;
    }

    @Override
    public boolean isReadable(Path path) {
        return true;
    }

    @Override
    public boolean isExecutable(Path path) {
        return isDirectory(path);
    }

    @Override
    public BasicFileAttributes getAttributes(Path path) throws IOException {
        final boolean dir = isDirectory(path);
        final long size = dir ? 0 : entry(path).size.getAsInt();
        final FileTime now = FileTime.fromMillis(System.currentTimeMillis());
        return new BasicFileAttributes() {
            public FileTime lastModifiedTime() { return now; }
            public FileTime lastAccessTime() { return now; }
            public FileTime creationTime() { return now; }
            public boolean isRegularFile() { return !dir; }
            public boolean isDirectory() { return dir; }
            public boolean isSymbolicLink() { return false; }
            public boolean isOther() { return false; }
            public long size() { return size; }
            public Object fileKey() { return null; }
        };
    }

    @Override
    public FileHandle open(Path path, int flags) throws IOException {
        if (isDirectory(path)) return new Directory(list(path));
        final Entry entry = entry(path);
        if ((flags & FileMode.WRITE) != 0 && entry.write == null) throw new AccessDeniedException(path.toString());
        return new Handle(entry);
    }

    private List<DirectoryEntry> list(Path path) {
        final String base = path.toString().isEmpty() ? "" : path + "/";
        final Map<String, FileType> names = new TreeMap<>();
        for (String key : files.keySet()) {
            if (!key.startsWith(base)) continue;
            final String rest = key.substring(base.length());
            final int slash = rest.indexOf('/');
            names.put(slash < 0 ? rest : rest.substring(0, slash), slash < 0 ? FileType.FILE : FileType.DIRECTORY);
        }
        final List<DirectoryEntry> result = new ArrayList<>();
        names.forEach((name, type) -> {
            final DirectoryEntry entry = new DirectoryEntry();
            entry.name = name;
            entry.type = type;
            result.add(entry);
        });
        return result;
    }

    @Override
    public void mkdir(Path path) throws IOException {
        throw new AccessDeniedException(path.toString());
    }

    @Override
    public FileHandle create(Path path, int flags) throws IOException {
        throw new AccessDeniedException(path.toString());
    }

    @Override
    public void unlink(Path path) throws IOException {
        throw new AccessDeniedException(path.toString());
    }

    @Override
    public void rename(Path from, Path to) throws IOException {
        throw new AccessDeniedException(from.toString());
    }

    private static final class Handle implements FileHandle {
        private final Entry entry;
        private byte[] data;

        Handle(Entry entry) {
            this.entry = entry;
        }

        @Override
        public int read(long offset, ByteBuffer buffer) {
            if (data == null || offset == 0) data = entry.read.get();
            if (offset >= data.length) return 0;
            final int n = Math.min(buffer.remaining(), data.length - (int) offset);
            buffer.put(data, (int) offset, n);
            return n;
        }

        @Override
        public int write(long offset, ByteBuffer buffer) throws IOException {
            if (entry.write == null) throw new IOException();
            final byte[] bytes = new byte[buffer.remaining()];
            buffer.get(bytes);
            entry.write.accept(bytes);
            return bytes.length;
        }

        @Override
        public List<DirectoryEntry> readdir() throws IOException {
            throw new IOException();
        }

        @Override
        public void close() {}
    }

    private record Directory(List<DirectoryEntry> readdir) implements FileHandle {
        @Override
        public int read(long offset, ByteBuffer buffer) throws IOException {
            throw new IOException();
        }

        @Override
        public int write(long offset, ByteBuffer buffer) throws IOException {
            throw new IOException();
        }

        @Override
        public void close() {}
    }
}
