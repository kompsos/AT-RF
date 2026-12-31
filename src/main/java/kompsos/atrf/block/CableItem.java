package kompsos.atrf.block;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import kompsos.atrf.AtRf;
import kompsos.atrf.net.PlugPayload;
import kompsos.atrf.vm.MachineSpec;
import kompsos.atrf.vm.Part;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Joins a computer to something else. The player clicks one end, then the other, in any order. The cable finds its own
 * way in between, or goes through the points the player clicks on the way.
 */
public final class CableItem extends Item {
    /** What a cable can be plugged into. */
    enum Thing {
        COMPUTER, MONITOR, KEYBOARD, MOUSE, SERIAL_PORT, HUB, JACK, GEAR;

        static Thing of(Piece piece) {
            return switch (piece) {
                case CASE -> COMPUTER;
                case MONITOR -> MONITOR;
                case KEYBOARD -> KEYBOARD;
                case MOUSE -> MOUSE;
            };
        }

        String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public enum Kind {
        SERIAL(16, Thing.COMPUTER, Thing.SERIAL_PORT, Thing.GEAR), DISPLAY(8, Thing.COMPUTER, Thing.MONITOR), PERIPHERAL(8, Thing.COMPUTER, Thing.KEYBOARD, Thing.MOUSE),
        NETWORK(32, Thing.COMPUTER, Thing.HUB), PHONE(16, Thing.COMPUTER, Thing.JACK),
        ANTENNA(48, Thing.COMPUTER, Thing.GEAR), AUDIO(16, Thing.COMPUTER, Thing.GEAR), USB(8, Thing.COMPUTER, Thing.GEAR), VIDEO(24, Thing.COMPUTER, Thing.GEAR);

        final int length;
        final Set<Thing> fits;

        Kind(int length, Thing... fits) {
            this.length = length;
            this.fits = Set.of(fits);
        }

        String key() {
            return name().toLowerCase(Locale.ROOT);
        }

        /** Whether it only joins a computer to its own pieces. */
        boolean pieces() {
            return this == DISPLAY || this == PERIPHERAL;
        }

        Item item() {
            return switch (this) {
                case SERIAL -> AtRf.SERIAL_CABLE.get();
                case DISPLAY -> AtRf.DISPLAY_CABLE.get();
                case PERIPHERAL -> AtRf.PERIPHERAL_CABLE.get();
                case NETWORK -> AtRf.NETWORK_CABLE.get();
                case PHONE -> AtRf.PHONE_CABLE.get();
                case ANTENNA -> AtRf.ANTENNA_CABLE.get();
                case AUDIO -> AtRf.AUDIO_CABLE.get();
                case USB -> AtRf.USB_CABLE.get();
                case VIDEO -> AtRf.VIDEO_CABLE.get();
            };
        }
    }

    /** One end of a cable. The piece is its number, or -1 for something that isn't a piece. */
    public record End(GlobalPos at, int piece) {
        public static final Codec<End> CODEC = RecordCodecBuilder.create(i -> i.group(
                Spot.GLOBAL_CODEC.fieldOf("at").forGetter(End::at), Codec.intRange(-1, 3).fieldOf("piece").forGetter(End::piece)).apply(i, End::new));
        public static final StreamCodec<RegistryFriendlyByteBuf, End> STREAM_CODEC = StreamCodec.composite(
                Spot.GLOBAL_STREAM_CODEC.cast(), End::at, ByteBufCodecs.VAR_INT, End::piece, End::new);

        Piece desk() {
            return piece < 0 ? null : Piece.values()[piece];
        }

        /** What is there now, or null. */
        Thing thing(Level level) {
            if (!level.isLoaded(at.pos())) return null;
            final var entity = Spot.at(level, at.pos());
            if (entity instanceof SerialPortBlockEntity) return Thing.SERIAL_PORT;
            if (entity instanceof HubBlockEntity) return Thing.HUB;
            if (entity instanceof GearBlockEntity) return Thing.GEAR;
            if (entity instanceof JackBlockEntity) return Thing.JACK;
            return piece >= 0 && entity instanceof ComputerBlockEntity desk && desk.has(desk()) ? Thing.of(desk()) : null;
        }
    }

