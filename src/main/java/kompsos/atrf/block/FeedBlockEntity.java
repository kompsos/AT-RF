package kompsos.atrf.block;

import kompsos.atrf.radio.Air;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** What goes between a radio and its antenna: an amplifier, a tuner that makes a wrong antenna fit, or a switch for three antennas. */
public final class FeedBlockEntity extends GearBlockEntity {
    /** Decibels that the amplifier adds, which is ten times the power. */
    private static final double BOOST = 10;
    /** The tuner takes this many decibels, and makes the range of an antenna this many times wider at both ends. */
    private static final double COST = 1;
    private static final int WIDER = 4, CHOICES = 3;
    /** How many ticks the tubes of the amplifier need. */
    private static final int WARM = 200;

    private boolean on;
    private int choice;
    private boolean busy;
    private long last = -100;
    /** How badly the antenna fits, in tenths. */
    private int swr = 10;
    /** Ticks since it was switched on, until its tubes are warm. */
    private int warm;

    // Client
    public float needle, lastNeedle;

    public FeedBlockEntity(BlockPos pos, BlockState state) {
        super(pos, state);
    }

    public boolean on() {
        return on;
    }

    public int choice() {
        return choice;
    }

    /** Whether its tubes are hot, or it has none. */
    public boolean warm() {
        return gear != Gear.AMETHYTRON_AMPLIFIER || warm >= WARM;
    }

    /** Whether a radio sends through it. */
    public boolean busy() {
        return busy;
    }

    /** Where the cable goes on, for one that came from there. */
    BlockPos next(BlockPos from) {
        final List<BlockPos> others = new ArrayList<>();
        for (BlockPos cable : cables) if (cable != null && !Spot.same(cable, from)) others.add(cable);
        final int at = gear == Gear.AMETHYTRON_SWITCH ? choice : 0;
        return at < others.size() ? others.get(at) : null;
    }

    double boost() {
        return gear == Gear.AMETHYTRON_AMPLIFIER && on && warm() ? BOOST : 0;
    }

    Air.Antenna match(Air.Antenna a) {
        final Air.Pattern p = a.pattern();
        if (gear != Gear.AMETHYTRON_TUNER || !on || p == null) return a;
        return new Air.Antenna(a.world(), a.x(), a.y(), a.z(), a.gain() - COST, a.yaw(), new Air.Pattern(p.gain(), p.low() / WIDER, p.high() * WIDER, p.half(), p.least(), p.twoSided()), a.cable());
    }

    void sent(long now, double swr) {
        last = now;
        final int tenths = (int) Math.round(swr * 10);
        if (gear != Gear.AMETHYTRON_TUNER || Math.abs(tenths - this.swr) < 2) return;
        this.swr = tenths;
        changed();
    }

    @Override
    void serverTick(long now) {
        if (!on) warm = Math.max(0, warm - 1);
        else if (warm < WARM && ++warm == WARM) changed();
        if (now - last < 10 == busy) return;
        busy = !busy;
        changed();
    }

    @Override
    void clientTick() {
        lastNeedle = needle;
        needle += ((!busy ? 0 : gear == Gear.AMETHYTRON_TUNER ? 0.15F + 0.75F * (float) Math.log10(swr / 10.0) : on && warm() ? 0.8F : 0.25F) - needle) * 0.35F;
    }

    @Override
    boolean use(Player player, ItemStack stack, Vec3 point, boolean sneaking) {
        if (level.isClientSide) return true;
        if (gear == Gear.AMETHYTRON_SWITCH) {
            choice = Math.floorMod(choice + (sneaking ? -1 : 1), CHOICES);
            say(player, "feed.choice", choice + 1);
        } else {
            on = !on;
            say(player, "feed." + (gear == Gear.AMETHYTRON_TUNER ? "tuner." : "amplifier.") + (!on ? "off" : warm() ? "on" : "warming"));
        }
        sound(SoundEvents.LEVER_CLICK, 0.4F, on ? 1.4F : 1.1F);
        changed();
        return true;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putBoolean("on", on);
        tag.putInt("choice", choice);
        tag.putInt("warm", warm);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        on = tag.getBoolean("on");
        choice = Math.clamp(tag.getInt("choice"), 0, CHOICES - 1);
        warm = tag.contains("warm") ? tag.getInt("warm") : on ? WARM : 0;
        busy = tag.getBoolean("busy");
        swr = Math.clamp(tag.getInt("swr"), 10, 100);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        final CompoundTag tag = super.getUpdateTag(registries);
        tag.putBoolean("busy", busy);
        tag.putInt("swr", swr);
        return tag;
    }
}
