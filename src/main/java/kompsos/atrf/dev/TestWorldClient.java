package kompsos.atrf.dev;

import kompsos.atrf.AtRf;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Opens the test world of this version as soon as the game has started. */
public final class TestWorldClient {
    private static boolean opened;

    private TestWorldClient() {}

    public static void start() {
        NeoForge.EVENT_BUS.addListener(TestWorldClient::tick);
    }

    /** Opens the test world again the next time the title screen shows. */
    public static void reopen() {
        opened = false;
    }

    private static void tick(ClientTickEvent.Post event) {
        final Minecraft game = Minecraft.getInstance();
        if (opened || game.getOverlay() != null) return;
        if (!(game.screen instanceof TitleScreen) && !(game.screen instanceof AccessibilityOnboardingScreen)) return;
        opened = true;
        game.options.onboardAccessibility = false;
        game.options.tutorialStep = TutorialSteps.NONE;
        game.getTutorial().setStep(TutorialSteps.NONE);
        game.options.save();

        final String name = "AT-RF Test " + ModList.get().getModContainerById(AtRf.ID).orElseThrow().getModInfo().getVersion();
        final TitleScreen title = new TitleScreen();
        if (game.getLevelSource().levelExists(name)) {
            game.createWorldOpenFlows().openWorld(name, () -> game.setScreen(title));
            return;
        }
        final LevelSettings settings = new LevelSettings(name, GameType.CREATIVE, false, Difficulty.PEACEFUL, true,
                new GameRules(), WorldDataConfiguration.DEFAULT);
        game.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(433, false, false),
                registries -> registries.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                title);
    }
}
