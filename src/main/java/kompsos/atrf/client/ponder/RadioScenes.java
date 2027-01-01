package kompsos.atrf.client.ponder;

import kompsos.atrf.AtRf;
import kompsos.atrf.block.Deck;
import kompsos.atrf.block.Gear;
import kompsos.atrf.block.GearBlock;
import kompsos.atrf.block.TapeItem;
import kompsos.atrf.block.TelevisionBlockEntity;
import kompsos.atrf.radio.Air;
import kompsos.atrf.radio.Tv;
import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.function.Consumer;

/** Scenes about everything that goes through the air. */
final class RadioScenes {
    static final int KHZ = 14_100;
    /** What the teletypes printed earlier, so that some paper stands out of them. */
    private static final String BEFORE = """
            GOOD MORNING STEVE
            THE RAILS ARE DONE
            WE NEED MORE COAL

            COAL IS ON ITS WAY
            20 STACKS

            THANK YOU

            """;

    private RadioScenes() {}

    /** Where things are on the front of a radio. */
    private static Vec3 button(BlockPos radio) {
        return Stage.point(radio, 13.5, 5, 3);
    }

    static Vec3 knob(BlockPos radio) {
        return Stage.point(radio, 8, 2.5, 3);
    }

    static Vec3 back(BlockPos gear) {
        return Stage.point(gear, 8, 7, 12);
    }

    static Consumer<CompoundTag> radio(boolean on, int khz, boolean sending, int strength) {
        return tag -> {
            tag.putBoolean("on", on);
            tag.putInt("khz", khz);
            tag.putInt("watts", 100);
            tag.putBoolean("sending", sending);
            tag.putInt("strength", strength);
        };
    }

    /** An antenna on a pole. Returns where it is. */
    static BlockPos mast(Stage stage, BlockPos base, int high, Gear antenna) {
        for (BlockPos pos : Stage.column(base, high)) stage.put(pos, Blocks.COBBLESTONE_WALL.defaultBlockState());
        stage.put(base.above(high), antenna);
        return base.above(high);
    }

    static void raise(Stage stage, BlockPos antenna, int high) {
        for (int i = high; i >= 0; i--) {
            stage.scene.world().showSection(stage.at(antenna.below(i)), Direction.DOWN);
            stage.scene.idle(3);
        }
        stage.scene.idle(10);
    }

    /** Something goes from one antenna to the other. */
    static void waves(Stage stage, BlockPos from, BlockPos to, int ticks) {
        stage.scene.overlay().showBigLine(PonderPalette.OUTPUT, Vec3.atCenterOf(from).add(0, 0.4, 0), Vec3.atCenterOf(to).add(0, 0.4, 0), ticks);
    }

    static void station(SceneBuilder scene, SceneBuildingUtil util) {
        final Stage stage = new Stage(scene, util, "radio", "Setting up a radio", 7, 0.95F);
        final BlockPos here = Stage.at(5, 1, 2), there = Stage.at(1, 1, 2);
        stage.put(here, Cast.RADIO).put(there, Cast.RADIO);
        final BlockPos mast = mast(stage, Stage.at(5, 1, 4), 2, Cast.WHIP), other = mast(stage, Stage.at(1, 1, 4), 2, Cast.WHIP);
        stage.prepare(here, radio(false, KHZ - 40, false, 0)).prepare(there, radio(true, KHZ, false, 0)).wire(there, 0, other).ready();

        stage.show(here);
        raise(stage, mast, 2);
        stage.say("Without an antenna a radio only hears strong stations nearby, and can't send. The higher an antenna stands, the better it works", util.vector().centerOf(mast));
        stage.lay(AtRf.ANTENNA_CABLE.toStack(), back(here), util.vector().centerOf(mast), here, 0, mast);
        stage.say("Join them with an Antenna Cable", back(here));
        stage.click(button(here), 20);
        stage.data(here, radio(true, KHZ - 40, false, 0));
        stage.say("The power button is at the top left", button(here));

        stage.show(there);
        raise(stage, other, 2);
        stage.click(knob(here), 40);
        for (int khz = KHZ - 40; khz <= KHZ; khz += 5) {
            stage.data(here, radio(true, khz, false, 0));
            scene.idle(4);
        }
        stage.say("Two radios understand each other on the same frequency and in the same mode, such as AM or FM", knob(here));
        waves(stage, other, mast, 90);
        stage.data(there, radio(true, KHZ, true, 0));
        stage.data(here, radio(true, KHZ, false, 60));
        stage.say("Then everything that one of them sends comes out of the other", util.vector().centerOf(mast));
        stage.data(there, radio(true, KHZ, false, 0));
        stage.data(here, radio(true, KHZ, false, 0));
        stage.say("A radio sends the sound from its Audio Cables, for example from a microphone or a teletype. Some radios only listen", back(here));
        stage.say("Some radios sound clearer than others, and a weak signal hisses on all of them", knob(here));
        scene.markAsFinished();
    }

