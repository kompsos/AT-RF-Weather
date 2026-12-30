package kompsos.atrfweather;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeMap;

/** What is on the install disc. */
public final class Suite {
    private Suite() {}

    public static Map<String, byte[]> files() {
        final Map<String, byte[]> files = new TreeMap<>();
        for (String name : new String[]{"disc.menu", "install", "readme.txt", "weather.sh", "weather.c", "forecast.c"}) {
            try (InputStream in = Suite.class.getResourceAsStream("/programs/" + name)) {
                // Git may have given the files the line ends of Windows, which the computers in the game take for a part of the words.
                files.put(name, new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r", "").getBytes(StandardCharsets.UTF_8));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return files;
    }
}
