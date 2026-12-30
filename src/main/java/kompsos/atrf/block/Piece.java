package kompsos.atrf.block;

import kompsos.atrf.AtRf;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;
import java.util.function.Supplier;

/** The separate things that can stand in one block space. Boxes are in sixteenths, with the front to the north. */
public enum Piece {
    CASE(new AABB(1, 0, 5, 15, 4, 16), () -> AtRf.COMPUTER_ITEM.get()),
    MONITOR(new AABB(2, 0, 5.4, 14, 12, 15), () -> AtRf.MONITOR_ITEM.get()),
    KEYBOARD(new AABB(4.5, 0, 0.2, 15, 1.4, 4), () -> AtRf.KEYBOARD_ITEM.get()),
    MOUSE(new AABB(1.2, 0, 1, 3.2, 1.1, 3.8), () -> AtRf.MOUSE_ITEM.get());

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

    public AABB box(BlockState desk) {
        return this == MONITOR && CASE.in(desk) ? box.move(0, RAISED, 0) : box;
    }

    /** The piece at a point in model units, or null. */
    public static Piece at(BlockState desk, Vec3 point) {
        for (Piece piece : values()) if (piece.in(desk) && piece.box(desk).inflate(0.1).contains(point)) return piece;
        return null;
    }
}
