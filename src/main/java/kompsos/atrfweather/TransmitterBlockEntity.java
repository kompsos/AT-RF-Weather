package kompsos.atrfweather;

import kompsos.atrf.block.Spot;
import kompsos.atrf.radio.Air;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Reads the weather out loud around the clock, and interrupts itself for warnings. A computer can add a forecast and a message. */
public final class TransmitterBlockEntity extends BlockEntity {
    static final int LOWEST = 162_400, HIGHEST = 162_550;
    /** A hundred watts, and an antenna that is six decibels better than a whip. */
    private static final double POWER = 20, GAIN = 6;
    /** A forecast is read for this many ticks, then it is too old. */
    private static final int FRESH = 6000;
    static final String TEST = "WEEKLY TEST";
    /** The test is on every seventh day, at eleven. When a warning is on the air then, there is time for it until one. */
    private static final int WEEK = 7, ELEVEN = 5000, ONE = 7000;

    private final Announcer announcer = new Announcer();
    private Air.Antenna antenna;
    private boolean on;
    private int khz = LOWEST;
    private String forecast = "", message = "";
    private long forecastAt;
    private Set<String> warned = new HashSet<>();
    private Alert first;
    /** The day of the last weekly test, and whether there is one right now. */
    private long tested = -1;
    private boolean testing;

    public TransmitterBlockEntity(BlockPos pos, BlockState state) {
        super(AtrfWeather.TRANSMITTER_ENTITY.get(), pos, state);
    }

    boolean on() {
        return on;
    }

    int khz() {
        return khz;
    }

    /** Every place has its own name on the air. */
    String call() {
        final int n = Math.floorMod(worldPosition.hashCode() * 31, 26 * 26 * 90);
        return "W" + (char) ('A' + n % 26) + (char) ('A' + n / 26 % 26) + (10 + n / 676);
    }

    void on(boolean on) {
        if (this.on == on) return;
        this.on = on;
        announcer.stop();
        testing = false;
        warned.clear();
        if (!on) WeatherBlock.lamp(level, worldPosition, false);
        WeatherBlock.lamp(level, worldPosition, TransmitterBlock.ON, on);
        setChanged();
    }

    void tune(int khz) {
        this.khz = khz > HIGHEST ? LOWEST : LOWEST + Math.max(0, khz - LOWEST) / 25 * 25;
        setChanged();
    }

    void forecast(String text) {
        forecast = text;
        forecastAt = level.getGameTime();
        setChanged();
    }

    void message(String text) {
        message = text;
        setChanged();
    }

    void tick() {
        if (!on) return;
        ChunkKeeper.hold(this);
        final long now = level.getGameTime();
        final Site site = Site.of((ServerLevel) level, Spot.block(worldPosition));
        if (now % 20 == 0) warn(site);
        if (!announcer.busy()) testing = false;
        test(site);
        if (!announcer.busy()) read(site);
        final short[] sound = announcer.tick();
        if (antenna == null) antenna = new Air.Antenna(level, worldPosition.getX() + 0.5, worldPosition.getY() + 1.8, worldPosition.getZ() + 0.5, GAIN, Double.NaN);
        final List<byte[]> frames = now % 10 != 0 ? List.of()
                : List.of((ReceiverBlockEntity.MARK + (first == null ? "-|" : first.code() + "|" + first.title()) + "|" + (testing ? TEST : announcer.line())).getBytes(StandardCharsets.UTF_8));
        Air.WORLD.send(now, new Air.Emission(antenna, khz, Air.Mode.FM, POWER, new Air.Burst(sound, this, frames), null));
    }

    /** Starts at once with a warning that is new. */
    private void warn(Site site) {
        final List<Alert> alerts = site.alerts;
        final Set<String> keys = new HashSet<>();
        for (Alert a : alerts) keys.add(a.key());
        final List<Alert> fresh = alerts.stream().filter(a -> !warned.contains(a.key())).toList();
        final boolean over = !warned.isEmpty() && keys.isEmpty();
        first = alerts.isEmpty() ? null : alerts.getFirst();
        WeatherBlock.lamp(level, worldPosition, first != null);
        WeatherBlock.lamp(level, worldPosition, TransmitterBlock.ON, true); // Also one that an older version switched on.
        warned = keys;
        if (!fresh.isEmpty()) {
            announcer.stop();
            testing = false;
            for (Alert a : fresh) {
                announcer.data(header(a.code(), level.getDayTime(), call()));
                announcer.warningTone();
                announcer.say("The weather service has issued a " + a.title() + " for this area. " + a.text());
                announcer.say(a.title() + ". " + a.text());
                announcer.data("NNNN");
            }
        } else if (over) {
            announcer.stop();
            announcer.say("The weather warning for this area has ended.");
        }
    }