    static void antennas(SceneBuilder scene, SceneBuildingUtil util) {
        final Stage stage = new Stage(scene, util, "antennas", "Choosing and placing an antenna", 7, 0.95F);
        final BlockPos beam = mast(stage, Stage.at(3, 1, 3), 2, Cast.BEAM), whip = Stage.at(6, 2, 2), telescope = Stage.at(1, 1, 2);
        stage.put(whip.south(), Blocks.SMOOTH_STONE.defaultBlockState()).put(whip.south().below(), Blocks.SMOOTH_STONE.defaultBlockState())
                .put(whip, AtRf.GEAR.get(Cast.WHIP).get().defaultBlockState().setValue(GearBlock.WALL, true).setValue(GearBlock.FACING, Direction.NORTH))
                .put(telescope, Cast.TELESCOPE).prepare(telescope, tag -> tag.putInt("length", 1)).ready();

        stage.show(whip.south().below(), whip.south(), whip);
        stage.say("Antennas stand on the ground or on a pole, or hang on a wall. Hills and walls in the way weaken the signal", util.vector().centerOf(whip));
        raise(stage, beam, 2);
        stage.say("Some send and hear in all directions. A beam reaches farther where it points, and less far everywhere else", util.vector().centerOf(beam));
        final int time = stage.start("Click it to turn it, or sneak and click to turn it back", util.vector().centerOf(beam));
        for (int i = 1; i <= 4; i++) {
            final int turn = i;
            stage.click(util.vector().topOf(beam), 10);
            stage.data(beam, tag -> tag.putInt("turn", turn));
            scene.idle(8);
        }
        scene.idle(Math.max(10, time - 60));
        stage.show(telescope);
        final int slide = stage.start("Every antenna is best at some frequencies. This one slides, and longer is better for lower frequencies", util.vector().centerOf(telescope));
        for (int i = 2; i <= 6; i++) {
            final int length = i;
            stage.click(util.vector().topOf(telescope), 12);
            stage.data(telescope, tag -> tag.putInt("length", length));
            scene.idle(10);
        }
        scene.idle(Math.max(10, slide - 80));
        stage.say("Hold an antenna or click it to see which frequencies it is for", util.vector().centerOf(telescope));
        scene.markAsFinished();
    }

