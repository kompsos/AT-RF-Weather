package kompsos.atrfweather;

import dev.protomanly.pmweather.block.ModBlocks;
import dev.protomanly.pmweather.block.RadarBlock;
import dev.protomanly.pmweather.block.entity.RadarBlockEntity;
import dev.protomanly.pmweather.config.ServerConfig;
import dev.protomanly.pmweather.event.GameBusEvents;
import dev.protomanly.pmweather.multiblock.MultiBlock;
import dev.protomanly.pmweather.multiblock.wsr88d.WSR88DCore;
import dev.protomanly.pmweather.weather.Storm;
import dev.protomanly.pmweather.weather.ThermodynamicEngine;
import dev.protomanly.pmweather.weather.WeatherHandler;
import dev.protomanly.pmweather.weather.WindEngine;
import dev.protomanly.pmweather.weather.storms.StormTypes;
import kompsos.atrf.api.ComputerAddon;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * The weather as one instrument sees it: a radar, a weather station, a transmitter or a stick in the USB socket. Lives only while something asks for it.
 * Only calls that never load chunks are used for places away from the instrument.
 */
final class Site {
    /** Cells along one side of a radar picture. */
    static final int CELLS = 96;
    /** How many ticks the radar needs for one turn. */
    static final int TURN = 120;
    /** How many turns back the older picture for the forecast is. */
    private static final int BACK = 4;
    private static final int HEADER = 48;

    /** Weather at the place itself. Speeds in miles per hour, temperatures in degrees Fahrenheit, pressure in hectopascals. */
    record Observation(double temperature, double dewpoint, double humidity, double pressure, double wind, int from, double rain, String falling) {}

    /** A storm, with its place and its way in blocks per minute seen from the instrument. x goes east, z goes south. */
    record Track(String kind, double x, double z, double vx, double vz, int stage, double wind, double width, boolean tornado) {
        double distance() {
            return Math.hypot(x, z);
        }

        /** Minutes until it is as near as it gets, at most ten. */
        double minutes() {
            final double speed = vx * vx + vz * vz;
            return speed < 1 ? 0 : Mth.clamp(-(x * vx + z * vz) / speed, 0, 10);
        }

        /** How near it comes within the next ten minutes. */
        double nearest() {
            return Math.hypot(x + vx * minutes(), z + vz * minutes());
        }
    }

    private record Seen(Vec3 at, long tick, Vec3 speed) {}

    private static final Map<GlobalPos, Site> ALL = new HashMap<>();
    private static final int[] ORDER = order(1), ROUGH_ORDER = order(4);
    /** The stick: how far its radar sees in blocks, how many ticks a turn takes, and how many cells along one side get the same value. */
    private static final int STICK_RANGE = 512, STICK_TURN = 240, ROUGH = 4;

    private final ServerLevel level;
    /** Moves along with a stick. */
    private BlockPos pos;
    private final boolean stick;
    private final int[] order;
    /** The middle of the radar picture. */
    private double middleX, middleZ;
    private long asked;
    private long radarAsked = -1000;
    private int cell;
    private double range;
    private byte[] rain = new byte[CELLS * CELLS], motion = new byte[CELLS * CELLS];
    private final Deque<byte[]> turns = new ArrayDeque<>();
    private final Deque<String> past = new ArrayDeque<>();
    private final Map<UUID, Seen> seen = new HashMap<>();
    private String falling = "none";
    private boolean dish = true;

    Observation observation;
    List<Track> tracks = List.of();
    List<Alert> alerts = List.of();
    /** Read by computers on their own threads. */
    volatile String state = "starting", now = "", storms = "", warnings = "", history = "";
    volatile byte[] radar = new byte[0], before = new byte[0];

    private Site(ServerLevel level, BlockPos pos, boolean stick) {
        this.level = level;
        this.pos = pos.immutable();
        this.stick = stick;
        order = stick ? ROUGH_ORDER : ORDER;
        middleX = pos.getX();
        middleZ = pos.getZ();
    }

    /** What a stick at a computer sees. The one from the last tick goes on, or null. Whoever has it calls this once per tick. */
    static Site stick(Site last, ServerLevel level, BlockPos pos) {
        final Site site = last != null && last.level == level ? last : new Site(level, pos, true);
        site.moveTo(pos);
        if (site != last) site.look();
        site.tick();
        return site;
    }

