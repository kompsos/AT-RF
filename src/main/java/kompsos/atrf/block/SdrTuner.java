package kompsos.atrf.block;

import kompsos.atrf.radio.Air;
import kompsos.atrf.radio.Quality;
import kompsos.atrf.vm.RadioCard;
import kompsos.atrf.vm.SoundCard;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.Random;

/** A receiver without knobs that a computer tunes: the one on a USB cable, or a stick in the USB socket. */
abstract class SdrTuner implements RadioCard.Tuner {
    static final int LOWEST = 500, HIGHEST = 1_766_000;

    private final int widest;
    private final double reach;
    private final Quality quality;
    private int khz = 7000, span = 512, volume = 2;
    private Air.Mode mode = Air.Mode.AM;
    private double heard = -30;
    private final Random random = new Random();
    private final SoundCard.Packer speaker = new SoundCard.Packer();

    /**
     * @param widest how many kHz it shows at once at most
     * @param reach how many blocks away its sound is heard
     * @param quality how well it plays what it hears
     */
    SdrTuner(int widest, double reach, Quality quality) {
        this.quality = quality;
        this.widest = widest;
        this.reach = reach;
    }

    abstract Level level();

    /** Its antenna, or null. */
    abstract Air.Antenna aerial();

    /** It was tuned. */
    abstract void changed();

    /** What it hears in this tick, or null. The first position is the name of what the sound comes from, the second one where that is. */
    Air.Burst receive(long now, BlockPos name, BlockPos at, boolean aloud) {
        final Air.Antenna antenna = aerial();
        heard = -30;
        if (antenna == null) return null;
        final Air.Reception r = Air.WORLD.listen(now, antenna, khz, mode, AntennaBlockEntity::loss, random, quality);
        heard = r.strength();
        if (aloud && volume > 0 && heard > (mode == Air.Mode.FM ? 6 : Air.AUDIBLE)) {
            Microphones.speak(level(), name, at, reach, speaker.pack(quality, r.sound(), r.fine(), 0.8 * volume * volume / (RadioBlockEntity.MOST_VOLUME * RadioBlockEntity.MOST_VOLUME)));
        }
        return heard > 0 ? new Air.Burst(r.sound(), r.sender(), r.frames(), r.fine(), quality) : null;
    }

    @Override
    public int khz() {
        return khz;
    }

    @Override
    public Air.Mode mode() {
        return mode;
    }

    @Override
    public double strength() {
        return heard;
    }

    @Override
    public boolean canSend() {
        return false;
    }

    @Override
    public void tune(int to) {
        khz = Math.clamp(to, LOWEST, HIGHEST);
        changed();
    }

    @Override
    public void mode(Air.Mode to) {
        if (to != Air.Mode.TV) mode = to;
        changed();
    }

    @Override
    public int span() {
        return span;
    }

    @Override
    public void span(int to) {
        span = Math.clamp(Integer.highestOneBit(Math.max(1, to)), RadioBlockEntity.SCOPE, widest);
        changed();
    }

    @Override
    public void volume(int to) {
        volume = Math.clamp(to, 0, RadioBlockEntity.MOST_VOLUME);
        changed();
    }

    @Override
    public void pick(int near) {
        final Air.Antenna antenna = aerial();
        final var found = antenna == null ? List.<Air.Heard>of() : Air.WORLD.receive(level().getGameTime(), antenna, near, Math.max(3, span / 32), AntennaBlockEntity::loss);
        for (Air.Heard h : found) {
            if (h.what().burst() == null || h.strength() < Air.AUDIBLE) continue;
            tune(h.what().khz());
            mode(h.what().mode());
            return;
        }
        tune(near);
    }

    @Override
    public byte[] scope() {
        return GearBlockEntity.scope(level(), aerial(), khz, span, RadioBlockEntity.SCOPE, random);
    }

    @Override
    public String stations() {
        return GearBlockEntity.stations(level(), aerial(), khz, HIGHEST);
    }

    void save(CompoundTag tag) {
        tag.putInt("khz", khz);
        tag.putInt("span", span);
        tag.putInt("volume", volume);
        tag.putBoolean("fm", mode == Air.Mode.FM);
    }

    void load(CompoundTag tag) {
        if (!tag.contains("khz")) return;
        khz = Math.clamp(tag.getInt("khz"), LOWEST, HIGHEST);
        span = Math.clamp(tag.getInt("span"), RadioBlockEntity.SCOPE, widest);
        volume = Math.clamp(tag.getInt("volume"), 0, RadioBlockEntity.MOST_VOLUME);
        mode = tag.getBoolean("fm") ? Air.Mode.FM : Air.Mode.AM;
    }
}