    /** What a warning starts with: who sends it, what it is, for how long, since when, and the station. The time is that of the world. */
    static String header(String code, long time, String call) {
        final long day = Math.floorDiv(time + 6000, 24000L), clock = Math.floorMod(time + 6000, 24000L);
        return String.format(java.util.Locale.ROOT, "ZCZC-WXR-%s-000000+0015-%03d%02d%02d-%s/MC-", code, day % 365 + 1, clock / 1000, clock % 1000 * 60 / 1000, call);
    }

    /** Once a week the station shows that it works. Receivers that wait for warnings stay silent. */
    private void test(Site site) {
        final long day = level.getDayTime() / 24000, clock = level.getDayTime() % 24000;
        if (day == tested || day % WEEK != WEEK - 1 || clock < ELEVEN || clock >= ONE || !site.alerts.isEmpty()) return;
        tested = day;
        testing = true;
        setChanged();
        announcer.stop();
        announcer.data(header("RWT", level.getDayTime(), call()));
        announcer.say("This is the weekly test of this weather radio station, and there is no danger.");
        announcer.data("NNNN");
    }

    private void read(Site site) {
        final String name = String.join(" ", call().substring(0, 3).split("")) + " " + call().substring(3);
        announcer.say("This is weather radio station " + name + ", broadcasting on " + megahertz() + " megahertz.");
        for (Alert a : site.alerts) announcer.say("A " + a.title() + " is in effect. " + a.text());
        final Site.Observation o = site.observation;
        if (o == null) {
            announcer.say("There is no weather here.");
            return;
        }
        final String sky = switch (o.falling()) {
            case "none" -> "It is dry";
            case "snow" -> "Snow is falling";
            case "hail" -> "Hail is falling";
            case "sleet" -> "Sleet is falling";
            case "freezing-rain" -> "Freezing rain is falling";
            case "wintry-mix" -> "Snow and rain are falling";
            default -> (o.rain() > 0.5 ? "Heavy rain" : "Rain") + " is falling";
        };
        announcer.say("The current weather at the station. " + sky + ". The temperature is " + degrees(o.temperature()) + ". The dew point is " + Math.round(o.dewpoint())
                + ". Humidity " + Math.round(o.humidity()) + " percent. " + (o.wind() < 2 ? "The wind is calm. " : "The wind is from the " + Alert.wind(o.from()) + " at " + Math.round(o.wind()) + " miles per hour. ")
                + "Pressure " + String.format(java.util.Locale.ROOT, "%.1f", o.pressure() * 0.02953) + " inches.");
        final List<Site.Track> storms = site.tracks.stream().limit(3).toList();
        if (storms.isEmpty()) announcer.say("There are no storms near the station.");
        for (Site.Track t : storms) announcer.say("A " + switch (t.kind()) {
            case "squall" -> "line of storms";
            case "cyclone" -> "hurricane";
            case "firewhirl" -> "fire tornado";
            case "tornado" -> "tornado";
            default -> "storm";
        } + " is " + Alert.place(t) + ", " + Alert.way(t) + ".");
        if (!forecast.isEmpty() && level.getGameTime() - forecastAt < FRESH) announcer.say(forecast);
        if (!message.isEmpty()) announcer.say(message);
    }

    private String megahertz() {
        return WeatherBlock.megahertz(khz).replaceAll("0+$", "").replaceAll("\\.$", "");
    }

    private static String degrees(double t) {
        final long n = Math.round(t);
        return (n < 0 ? -n + " degrees below zero" : n + " degrees");
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putBoolean("on", on);
        tag.putInt("khz", khz);
        tag.putString("forecast", forecast);
        tag.putLong("forecast_at", forecastAt);
        tag.putString("message", message);
        tag.putLong("tested", tested);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        on = tag.getBoolean("on");
        khz = Math.clamp(tag.getInt("khz"), LOWEST, HIGHEST);
        forecast = tag.getString("forecast");
        forecastAt = tag.getLong("forecast_at");
        message = tag.getString("message");
        tested = tag.contains("tested") ? tag.getLong("tested") : -1;
    }
}
