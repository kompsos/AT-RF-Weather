package kompsos.atrfweather;

import kompsos.atrf.radio.Tone;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Speaks English the way the machines of the 1990s did: a buzz and a hiss go through three resonances that move from sound to
 * sound. Words come from a list, and by simple rules when they aren't in it.
 */
final class Voice {
    /** Three resonances in hertz, how loud the buzz and the hiss are, where the hiss is, and milliseconds. */
    private record Sound(double f1, double f2, double f3, double buzz, double hiss, double place, int time) {}

    private static final Map<String, Sound[]> SOUNDS = new HashMap<>();
    private static final Map<String, String> WORDS = new HashMap<>();
    private static final String[] SMALL = {"zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve", "thirteen",
            "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen"}, TENS = {"", "", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety"};
    private static final Sound SILENCE = new Sound(500, 1500, 2500, 0, 0, 2500, 60);

    private static void sound(String name, double... v) {
        final Sound[] parts = new Sound[v.length / 7];
        for (int i = 0; i < parts.length; i++) parts[i] = new Sound(v[i * 7], v[i * 7 + 1], v[i * 7 + 2], v[i * 7 + 3], v[i * 7 + 4], v[i * 7 + 5], (int) v[i * 7 + 6]);
        SOUNDS.put(name, parts);
    }

    static {
        sound("IY", 280, 2250, 2900, 1, 0, 0, 115);
        sound("IH", 400, 1950, 2550, 1, 0, 0, 80);
        sound("EH", 540, 1800, 2500, 1, 0, 0, 95);
        sound("AE", 670, 1700, 2450, 1, 0, 0, 125);
        sound("AA", 730, 1100, 2450, 1, 0, 0, 125);
        sound("AO", 580, 880, 2500, 1, 0, 0, 125);
        sound("AH", 620, 1220, 2550, 1, 0, 0, 85);
        sound("AX", 500, 1400, 2500, 0.8, 0, 0, 55);
        sound("UH", 450, 1050, 2300, 1, 0, 0, 85);
        sound("UW", 310, 950, 2300, 1, 0, 0, 115);
        sound("ER", 470, 1300, 1650, 1, 0, 0, 125);
        sound("EY", 480, 1900, 2500, 1, 0, 0, 80, 330, 2200, 2750, 1, 0, 0, 70);
        sound("AY", 720, 1200, 2500, 1, 0, 0, 90, 400, 1950, 2600, 1, 0, 0, 80);
        sound("OW", 540, 1000, 2400, 1, 0, 0, 80, 380, 850, 2350, 1, 0, 0, 75);
        sound("AW", 720, 1250, 2450, 1, 0, 0, 90, 440, 950, 2350, 1, 0, 0, 80);
        sound("OY", 540, 900, 2400, 1, 0, 0, 90, 400, 1900, 2550, 1, 0, 0, 80);
        sound("M", 270, 1050, 2200, 0.45, 0, 0, 75);
        sound("N", 270, 1600, 2600, 0.45, 0, 0, 65);
        sound("NG", 280, 2000, 2600, 0.45, 0, 0, 80);
        sound("L", 360, 1050, 2750, 0.8, 0, 0, 65);
        sound("R", 370, 1150, 1600, 0.8, 0, 0, 65);
        sound("W", 300, 680, 2250, 0.7, 0, 0, 65);
        sound("Y", 270, 2250, 2950, 0.7, 0, 0, 55);
        sound("HH", 500, 1500, 2500, 0, 0.18, 1500, 60);
        sound("S", 320, 1600, 2600, 0, 0.42, 4700, 105);
        sound("Z", 300, 1600, 2600, 0.4, 0.26, 4700, 80);
        sound("SH", 320, 1800, 2500, 0, 0.45, 2700, 105);
        sound("ZH", 300, 1800, 2500, 0.4, 0.26, 2700, 80);
        sound("F", 320, 1100, 2300, 0, 0.16, 3800, 90);
        sound("V", 290, 1100, 2300, 0.45, 0.08, 3800, 60);
        sound("TH", 320, 1400, 2600, 0, 0.14, 4300, 85);
        sound("DH", 290, 1400, 2600, 0.45, 0.07, 4300, 45);
        sound("P", 300, 900, 2200, 0, 0, 900, 65, 400, 1000, 2300, 0, 0.3, 1000, 22);
        sound("B", 220, 900, 2200, 0.16, 0, 900, 55, 350, 950, 2250, 0.5, 0.12, 900, 12);
        sound("T", 300, 1700, 2600, 0, 0, 4000, 55, 350, 1750, 2650, 0, 0.42, 4000, 28);
        sound("D", 220, 1700, 2600, 0.16, 0, 3800, 45, 330, 1700, 2600, 0.5, 0.16, 3800, 13);
        sound("K", 300, 1900, 2300, 0, 0, 2000, 60, 350, 1850, 2300, 0, 0.42, 2000, 32);
        sound("G", 220, 1900, 2300, 0.16, 0, 2000, 50, 330, 1850, 2300, 0.5, 0.16, 2000, 16);
        sound("CH", 300, 1800, 2500, 0, 0, 2700, 50, 320, 1800, 2500, 0, 0.45, 2700, 75);
        sound("JH", 220, 1800, 2500, 0.16, 0, 2700, 45, 300, 1800, 2500, 0.4, 0.3, 2700, 55);
        try (var in = new BufferedReader(new InputStreamReader(Voice.class.getResourceAsStream("/words.txt"), StandardCharsets.US_ASCII))) {
            for (String line; (line = in.readLine()) != null; ) {
                final int gap = line.indexOf(' ');
                if (gap > 0) WORDS.put(line.substring(0, gap), line.substring(gap + 1));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private final Deque<Sound> waiting = new ArrayDeque<>();
    private Sound now = SILENCE;
    private int left, spoken;
    private double phase, f1 = 500, f2 = 1500, f3 = 2500, buzz, hiss, place = 2500;
    private final double[] y1 = new double[4], y2 = new double[4], a = new double[4], b = new double[4], c = new double[4];
    private long noise = 88172645463325252L;

    boolean busy() {
        return left > 0 || !waiting.isEmpty();
    }

    void stop() {
        waiting.clear();
        left = 0;
    }

    void say(String text) {
        spoken = 0;
        for (String sound : sounds(text)) {
            final Sound[] parts = SOUNDS.get(sound);
            if (parts != null) waiting.addAll(List.of(parts));
            else for (int i = 0; i < (sound.equals(".") ? 7 : 3); i++) waiting.add(SILENCE);
        }
    }

    /** The sounds of a text, with "," and "." for pauses. */
    static List<String> sounds(String text) {
        final List<String> all = new ArrayList<>();
        for (String word : text.toLowerCase(Locale.ROOT).replaceAll("(\\d)\\.(\\d)", "$1 point $2").replaceAll("[-/]", " ").split("\\s+")) {
            final String plain = word.replaceAll("[^a-z0-9']", "");
            if (!plain.isEmpty()) for (String part : plain.replaceAll("(?<=\\d)(?=\\D)|(?<=\\D)(?=\\d)", " ").split(" ")) {
                if (part.matches("\\d+")) for (String n : number(part)) all.addAll(List.of(WORDS.get(n).split(" ")));
                else if (WORDS.containsKey(part)) all.addAll(List.of(WORDS.get(part).split(" ")));
                else all.addAll(guess(part.replace("'", "")));
            }
            if (word.endsWith(",") || word.endsWith(":") || word.endsWith(";")) all.add(",");
            else if (word.endsWith(".") || word.endsWith("!") || word.endsWith("?")) all.add(".");
        }
        all.add(".");
        return all;
    }

    private static List<String> number(String digits) {
        final List<String> words = new ArrayList<>();
        if (digits.length() > 6 || digits.length() > 1 && digits.startsWith("0")) {
            for (char d : digits.toCharArray()) words.add(SMALL[d - '0']);
            return words;
        }
        int n = Integer.parseInt(digits);
        if (n >= 1000) {
            words.addAll(number(Integer.toString(n / 1000)));
            words.add("thousand");
            n %= 1000;
            if (n == 0) return words;
        }
        if (n >= 100) {
            words.add(SMALL[n / 100]);
            words.add("hundred");
            n %= 100;
            if (n == 0) return words;
        }
        if (n >= 20) {
            words.add(TENS[n / 10]);
            n %= 10;
            if (n == 0) return words;
        }
        words.add(SMALL[n]);
        return words;
    }

    private static final String[][] RULES = {{"tion", "SH AX N"}, {"ight", "AY T"}, {"ough", "AO"}, {"ing", "IH NG"}, {"tch", "CH"}, {"ch", "CH"}, {"sh", "SH"}, {"th", "TH"}, {"ph", "F"}, {"wh", "W"},
            {"ck", "K"}, {"ng", "NG"}, {"qu", "K W"}, {"ee", "IY"}, {"ea", "IY"}, {"oo", "UW"}, {"ou", "AW"}, {"ow", "OW"}, {"ai", "EY"}, {"ay", "EY"}, {"oa", "OW"}, {"oi", "OY"}, {"oy", "OY"}, {"au", "AO"},
            {"aw", "AO"}, {"ar", "AA R"}, {"er", "ER"}, {"ir", "ER"}, {"ur", "ER"}, {"or", "AO R"}, {"ll", "L"}, {"ss", "S"}, {"tt", "T"}, {"pp", "P"}, {"rr", "R"}, {"nn", "N"}, {"mm", "M"}, {"dd", "D"}, {"ff", "F"},
            {"a", "AE"}, {"b", "B"}, {"c", "K"}, {"d", "D"}, {"e", "EH"}, {"f", "F"}, {"g", "G"}, {"h", "HH"}, {"i", "IH"}, {"j", "JH"}, {"k", "K"}, {"l", "L"}, {"m", "M"}, {"n", "N"}, {"o", "AA"}, {"p", "P"},
            {"q", "K"}, {"r", "R"}, {"s", "S"}, {"t", "T"}, {"u", "AH"}, {"v", "V"}, {"w", "W"}, {"x", "K S"}, {"y", "IY"}, {"z", "Z"}};

    private static List<String> guess(String word) {
        final List<String> all = new ArrayList<>();
        for (int i = 0; i < word.length(); ) {
            if (i == word.length() - 1 && i > 1 && word.charAt(i) == 'e') break; // Not heard at the end.
            for (String[] rule : RULES) if (word.startsWith(rule[0], i)) {
                all.addAll(List.of(rule[1].split(" ")));
                i += rule[0].length() - 1;
                break;
            }
            i++;
        }
        return all;
    }

    private void tune(int i, double hertz, double width) {
        final double r = Math.exp(-Math.PI * width / Tone.RATE);
        c[i] = -r * r;
        b[i] = 2 * r * Math.cos(2 * Math.PI * hertz / Tone.RATE);
        a[i] = 1 - b[i] - c[i];
    }

    private double pass(int i, double in) {
        final double out = a[i] * in + b[i] * y1[i] + c[i] * y2[i];
        y2[i] = y1[i];
        y1[i] = out;
        return out;
    }

    /** The next tick of speech. */
    short[] tick() {
        final short[] out = new short[Tone.TICK];
        for (int i = 0; i < out.length; i++) {
            if (left <= 0) {
                final boolean over = waiting.isEmpty();
                now = over ? SILENCE : waiting.poll();
                left = over ? 0 : now.time * Tone.RATE / 1000; // Silence after the last sound must not count as speech.
            }
            left--;
            spoken++;
            if (i % 11 == 0) { // Every millisecond everything moves a little towards the next sound.
                f1 += (now.f1 - f1) * 0.055;
                f2 += (now.f2 - f2) * 0.055;
                f3 += (now.f3 - f3) * 0.055;
                buzz += (now.buzz - buzz) * 0.12;
                hiss += (now.hiss - hiss) * 0.2;
                if (now.hiss > 0) place = now.place;
                tune(0, f1, 70);
                tune(1, f2, 100);
                tune(2, f3, 150);
                tune(3, Math.min(place, 5000), 700);
            }
            final double pitch = 118 - 14 * Math.min(1, spoken / (Tone.RATE * 3.0)) + 5 * Math.sin(spoken * 2 * Math.PI / (Tone.RATE * 0.9));
            phase += pitch / Tone.RATE;
            phase -= Math.floor(phase);
            // The vocal cords open slowly and close at once.
            final double cords = phase < 0.6 ? phase * phase * (0.6 - phase) * 27 - 0.22 : -0.22;
            noise ^= noise << 13;
            noise ^= noise >>> 7;
            noise ^= noise << 17;
            final double air = noise / (double) Long.MAX_VALUE;
            final double voiced = pass(2, pass(1, pass(0, cords * buzz)));
            final double breath = pass(3, air * hiss);
            out[i] = (short) Math.clamp((voiced * 1.9 + breath * 1.3) * 15000, -26000, 26000);
        }
        return out;
    }
}
