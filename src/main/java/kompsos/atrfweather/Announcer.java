package kompsos.atrfweather;

import kompsos.atrf.radio.Tone;

import java.util.ArrayDeque;
import java.util.Deque;

/** Plays what a weather station sends, one after the other: data that receivers know warnings by, the long tone, and speech. */
final class Announcer {
    private static final int BAUD_TIMES_100 = 52083, MARK_10 = 20833, SPACE_10 = 15625, WARNING_TONE = 1050;

    private sealed interface Item {}

    private record Speech(String text) implements Item {}

    private record Data(String text) implements Item {}

    private record Long(int ticks) implements Item {}

    private record Pause(int ticks) implements Item {}

    private final Deque<Item> waiting = new ArrayDeque<>();
    private final Voice voice = new Voice();
    private final Tone tone = new Tone();
    private byte[] data;
    private double bit, angle;
    private int toneLeft, pauseLeft;
    private String line = "";

    boolean busy() {
        return !waiting.isEmpty() || voice.busy() || data != null || toneLeft > 0 || pauseLeft > 0;
    }

    /** What is being said, for the display of a receiver. */
    String line() {
        return line;
    }

    void stop() {
        waiting.clear();
        voice.stop();
        data = null;
        toneLeft = pauseLeft = 0;
        line = "";
    }

    void say(String text) {
        for (String sentence : text.split("(?<=[.!?])\\s+")) if (!sentence.isBlank()) waiting.add(new Speech(sentence.strip()));
        waiting.add(new Pause(12));
    }

    /** Sends some letters three times, as real stations do, so that one good copy is enough. */
    void data(String text) {
        for (int i = 0; i < 3; i++) {
            waiting.add(new Data(text));
            waiting.add(new Pause(16));
        }
    }

    void warningTone() {
        waiting.add(new Long(200));
        waiting.add(new Pause(16));
    }

    short[] tick() {
        if (data == null && toneLeft == 0 && pauseLeft == 0 && !voice.busy()) {
            line = "";
            switch (waiting.poll()) {
                case Speech s -> voice.say(line = s.text);
                case Data d -> {
                    data = new byte[16 + d.text.length()];
                    java.util.Arrays.fill(data, 0, 16, (byte) 0xAB);
                    for (int i = 0; i < d.text.length(); i++) data[16 + i] = (byte) d.text.charAt(i);
                    bit = 0;
                }
                case Long l -> toneLeft = l.ticks;
                case Pause p -> pauseLeft = p.ticks;
                case null -> pauseLeft = 20;
            }
        }
        if (toneLeft > 0) {
            toneLeft--;
            return tone.tick(WARNING_TONE);
        }
        if (pauseLeft > 0) {
            pauseLeft--;
            return new short[Tone.TICK];
        }
        if (data == null) return voice.tick();
        final short[] out = new short[Tone.TICK];
        for (int i = 0; i < out.length; i++) {
            final int at = (int) bit;
            if (at >= data.length * 8) break;
            angle += ((data[at / 8] >> at % 8 & 1) == 1 ? MARK_10 : SPACE_10) / 10.0 / Tone.RATE;
            out[i] = (short) (Math.sin(angle * 2 * Math.PI) * 14000);
            bit += BAUD_TIMES_100 / 100.0 / Tone.RATE;
        }
        if (bit >= data.length * 8) data = null;
        return out;
    }
}
