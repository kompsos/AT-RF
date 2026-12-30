package kompsos.atrf.block;

import kompsos.atrf.radio.Air;
import kompsos.atrf.radio.Teletype;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Prints the text it hears on its audio cable, and sends what somebody types on it. */
public final class TeletypeBlockEntity extends GearBlockEntity {
    public static final int WIDE = 40, LINES = 60;
    /** What goes on one sheet that a player tears off. */
    private static final int SHEET = 24;

    private final Teletype.Sender sender = new Teletype.Sender();
    private final Teletype.Receiver receiver = new Teletype.Receiver();
    private final AudioLine out = new AudioLine();
    private String paper = "";
    private boolean printed;
    private long clicked;

    // Client
    public int printTicks = LONG_AGO;

    public TeletypeBlockEntity(BlockPos pos, BlockState state) {
        super(pos, state);
    }

    /** Everything on the paper, the newest line last. */
    public List<String> lines() {
        return List.of(paper.split("\n", -1));
    }

    @Override
    Air.Burst audioOut(long tick) {
        return out.at(tick - 1);
    }

    @Override
    void serverTick(long now) {
        final short[] sound = sender.tick();
        if (sound != null) out.send(now, new Air.Burst(sound));
        print(sender.takeSent());
        final Air.Burst heard = audioIn();
        if (heard != null && heard.sender() == null && sound == null) print(receiver.hear(heard.sound()));
        if (printed && now % 3 == 0) {
            printed = false;
            changed();
        }
    }

    private void print(String text) {
        if (text.isEmpty()) return;
        final StringBuilder all = new StringBuilder(paper);
        for (char c : text.toCharArray()) {
            if (c != '\n' && all.length() - all.lastIndexOf("\n") - 1 >= WIDE) all.append('\n');
            all.append(c);
        }
        int lines = 0, from = all.length();
        while (from > 0 && lines <= LINES) if (all.charAt(--from) == '\n') lines++;
        paper = lines > LINES ? all.substring(from + 1) : all.toString();
        printed = true;
        if (level.getGameTime() > clicked + 1) {
            clicked = level.getGameTime();
            sound(SoundEvents.BAMBOO_WOOD_BUTTON_CLICK_ON, 0.25F, 1.5F + level.random.nextFloat() * 0.2F);
        }
    }

    /** Typing on it opens its screen. Paper in hand takes along what is printed. */
    @Override
    boolean use(Player player, ItemStack stack, Vec3 point, boolean sneaking) {
        if (!stack.is(Items.PAPER) || sneaking) return false;
        if (level.isClientSide) return true;
        if (paper.isBlank()) {
            say(player, "teletype.blank");
            return true;
        }
        final ItemStack sheet = new ItemStack(Items.PAPER);
        final List<Component> lines = new ArrayList<>();
        final List<String> all = lines();
        for (String line : all.subList(Math.max(0, all.size() - SHEET), all.size())) {
            if (!line.isBlank() || !lines.isEmpty()) lines.add(Component.literal(line).withStyle(style -> style.withItalic(false).withColor(ChatFormatting.GRAY)));
        }
        sheet.set(DataComponents.CUSTOM_NAME, Component.translatable("item.atrf.teletype_sheet").withStyle(style -> style.withItalic(false)));
        sheet.set(DataComponents.LORE, new ItemLore(lines));
        stack.consume(1, player);
        if (!player.addItem(sheet)) player.drop(sheet, false);
        paper = "";
        sound(SoundEvents.BOOK_PAGE_TURN, 0.8F, 1.2F);
        changed();
        return true;
    }

    @Override
    public void act(Player player, CompoundTag tag) {
        final String text = tag.getString("type");
        if (text.length() > 400) return;
        if (tag.getBoolean("stop")) sender.stop();
        sender.send(text);
    }

    /** Whether somebody would get what is typed here. */
    public boolean connected() {
        return wired(CableItem.Kind.AUDIO);
    }

    @Override
    void clientTick() {
        printTicks++;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putString("paper", paper);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        final String now = tag.getString("paper");
        if (!now.equals(paper)) printTicks = 0;
        paper = now;
    }
}
