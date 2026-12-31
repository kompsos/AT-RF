package kompsos.atrf.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.List;
import java.util.function.BiFunction;

/** Everything for radio that stands in a block of its own. Sizes are in model units, with the front to the north. */
public enum Gear {
    HOLLOWCRAFTERS_S38(new AABB(1, 0, 4, 15, 8, 13), List.of(new Socket(CableItem.Kind.ANTENNA, 3.5, 5), new Socket(CableItem.Kind.AUDIO, 9, 2), new Socket(CableItem.Kind.AUDIO, 12, 2)), RadioBlockEntity::new),
    KENWOODLAND_TS440(new AABB(1, 0, 3, 15, 6.5, 14), List.of(new Socket(CableItem.Kind.ANTENNA, 3.5, 4.5), new Socket(CableItem.Kind.AUDIO, 6, 2), new Socket(CableItem.Kind.AUDIO, 9, 2), new Socket(CableItem.Kind.AUDIO, 12, 2)), RadioBlockEntity::new),
    MIDLANTERN_CB(new AABB(3, 0, 4, 13, 4, 12), Rig.SMALL, RadioBlockEntity::new),
    ICOAL_MOBILE(new AABB(3, 0, 4, 13, 4, 12), Rig.SMALL, RadioBlockEntity::new),
    REDSTONE_SHACK_SCANNER(new AABB(3, 0, 4, 13, 4, 12), Rig.SMALL, RadioBlockEntity::new),
    AMETHYTRON_AMPLIFIER(new AABB(1, 0, 3, 15, 7, 14), List.of(new Socket(CableItem.Kind.ANTENNA, 4, 4), new Socket(CableItem.Kind.ANTENNA, 12, 4)), FeedBlockEntity::new),
    AMETHYTRON_TUNER(new AABB(3, 0, 4, 13, 4, 12), List.of(new Socket(CableItem.Kind.ANTENNA, 5, 2), new Socket(CableItem.Kind.ANTENNA, 11, 2)), FeedBlockEntity::new),
    AMETHYTRON_SWITCH(new AABB(4, 0, 6, 12, 3, 11), List.of(new Socket(CableItem.Kind.ANTENNA, 5.2, 1.5), new Socket(CableItem.Kind.ANTENNA, 7.1, 1.5), new Socket(CableItem.Kind.ANTENNA, 8.9, 1.5), new Socket(CableItem.Kind.ANTENNA, 10.8, 1.5)), FeedBlockEntity::new),
    VIBROBLOCK_PADDLE(new AABB(5.5, 0, 4.5, 10.5, 3.2, 11), List.of(new Socket(CableItem.Kind.AUDIO, 8, 0.8)), PaddleBlockEntity::new),
    REDSTONE_SHACK_SPEAKER(new AABB(4.5, 0, 5, 11.5, 11, 11), List.of(new Socket(CableItem.Kind.AUDIO, 8, 2)), SpeakerBlockEntity::new),
    CACTUSCRAFT_WHIP(new AABB(6, 0, 6, 10, 16, 10), Aerial.WHIP),
    CACTUSCRAFT_BEAM(new AABB(6, 0, 6, 10, 16, 10), Aerial.BEAM),
    CACTUSCRAFT_DIPOLE(new AABB(6, 0, 6, 10, 16, 10), Aerial.DIPOLE),
    CACTUSCRAFT_FOLDED_DIPOLE(new AABB(6, 0, 6, 10, 16, 10), Aerial.FOLDED_DIPOLE),
    CACTUSCRAFT_INVERTED_V(new AABB(6, 0, 6, 10, 16, 10), Aerial.INVERTED_V),
    CACTUSCRAFT_LOOP(new AABB(6, 0, 6, 10, 16, 10), Aerial.LOOP),
    CACTUSCRAFT_GROUND_PLANE(new AABB(6, 0, 6, 10, 16, 10), Aerial.GROUND_PLANE),
    CACTUSCRAFT_J_POLE(new AABB(6, 0, 6, 10, 16, 10), Aerial.J_POLE),
    CACTUSCRAFT_DISCONE(new AABB(6, 0, 6, 10, 16, 10), Aerial.DISCONE),
    CACTUSCRAFT_TURNSTILE(new AABB(6, 0, 6, 10, 16, 10), Aerial.TURNSTILE),
    SKYHOPPER_LOG_PERIODIC(new AABB(6, 0, 6, 10, 16, 10), Aerial.LOG_PERIODIC),
    SKYHOPPER_QUAD(new AABB(6, 0, 6, 10, 16, 10), Aerial.QUAD),
    SKYHOPPER_HELIX(new AABB(6, 0, 6, 10, 16, 10), Aerial.HELIX),
    SKYHOPPER_DISH(new AABB(6, 0, 6, 10, 16, 10), Aerial.DISH),
    REDSTONE_SHACK_TELESCOPE(new AABB(6, 0, 6, 10, 16, 10), Aerial.TELESCOPE),
    REDSTONE_SHACK_RABBIT_EARS(new AABB(4, 0, 5, 12, 6, 10), Aerial.RABBIT_EARS),
    TELLYSTONE_33(new AABB(1, 0, 2, 15, 9, 14), List.of(new Socket(CableItem.Kind.AUDIO, 8, 2)), TeletypeBlockEntity::new),
    XEROCKS_TELECOPIER(new AABB(1.5, 0, 2, 14.5, 6, 14), List.of(new Socket(CableItem.Kind.AUDIO, 8, 2)), PhotoFaxBlockEntity::new),
    QUARTZTRONICS_TNC(new AABB(4, 0, 5, 12, 2.6, 12), List.of(new Socket(CableItem.Kind.SERIAL, 6, 1.4), new Socket(CableItem.Kind.AUDIO, 10, 1.4)), AdapterBlockEntity::new),
    NETHERELEC_SDR(new AABB(6, 0, 5, 10, 1.7, 12), List.of(new Socket(CableItem.Kind.USB, 7.1, 0.9), new Socket(CableItem.Kind.ANTENNA, 9, 0.9)), SdrBlockEntity::new),
    STONY_STUDIOCAM(new AABB(4, 0, 4, 12, 15.5, 12), List.of(new Socket(CableItem.Kind.VIDEO, 8, 1)), VideoCameraBlockEntity::new),
    HARRISITE_TRANSMITTER(new AABB(1, 0, 3, 15, 8, 14), List.of(new Socket(CableItem.Kind.ANTENNA, 3.5, 5), new Socket(CableItem.Kind.VIDEO, 8, 2), new Socket(CableItem.Kind.AUDIO, 12, 2)), TransmitterBlockEntity::new),
    STONY_TRINIBRICK(new AABB(1, 0, 2, 15, 12.5, 14), List.of(new Socket(CableItem.Kind.ANTENNA, 4, 3), new Socket(CableItem.Kind.VIDEO, 8, 3), new Socket(CableItem.Kind.VIDEO, 11, 3)), TelevisionBlockEntity::new),
    SHURESTONE_55(new AABB(5.5, 0, 5.5, 10.5, 11.5, 10.5), List.of(new Socket(CableItem.Kind.AUDIO, 8, 0.8)), MicrophoneBlockEntity::new),
    IOMEGALITH_SLAB(new AABB(4.5, 0, 3, 11.5, 1.8, 12), List.of(new Socket(CableItem.Kind.USB, 8, 0.9)), FloppyDriveBlockEntity::new),
    PICKAXE_8591(new AABB(1, 0, 2, 15, 9, 14), List.of(new Socket(CableItem.Kind.ANTENNA, 4, 3)), AnalyzerBlockEntity::new),
    EPSTONE_LX300(new AABB(1, 0, 3, 15, 7, 13), List.of(new Socket(CableItem.Kind.SERIAL, 5, 2)), PrinterBlockEntity::new),
    STONY_FM98(new AABB(1, 0, 3, 15, 6, 14), List.of(new Socket(CableItem.Kind.ANTENNA, 3.5, 3.4), new Socket(CableItem.Kind.AUDIO, 12, 2)), BroadcasterBlockEntity::new),
    STONY_BOOMBOX(new AABB(1, 0, 5, 15, 10, 10.5), List.of(), BoomboxBlockEntity::new),
    STONY_VEGAROCK(new AABB(0.2, 0, 1.5, 15.8, 14.6, 14.5), List.of(new Socket(CableItem.Kind.ANTENNA, 4, 3), new Socket(CableItem.Kind.VIDEO, 8, 3), new Socket(CableItem.Kind.VIDEO, 11, 3)), TelevisionBlockEntity::new),
    DAEWOOD_COMBO(new AABB(1, 0, 2, 15, 14, 14), List.of(new Socket(CableItem.Kind.ANTENNA, 4, 3), new Socket(CableItem.Kind.VIDEO, 8, 3), new Socket(CableItem.Kind.VIDEO, 11, 3)), TelevisionBlockEntity::new),
    MEMOROCK_PORTAVISION(new AABB(3.5, 0, 5, 12.5, 7.5, 11), List.of(new Socket(CableItem.Kind.ANTENNA, 6, 2)), TelevisionBlockEntity::new),
    MULESTANG_DELUXE(new AABB(2, 0, 5, 14, 7.6, 11.5), List.of(new Socket(CableItem.Kind.ANTENNA, 5, 2)), TelevisionBlockEntity::new);

    /** A socket in the back. */
    public record Socket(CableItem.Kind kind, double x, double y) {}

    public final AABB box;
    public final boolean antenna;
    /** What kind of antenna it is, or null for everything else. */
    public final Aerial aerial;
    /** The same as the box for one that hangs on a wall, which only antennas do. */
    public final AABB wallBox;
    public final List<Socket> sockets;
    final BiFunction<BlockPos, BlockState, GearBlockEntity> create;

    Gear(AABB box, List<Socket> sockets, BiFunction<BlockPos, BlockState, GearBlockEntity> create) {
        this(box, null, sockets, create);
    }

    Gear(AABB box, Aerial aerial) {
        this(box, aerial, List.of(new Socket(CableItem.Kind.ANTENNA, 8, 1.5)), AntennaBlockEntity::new);
    }

    Gear(AABB box, Aerial aerial, List<Socket> sockets, BiFunction<BlockPos, BlockState, GearBlockEntity> create) {
        this.box = box;
        this.aerial = aerial;
        antenna = aerial != null;
        wallBox = antenna ? new AABB(6.15, 3, Math.clamp(aerial.wallZ - 2, 0, 12), 9.85, 16, 16) : box;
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