    static void messages(SceneBuilder scene, SceneBuildingUtil util) {
        final Stage stage = new Stage(scene, util, "messages", "Text and photos by radio", 7, 0.95F);
        final BlockPos radio = Stage.at(5, 1, 4), typer = Stage.at(6, 1, 2), fax = Stage.at(4, 1, 2), radio2 = Stage.at(1, 1, 4), typer2 = Stage.at(2, 1, 2), fax2 = Stage.at(0, 1, 2);
        stage.put(radio, Cast.RADIO).put(radio2, Cast.RADIO).put(typer, Cast.TELETYPE).put(typer2, Cast.TELETYPE).put(fax, Cast.FAX).put(fax2, Cast.FAX);
        final BlockPos mast = mast(stage, Stage.at(5, 1, 6), 2, Cast.WHIP), mast2 = mast(stage, Stage.at(1, 1, 6), 2, Cast.WHIP);
        stage.prepare(radio, radio(true, KHZ, false, 0)).prepare(radio2, radio(true, KHZ, false, 0)).wire(radio, 0, mast).wire(radio2, 0, mast2).wire(typer2, 0, radio2).wire(fax2, 0, radio2)
                .prepare(typer, tag -> tag.putString("paper", BEFORE)).prepare(typer2, tag -> tag.putString("paper", BEFORE)).ready();
        stage.show(radio, radio2);
        raise(stage, mast, 2);
        raise(stage, mast2, 2);
        stage.show(typer, typer2);

        stage.lay(AtRf.AUDIO_CABLE.toStack(), Stage.point(typer, 8, 9, 8), back(radio), typer, 0, radio);
        stage.say("A teletype turns text into sound. Join it to a radio with an Audio Cable", Stage.point(typer, 8, 8, 6));
        stage.click(Stage.point(typer, 8, 5, 4), 30);
        final String message = "HELLO ALEX\nTHE MINE IS OPEN\n";
        stage.data(radio, radio(true, KHZ, true, 0));
        stage.data(radio2, radio(true, KHZ, false, 60));
        waves(stage, mast, mast2, message.length() * 3 + 10);
        final int time = stage.start("Click it and type. Every teletype on that frequency prints it, even when nobody is there", Stage.point(typer2, 8, 12, 9));
        for (int i = 1; i <= message.length(); i++) {
            final String paper = BEFORE + message.substring(0, i);
            stage.data(typer, tag -> tag.putString("paper", paper));
            stage.data(typer2, tag -> tag.putString("paper", paper));
            scene.idle(3);
        }
        stage.data(radio, radio(true, KHZ, false, 0));
        stage.data(radio2, radio(true, KHZ, false, 0));
        scene.idle(Math.max(20, time - message.length() * 3 + 20));

        stage.show(fax, fax2);
        stage.plug(fax, 0, radio);
        scene.idle(14);
        scene.overlay().showControls(Stage.point(fax, 8, 6, 8), Pointing.DOWN, 90).rightClick().withItem(AtRf.CAMERA.toStack());
        stage.say("A photo fax does the same with photos. Take one with a camera first", Stage.point(fax, 8, 5, 8));
        final ItemStack photo = AtRf.PHOTO_ITEM.toStack();
        stage.click(Stage.point(fax, 8, 6, 8), photo);
        stage.data(radio, radio(true, KHZ, true, 0));
        stage.data(radio2, radio(true, KHZ, false, 60));
        waves(stage, mast, mast2, 100);
        final int sent = stage.start("Click the fax with the photo, and a copy comes out at the other end", Stage.point(fax, 8, 5, 8));
        for (int i = 1; i <= 20; i++) {
            final int done = i * 5;
            stage.data(fax, tag -> {
                tag.putInt("done", done);
                tag.put("photo", photo.save(scene.world().getHolderLookupProvider()));
            });
            stage.data(fax2, tag -> tag.putInt("done", -done));
            scene.idle(5);
        }
        stage.data(fax, tag -> tag.putInt("done", 0));
        stage.data(fax2, tag -> {
            tag.putInt("done", 0);
            final ListTag prints = new ListTag();
            prints.add(photo.save(scene.world().getHolderLookupProvider()));
            tag.put("prints", prints);
        });
        stage.data(radio, radio(true, KHZ, false, 0));
        stage.data(radio2, radio(true, KHZ, false, 0));
        scene.idle(Math.max(30, sent - 100));
        stage.say("Click with an empty hand to take it out", Stage.point(fax2, 8, 3, 2));
        scene.markAsFinished();
    }

