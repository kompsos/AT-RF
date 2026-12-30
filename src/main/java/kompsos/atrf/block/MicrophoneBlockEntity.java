package kompsos.atrf.block;

import kompsos.atrf.net.HearPayload;
import kompsos.atrf.radio.Air;
import kompsos.atrf.radio.Tone;
import kompsos.atrf.vm.SoundCard;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Picks up the sounds of the game around it and puts them into its audio cable. {@link Microphones} tells it about them.
 * The game of the nearest player turns names of sounds into samples, because a server has no sound files.
 */
public final class MicrophoneBlockEntity extends GearBlockEntity {
    /** It gives nothing after this many quiet ticks, so that a radio stops sending. A peak below the limit is quiet. */
    private static final int HANG = 30, QUIET = 80;
    /** Ticks that wait before the first one is played, and the most that may. */
    private static final int AHEAD = 2, BEHIND = 12;
    /** New sounds in one tick, and how long a jukebox is taken to play on without a sign of it. */
    private static final int MOST = 16, SIGN = 30;

    private static int next;

    final int id = ++next;
    private final AudioLine out = new AudioLine();
    private final ArrayDeque<short[]> waiting = new ArrayDeque<>();
    private final Map<Long, Long> songs = new HashMap<>();
    private double[] speakers = new double[Tone.TICK];
    private UUID listener;
    private boolean on = true, live, playing;
    private int quiet = HANG, asked;

    public MicrophoneBlockEntity(BlockPos pos, BlockState state) {
        super(pos, state);
    }

    public boolean on() {
        return on;
    }

    /** Whether it hears something now. */
    public boolean live() {
        return live;
    }

    public void turn(boolean on) {
        this.on = on;
        changed();
    }

    Vec3 ear() {
        return Vec3.atLowerCornerOf(worldPosition).add(0.5, 0.5, 0.5);
    }

    @Override
    Air.Burst audioOut(long tick) {
        return out.at(tick - 1);
    }

    @Override
    void serverTick(long now) {
        asked = 0;
        if (!on || !wired(CableItem.Kind.AUDIO)) {
            if (Microphones.remove(this)) rest();
            show(false);
            return;
        }
        Microphones.add(this);
        for (final Iterator<Map.Entry<Long, Long>> all = songs.entrySet().iterator(); all.hasNext(); ) {
            final var song = all.next();
            if (now - song.getValue() <= SIGN) continue;
            tell(song.getKey(), "", 0, 1, 0);
            all.remove();
        }
        if (waiting.size() >= AHEAD) playing = true;
        final short[] game = playing ? waiting.poll() : null;
        if (game == null) playing = false;
        final short[] sound = new short[Tone.TICK];
        int peak = 0;
        for (int i = 0; i < sound.length; i++) {
            sound[i] = (short) Math.clamp(speakers[i] + (game == null ? 0 : game[i]), -32000, 32000);
            peak = Math.max(peak, Math.abs(sound[i]));
        }
        speakers = new double[Tone.TICK];
        quiet = peak < QUIET ? Math.min(quiet + 1, HANG) : 0;
        if (quiet < HANG) out.send(now, new Air.Burst(sound));
        show(quiet < HANG);
    }

    private void show(boolean live) {
        if (this.live == live) return;
        this.live = live;
        changed();
    }

    private void rest() {
        tell(0, "", 0, 1, 0);
        songs.clear();
        waiting.clear();
        listener = null;
        playing = false;
        quiet = HANG;
        speakers = new double[Tone.TICK];
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        if (level instanceof ServerLevel && Microphones.remove(this)) rest();
    }

    // ---------------------------------------------------------------- what Microphones brings

    /** A sound of the game. */
    void hear(ResourceLocation sound, double gain, float pitch) {
        if (asked++ < MOST) tell(0, sound.toString(), (float) gain, pitch, 0);
    }

    /** A jukebox plays on. This comes once in a second. */
    void song(long at, ResourceLocation sound, double gain, long since) {
        listener(); // A new one has to hear about it first.
        if (songs.put(at, level.getGameTime()) == null) tell(at, sound.toString(), (float) gain, 1, (int) Math.min(since, 72_000));
    }

    void songOver(long at) {
        if (songs.remove(at) != null) tell(at, "", 0, 1, 0);
    }

    /** One tick from a speaker of this mod. */
    void speaker(short[] sound, double gain) {
        for (int i = 0; i < speakers.length; i++) speakers[i] += sound[Math.min(i * 2, sound.length - 1)] * gain;
    }

    /** What a player's game made of it. Only the one that was asked may answer. */
    void take(ServerPlayer player, byte[] packed) {
        if (!player.getUUID().equals(listener) || packed.length != 3 + SoundCard.TICK / 2 || waiting.size() >= BEHIND) return;
        final short[] twice = SoundCard.unpack(packed), sound = new short[Tone.TICK];
        for (int i = 0; i < sound.length; i++) sound[i] = twice[i * 2];
        waiting.add(sound);
    }

    private void tell(long key, String sound, float gain, float pitch, int skip) {
        final ServerPlayer player = sound.isEmpty() ? online() : listener();
        if (player != null) PacketDistributor.sendToPlayer(player, new HearPayload(id, key, sound, gain, pitch, skip));
    }

    private ServerPlayer online() {
        return listener == null ? null : level.getServer().getPlayerList().getPlayer(listener);
    }

    /** The player whose game does the work: the nearest, and the same one until they leave. */
    private ServerPlayer listener() {
        ServerPlayer player = online();
        if (player != null) return player;
        songs.clear();
        waiting.clear();
        double best = Double.MAX_VALUE;
        for (ServerPlayer other : level.getServer().getPlayerList().getPlayers()) {
            final double far = other.level() == level ? other.distanceToSqr(ear()) : Double.MAX_VALUE / 2;
            if (far >= best) continue;
            best = far;
            player = other;
        }
        listener = player == null ? null : player.getUUID();
        return player;
    }

    // ---------------------------------------------------------------- players

    @Override
    boolean use(Player player, ItemStack stack, Vec3 point, boolean sneaking) {
        if (level.isClientSide) return true;
        turn(!on);
        sound(SoundEvents.LEVER_CLICK, 0.3F, on ? 1.6F : 1.3F);
        say(player, "microphone." + (!on ? "off" : wired(CableItem.Kind.AUDIO) ? "on" : "no_cable"));
        return true;
    }

    // ---------------------------------------------------------------- saving

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putBoolean("off", !on);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        on = !tag.getBoolean("off");
        live = tag.getBoolean("live");
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        final CompoundTag tag = super.getUpdateTag(registries);
        tag.putBoolean("live", live);
        return tag;
    }
}
