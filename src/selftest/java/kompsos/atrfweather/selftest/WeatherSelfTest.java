package kompsos.atrfweather.selftest;

import com.google.gson.GsonBuilder;
import dev.protomanly.pmweather.block.ModBlocks;
import kompsos.atrfweather.AtrfWeather;
import net.createmod.catnip.animation.LerpedFloat;
import net.createmod.ponder.foundation.PonderIndex;
import net.createmod.ponder.foundation.PonderScene;
import net.createmod.ponder.foundation.ui.PonderUI;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Looks at the blocks in the test world of AT/RF, plays every animated explanation, takes pictures and quits. */
@Mod(value = "atrf_weather_selftest", dist = Dist.CLIENT)
public final class WeatherSelfTest {
    private static final Minecraft GAME = Minecraft.getInstance();
    private static final BlockPos SPOT = new BlockPos(20, -60, 20);
    /** How many times as fast as in the game the scenes play, and how long after a sentence appears the picture is taken. */
    private static final int SPEED = 15, READ = 45;

    private record Play(ResourceLocation item, int index, String name) {}

    private final Map<String, Play> plays = new LinkedHashMap<>();
    private final List<Play> queue = new ArrayList<>();
    private PonderUI screen;
    private int ticks, shot, wait;

    public WeatherSelfTest() {
        GAME.options.pauseOnLostFocus = false;
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> {
            try {
                tick();
            } catch (Throwable e) {
                e.printStackTrace();
                end("FAILED " + e);
            }
        });
    }

    private static void end(String result) {
        try {
            Files.writeString(Path.of("result.txt"), result + "\n");
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        GAME.stop();
    }

    private static void picture(String name) {
        Screenshot.grab(GAME.gameDirectory, name + ".png", GAME.getMainRenderTarget(), message -> {});
    }

    private static void look(double x, double y, double z, float yaw, float pitch) {
        GAME.getSingleplayerServer().execute(() -> GAME.getSingleplayerServer().getPlayerList().getPlayers().getFirst().connection.teleport(x, y, z, yaw, pitch));
    }

    private void tick() throws Exception {
        if (GAME.level == null || GAME.player == null || ticks == 0 && GAME.screen != null) return;
        ticks++;
        if (ticks == 40) {
            GAME.getSingleplayerServer().execute(() -> {
                final var level = GAME.getSingleplayerServer().overworld();
                final BlockState sender = AtrfWeather.TRANSMITTER.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH),
                        radio = AtrfWeather.RECEIVER.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH);
                level.setBlock(SPOT, sender, Block.UPDATE_ALL);
                level.setBlock(SPOT.west(2), radio, Block.UPDATE_ALL);
                level.setBlock(SPOT.west(4), ModBlocks.RADAR.get().defaultBlockState(), Block.UPDATE_ALL);
                for (BlockPos pos : List.of(SPOT, SPOT.west(2))) {
                    final var tag = level.getBlockEntity(pos).saveWithFullMetadata(level.registryAccess());
                    tag.putBoolean("on", true);
                    tag.putInt("mode", 1);
                    level.getBlockEntity(pos).loadWithComponents(tag, level.registryAccess());
                }
                level.players().getFirst().getInventory().setItem(0, AtrfWeather.STICK.toStack());
                level.players().getFirst().getInventory().setItem(1, AtrfWeather.SUITE.toStack());
                level.players().getFirst().getInventory().setItem(2, AtrfWeather.TRANSMITTER_ITEM.toStack());
                level.players().getFirst().getInventory().setItem(3, AtrfWeather.RECEIVER_ITEM.toStack());
            });
            look(19.5, -60, 17.6, 0, 28);
        }
        if (ticks == 160) picture("w1-radios");
        if (ticks == 162) look(18.7, -60.7, 18.6, 0, 12);
        if (ticks == 200) picture("w2-receiver");
        if (ticks == 201) look(12, -60, 12, 135, 8);
        if (ticks > 205 && ticks <= 285) { // Each item in the hand
            final int item = (ticks - 206) / 20, step = (ticks - 206) % 20;
            if (step == 0) GAME.player.getInventory().selected = item;
            if (step == 19) picture("w3-hand-" + item);
        }
        if (ticks < 290) return;
        if (ticks == 290) compile();
        if (!played()) return;
        final String missing = texts();
        end(missing == null ? "ALL PASSED" : "FAILED: the language file doesn't have " + missing);
    }

    private void compile() {
        PonderIndex.getSceneAccess().getRegisteredEntries().stream().map(Map.Entry::getKey).distinct().sorted().forEach(id -> {
            if (!BuiltInRegistries.ITEM.containsKey(id)) throw new IllegalStateException("There is no item " + id);
            final List<PonderScene> scenes = PonderIndex.getSceneAccess().compile(id);
            for (int i = 0; i < scenes.size(); i++) {
                final ResourceLocation scene = scenes.get(i).getId();
                if (scene.getNamespace().equals(AtrfWeather.ID)) plays.putIfAbsent(scene.getPath(), new Play(id, i, scene.getPath()));
            }
        });
        if (plays.size() < 3) throw new IllegalStateException("Only " + plays.keySet());
        queue.addAll(plays.values());
    }

    /** Called in every tick until it says that everything was played. */
    private boolean played() throws ReflectiveOperationException {
        if (screen == null) {
            if (queue.isEmpty()) {
                GAME.setScreen(null);
                return true;
            }
            final Play next = queue.getFirst();
            screen = PonderUI.of(next.item);
            // The screen has no way to choose a scene from outside.
            final var index = PonderUI.class.getDeclaredField("index");
            index.setAccessible(true);
            index.setInt(screen, next.index);
            final var lazy = PonderUI.class.getDeclaredField("lazyIndex");
            lazy.setAccessible(true);
            ((LerpedFloat) lazy.get(screen)).startWithValue(next.index);
            GAME.setScreen(screen);
            shot = wait = 0;
            return false;
        }
        if (GAME.screen != screen) throw new IllegalStateException("The scene was closed");
        final PonderScene scene = screen.getActiveScene();
        final int shots = scene.getKeyframeCount(), next = shot < shots ? scene.getKeyframeTime(shot) + READ : scene.getTotalTime() - 5;
        if (scene.getCurrentTime() < next && !scene.isFinished()) {
            for (int i = 0; i < SPEED && scene.getCurrentTime() < next; i++) screen.tick();
            wait = 0;
            return false;
        }
        if (wait++ < 2) return false;
        picture("p-%s-%02d".formatted(queue.getFirst().name, shot));
        if (shot++ >= shots || scene.isFinished()) {
            screen = null;
            queue.removeFirst();
        }
        return false;
    }

    /** Writes down all texts as they are in the code, and returns the first one that the language file doesn't have. */
    private static String texts() throws java.io.IOException {
        final Map<String, String> all = new TreeMap<>();
        PonderIndex.getLangAccess().provideLang(AtrfWeather.ID, all::put);
        Files.writeString(Path.of("ponder-texts.json"), new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(all));
        for (var text : all.entrySet()) if (!I18n.exists(text.getKey()) || !I18n.get(text.getKey()).equals(text.getValue())) return text.getKey();
        return all.isEmpty() ? "anything" : null;
    }
}
