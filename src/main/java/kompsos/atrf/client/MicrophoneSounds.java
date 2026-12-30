package kompsos.atrf.client;

import com.mojang.logging.LogUtils;
import kompsos.atrf.net.HearPayload;
import kompsos.atrf.net.HeardPayload;
import kompsos.atrf.radio.Tone;
import kompsos.atrf.vm.SoundCard;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.sounds.JOrbisAudioStream;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Works out for the server what a microphone in the world hears of the sounds of the game.
 * It only ever reads the sound files of the game and of resource packs, never a real microphone.
 */
public final class MicrophoneSounds {
    private static final Minecraft GAME = Minecraft.getInstance();
    private static final int VOICES = 32, MICROPHONES = 16;
    /** The most samples that are kept, 25 minutes. The longest unused go first. */
    private static final int KEPT = Tone.RATE * 60 * 25;

    private static final Map<Integer, Ear> EARS = new HashMap<>();
    private static final LinkedHashMap<ResourceLocation, CompletableFuture<short[]>> FILES = new LinkedHashMap<>(16, 0.75F, true);
    private static final RandomSource RANDOM = RandomSource.create();

    private MicrophoneSounds() {}

    private static final class Voice {
        long key;
        CompletableFuture<short[]> file;
        double at, step, gain;
    }

    private static final class Ear {
        final List<Voice> voices = new ArrayList<>();
        final SoundCard.Packer packer = new SoundCard.Packer();
    }

    static void hear(HearPayload p) {
        if (p.sound().isEmpty()) {
            final Ear ear = EARS.get(p.microphone());
            if (ear != null) ear.voices.removeIf(voice -> p.key() == 0 || voice.key == p.key());
            return;
        }
        final ResourceLocation name = ResourceLocation.tryParse(p.sound());
        final WeighedSoundEvents event = name == null ? null : GAME.getSoundManager().getSoundEvent(name);
        if (event == null || !EARS.containsKey(p.microphone()) && EARS.size() >= MICROPHONES) return;
        final Sound sound = event.getSound(RANDOM);
        if (sound == SoundManager.EMPTY_SOUND || sound == SoundManager.INTENTIONALLY_EMPTY_SOUND) return;
        final Ear ear = EARS.computeIfAbsent(p.microphone(), id -> new Ear());
        if (ear.voices.size() >= VOICES) return;
        final Voice voice = new Voice();
        voice.key = p.key();
        voice.step = Mth.clamp(p.pitch() * sound.getPitch().sample(RANDOM), 0.5F, 2);
        voice.gain = Mth.clamp(p.gain(), 0, 1) * sound.getVolume().sample(RANDOM);
        voice.at = Math.max(0, p.skip()) * (double) Tone.TICK;
        voice.file = file(sound.getPath());
        ear.voices.add(voice);
    }

    private static CompletableFuture<short[]> file(ResourceLocation path) {
        final CompletableFuture<short[]> known = FILES.get(path);
        if (known != null) return known;
        long kept = 0;
        for (var file : FILES.values()) kept += file.isDone() ? file.join().length : 0;
        for (final var all = FILES.values().iterator(); kept > KEPT && all.hasNext(); ) {
            final var file = all.next();
            if (!file.isDone()) continue;
            kept -= file.join().length;
            all.remove();
        }
        final CompletableFuture<short[]> file = CompletableFuture.supplyAsync(() -> read(path), Util.ioPool());
        FILES.put(path, file);
        return file;
    }

    /** A sound file with one channel at the rate of the radios. */
    private static short[] read(ResourceLocation path) {
        try (JOrbisAudioStream in = new JOrbisAudioStream(GAME.getResourceManager().open(path))) {
            final int channels = in.getFormat().getChannels();
            final double step = Tone.RATE / (double) in.getFormat().getSampleRate();
            final var out = new Object() {
                short[] samples = new short[Tone.RATE];
                int size, count, channel;
                double sum, at;

                /** Takes the mean of all that falls into one sample, which also keeps out what is too high for the rate. */
                void take(float value) {
                    sum += value;
                    count++;
                    if (++channel < channels) return;
                    channel = 0;
                    at += step;
                    if (at < 1) return;
                    final short sample = (short) Mth.clamp(sum / count * 32000, -32000, 32000);
                    for (; at >= 1; at--) {
                        if (size == samples.length) samples = Arrays.copyOf(samples, size * 2);
                        samples[size++] = sample;
                    }
                    sum = 0;
                    count = 0;
                }
            };
            while (out.size < KEPT && in.readChunk(out::take)) ;
            return Arrays.copyOf(out.samples, out.size);
        } catch (Exception e) {
            LogUtils.getLogger().warn("A microphone can't use the sound {}", path, e);
            return new short[0];
        }
    }

    static void onTick(ClientTickEvent.Post event) {
        if (EARS.isEmpty() || GAME.isPaused()) return;
        if (GAME.getConnection() == null) {
            forget();
            return;
        }
        EARS.values().removeIf(ear -> ear.voices.isEmpty());
        EARS.forEach((id, ear) -> {
            final double[] sum = new double[Tone.TICK];
            boolean any = false;
            for (final var all = ear.voices.iterator(); all.hasNext(); ) {
                final Voice voice = all.next();
                if (!voice.file.isDone()) continue;
                any = true;
                final short[] samples = voice.file.join();
                for (int i = 0; i < sum.length && voice.at < samples.length - 1; i++, voice.at += voice.step) {
                    final int at = (int) voice.at;
                    sum[i] += Mth.lerp(voice.at - at, samples[at], samples[at + 1]) * voice.gain;
                }
                if (voice.at >= samples.length - 1) all.remove();
            }
            if (!any) return;
            final short[] tick = new short[sum.length];
            for (int i = 0; i < tick.length; i++) tick[i] = (short) Mth.clamp(sum[i], -32000, 32000);
            PacketDistributor.sendToServer(new HeardPayload(id, ear.packer.pack(tick, 1)));
        });
    }

    static void forget() {
        EARS.clear();
        FILES.clear();
    }
}
