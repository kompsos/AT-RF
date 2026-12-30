package kompsos.atrf.vm;

import java.util.ArrayDeque;

/** Keyboard buffer between the game thread and the machine. Like the real thing, it drops keys when full. */
final class ByteQueue {
    private static final int LIMIT = 8192;
    private final ArrayDeque<Byte> bytes = new ArrayDeque<>();

    synchronized void add(byte[] data) {
        for (byte b : data) if (bytes.size() < LIMIT) bytes.add(b);
    }

    synchronized boolean isEmpty() {
        return bytes.isEmpty();
    }

    synchronized byte take() {
        return bytes.remove();
    }

    synchronized void clear() {
        bytes.clear();
    }
}
