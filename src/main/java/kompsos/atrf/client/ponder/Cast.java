package kompsos.atrf.client.ponder;

import kompsos.atrf.block.Chassis;
import kompsos.atrf.block.Gear;
import kompsos.atrf.block.LaptopKind;
import kompsos.atrf.vm.Part;

import java.util.EnumSet;
import java.util.Set;

/** What plays a role in the scenes. This is the only place there that names a brand, and the texts name none. */
final class Cast {
    static final Gear RADIO = Gear.KENWOODLAND_TS440, WHIP = Gear.CACTUSCRAFT_WHIP, BEAM = Gear.CACTUSCRAFT_BEAM, TELESCOPE = Gear.REDSTONE_SHACK_TELESCOPE,
            TELETYPE = Gear.TELLYSTONE_33, FAX = Gear.XEROCKS_TELECOPIER, MICROPHONE = Gear.SHURESTONE_55, CAMERA = Gear.STONY_STUDIOCAM,
            TRANSMITTER = Gear.HARRISITE_TRANSMITTER, TELEVISION = Gear.STONY_TRINIBRICK, PRINTER = Gear.EPSTONE_LX300, FLOPPY_DRIVE = Gear.IOMEGALITH_SLAB;

    static final Set<Gear> RADIOS = EnumSet.of(RADIO, Gear.HOLLOWCRAFTERS_S38, Gear.MIDLANTERN_CB, Gear.ICOAL_MOBILE, Gear.REDSTONE_SHACK_SCANNER);

    /** The case that new computers of the block come in. */
    static final Chassis READY_MADE = Chassis.DELLSLATE_433D;

    /** An empty case that lies flat, and what goes in it. */
    static final Chassis EMPTY_CASE = Chassis.CHESTEC_CRATE;
    static final Part BOARD = Part.GIGABLOCK_GA486, POWER = Part.REDSONIC_150W, PROCESSOR = Part.INBLOCK_I486DX2_66, MEMORY = Part.KINGSTONE_32,
            DISK = Part.SEAGRAVEL_ROCK_40, GRAPHICS = Part.OCS_BASALT_VGA;

    static final Part INSTALL_DISC = Part.MINESTONE_DISC, NETWORK_CARD = Part.COBBLE_ETHERSTONE, MODEM = Part.COBBLE_DIALSTONE,
            CD = Part.VERBATLITH_CDRW, USB_DRIVE = Part.SANDSTONE_STICK, FLOPPY = Part.MAXSHELL_FLOPPY;

    static final LaptopKind LAPTOP = LaptopKind.TOSHIBAMBOO_425;
    static final Part LAPTOP_MEMORY = Part.KINGSTONE_SLIM_16;

    private Cast() {}
}
