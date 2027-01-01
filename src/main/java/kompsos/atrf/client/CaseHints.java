package kompsos.atrf.client;

import kompsos.atrf.block.Spot;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import kompsos.atrf.AtRf;
import kompsos.atrf.block.Chassis;
import kompsos.atrf.block.ComputerBlockEntity;
import kompsos.atrf.block.DeskBlock;
import kompsos.atrf.block.DeskBlockEntity;
import kompsos.atrf.block.LaptopBlock;
import kompsos.atrf.block.LaptopBlockEntity;
import kompsos.atrf.block.PartItem;
import kompsos.atrf.block.Piece;
import kompsos.atrf.block.Placement;
import kompsos.atrf.block.Slot;
import kompsos.atrf.vm.Part;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;

import java.util.Locale;

/** Outlines the piece, part or screw a player points at, and names it while the case is being worked on. */
final class CaseHints {
    private static final Minecraft GAME = Minecraft.getInstance();

    /** @param turned the desk, when the box is a monitor on it that doesn't look straight ahead */
    private record Aim(BlockState state, AABB box, Component name, DeskBlockEntity turned) {
        Aim(BlockState state, AABB box, Component name) {
            this(state, box, name, null);
        }

        Aim(BlockState state, AABB box, String key) {
            this(state, box, Component.translatable("hint.atrf." + key));
        }
    }

    private CaseHints() {}

    private static Aim aim(HitResult target) {
        if (!(target instanceof BlockHitResult there) || there.getType() == HitResult.Type.MISS || GAME.level == null) return null;
        final BlockHitResult hit = Spot.aim(GAME.level, there);
        final BlockPos pos = hit.getBlockPos();
        final BlockState state = Spot.state(GAME.level, pos);
        if (Spot.at(GAME.level, pos) instanceof LaptopBlockEntity laptop) return laptop(laptop, state, DeskBlock.toModel(state, pos, hit.getLocation()));
        if (!(state.getBlock() instanceof DeskBlock) || !(Spot.at(GAME.level, pos) instanceof DeskBlockEntity desk)) return null;
        final Vec3 point = DeskBlock.toModel(state, pos, hit.getLocation());
        final Chassis kind = desk.kind();
        final Vec3 inCase = kind.toCase(point);
        if (Piece.CASE.in(state) && state.getValue(DeskBlock.OPEN) && kind.lid().inflate(0.1).contains(point)) return new Aim(state, kind.lid(), Component.translatable("hint.atrf.close"));
        final Piece piece = Piece.at(desk, point);
        if (piece == null) return null;
        final AABB box = piece.box(state, desk.monitor());
        if (piece == Piece.MONITOR && desk.turn() != 0) return new Aim(state, box, null, desk);
        if (piece == Piece.CASE && kind.usb.inflate(0.3).contains(point)) return usb(desk, state, kind.usb);
        if (piece == Piece.CASE && kind.disc.inflate(0.3).contains(point)) return drive(desk, state, kind.disc);
        final Slot bay = piece == Piece.CASE ? Slot.bayAt(desk.slots(), inCase) : null;
        if (bay != null) return new Aim(state, kind.fromCase(bay.box.setMaxZ(bay.box.minZ + 0.4)), name(desk, bay));
        if (piece != Piece.CASE || Piece.MONITOR.in(state)) return new Aim(state, box, (Component) null);
        if (state.getValue(DeskBlock.OPEN)) {
            final Slot slot = DeskBlock.aimedPart(desk, inCase);
            if (slot == null) return new Aim(state, box, (Component) null);
            return new Aim(state, kind.fromCase(slot.box), name(desk, slot));
        }
        if (GAME.player.getMainHandItem().is(AtRf.SCREWDRIVER)) {
            final int screw = DeskBlock.nearestScrew(inCase);
            final Vec3 at = kind.screw(screw);
            return new Aim(state, kind.tower ? new AABB(at, at).inflate(0, 0.6, 0.6).expandTowards(0.8, 0, 0) : new AABB(at, at).inflate(0.6, 0, 0.6).expandTowards(0, 0.8, 0),
                    desk.screwOut(screw) ? "tighten" : "loosen");
        }
        if (inCase.y > 3.9) return new Aim(state, box, Component.translatable(desk.screwsOut() ? "hint.atrf.open" : "hint.atrf.screws"));
        return new Aim(state, box, (Component) null);
    }

