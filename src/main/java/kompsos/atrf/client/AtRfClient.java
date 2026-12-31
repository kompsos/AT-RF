package kompsos.atrf.client;

import kompsos.atrf.AtRf;
import kompsos.atrf.api.SoftwareDisc;
import kompsos.atrf.api.UsbDevice;
import kompsos.atrf.block.AnalyzerBlockEntity;
import kompsos.atrf.block.CameraItem;
import kompsos.atrf.block.ComputerBlockEntity;
import kompsos.atrf.block.DeskBlock;
import kompsos.atrf.block.DeskBlockEntity;
import kompsos.atrf.block.GearBlock;
import kompsos.atrf.block.PageItem;
import kompsos.atrf.block.PartItem;
import kompsos.atrf.block.PhotoItem;
import kompsos.atrf.block.Piece;
import kompsos.atrf.block.RadioBlockEntity;
import kompsos.atrf.block.TeletypeBlockEntity;
import kompsos.atrf.block.TelevisionBlockEntity;
import kompsos.atrf.dev.TestBench;
import kompsos.atrf.dev.TestWorldClient;
import kompsos.atrf.net.Net;
import kompsos.atrf.radio.Eye;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.NeoForge;

import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.Collection;
import java.util.List;
import java.util.stream.Stream;

@Mod(value = AtRf.ID, dist = Dist.CLIENT)
public final class AtRfClient {
    private static final int TOOLTIP = 200;
    private static final Minecraft GAME = Minecraft.getInstance();

    public AtRfClient(IEventBus bus) {
        kompsos.atrf.client.ponder.AtRfPonder.register();
        DeskBlock.onUse = AtRfClient::use;
        Net.onSound = ComputerSound::play;
        bus.addListener((EntityRenderersEvent.RegisterRenderers event) ->
                event.registerBlockEntityRenderer(AtRf.DESK_ENTITY.get(), DeskRenderer::new));
        bus.addListener((EntityRenderersEvent.RegisterRenderers event) ->
                event.registerBlockEntityRenderer(AtRf.LAPTOP_ENTITY.get(), LaptopRenderer::new));
        bus.addListener((EntityRenderersEvent.RegisterRenderers event) ->
                event.registerBlockEntityRenderer(AtRf.HUB_ENTITY.get(), HubRenderer::new));
        bus.addListener((EntityRenderersEvent.RegisterRenderers event) -> {
            event.registerBlockEntityRenderer(AtRf.SHARED_ENTITY.get(), SharedRenderer::new);
            event.registerBlockEntityRenderer(AtRf.SERIAL_PORT_ENTITY.get(), PortRenderer::new);
        });
        bus.addListener((EntityRenderersEvent.RegisterRenderers event) ->
                AtRf.GEAR_ENTITIES.values().forEach(type -> event.registerBlockEntityRenderer(type.get(), GearRenderer::new)));
        bus.addListener((ModelEvent.RegisterAdditional event) ->
                Stream.of(DeskRenderer.MONITORS.values(), DeskRenderer.LIDS.values(), GearRenderer.HEADS.values(), GearRenderer.CAMERA, PortRenderer.MODELS, LaptopRenderer.models()).flatMap(Collection::stream).forEach(event::register));

        bus.addListener((RegisterKeyMappingsEvent event) -> event.register(HeldView.WALK));
        bus.addListener((RegisterClientExtensionsEvent event) -> event.registerItem(new IClientItemExtensions() {
            private ComputerItemRenderer renderer;

            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                if (renderer == null) renderer = new ComputerItemRenderer();
                return renderer;
            }
        }, Stream.of(AtRf.CASES.values(), AtRf.LAPTOP_ITEMS.values()).flatMap(Collection::stream).map(DeferredItem::get).toArray(Item[]::new)));