    static void microphone(SceneBuilder scene, SceneBuildingUtil util) {
        final Stage stage = new Stage(scene, util, "microphone", "Sending sound by radio", 5, 1.2F);
        final BlockPos microphone = Stage.at(3, 1, 1), radio = Stage.at(1, 1, 1), box = Stage.at(4, 1, 2);
        stage.put(microphone, Cast.MICROPHONE).put(radio, Cast.RADIO).put(box, Blocks.JUKEBOX.defaultBlockState());
        final BlockPos mast = mast(stage, Stage.at(1, 1, 3), 2, Cast.WHIP);
        stage.prepare(radio, radio(true, KHZ, false, 0)).wire(radio, 0, mast).ready();
        stage.show(radio);
        raise(stage, mast, 2);
        stage.show(microphone);
        stage.lay(AtRf.AUDIO_CABLE.toStack(), Stage.point(microphone, 8, 11, 8), back(radio), microphone, 0, radio);
        stage.say("Join a microphone to a radio, a computer or a television transmitter with an Audio Cable", Stage.point(microphone, 8, 9, 7));
        stage.show(box);
        stage.data(microphone, tag -> tag.putBoolean("live", true));
        stage.data(radio, radio(true, KHZ, true, 0));
        scene.effects().indicateSuccess(box);
        stage.say("It hears the sounds of the game around it, such as music, animals and other radios", util.vector().topOf(box));
        stage.say("It never listens to your real microphone", Stage.point(microphone, 8, 9, 7));
        stage.click(Stage.point(microphone, 8, 11, 8), 24);
        stage.data(microphone, tag -> {
            tag.putBoolean("off", true);
            tag.putBoolean("live", false);
        });
        stage.data(radio, radio(true, KHZ, false, 0));
        stage.say("Click it to switch it off and on", Stage.point(microphone, 8, 9, 7));
        scene.markAsFinished();
    }

    private static Consumer<CompoundTag> channel(boolean on, int channel, boolean sending) {
        return tag -> {
            tag.putBoolean("on", on);
            tag.putInt("channel", channel);
            tag.putInt("volume", 3);
            tag.putInt("watts", 100);
            tag.putBoolean("sending", sending);
        };
    }

    private static Consumer<CompoundTag> sender(boolean on, int khz, int loud) {
        return tag -> {
            tag.putBoolean("on", on);
            tag.putInt("khz", khz);
            tag.putInt("watts", 100);
            tag.putBoolean("sending", on);
            tag.putInt("loud", loud);
        };
    }

    private static Consumer<CompoundTag> boombox(boolean on, int khz) {
        return tag -> {
            tag.putBoolean("on", on);
            tag.putBoolean("fm", true);
            tag.putInt("station", khz);
            tag.putInt("medium", 1000);
            tag.putInt("volume", 3);
        };
    }

