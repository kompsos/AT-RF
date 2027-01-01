package kompsos.atrf.block;

import kompsos.atrf.AtRf;
import kompsos.atrf.net.GearPayload;
import kompsos.atrf.radio.Air;
import kompsos.atrf.radio.Broadcast;
import kompsos.atrf.radio.Frame;
import kompsos.atrf.radio.Quality;
import kompsos.atrf.radio.Tv;
import kompsos.atrf.vm.SoundCard;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Locale;
import java.util.Random;

/**
 * A television, see {@link TvSet}. Channel 0 shows what is plugged into its video sockets. What it receives comes out of them for
 * others. Portable ones have an antenna of their own instead, and some of them play the radio too.
 */
public final class TelevisionBlockEntity extends GearBlockEntity {
    private static final int MOST_VOLUME = 5;
    /** How far its picture is seen, and the gain of a telescopic antenna. */
    private static final double SEEN = 40, WHIP = -6;
    private static final int LOWEST = 540, HIGHEST = 1700, STEP = 10;

    /** What it is switched to. */
    public enum Band {TV, FM, AM}
    /** Ticks between two pictures, and after how many everybody gets one again. */
    private static final int PACE = 2, AGAIN = 40;

    public final TvSet set;
    private final Deck deck;
    private boolean on;
    private int channel = 7, volume = 2, station = 98_100, medium = 1000;
    private Band band = Band.TV;
    private Air.Show show = new Air.Show(null, -30, 60);
    private Frame sent;
    private double sentStrength;
    private String sentLabel = "";
    private long last;
    private final Random random = new Random();
    private final SoundCard.Packer speaker = new SoundCard.Packer();

    // Client
    public Air.Show seen = show;
    /** What the video recorder writes on the picture. */
    public String deckLabel = "";
    /** When the channel or volume last changed, in ticks of this set. */
    public int ticks, changedAt = -1000, onAt = -1000, deckAt = -1000;

    public TelevisionBlockEntity(BlockPos pos, BlockState state) {
        super(pos, state);
        set = TvSet.of(gear);
        deck = set.deck() ? new Deck() : null;
    }

    /** The video recorder, or null. */
    public Deck deck() {
        return deck;
    }

    public Band band() {
        return band;
    }

    /** Whether there is a picture on the glass. */
    public boolean shows() {
        return on && band == Band.TV;
    }

    /** What the radio in it is tuned to. */
    public int khz() {
        return band == Band.AM ? medium : station;
    }

    /** Where the hand of the dial is, from 0 to 1. */
    public double dial() {
        return switch (band) {
            case FM -> (station - 88_000) / 20_000.0;
            case AM -> Math.log((double) medium / LOWEST) / Math.log((double) HIGHEST / LOWEST);
            case TV -> channel < 7 ? (channel - 2) / 4.0 : channel < 14 ? (channel - 7) / 6.0 : (channel - 14) / 55.0;
        };
    }

    public boolean on() {
        return on;
    }

    /** 0 for the video sockets. */
    public int channel() {
        return channel;
    }

    public int volume() {
        return volume;
    }

    public Air.Show show() {
        return show;
    }

    @Override
    Frame videoOut() {
        return on && (deck != null && deck.mode() == Deck.Mode.PLAY || channel > 0 && show.strength() > Air.AUDIBLE) ? show.frame() : null;
    }

