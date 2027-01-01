package kompsos.atrfweather;

import dev.protomanly.pmweather.block.ModBlocks;
import kompsos.atrf.AtRf;
import kompsos.atrf.block.CabledBlockEntity;
import kompsos.atrf.block.Chassis;
import kompsos.atrf.block.ComputerBlockEntity;
import kompsos.atrf.block.DeskBlock;
import kompsos.atrf.block.Piece;
import kompsos.atrf.block.SerialPortBlock;
import kompsos.atrf.block.Slot;
import kompsos.atrf.vm.Gpu;
import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.level.PonderLevel;
import net.createmod.ponder.api.registration.PonderPlugin;
import net.createmod.ponder.api.registration.PonderSceneRegistrationHelper;
import net.createmod.ponder.api.registration.PonderTagRegistrationHelper;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.createmod.ponder.api.scene.Selection;
import net.createmod.ponder.foundation.PonderIndex;
import net.createmod.ponder.foundation.ui.AbstractPonderScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/**
 * Animated explanations, for players who hold the Ponder key over an item. Ponder comes with newer versions of AT/RF and with other mods.
 * Nothing touches this class without it. The texts are also in the language file, which is the one that Ponder reads.
 */
public final class WeatherPonder implements PonderPlugin {
    private static final ResourceLocation WEATHER = AtrfWeather.id("weather");
    private static final String FLOOR = "floor";
    /** Computers in scenes whose screens have a picture. Scenes forget their blocks without a word, so the pictures are thrown away here. */
    private static final Set<ComputerBlockEntity> PAINTED = Collections.newSetFromMap(new IdentityHashMap<>());

