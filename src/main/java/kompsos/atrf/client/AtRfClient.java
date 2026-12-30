package kompsos.atrf.client;

import kompsos.atrf.AtRf;
import kompsos.atrf.block.ComputerBlock;
import kompsos.atrf.dev.TestBench;
import kompsos.atrf.dev.TestWorldClient;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

@Mod(value = AtRf.ID, dist = Dist.CLIENT)
public final class AtRfClient {
    public AtRfClient(IEventBus bus) {
        ComputerBlock.openScreen = computer -> Minecraft.getInstance().setScreen(new ComputerScreen(computer));
        bus.addListener((EntityRenderersEvent.RegisterRenderers event) ->
                event.registerBlockEntityRenderer(AtRf.COMPUTER_ENTITY.get(), ComputerRenderer::new));
        if (TestBench.ENABLED) TestWorldClient.start();
    }
}
