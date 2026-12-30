package kompsos.atrfweather;

import kompsos.atrf.radio.Tone;
import kompsos.atrf.vm.HostFiles;

import java.io.ByteArrayOutputStream;

/** For tests without the game. */
public final class Preview {
    public static void programs(HostFiles files) {
        WeatherDevice.programs(files);
    }

    /** A warning and a report as sound with 16 bits, least byte first. */
    public static byte[] station() {
        final Announcer station = new Announcer();
        station.data("ZCZC-WXR-TOR-000000+0015-WAB42-");
        station.warningTone();
        station.say("The weather service has issued a Tornado warning for this area. A tornado is 800 blocks to the south west, moving north east at 120 blocks per minute. Take cover now.");
        station.data("NNNN");
        station.say("This is weather radio station W A B 42, broadcasting on 162.4 megahertz. The current weather at the station. It is dry. The temperature is 72 degrees. The dew point is 58. Humidity 60 percent. The wind is from the north west at 12 miles per hour. Pressure 29.9 inches.");
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        while (station.busy() && out.size() < Tone.RATE * 240) for (short s : station.tick()) {
            out.write(s);
            out.write(s >> 8);
        }
        return out.toByteArray();
    }
}
