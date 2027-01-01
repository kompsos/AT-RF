package kompsos.atrf.block;

import net.minecraft.world.phys.AABB;

import java.util.Locale;

/** The monitors for computers. Every one has its middle at {@link Piece#MIDDLE}, which it turns around. */
public enum Monitor {
    VIEWSCULK_14(new AABB(2, 0, 5.4, 14, 12, 15), 13, 10, 10, 7, 5.97, 3, 1.6, 5.2, 15, 0xC9C6B6, 0xDEDBCD, 0x9D9A8C, "DELLSLATE", 0x2F5FA8),
    /** An older one that knows only one color. */
    WYSESTONE_AMBER_12(new AABB(2.7, 0, 5.6, 13.3, 10.6, 14.8), 12.3, 9, 8.6, 6, 6.17, 3.9, 1.5, 5.4, 14.8, 0xD8D2BE, 0xEAE5D4, 0xA8A28E, "DELLSLATE", 0x2F5FA8),
    STONY_MULTISCAN_17(new AABB(1.2, 0, 4.8, 14.8, 12, 15.6), 13.9, 11.1, 11.8, 8.25, 5.37, 2.4, 1.5, 4.6, 15.6, 0xBFC0C2, 0xD6D7D9, 0x909296, "STONY", 0x2B3A57),
    /** As large as fits. It stands beside a computer and never on one. */
    NECRITE_MULTISYNC_21(new AABB(0, 0, 4.4, 16, 14.6, 16), 15, 13.6, 14, 9.8, 4.97, 1.6, 1.9, 4.2, 16, 0x4A4C54, 0x5E6069, 0x303239, "DELLSLATE", 0xD8DAE0),
    /** Without a tube, and very expensive. */
    VIEWSCULK_FLAT_15(new AABB(1.6, 0, 8.1, 14.4, 12, 12.3), 13.7, 11.3, 11.4, 7.98, 8.27, 2.6, 2.4, 7.9, 10.2, 0x3C3E45, 0x52545C, 0x25262B, "DELLSLATE", 0xC9CCD2);

    public final AABB box;
    /** The picture: its top left corner as somebody in front of it sees it, its size, and how far back it is. */
    public final float left, top, wide, high, glass;
    /** Its lamp. */
    public final float lampX, lampY, lampZ;
    /** Where the cable goes in, from the front. */
    final double plug;
    /** The colors of its case, and the name on it. */
    public final int body, bright, shade, ink;
    public final String badge;

    Monitor(AABB box, double left, double top, double wide, double high, double glass, double lampX, double lampY, double lampZ, double plug, int body, int bright, int shade, String badge, int ink) {
        this.box = box;
        this.left = (float) left;
        this.top = (float) top;
        this.wide = (float) wide;
        this.high = (float) high;
        this.glass = (float) glass;
        this.lampX = (float) lampX;
        this.lampY = (float) lampY;
        this.lampZ = (float) lampZ;
        this.plug = plug;
        this.body = body;
        this.bright = bright;
        this.shade = shade;
        this.badge = badge;
        this.ink = ink;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    static Monitor of(String id) {
        for (Monitor monitor : values()) if (monitor.id().equals(id)) return monitor;
        return VIEWSCULK_14;
    }

    public boolean amber() {
        return this == WYSESTONE_AMBER_12;
    }

    /** Whether it has no tube that has to warm up. */
    public boolean flat() {
        return this == VIEWSCULK_FLAT_15;
    }

    /** Whether it can stand on a computer in the same space. */
    public boolean stacks() {
        return box.maxY + Piece.RAISED <= 16;
    }
}