    static void broadcast(SceneBuilder scene, SceneBuildingUtil util) {
        final Stage stage = new Stage(scene, util, "broadcast", "A radio station for everyone", 7, 0.95F);
        final BlockPos microphone = Stage.at(6, 1, 1), sender = Stage.at(4, 1, 2), box = Stage.at(1, 1, 2);
        stage.put(microphone, Cast.MICROPHONE).put(sender, Cast.BROADCASTER).put(box, Cast.BOOMBOX);
        final BlockPos mast = mast(stage, Stage.at(4, 1, 4), 2, Cast.WHIP);
        stage.prepare(sender, sender(false, 98_100, 0)).prepare(box, boombox(false, 97_500)).ready();

        stage.show(microphone, sender);
        raise(stage, mast, 2);
        stage.plug(sender, 0, mast);
        stage.plug(sender, 1, microphone);
        scene.idle(14);
        stage.say("This transmitter needs an antenna, and an Audio Cable to a microphone or a computer", back(sender));
        stage.click(Stage.point(sender, 13, 4, 3), 24);
        stage.data(sender, sender(true, 98_100, 0));
        stage.say("The left side switches it on, and the knob on the right chooses the frequency. It sends for as long as it is on", Stage.point(sender, 8, 4, 3));

        stage.show(box);
        stage.click(Stage.point(box, 8, 3, 5), 24);
        stage.data(box, boombox(true, 97_500));
        stage.say("A portable radio needs no cables. Click it to switch it on", Stage.point(box, 8, 3, 5));
        for (int khz = 97_700; khz <= 98_100; khz += 200) {
            stage.click(Stage.point(box, 2.2, 6.7, 5), 10);
            stage.data(box, boombox(true, khz));
            scene.idle(4);
        }
        stage.data(sender, sender(true, 98_100, 6));
        waves(stage, mast, box, 90);
        stage.say("Tune it to the station with the large knob, and everybody around hears it. Sneak and click for larger steps", Stage.point(box, 2.7, 6.7, 5));
        stage.data(sender, sender(true, 98_100, 0));
        stage.say("The small knob beside it is the volume, and the switch on the left chooses between FM and AM", Stage.point(box, 5, 6.7, 5));
        scene.markAsFinished();
    }

    static void television(SceneBuilder scene, SceneBuildingUtil util) {
        final Stage stage = new Stage(scene, util, "television", "A television station", 7, 0.95F);
        final BlockPos camera = Stage.at(6, 1, 1), transmitter = Stage.at(4, 1, 2), set = Stage.at(1, 1, 2);
        stage.put(camera, Cast.CAMERA).put(transmitter, Cast.TRANSMITTER).put(set, Cast.TELEVISION);
        final BlockPos mast = mast(stage, Stage.at(4, 1, 4), 2, Cast.WHIP), aerial = mast(stage, Stage.at(1, 1, 4), 2, Cast.WHIP);
        stage.prepare(transmitter, channel(false, 5, false)).prepare(set, channel(false, 2, false)).prepare(camera, tag -> tag.putFloat("yaw", 180)).ready();

        stage.show(camera, transmitter);
        raise(stage, mast, 2);
        stage.lay(AtRf.VIDEO_CABLE.toStack(), Stage.point(camera, 8, 14, 8), back(transmitter), transmitter, 1, camera);
        stage.lay(AtRf.ANTENNA_CABLE.toStack(), back(transmitter), util.vector().centerOf(mast), transmitter, 0, mast);
        stage.say("A station needs a camera, a transmitter and an antenna. The camera is joined with a Video Cable", back(transmitter));
        stage.click(Stage.point(camera, 8, 15, 8), 24);
        for (int yaw = 180; yaw >= 140; yaw -= 5) {
            final float to = yaw;
            stage.data(camera, tag -> tag.putFloat("yaw", to));
            scene.idle(2);
        }
        stage.say("Click the camera to point it where you look. Sneak and click to zoom", Stage.point(camera, 8, 13, 6));
        stage.click(Stage.point(transmitter, 12, 6, 3), 24);
        stage.data(transmitter, channel(true, 5, true));
        stage.data(camera, tag -> {
            tag.putFloat("yaw", 140);
            tag.putBoolean("live", true);
        });
        stage.say("The left side of the transmitter switches it on. The right side chooses the channel", Stage.point(transmitter, 8, 5, 3));

        stage.show(set);
        raise(stage, aerial, 2);
        stage.plug(set, 0, aerial);
        scene.idle(14);
        stage.click(Stage.point(set, 9, 11, 2), 24);
        stage.data(set, channel(true, 2, false));
        stage.say("A television needs an antenna too, unless it is a portable one or the station is very near. Click its screen to switch it on", Stage.point(set, 9, 8, 2));
        for (int i = 3; i <= 5; i++) {
            final int to = i;
            stage.click(Stage.point(set, 2, 9, 2), 10);
            stage.data(set, channel(true, to, false));
            scene.idle(4);
        }
        waves(stage, mast, aerial, 100);
        scene.world().modifyBlockEntity(set, TelevisionBlockEntity.class, tv -> tv.seen = new Air.Show(Tv.CARD, 60, 60));
        stage.say("The buttons on its front change the channel and the volume. A weak signal makes the picture snowy", Stage.point(set, 2, 8, 2));
        stage.say("A camera can also be joined straight to a television, without any transmitter", Stage.point(camera, 8, 13, 6));
        scene.markAsFinished();
    }