    /** The picture moves on in steps of its rough cells. */
    private void moveTo(BlockPos to) {
        pos = to.immutable();
        final double size = STICK_RANGE * 2.0 / CELLS * ROUGH;
        final int x = (int) Math.round((pos.getX() - middleX) / size), z = (int) Math.round((pos.getZ() - middleZ) / size);
        if (x == 0 && z == 0) return;
        middleX += x * size;
        middleZ += z * size;
        rain = moved(rain, x * ROUGH, z * ROUGH);
        motion = moved(motion, x * ROUGH, z * ROUGH);
    }

    static byte[] moved(byte[] from, int x, int z) {
        final byte[] to = new byte[from.length];
        for (int k = Math.max(0, -z); k < Math.min(CELLS, CELLS - z); k++) for (int i = Math.max(0, -x); i < Math.min(CELLS, CELLS - x); i++) to[k * CELLS + i] = from[(k + z) * CELLS + i + x];
        return to;
    }

    static Site of(ServerLevel level, BlockPos pos) {
        final Site site = ALL.computeIfAbsent(GlobalPos.of(level.dimension(), pos.immutable()), k -> new Site(level, pos, false));
        if (site.asked == 0) {
            site.asked = level.getGameTime();
            site.look();
        }
        site.asked = level.getGameTime();
        return site;
    }

    static void tickAll() {
        ALL.values().removeIf(site -> site.level.getGameTime() - site.asked > 400);
        for (Site site : List.copyOf(ALL.values())) site.tick();
    }

    static void forget() {
        ALL.clear();
    }

    static boolean isRadar(BlockState state) {
        return state.is(ModBlocks.RADAR.get());
    }

    static boolean isInstrument(BlockState state) {
        return isRadar(state) || state.is(ModBlocks.WEATHER_STATION.get()) || state.is(ModBlocks.METAR.get()) || state.is(AtrfWeather.TRANSMITTER.get());
    }

    /** A computer runs this radar or weather station, so that it has no use and no picture of its own. Also works on the client. */
    static boolean plugged(Level level, BlockPos pos) {
        final BlockState state = level.getBlockState(pos);
        return (isRadar(state) || state.is(ModBlocks.WEATHER_STATION.get())) && ComputerAddon.plugged(level, pos);
    }

    static void onRightClick(PlayerInteractEvent.RightClickBlock event) {
        if (!plugged(event.getLevel(), event.getPos())) return;
        event.setUseBlock(TriState.FALSE); // What is in the hand still works, such as a cable.
        if (event.getLevel().isClientSide && event.getHand() == InteractionHand.MAIN_HAND && event.getItemStack().isEmpty()) {
            event.getEntity().displayClientMessage(Component.translatable("message.atrf_weather.plugged"), true);
        }
    }

    /** A computer looks at the radar picture. Without that it isn't made. */
    void watch() {
        radarAsked = level.getGameTime();
    }

    private WeatherHandler weather() {
        return ServerConfig.validDimensions != null && ServerConfig.validDimensions.contains(level.dimension()) ? GameBusEvents.MANAGERS.get(level.dimension()) : null;
    }

    private void tick() {
        final long time = level.getGameTime();
        if (time % 20 == 0) look();
        if (observation != null && time % 600 == 0) {
            past.add(String.format(Locale.ROOT, "%d %.1f %.1f %.1f %.0f %.2f", level.getDayTime(), observation.temperature, observation.dewpoint, observation.pressure, observation.wind, observation.rain));
            if (past.size() > 80) past.poll();
            history = String.join("\n", past) + "\n";
        }
        final WeatherHandler weather = weather();
        if (weather != null && range > 0 && state.equals("on") && time - radarAsked < 200) turn(weather);
    }

    private void look() {
        final WeatherHandler weather = weather();
        if (!level.isLoaded(pos)) {
            state = "away";
            return;
        }
        if (weather == null) {
            state = "no-weather";
            observation = null;
            tracks = List.of();
            alerts = List.of();
            now = storms = warnings = "";
            return;
        }
        final BlockState block = level.getBlockState(pos);
        range = 0;
        String is = "on";
        if (stick) range = STICK_RANGE;
        else if (isRadar(block)) {
            range = 2048;
            if (level.getBlockEntity(pos) instanceof RadarBlockEntity radar && radar.hasRangeUpgrade) range *= 4;
            if (!block.getValue(RadarBlock.ON) && !plugged(level, pos)) is = "off"; // The computer runs it, whatever its own switch says.
            else if (ServerConfig.requireWSR88D) {
                if (level.getGameTime() % 200 == 0 || state.equals("starting")) dish = dishNear();
                if (!dish) is = "no-dish";
            }
        }
        observe(weather);
        final double far = range > 0 ? is.equals("on") ? range * 1.4 : 0 : 3000;
        follow(weather, far);
        alerts = Alert.of(tracks, observation);
        warnings = Alert.lines(alerts);
        final StringBuilder lines = new StringBuilder();
        for (Track t : tracks) lines.append(String.format(Locale.ROOT, "%s %.0f %.0f %.0f %.0f %d %.0f %.0f%n", t.kind, t.x, t.z, t.vx, t.vz, t.stage, t.wind, t.width).replace("\r", ""));
        storms = lines.toString();
        state = is;
        if (time() % 40 == 0 && radar.length > 0) publish();
    }

