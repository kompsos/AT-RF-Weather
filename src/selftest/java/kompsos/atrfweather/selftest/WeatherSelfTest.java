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

    private static final int START = 340;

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
        if (ticks == 286) { // A second radio on top of the first one, in the same block.
            look(18.5, -60.6, 18, 0, 20);
            GAME.player.getInventory().selected = 3;
        }
        if (ticks == 292) GAME.options.keyShift.setDown(true);
        if (ticks == 305) GAME.options.keyShift.setDown(false);
        if (ticks == 300) GAME.gameMode.useItemOn(GAME.player, net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.phys.BlockHitResult(
                new net.minecraft.world.phys.Vec3(SPOT.getX() - 1.5, SPOT.getY() + 6 / 16.0, SPOT.getZ() + 0.5), Direction.UP, SPOT.west(2), false));
        if (ticks == 330) {
            picture("w4-shared");
            final int pieces = GAME.level.getBlockEntity(SPOT.west(2)) instanceof kompsos.atrf.block.SharedBlockEntity shared ? shared.pieces().size() : 0;
            if (pieces != 2) throw new IllegalStateException("The radios don't share a block: " + pieces);
        }
        if (ticks < START) return;
        if (System.getenv("ATRF_STORM") != null) {
            storm(ticks - START);
            return;
        }
        if (ticks == START) compile();
        if (!played()) return;
        final String missing = texts();
        end(missing == null ? "ALL PASSED" : "FAILED: the language file doesn't have " + missing);
    }

    private static final BlockPos LAPTOP = SPOT.offset(-7, 0, 0), PORT = SPOT.west(4).above();
    private int phase, since;

    /** A laptop on the cable of the radar, with everything from the disc, while a tornado is near. Pictures of each page. */
    private void storm(int t) throws Exception {
        final var level = GAME.getSingleplayerServer().overworld();
        if (t == 0) GAME.getSingleplayerServer().execute(() -> {
            level.setBlockAndUpdate(LAPTOP, kompsos.atrf.AtRf.LAPTOP.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH).setValue(kompsos.atrf.block.LaptopBlock.OPEN, true));
            level.setBlockAndUpdate(PORT, kompsos.atrf.AtRf.SERIAL_PORT.get().defaultBlockState().setValue(kompsos.atrf.block.SerialPortBlock.FACING, Direction.UP));
            final var weather = (dev.protomanly.pmweather.weather.WeatherHandlerServer) dev.protomanly.pmweather.event.GameBusEvents.MANAGERS.get(level.dimension());
            final var storm = dev.protomanly.pmweather.weather.storms.StormTypes.SUPERCELL.create(
                    new dev.protomanly.pmweather.weather.storms.StormSpawnProperties(weather, level, SPOT.offset(420, 0, 260).getCenter(), null));
            storm.stage = storm.maxStage = 3;
            storm.windspeed = storm.maxWindspeed = 150;
            storm.width = storm.maxWidth = 100;
            storm.velocity = net.minecraft.world.phys.Vec3.ZERO;
            storm.initFirstTime();
            storm.calcRain();
            weather.addStorm(storm);
        });
        if (t < 20) return;
        if (t > 12000) throw new IllegalStateException("Not past phase " + phase);
        final java.util.function.Consumer<java.util.function.Consumer<kompsos.atrf.block.ComputerBlockEntity>> server = what ->
                GAME.getSingleplayerServer().execute(() -> what.accept((kompsos.atrf.block.ComputerBlockEntity) level.getBlockEntity(LAPTOP)));
        final var shown = (kompsos.atrf.block.ComputerBlockEntity) GAME.level.getBlockEntity(LAPTOP);
        if (t == 20) server.accept(laptop -> {
            laptop.plug(0, PORT);
            laptop.pressPower();
        });
        since++;
        final String text = shown.screen.text();
        final boolean graphics = shown.screen.graphics();
        final String type = switch (phase) {
            case 0 -> graphics ? "\033[21~" : null;
            case 1 -> !graphics && text.contains("minestone:~#") ? "clear; sh /drives/cd/install all\n" : null;
            case 2 -> text.contains("Installed: ") ? "clear; weather now; weather storms; weather alerts\n" : null;
            case 3 -> since > 1200 ? "clear; weather now; weather storms; weather alerts\n" : null;
            case 4 -> since > 60 ? "weather\n" : null;
            case 5 -> since > 200 ? "2" : null;
            case 6 -> since > 100 ? "v" : null;
            case 7 -> since > 100 ? "3" : null;
            case 8 -> since > 100 ? "4" : null;
            case 9 -> since > 100 ? "5" : null;
            case 10 -> since > 100 ? "1" : null;
            default -> null;
        };
        if (phase == 3 && since == 1150) GAME.player.getInventory().selected = 8;
        if (phase == 3 && since == 1150) look(18.7 - 5, -60, 17.6, -60, -5);
        if (phase == 3 && since == 1198) picture("s-0-outside");
        if (phase == 4 && since == 5) {
            look(LAPTOP.getX() + 0.5, -60, LAPTOP.getZ() - 1.2, 0, 35);
            GAME.setScreen(new kompsos.atrf.client.ComputerScreen(shown, shown));
        }
        if (type == null) {
            if (phase == 11 && since == 60) GAME.setScreen(null);
            if (phase == 11 && since == 100) picture("s-9-in-world");
            if (phase == 11 && since == 110) end("ALL PASSED");
            return;
        }
        if (phase >= 4) picture("s-" + (phase - 3 > 9 ? "x" : phase - 3));
        System.out.println("STORM " + phase + " after " + since + "\n" + text);
        if (phase == 0) server.accept(laptop -> laptop.setPart(laptop.discSlot(), AtrfWeather.SUITE.toStack()));
        server.accept(laptop -> laptop.typeOnKeyboard(type.getBytes()));
        phase++;
        since = 0;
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
