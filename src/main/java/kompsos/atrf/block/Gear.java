package kompsos.atrf.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.List;
import java.util.function.BiFunction;

/** Everything for radio that stands in a block of its own. Sizes are in model units, with the front to the north. */
public enum Gear {
    HOLLOWCRAFTERS_S38(new AABB(1, 0, 4, 15, 8, 13), false, List.of(new Socket(CableItem.Kind.ANTENNA, 3.5, 5), new Socket(CableItem.Kind.AUDIO, 9, 2), new Socket(CableItem.Kind.AUDIO, 12, 2)), RadioBlockEntity::new),
    KENWOODLAND_TS440(new AABB(1, 0, 3, 15, 6.5, 14), false, List.of(new Socket(CableItem.Kind.ANTENNA, 3.5, 4.5), new Socket(CableItem.Kind.AUDIO, 6, 2), new Socket(CableItem.Kind.AUDIO, 9, 2), new Socket(CableItem.Kind.AUDIO, 12, 2)), RadioBlockEntity::new),
    CACTUSCRAFT_WHIP(new AABB(6, 0, 6, 10, 16, 10), true, List.of(new Socket(CableItem.Kind.ANTENNA, 8, 1.5)), AntennaBlockEntity::new),
    CACTUSCRAFT_BEAM(new AABB(5, 0, 5, 11, 16, 11), true, List.of(new Socket(CableItem.Kind.ANTENNA, 8, 1.5)), AntennaBlockEntity::new),
    TELLYSTONE_33(new AABB(1, 0, 2, 15, 9, 14), false, List.of(new Socket(CableItem.Kind.AUDIO, 8, 2)), TeletypeBlockEntity::new),
    XEROCKS_TELECOPIER(new AABB(1.5, 0, 2, 14.5, 6, 14), false, List.of(new Socket(CableItem.Kind.AUDIO, 8, 2)), PhotoFaxBlockEntity::new),
    QUARTZTRONICS_TNC(new AABB(4, 0, 5, 12, 2.6, 12), false, List.of(new Socket(CableItem.Kind.SERIAL, 6, 1.4), new Socket(CableItem.Kind.AUDIO, 10, 1.4)), AdapterBlockEntity::new),
    NETHERELEC_SDR(new AABB(6, 0, 5, 10, 1.7, 12), false, List.of(new Socket(CableItem.Kind.USB, 7.1, 0.9), new Socket(CableItem.Kind.ANTENNA, 9, 0.9)), SdrBlockEntity::new),
    STONY_STUDIOCAM(new AABB(4, 0, 4, 12, 15.5, 12), false, List.of(new Socket(CableItem.Kind.VIDEO, 8, 1)), VideoCameraBlockEntity::new),
    HARRISITE_TRANSMITTER(new AABB(1, 0, 3, 15, 8, 14), false, List.of(new Socket(CableItem.Kind.ANTENNA, 3.5, 5), new Socket(CableItem.Kind.VIDEO, 8, 2), new Socket(CableItem.Kind.AUDIO, 12, 2)), TransmitterBlockEntity::new),
    STONY_TRINIBRICK(new AABB(1, 0, 2, 15, 12.5, 14), false, List.of(new Socket(CableItem.Kind.ANTENNA, 4, 3), new Socket(CableItem.Kind.VIDEO, 8, 3), new Socket(CableItem.Kind.VIDEO, 11, 3)), TelevisionBlockEntity::new),
    SHURESTONE_55(new AABB(5.5, 0, 5.5, 10.5, 11.5, 10.5), false, List.of(new Socket(CableItem.Kind.AUDIO, 8, 0.8)), MicrophoneBlockEntity::new),
    IOMEGALITH_SLAB(new AABB(4.5, 0, 3, 11.5, 1.8, 12), false, List.of(new Socket(CableItem.Kind.USB, 8, 0.9)), FloppyDriveBlockEntity::new);

    /** A socket in the back. */
    public record Socket(CableItem.Kind kind, double x, double y) {}

    public final AABB box;
    public final boolean antenna;
    public final List<Socket> sockets;
    final BiFunction<BlockPos, BlockState, GearBlockEntity> create;

    Gear(AABB box, boolean antenna, List<Socket> sockets, BiFunction<BlockPos, BlockState, GearBlockEntity> create) {
        this.box = box;
        this.antenna = antenna;
        this.sockets = sockets;
        this.create = create;
    }

    public String id() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    public GearBlockEntity newEntity(BlockPos pos, BlockState state) {
        return create.apply(pos, state);
    }

    boolean takes(CableItem.Kind kind) {
        return sockets.stream().anyMatch(socket -> socket.kind == kind);
    }
}
