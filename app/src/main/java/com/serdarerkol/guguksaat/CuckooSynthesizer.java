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

    public static final int SOUND_REALISTIC = 0;   // Orijinal Gerçekçi Guguk Saati (Varsayılan)
    public static final int SOUND_CLASSIC = 1;     // Klasik Yumuşak Flüt
    public static final int SOUND_NATURE_BIRD = 2; // Doğal Orman Guguk Kuşu

    // Classic mode (v2.0 smooth flute) constants
    private static final double CLASSIC_GU_HZ = 698.46;   // F5
    private static final double CLASSIC_GUK_HZ = 587.33;  // D5
    private static final double CLASSIC_GU_SEC = 0.165;
    private static final double CLASSIC_INTRA_GAP_SEC = 0.105;
    private static final double CLASSIC_GUK_SEC = 0.215;
    private static final double CLASSIC_CALL_GAP_SEC = 0.360;
    private static final double CLASSIC_TAIL_SEC = 0.080;

    // Realistic Black Forest cuckoo clock constants (G5 -> E5 minor third wooden pipes)
    private static final double REAL_GU_HZ = 783.99;      // G5
    private static final double REAL_GUK_HZ = 659.25;     // E5
    private static final double REAL_LEAD_IN_SEC = 0.035; // Room for initial wooden latch
    private static final double REAL_GU_SEC = 0.145;
    private static final double REAL_INTRA_GAP_SEC = 0.095;
    private static final double REAL_GUK_SEC = 0.190;
    private static final double REAL_CALL_GAP_SEC = 0.340;
    private static final double REAL_TAIL_SEC = 0.180;    // Natural wooden cabinet & room decay

    // Wild forest cuckoo bird (Cuculus canorus) constants
    private static final double BIRD_GU_HZ = 720.0;       // Warm F#5-ish vocal call
    private static final double BIRD_GUK_HZ = 568.0;      // Natural major-third drop
    private static final double BIRD_LEAD_IN_SEC = 0.025;
    private static final double BIRD_GU_SEC = 0.160;
    private static final double BIRD_INTRA_GAP_SEC = 0.120;
    private static final double BIRD_GUK_SEC = 0.205;
    private static final double BIRD_CALL_GAP_SEC = 0.420;
    private static final double BIRD_TAIL_SEC = 0.260;    // Open-air forest echo tail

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
     * Generates a 16-bit mono PCM buffer using the default realistic cuckoo sound.
     */
    public static short[] synthesize(int callCount, float volume) {
        return synthesize(callCount, volume, SOUND_REALISTIC);
    }

    /**
     * Generates a 16-bit mono PCM buffer for the requested number of "gu-guk" calls
     * and sound style.
     *
     * @param callCount  number of "gu-guk" repeats (clamped 0..12)
     * @param volume     gain factor 0.0f..1.0f
     * @param soundStyle SOUND_REALISTIC, SOUND_CLASSIC, or SOUND_NATURE_BIRD
     */
    public static short[] synthesize(int callCount, float volume, int soundStyle) {
        int calls = Math.max(0, Math.min(12, callCount));
        if (calls == 0 || volume <= 0.001f) {
            return new short[0];
        }

        if (soundStyle == SOUND_CLASSIC) {
            return synthesizeClassic(calls, volume);
        }
        if (soundStyle == SOUND_NATURE_BIRD) {
            return synthesizeNatureBird(calls, volume);
        }
        return synthesizeRealistic(calls, volume);
    }

    /**
     * Approximate duration of the synthesized audio in milliseconds.
     */
    public static long durationMs(int sampleCount) {
        return (sampleCount * 1000L) / SAMPLE_RATE;
    }

    private static short[] synthesizeRealistic(int calls, float volume) {
        double callDurSec = REAL_GU_SEC + REAL_INTRA_GAP_SEC + REAL_GUK_SEC;
        double totalSec = REAL_LEAD_IN_SEC + calls * callDurSec
                + Math.max(0, calls - 1) * REAL_CALL_GAP_SEC + REAL_TAIL_SEC;
        int totalSamples = (int) Math.ceil(totalSec * SAMPLE_RATE);
        double[] dry = new double[totalSamples];

        long seed = 0xC0C0A1B2C3D4L;

        // Subtle initial wooden door / bellows latch sound
        seed = renderMechanicalClick(dry, (int) Math.round(0.006 * SAMPLE_RATE), 0.13, seed);

        for (int c = 0; c < calls; c++) {
            double baseSec = REAL_LEAD_IN_SEC + c * (callDurSec + REAL_CALL_GAP_SEC);
            if (c > 0) {
                // Very soft bellows reset tick before subsequent calls
                int tickStart = Math.max(0, (int) Math.round((baseSec - 0.024) * SAMPLE_RATE));
                seed = renderMechanicalClick(dry, tickStart, 0.055, seed);
            }

            int guStart = (int) Math.round(baseSec * SAMPLE_RATE);
            int gukStart = (int) Math.round((baseSec + REAL_GU_SEC + REAL_INTRA_GAP_SEC) * SAMPLE_RATE);

            // Subtle organic variation per call (like real mechanical bellows)
            double pitchMul = 1.0 + ((c % 3 == 1) ? -0.003 : (c % 3 == 2 ? 0.002 : 0.0));
            double ampMul = (c % 2 == 0) ? 1.0 : 0.96;

            seed = renderRealisticPipeNote(dry, guStart, REAL_GU_SEC, REAL_GU_HZ * pitchMul, 0.92 * ampMul, seed, true);
            seed = renderRealisticPipeNote(dry, gukStart, REAL_GUK_SEC, REAL_GUK_HZ * pitchMul, 1.00 * ampMul, seed, false);
        }

        double[] wet = applyWoodCabinetAndRoomReverb(dry);
        return normalizeToPcm16(wet, volume);
    }

    private static short[] synthesizeClassic(int calls, float volume) {
        double callDurSec = CLASSIC_GU_SEC + CLASSIC_INTRA_GAP_SEC + CLASSIC_GUK_SEC;
        double totalSec = calls * callDurSec + Math.max(0, calls - 1) * CLASSIC_CALL_GAP_SEC + CLASSIC_TAIL_SEC;
        int totalSamples = (int) Math.ceil(totalSec * SAMPLE_RATE);
        double[] mix = new double[totalSamples];

        long seed = 0x5EEDCAFE1234L;

        for (int c = 0; c < calls; c++) {
            double baseSec = c * (callDurSec + CLASSIC_CALL_GAP_SEC);
            int guStart = (int) Math.round(baseSec * SAMPLE_RATE);
            int gukStart = (int) Math.round((baseSec + CLASSIC_GU_SEC + CLASSIC_INTRA_GAP_SEC) * SAMPLE_RATE);

            double pitchMul = (c % 2 == 0) ? 1.0 : 0.996;
            seed = renderPipeNote(mix, guStart, CLASSIC_GU_SEC, CLASSIC_GU_HZ * pitchMul, 0.95, seed, true);
            seed = renderPipeNote(mix, gukStart, CLASSIC_GUK_SEC, CLASSIC_GUK_HZ * pitchMul, 1.0, seed, false);
        }

        return normalizeToPcm16(mix, volume);
    }

    private static short[] synthesizeNatureBird(int calls, float volume) {
        double callDurSec = BIRD_GU_SEC + BIRD_INTRA_GAP_SEC + BIRD_GUK_SEC;
        double totalSec = BIRD_LEAD_IN_SEC + calls * callDurSec
                + Math.max(0, calls - 1) * BIRD_CALL_GAP_SEC + BIRD_TAIL_SEC;
        int totalSamples = (int) Math.ceil(totalSec * SAMPLE_RATE);
        double[] dry = new double[totalSamples];

        long seed = 0xB16DCA115EEDL;

        for (int c = 0; c < calls; c++) {
            double baseSec = BIRD_LEAD_IN_SEC + c * (callDurSec + BIRD_CALL_GAP_SEC);
            int guStart = (int) Math.round(baseSec * SAMPLE_RATE);
            int gukStart = (int) Math.round((baseSec + BIRD_GU_SEC + BIRD_INTRA_GAP_SEC) * SAMPLE_RATE);

            // Organic bird-to-bird variation in pitch and intensity
            double pitchMul = 1.0 + ((c % 3 == 1) ? -0.006 : (c % 3 == 2 ? 0.004 : 0.0));
            double ampMul = (c % 2 == 0) ? 1.0 : 0.94;

            seed = renderNatureBirdNote(dry, guStart, BIRD_GU_SEC, BIRD_GU_HZ * pitchMul, 0.94 * ampMul, seed, true);
            seed = renderNatureBirdNote(dry, gukStart, BIRD_GUK_SEC, BIRD_GUK_HZ * pitchMul, 1.00 * ampMul, seed, false);
        }

        double[] wet = applyForestAmbienceAndEcho(dry);
        return normalizeToPcm16(wet, volume);
    }

    private static long renderNatureBirdNote(
            double[] mix,
            int startSample,
            double durSec,
            double targetHz,
            double amp,
            long seed,
            boolean isGu
    ) {
        int len = (int) Math.round(durSec * SAMPLE_RATE);
        int attackLen = (int) Math.round((isGu ? 0.032 : 0.024) * SAMPLE_RATE);
        int releaseLen = (int) Math.round((isGu ? 0.056 : 0.072) * SAMPLE_RATE);
        double phase = 0.0;
        double lpNoise1 = 0.0;
        double lpNoise2 = 0.0;

        for (int i = 0; i < len && (startSample + i) < mix.length; i++) {
            double t = (double) i / len;
            double tSec = (double) i / SAMPLE_RATE;

            // Smooth vocal envelope with soft rounded onset and natural breathy decay
            double env = 1.0;
            if (i < attackLen) {
                env = 0.5 * (1.0 - Math.cos(Math.PI * i / attackLen));
            } else if (i > len - releaseLen) {
                int r = len - i;
                env = 0.5 * (1.0 - Math.cos(Math.PI * r / releaseLen));
            }
            double vocalShape = isGu
                    ? (0.82 + 0.18 * Math.sin(Math.PI * Math.min(1.0, t * 1.1)))
                    : (0.76 + 0.24 * Math.exp(-t * 2.0));
            double pressure = env * vocalShape;

            // Natural avian syrinx pitch glide + gentle organic vibrato (~5.5 Hz)
            double vibrato = 0.0045 * Math.sin(2.0 * Math.PI * 5.5 * tSec) * Math.min(1.0, t * 3.0);
            double freq;
            if (isGu) {
                double rise = (t < 0.22) ? (-0.028 * (1.0 - t / 0.22)) : 0.0;
                double fall = -0.010 * t * t;
                freq = targetHz * (1.0 + rise + fall + vibrato);
            } else {
                double rise = (t < 0.14) ? (0.016 * (1.0 - t / 0.14)) : 0.0;
                double fall = -0.038 * t * t;
                freq = targetHz * (1.0 + rise + fall + vibrato);
            }

            phase += (2.0 * Math.PI * freq) / SAMPLE_RATE;

            // Pure, warm avian vocal timbre (strong fundamental, soft 2nd, whisper of 3rd)
            double tone = Math.sin(phase)
                    + 0.11 * pressure * Math.sin(2.0 * phase + 0.08)
                    + 0.025 * pressure * Math.sin(3.0 * phase + 0.25);

            // Soft organic breathiness (no mechanical click)
            seed = seed * 6364136223846793005L + 1442695040888963407L;
            double white = ((seed >>> 33) / (double) 0x7FFFFFFF) * 2.0 - 1.0;
            lpNoise1 = 0.80 * lpNoise1 + 0.20 * white;
            double bandNoise = lpNoise1 - 0.72 * lpNoise2;
            lpNoise2 = lpNoise1;

            double breathEnv = 0.055 * Math.exp(-t * 8.0) + 0.022 * pressure;
            double breath = bandNoise * breathEnv;

            mix[startSample + i] += (tone + breath) * pressure * amp;
        }
        return seed;
    }

    private static double[] applyForestAmbienceAndEcho(double[] dry) {
        double[] out = new double[dry.length];
        // Open-air woodland reflections (spaced farther apart and softer than indoor cabinet)
        double[] tapMs = {32.0, 68.0, 118.0, 175.0};
        double[] tapGain = {0.16, 0.105, 0.062, 0.032};
        int[] tapSamples = new int[tapMs.length];
        for (int k = 0; k < tapMs.length; k++) {
            tapSamples[k] = (int) Math.round((tapMs[k] / 1000.0) * SAMPLE_RATE);
        }

        double lpWet = 0.0;
        for (int i = 0; i < dry.length; i++) {
            double reflections = 0.0;
            for (int k = 0; k < tapSamples.length; k++) {
                int idx = i - tapSamples[k];
                if (idx >= 0) {
                    reflections += dry[idx] * tapGain[k];
                }
            }
            // Air absorption: gentle low-pass on distant forest echoes
            lpWet = 0.72 * lpWet + 0.28 * reflections;
            out[i] = dry[i] + lpWet;
        }

        int fadeOut = Math.min(dry.length, (int) Math.round(0.015 * SAMPLE_RATE));
        for (int i = 0; i < fadeOut; i++) {
            int idx = dry.length - 1 - i;
            out[idx] *= (double) i / fadeOut;
        }
        return out;
    }

    private static short[] normalizeToPcm16(double[] mix, float volume) {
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

        short[] out = new short[mix.length];
        for (int i = 0; i < mix.length; i++) {
            int val = (int) Math.round(mix[i] * scale);
            if (val > Short.MAX_VALUE) val = Short.MAX_VALUE;
            else if (val < Short.MIN_VALUE) val = Short.MIN_VALUE;
            out[i] = (short) val;
        }
        return out;
    }

    private static long renderMechanicalClick(double[] mix, int startSample, double amp, long seed) {
        int len = (int) Math.round(0.028 * SAMPLE_RATE);
        double prevNoise = 0.0;
        for (int i = 0; i < len && (startSample + i) < mix.length; i++) {
            double tSec = (double) i / SAMPLE_RATE;
            double env = Math.sin(Math.PI * Math.min(1.0, i / (0.002 * SAMPLE_RATE)) * 0.5);
            double woodBody = Math.sin(2.0 * Math.PI * 310.0 * tSec) * Math.exp(-tSec * 190.0)
                    + 0.45 * Math.sin(2.0 * Math.PI * 690.0 * tSec) * Math.exp(-tSec * 280.0);

            seed = seed * 6364136223846793005L + 1442695040888963407L;
            double white = ((seed >>> 33) / (double) 0x7FFFFFFF) * 2.0 - 1.0;
            double lpNoise = 0.78 * prevNoise + 0.22 * white;
            prevNoise = lpNoise;
            double latch = lpNoise * Math.exp(-tSec * 420.0) * 0.45;

            mix[startSample + i] += (woodBody + latch) * env * amp;
        }
        return seed;
    }

    private static long renderRealisticPipeNote(
            double[] mix,
            int startSample,
            double durSec,
            double targetHz,
            double amp,
            long seed,
            boolean isGu
    ) {
        int len = (int) Math.round(durSec * SAMPLE_RATE);
        int attackLen = (int) Math.round(0.018 * SAMPLE_RATE);
        int releaseLen = (int) Math.round(0.048 * SAMPLE_RATE);
        double phase = 0.0;
        double lpNoise1 = 0.0;
        double lpNoise2 = 0.0;

        for (int i = 0; i < len && (startSample + i) < mix.length; i++) {
            double t = (double) i / len;

            // Bellows air-pressure contour: quick build-up, warm rounded peak, natural taper
            double env = 1.0;
            if (i < attackLen) {
                env = 0.5 * (1.0 - Math.cos(Math.PI * i / attackLen));
            } else if (i > len - releaseLen) {
                int r = len - i;
                env = 0.5 * (1.0 - Math.cos(Math.PI * r / releaseLen));
            }
            double bellowsContour = isGu
                    ? (0.88 + 0.12 * Math.sin(Math.PI * Math.min(1.0, t * 1.15)))
                    : (0.80 + 0.20 * Math.exp(-t * 2.2));
            double pressure = env * bellowsContour;

            // Realistic flue-pipe pitch glide: attack scoop-up + bellows-end droop + micro air flutter
            double freq;
            double flutter = 0.0022 * Math.sin(2.0 * Math.PI * 19.0 * (i / (double) SAMPLE_RATE));
            if (isGu) {
                double scoop = (t < 0.14) ? (-0.040 * (1.0 - t / 0.14)) : 0.0;
                double droop = -0.016 * t * t;
                freq = targetHz * (1.0 + scoop + droop + flutter);
            } else {
                double scoop = (t < 0.12) ? (0.020 * (1.0 - t / 0.12)) : 0.0;
                double droop = -0.032 * t * t;
                freq = targetHz * (1.0 + scoop + droop + flutter);
            }

            phase += (2.0 * Math.PI * freq) / SAMPLE_RATE;

            // Hollow wooden flue-pipe timbre: strong fundamental + warm 2nd + woody 3rd + soft 4th/5th
            double hScale = 0.65 + 0.35 * pressure;
            double tone = Math.sin(phase)
                    + 0.23 * hScale * Math.sin(2.0 * phase + 0.12)
                    + 0.17 * hScale * Math.sin(3.0 * phase + 0.35)
                    + 0.045 * pressure * Math.sin(4.0 * phase + 0.60)
                    + 0.018 * pressure * Math.sin(5.0 * phase + 0.90);

            // Turbulent air-jet "chiff" at attack + subtle continuous pipe breath
            seed = seed * 6364136223846793005L + 1442695040888963407L;
            double white = ((seed >>> 33) / (double) 0x7FFFFFFF) * 2.0 - 1.0;
            lpNoise1 = 0.72 * lpNoise1 + 0.28 * white;
            double bandNoise = lpNoise1 - 0.68 * lpNoise2;
            lpNoise2 = lpNoise1;

            double chiffEnv = Math.exp(-t * 15.0);
            double breath = bandNoise * (0.14 * chiffEnv + 0.035 * pressure);

            mix[startSample + i] += (tone + breath) * pressure * amp;
        }
        return seed;
    }

    private static double[] applyWoodCabinetAndRoomReverb(double[] dry) {
        double[] out = new double[dry.length];
        double[] tapMs = {9.5, 17.3, 27.1, 41.0, 58.5, 79.0};
        double[] tapGain = {0.21, 0.15, 0.105, 0.070, 0.042, 0.024};
        int[] tapSamples = new int[tapMs.length];
        for (int k = 0; k < tapMs.length; k++) {
            tapSamples[k] = (int) Math.round((tapMs[k] / 1000.0) * SAMPLE_RATE);
        }

        double lpWet = 0.0;
        for (int i = 0; i < dry.length; i++) {
            double reflections = 0.0;
            for (int k = 0; k < tapSamples.length; k++) {
                int idx = i - tapSamples[k];
                if (idx >= 0) {
                    reflections += dry[idx] * tapGain[k];
                }
            }
            // Warm wooden low-pass damping on reflections
            lpWet = 0.62 * lpWet + 0.38 * reflections;
            out[i] = dry[i] + lpWet;
        }

        // Smooth fade-out on the last 10 ms to guarantee zero tail click
        int fadeOut = Math.min(dry.length, (int) Math.round(0.010 * SAMPLE_RATE));
        for (int i = 0; i < fadeOut; i++) {
            int idx = dry.length - 1 - i;
            out[idx] *= (double) i / fadeOut;
        }
        return out;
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
