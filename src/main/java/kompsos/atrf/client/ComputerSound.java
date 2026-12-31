package kompsos.atrf.client;

import kompsos.atrf.AtRf;
import kompsos.atrf.block.HeldLaptop;
import kompsos.atrf.net.SoundPayload;
import kompsos.atrf.vm.SoundCard;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.valueproviders.ConstantFloat;
import net.minecraft.world.entity.Entity;

import javax.sound.sampled.AudioFormat;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;

/** Plays what the sound card of a computer sends, tick by tick, from where the computer stands. */
public final class ComputerSound extends AbstractSoundInstance implements AudioStream, TickableSoundInstance {
    private static final Map<BlockPos, ComputerSound> PLAYING = new HashMap<>();
    private static final AudioFormat FORMAT = new AudioFormat(SoundCard.FINE, 16, 1, true, false);
    /** When more ticks than this wait, the oldest are skipped. After this many silent ticks the sound ends. */
    private static final int BEHIND = 8, SILENT = 40, LATE = 5;
    private static final int REACH = 24;

    private final ConcurrentLinkedQueue<short[]> ticks = new ConcurrentLinkedQueue<>();
    private final SoundCard.Unpacker unpacker = new SoundCard.Unpacker();
    private volatile int silent;
    private volatile boolean over;
    private int age;
    private final BlockPos name;
    /** How many ticks of sound have arrived, for the automatic check. */
    public static int heard;

    private ComputerSound(BlockPos pos) {
        super(AtRf.id("sound_card"), SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
        x = pos.getX() + 0.5;
        y = pos.getY() + 0.5;
        z = pos.getZ() + 0.5;
        volume = 1.2F;
        name = pos;
        tick();
    }

    /** A laptop in someone's hands moves around. */
    @Override
    public void tick() {
        if (!HeldLaptop.isName(name) || Minecraft.getInstance().level == null) return;
        final Entity carrier = Minecraft.getInstance().level.getEntity(name.getX());
        if (carrier == null) return;
        x = carrier.getX();
        y = carrier.getY() + 1;
        z = carrier.getZ();
    }

    @Override
    public boolean isStopped() {
        return false; // It ends with its stream.
    }

    static void play(SoundPayload p) {
        final Minecraft game = Minecraft.getInstance();
        heard++;
        ComputerSound sound = PLAYING.get(p.pos());
        final boolean stopped = sound != null && (sound.over || ++sound.age > LATE && !game.getSoundManager().isActive(sound));
        if (sound == null || stopped) {
            PLAYING.values().removeIf(old -> old.over);
            sound = new ComputerSound(p.pos());
            PLAYING.put(p.pos(), sound);
            sound.ticks.add(sound.unpacker.unpack(p.packed()));
            game.getSoundManager().play(sound);
            return;
        }
        sound.ticks.add(sound.unpacker.unpack(p.packed()));
        while (sound.ticks.size() > BEHIND) sound.ticks.poll();
    }

    static void forget() {
        PLAYING.clear();
    }

    @Override
    public WeighedSoundEvents resolve(SoundManager manager) {
        sound = new Sound(AtRf.id("sound_card"), ConstantFloat.of(1), ConstantFloat.of(1), 1, Sound.Type.FILE, true, false, REACH);
        return new WeighedSoundEvents(AtRf.id("sound_card"), null);
    }

    @Override
    public CompletableFuture<AudioStream> getStream(SoundBufferLibrary buffers, Sound sound, boolean looping) {
        return CompletableFuture.completedFuture(this);
    }

    // ---------------------------------------------------------------- on the thread of the sound engine

    @Override
    public AudioFormat getFormat() {
        return FORMAT;
    }

    /** Gives one tick at a time, so that the sound is never far behind. */
    @Override
    public ByteBuffer read(int size) {
        final short[] tick = ticks.poll();
        silent = tick == null ? silent + 1 : 0;
        if (silent > SILENT) {
            over = true;
            return null;
        }
        final ByteBuffer buffer = ByteBuffer.allocateDirect(SoundCard.FINE_TICK * 2).order(ByteOrder.nativeOrder());
        if (tick != null) for (int i = 0; i < Math.min(tick.length, SoundCard.FINE_TICK); i++) buffer.putShort(i * 2, tick[i]);
        return buffer;
    }

    @Override
    public void close() {
        over = true;
    }
}
