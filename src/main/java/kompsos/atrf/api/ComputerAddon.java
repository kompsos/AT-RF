package kompsos.atrf.api;

import kompsos.atrf.vm.HostFiles;
import kompsos.atrf.vm.MachineSpec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * For other mods: adds files to the folder /mnt/atrf of every computer. Programs that are put into its folder "programs" work
 * as commands, because Minestone looks there too. Add one to {@link #ALL} while the game loads.
 */
public interface ComputerAddon {
    List<ComputerAddon> ALL = new CopyOnWriteArrayList<>();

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

    /** A computer in the world. Only for the game thread. */
    interface Computer {
        ServerLevel level();

        BlockPos pos();

        boolean on();

        MachineSpec spec();

        /** Where the block is that the serial port at the end of a cable sits on, or null. Ports count from 0. */
        BlockPos device(int port);

        int ports();
    }
}
