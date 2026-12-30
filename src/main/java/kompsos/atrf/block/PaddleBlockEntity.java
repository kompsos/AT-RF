package kompsos.atrf.block;

import kompsos.atrf.radio.Air;
import kompsos.atrf.radio.Morse;
import kompsos.atrf.radio.Tone;
import kompsos.atrf.vm.SoundCard;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** A key for Morse code with two paddles: dots on the left, dashes on the right. Redstone power holds a tone. */
public final class PaddleBlockEntity extends GearBlockEntity {
    /** Ticks. A dash is three dots long, and as much as a dot is quiet after each. */
    private static final int DOT = 2, LETTER = 10, WORD = 24, HANG = 20, REACH = 10, MOST_TEXT = 40;
    private static final double PITCH = 700;

    private final AudioLine out = new AudioLine();
    private final Tone tone = new Tone();
    private final SoundCard.Packer speaker = new SoundCard.Packer();
    private int left, sounds, quiet = HANG;
    private char waiting;
    private final StringBuilder letter = new StringBuilder(), text = new StringBuilder();
    private Player keyer;

    public PaddleBlockEntity(BlockPos pos, BlockState state) {
        super(pos, state);
    }

    @Override
    Air.Burst audioOut(long tick) {
        return out.at(tick - 1);
    }

    @Override
    boolean use(Player player, ItemStack stack, Vec3 point, boolean sneaking) {
        if (level.isClientSide) return true;
        waiting = 16 - point.x < 8 ? '.' : '-';
        keyer = player;
        return true;
    }

    @Override
    void serverTick(long now) {
        if (left == 0 && waiting != 0) {
            sounds = waiting == '.' ? DOT : DOT * 3;
            left = sounds + DOT;
            letter.append(waiting);
            waiting = 0;
            sound(SoundEvents.LEVER_CLICK, 0.1F, 2);
        }
        final boolean on = sounds > 0 || level.hasNeighborSignal(worldPosition);
        if (sounds > 0) sounds--;
        if (left > 0) left--;
        quiet = on ? 0 : Math.min(quiet + 1, WORD);
        if (quiet == LETTER && !letter.isEmpty()) read();
        if (quiet == WORD) text.setLength(0);
        // It stays on the air between the dots, as a radio would drop out otherwise.
        if (quiet >= HANG) return;
        final short[] samples = on ? tone.tick(PITCH) : new short[Tone.TICK];
        out.send(now, new Air.Burst(samples));
        if (on) Microphones.speak(level, worldPosition, REACH, speaker.pack(samples, 0.12));
    }

    /** Tells the player what the dots and dashes were. */
    private void read() {
        text.append(Morse.letter(letter.toString()));
        if (text.length() > MOST_TEXT) text.deleteCharAt(0);
        letter.setLength(0);
        if (keyer != null && !keyer.isRemoved()) say(keyer, "paddle.sent", text.toString());
    }
}