    private long time() {
        return level.getGameTime();
    }

    private void observe(WeatherHandler weather) {
        final Vec3 at = pos.getCenter();
        final var point = ThermodynamicEngine.samplePoint(weather, at, level, null, 0);
        final Vec3 wind = WindEngine.getWind(at, level, false, false, false, true, false, pos.getY() + 32); // See turn().
        final double rain = finite(weather.getPrecipitation(at)), hail = finite(weather.getHail(at));
        if (rain < 0.02) falling = "none";
        else if (falling.equals("none") || time() % 200 == 0) {
            falling = ThermodynamicEngine.getPrecipitationType(weather, at, level, 0).name().toLowerCase(Locale.ROOT).replace('_', '-');
        }
        observation = new Observation(fahrenheit(point.temperature()), fahrenheit(point.dewpoint()), ThermodynamicEngine.getHumidity(point.temperature(), point.dewpoint()) * 100,
                point.pressure(), finite(wind.horizontalDistance()), Math.floorMod((int) Math.round(Math.toDegrees(Math.atan2(-wind.x, wind.z))), 360), rain, hail > 0.1 ? "hail" : falling);
        now = String.format(Locale.ROOT, "temperature %.0f\ndewpoint %.0f\nhumidity %.0f\npressure %.1f\nwind %.0f\nfrom %d\nrain %.2f\nfalling %s\ntime %d\nplace %d %d\n",
                observation.temperature, observation.dewpoint, observation.humidity, observation.pressure, observation.wind, observation.from, observation.rain, observation.falling,
                level.getDayTime(), pos.getX(), pos.getZ());
    }

    private static double fahrenheit(double celsius) {
        return finite(celsius) * 9 / 5 + 32;
    }

    private static double finite(double v) {
        return Double.isFinite(v) ? v : 0;
    }

    private void follow(WeatherHandler weather, double far) {
        final List<Track> found = new ArrayList<>();
        final long time = time();
        for (Storm storm : List.copyOf(weather.getStorms())) {
            if (storm.visualOnly || storm.dead || storm.position == null) continue;
            Seen last = seen.get(storm.uuid);
            if (last == null) seen.put(storm.uuid, last = new Seen(storm.position, time, Vec3.ZERO));
            else if (time - last.tick >= 200 || last.speed == Vec3.ZERO && time - last.tick >= 40) {
                Vec3 speed = storm.position.subtract(last.at).scale(1200.0 / (time - last.tick));
                if (speed.horizontalDistance() > 6000) speed = Vec3.ZERO; // It was moved by a command.
                seen.put(storm.uuid, last = new Seen(storm.position, time, speed));
            }
            final double x = storm.position.x - pos.getX(), z = storm.position.z - pos.getZ();
            if (Math.hypot(x, z) > far + (storm.is(StormTypes.CYCLONE) ? storm.maxWidth : 0)) continue;
            final String kind = storm.is(StormTypes.CYCLONE) ? "cyclone" : storm.is(StormTypes.SQUALL) ? "squall" : storm.is(StormTypes.FIRE_WHIRL) ? "firewhirl" : storm.isTornadic() ? "tornado" : "supercell";
            found.add(new Track(kind, x, z, last.speed.x, last.speed.z, storm.stage, storm.windspeed, storm.is(StormTypes.CYCLONE) ? storm.maxWidth : storm.width, storm.is(StormTypes.SUPERCELL) && storm.isTornadic()));
        }
        seen.values().removeIf(s -> time - s.tick > 600);
        found.sort(Comparator.comparingDouble(Track::distance));
        tracks = List.copyOf(found.subList(0, Math.min(24, found.size())));
    }

