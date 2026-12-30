package kompsos.atrfweather;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A warning for the area of an instrument.
 *
 * @param code three letters, as real weather radio uses them
 * @param key changes when it is worth waking people again
 */
record Alert(String code, String title, String text, String key) {
    private static final String[] WINDS = {"north", "north east", "east", "south east", "south", "south west", "west", "north west"};

    /** The direction from the instrument to a place. x goes east and z goes south. */
    static String toward(double x, double z) {
        return WINDS[Math.floorMod((int) Math.round(Math.toDegrees(Math.atan2(x, -z)) / 45), 8)];
    }

    static String wind(int degrees) {
        return WINDS[Math.floorMod(Math.round(degrees / 45f), 8)];
    }

    static String place(Site.Track t) {
        final int blocks = (int) Math.round(t.distance() / 100) * 100;
        return blocks < 100 ? "very near the station" : blocks + " blocks to the " + toward(t.x(), t.z());
    }

    static String way(Site.Track t) {
        final double speed = Math.hypot(t.vx(), t.vz());
        return speed < 10 ? "and it is not moving" : "moving " + toward(t.vx(), t.vz()) + " at " + Math.max(10, Math.round(speed / 10) * 10) + " blocks per minute";
    }

    /** The most dangerous one first, one of each kind. The storms are sorted by distance. */
    static List<Alert> of(List<Site.Track> storms, Site.Observation here) {
        final List<Alert> all = new ArrayList<>();
        for (Site.Track t : storms) if (t.tornado() && t.nearest() < 900 && t.distance() < 3000) {
            add(all, "TOR", "Tornado warning", "A tornado is " + place(t) + ", " + way(t) + ". Take cover now. Go to a basement or a small room without windows.");
        }
        for (Site.Track t : storms) if (t.kind().equals("cyclone") && t.nearest() < t.width() / 2) {
            add(all, "HUW", "Hurricane warning", "A hurricane is " + place(t) + ", " + way(t) + ". Stay inside and keep away from windows.");
        }
        for (Site.Track t : storms) if (t.kind().equals("firewhirl") && t.distance() < 1000) {
            add(all, "FRW", "Fire warning", "A fire tornado is " + place(t) + ". Leave the area now.");
        }
        for (Site.Track t : storms) if ((t.kind().equals("supercell") && t.stage() >= 1 || t.kind().equals("squall") && t.stage() >= 2) && t.nearest() < 800 && t.distance() < 3000) {
            add(all, "SVR", "Severe thunderstorm warning", "A severe thunderstorm is " + place(t) + ", " + way(t) + ". Expect strong wind, heavy rain and hail. Stay inside.");
        }
        if (here != null && here.wind() >= 50) add(all, "HWW", "High wind warning", "The wind at the station is " + Math.round(here.wind()) + " miles per hour. Stay inside.");
        for (Site.Track t : storms) if ((t.kind().equals("supercell") && t.stage() >= 2 || t.tornado()) && t.distance() < 4500) {
            if (all.stream().noneMatch(a -> a.code.equals("TOR"))) add(all, "TOA", "Tornado watch", "A tornado is possible. The storm is " + place(t) + ", " + way(t) + ". Be ready to take cover.");
        }
        return List.copyOf(all);
    }

    private static void add(List<Alert> all, String code, String title, String text) {
        if (all.stream().noneMatch(a -> a.code.equals(code))) all.add(new Alert(code, title, text, code));
    }

    static String lines(List<Alert> alerts) {
        final StringBuilder lines = new StringBuilder();
        for (Alert a : alerts) lines.append(String.format(Locale.ROOT, "%s|%s|%s\n", a.code, a.title, a.text));
        return lines.toString();
    }
}
