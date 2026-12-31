package kompsos.atrf.api;

import kompsos.atrf.block.Spot;
import kompsos.atrf.block.SerialPortBlock;
import kompsos.atrf.block.SerialPortBlockEntity;
import kompsos.atrf.block.SharedBlockEntity;
import kompsos.atrf.vm.HostFiles;
import kompsos.atrf.vm.MachineSpec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * For other mods: adds files to the folder /mnt/atrf of every computer. Programs that are put into its folder "programs" work
 * as commands, because Minestone looks there too. Add one to {@link #ALL} while the game loads.
 */
public interface ComputerAddon {
    List<ComputerAddon> ALL = new CopyOnWriteArrayList<>();

    /** Whether a serial port with a cable to a computer sits on a block. Also works on the client. */
    static boolean plugged(Level level, BlockPos device) {
        for (Direction side : Direction.values()) {
            final BlockPos at = device.relative(side);
            if (!level.isLoaded(at)) continue;
            if (level.getBlockEntity(at) instanceof SharedBlockEntity shared) {
                for (SharedBlockEntity.Piece piece : shared.pieces()) if (plugged(piece.entity, device)) return true;
            } else if (plugged(level.getBlockEntity(at), device)) return true;
        }
        return false;
    }

    private static boolean plugged(BlockEntity entity, BlockPos device) {
        return entity instanceof SerialPortBlockEntity port && SerialPortBlock.support(port.getBlockPos(), port.getBlockState()).equals(Spot.block(device)) && port.computer() != null;
    }

    /** Called once for each computer, on the game thread. */
    Device create(Computer computer);

    /** What the add-on does for one computer. */
    interface Device {
        /**
         * Adds the files. The computer reads and writes them on a thread of its own, so they must only touch what
         * {@link #tick} prepared for them, never the world.
         */
        void files(HostFiles files);

        /** Once per tick on the game thread, also while the computer is off. */
        default void tick() {}
    }

    /** A computer in the world, or a laptop that someone carries. Only for the game thread. */
    interface Computer {
        ServerLevel level();

        BlockPos pos();

        boolean on();

        MachineSpec spec();

        /** Where the block is that the serial port at the end of a cable sits on, or null. Ports count from 0. */
        BlockPos device(int port);

        int ports();

        /** What is in the USB socket, or an empty stack. See {@link UsbDevice}. */
        default ItemStack usb() {
            return ItemStack.EMPTY;
        }
    }
}
