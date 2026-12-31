package kompsos.atrfweather;

import kompsos.atrf.block.Conditions;

import java.util.HashSet;
import java.util.Set;

import static dev.protomanly.pmweather.weather.effects.Lightning.LIGHTNING_FUTURES;
import static dev.protomanly.pmweather.weather.effects.Lightning.LightningFuture;

/** Lets radios hear the lightning of the storms. These have a list of what is about to strike. */
final class Lightning {
    private static Set<LightningFuture> waiting = new HashSet<>();
    /** AT/RF 0.18 doesn't know lightning yet. */
    private static boolean known = true;

    private Lightning() {}

    static void tick() {
        if (!known || LIGHTNING_FUTURES.isEmpty() && waiting.isEmpty()) return;
        final Set<LightningFuture> now = new HashSet<>(LIGHTNING_FUTURES);
        try {
            for (LightningFuture bolt : waiting) if (!now.contains(bolt)) Conditions.lightning(bolt.level(), bolt.pos().getCenter());
        } catch (LinkageError e) {
            known = false;
        }
        waiting = now;
    }

    static void forget() {
        waiting = new HashSet<>();
    }
}
