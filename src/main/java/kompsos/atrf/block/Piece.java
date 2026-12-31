package kompsos.atrf.block;

import kompsos.atrf.AtRf;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/** The separate things that can stand in one block space. Boxes are in sixteenths, with the front to the north. */
public enum Piece {
    CASE(new AABB(1, 0, 4, 15, 4, 15), () -> AtRf.COMPUTER_ITEM.get()),
    MONITOR(Monitor.VIEWSCULK_14.box, () -> AtRf.MONITOR_ITEM.get()),
    KEYBOARD(new AABB(4.5, 0, 0.2, 15, 1.4, 4), () -> AtRf.KEYBOARD_ITEM.get()),
    MOUSE(new AABB(1.2, 0, 1, 3.2, 1.1, 3.8), () -> AtRf.MOUSE_ITEM.get());

    /** The two can share a space. A monitor only fits on a case that lies flat, and only when it isn't too large. */
    static boolean together(Piece piece, Chassis chassis, BlockState desk, Monitor monitor) {
        if ((piece == MONITOR && CASE.in(desk) || piece == CASE && MONITOR.in(desk)) && !monitor.stacks()) return false;
        return piece != MONITOR && piece != CASE || !(piece == MONITOR ? CASE.in(desk) && !desk.getValue(DeskBlock.CHASSIS).flat() : MONITOR.in(desk) && !chassis.flat());
    }

    /** A monitor stands on top of a computer that shares its space. */
    public static final double RAISED = 4;

    public final BooleanProperty property = BooleanProperty.create(name().toLowerCase(Locale.ROOT));
    private final AABB box;
    private final Supplier<Item> item;

    Piece(AABB box, Supplier<Item> item) {
        this.box = box;
        this.item = item;
    }

    public Item item() {
        return item.get();
    }

    public boolean in(BlockState desk) {
        return desk.getValue(property);
    }

    /** @param monitor which one it is. Only means something for a {@link #MONITOR} */
    public AABB box(BlockState desk, Monitor monitor) {
        if (this == CASE) return desk.getValue(DeskBlock.CHASSIS).box;
        if (this != MONITOR) return box;
        return CASE.in(desk) ? monitor.box.move(0, RAISED, 0) : monitor.box;
    }

    /** The piece at a point in model units, or null. */
    public static Piece at(DeskBlockEntity desk, Vec3 point) {
        final BlockState state = desk.getBlockState();
        final Vec3 turned = toMonitor(state, desk.turn(), point);
        for (Piece piece : values()) if (piece.in(state) && piece.box(state, desk.monitor()).inflate(0.1).contains(piece == MONITOR ? turned : point)) return piece;
        // The outline of a turned monitor has small steps in it, so its corners reach a little further.
        return MONITOR.in(state) && MONITOR.box(state, desk.monitor()).inflate(0.8, 0.1, 0.8).contains(turned) ? MONITOR : null;
    }

    // ---------------------------------------------------------------- turned monitors

    /** Middle of the monitor from front to back, before it is turned. */
    public static final double MIDDLE = 10.2;

    /** The point a turned monitor turns around. It stays clear of a keyboard, and otherwise stands in the middle. */
    public static double pivot(BlockState desk, int turn) {
        return turn == 0 || !CASE.in(desk) && (KEYBOARD.in(desk) || MOUSE.in(desk)) ? MIDDLE : 8;
    }

    /** From model units of the block to those of the monitor in it. */
    public static Vec3 toMonitor(BlockState desk, int turn, Vec3 p) {
        final double a = Math.toRadians(turn * 22.5), x = p.x - 8, z = p.z - pivot(desk, turn);
        return new Vec3(8 + x * Math.cos(a) + z * Math.sin(a), p.y, MIDDLE - x * Math.sin(a) + z * Math.cos(a));
    }

    /** The other way around. */
    public static Vec3 fromMonitor(BlockState desk, int turn, Vec3 p) {
        final double a = Math.toRadians(turn * 22.5), x = p.x - 8, z = p.z - MIDDLE;
        return new Vec3(8 + x * Math.cos(a) - z * Math.sin(a), p.y, pivot(desk, turn) + x * Math.sin(a) + z * Math.cos(a));
    }

    /** Upright boxes that together follow the outline of a turned monitor. */
    static List<AABB> monitorBoxes(BlockState desk, Monitor monitor, int turn) {
        final AABB box = MONITOR.box(desk, monitor);
        if (turn % 4 == 0) return List.of(new AABB(fromMonitor(desk, turn, box.getMinPosition()), fromMonitor(desk, turn, box.getMaxPosition())));
        final double a = Math.toRadians(turn * 22.5), cos = Math.cos(a), sin = Math.sin(a), w = box.getXsize() / 2, d = box.getZsize() / 2, z = pivot(desk, turn);
        final double reach = w * Math.abs(cos) + d * Math.abs(sin);
        final int count = 12;
        final List<AABB> boxes = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            final double x0 = -reach + 2 * reach * i / count, x1 = x0 + 2 * reach / count, x = (x0 + x1) / 2;
            // Where the line at x crosses the four sides.
            final double s0 = (-w - x * cos) / sin, s1 = (w - x * cos) / sin, t0 = (-d + x * sin) / cos, t1 = (d + x * sin) / cos;
            final double from = Math.max(Math.min(s0, s1), Math.min(t0, t1)), to = Math.min(Math.max(s0, s1), Math.max(t0, t1));
            if (to > from) boxes.add(new AABB(8 + x0, box.minY, z + from, 8 + x1, box.maxY, z + to));
        }
        return boxes;
    }
}
