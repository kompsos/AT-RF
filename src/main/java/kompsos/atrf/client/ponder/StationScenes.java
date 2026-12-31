package kompsos.atrf.client.ponder;

import kompsos.atrf.AtRf;
import kompsos.atrf.block.AnalyzerBlockEntity;
import kompsos.atrf.block.ComputerBlockEntity;
import kompsos.atrf.block.Gear;
import kompsos.atrf.block.Piece;
import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.phys.Vec3;

import java.util.function.Consumer;

import static kompsos.atrf.client.ponder.RadioScenes.KHZ;
import static kompsos.atrf.client.ponder.RadioScenes.back;
import static kompsos.atrf.client.ponder.RadioScenes.mast;
import static kompsos.atrf.client.ponder.RadioScenes.radio;
import static kompsos.atrf.client.ponder.RadioScenes.raise;
import static kompsos.atrf.client.ponder.RadioScenes.waves;

/** Scenes about what goes around a radio: between it and its antenna, on its audio cables, and on a computer. */
final class StationScenes {
    /** What is on the air in the scene of the analyzer: kHz and decibels. */
    private static final int[][] STATIONS = {{3_600, 38}, {7_050, 52}, {14_100, 66}, {21_300, 30}, {27_185, 48}, {39_000, 58}};

    private StationScenes() {}

    private static Consumer<CompoundTag> box(boolean on, boolean busy, int choice) {
        return tag -> {
            tag.putBoolean("on", on);
            tag.putBoolean("busy", busy);
            tag.putInt("choice", choice);
        };
    }

    /** A radio, the thing that goes between, and an antenna, joined one after the other. Returns the antenna. */
    private static BlockPos between(Stage stage, BlockPos radio, BlockPos box, Gear kind, BlockPos base, Gear antenna) {
        stage.put(radio, Cast.RADIO).put(box, kind);
        return mast(stage, base, 2, antenna);
    }

    private static void join(Stage stage, BlockPos radio, BlockPos box, BlockPos antenna, Vec3 behind) {
        stage.lay(AtRf.ANTENNA_CABLE.toStack(), back(radio), behind, radio, 0, box);
        stage.lay(AtRf.ANTENNA_CABLE.toStack(), behind, Vec3.atCenterOf(antenna), box, 1, antenna);
    }

    static void amplifier(SceneBuilder scene, SceneBuildingUtil util) {
        final Stage stage = new Stage(scene, util, "amplifier", "Sending farther with an amplifier", 7, 0.95F);
        final BlockPos here = Stage.at(6, 1, 1), box = Stage.at(4, 1, 2), there = Stage.at(1, 1, 2);
        final BlockPos mast = between(stage, here, box, Cast.AMPLIFIER, Stage.at(4, 1, 5), Cast.WHIP), other = mast(stage, Stage.at(1, 1, 4), 2, Cast.WHIP);
        stage.put(there, Cast.RADIO).prepare(here, radio(true, KHZ, false, 0)).prepare(there, radio(true, KHZ, false, 0)).wire(there, 0, other).ready();
        final Vec3 behind = back(box), front = Stage.point(box, 8, 4, 3);

        stage.show(here);
        raise(stage, mast, 2);
        stage.show(box);
        join(stage, here, box, mast, behind);
        stage.say("An amplifier goes between a radio and its antenna, with an Antenna Cable on each side", front);
        stage.show(there);
        raise(stage, other, 2);
        waves(stage, mast, other, 90);
        stage.data(here, radio(true, KHZ, true, 0));
        stage.data(box, box(false, true, 0));
        stage.data(there, radio(true, KHZ, false, 14));
        stage.say("While it is off, everything goes through as it is. This station is far away and hears only a little", Stage.point(there, 8, 5, 3));
        stage.click(Stage.point(box, 8, 7, 5), 24);
        stage.data(box, box(true, true, 0));
        waves(stage, mast, other, 90);
        stage.data(there, radio(true, KHZ, false, 34));
        stage.say("Click it to switch it on. Once its tubes are warm after ten seconds, the radio sends with ten times the power", front);
        stage.data(here, radio(true, KHZ, false, 0));
        stage.data(box, box(true, false, 0));
        stage.data(there, radio(true, KHZ, false, 0));
        stage.say("It helps others to hear you. For hearing more yourself, you need a better or higher antenna", util.vector().centerOf(mast));
        stage.say("It works the same way behind a television transmitter", front);
        scene.markAsFinished();
    }

