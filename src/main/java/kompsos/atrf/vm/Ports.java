package kompsos.atrf.vm;

import java.util.concurrent.atomic.AtomicIntegerArray;

/** The four serial ports on the back of a computer. Shared between the machine and the game thread. */
public final class Ports {
    /** Whether these are plugged in. */
    public volatile boolean keyboard, mouse;
    /** What the battery of a laptop is doing, in words. */
    public volatile String battery = "none";

    /** The network cable and the phone cable. */
    public final Nic network = new Nic();
    public final Modem modem = new Modem();
    /** The radio card, or the adapter box on a serial port. */
    public final RadioCard radio = new RadioCard();
    /** The TV card, or the USB receiver. */
    public final TvCard tv = new TvCard();
    public final Printer printer = new Printer();
    public volatile boolean networkCable;
    /** What is in the drives, or null while they are empty, and what each drive is called, or "none" when there isn't one. */
    public volatile Medium cd, usb, floppy;
    public volatile String usbName = "none", floppyName = "none";

    public static final int COUNT = 4;

    private final AtomicIntegerArray in = new AtomicIntegerArray(COUNT);
    private final AtomicIntegerArray out = new AtomicIntegerArray(COUNT);
    private final String[] devices = new String[COUNT];

    /** Signal the connected block gives off, 0 to 15. */
    public int in(int port) {
        return in.get(port);
    }

    public void setIn(int port, int signal) {
        in.set(port, signal);
    }

    /** Signal the computer sends to the connected block, 0 to 15. */
    public int out(int port) {
        return out.get(port);
    }

    public void setOut(int port, int signal) {
        out.set(port, Math.clamp(signal, 0, 15));
    }

    public void clearOutputs() {
        for (int i = 0; i < COUNT; i++) out.set(i, 0);
    }

    /** Name of the block on the other end of the cable, or null when nothing is plugged in. */
    public synchronized String device(int port) {
        return devices[port];
    }

    public synchronized void setDevice(int port, String name) {
        devices[port] = name;
    }
}
