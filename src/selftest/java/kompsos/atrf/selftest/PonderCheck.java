package kompsos.atrf.selftest;

import com.google.gson.GsonBuilder;
import kompsos.atrf.AtRf;
import net.createmod.ponder.foundation.PonderIndex;
import net.createmod.ponder.foundation.PonderScene;
import net.createmod.ponder.foundation.ui.PonderUI;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Plays every Ponder scene to its end and takes pictures on the way. */
final class PonderCheck {
    private static final Minecraft GAME = Minecraft.getInstance();
    /** How many times as fast as in the game. */
    private static final int SPEED = 15;
    /** How long after a sentence appears the picture is taken. */
    private static final int READ = Integer.parseInt(System.getenv().getOrDefault("ATRF_WAIT", "45"));

    private record Play(ResourceLocation item, int index, String name) {}

    private static final List<Play> PLAYS = new ArrayList<>();
    private static int play, shot, wait;
    private static PonderUI screen;

    private PonderCheck() {}

    /** Writes down all texts as they are in the code, and returns the first one that the language file doesn't have. */
    static String texts() {
        final Map<String, String> all = new TreeMap<>();
        PonderIndex.getLangAccess().provideLang(AtRf.ID, all::put);
        try {
            Files.writeString(GAME.gameDirectory.toPath().resolve("ponder-texts.json"), new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(all));
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        for (var text : all.entrySet()) if (!I18n.exists(text.getKey()) || !I18n.get(text.getKey()).equals(text.getValue())) return text.getKey();
        return all.isEmpty() ? "nothing" : null;
    }

    /** Builds the scenes of all items. */
    static void compile() {
        final Map<String, Play> found = new LinkedHashMap<>();
        PonderIndex.getSceneAccess().getRegisteredEntries().stream().map(Map.Entry::getKey).filter(id -> id.getNamespace().equals(AtRf.ID)).distinct().sorted().forEach(id -> {
            if (!BuiltInRegistries.ITEM.containsKey(id)) throw new IllegalStateException("There is no item " + id);
            final List<PonderScene> scenes = PonderIndex.getSceneAccess().compile(id);
            for (int i = 0; i < scenes.size(); i++) found.putIfAbsent(scenes.get(i).getId().getPath(), new Play(id, i, scenes.get(i).getId().getPath()));
        });
        final String only = System.getenv("ATRF_SCENES");
        found.values().stream().filter(p -> only == null || List.of(only.split(",")).contains(p.name)).forEach(PLAYS::add);
    }

    /** Called in every tick until it says that everything was played. */
    static boolean played() {
        if (screen == null) {
            if (play == PLAYS.size()) return true;
            final Play next = PLAYS.get(play);
            screen = PonderUI.of(next.item);
            try { // The screen has no way to choose a scene from outside.
                final var index = PonderUI.class.getDeclaredField("index");
                index.setAccessible(true);
                index.setInt(screen, next.index);
                final var lazy = PonderUI.class.getDeclaredField("lazyIndex");
                lazy.setAccessible(true);
                ((net.createmod.catnip.animation.LerpedFloat) lazy.get(screen)).startWithValue(next.index);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
            GAME.setScreen(screen);
            shot = 0;
            wait = 0;
            return false;
        }
        if (GAME.screen != screen) throw new IllegalStateException("The scene was closed");
        final PonderScene scene = screen.getActiveScene();
        final int shots = scene.getKeyframeCount();
        final int next = shot < shots ? scene.getKeyframeTime(shot) + READ : scene.getTotalTime() - 5;
        if (scene.getCurrentTime() < next && !scene.isFinished()) {
            for (int i = 0; i < SPEED && scene.getCurrentTime() < next; i++) screen.tick();
            wait = 0;
            return false;
        }
        if (wait++ < 2) return false;
        final String name = "p-%s-%02d.png".formatted(PLAYS.get(play).name, shot);
        Screenshot.grab(GAME.gameDirectory, name, GAME.getMainRenderTarget(), message -> {});
        if (shot++ >= shots || scene.isFinished()) {
            screen = null;
            play++;
        }
        return false;
    }

    static int scenes() {
        return PLAYS.size();
    }
}
