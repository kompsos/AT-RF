package kompsos.atrf.client;

import kompsos.atrf.block.ComputerBlockEntity;
import kompsos.atrf.block.DeskBlock;
import kompsos.atrf.block.DeskBlockEntity;
import kompsos.atrf.block.LaptopBlock;
import kompsos.atrf.block.Monitor;
import kompsos.atrf.block.Piece;
import kompsos.atrf.block.Spot;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Where the picture of a monitor or laptop is in the world, which way it looks, and its size in blocks. */
record Glass(Vec3 middle, Vec3 way, double width, double height) {
    static Glass of(ComputerBlockEntity shown) {
        final BlockState state = shown.getBlockState();
        final Vec3 middle, front;
        final double width, height;
        if (shown instanceof DeskBlockEntity desk) {
            final Monitor monitor = desk.monitor();
            final double y = Piece.MONITOR.box(state, monitor).minY + monitor.top - monitor.high / 2;
            middle = Piece.fromMonitor(state, desk.turn(), new Vec3(8, y, monitor.glass));
            front = Piece.fromMonitor(state, desk.turn(), new Vec3(8, y, monitor.glass - 1));
            width = monitor.wide;
            height = monitor.high;
        } else {
            final double up = (LaptopRenderer.TOP + LaptopRenderer.BOTTOM) / 2;
            middle = LaptopBlock.onScreen(8, up, 0);
            front = LaptopBlock.onScreen(8, up, 1);
            width = LaptopRenderer.LEFT - LaptopRenderer.RIGHT;
            height = LaptopRenderer.TOP - LaptopRenderer.BOTTOM;
        }
        final Direction facing = state.getValue(DeskBlock.FACING);
        final Vec3 a = DeskBlock.toWorld(facing, middle.x, middle.y, middle.z), b = DeskBlock.toWorld(facing, front.x, front.y, front.z);
        final Vec3 corner = Vec3.atLowerCornerOf(shown.getBlockPos()), at = Spot.out(shown, a.add(corner));
        return new Glass(at, Spot.out(shown, b.add(corner)).subtract(at).normalize(), width / 16, height / 16);
    }
}
