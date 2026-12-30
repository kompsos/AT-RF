package kompsos.atrf.client;

import com.mojang.blaze3d.vertex.PoseStack;
import kompsos.atrf.AtRf;
import kompsos.atrf.block.DeskBlock;
import kompsos.atrf.block.DeskBlockEntity;
import kompsos.atrf.block.PartItem;
import kompsos.atrf.block.Piece;
import kompsos.atrf.block.Slot;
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

    private record Aim(BlockState state, AABB box, Component name) {}

    private CaseHints() {}

    private static Aim aim(HitResult target) {
        if (!(target instanceof BlockHitResult hit) || hit.getType() == HitResult.Type.MISS || GAME.level == null) return null;
        final BlockPos pos = hit.getBlockPos();
        final BlockState state = GAME.level.getBlockState(pos);
        if (!(state.getBlock() instanceof DeskBlock) || !(GAME.level.getBlockEntity(pos) instanceof DeskBlockEntity desk)) return null;
        final Vec3 point = DeskBlock.toModel(state, pos, hit.getLocation());
        if (state.getValue(DeskBlock.OPEN) && DeskBlock.LID.inflate(0.1).contains(point)) return new Aim(state, DeskBlock.LID, Component.translatable("hint.atrf.close"));
        final Piece piece = Piece.at(state, point);
        if (piece == null) return null;
        final AABB box = piece.box(state);
        if (piece != Piece.CASE || Piece.MONITOR.in(state)) return new Aim(state, box, null);
        if (state.getValue(DeskBlock.OPEN)) {
            final Slot slot = DeskBlock.aimedPart(desk, point);
            if (slot == null) return new Aim(state, box, null);
            final PartItem part = desk.part(slot).getItem() instanceof PartItem item ? item : null;
            return new Aim(state, slot.box, part != null ? Component.literal(part.part.label())
                    : Component.translatable("hint.atrf.empty." + slot.kind.name().toLowerCase(Locale.ROOT)));
        }
        if (GAME.player.getMainHandItem().is(AtRf.SCREWDRIVER)) {
            final int screw = DeskBlock.nearestScrew(point);
            final Vec3 at = DeskBlock.SCREWS[screw];
            return new Aim(state, new AABB(at, at).inflate(0.6, 0, 0.6).expandTowards(0, desk.screwOut(screw) ? 1.2 : 0.3, 0),
                    Component.translatable(desk.screwOut(screw) ? "hint.atrf.tighten" : "hint.atrf.loosen"));
        }
        if (point.y > 3.9) return new Aim(state, box, Component.translatable(desk.screwsOut() ? "hint.atrf.open" : "hint.atrf.screws"));
        return new Aim(state, box, null);
    }

    static void onHighlight(RenderHighlightEvent.Block event) {
        final Aim aim = aim(event.getTarget());
        if (aim == null) return;
        event.setCanceled(true);
        final BlockPos pos = event.getTarget().getBlockPos();
        final Vec3 offset = Vec3.atLowerCornerOf(pos).subtract(event.getCamera().getPosition());
        final PoseStack stack = event.getPoseStack();
        LevelRenderer.renderLineBox(stack, event.getMultiBufferSource().getBuffer(RenderType.lines()),
                DeskBlock.toWorld(aim.state.getValue(DeskBlock.FACING), aim.box).inflate(0.002).move(offset), 0, 0, 0, aim.name == null ? 0.4F : 0.8F);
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
