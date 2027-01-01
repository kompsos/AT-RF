package kompsos.atrf.client.ponder;

import kompsos.atrf.AtRf;
import kompsos.atrf.block.ComputerBlockEntity;
import kompsos.atrf.block.Gear;
import kompsos.atrf.vm.Part;
import net.createmod.ponder.api.level.PonderLevel;
import net.createmod.ponder.api.registration.PonderPlugin;
import net.createmod.ponder.api.registration.PonderSceneRegistrationHelper;
import net.createmod.ponder.api.registration.PonderTagRegistrationHelper;
import net.createmod.ponder.api.scene.PonderStoryBoard;
import net.createmod.ponder.foundation.PonderIndex;
import net.createmod.ponder.foundation.ui.AbstractPonderScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ItemLike;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredHolder;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Stream;

/** Animated explanations of what matters most. Players see them when they hold the Ponder key over an item. */
public final class AtRfPonder implements PonderPlugin {
    private static final ResourceLocation COMPUTERS = AtRf.id("computers"), CONNECTIONS = AtRf.id("connections"), RADIO = AtRf.id("radio"), TELEVISION = AtRf.id("television");

    /** Computers in scenes whose screens have a picture. Scenes forget their blocks without a word, so the pictures are thrown away here. */
    private static final Set<ComputerBlockEntity> PAINTED = Collections.newSetFromMap(new IdentityHashMap<>());

