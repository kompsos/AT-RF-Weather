package kompsos.atrfweather;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.TreeMap;

/** What is on the install disc. */
public final class Suite {
    private Suite() {}

    public static Map<String, byte[]> files() {
        final Map<String, byte[]> files = new TreeMap<>();
        for (String name : new String[]{"disc.menu", "install", "readme.txt", "weather.sh", "weather.c", "forecast.c"}) {
            try (InputStream in = Suite.class.getResourceAsStream("/programs/" + name)) {
                files.put(name, in.readAllBytes());
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return files;
    }
}
