package kompsos.atrf.vm;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The connection of one computer to a network, or to a phone line. The game decides who is on the same wire
 * with {@link #join}. What one computer sends arrives at all others on the wire, and their own Linux picks out what is for them.
 */
public class Nic {
    /** Frames that wait for a computer that is too slow. More than this are lost, as on a real network. */
    private static final int WAITING = 256;

    /** The address of this computer on this wire, such as 10.0.3.7. */
    public volatile String address = "";
    /** What the computer is called. */
    volatile String name = "";
    /** Whether the card is fitted and the computer is on. */
    volatile boolean on;
    /** How much goes through in one tick. */
    volatile int bytesPerTick;

    private volatile List<Nic> others = List.of();
    private final Queue<byte[]> in = new ConcurrentLinkedQueue<>(), out = new ConcurrentLinkedQueue<>();
    private final AtomicInteger waiting = new AtomicInteger(), leaving = new AtomicInteger();
    private volatile long traffic;
    private int credit;

    /** Everyone on the same wire, without this one. */
    public final void join(List<Nic> others) {
        this.others = List.copyOf(others);
    }

    public final boolean on() {
        return on;
    }

    /** Goes up with everything that is sent or received. Drives the lights. */
    public final long traffic() {
        return traffic;
    }

    /** The computers on this wire that are on. */
    public final int neighbors() {
        int count = 0;
        for (Nic nic : others) if (nic.on) count++;
        return count;
    }

    final void start(int bytesPerTick) {
        this.bytesPerTick = bytesPerTick;
        clear();
        on = true;
    }

    final void stop() {
        on = false;
        name = "";
        clear();
    }

    private void clear() {
        in.clear();
        out.clear();
        waiting.set(0);
        leaving.set(0);
        credit = 0;
    }

    final void send(byte[] frame) {
        if (leaving.get() >= WAITING) return;
        leaving.incrementAndGet();
        out.add(frame);
    }

    /** Once per tick: puts as much on the wire as goes through in that time. */
    final void tick() {
        for (byte[] frame : due()) for (Nic nic : others) if (nic.on) nic.arrive(frame);
    }

    /** What goes through in one tick. */
    final List<byte[]> due() {
        final List<byte[]> due = new ArrayList<>();
        credit = Math.min(credit + bytesPerTick, Math.max(bytesPerTick, 2000));
        for (byte[] frame; (frame = out.peek()) != null && frame.length <= credit; ) {
            out.remove();
            leaving.decrementAndGet();
            credit -= frame.length;
            due.add(frame);
            traffic++;
        }
        return due;
    }

    /** Whether anything waits to be sent. */
    final boolean full() {
        return leaving.get() > 0;
    }

    final void arrive(byte[] frame) {
        if (waiting.get() >= WAITING) return;
        waiting.incrementAndGet();
        in.add(frame);
        traffic++;
    }

    final byte[] receive() {
        final byte[] frame = in.poll();
        if (frame != null) waiting.decrementAndGet();
        return frame;
    }

    /**
     * The computers on these wires, in the form of /etc/hosts. When several have the same name,
     * the first keeps it and the others get a number. Everyone on the wire sees the same names.
     */
    static String hosts(List<Nic> mine) {
        final StringBuilder text = new StringBuilder("127.0.0.1\tlocalhost\n");
        for (Nic own : mine) {
            if (!own.on || own != mine.getFirst() && own.neighbors() == 0) continue;
            final List<Nic> all = new ArrayList<>(own.others);
            all.add(own);
            all.sort(Comparator.comparing(nic -> nic.address));
            final Map<String, Integer> used = new HashMap<>();
            for (Nic nic : all) {
                if (!nic.on || nic.name.isEmpty()) continue;
                final int number = used.merge(nic.name, 1, Integer::sum);
                text.append(nic.address).append('\t').append(nic.name);
                if (number > 1) text.append('-').append(number);
                text.append('\n');
            }
        }
        return text.toString().stripTrailing();
    }
}