    @Override
    void serverTick(long now) {
        if (!on) return;
        final Air.Antenna own = channel == 0 && band == Band.TV ? null : set.portable() ? aerial() : ears();
        final Vec3 at = worldPosition.getCenter();
        final Air.Antenna antenna = own != null || channel == 0 && band == Band.TV ? own : new Air.Antenna(level, at.x, at.y, at.z, WHIP, Double.NaN);
        if (band != Band.TV) {
            radio(now, antenna);
            return;
        }
        final MinecraftServer server = level.getServer();
        if (deck != null && deck.wind(server)) changed();
        final boolean played = deck != null && deck.mode() == Deck.Mode.PLAY, plays = deck != null && deck.plays(server);
        if (played && !plays) changed(); // The recording has ended.
        final short[] sound;
        if (plays) {
            show = deck.show();
            sound = deck.sound();
        } else if (channel == 0) {
            final Frame in = videoIn();
            show = new Air.Show(in, in == null ? -30 : 60, 60);
            sound = null;
        } else {
            show = Air.WORLD.watch(now, antenna, Tv.khz(channel), AntennaBlockEntity::loss);
            final Air.Reception heard = volume == 0 && !records() ? null : Air.WORLD.listen(now, antenna, Tv.khz(channel) + Tv.SOUND, Air.Mode.FM, AntennaBlockEntity::loss, random);
            sound = heard != null && heard.strength() > Air.AUDIBLE ? heard.sound() : null;
        }
        if (sound != null && volume > 0) Microphones.speak(level, worldPosition, set.reach, speaker.pack(sound, 0.8 * volume * volume / (MOST_VOLUME * MOST_VOLUME)));
        if (records() && !deck.record(server, show, sound)) {
            deck.stop(server);
            changed();
        }
        if (deck != null && deck.mode() != Deck.Mode.STOP && now % 20 == 0) setChanged();
        final String label = deck == null ? "" : deck.label();
        final boolean other = show.frame() != sent, fades = Math.abs(show.strength() - sentStrength) > 1.5 || !label.equals(sentLabel);
        if (now - last < (other || fades ? PACE : AGAIN)) return;
        // The picture itself stays the same when only the noise changes.
        final CompoundTag tag = new CompoundTag();
        if (show.frame() == null) tag.putBoolean("empty", true);
        else if (other || now - last >= AGAIN) tag.putByteArray("frame", show.frame().packed());
        tag.putDouble("strength", show.strength());
        tag.putDouble("clash", show.clash());
        if (deck != null) tag.putString("label", label);
        last = now;
        sent = show.frame();
        sentStrength = show.strength();
        sentLabel = label;
        PacketDistributor.sendToPlayersNear((ServerLevel) level, null, worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5, SEEN, new GearPayload(worldPosition, tag));
    }

    private boolean records() {
        return deck != null && deck.mode() == Deck.Mode.REC;
    }

    private void radio(long now, Air.Antenna antenna) {
        if (volume == 0) return;
        final boolean fm = band == Band.FM;
        final Quality quality = fm ? Quality.CLEAR : Quality.ROUGH;
        final Air.Reception heard = Air.WORLD.listen(now, antenna, khz(), fm ? Air.Mode.WFM : Air.Mode.AM, AntennaBlockEntity::loss, random, quality);
        Microphones.speak(level, worldPosition, set.reach, speaker.pack(quality, heard.sound(), heard.fine(), (heard.strength() > 0 ? 0.8 : 0.2) * volume * volume / (MOST_VOLUME * MOST_VOLUME)));
    }

    @Override
    public void hear(CompoundTag tag) {
        final String label = tag.getString("label");
        if (!label.startsWith(deckLabel.substring(0, Math.max(0, deckLabel.indexOf(' ')))) || deckLabel.isEmpty()) deckAt = ticks;
        deckLabel = label;
        Frame frame = tag.contains("empty") ? null : seen.frame();
        if (tag.contains("frame")) frame = Frame.unpack(tag.getByteArray("frame"));
        seen = new Air.Show(frame, tag.getDouble("strength"), tag.getDouble("clash"));
    }

    @Override
    void clientTick() {
        ticks++;
    }

    // ---------------------------------------------------------------- the front

    @Override
    boolean use(Player player, ItemStack stack, Vec3 point, boolean sneaking) {
        if (sneaking) return false;
        if (level.isClientSide) return true;
        final TvSet.Button button = point.z > front() + 1.5 ? null : set.button(16 - point.x, point.y);
        if (deck != null && stack.is(AtRf.TAPE_ITEM) && (button == null || deck.tape().isEmpty())) { // The buttons also work with another cassette in the hand.
            insert(player, stack);
            return true;
        }
        if (button == null) act(player, "power", 0); // Anywhere else switches it on and off.
        else act(player, button.what(), button.value());
        return true;
    }

    private void insert(Player player, ItemStack stack) {
        if (!deck.tape().isEmpty()) {
            say(player, "tape.inside");
            return;
        }
        deck.insert(stack.copyWithCount(1));
        if (stack.has(AtRf.TAPE)) stack.shrink(1); // Also in creative, so that no two are the same tape.
        else stack.consume(1, player);
        on = true;
        sound(SoundEvents.IRON_TRAPDOOR_CLOSE, 0.3F, 1.6F);
        refresh();
    }

    @Override
    public void act(Player player, CompoundTag tag) {
        act(player, tag.getString("do"), tag.getInt("value"));
    }