    static void tuner(SceneBuilder scene, SceneBuildingUtil util) {
        final Stage stage = new Stage(scene, util, "tuner", "Making an antenna fit", 6, 1.1F);
        final BlockPos here = Stage.at(5, 1, 1), box = Stage.at(3, 1, 2);
        final BlockPos mast = between(stage, here, box, Cast.TUNER, Stage.at(3, 1, 4), Cast.SHORT);
        stage.prepare(here, radio(true, SHORT_KHZ, false, 6)).ready();
        final Vec3 front = Stage.point(box, 8, 3, 4);

        stage.show(here);
        raise(stage, mast, 2);
        stage.say("Every antenna is made for some frequencies. Far outside them it hears and sends only weakly", util.vector().centerOf(mast));
        stage.say("While it sends, a radio shows how badly the antenna fits as SWR. 1 is perfect, and above 2 it sends with less power", Stage.point(here, 4, 5, 3));
        stage.show(box);
        join(stage, here, box, mast, back(box));
        stage.say("A tuner goes between the radio and the antenna, with an Antenna Cable on each side", front);
        stage.click(Stage.point(box, 8, 4, 6), 24);
        stage.data(box, box(true, false, 0));
        stage.data(here, radio(true, SHORT_KHZ, false, 36));
        stage.say("Click it to switch it on. The antenna now works from a quarter of its lowest frequency to four times its highest", front);
        stage.say("It takes away a little of the signal, so switch it off when the antenna fits by itself. Whips take every frequency and need none", front);
        scene.markAsFinished();
    }

    private static final int SHORT_KHZ = 50_000, SWITCHED = 145_000;

    static void antennaSwitch(SceneBuilder scene, SceneBuildingUtil util) {
        final Stage stage = new Stage(scene, util, "antenna_switch", "Three antennas for one radio", 7, 0.95F);
        final BlockPos here = Stage.at(6, 1, 1), box = Stage.at(3, 1, 2);
        final BlockPos whip = between(stage, here, box, Cast.SWITCH, Stage.at(5, 1, 5), Cast.WHIP), loop = mast(stage, Stage.at(3, 1, 5), 2, Cast.LOOP), beam = mast(stage, Stage.at(0, 1, 4), 2, Cast.BEAM);
        stage.prepare(here, radio(true, SWITCHED, false, 22)).ready();
        final Vec3 front = Stage.point(box, 8, 2, 6), top = Stage.point(box, 8, 3, 8);

        stage.show(here, box);
        stage.lay(AtRf.ANTENNA_CABLE.toStack(), back(here), Stage.point(box, 8, 2, 11), here, 0, box);
        stage.say("Join the radio to the switch with an Antenna Cable", front);
        for (BlockPos antenna : new BlockPos[]{whip, loop, beam}) raise(stage, antenna, 2);
        stage.lay(AtRf.ANTENNA_CABLE.toStack(), Stage.point(box, 8, 2, 11), util.vector().centerOf(whip), box, 1, whip);
        stage.plug(box, 2, loop);
        scene.idle(12);
        stage.plug(box, 3, beam);
        scene.idle(12);
        stage.say("Then join up to three antennas to it in the same way", front);
        final int[] strength = {22, 9, 48};
        final int time = stage.start("Click it for the next antenna. Its lamps show which one the radio uses", front);
        for (int i = 1; i <= 2; i++) {
            stage.click(top, 16);
            stage.data(box, box(false, false, i));
            stage.data(here, radio(true, SWITCHED, false, strength[i]));
            scene.idle(22);
        }
        scene.idle(Math.max(10, time - 70));
        stage.say("Compare them on the meter of the radio. A beam is strong where it points, and others hear all around", Stage.point(here, 4, 5, 3));
        stage.say("Sneak and click to go back to the one before", front);
        scene.markAsFinished();
    }

