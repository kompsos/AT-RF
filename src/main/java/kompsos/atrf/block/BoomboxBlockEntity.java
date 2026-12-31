package kompsos.atrf.block;

import kompsos.atrf.radio.Air;
import kompsos.atrf.radio.Broadcast;
import kompsos.atrf.radio.Quality;
import kompsos.atrf.vm.SoundCard;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.Random;

/** A radio for FM stations and medium wave with an antenna of its own. It needs no cables and is heard far. */
public final class BoomboxBlockEntity extends GearBlockEntity {
    private static final double REACH = 32, ANTENNA = -6, HISS = 0.25;
    private static final int LOWEST = 540, HIGHEST = 1700, STEP = 10;

    private boolean on, fm = true;
    private int station = 98_100, medium = 1000, volume = 3;
    private final Random random = new Random();
    private final SoundCard.Packer speaker = new SoundCard.Packer();

    public BoomboxBlockEntity(BlockPos pos, BlockState state) {
        super(pos, state);
    }

    public boolean on() {
        return on;
    }

    public boolean fm() {
        return fm;
    }

    public int khz() {
        return fm ? station : medium;
    }

    /** Where the hand of the dial is, from 0 to 1. */
    public double dial() {
        return fm ? (station - 88_000) / 20_000.0 : Math.log((double) medium / LOWEST) / Math.log((double) HIGHEST / LOWEST);
    }

    @Override
    void serverTick(long now) {
        if (!on || volume == 0) return;
        final Vec3 at = worldPosition.getCenter();
        final Quality quality = fm ? Quality.CLEAR : Quality.ROUGH;
        final Air.Reception heard = Air.WORLD.listen(now, new Air.Antenna(level, at.x, at.y, at.z, ANTENNA, Double.NaN), khz(), fm ? Air.Mode.WFM : Air.Mode.AM, AntennaBlockEntity::loss, random, quality);
        final double loud = heard.strength() > 0 ? 1 : HISS;
        Microphones.speak(level, worldPosition, REACH, speaker.pack(quality, heard.sound(), heard.fine(), loud * volume * volume / (RadioBlockEntity.MOST_VOLUME * RadioBlockEntity.MOST_VOLUME)));
    }

    @Override
    boolean use(Player player, ItemStack stack, Vec3 point, boolean sneaking) {
        if (level.isClientSide) return true;
        final double x = 16 - point.x;
        final boolean top = point.y > 5.6 && point.y < 7.9;
        if (top && x > 12) {
            final int steps = (x > 13.3 ? 1 : -1) * (sneaking ? 10 : 1);
            if (fm) station = Broadcast.next(station, steps);
            else medium = Math.clamp(medium + steps * STEP, LOWEST, HIGHEST);
            tuned(player);
        } else if (top && x > 10.1) {
            volume = Math.floorMod(volume + (sneaking ? -1 : 1), RadioBlockEntity.MOST_VOLUME + 1);
            say(player, "boombox.volume", volume);
        } else if (top && x > 2.8 && x < 4.7) {
            fm = !fm;
            tuned(player);
        } else {
            on = !on;
            if (on) tuned(player);
            else say(player, "transmitter.off");
        }
        sound(SoundEvents.LEVER_CLICK, 0.4F, on ? 1.4F : 1.1F);
        changed();
        return true;
    }

    private void tuned(Player player) {
        if (fm) say(player, "broadcast.tuned", Broadcast.name(station));
        else say(player, "radio.tuned", medium);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putBoolean("on", on);
        tag.putBoolean("fm", fm);
        tag.putInt("station", station);
        tag.putInt("medium", medium);
        tag.putInt("volume", volume);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (!tag.contains("station")) return;
        on = tag.getBoolean("on");
        fm = tag.getBoolean("fm");
        station = Broadcast.fit(tag.getInt("station"));
        medium = Math.clamp(tag.getInt("medium"), LOWEST, HIGHEST);
        volume = Math.clamp(tag.getInt("volume"), 0, RadioBlockEntity.MOST_VOLUME);
    }
}
