package com.serdarerkol.guguksaat;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioAttributes;

import java.util.HashSet;
import java.util.Set;
import java.util.TreeSet;

/**
 * Centralized SharedPreferences access and configuration constants.
 */
public final class AppPrefs {

    private static final String PREFS_NAME = "guguk_ayar";

    public static final String KEY_ENABLED = "etkin";
    public static final String KEY_HOURS_MASK = "saatler_mask";
    public static final String KEY_DAYS_MASK = "gunler_mask";
    public static final String KEY_INTERVAL_MIN = "aralik_dk";
    public static final String KEY_CUSTOM_TIMES = "ozel_zamanlar";

    public static final String KEY_CUCKOO_MODE = "guguk_mod";
    public static final String KEY_CUCKOO_SOUND_STYLE = "guguk_ses_tipi";
    public static final String KEY_CUCKOO_CUSTOM = "guguk_ozel";
    public static final String KEY_PAUSE_AFTER_CUCKOO_MS = "guguk_bekleme_ms";

    public static final String KEY_SPEECH_STYLE = "soylem_stili";
    public static final String KEY_VOLUME_PERCENT = "ses_yuzde";
    public static final String KEY_TTS_ENGINE = "tts_motor";
    public static final String KEY_TTS_RATE = "tts_hiz";   // float 0.7..1.6
    public static final String KEY_TTS_PITCH = "tts_perde"; // float 0.7..1.4

    public static final String KEY_AUDIO_CHANNEL = "ses_kanali";
    public static final String KEY_AUDIO_FOCUS_DUCK = "ses_odak_kis";
    public static final String KEY_WAIT_SCREEN_READER = "ekran_okuyucu_bekle";
    public static final String KEY_SR_MAX_WAIT_SEC = "ekran_okuyucu_max_sn";
    public static final String KEY_SKIP_IN_CALL = "gorusmede_sus";
    public static final String KEY_PLAY_IN_SILENT = "sessizde_cal";

    public static final String KEY_LAST_SPOKEN_KEY = "son_soylenen_anahtar";

    public static final int CHANNEL_ALARM = 0;
    public static final int CHANNEL_MEDIA = 1;
    public static final int CHANNEL_NOTIFICATION = 2;
    public static final int CHANNEL_ACCESSIBILITY = 3;

    private AppPrefs() {}