    public static void register() {
        PonderIndex.addPlugin(new AtRfPonder());
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> {
            if (!PAINTED.isEmpty() && !(Minecraft.getInstance().screen instanceof AbstractPonderScreen)) forget(computer -> true);
        });
    }

    static void painted(ComputerBlockEntity computer) {
        PAINTED.add(computer);
    }

    private static void forget(Predicate<ComputerBlockEntity> which) {
        PAINTED.removeIf(computer -> {
            if (!which.test(computer)) return false;
            computer.setRemoved();
            return true;
        });
    }

    @Override
    public void onPonderLevelRestore(PonderLevel level) {
        forget(computer -> computer.getLevel() == level);
    }

    @Override
    public String getModId() {
        return AtRf.ID;
    }

    // ---------------------------------------------------------------- what belongs to what

    private static Stream<ResourceLocation> gear(Predicate<Gear> which) {
        return Arrays.stream(Gear.values()).filter(which).map(gear -> AtRf.GEAR_ITEMS.get(gear).getId());
    }

    private static Stream<ResourceLocation> parts(Predicate<Part> which) {
        return AtRf.PARTS.entrySet().stream().filter(entry -> which.test(entry.getKey())).map(entry -> entry.getValue().getId());
    }

    private static Stream<ResourceLocation> ids(DeferredHolder<?, ?>... items) {
        return Arrays.stream(items).map(DeferredHolder::getId);
    }

    private static Stream<ResourceLocation> ids(Collection<? extends DeferredHolder<?, ?>> items) {
        return items.stream().map(DeferredHolder::getId);
    }

    @Override
    public void registerScenes(PonderSceneRegistrationHelper<ResourceLocation> helper) {
        final var cases = AtRf.CASES.values();
        add(helper, Stream.concat(ids(cases), Stream.concat(ids(AtRf.MONITORS.values()), ids(AtRf.KEYBOARD_ITEM, AtRf.MOUSE_ITEM, AtRf.DISPLAY_CABLE, AtRf.PERIPHERAL_CABLE))), ComputerScenes::setup, COMPUTERS);
        final Stream<ResourceLocation> inside = parts(part -> part.fit != Part.Fit.LAPTOP && switch (part.kind) {
            case CPU, RAM, DISK, CARD, POWER, BOARD -> true;
            default -> false;
        });
        final List<ResourceLocation> work = Stream.of(ids(cases), ids(AtRf.SCREWDRIVER), inside).flatMap(s -> s).toList();
        add(helper, work.stream(), ComputerScenes::inside, COMPUTERS);
        add(helper, Stream.concat(work.stream(), parts(part -> part == Cast.INSTALL_DISC)), ComputerScenes::build, COMPUTERS);

        final Stream<ResourceLocation> laptopParts = parts(part -> part.fit == Part.Fit.LAPTOP);
        add(helper, ids(AtRf.LAPTOP_ITEMS.values()), LaptopScenes::use, COMPUTERS);
        add(helper, Stream.of(ids(AtRf.LAPTOP_ITEMS.values()), laptopParts, ids(AtRf.SCREWDRIVER)).flatMap(s -> s), LaptopScenes::inside, COMPUTERS);

        add(helper, ids(AtRf.SERIAL_PORT_ITEM, AtRf.SERIAL_CABLE), ConnectionScenes::redstone, CONNECTIONS);
        add(helper, Stream.concat(ids(AtRf.HUB_ITEM, AtRf.NETWORK_CABLE), parts(part -> part.role == Part.Role.NETWORK)), ConnectionScenes::network, CONNECTIONS);
        add(helper, Stream.concat(ids(AtRf.JACK_ITEM, AtRf.PHONE_CABLE), parts(part -> part.role == Part.Role.MODEM)), ConnectionScenes::phone, CONNECTIONS);
        add(helper, Stream.concat(parts(part -> part.room() > 0), gear(gear -> gear == Cast.FLOPPY_DRIVE)), ConnectionScenes::files, CONNECTIONS);
        add(helper, Stream.concat(gear(gear -> gear == Cast.PRINTER), ids(AtRf.PAGE_ITEM)), ConnectionScenes::printer, CONNECTIONS);

        add(helper, Stream.of(gear(Cast.RADIOS::contains), gear(gear -> gear.antenna), ids(AtRf.ANTENNA_CABLE)).flatMap(s -> s), RadioScenes::station, RADIO);
        add(helper, gear(gear -> gear.antenna), RadioScenes::antennas, RADIO);
        add(helper, Stream.of(gear(gear -> gear == Cast.TELETYPE || gear == Cast.FAX || gear == Cast.RADIO), ids(AtRf.AUDIO_CABLE, AtRf.CAMERA, AtRf.PHOTO_ITEM)).flatMap(s -> s), RadioScenes::messages, RADIO);
        add(helper, gear(gear -> gear == Cast.MICROPHONE), RadioScenes::microphone, RADIO);
        add(helper, gear(gear -> gear == Cast.BROADCASTER || gear == Cast.BOOMBOX), RadioScenes::broadcast, RADIO);
        add(helper, gear(gear -> gear == Cast.AMPLIFIER), StationScenes::amplifier, RADIO);
        add(helper, gear(gear -> gear == Cast.TUNER), StationScenes::tuner, RADIO);
        add(helper, gear(gear -> gear == Cast.SWITCH), StationScenes::antennaSwitch, RADIO);
        add(helper, gear(gear -> gear == Cast.PADDLE), StationScenes::paddle, RADIO);
        add(helper, gear(gear -> gear == Cast.SPEAKER), StationScenes::speaker, RADIO);
        add(helper, Stream.concat(gear(gear -> gear == Cast.USB_RECEIVER), ids(AtRf.USB_CABLE)), StationScenes::receiver, RADIO);
        add(helper, Stream.concat(gear(gear -> gear == Cast.PACKET_MODEM), parts(part -> part.role == Part.Role.RADIO)), StationScenes::modem, RADIO);
        add(helper, gear(gear -> gear == Cast.ANALYZER), StationScenes::analyzer, RADIO);
        add(helper, Stream.concat(gear(gear -> Cast.TELEVISIONS.contains(gear) || gear == Cast.TRANSMITTER || gear == Cast.CAMERA), ids(AtRf.VIDEO_CABLE, AtRf.CAMCORDER)), RadioScenes::television, TELEVISION);
        add(helper, Stream.concat(gear(gear -> gear == Cast.RECORDER), ids(AtRf.TAPE_ITEM)), RadioScenes::recorder, TELEVISION);

        // Every cable is laid the same way.
        add(helper, ids(AtRf.DISPLAY_CABLE, AtRf.PERIPHERAL_CABLE, AtRf.SERIAL_CABLE, AtRf.NETWORK_CABLE, AtRf.PHONE_CABLE, AtRf.ANTENNA_CABLE, AtRf.AUDIO_CABLE, AtRf.USB_CABLE, AtRf.VIDEO_CABLE), ConnectionScenes::cables, CONNECTIONS);
    }

    private static void add(PonderSceneRegistrationHelper<ResourceLocation> helper, Stream<ResourceLocation> items, PonderStoryBoard board, ResourceLocation tag) {
        helper.forComponents(items.toList()).addStoryBoard(Stage.FLOOR, board, tag);
    }

    @Override
    public void registerTags(PonderTagRegistrationHelper<ResourceLocation> helper) {
        tag(helper, COMPUTERS, "Computers and laptops", "How to set them up, open them and swap their parts", AtRf.COMPUTER_ITEM,
                Stream.of(ids(AtRf.CASES.values()), ids(AtRf.LAPTOP_ITEMS.values()), ids(AtRf.MONITORS.values()), ids(AtRf.KEYBOARD_ITEM, AtRf.MOUSE_ITEM, AtRf.SCREWDRIVER)).flatMap(s -> s));
        tag(helper, CONNECTIONS, "Cables and connections", "What a computer can be joined to", AtRf.NETWORK_CABLE,
                Stream.concat(ids(AtRf.SERIAL_PORT_ITEM, AtRf.SERIAL_CABLE, AtRf.HUB_ITEM, AtRf.NETWORK_CABLE, AtRf.JACK_ITEM, AtRf.PHONE_CABLE, AtRf.USB_CABLE), gear(gear -> gear == Cast.PRINTER || gear == Cast.FLOPPY_DRIVE)));
        tag(helper, RADIO, "Radio", "Sound, text and photos through the air", AtRf.GEAR_ITEMS.get(Cast.RADIO),
                Stream.concat(gear(gear -> gear.antenna || Cast.RADIOS.contains(gear) || gear == Cast.TELETYPE || gear == Cast.FAX || gear == Cast.MICROPHONE || Cast.STATION.contains(gear)), ids(AtRf.ANTENNA_CABLE, AtRf.AUDIO_CABLE, AtRf.CAMERA)));
        tag(helper, TELEVISION, "Television", "A station of your own, and sets that show it", AtRf.GEAR_ITEMS.get(Cast.TELEVISION),
                Stream.concat(gear(gear -> Cast.TELEVISIONS.contains(gear) || gear == Cast.TRANSMITTER || gear == Cast.CAMERA), ids(AtRf.VIDEO_CABLE, AtRf.CAMCORDER, AtRf.TAPE_ITEM)));
    }

    private static void tag(PonderTagRegistrationHelper<ResourceLocation> helper, ResourceLocation id, String title, String description, ItemLike icon, Stream<ResourceLocation> items) {
        helper.registerTag(id).addToIndex().item(icon, true, false).title(title).description(description).register();
        final var tag = helper.addToTag(id);
        items.forEach(tag::add);
    }
}
