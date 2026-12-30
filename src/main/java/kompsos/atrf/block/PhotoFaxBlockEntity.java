package kompsos.atrf.block;

import kompsos.atrf.AtRf;
import kompsos.atrf.radio.Air;
import kompsos.atrf.radio.Picture;
import kompsos.atrf.radio.SlowScan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Scans a photo and sends it as sound, and prints every photo it hears. */
public final class PhotoFaxBlockEntity extends GearBlockEntity {
    private static final int MOST_PRINTS = 16;

    /** What lies on the glass, and what came in. */
    private ItemStack photo = ItemStack.EMPTY;
    private final List<ItemStack> prints = new ArrayList<>();
    private SlowScan.Sender sender;
    private final SlowScan.Receiver receiver = new SlowScan.Receiver();
    private final AudioLine out = new AudioLine();
    private int done, shown;

    // Client
    public float bar, lastBar;

    public PhotoFaxBlockEntity(BlockPos pos, BlockState state) {
        super(pos, state);
    }

    public ItemStack photo() {
        return photo;
    }

    /** The newest print, or nothing. */
    public ItemStack print() {
        return prints.isEmpty() ? ItemStack.EMPTY : prints.getLast();
    }

    /** From 1 to 100 while it sends, and from -1 to -100 while a photo comes in. */
    public int done() {
        return done;
    }

    @Override
    Air.Burst audioOut(long tick) {
        return out.at(tick - 1);
    }

    @Override
    void serverTick(long now) {
        final short[] sound = sender == null ? null : sender.tick();
        if (sound != null) out.send(now, new Air.Burst(sound));
        else sender = null;
        final Air.Burst heard = audioIn();
        if (heard != null && heard.sender() == null && sender == null) {
            if (receiver.hear(heard.sound()) && prints.size() < MOST_PRINTS) {
                prints.add(PhotoItem.of(Photos.save(level.getServer(), receiver.picture())));
                sound(SoundEvents.BOOK_PAGE_TURN, 0.9F, 0.9F);
                changed();
            }
        } else if (heard == null && receiver.line() >= 0 && sender == null) receiver.hear(new short[kompsos.atrf.radio.Tone.TICK]);
        done = sender != null ? 1 + (int) (sender.done() * 99) : receiver.line() >= 0 ? -1 - receiver.line() * 99 / Picture.HEIGHT : 0;
        if (done != shown && (done == 0 || shown == 0 || now % 10 == 0)) {
            shown = done;
            changed();
        }
        if (done != 0 && now % 12 == 0) sound(SoundEvents.PISTON_EXTEND, 0.06F, 1.9F);
    }

    @Override
    boolean use(Player player, ItemStack stack, Vec3 point, boolean sneaking) {
        if (level.isClientSide) return true;
        if (stack.has(AtRf.PHOTO)) {
            if (!photo.isEmpty()) give(player, photo);
            photo = stack.split(1);
            start(player);
        } else if (!prints.isEmpty() && !sneaking) {
            give(player, prints.removeFirst());
            sound(SoundEvents.ITEM_PICKUP, 0.3F, 1.2F);
        } else if (photo.isEmpty()) say(player, receiver.line() >= 0 ? "fax.receiving" : "fax.empty");
        else if (sneaking) start(player);
        else {
            if (sender != null) say(player, "fax.stopped");
            sender = null;
            give(player, photo);
            photo = ItemStack.EMPTY;
        }
        changed();
        return true;
    }

    /** Sends a picture without a photo on the glass. */
    public void send(Picture picture) {
        sender = new SlowScan.Sender(picture);
    }

    private void start(Player player) {
        final Picture picture = Photos.load(level.getServer(), photo.get(AtRf.PHOTO));
        if (picture == null || !wired(CableItem.Kind.AUDIO)) {
            say(player, picture == null ? "fax.unreadable" : "fax.no_cable");
            return;
        }
        sender = new SlowScan.Sender(picture);
        receiver.forget();
        sound(SoundEvents.LEVER_CLICK, 0.5F, 1.2F);
        say(player, "fax.sending", SlowScan.TICKS / 20);
    }

    private static void give(Player player, ItemStack stack) {
        if (!player.addItem(stack)) player.drop(stack, false);
    }

    @Override
    void spill() {
        Block.popResource(level, worldPosition, photo);
        prints.forEach(print -> Block.popResource(level, worldPosition, print));
    }

    @Override
    void clientTick() {
        lastBar = bar;
        final float to = Math.abs(done) / 100F;
        bar = done == 0 ? bar * 0.8F : bar + (to - bar) * 0.1F;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!photo.isEmpty()) tag.put("photo", photo.save(registries));
        final ListTag list = new ListTag();
        prints.forEach(print -> list.add(print.save(registries)));
        tag.put("prints", list);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        photo = ItemStack.parseOptional(registries, tag.getCompound("photo"));
        prints.clear();
        for (Tag entry : tag.getList("prints", Tag.TAG_COMPOUND)) ItemStack.parse(registries, entry).ifPresent(prints::add);
        done = tag.getInt("done");
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        final CompoundTag tag = super.getUpdateTag(registries);
        tag.putInt("done", done);
        return tag;
    }
}