    /** Looks for a finished radar dish as far away as the weather mod does. */
    private boolean dishNear() {
        final int x = pos.getX() >> 4, z = pos.getZ() >> 4;
        for (int i = x - 4; i <= x + 4; i++) for (int k = z - 8; k <= z + 8; k++) {
            final LevelChunk chunk = level.getChunkSource().getChunkNow(i, k);
            if (chunk == null) continue;
            for (LevelChunkSection section : chunk.getSections()) {
                if (section.hasOnlyAir() || !section.maybeHas(s -> s.getBlock() instanceof WSR88DCore && s.getValue(MultiBlock.COMPLETED))) continue;
                for (int j = 0; j < 4096; j++) {
                    final BlockState s = section.getBlockState(j & 15, j >> 8, j >> 4 & 15);
                    if (s.getBlock() instanceof WSR88DCore && s.getValue(MultiBlock.COMPLETED)) return true;
                }
            }
        }
        return false;
    }

    /** The cells in the order in which the beam passes them, clockwise from the north. */
    private static int[] order(int step) {
        final Integer[] cells = new Integer[CELLS / step * (CELLS / step)];
        for (int i = 0; i < cells.length; i++) cells[i] = i / (CELLS / step) * step * CELLS + i % (CELLS / step) * step;
        Arrays.sort(cells, Comparator.comparingDouble(i -> (Math.atan2(i % CELLS - CELLS / 2 + 0.5, CELLS / 2 - 0.5 - i / CELLS) + 2 * Math.PI) % (2 * Math.PI)));
        return Arrays.stream(cells).mapToInt(Integer::intValue).toArray();
    }

    private void turn(WeatherHandler weather) {
        final double size = range * 2 / CELLS;
        for (int n = 0; n < order.length / (stick ? STICK_TURN : TURN) + 1; n++) {
            final int i = order[cell];
            final double half = stick ? ROUGH / 2.0 : 0.5, x = (i % CELLS - CELLS / 2.0 + half) * size, z = (i / CELLS - CELLS / 2.0 + half) * size;
            final Vec3 at = new Vec3(middleX + x, 64, middleZ + z);
            final double wet = finite(weather.getPrecipitation(at)), hail = finite(weather.getHail(at));
            double echo = wet < 0.01 ? 0 : 12 + 43 * Math.pow(wet, 0.6) + 15 * hail + (level.random.nextDouble() * 3 - 1.5) * (stick ? 3 : 1);
            echo = Mth.clamp(echo, 0, 80);
            rain[i] = (byte) echo;
            motion[i] = 0;
            if (echo > 5) {
                // Said to be well below the ground, so that the wind engine doesn't look at chunks that aren't loaded.
                final Vec3 wind = WindEngine.getWind(at, level, false, false, false, true, false, 200);
                motion[i] = (byte) (128 + Mth.clamp(Math.round(finite((wind.x * x + wind.z * z) / Math.max(1, Math.hypot(x, z)))), -127, 127));
            }
            if (stick) for (int k = 0; k < ROUGH * ROUGH; k++) {
                rain[i + k / ROUGH * CELLS + k % ROUGH] = rain[i];
                motion[i + k / ROUGH * CELLS + k % ROUGH] = motion[i];
            }
            if (++cell < order.length) continue;
            cell = 0;
            if (stick) continue; // It gives nothing to work out a forecast from.
            turns.add(rain.clone());
            if (turns.size() > BACK + 1) turns.poll();
            if (turns.size() > 1) before = file(turns.size() - 1, turns.peekFirst(), turns.peekLast());
        }
        publish(); // Fast computers show the beam moving.
    }

    private void publish() {
        radar = file(0, rain, motion);
    }

    /** "WX cells blocks-per-cell ticks-between angle", filled up with spaces, and two pictures with a byte per cell. */
    private byte[] file(int turnsApart, byte[] a, byte[] b) {
        final byte[] all = new byte[HEADER + a.length + b.length];
        Arrays.fill(all, 0, HEADER, (byte) ' ');
        final byte[] head = String.format(Locale.ROOT, "WX %d %.1f %d %d", CELLS, range * 2 / CELLS, turnsApart * TURN, cell * 360 / order.length).getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(head, 0, all, 0, head.length);
        all[HEADER - 1] = '\n';
        System.arraycopy(a, 0, all, HEADER, a.length);
        System.arraycopy(b, 0, all, HEADER + a.length, b.length);
        return all;
    }
}