    static void paddle(SceneBuilder scene, SceneBuildingUtil util) {
        final Stage stage = new Stage(scene, util, "paddle", "Sending Morse code", 5, 1.3F);
        final BlockPos paddle = Stage.at(3, 1, 1), radio = Stage.at(1, 1, 2), stone = paddle.east(), lever = stone.above();
        stage.put(paddle, Cast.PADDLE).put(radio, Cast.RADIO).put(stone, Blocks.STONE.defaultBlockState()).put(lever, Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE, AttachFace.FLOOR));
        final BlockPos mast = mast(stage, Stage.at(1, 1, 4), 2, Cast.WHIP);
        stage.prepare(radio, radio(true, KHZ, false, 0)).wire(radio, 0, mast).ready();
        // A player in front of it has the left half at the high x.
        final Vec3 left = Stage.point(paddle, 9.3, 2.8, 5), right = Stage.point(paddle, 6.7, 2.8, 5), middle = Stage.point(paddle, 8, 2, 5);

        stage.show(radio);
        raise(stage, mast, 2);
        stage.show(paddle);
        stage.lay(AtRf.AUDIO_CABLE.toStack(), Stage.point(paddle, 8, 2, 10), back(radio), paddle, 0, radio);
        stage.say("Join the paddle to a radio with an Audio Cable. Without a radio it only beeps", middle);
        final int dots = stage.start("The left half makes dots", left);
        press(stage, radio, left, 3, 4);
        scene.idle(Math.max(10, dots - 40));
        final int dashes = stage.start("The right half makes dashes, which are three times as long", right);
        press(stage, radio, right, 3, 8);
        scene.idle(Math.max(10, dashes - 50));
        stage.data(radio, radio(true, KHZ, false, 0));
        stage.say("Wait a moment after each letter, and the paddle tells you what you sent. Three dots are an S, and three dashes an O", middle);
        stage.show(stone, lever);
        stage.click(Stage.point(lever, 8, 8, 8), 20);
        stage.state(lever, state -> state.setValue(LeverBlock.POWERED, true));
        scene.effects().indicateRedstone(lever);
        stage.data(radio, radio(true, KHZ, true, 0));
        stage.say("Redstone power holds a tone for as long as it is on, so a circuit can send as well", util.vector().topOf(stone));
        scene.markAsFinished();
    }

    private static void press(Stage stage, BlockPos radio, Vec3 half, int times, int ticks) {
        stage.data(radio, radio(true, KHZ, true, 0));
        for (int i = 0; i < times; i++) {
            stage.scene.overlay().showControls(half, Pointing.DOWN, ticks).rightClick();
            stage.scene.idle(ticks + 5);
        }
    }

    static void speaker(SceneBuilder scene, SceneBuildingUtil util) {
        final Stage stage = new Stage(scene, util, "speaker", "Louder with a speaker", 5, 1.3F);
        final BlockPos radio = Stage.at(3, 1, 1), speaker = Stage.at(1, 1, 1);
        stage.put(radio, Cast.RADIO).put(speaker, Cast.SPEAKER);
        final BlockPos mast = mast(stage, Stage.at(3, 1, 3), 2, Cast.WHIP);
        stage.prepare(radio, radio(true, KHZ, false, 45)).wire(radio, 0, mast).ready();
        final Vec3 cone = Stage.point(speaker, 8, 6, 5), top = Stage.point(speaker, 8, 11, 8);

        stage.show(radio);
        raise(stage, mast, 2);
        stage.show(speaker);
        stage.lay(AtRf.AUDIO_CABLE.toStack(), back(radio), Stage.point(speaker, 8, 3, 11), speaker, 0, radio);
        stage.say("Join a speaker to a radio with an Audio Cable, and it plays what the radio hears", cone);
        stage.say("It is heard 40 blocks away, twice as far as the small speaker in the radio", cone);
        final int time = stage.start("Click it to make it louder, and sneak and click to make it quieter. After the loudest step comes silence", cone);
        for (int i = 4; i <= 5; i++) {
            final int volume = i;
            stage.click(top, 14);
            stage.data(speaker, tag -> tag.putInt("volume", volume));
            scene.idle(14);
        }
        scene.idle(Math.max(10, time - 54));
        scene.markAsFinished();
    }

    static void receiver(SceneBuilder scene, SceneBuildingUtil util) {
        final Stage stage = new Stage(scene, util, "usb_receiver", "Hearing the air with a computer", 5, 1.25F);
        final BlockPos computer = Stage.at(3, 1, 1), stick = Stage.at(1, 1, 2);
        stage.put(computer, Piece.values()).wirePieces(computer, computer).running(computer, computer).put(stick, Cast.USB_RECEIVER);
        final BlockPos mast = mast(stage, Stage.at(1, 1, 4), 2, Cast.WHIP);
        stage.ready();
        final Stage.Console console = stage.new Console(computer);
        final Vec3 top = Stage.point(stick, 8, 1.7, 7), screen = Stage.point(computer, 8, 10, 5);
        stage.show(computer);
        console.prompt();
        stage.show(stick);
        stage.lay(AtRf.USB_CABLE.toStack(), top, Stage.point(computer, 8, 4, 10), computer, ComputerBlockEntity.USB, stick);
        raise(stage, mast, 2);
        stage.lay(AtRf.ANTENNA_CABLE.toStack(), top, util.vector().centerOf(mast), stick, 1, mast);
        stage.say("A USB receiver is a radio without knobs. It needs a USB Cable to a computer and an Antenna Cable to an antenna", top);
        console.type("radio scan");
        console.print("Listening for 10 seconds.");
        scene.idle(20);
        console.print("    7050 kHz  am  31 dB", "   14100 kHz  am  44 dB", "  145500 kHz  fm  22 dB");
        console.prompt();
        stage.say("The computer tunes it. The command radio scan lists everything that is on the air", screen);
        console.type("radio pick 14100");
        console.print("14100 kHz am, 44 dB");
        console.prompt();
        stage.say("Then radio pick tunes to the nearest signal, and radio screen shows the signals as a picture", screen);
        stage.say("Text and photos that it hears appear on the computer. It only listens. To send, use a radio", top);
        scene.markAsFinished();
    }

    static void modem(SceneBuilder scene, SceneBuildingUtil util) {
        final Stage stage = new Stage(scene, util, "packet_modem", "Computers by radio", 7, 0.95F);
        final BlockPos[] computers = {Stage.at(6, 1, 1), Stage.at(2, 1, 1)}, boxes = {Stage.at(5, 1, 3), Stage.at(1, 1, 3)}, radios = {Stage.at(6, 1, 4), Stage.at(2, 1, 4)}, masts = new BlockPos[2];
        for (int i = 0; i < 2; i++) {
            stage.put(computers[i], Piece.values()).wirePieces(computers[i], computers[i]).running(computers[i], computers[i]).put(boxes[i], Cast.PACKET_MODEM).put(radios[i], Cast.RADIO);
            masts[i] = mast(stage, radios[i].south(2), 2, Cast.WHIP);
            stage.prepare(radios[i], radio(true, KHZ, false, 0)).wire(radios[i], 0, masts[i]);
        }
        stage.wire(computers[1], 0, boxes[1]).wire(boxes[1], 1, radios[1]).ready();
        final Stage.Console one = stage.new Console(computers[0]), two = stage.new Console(computers[1]);
        final Vec3 top = Stage.point(boxes[0], 8, 2.6, 8), screen = Stage.point(computers[0], 8, 10, 5), other = Stage.point(computers[1], 8, 10, 5);

        stage.show(computers[0], radios[0]);
        raise(stage, masts[0], 2);
        one.prompt();
        stage.show(boxes[0]);
        stage.lay(AtRf.SERIAL_CABLE.toStack(), top, Stage.point(computers[0], 5, 4, 12), computers[0], 0, boxes[0]);
        stage.lay(AtRf.AUDIO_CABLE.toStack(), top, back(radios[0]), boxes[0], 1, radios[0]);
        stage.say("A radio adapter lets a computer use a radio. It needs a Serial Cable to the computer and an Audio Cable to the radio", top);
        stage.show(computers[1], boxes[1], radios[1]);
        raise(stage, masts[1], 2);
        two.type("radio listen");
        two.print("Listening. Ctrl+C stops.");
        one.type("radio say Hello Alex");
        one.print("Sending.");
        one.prompt();
        stage.data(radios[0], radio(true, KHZ, true, 0));
        stage.data(radios[1], radio(true, KHZ, false, 55));
        waves(stage, masts[0], masts[1], 60);
        scene.idle(30);
        two.print("Hello Alex");
        stage.say("On the same frequency, radio say sends text and radio listen shows it. Photos and recordings can be sent too", other);
        stage.data(radios[0], radio(true, KHZ, false, 0));
        stage.data(radios[1], radio(true, KHZ, false, 0));
        one.type("radio network on");
        one.prompt();
        stage.say("With radio network on, computers share files and mail through the air, as with a network cable but slower", screen);
        stage.say("A radio card inside the computer does the same without the box. It only needs the Audio Cable", screen);
        scene.markAsFinished();
    }

    private static void show(Stage stage, BlockPos analyzer, int khz, int span) {
        stage.data(analyzer, tag -> {
            tag.putBoolean("on", true);
            tag.putInt("khz", khz);
            tag.putInt("span", span);
        });
        stage.scene.world().modifyBlockEntity(analyzer, AnalyzerBlockEntity.class, block -> {
            final byte[] levels = new byte[AnalyzerBlockEntity.STEPS];
            final double wide = Math.max(1.5, 12.0 * AnalyzerBlockEntity.STEPS / block.span());
            for (int i = 0; i < levels.length; i++) {
                double most = 4 + (i * 37 + i * i * 11) % 7;
                for (int[] station : STATIONS) {
                    final double off = ((station[0] - khz) * (double) AnalyzerBlockEntity.STEPS / block.span() + AnalyzerBlockEntity.STEPS / 2.0 - i) / wide;
                    most = Math.max(most, station[1] - 8 * off * off);
                }
                levels[i] = (byte) most;
            }
            block.levels = levels;
        });
    }

    static void analyzer(SceneBuilder scene, SceneBuildingUtil util) {
        final Stage stage = new Stage(scene, util, "analyzer", "Seeing what is on the air", 4, 1.7F);
        final BlockPos box = Stage.at(2, 1, 1);
        stage.put(box, Cast.ANALYZER);
        final BlockPos mast = mast(stage, Stage.at(2, 1, 3), 1, Cast.WHIP);
        stage.ready();
        final Vec3 glass = Stage.point(box, 10, 6, 2), knob = Stage.point(box, 3.5, 6.6, 1.5), closer = Stage.point(box, 4.7, 4, 2), power = Stage.point(box, 4.7, 2, 2);

        stage.show(box);
        raise(stage, mast, 1);
        stage.lay(AtRf.ANTENNA_CABLE.toStack(), Stage.point(box, 8, 8, 13), util.vector().centerOf(mast), box, 0, mast);
        stage.say("A spectrum analyzer shows every signal that an antenna picks up. It makes no sound and sends nothing", glass);
        stage.click(power, 20);
        show(stage, box, 25_100, 9);
        stage.say("The key at the bottom switches it on. Low frequencies are on the left, and strong signals are high", glass);
        final int zoom = stage.start("The two keys above it zoom, the left one closer and the right one out", closer);
        for (int span = 8; span >= 7; span--) {
            stage.click(closer, 12);
            show(stage, box, span == 8 ? 20_000 : 17_500, span);
            scene.idle(18);
        }
        scene.idle(Math.max(10, zoom - 62));
        final int turn = stage.start("The knob moves along the frequencies, down on its left half and up on its right half", knob);
        for (int khz = 16_500; khz >= 13_500; khz -= 1_000) {
            stage.click(knob, 8);
            show(stage, box, khz, 7);
            scene.idle(8);
        }
        scene.idle(Math.max(10, turn - 74));
        stage.click(glass, 24);
        stage.say("Click its screen for a close-up with markers and a list of the strongest signals", glass);
        scene.markAsFinished();
    }
}
