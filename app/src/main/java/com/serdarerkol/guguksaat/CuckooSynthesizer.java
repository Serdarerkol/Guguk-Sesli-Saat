package com.serdarerkol.guguksaat;

/**
 * Pure-Java wooden cuckoo clock PCM synthesizer (32 kHz, 16-bit mono).
 * Produces warm flute/pipe-like "gu-guk" calls with harmonics, gentle pitch
 * glides, subtle breath attack, and smooth envelopes so there are zero clicks.
 */
public final class CuckooSynthesizer {

    public static final int SAMPLE_RATE = 32000;

    public static final int MODE_DOUBLE = 0;   // Classic 2x "gu-guk"
    public static final int MODE_SINGLE = 1;   // 1x "gu-guk"
    public static final int MODE_BY_HOUR = 2;  // 1..12x depending on hour
    public static final int MODE_OFF = 3;      // No cuckoo sound

    private static final double NOTE_GU_HZ = 698.46;   // F5
    private static final double NOTE_GUK_HZ = 587.33;  // D5 (warm minor third)

    private static final double GU_SEC = 0.165;
    private static final double INTRA_GAP_SEC = 0.105;
    private static final double GUK_SEC = 0.215;
    private static final double CALL_GAP_SEC = 0.360;
    private static final double TAIL_SEC = 0.080;

    private CuckooSynthesizer() {}

    /**
     * Resolves how many "gu-guk" calls to play for the given mode and 24-hour hour.
     */
    public static int resolveCallCount(int mode, int hour24) {
        switch (mode) {
            case MODE_OFF:
                return 0;
            case MODE_SINGLE:
                return 1;
            case MODE_BY_HOUR:
                int h12 = ((hour24 % 12) + 12) % 12;
                return h12 == 0 ? 12 : h12;
            case MODE_DOUBLE:
            default:
                return 2;
        }
    }

    /**
     * Generates a 16-bit mono PCM buffer for the requested number of "gu-guk" calls.
     *
     * @param callCount number of "gu-guk" repeats (clamped 0..12)
     * @param volume    gain factor 0.0f..1.0f
     */
    public static short[] synthesize(int callCount, float volume) {
        int calls = Math.max(0, Math.min(12, callCount));
        if (calls == 0 || volume <= 0.001f) {
            return new short[0];
        }

        double callDurSec = GU_SEC + INTRA_GAP_SEC + GUK_SEC;
        double totalSec = calls * callDurSec + Math.max(0, calls - 1) * CALL_GAP_SEC + TAIL_SEC;
        int totalSamples = (int) Math.ceil(totalSec * SAMPLE_RATE);
        double[] mix = new double[totalSamples];

        // Deterministic gentle breath-noise PRNG for wooden pipe realism
        long seed = 0x5EEDCAFE1234L;

        for (int c = 0; c < calls; c++) {
            double baseSec = c * (callDurSec + CALL_GAP_SEC);
            int guStart = (int) Math.round(baseSec * SAMPLE_RATE);
            int gukStart = (int) Math.round((baseSec + GU_SEC + INTRA_GAP_SEC) * SAMPLE_RATE);

            // Slight natural variation between repeated calls
            double pitchMul = (c % 2 == 0) ? 1.0 : 0.996;
            seed = renderPipeNote(mix, guStart, GU_SEC, NOTE_GU_HZ * pitchMul, 0.95, seed, true);
            seed = renderPipeNote(mix, gukStart, GUK_SEC, NOTE_GUK_HZ * pitchMul, 1.0, seed, false);
        }

        // Normalize cleanly to avoid clipping even with harmonics
        double maxAbs = 0.0;
        for (double s : mix) {
            double a = Math.abs(s);
            if (a > maxAbs) {
                maxAbs = a;
            }
        }
        float clampedVol = Math.max(0.0f, Math.min(1.0f, volume));
        double targetPeak = 28500.0 * clampedVol;
        double scale = (maxAbs > 1e-6) ? (targetPeak / maxAbs) : 0.0;

        short[] out = new short[totalSamples];
        for (int i = 0; i < totalSamples; i++) {
            int val = (int) Math.round(mix[i] * scale);
            if (val > Short.MAX_VALUE) val = Short.MAX_VALUE;
            else if (val < Short.MIN_VALUE) val = Short.MIN_VALUE;
            out[i] = (short) val;
        }
        return out;
    }

    /**
     * Approximate duration of the synthesized audio in milliseconds.
     */
    public static long durationMs(int sampleCount) {
        return (sampleCount * 1000L) / SAMPLE_RATE;
    }

    private static long renderPipeNote(
            double[] mix,
            int startSample,
            double durSec,
            double targetHz,
            double amp,
            long seed,
            boolean isGu
    ) {
        int len = (int) Math.round(durSec * SAMPLE_RATE);
        int attackLen = (int) Math.round(0.016 * SAMPLE_RATE);
        int releaseLen = (int) Math.round(0.055 * SAMPLE_RATE);
        double phase = 0.0;
        double prevNoise = 0.0;

        for (int i = 0; i < len && (startSample + i) < mix.length; i++) {
            double t = (double) i / len;

            // Pitch glide: slight scoop-up at attack, gentle droop at tail like a wooden flute pipe
            double freq;
            if (isGu) {
                double scoop = (t < 0.14) ? (-0.028 * (1.0 - t / 0.14)) : 0.0;
                double droop = -0.012 * t * t;
                freq = targetHz * (1.0 + scoop + droop);
            } else {
                double scoop = (t < 0.10) ? (0.016 * (1.0 - t / 0.10)) : 0.0;
                double droop = -0.022 * t * t;
                freq = targetHz * (1.0 + scoop + droop);
            }

            phase += (2.0 * Math.PI * freq) / SAMPLE_RATE;

            // Smooth wooden flue-pipe timbre (fundamental + gentle 2nd & 3rd harmonics)
            double tone = Math.sin(phase)
                    + 0.20 * Math.sin(2.0 * phase + 0.15)
                    + 0.06 * Math.sin(3.0 * phase + 0.4);

            // Subtle filtered breath puff in the first 35 ms
            seed = seed * 6364136223846793005L + 1442695040888963407L;
            double white = ((seed >>> 33) / (double) 0x7FFFFFFF) * 2.0 - 1.0;
            double smoothedNoise = 0.72 * prevNoise + 0.28 * white;
            prevNoise = smoothedNoise;
            double breathEnv = Math.exp(-t * 14.0);
            double breath = smoothedNoise * breathEnv * 0.06;

            // Smooth raised-cosine attack & decay envelope
            double env = 1.0;
            if (i < attackLen) {
                env = 0.5 * (1.0 - Math.cos(Math.PI * i / attackLen));
            } else if (i > len - releaseLen) {
                int r = len - i;
                env = 0.5 * (1.0 - Math.cos(Math.PI * r / releaseLen));
            }
            // Slight warm body taper during sustain
            double sustain = 0.85 + 0.15 * Math.exp(-t * 3.0);

            mix[startSample + i] += (tone + breath) * env * sustain * amp;
        }
        return seed;
    }
}