    /** Where it is kept that a player lays cables by hand. */
    private static final String BY_HAND = "atrf_cables_by_hand";
    /** A cable may be this much longer than the straight line, to go around things. */
    private static final int SPARE = 2;

    public final Kind kind;

    public CableItem(Kind kind, Properties properties) {
        super(properties);
        this.kind = kind;
    }

    private static boolean byHand(Player player) {
        return player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getBoolean(BY_HAND);
    }

    /** Used in the air: changes how cables are laid. While sneaking it lets go of the first end. */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        final ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) return InteractionResultHolder.success(stack);
        if (player.isSecondaryUseActive() && stack.has(AtRf.CABLE_START)) {
            forget(stack);
            say(player, "let_go");
            return InteractionResultHolder.consume(stack);
        }
        final CompoundTag kept = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        kept.putBoolean(BY_HAND, !byHand(player));
        player.getPersistentData().put(Player.PERSISTED_NBT_TAG, kept);
        stack.remove(AtRf.CABLE_ROUTE);
        say(player, byHand(player) ? "by_hand" : "automatic");
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        final Level level = context.getLevel();
        final Player player = context.getPlayer();
        if (level.isClientSide || player == null) return InteractionResult.SUCCESS;
        final BlockHitResult aim = Spot.aim(level, new BlockHitResult(context.getClickLocation(), context.getClickedFace(), context.getClickedPos(), context.isInside()));
        final BlockPos pos = Spot.at(level, aim.getBlockPos()) instanceof BlockEntity entity ? entity.getBlockPos() : context.getClickedPos();
        final ItemStack stack = context.getItemInHand();
        Piece piece = null;
        if (Spot.at(level, pos) instanceof LaptopBlockEntity laptop) {
            if (laptop.getBlockState().getValue(LaptopBlock.FLIPPED)) return say(player, "upside_down");
            piece = Piece.CASE;
        } else if (Spot.at(level, pos) instanceof DeskBlockEntity desk) piece = Piece.at(desk, DeskBlock.toModel(desk.getBlockState(), pos, aim.getLocation()));
        final End here = new End(GlobalPos.of(level.dimension(), pos.immutable()), piece == null ? -1 : piece.ordinal());
        final Thing thing = here.thing(level);
        final End start = stack.get(AtRf.CABLE_START);
        final Thing first = start == null || start.at.dimension() != level.dimension() || start.piece == here.piece && Spot.same(start.at.pos(), pos) ? null : start.thing(level);
        if (thing == null) return pin(level, player, stack, start, first, context);
        if (!kind.fits.contains(thing) || thing == Thing.GEAR && !gear(level, here).gear.takes(kind)) return say(player, "wrong." + kind.key());

        if (isPlugged(level, here, thing)) {
            if (thing == Thing.SERIAL_PORT) return say(player, "port_used");
            unplug(level, here, thing); // The cable drops, and the player's own stays in hand.
            click(level, pos);
            return say(player, "pulled");
        }
        if (thing == Thing.COMPUTER) {
            final String missing = missing((ComputerBlockEntity) Spot.at(level, pos));
            if (missing != null) return say(player, missing);
        }
        if (first == null || isPlugged(level, start, first)) {
            forget(stack);
            stack.set(AtRf.CABLE_START, here);
            click(level, pos);
            return say(player, "start." + (thing == Thing.COMPUTER ? "computer." + kind.key() : thing == Thing.HUB ? "hub" : thing == Thing.GEAR ? "gear." + kind.key() : "other"));
        }
        final boolean same = switch (kind) {
            case NETWORK, AUDIO, VIDEO -> Spot.same(pos, start.at.pos());
            case ANTENNA -> antenna(level, start) == antenna(level, here) && !between(level, start) && !between(level, here);
            default -> (first == Thing.COMPUTER) == (thing == Thing.COMPUTER);
        };
        if (same) {
            return say(player, "same." + (thing == Thing.COMPUTER || kind == Kind.ANTENNA || kind == Kind.AUDIO || kind == Kind.VIDEO ? kind.key() : "computer"));
        }
        if (!start.at.pos().closerThan(pos, kind.length + 0.5)) return say(player, "too_far", kind.length);
        final CableRoute pins = stack.get(AtRf.CABLE_ROUTE);
        if (pins != null && pins.length(start.at.pos().getCenter(), pos.getCenter()) > kind.length * SPARE) return say(player, "too_long");