    private static Aim drive(ComputerBlockEntity computer, BlockState state, AABB box) {
        return new Aim(state, box, computer.part(computer.discSlot()).isEmpty() ? "drive" : "eject");
    }

    private static Aim usb(ComputerBlockEntity computer, BlockState state, AABB box) {
        return new Aim(state, box, computer.part(computer.usbSlot()).isEmpty() ? "usb" : "unplug_usb");
    }

    private static Component name(ComputerBlockEntity computer, Slot slot) {
        final Part part = PartItem.of(computer.part(slot));
        return part != null ? Component.literal(part.label()) : Component.translatable("hint.atrf.empty." + slot.kind.name().toLowerCase(Locale.ROOT));
    }

    private static Aim screw(ComputerBlockEntity computer, BlockState state, int screw, Vec3 at) {
        final boolean out = computer.screwOut(screw);
        return new Aim(state, new AABB(at, at).inflate(0.6, 0, 0.6).expandTowards(0, out ? 1.2 : 0.3, 0), out ? "tighten" : "loosen");
    }

    private static Aim laptop(LaptopBlockEntity laptop, BlockState state, Vec3 point) {
        final boolean tool = GAME.player.getMainHandItem().is(AtRf.SCREWDRIVER), open = state.getValue(LaptopBlock.COVER_OPEN);
        return switch (LaptopBlock.aim(laptop, point)) {
            case SCREEN, KEYS -> null; // The usual outline.
            case DRIVE -> drive(laptop, state, LaptopBlock.DRIVE);
            case USB -> usb(laptop, state, LaptopBlock.USB);
            case BUTTON -> new Aim(state, LaptopBlock.BUTTON, "power");
            case EDGE -> new Aim(state, null, "shut_laptop");
            case SHUT -> new Aim(state, LaptopBlock.BODY, tool ? "turn_over" : "open_laptop");
            case SCREW, COVER -> {
                if (open) yield new Aim(state, LaptopBlock.COVER_UP, "close_cover");
                final int screw = point.x < 8 ? 0 : 1;
                yield tool ? screw(laptop, state, screw, LaptopBlock.SCREWS[screw]) : new Aim(state, LaptopBlock.COVER, laptop.screwsOut() ? "open_cover" : "cover_screws");
            }
            case PART -> {
                final Slot slot = Slot.at(Slot.LAPTOP, point);
                if (slot != Slot.LAPTOP_BATTERY || laptop.part(slot).isEmpty()) yield new Aim(state, slot.box, name(laptop, slot));
                yield new Aim(state, slot.box, Component.translatable("hint.atrf.battery", name(laptop, slot), laptop.percent()));
            }
            case BOTTOM -> new Aim(state, LaptopBlock.BODY, open ? "close_first" : laptop.screwOut(0) || laptop.screwOut(1) ? "tighten_first" : "turn_back");
        };
    }

    static void onHighlight(RenderHighlightEvent.Block event) {
        if (GAME.screen instanceof KeyboardScreen || PhotoPictures.shooting() || Filming.live()) { // Nothing between the eye and the picture.
            event.setCanceled(true);
            return;
        }
        PlaceHints.draw(event);
        final BlockPos pos = Spot.aim(GAME.level, event.getTarget()).getBlockPos();
        final Placement placement = Spot.placement(Spot.at(GAME.level, pos));
        if (pos instanceof Spot) event.setCanceled(true); // Never everything in the space together.
        final PoseStack stack = event.getPoseStack();
        if (placement.isNone()) {
            outline(event, pos);
            return;
        }
        final Vec3 there = Vec3.atLowerCornerOf(pos).subtract(event.getCamera().getPosition());
        stack.pushPose();
        stack.translate(there.x, there.y, there.z);
        placement.apply(stack);
        stack.translate(-there.x, -there.y, -there.z);
        outline(event, pos);
        stack.popPose();
    }

