package kompsos.atrf.client;

import kompsos.atrf.AtRf;
import kompsos.atrf.block.DeskBlock;
import kompsos.atrf.block.DeskBlockEntity;
import kompsos.atrf.block.Piece;
import kompsos.atrf.dev.TestBench;
import kompsos.atrf.dev.TestWorldClient;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.NeoForge;

@Mod(value = AtRf.ID, dist = Dist.CLIENT)
public final class AtRfClient {
    private static final Minecraft GAME = Minecraft.getInstance();

    public AtRfClient(IEventBus bus) {
        DeskBlock.onUse = AtRfClient::use;
        bus.addListener((EntityRenderersEvent.RegisterRenderers event) ->
                event.registerBlockEntityRenderer(AtRf.DESK_ENTITY.get(), DeskRenderer::new));
        bus.addListener((ModelEvent.RegisterAdditional event) -> event.register(DeskRenderer.LID));

        NeoForge.EVENT_BUS.addListener((RenderFrameEvent.Pre event) -> {
            if (GAME.screen instanceof DeskScreen desk && GAME.player != null) desk.look(GAME.player, event.getPartialTick().getGameTimeDeltaPartialTick(true));
        });
        NeoForge.EVENT_BUS.addListener((ViewportEvent.ComputeFov event) -> {
            if (event.usedConfiguredFov() && GAME.screen instanceof DeskScreen desk && GAME.player != null) {
                event.setFOV(desk.fov(event.getFOV(), GAME.player, (float) event.getPartialTick()));
            }
        });
        NeoForge.EVENT_BUS.addListener((RenderHandEvent event) -> {
            if (GAME.screen instanceof DeskScreen) event.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((RenderGuiLayerEvent.Pre event) -> {
            if (GAME.screen instanceof DeskScreen && !event.getName().equals(VanillaGuiLayers.CHAT)) event.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener(CaseHints::onHighlight);
        NeoForge.EVENT_BUS.addListener(CaseHints::onGui);
        if (TestBench.ENABLED) TestWorldClient.start();
    }

    /** A player used a piece: lean in to the monitor, or open the close-up view. */
    private static void use(DeskBlockEntity desk, Piece piece, boolean closeUp) {
        final DeskBlockEntity computer = desk.computerOf(piece);
        if (computer == null) {
            say("message.atrf.use.not_plugged." + piece.property.getName());
            return;
        }
        final BlockPos at = computer.cable(DeskBlockEntity.DISPLAY);
        final DeskBlockEntity monitor = at != null && computer.getLevel().getBlockEntity(at) instanceof DeskBlockEntity m ? m : null;
        if (closeUp) {
            if (monitor == null) say("message.atrf.use.no_monitor");
            else GAME.setScreen(new ComputerScreen(computer, desk));
        } else if (!computer.getBlockState().getValue(DeskBlock.ON)) say("message.atrf.use.off");
        else if (monitor == null && piece != Piece.KEYBOARD) say("message.atrf.use.no_monitor");
        else GAME.setScreen(new DeskScreen(computer, desk, monitor, GAME.player));
    }

    private static void say(String key) {
        GAME.player.displayClientMessage(Component.translatable(key), true);
    }
}