        // A computer holds its cables. Between two computers or two hubs it doesn't matter which one does.
        final boolean fromHere = thing == Thing.COMPUTER || first != Thing.COMPUTER;
        final End from = fromHere ? here : start, to = fromHere ? start : here;
        final Thing other = fromHere ? first : thing;
        final CableRoute route = pins == null ? null : fromHere ? pins.reversed() : pins;
        final CabledBlockEntity holder = (CabledBlockEntity) Spot.at(level, from.at.pos());
        final int port;
        if (holder instanceof ComputerBlockEntity computer) {
            port = computer.freePort(kind, to.desk());
            if (port < 0) return say(player, "full." + (kind == Kind.SERIAL ? "serial" : computer instanceof LaptopBlockEntity ? "laptop" : kind == Kind.PERIPHERAL ? other.key() : kind.key()));
        } else port = holder.freeSocket(kind);
        if (!kind.pieces() && Spot.at(level, to.at.pos()) instanceof CabledBlockEntity there) {
            if (port < 0 || there.freeSocket(kind) < 0) return say(player, kind == Kind.NETWORK ? "full.hub" : "full.gear");
            if (holder.socketTo(kind, to.at.pos()) >= 0) return say(player, "already");
        }
        holder.plug(port, to.at.pos(), route);
        if (!holder.fits(port)) {
            holder.take(port);
            return say(player, "no_way");
        }
        forget(stack);
        stack.consume(1, player);
        click(level, pos);
        return port < DeskBlockEntity.DISPLAY && kind == Kind.SERIAL ? say(player, "done.serial", port + 1) : say(player, "done");
    }

    /** Why a cable has nowhere to go in this computer, or null. */
    private String missing(ComputerBlockEntity computer) {
        if (computer.model() == MachineSpec.Model.NONE) return "no_board";
        return switch (kind) {
            case DISPLAY -> computer.video() == null ? "no_card" : null;
            case NETWORK -> computer.hasCard(Part.Role.NETWORK) ? null : "no_network_card";
            case PHONE -> computer.hasCard(Part.Role.MODEM) ? null : "no_modem";
            case AUDIO -> computer.hasCard(Part.Role.RADIO) ? null : "no_radio_card";
            case ANTENNA, VIDEO -> computer.hasCard(Part.Role.TV) ? null : "no_tv_card." + kind.key();
            default -> null;
        };
    }

    /** Lays the cable along a point of a wall or floor. Sneaking takes the last point away. */
    private InteractionResult pin(Level level, Player player, ItemStack stack, End start, Thing first, UseOnContext context) {
        if (first == null) return say(player, "nothing_here");
        if (!byHand(player)) return say(player, "finds_way");
        final CableRoute pins = stack.getOrDefault(AtRf.CABLE_ROUTE, new CableRoute(true, List.of()));
        if (player.isSecondaryUseActive()) {
            if (pins.pins().isEmpty()) return say(player, "no_pins");
            stack.set(AtRf.CABLE_ROUTE, pins.withoutLast());
            click(level, context.getClickedPos());
            return say(player, "pin_gone", pins.pins().size() - 1);
        }
        if (pins.pins().size() >= CableRoute.MOST_PINS) return say(player, "too_long");
        final Vec3 at = context.getClickLocation().add(Vec3.atLowerCornerOf(context.getClickedFace().getNormal()).scale(CableRoute.LIFT));
        if (pins.length(start.at.pos().getCenter(), at) > kind.length * SPARE) return say(player, "too_long");
        stack.set(AtRf.CABLE_ROUTE, pins.with(new CableRoute.Pin(at, Optional.of(context.getClickedFace()))));
        click(level, context.getClickedPos());
        return say(player, "pinned", pins.pins().size() + 1);
    }

    private static boolean antenna(Level level, End end) {
        return Spot.at(level, end.at.pos()) instanceof GearBlockEntity gear && gear.gear.antenna;
    }

    /** A box that goes between a radio and an antenna, or another box. */
    private static boolean between(Level level, End end) {
        return Spot.at(level, end.at.pos()) instanceof FeedBlockEntity;
    }

    private static GearBlockEntity gear(Level level, End end) {
        return (GearBlockEntity) Spot.at(level, end.at.pos());
    }

    private static void forget(ItemStack stack) {
        stack.remove(AtRf.CABLE_START);
        stack.remove(AtRf.CABLE_ROUTE);
    }

    /** True when this end can't take another cable. Things with several sockets for it never count. */
    private boolean isPlugged(Level level, End end, Thing thing) {
        final var entity = Spot.at(level, end.at.pos());
        return switch (thing) {
            case SERIAL_PORT -> ((SerialPortBlockEntity) entity).computer() != null;
            case JACK -> ((JackBlockEntity) entity).computer() != null;
            case MONITOR, KEYBOARD, MOUSE -> entity instanceof DeskBlockEntity desk && desk.host(end.desk()) != null;
            case COMPUTER -> kind == Kind.USB ? ((ComputerBlockEntity) entity).freePort(kind, null) < 0 : single() >= 0 && ((ComputerBlockEntity) entity).cable(single()) != null;
            case HUB -> false;
            case GEAR -> ((GearBlockEntity) entity).freeSocket(kind) < 0;
        };
    }

    /** The socket for this cable when a computer has only one that looks the same for everything. */
    private int single() {
        return kind == Kind.NETWORK ? ComputerBlockEntity.NETWORK : kind == Kind.PHONE ? ComputerBlockEntity.PHONE : kind == Kind.AUDIO ? ComputerBlockEntity.AUDIO : kind == Kind.USB ? ComputerBlockEntity.USB : kind == Kind.ANTENNA ? ComputerBlockEntity.ANTENNA : kind == Kind.VIDEO ? ComputerBlockEntity.VIDEO : -1;
    }

    private void unplug(Level level, End end, Thing thing) {
        if (thing == Thing.GEAR) gear(level, end).unplugLast(kind);
        else if (thing == Thing.JACK) JackBlock.pull(level, end.at.pos());
        else if (thing == Thing.COMPUTER) ((ComputerBlockEntity) Spot.at(level, end.at.pos())).unplug(kind == Kind.USB ? ComputerBlockEntity.USB2 : single());
        else if (Spot.at(level, end.at.pos()) instanceof DeskBlockEntity desk) desk.unplugPiece(end.desk());
    }

    /** The socket that a held cable is plugged into at its first end, or null when it isn't clear which one. */
    public CableRoute.Plug socket(Level level, End end) {
        final Thing thing = end.thing(level);
        if (thing == null || !(Spot.at(level, end.at.pos()) instanceof BlockEntity entity)) return null;
        if (entity instanceof CabledBlockEntity holder && (end.piece <= 0 || !kind.pieces())) {
            final int port = !(holder instanceof ComputerBlockEntity computer) ? holder.freeSocket(kind) : kind == Kind.PERIPHERAL ? computer.freePort(kind, Piece.KEYBOARD) : computer.freePort(kind, Piece.MONITOR);
            return port < 0 ? null : holder.plug(port);
        }
        final Piece piece = end.desk();
        return ComputerBlockEntity.end(level, end.at.pos(), piece == Piece.CASE ? null : piece);
    }

    /** A player pulls a plug. The other end stays where it is and the player holds the cable, or both come out. */
    public static void pull(ServerPlayer player, PlugPayload p) {
        final Level level = player.level();
        if (player.isSpectator() || !player.mayBuild() || !level.isLoaded(p.pos()) || !(Spot.at(level, p.pos()) instanceof CabledBlockEntity owner) || p.cable() < 0 || p.cable() >= owner.sockets() || !owner.owns(p.cable())) return;
        final BlockPos other = owner.cable(p.cable()), here = p.far() ? other : p.pos();
        if (!player.canInteractWithBlock(here, 2)) return;
        final Kind kind = owner.kindOf(p.cable());
        final Item item = kind.item();
        final int slot = p.whole() ? -1 : room(player, item);
        if (!p.whole() && slot < 0) {
            say(player, "no_hand");
            return;
        }
        final CableRoute route = owner.route(p.cable());
        final Piece piece = ComputerBlockEntity.pieceOn(p.cable());
        final boolean computer = owner instanceof ComputerBlockEntity;
        final End rest = p.far() ? new End(GlobalPos.of(level.dimension(), p.pos()), computer ? Piece.CASE.ordinal() : -1)
                : new End(GlobalPos.of(level.dimension(), other), computer && piece != null ? piece.ordinal() : Spot.at(level, other) instanceof ComputerBlockEntity ? Piece.CASE.ordinal() : -1);
        if (!owner.pull(p.cable())) return;
        level.playSound(null, here, SoundEvents.TRIPWIRE_CLICK_OFF, SoundSource.BLOCKS, 0.6F, 1.2F);
        if (p.whole()) {
            final ItemStack cable = new ItemStack(item);
            if (!player.hasInfiniteMaterials() || !player.getInventory().contains(cable)) player.getInventory().placeItemBackInInventory(cable);
            say(player, "off");
            return;
        }
        final ItemStack held = player.getInventory().getItem(slot);
        if (held.isEmpty()) player.getInventory().setItem(slot, new ItemStack(item));
        else if (!player.hasInfiniteMaterials()) held.grow(1);
        final ItemStack cable = player.getInventory().getItem(slot);
        forget(cable);
        cable.set(AtRf.CABLE_START, rest);
        if (route != null && route.byHand()) cable.set(AtRf.CABLE_ROUTE, p.far() ? route : route.reversed());
        if (player.getInventory().selected != slot) {
            player.getInventory().selected = slot;
            player.connection.send(new ClientboundSetCarriedItemPacket(slot));
        }
        say(player, "in_hand");
    }

    /** The place in the hotbar where a pulled cable goes, or -1. What the player holds is moved out of the way if it has to be. */
    private static int room(Player player, Item cable) {
        final var inventory = player.getInventory();
        final ItemStack held = inventory.getSelected();
        if (held.isEmpty() || held.is(cable) && (held.getCount() < held.getMaxStackSize() || player.hasInfiniteMaterials())) return inventory.selected;
        for (int i = 0; i < 9; i++) if (inventory.getItem(i).isEmpty()) return i;
        final int free = inventory.getFreeSlot();
        if (free < 0) return -1;
        inventory.setItem(free, held);
        inventory.setItem(inventory.selected, ItemStack.EMPTY);
        return inventory.selected;
    }

    private static void click(Level level, BlockPos pos) {
        level.playSound(null, pos, SoundEvents.TRIPWIRE_CLICK_ON, SoundSource.BLOCKS, 0.6F, 1.4F);
    }

    private static InteractionResult say(Player player, String key, Object... args) {
        player.displayClientMessage(Component.translatable("message.atrf.cable." + key, args), true);
        return InteractionResult.CONSUME;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        final End start = stack.get(AtRf.CABLE_START);
        lines.add((start == null ? Component.translatable("tooltip.atrf.cable." + kind.key())
                : Component.translatable("tooltip.atrf.cable.held", start.at.pos().toShortString())).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("tooltip.atrf.cable.route").withStyle(ChatFormatting.DARK_GRAY));
    }
}