    public static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static boolean isEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_ENABLED, false);
    }

    public static void setEnabled(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean(KEY_ENABLED, enabled).apply();
    }

    public static int getHoursMask(Context ctx) {
        return prefs(ctx).getInt(KEY_HOURS_MASK, ScheduleCalculator.ALL_HOURS_MASK);
    }

    public static void setHoursMask(Context ctx, int mask) {
        prefs(ctx).edit().putInt(KEY_HOURS_MASK, mask & ScheduleCalculator.ALL_HOURS_MASK).apply();
    }

    public static int getDaysMask(Context ctx) {
        return prefs(ctx).getInt(KEY_DAYS_MASK, ScheduleCalculator.ALL_DAYS_MASK);
    }

    public static void setDaysMask(Context ctx, int mask) {
        prefs(ctx).edit().putInt(KEY_DAYS_MASK, mask & ScheduleCalculator.ALL_DAYS_MASK).apply();
    }

    public static int getIntervalMinutes(Context ctx) {
        return prefs(ctx).getInt(KEY_INTERVAL_MIN, 60);
    }

    public static void setIntervalMinutes(Context ctx, int interval) {
        prefs(ctx).edit().putInt(KEY_INTERVAL_MIN, interval).apply();
    }

    public static Set<String> getCustomTimes(Context ctx) {
        Set<String> stored = prefs(ctx).getStringSet(KEY_CUSTOM_TIMES, null);
        return stored == null ? new TreeSet<>() : new TreeSet<>(stored);
    }

    public static void setCustomTimes(Context ctx, Set<String> times) {
        prefs(ctx).edit().putStringSet(KEY_CUSTOM_TIMES, new HashSet<>(times)).apply();
    }

    public static int getCuckooMode(Context ctx) {
        return prefs(ctx).getInt(KEY_CUCKOO_MODE, CuckooSynthesizer.MODE_DOUBLE);
    }

    public static void setCuckooMode(Context ctx, int mode) {
        prefs(ctx).edit().putInt(KEY_CUCKOO_MODE, mode).apply();
    }

    public static int getCuckooSoundStyle(Context ctx) {
        return prefs(ctx).getInt(KEY_CUCKOO_SOUND_STYLE, CuckooSynthesizer.SOUND_REALISTIC);
    }

    public static void setCuckooSoundStyle(Context ctx, int style) {
        prefs(ctx).edit().putInt(KEY_CUCKOO_SOUND_STYLE, style).apply();
    }

    public static boolean isCuckooOnCustomTimes(Context ctx) {
        return prefs(ctx).getBoolean(KEY_CUCKOO_CUSTOM, true);
    }

    public static void setCuckooOnCustomTimes(Context ctx, boolean value) {
        prefs(ctx).edit().putBoolean(KEY_CUCKOO_CUSTOM, value).apply();
    }

    public static int getPauseAfterCuckooMs(Context ctx) {
        return prefs(ctx).getInt(KEY_PAUSE_AFTER_CUCKOO_MS, 300);
    }

    public static void setPauseAfterCuckooMs(Context ctx, int ms) {
        prefs(ctx).edit().putInt(KEY_PAUSE_AFTER_CUCKOO_MS, ms).apply();
    }

    public static int getSpeechStyle(Context ctx) {
        return prefs(ctx).getInt(KEY_SPEECH_STYLE, TimeSpeakerFormatter.STYLE_NATURAL);
    }

    public static void setSpeechStyle(Context ctx, int style) {
        prefs(ctx).edit().putInt(KEY_SPEECH_STYLE, style).apply();
    }

    public static int getVolumePercent(Context ctx) {
        return prefs(ctx).getInt(KEY_VOLUME_PERCENT, 85);
    }

    public static void setVolumePercent(Context ctx, int percent) {
        prefs(ctx).edit().putInt(KEY_VOLUME_PERCENT, Math.max(10, Math.min(100, percent))).apply();
    }

    public static String getTtsEngine(Context ctx) {
        return prefs(ctx).getString(KEY_TTS_ENGINE, "");
    }

    public static void setTtsEngine(Context ctx, String pkg) {
        prefs(ctx).edit().putString(KEY_TTS_ENGINE, pkg == null ? "" : pkg).apply();
    }

    public static float getTtsRate(Context ctx) {
        return prefs(ctx).getFloat(KEY_TTS_RATE, 1.0f);
    }

    public static void setTtsRate(Context ctx, float rate) {
        prefs(ctx).edit().putFloat(KEY_TTS_RATE, Math.max(0.7f, Math.min(1.6f, rate))).apply();
    }

    public static float getTtsPitch(Context ctx) {
        return prefs(ctx).getFloat(KEY_TTS_PITCH, 1.0f);
    }

    public static void setTtsPitch(Context ctx, float pitch) {
        prefs(ctx).edit().putFloat(KEY_TTS_PITCH, Math.max(0.7f, Math.min(1.4f, pitch))).apply();
    }

    public static int getAudioChannel(Context ctx) {
        // Default to MEDIA so it blends cleanly without hijacking alarm/accessibility volume sliders
        return prefs(ctx).getInt(KEY_AUDIO_CHANNEL, CHANNEL_MEDIA);
    }

    public static void setAudioChannel(Context ctx, int channel) {
        prefs(ctx).edit().putInt(KEY_AUDIO_CHANNEL, channel).apply();
    }

    public static AudioAttributes buildAudioAttributes(int channel, int contentType) {
        int usage;
        switch (channel) {
            case CHANNEL_ALARM:
                usage = AudioAttributes.USAGE_ALARM;
                break;
            case CHANNEL_NOTIFICATION:
                usage = AudioAttributes.USAGE_NOTIFICATION;
                break;
            case CHANNEL_ACCESSIBILITY:
                usage = AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY;
                break;
            case CHANNEL_MEDIA:
            default:
                usage = AudioAttributes.USAGE_MEDIA;
                break;
        }
        return new AudioAttributes.Builder()
                .setUsage(usage)
                .setContentType(contentType)
                .build();
    }

    public static boolean isAudioFocusDuckEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_AUDIO_FOCUS_DUCK, true);
    }

    public static void setAudioFocusDuckEnabled(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean(KEY_AUDIO_FOCUS_DUCK, enabled).apply();
    }

    public static boolean isWaitScreenReaderEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_WAIT_SCREEN_READER, true);
    }

    public static void setWaitScreenReaderEnabled(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean(KEY_WAIT_SCREEN_READER, enabled).apply();
    }

    public static int getScreenReaderMaxWaitSec(Context ctx) {
        return prefs(ctx).getInt(KEY_SR_MAX_WAIT_SEC, 10);
    }

    public static void setScreenReaderMaxWaitSec(Context ctx, int sec) {
        prefs(ctx).edit().putInt(KEY_SR_MAX_WAIT_SEC, Math.max(3, Math.min(20, sec))).apply();
    }

    public static boolean isSkipInCallEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_SKIP_IN_CALL, true);
    }

    public static void setSkipInCallEnabled(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean(KEY_SKIP_IN_CALL, enabled).apply();
    }

    public static boolean isPlayInSilentEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_PLAY_IN_SILENT, true);
    }

    public static void setPlayInSilentEnabled(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean(KEY_PLAY_IN_SILENT, enabled).apply();
    }

    public static String getLastSpokenKey(Context ctx) {
        return prefs(ctx).getString(KEY_LAST_SPOKEN_KEY, "");
    }

    public static void setLastSpokenKey(Context ctx, String key) {
        prefs(ctx).edit().putString(KEY_LAST_SPOKEN_KEY, key).apply();
    }
}