    private static void outline(RenderHighlightEvent.Block event, BlockPos pos) {
        final Aim aim = aim(event.getTarget());
        if (aim == null || aim.box == null) {
            if (Spot.at(GAME.level, pos) instanceof LaptopBlockEntity laptop) openLaptop(laptop, event);
            else if (pos instanceof Spot) {
                final Vec3 offset = Vec3.atLowerCornerOf(pos).subtract(event.getCamera().getPosition());
                LevelRenderer.renderVoxelShape(event.getPoseStack(), event.getMultiBufferSource().getBuffer(RenderType.lines()), Spot.state(GAME.level, pos).getShape(GAME.level, pos), offset.x, offset.y, offset.z, 0, 0, 0, 0.4F, true);
            }
            return;
        }
        event.setCanceled(true);
        final Vec3 offset = Vec3.atLowerCornerOf(pos).subtract(event.getCamera().getPosition());
        final PoseStack stack = event.getPoseStack();
        if (aim.turned != null) {
            stack.pushPose();
            stack.translate(offset.x, offset.y, offset.z);
            DeskRenderer.toModel(stack, aim.state.getValue(DeskBlock.FACING));
            stack.translate(8, 0, Piece.pivot(aim.state, aim.turned.turn()));
            stack.mulPose(Axis.YP.rotationDegrees(-22.5F * aim.turned.turn()));
            stack.translate(-8, 0, -Piece.MIDDLE);
            LevelRenderer.renderLineBox(stack, event.getMultiBufferSource().getBuffer(RenderType.lines()), aim.box.inflate(0.03), 0, 0, 0, 0.4F);
            stack.popPose();
            return;
        }
        LevelRenderer.renderLineBox(stack, event.getMultiBufferSource().getBuffer(RenderType.lines()),
                DeskBlock.toWorld(aim.state.getValue(DeskBlock.FACING), aim.box).inflate(0.002).move(offset), 0, 0, 0, aim.name == null ? 0.4F : 0.8F);
    }

    /** The base, and the screen at its angle. */
    private static void openLaptop(LaptopBlockEntity laptop, RenderHighlightEvent.Block event) {
        event.setCanceled(true);
        final Vec3 offset = Vec3.atLowerCornerOf(laptop.getBlockPos()).subtract(event.getCamera().getPosition());
        final PoseStack stack = event.getPoseStack();
        final var lines = event.getMultiBufferSource().getBuffer(RenderType.lines());
        stack.pushPose();
        stack.translate(offset.x, offset.y, offset.z);
        DeskRenderer.toModel(stack, laptop.getBlockState().getValue(DeskBlock.FACING));
        LevelRenderer.renderLineBox(stack, lines, LaptopBlock.LOWER.inflate(0.03), 0, 0, 0, 0.4F);
        stack.translate(0, LaptopBlock.BASE, LaptopBlock.HINGE_Z);
        stack.mulPose(Axis.XP.rotationDegrees((float) LaptopBlock.ANGLE));
        LevelRenderer.renderLineBox(stack, lines, new AABB(1, 0, -LaptopBlock.SCREEN, 15, 1, 0).inflate(0.03), 0, 0, 0, 0.4F);
        stack.popPose();
    }

    static void onGui(RenderGuiEvent.Post event) {
        if (GAME.screen != null || GAME.options.hideGui || GAME.player == null) return;
        final Aim aim = aim(GAME.hitResult);
        if (aim == null || aim.name == null) return;
        final var g = event.getGuiGraphics();
        final int w = GAME.font.width(aim.name), x = g.guiWidth() / 2 - w / 2, y = g.guiHeight() / 2 + 34;
        g.fill(x - 3, y - 2, x + w + 3, y + 10, 0x90000000);
        g.drawString(GAME.font, aim.name, x, y, 0xFFFFFFFF, false);
    }
}
