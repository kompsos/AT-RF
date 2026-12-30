package kompsos.atrf.block;

import kompsos.atrf.AtRf;
import kompsos.atrf.radio.Tone;
import kompsos.atrf.vm.Printer;
import kompsos.atrf.vm.SoundCard;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Prints text and pictures from a computer, line by line on real paper. Its cable goes into a serial port of the computer. */
public final class PrinterBlockEntity extends GearBlockEntity {
    public static final int MOST_PAPER = 64;
    private static final int TICKS_PER_LINE = 5, PICTURE = 120, FEED = 10;
    private static final double REACH = 14;

    private int paper;
    /** Pages that are done. The first one is taken first. */
    private final List<ItemStack> tray = new ArrayList<>();
    private ItemStack page = ItemStack.EMPTY;
    /** Ticks of the page so far, and how many it takes. */
    private int done, total;
    private double pitch;
    private final Random random = new Random();
    private final SoundCard.Packer speaker = new SoundCard.Packer();

    public PrinterBlockEntity(BlockPos pos, BlockState state) {
        super(pos, state);
    }

    public int paper() {
        return paper;
    }

    /** The page that is being printed, or nothing. */
    public ItemStack page() {
        return page;
    }

    /** The page that was printed last, or nothing. */
    public ItemStack last() {
        return tray.isEmpty() ? ItemStack.EMPTY : tray.getLast();
    }

    public int pages() {
        return tray.size();
    }

    /** From 0 to 1. */
    public float progress(float partial) {
        return total == 0 ? 0 : Math.clamp((done + partial) / total, 0, 1);
    }

    /** Where the head is, from 0 to 1. */
    public float head(float partial) {
        if (page.isEmpty()) return 0;
        final float at = (done + partial) / TICKS_PER_LINE % 2;
        return at > 1 ? 2 - at : at;
    }

    /** The computer on the cable calls this in every tick. */
    void serve(Printer from) {
        from.fitted = true;
        if (from.takeStop() && !page.isEmpty()) { // What is on the paper stays on it, and the page comes out.
            done = total;
        }
        if (page.isEmpty() && paper > 0 && tray.size() < MOST_PAPER) {
            final Printer.Page next = from.next();
            if (next != null) start(next);
        }
        from.paper = paper;
        from.busy = !page.isEmpty();
    }

    private void start(Printer.Page next) {
        page = next.text() != null ? PageItem.of(next.text()) : PhotoItem.of(Photos.save(level.getServer(), next.picture()));
        total = FEED + (next.text() != null ? (int) next.text().lines().count() * TICKS_PER_LINE : PICTURE);
        done = 0;
        paper--;
        changed();
    }

    @Override
    void serverTick(long now) {
        if (page.isEmpty()) return;
        done++;
        Microphones.speak(level, worldPosition, REACH, speaker.pack(buzz(), 0.35));
        if (done < total) return;
        tray.add(page);
        page = ItemStack.EMPTY;
        done = total = 0;
        sound(SoundEvents.BOOK_PAGE_TURN, 0.7F, 1.2F);
        changed();
    }

    /** The needles hit the paper, and then the roller turns. */
    private short[] buzz() {
        final short[] samples = new short[Tone.TICK];
        final boolean roller = done % TICKS_PER_LINE == 0 || done > total - FEED;
        final double hertz = roller ? 95 : 620 + random.nextInt(5) * 45;
        for (int i = 0; i < samples.length; i++) {
            pitch += hertz / Tone.RATE;
            pitch -= Math.floor(pitch);
            final double beat = roller ? (pitch < 0.5 ? 0.35 : -0.35) : (pitch < 0.3 ? 0.8 : -0.3) * (0.7 + 0.3 * random.nextDouble());
            samples[i] = (short) (beat * 14000);
        }
        return samples;
    }

    @Override
    boolean use(Player player, ItemStack stack, Vec3 point, boolean sneaking) {
        if (level.isClientSide) return true;
        if (stack.is(Items.PAPER)) {
            final int more = Math.min(MOST_PAPER - paper, stack.getCount());
            if (more > 0) {
                paper += more;
                stack.consume(more, player);
                sound(SoundEvents.BOOK_PAGE_TURN, 0.8F, 0.8F);
                changed();
            }
            say(player, more > 0 ? "printer.paper" : "printer.full", paper);
        } else if (!tray.isEmpty()) {
            final ItemStack taken = tray.removeFirst();
            if (!player.addItem(taken)) player.drop(taken, false);
            sound(SoundEvents.ITEM_PICKUP, 0.3F, 1.2F);
            changed();
        } else if (!page.isEmpty()) say(player, "printer.busy");
        else if (paper == 0) say(player, "printer.empty");
        else if (!wired(CableItem.Kind.SERIAL)) say(player, "printer.no_cable");
        else say(player, "printer.ready", paper);
        return true;
    }

    @Override
    void spill() {
        if (paper > 0) Block.popResource(level, worldPosition, new ItemStack(Items.PAPER, paper));
        if (!page.isEmpty()) Block.popResource(level, worldPosition, page);
        tray.forEach(sheet -> Block.popResource(level, worldPosition, sheet));
    }

    @Override
    void clientTick() {
        if (!page.isEmpty() && done < total) done++;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        saveSmall(tag, registries);
        final ListTag list = new ListTag();
        tray.forEach(sheet -> list.add(sheet.save(registries)));
        tag.put("tray", list);
    }

    private void saveSmall(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt("paper", paper);
        tag.putInt("done", done);
        tag.putInt("total", total);
        if (!page.isEmpty()) tag.put("page", page.save(registries));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        paper = Math.clamp(tag.getInt("paper"), 0, MOST_PAPER);
        done = tag.getInt("done");
        total = tag.getInt("total");
        page = ItemStack.parseOptional(registries, tag.getCompound("page"));
        tray.clear();
        for (Tag entry : tag.getList("tray", Tag.TAG_COMPOUND)) ItemStack.parse(registries, entry).ifPresent(tray::add);
    }

    /** Players nearby only need the page on top. A blank sheet stands for each of the others. */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        final CompoundTag tag = super.getUpdateTag(registries);
        final ListTag list = new ListTag();
        for (int i = 0; i < tray.size(); i++) list.add((i < tray.size() - 1 ? new ItemStack(Items.PAPER) : tray.get(i)).save(registries));
        tag.put("tray", list);
        return tag;
    }
}