        bus.addListener((RegisterClientExtensionsEvent event) -> event.registerItem(new IClientItemExtensions() {
            private PhotoPictures.ItemRenderer renderer;

            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                if (renderer == null) renderer = new PhotoPictures.ItemRenderer();
                return renderer;
            }
        }, AtRf.PHOTO_ITEM.get()));
        Net.onHear = MicrophoneSounds::hear;
        NeoForge.EVENT_BUS.addListener(MicrophoneSounds::onTick);
        Net.onPhoto = PhotoPictures::arrive;
        CameraItem.onShot = PhotoPictures::shoot;
        PartItem.onFiles = hand -> GAME.setScreen(new DiscScreen(hand, GAME.player.getItemInHand(hand)));
        Net.onMedium = DiscScreen::hear;
        Net.onUpload = DiscScreen::hear;
        PhotoItem.onLook = photo -> GAME.setScreen(new PhotoScreen(photo));
        PageItem.onRead = text -> GAME.setScreen(new PageScreen(text));
        GearBlock.onOpen = gear -> {
            if (gear instanceof RadioBlockEntity radio) GAME.setScreen(new RadioScreen(radio));
            else if (gear instanceof TeletypeBlockEntity teletype) GAME.setScreen(new TeletypeScreen(teletype));
            else if (gear instanceof AnalyzerBlockEntity analyzer) GAME.setScreen(new AnalyzerScreen(analyzer));
            else if (gear instanceof TelevisionBlockEntity tv) GAME.setScreen(new TelevisionScreen(tv));
        };
        Eye.wanted = Filming::wanted;
        Eye.wantedSkin = Filming::wantedSkin;
        bus.addListener((ModelEvent.BakingCompleted event) -> Eye.LOOKS.clear());
        NeoForge.EVENT_BUS.addListener(PhotoPictures::onRender);
        NeoForge.EVENT_BUS.addListener(Filming::onRender);
        NeoForge.EVENT_BUS.addListener(Filming::onGui);
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> {
            PhotoPictures.forget();
            TvPictures.forget();
            Filming.forget();
            MicrophoneSounds.forget();
        });

        NeoForge.EVENT_BUS.addListener((RenderFrameEvent.Pre event) -> {
            if (GAME.screen instanceof DeskScreen desk && GAME.player != null) desk.look(GAME.player, event.getPartialTick().getGameTimeDeltaPartialTick(true));
        });
        NeoForge.EVENT_BUS.addListener((ViewportEvent.ComputeFov event) -> {
            if (event.usedConfiguredFov() && !event.getCamera().isDetached() && GAME.screen instanceof DeskScreen desk && GAME.player != null) {
                event.setFOV(desk.fov(event.getFOV(), GAME.player, (float) event.getPartialTick()));
            }
        });
        NeoForge.EVENT_BUS.addListener((RenderHandEvent event) -> {
            if (GAME.screen instanceof DeskScreen) event.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((RenderGuiLayerEvent.Pre event) -> {
            if ((GAME.screen instanceof DeskScreen || GAME.screen instanceof HeldScreen) && !event.getName().equals(VanillaGuiLayers.CHAT)) event.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((RenderTooltipEvent.GatherComponents event) -> { // What a thing is for takes a sentence, which would be a very long line.
            final Item item = event.getItemStack().getItem();
            final String mod = BuiltInRegistries.ITEM.getKey(item).getNamespace();
            if (mod.equals(AtRf.ID) || mod.startsWith(AtRf.ID + "_") || item instanceof SoftwareDisc || item instanceof UsbDevice) event.setMaxWidth(event.getMaxWidth() < 0 ? TOOLTIP : Math.min(event.getMaxWidth(), TOOLTIP));
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.ItemTooltipEvent event) -> {
            if (event.getItemStack().getItem() instanceof kompsos.atrf.block.PlacedItem item && item.moves()) event.getToolTip().add(Component.translatable("tooltip.atrf.place").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        });
        HeldView.register(NeoForge.EVENT_BUS);
        Hands.register(NeoForge.EVENT_BUS);
        BrandBanners.register(NeoForge.EVENT_BUS);
        ShelfScreen.register(NeoForge.EVENT_BUS);
        NeoForge.EVENT_BUS.addListener(CableShape::onRender);
        NeoForge.EVENT_BUS.addListener(CableShape::onUse);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, CableShape::onHighlight);
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> ComputerSound.forget());
        NeoForge.EVENT_BUS.addListener(CaseHints::onHighlight);
        NeoForge.EVENT_BUS.addListener(CaseHints::onGui);
        if (TestBench.ENABLED) TestWorldClient.start();
    }

    /** A player used a piece: lean in to the monitor, or open the close-up view. */
    private static void use(ComputerBlockEntity seat, Piece piece, boolean closeUp) {
        final ComputerBlockEntity computer = seat instanceof DeskBlockEntity desk ? desk.computerOf(piece) : seat;
        if (computer == null) {
            say("message.atrf.use.not_plugged." + piece.property.getName());
            return;
        }
        final ComputerBlockEntity monitor = computer.shownOn();
        if (closeUp) {
            if (monitor == null) say("message.atrf.use.no_monitor");
            else GAME.setScreen(new ComputerScreen(computer, seat));
        } else if (!computer.getBlockState().getValue(DeskBlock.ON)) say("message.atrf.use.off");
        else if (monitor == null && piece != Piece.KEYBOARD) say("message.atrf.use.no_monitor");
        else GAME.setScreen(new DeskScreen(computer, seat, monitor, GAME.player));
    }

    private static void say(String key) {
        GAME.player.displayClientMessage(Component.translatable(key), true);
    }
}