    static void recorder(SceneBuilder scene, SceneBuildingUtil util) {
        final Stage stage = new Stage(scene, util, "recorder", "Recording television", 3, 1.8F);
        final BlockPos set = Stage.at(1, 1, 0);
        stage.put(set, Cast.RECORDER);
        final BlockPos aerial = mast(stage, Stage.at(1, 1, 2), 1, Cast.WHIP);
        stage.prepare(set, channel(true, 5, false)).ready();
        final Vec3 slot = Stage.point(set, 5.6, 3.5, 1.8), screen = Stage.point(set, 8, 9, 2);

        stage.show(set);
        raise(stage, aerial, 1);
        stage.plug(set, 0, aerial);
        scene.world().modifyBlockEntity(set, TelevisionBlockEntity.class, tv -> tv.seen = new Air.Show(Tv.CARD, 60, 60));
        scene.idle(14);
        stage.click(slot, AtRf.TAPE_ITEM.toStack());
        deck(stage, set, Deck.Mode.STOP, 0);
        stage.say("Some televisions have a video recorder. Click one with a cassette to put it in", slot);
        stage.click(Stage.point(set, 5.9, 1.4, 1.7), 24);
        for (int i = 0; i <= 3; i++) {
            deck(stage, set, Deck.Mode.REC, i);
            scene.idle(10);
        }
        stage.say("The red button records the channel it shows, with the sound. Press it again to stop", Stage.point(set, 5.9, 1.4, 1.7));
        stage.click(Stage.point(set, 9.9, 1.4, 1.7), 24);
        for (int i = 3; i >= 0; i--) {
            deck(stage, set, Deck.Mode.REW, i);
            scene.idle(4);
        }
        deck(stage, set, Deck.Mode.STOP, 0);
        stage.say("Wind the cassette back to the start", Stage.point(set, 9.9, 1.4, 1.7));
        stage.click(Stage.point(set, 8.5, 1.4, 1.7), 24);
        for (int i = 0; i <= 3; i++) {
            deck(stage, set, Deck.Mode.PLAY, i);
            scene.idle(10);
        }
        stage.say("Then play it. Other televisions that are joined with a Video Cable show it too", screen);
        stage.click(Stage.point(set, 13.6, 1.4, 1.7), 24);
        stage.data(set, tag -> {
            tag.remove("tape");
            tag.putInt("mode", 0);
        });
        stage.say("The button on the left gives the cassette back. The recording stays on it, and plays in every other recorder", Stage.point(set, 13.6, 1.4, 1.7));
        scene.markAsFinished();
    }

    /** What the recorder does, and the second that it writes on the picture. */
    private static void deck(Stage stage, BlockPos set, Deck.Mode mode, int second) {
        stage.data(set, tag -> {
            tag.put("tape", AtRf.TAPE_ITEM.toStack().save(stage.scene.world().getHolderLookupProvider()));
            tag.putInt("mode", mode.ordinal());
            tag.putInt("wound", second * 20);
        });
        stage.scene.world().modifyBlockEntity(set, TelevisionBlockEntity.class, tv -> {
            tv.deckLabel = mode + "  " + TapeItem.time(second);
            tv.deckAt = tv.ticks;
        });
    }
}
