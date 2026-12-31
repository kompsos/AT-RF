package kompsos.atrf.block;

import kompsos.atrf.net.HeardPayload;
import kompsos.atrf.net.SoundPayload;
import kompsos.atrf.vm.SoundCard;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.event.VanillaGameEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.Map;

/** Brings the sounds of the world to the microphones that are switched on. All of this is on the server. */
public final class Microphones {
    private static final Map<Integer, MicrophoneBlockEntity> ON = new HashMap<>();
    /** Explosions and jukeboxes, as loud as the game plays them. */
    private static final float LOUD = 4;

    private Microphones() {}

    static void add(MicrophoneBlockEntity microphone) {
        ON.put(microphone.id, microphone);
    }

    static boolean remove(MicrophoneBlockEntity microphone) {
        return ON.remove(microphone.id, microphone);
    }

    public static void forget() {
        ON.clear();
    }

    /** What a player's game made of the sounds at a microphone. */
    public static void take(ServerPlayer player, HeardPayload p) {
        final MicrophoneBlockEntity microphone = ON.get(p.microphone());
        if (microphone != null) microphone.take(player, p.packed());
    }

    /** Plays one tick from a speaker of this mod, for players and microphones. */
    public static void speak(Level level, BlockPos at, double reach, byte[] packed) {
        speak(level, at, at, reach, packed);
    }

    /** The same from something that is carried around. The first position is only its name. */
    static void speak(Level level, BlockPos name, BlockPos at, double reach, byte[] packed) {
        PacketDistributor.sendToPlayersNear((ServerLevel) level, null, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, reach, new SoundPayload(name, packed));
        short[] sound = null;
        for (MicrophoneBlockEntity microphone : ON.values()) {
            final double gain = microphone.getLevel() == level ? 1 - microphone.ear().distanceTo(Vec3.atCenterOf(at)) / reach : 0;
            if (gain <= 0) continue;
            if (sound == null) sound = SoundCard.unpack(packed);
            microphone.speaker(sound, gain);
        }
    }

    // ---------------------------------------------------------------- the sounds of the game

    public static void onSound(PlayLevelSoundEvent.AtPosition event) {
        heard(event, event.getPosition());
    }

    public static void onSound(PlayLevelSoundEvent.AtEntity event) {
        heard(event, event.getEntity().position());
    }

    private static void heard(PlayLevelSoundEvent event, Vec3 at) {
        // In a game for one player this is also called on the thread of the client, which must not touch the map.
        if (!event.getLevel().isClientSide && !ON.isEmpty() && event.getSound() != null) sound(event.getLevel(), at, event.getSound(), event.getNewVolume(), event.getNewPitch());
    }

    private static void sound(Level level, Vec3 at, Holder<SoundEvent> sound, float volume, float pitch) {
        for (MicrophoneBlockEntity microphone : ON.values()) {
            final double gain = gain(microphone, level, at, sound.value(), volume);
            if (gain > 0) microphone.hear(sound.value().getLocation(), gain, pitch);
        }
    }

    /** How loud it is there, by the rule of the game: it gets weaker evenly up to its range. */
    private static double gain(MicrophoneBlockEntity microphone, Level level, Vec3 at, SoundEvent sound, float volume) {
        return microphone.getLevel() == level ? Math.clamp(volume, 0, 1) * (1 - microphone.ear().distanceTo(at) / sound.getRange(volume)) : 0;
    }

    /** Broken blocks, explosions and jukeboxes only make a sound in the games of the players, so they are noticed in another way. */
    public static void onGameEvent(VanillaGameEvent event) {
        if (ON.isEmpty() || !(event.getLevel() instanceof ServerLevel level)) return;
        final Holder<GameEvent> what = event.getVanillaEvent();
        final Vec3 at = event.getEventPosition();
        final BlockState state = event.getContext().affectedState();
        if (what.is(GameEvent.EXPLODE.key())) sound(level, at, SoundEvents.GENERIC_EXPLODE, LOUD, 0.7F);
        else if (what.is(GameEvent.BLOCK_DESTROY.key()) && state != null) {
            final SoundType type = state.getSoundType(level, BlockPos.containing(at), event.getCause());
            sound(level, at, Holder.direct(type.getBreakSound()), (type.getVolume() + 1) / 2, type.getPitch() * 0.8F);
        } else if (what.is(GameEvent.JUKEBOX_STOP_PLAY.key())) {
            for (MicrophoneBlockEntity microphone : ON.values()) if (microphone.getLevel() == level) microphone.songOver(BlockPos.containing(at).asLong());
        } else if (what.is(GameEvent.JUKEBOX_PLAY.key()) && level.getBlockEntity(BlockPos.containing(at)) instanceof JukeboxBlockEntity box && box.getSongPlayer().getSong() != null) {
            final SoundEvent song = box.getSongPlayer().getSong().soundEvent().value();
            for (MicrophoneBlockEntity microphone : ON.values()) {
                final double gain = gain(microphone, level, at, song, LOUD);
                if (gain > 0) microphone.song(BlockPos.containing(at).asLong(), song.getLocation(), gain, box.getSongPlayer().getTicksSinceSongStarted());
            }
        }
    }
}
