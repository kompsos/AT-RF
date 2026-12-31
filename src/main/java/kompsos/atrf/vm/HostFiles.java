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
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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

    /** A folder that is really a disc. The supplier gives null while the drive is empty. */
    private record Drive(String folder, String[] parts, Supplier<Medium> medium, boolean writable) {}

    /** Where a path is on a disc. */
    private record Place(Drive drive, Medium medium, String[] path) {}

    private final Map<String, Entry> files = new TreeMap<>();
    private final List<Drive> drives = new ArrayList<>();
    /** Every folder that has a file or a drive in it. Linux asks for them all the time. */
    private final Set<String> folders = new HashSet<>();

    public HostFiles text(String path, Supplier<String> read) {
        return add(path, read, null);
    }

    public HostFiles add(String path, Supplier<String> read, Consumer<String> write) {
        final Supplier<byte[]> bytes = () -> (read.get() + "\n").getBytes(StandardCharsets.UTF_8);
        put(path, new Entry(bytes, write == null ? null : data -> write.accept(new String(data, StandardCharsets.UTF_8).trim()), () -> bytes.get().length));
        return this;
    }

    public HostFiles bytes(String path, byte[] data) {
        put(path, new Entry(() -> data, null, () -> data.length));
        return this;
    }

    /** A stream of bytes. Reading at the start takes what is there. */
    public HostFiles stream(String path, Supplier<byte[]> take, Consumer<byte[]> write) {
        put(path, new Entry(take, write, () -> 0));
        return this;
    }

    private void put(String path, Entry entry) {
        files.put(path, entry);
        addFolders(path);
    }

    /** Remembers the folders that a path is in. */
    private void addFolders(String path) {
        for (int end = path.lastIndexOf('/'); end > 0; end = path.lastIndexOf('/', end - 1)) folders.add(path.substring(0, end));
    }

    /** A folder with what is on a disc. */
    public HostFiles drive(String folder, Supplier<Medium> medium, boolean writable) {
        drives.add(new Drive(folder, folder.split("/"), medium, writable));
        addFolders(folder);
        return this;
    }

    /** Where a path is on a disc, or null when it isn't on one. */
    private Place place(Path path) {
        final String[] parts = path.getParts();
        for (Drive drive : drives) {
            final String[] folder = drive.parts;
            if (parts.length < folder.length || !Arrays.equals(folder, 0, folder.length, parts, 0, folder.length)) continue;
            return new Place(drive, drive.medium.get(), Arrays.copyOfRange(parts, folder.length, parts.length));
        }
        return null;
    }

    /** The same for something that is about to change. */
    private Place writable(Path path) throws IOException {
        final Place place = place(path);
        if (place == null || place.medium == null || !place.drive.writable) throw new AccessDeniedException(path.toString());
        return place;
    }

    /** Cuts off or fills up a file on a disc. Other files have no size to change. */
    void resize(Path path, long size) throws IOException {
        if (place(path) == null) return;
        final Place place = writable(path);
        place.medium.resize(size, place.path);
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

    /** How much room there is where a path is. */
    FileSystemStats room(Path path) {
        final FileSystemStats stats = new FileSystemStats();
        stats.blockSize = 512;
        stats.maxNameLength = Medium.LONGEST_NAME;
        final Place place = place(path);
        if (place == null || place.medium == null) return stats;
        stats.blockCount = place.medium.capacity() / 512;
        stats.freeBlockCount = stats.availableBlockCount = Math.max(0, place.medium.capacity() - place.medium.used()) / 512;
        stats.fileCount = Medium.MOST_ENTRIES;
        stats.freeFileCount = Medium.MOST_ENTRIES - place.medium.entries();
        return stats;
    }

    @Override
    public long getUniqueId(Path path) {
        final String name = path.toString();
        long id = 7;
        for (int i = 0; i < name.length(); i++) id = id * 0x100000001B3L ^ name.charAt(i);
        return id & Long.MAX_VALUE;
    }

    @Override
    public boolean exists(Path path) {
        final Place place = place(path);
        if (place != null) return place.path.length == 0 || place.medium != null && place.medium.exists(place.path);
        return files.containsKey(path.toString()) || isDirectory(path);
    }

    @Override
    public boolean isDirectory(Path path) {
        final Place place = place(path);
        if (place != null) return place.path.length == 0 || place.medium != null && place.medium.isFolder(place.path);
        final String name = path.toString();
        return name.isEmpty() || folders.contains(name);
    }

    @Override
    public boolean isWritable(Path path) {
        final Place place = place(path);
        if (place != null) return place.medium != null && place.drive.writable;
        final Entry entry = files.get(path.toString());
        return entry != null && entry.write != null;
    }

    @Override
    public boolean isReadable(Path path) {
        return true;
    }

    @Override
    public boolean isExecutable(Path path) {
        return isDirectory(path) || path.toString().startsWith("programs/");
    }

    @Override
    public BasicFileAttributes getAttributes(Path path) throws IOException {
        final boolean dir = isDirectory(path);
        final Place place = place(path);
        if (place != null && !exists(path)) throw new NoSuchFileException(path.toString());
        final long size = dir ? 0 : place != null ? place.medium.size(place.path) : entry(path).size.getAsInt();
        final long time = place == null || place.medium == null || place.path.length == 0 ? 0 : place.medium.time(place.path);
        final FileTime now = FileTime.fromMillis(time > 0 ? time : System.currentTimeMillis());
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
        final Place place = place(path);
        if (place != null) {
            if ((flags & (FileMode.WRITE | FileMode.TRUNCATE)) != 0) writable(path);
            if (place.medium == null) throw new NoSuchFileException(path.toString());
            final Medium.Open file = place.medium.open(place.path);
            if ((flags & FileMode.TRUNCATE) != 0) file.resize(0);
            return new OnDisc(place, file);
        }
        final Entry entry = entry(path);
        if ((flags & FileMode.WRITE) != 0 && entry.write == null) throw new AccessDeniedException(path.toString());
        return new Handle(entry);
    }

    private List<DirectoryEntry> list(Path path) {
        final String base = path.toString().isEmpty() ? "" : path + "/";
        final Map<String, FileType> names = new TreeMap<>();
        final Place place = place(path);
        if (place != null && place.medium != null) for (Medium.Entry e : place.medium.list(place.path)) names.put(e.name(), e.folder() ? FileType.DIRECTORY : FileType.FILE);
        for (Drive drive : drives) if (drive.folder.startsWith(base)) names.put(drive.folder.substring(base.length()).split("/")[0], FileType.DIRECTORY);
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
        final Place place = writable(path);
        place.medium.makeFolder(place.path);
    }

    @Override
    public FileHandle create(Path path, int flags) throws IOException {
        final Place place = writable(path);
        return new OnDisc(place, place.medium.create(place.path));
    }

    @Override
    public void unlink(Path path) throws IOException {
        final Place place = writable(path);
        place.medium.remove(place.path);
    }

    @Override
    public void rename(Path from, Path to) throws IOException {
        final Place place = writable(from), target = writable(to);
        if (place.medium != target.medium) throw new AccessDeniedException(from.toString());
        place.medium.rename(place.path, target.path);
    }

    /** An open file on a disc. It stops working when the disc is pulled out. */
    private record OnDisc(Place place, Medium.Open file) implements FileHandle {
        private void check() throws IOException {
            if (place.drive.medium.get() != place.medium) throw new IOException("The disc is gone");
        }

        @Override
        public int read(long offset, ByteBuffer buffer) throws IOException {
            check();
            return file.read(offset, buffer);
        }

        @Override
        public int write(long offset, ByteBuffer buffer) throws IOException {
            check();
            if (!place.drive.writable) throw new IOException();
            return file.write(offset, buffer);
        }

        @Override
        public List<DirectoryEntry> readdir() throws IOException {
            throw new IOException();
        }

        @Override
        public void close() {
            file.close();
        }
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