    static void register() {
        PonderIndex.addPlugin(new WeatherPonder());
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> {
            if (!PAINTED.isEmpty() && !(Minecraft.getInstance().screen instanceof AbstractPonderScreen)) forget(computer -> true);
        });
    }

    private static void forget(Predicate<ComputerBlockEntity> which) {
        PAINTED.removeIf(computer -> {
            if (!which.test(computer)) return false;
            computer.setRemoved();
            return true;
        });
    }

    @Override
    public void onPonderLevelRestore(PonderLevel level) {
        forget(computer -> computer.getLevel() == level);
    }

    @Override
    public String getModId() {
        return AtrfWeather.ID;
    }

    @Override
    public void registerScenes(PonderSceneRegistrationHelper<ResourceLocation> helper) {
        helper.forComponents(AtrfWeather.TRANSMITTER_ITEM.getId(), AtrfWeather.RECEIVER_ITEM.getId()).addStoryBoard(FLOOR, WeatherPonder::radio, WEATHER);
        helper.forComponents(AtrfWeather.SUITE.getId(), ModBlocks.RADAR.getId(), ModBlocks.WEATHER_STATION.getId()).addStoryBoard(FLOOR, WeatherPonder::computer, WEATHER);
        helper.forComponents(AtrfWeather.STICK.getId()).addStoryBoard(FLOOR, WeatherPonder::stick, WEATHER);
    }

    @Override
    public void registerTags(PonderTagRegistrationHelper<ResourceLocation> helper) {
        helper.registerTag(WEATHER).addToIndex().item(AtrfWeather.RECEIVER_ITEM, true, false).title("Weather").description("Radar, forecasts and warnings on computers and on the air").register();
        helper.addToTag(WEATHER).add(AtrfWeather.TRANSMITTER_ITEM.getId()).add(AtrfWeather.RECEIVER_ITEM.getId()).add(AtrfWeather.STICK.getId()).add(AtrfWeather.SUITE.getId());
    }

    // ---------------------------------------------------------------- the scenes

    private static void radio(SceneBuilder scene, SceneBuildingUtil util) {
        final Stage stage = new Stage(scene, util, "radio", "The weather on the radio", 5, 1.05F);
        final BlockPos station = new BlockPos(4, 1, 2), radio = new BlockPos(1, 1, 1), lamp = new BlockPos(1, 1, 2);
        stage.put(station, AtrfWeather.TRANSMITTER.get().defaultBlockState().setValue(WeatherBlock.FACING, Direction.NORTH))
                .put(radio, AtrfWeather.RECEIVER.get().defaultBlockState().setValue(WeatherBlock.FACING, Direction.NORTH))
                .put(lamp, Blocks.REDSTONE_LAMP.defaultBlockState()).ready();
        final Vec3 top = Stage.point(station, 8, 27, 8), front = Stage.point(station, 8, 10, 1), display = Stage.point(radio, 6, 4, 5);

        stage.show(station);
        stage.click(front, 24);
        stage.state(station, state -> state.setValue(TransmitterBlock.ON, true));
        stage.say("Click the transmitter to switch it on. It reads the weather around it aloud all day", front);
        stage.show(radio);
        stage.click(display, 24);
        stage.display(radio, "162.400\nIt is dry. 61 degrees");
        scene.overlay().showBigLine(PonderPalette.OUTPUT, top, Stage.point(radio, 13, 11, 8), 90);
        stage.say("Click the weather radio to listen. It plays the voice and shows the words", display);
        scene.overlay().showControls(display, Pointing.DOWN, 30).rightClick().whileSneaking();
        scene.idle(8);
        stage.display(radio, "162.425\nNO SIGNAL");
        stage.say("There are seven channels. Sneak and click to change them. Both must be on the same one", display);
        stage.display(radio, "162.400\nThe wind is calm");
        stage.show(lamp);
        stage.warn(station, true);
        stage.warn(radio, true);
        stage.display(radio, "162.400\nTORNADO WARNING");
        stage.state(lamp, state -> state.setValue(RedstoneLampBlock.LIT, true));
        scene.effects().indicateRedstone(radio);
        scene.overlay().showBigLine(PonderPalette.RED, top, Stage.point(radio, 13, 11, 8), 100);
        stage.say("When a dangerous storm comes near the transmitter, it sounds an alarm at once and says what is coming", top);
        stage.say("The red lamp of the radio lights, and it gives off a redstone signal until the warning is over", Stage.point(radio, 13, 8, 8));
        stage.warn(station, false);
        stage.warn(radio, false);
        stage.state(lamp, state -> state.setValue(RedstoneLampBlock.LIT, false));
        stage.click(display, 24);
        stage.display(radio, "162.400\nSTANDBY");
        stage.say("On standby it stays silent until there is a warning. Click once more to switch it to that", display);
        scene.markAsFinished();
    }

    private static void computer(SceneBuilder scene, SceneBuildingUtil util) {
        final Stage stage = new Stage(scene, util, "computer", "A radar on a computer", 5, 1.05F);
        final BlockPos desk = new BlockPos(1, 1, 1), computer = new BlockPos(2, 1, 1), radar = new BlockPos(4, 1, 3), port = new BlockPos(4, 1, 2);
        stage.desk(computer, desk).put(radar, ModBlocks.RADAR.get().defaultBlockState())
                .put(port, AtRf.SERIAL_PORT.get().defaultBlockState().setValue(SerialPortBlock.FACING, Direction.NORTH)).ready();
        final Vec3 screen = Stage.point(desk, 8, 10, 5);

        stage.show(desk, computer, radar);
        stage.text(computer, "~# _");
        stage.say("A radar or a weather station can be read by a computer", util.vector().topOf(radar));
        stage.show(port);
        final Vec3 socket = Stage.point(port, 8, 8, 13);
        stage.click(socket, AtRf.SERIAL_CABLE.toStack());
        scene.idle(12);
        stage.click(Stage.point(computer, 5, 4, 14), AtRf.SERIAL_CABLE.toStack());
        stage.plug(computer, port);
        scene.idle(18);
        stage.say("Put a Serial Port on it and join that to the computer with a Serial Cable. The computer runs it from now on", socket);
        final var disc = Chassis.DELLSLATE_433D.disc;
        final Vec3 slot = Stage.point(computer, disc.getCenter().x, disc.maxY, disc.minZ);
        stage.click(slot, AtrfWeather.SUITE.toStack());
        stage.part(computer, Slot.DISC, AtrfWeather.SUITE.toStack());
        scene.idle(16);
        stage.say("The disc has the programs. Put it in the drive and choose Install Weather in the start menu", slot);
        stage.text(computer, "~# weather_");
        scene.idle(16);
        for (int i = 0; i < 12; i++) {
            stage.radar(computer, i, 1);
            scene.idle(4);
        }
        final int time = stage.start("Then choose Weather. It shows the radar with every storm, where each one goes, and when it gets here", screen);
        for (int i = 12; i < 12 + time / 4; i++) {
            stage.radar(computer, i, 1);
            scene.idle(4);
        }
        stage.text(computer, "~# weather now", "61 F, dry, wind calm", "~# weather storms", "1 storm, 8 min away", "~# _");
        stage.say("Without a graphics card, the same is there as text: weather now, weather storms and weather alerts", screen);
        scene.markAsFinished();
    }

    private static void stick(SceneBuilder scene, SceneBuildingUtil util) {
        final Stage stage = new Stage(scene, util, "stick", "A radar for the USB socket", 3, 1.9F);
        final BlockPos computer = new BlockPos(2, 1, 1), desk = new BlockPos(1, 1, 1);
        stage.desk(computer, desk).ready();
        final Vec3 screen = Stage.point(desk, 8, 10, 5);
        final var box = Chassis.DELLSLATE_433D.usb;
        final Vec3 usb = Stage.point(computer, box.getCenter().x, box.maxY, box.minZ);

        stage.show(desk, computer);
        stage.text(computer, "~# _");
        stage.click(usb, AtrfWeather.STICK.toStack());
        stage.part(computer, Slot.USB, AtrfWeather.STICK.toStack());
        scene.idle(16);
        stage.say("This stick is a small radar and weather station. It goes in the USB socket, and needs no cable", usb);
        final int time = stage.start("The weather programs use it like a large radar, but it sees only 512 blocks, less sharply, and it is slower", screen);
        for (int i = 0; i < time / 6; i++) {
            stage.radar(computer, i, 4);
            scene.idle(6);
        }
        scene.idle(10);
        scene.overlay().showControls(screen, Pointing.DOWN, 90).rightClick().whileSneaking().withItem(AtRf.LAPTOP_ITEM.toStack());
        stage.say("It is made for a laptop in your hands. Hold the stick in the other hand, sneak, and use the laptop in the air", usb);
        stage.say("Then it shows the weather around you while you walk. The battery lasts half as long with it", screen);
        scene.markAsFinished();
    }

    // ---------------------------------------------------------------- how a scene is written

    /** One scene while it is written: first the blocks, then {@link #ready}, and after that every call adds to the timeline. Everything looks to the north. */
    private record Stage(SceneBuilder scene, SceneBuildingUtil util, PonderLevel level) {
        private static final int WIDTH = 256, HEIGHT = 176;

        Stage(SceneBuilder scene, SceneBuildingUtil util, String id, String title, int size, float scale) {
            this(scene, util, scene.getScene().getWorld());
            scene.title(id, title);
            scene.configureBasePlate(0, 0, size);
            scene.scaleSceneView(scale);
        }

        static Vec3 point(BlockPos pos, double x, double y, double z) {
            return new Vec3(pos.getX() + x / 16, pos.getY() + y / 16, pos.getZ() + z / 16);
        }

        /** While the texts are collected there is no level. */
        Stage put(BlockPos pos, BlockState state) {
            if (level != null) level.setBlock(pos, state, Block.UPDATE_CLIENTS);
            return this;
        }

        /** A computer that is on, and its monitor, keyboard and mouse next to it. */
        Stage desk(BlockPos computer, BlockPos desk) {
            put(computer, pieces(Piece.CASE).setValue(DeskBlock.ON, true));
            put(desk, pieces(Piece.MONITOR, Piece.KEYBOARD, Piece.MOUSE).setValue(DeskBlock.LIT, true));
            if (level != null && level.getBlockEntity(computer) instanceof CabledBlockEntity block)
                for (int cable : new int[]{ComputerBlockEntity.DISPLAY, ComputerBlockEntity.KEYBOARD, ComputerBlockEntity.MOUSE}) block.plug(cable, desk);
            return this;
        }

        private static BlockState pieces(Piece... pieces) {
            BlockState state = AtRf.DESK.get().defaultBlockState().setValue(DeskBlock.FACING, Direction.NORTH);
            for (Piece piece : Piece.values()) state = state.setValue(piece.property, Arrays.asList(pieces).contains(piece));
            return state;
        }

        void ready() {
            if (level != null) level.createBackup();
            scene.showBasePlate();
            scene.idle(10);
        }

        private Selection at(BlockPos pos) {
            return util.select().position(pos);
        }

        void show(BlockPos... all) {
            for (BlockPos pos : all) {
                scene.world().showSection(at(pos), Direction.DOWN);
                scene.idle(4);
            }
            scene.idle(8);
        }

        /** A sentence that points at something, and enough time to read it. */
        void say(String text, Vec3 point) {
            scene.idle(start(text, point));
        }

        /** The same, while something else goes on. Returns how long the caller has to wait. */
        int start(String text, Vec3 point) {
            final int time = Math.max(60, 30 + text.length());
            scene.overlay().showText(time).text(text).pointAt(point).placeNearTarget().attachKeyFrame();
            scene.idle(10);
            return time;
        }

        void click(Vec3 point, int ticks) {
            scene.overlay().showControls(point, Pointing.DOWN, ticks).rightClick();
            scene.idle(12);
        }

        void click(Vec3 point, ItemStack item) {
            scene.overlay().showControls(point, Pointing.DOWN, 24).rightClick().withItem(item);
            scene.idle(12);
        }

        void state(BlockPos pos, UnaryOperator<BlockState> change) {
            scene.world().modifyBlock(pos, change, false);
        }

        void warn(BlockPos pos, boolean on) {
            state(pos, state -> state.setValue(WeatherBlock.WARNING, on));
        }

        private void data(BlockPos pos, Consumer<CompoundTag> change) {
            scene.world().modifyBlockEntityNBT(at(pos), BlockEntity.class, change);
        }

        /** What the weather radio shows. */
        void display(BlockPos radio, String text) {
            data(radio, tag -> tag.putString("display", text));
        }

        void plug(BlockPos computer, BlockPos port) {
            scene.world().modifyBlockEntity(computer, CabledBlockEntity.class, block -> {
                block.plug(0, port);
                block.plugTicks[0] = 0;
            });
        }

        void part(BlockPos computer, Slot slot, ItemStack part) {
            data(computer, tag -> {
                final ListTag parts = tag.getList("parts", CompoundTag.TAG_COMPOUND);
                final CompoundTag entry = (CompoundTag) part.save(scene.world().getHolderLookupProvider());
                entry.putByte("slot", (byte) slot.index);
                parts.add(entry);
                tag.put("parts", parts);
            });
        }

        private void paint(BlockPos computer, Consumer<byte[]> painter) {
            scene.world().modifyBlockEntity(computer, ComputerBlockEntity.class, desk -> {
                PAINTED.add(desk);
                final byte[] dots = new byte[WIDTH * HEIGHT];
                painter.accept(dots);
                desk.screen.width = WIDTH;
                desk.screen.height = HEIGHT;
                desk.screen.dots = dots;
                desk.screen.dirtyDots = new int[]{0, 0, WIDTH, HEIGHT};
            });
        }

        /** Letters on the screen of a computer, larger than real ones, because scenes are small. */
        void text(BlockPos computer, String... lines) {
            paint(computer, dots -> {
                for (int row = 0; row < lines.length; row++) write(dots, 0, row * 16, 15, lines[row]);
            });
            scene.idle(4);
        }

        private static void write(byte[] dots, int x0, int y0, int ink, String text) {
            for (int i = 0; i < text.length(); i++) {
                final byte[] glyph = Gpu.glyph(text.charAt(i));
                for (int y = 0; y < 16; y++)
                    for (int x = 0; x < 8; x++) if ((glyph[y] >> 7 - x & 1) != 0) dots[(y0 + y) * WIDTH + x0 + i * 8 + x] = (byte) ink;
            }
        }

        private static int color(int r, int g, int b) {
            return 16 + r * 36 + g * 6 + b;
        }

        /** The radar page: a storm with rain around it that comes nearer from picture to picture. Cells of a small radar are larger. */
        void radar(BlockPos computer, int step, int rough) {
            paint(computer, dots -> {
                final int cell = 4 * Math.max(1, rough / 2), middle = HEIGHT / 2;
                final double angle = step * 0.35;
                for (int y = 0; y < HEIGHT; y++) {
                    for (int x = 0; x < HEIGHT; x++) {
                        final double cx = x / cell * cell + cell / 2.0 - middle, cy = y / cell * cell + cell / 2.0 - middle, sx = cx + 46 - step * 0.8, sy = cy + 34 - step * 0.6;
                        if (Math.hypot(x - middle, y - middle) > 86) continue;
                        final double wave = 7 * Math.sin(cx * 0.19) + 6 * Math.cos(cy * 0.23 + 1), core = Math.hypot(sx, sy * 1.3) + wave, band = Math.abs(sx * 0.6 - sy + 14) + wave;
                        final double rain = Math.max(46 - core, 24 - band);
                        dots[y * WIDTH + x] = (byte) (rain > 34 ? color(5, 0, 0) : rain > 26 ? color(5, 3, 0) : rain > 18 ? color(5, 5, 0) : rain > 10 ? color(0, 4, 0) : rain > 3 ? color(0, 2, 0) : color(0, 0, 1));
                    }
                }
                for (double a = 0; a < Math.PI * 2; a += 0.004) for (int ring = 28; ring <= 84; ring += 28) dot(dots, middle, a, ring, color(1, 2, 2));
                for (double r = 0; r < 85; r += 0.5) dot(dots, middle, angle, r, color(2, 5, 3));
                for (int i = -2; i <= 2; i++) dots[middle * WIDTH + middle + i] = dots[(middle + i) * WIDTH + middle] = 15;
                write(dots, 184, 4, 15, "RADAR");
                write(dots, 184, 28, color(5, 5, 0), "1 storm");
                write(dots, 184, 44, color(3, 4, 4), (9 - step / 10) + " min");
                write(dots, 184, 60, color(3, 4, 4), "from NW");
                for (int i = 0; i < 5; i++) for (int y = 0; y < 8; y++) for (int x = 0; x < 12; x++)
                    dots[(156 + y) * WIDTH + 184 + i * 12 + x] = (byte) new int[]{color(0, 2, 0), color(0, 4, 0), color(5, 5, 0), color(5, 3, 0), color(5, 0, 0)}[i];
            });
        }

        private static void dot(byte[] dots, int middle, double angle, double far, int ink) {
            dots[(int) (middle - Math.cos(angle) * far) * WIDTH + (int) (middle + Math.sin(angle) * far)] = (byte) ink;
        }
    }
}