    /** What a button does. Channels and volume go up or down by the value. */
    private void act(Player player, String what, int value) {
        final int step = value < 0 ? -1 : 1;
        switch (what) {
            case "power" -> {
                on = !on;
                if (!on && deck != null) deck.stop(level.getServer());
            }
            case "channel" -> {
                if (records()) { // It would be on the tape.
                    say(player, "tape.records");
                    return;
                }
                if (deck != null && deck.mode() == Deck.Mode.PLAY) deck.stop(level.getServer());
                tune(step);
            }
            case "band" -> {
                if (!set.portable()) return;
                if (band == Band.FM) band = Band.AM;
                else if (band == Band.AM) {
                    band = Band.TV;
                    channel = Tv.FIRST;
                } else if (channel < 7) channel = 7;
                else if (channel < 14) channel = 14;
                else if (set.radio) band = Band.FM;
                else channel = Tv.FIRST;
            }
            case "volume" -> volume = Math.clamp(volume + step, 0, MOST_VOLUME);
            case "stop", "play", "rec", "rew", "ff" -> {
                if (deck == null) return;
                on = true;
                final String wrong = deck.press(level.getServer(), Deck.Mode.valueOf(what.toUpperCase(Locale.ROOT)));
                if (wrong != null) say(player, "tape." + wrong);
            }
            case "eject" -> {
                if (deck == null) return;
                if (deck.tape().isEmpty()) {
                    say(player, "tape.none");
                    return;
                }
                final ItemStack out = deck.eject(level.getServer());
                if (!player.addItem(out)) player.drop(out, false);
            }
            default -> {
                return;
            }
        }
        if (set.portable()) tell(player, what); // Others write it on the picture.
        sound(SoundEvents.LEVER_CLICK, 0.3F, on ? 1.5F : 1.2F);
        refresh();
    }

    private void tune(int step) {
        switch (band) {
            case FM -> station = Broadcast.next(station, step);
            case AM -> medium = Math.clamp(medium + step * STEP, LOWEST, HIGHEST);
            case TV -> { // The video sockets come between the last channel and the first.
                final int next = channel == 0 ? step < 0 ? Tv.LAST : Tv.FIRST : channel + step;
                channel = next >= Tv.FIRST && next <= Tv.LAST ? next : !set.portable() ? 0 : next < Tv.FIRST ? Tv.LAST : Tv.FIRST;
            }
        }
    }

    private void tell(Player player, String what) {
        if (what.equals("volume")) say(player, "boombox.volume", volume);
        else if (!on) say(player, "transmitter.off");
        else if (band == Band.FM) say(player, "broadcast.tuned", Broadcast.name(station));
        else if (band == Band.AM) say(player, "radio.tuned", medium);
        else say(player, "tv.channel", channel);
    }

    /** Everybody near gets the whole picture again. */
    private void refresh() {
        sent = null;
        last = 0;
        changed();
    }

    @Override
    void spill() {
        if (deck != null && !level.isClientSide && !deck.tape().isEmpty()) Block.popResource(level, worldPosition, deck.eject(level.getServer()));
    }

    // ---------------------------------------------------------------- saving

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putBoolean("on", on);
        tag.putInt("channel", channel);
        tag.putInt("volume", volume);
        if (deck != null) deck.save(tag, registries);
        if (!set.radio) return;
        tag.putInt("band", band.ordinal());
        tag.putInt("station", station);
        tag.putInt("medium", medium);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (!tag.contains("channel")) return;
        final boolean was = on;
        final int before = channel * 10 + volume;
        if (deck != null) deck.load(tag, registries);
        if (set.radio && tag.contains("band")) {
            band = Band.values()[Math.clamp(tag.getInt("band"), 0, 2)];
            station = Broadcast.fit(tag.getInt("station"));
            medium = Math.clamp(tag.getInt("medium"), LOWEST, HIGHEST);
        }
        on = tag.getBoolean("on");
        channel = Math.clamp(tag.getInt("channel"), set.portable() ? Tv.FIRST : 0, Tv.LAST);
        volume = Math.clamp(tag.getInt("volume"), 0, MOST_VOLUME);
        if (on && !was) onAt = changedAt = ticks;
        if (before != channel * 10 + volume) changedAt = ticks;
        if (!on) seen = new Air.Show(null, -30, 60);
    }
}
