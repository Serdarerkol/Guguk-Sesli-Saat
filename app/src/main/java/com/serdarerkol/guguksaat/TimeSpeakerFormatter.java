package com.serdarerkol.guguksaat;

/**
 * Pure-Java 24-hour Turkish time phrasing for unambiguous TTS playback
 * across all Android speech engines (Google, Samsung, eSpeak, etc.).
 */
public final class TimeSpeakerFormatter {

    public static final int STYLE_NATURAL = 0;      // "Saat on dört", "Saat on dört, sıfır beş", "Saat sıfır sıfır"
    public static final int STYLE_EXPLICIT_24 = 1;  // "Saat on dört, sıfır sıfır", "Saat sıfır dokuz, sıfır sıfır"
    public static final int STYLE_SHORT = 2;        // "On dört", "On dört, sıfır beş"

    private static final String[] ONES = {
        "sıfır", "bir", "iki", "üç", "dört",
        "beş", "altı", "yedi", "sekiz", "dokuz"
    };

    private static final String[] TENS = {
        "", "on", "yirmi", "otuz", "kırk", "elli"
    };

    private TimeSpeakerFormatter() {}

    /**
     * Converts an integer 0..59 to natural Turkish words.
     */
    public static String numberToTurkish(int value) {
        int v = Math.max(0, Math.min(59, value));
        if (v < 10) {
            return ONES[v];
        }
        int t = v / 10;
        int o = v % 10;
        if (o == 0) {
            return TENS[t];
        }
        return TENS[t] + " " + ONES[o];
    }

    /**
     * Converts an integer 0..59 to two-digit Turkish words (leading "sıfır" for 0..9).
     */
    public static String twoDigitToTurkish(int value) {
        int v = Math.max(0, Math.min(59, value));
        if (v < 10) {
            return "sıfır " + ONES[v];
        }
        return numberToTurkish(v);
    }

    /**
     * Formats (hour, minute) in 24-hour format into spoken Turkish text.
     */
    public static String format(int hour, int minute, int style) {
        int h = ((hour % 24) + 24) % 24;
        int m = Math.max(0, Math.min(59, minute));

        if (style == STYLE_EXPLICIT_24) {
            return "Saat " + twoDigitToTurkish(h) + ", " + twoDigitToTurkish(m);
        }

        if (style == STYLE_SHORT) {
            if (h == 0 && m == 0) {
                return "Sıfır sıfır";
            }
            if (m == 0) {
                return capitalize(numberToTurkish(h));
            }
            return capitalize(numberToTurkish(h)) + ", " + twoDigitToTurkish(m);
        }

        // STYLE_NATURAL (default)
        if (h == 0 && m == 0) {
            return "Saat sıfır sıfır";
        }
        if (m == 0) {
            return "Saat " + numberToTurkish(h);
        }
        return "Saat " + numberToTurkish(h) + ", " + twoDigitToTurkish(m);
    }

    private static String capitalize(String s) {
        if (s == null || s.isEmpty()) {
            return "";
        }
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
