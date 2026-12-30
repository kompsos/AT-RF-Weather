package kompsos.atrfweather;

import kompsos.atrf.api.ComputerAddon;
import kompsos.atrf.vm.HostFiles;
import kompsos.atrf.vm.Part;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Supplier;

/** The folder /mnt/atrf/weather of one computer, with what the instruments at its serial ports measure. */
final class WeatherDevice implements ComputerAddon.Device {
    private static final byte[] NOTHING = {};
    private static final int LONGEST = 900;

    private final ComputerAddon.Computer computer;
    private final Queue<String> commands = new ConcurrentLinkedQueue<>();
    private volatile Site radar, station;
    private volatile boolean heavy;
    private volatile String info = "", heard = "", forecast = "";
    private volatile long radarRead = System.nanoTime() - 60_000_000_000L;

    WeatherDevice(ComputerAddon.Computer computer) {
        this.computer = computer;
    }

    private static byte[] resource(String name) {
        try (InputStream in = WeatherDevice.class.getResourceAsStream("/programs/" + name)) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** What a computer gets, also without a game. */
    static void programs(HostFiles files) {
        files.bytes("programs/weather", resource("weather.sh"));
        files.bytes("programs/.menu", "Weather|weather\n".getBytes(StandardCharsets.US_ASCII));
        for (String source : new String[]{"weather.c", "forecast.c"}) files.bytes("weather/source/" + source, resource(source));
    }

    @Override
    public void files(HostFiles files) {
        programs(files);
        files.text("weather/info", () -> info);
        files.text("weather/now", of(() -> station, s -> s.now));
        files.text("weather/history", of(() -> station, s -> s.history));
        files.text("weather/storms", of(() -> radar, s -> s.storms));
        files.text("weather/alerts", () -> {
            final Site site = radar != null ? radar : station;
            return site == null ? "" : site.warnings;
        });
        files.text("weather/heard", () -> heard);
        files.stream("weather/radar", () -> {
            radarRead = System.nanoTime();
            final Site site = radar;
            return site == null || !site.state.equals("on") ? NOTHING : site.radar;
        }, bytes -> {});
        // Only the big machines get what the forecast needs.
        files.stream("weather/before", () -> {
            radarRead = System.nanoTime();
            final Site site = radar;
            return site == null || !heavy ? NOTHING : site.before;
        }, bytes -> {});
        files.add("weather/forecast", () -> forecast, text -> {
            if (heavy) commands.add("forecast " + text);
        });
        files.add("weather/control", () -> "", commands::add);
    }

    private static Supplier<String> of(Supplier<Site> site, java.util.function.Function<Site, String> what) {
        return () -> {
            final Site s = site.get();
            return s == null ? "" : what.apply(s);
        };
    }

    /** Only plain letters go on the air and to other players. */
    static String clean(String text) {
        final String plain = text.replaceAll("[^ -~]+", " ").strip();
        return plain.substring(0, Math.min(LONGEST, plain.length()));
    }

    @Override
    public void tick() {
        if (!computer.on()) {
            commands.clear();
            return;
        }
        Site eye = null, ground = null, spare = null;
        TransmitterBlockEntity sender = null;
        ReceiverBlockEntity receiver = null;
        for (int port = 0; port < computer.ports(); port++) {
            final BlockPos at = computer.device(port);
            if (at == null || !computer.level().isLoaded(at)) continue;
            final BlockState block = computer.level().getBlockState(at);
            final BlockEntity entity = block.hasBlockEntity() ? computer.level().getBlockEntity(at) : null;
            if (entity instanceof TransmitterBlockEntity t && sender == null) sender = t;
            if (entity instanceof ReceiverBlockEntity r && receiver == null) receiver = r;
            if (!Site.isInstrument(block)) continue;
            final Site site = Site.of(computer.level(), at);
            if (Site.isRadar(block)) {
                if (eye == null) eye = site;
            } else if (entity instanceof TransmitterBlockEntity) spare = site;
            else if (ground == null) ground = site;
        }
        if (eye != null && System.nanoTime() - radarRead < 8_000_000_000L) eye.watch();
        radar = eye;
        station = ground != null ? ground : eye != null ? eye : spare;
        final var spec = computer.spec();
        heavy = spec.cpu() != null && spec.cpu().fit == Part.Fit.SERVER && spec.ramMb() >= 64;
        heard = receiver == null ? "" : receiver.heard();
        for (String command; (command = commands.poll()) != null; ) obey(clean(command), sender);
        info = "radar " + (eye == null ? "none" : eye.state) + "\nstation " + (station == null ? "none" : station.state)
                + "\ntransmitter " + (sender == null ? "none" : (sender.on() ? "on " : "off ") + sender.khz() + " " + sender.call())
                + "\nreceiver " + (receiver == null ? "none" : receiver.khz() + " " + receiver.strength()) + "\nheavy " + (heavy ? 1 : 0) + "\n";
    }

    private void obey(String command, TransmitterBlockEntity sender) {
        final int gap = command.indexOf(' ');
        final String what = gap < 0 ? command : command.substring(0, gap), rest = gap < 0 ? "" : command.substring(gap + 1).strip();
        if (what.equals("forecast")) forecast = rest;
        if (sender == null) return;
        switch (what) {
            case "forecast" -> sender.forecast(rest);
            case "say" -> sender.message(rest);
            case "on" -> sender.on(true);
            case "off" -> sender.on(false);
            case "tune" -> {
                if (rest.matches("\\d{6}")) sender.tune(Integer.parseInt(rest));
            }
            default -> {}
        }
    }
}
