package kompsos.atrf.block;

import kompsos.atrf.radio.Air;
import kompsos.atrf.vm.SoundCard;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Plays what comes in through its audio cable, farther than the small speaker of a radio. */
public final class SpeakerBlockEntity extends GearBlockEntity {
    private static final double REACH = 40;
    private static final int MOST = 5;

    private final SoundCard.Packer speaker = new SoundCard.Packer();
    private int volume = 3;

    public SpeakerBlockEntity(BlockPos pos, BlockState state) {
        super(pos, state);
    }

    @Override
    void serverTick(long now) {
        final Air.Burst burst = volume == 0 ? null : audioIn();
        if (burst != null) Microphones.speak(level, worldPosition, REACH, speaker.pack(burst.quality(), burst.sound(), burst.fine(), (double) volume * volume / (MOST * MOST)));
    }

    @Override
    boolean use(Player player, ItemStack stack, Vec3 point, boolean sneaking) {
        if (level.isClientSide) return true;
        volume = Math.floorMod(volume + (sneaking ? -1 : 1), MOST + 1);
        sound(SoundEvents.LEVER_CLICK, 0.3F, 1.1F + volume * 0.1F);
        say(player, "speaker.volume", volume);
        changed();
        return true;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("volume", volume);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("volume")) volume = Math.clamp(tag.getInt("volume"), 0, MOST);
    }
}
