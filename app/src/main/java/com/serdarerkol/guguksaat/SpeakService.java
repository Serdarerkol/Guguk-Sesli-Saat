package com.serdarerkol.guguksaat;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioPlaybackConfiguration;
import android.media.AudioTrack;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.view.accessibility.AccessibilityManager;

import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * Foreground service that safely plays the cuckoo sound followed by the
 * 24-hour Turkish time announcement without conflicting with screen readers.
 *
 * Key screen-reader coexistence measures:
 * - Optional smart wait while USAGE_ASSISTANCE_ACCESSIBILITY audio is playing
 * - Non-exclusive AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK (never pauses TalkBack)
 * - Optional complete no-focus mode for zero interruption
 * - Configurable audio channel (Media / Alarm / Notification / Accessibility)
 * - Configurable TTS engine, rate, pitch, and relative volume
 * - Optional skip during phone / VoIP calls
 * - Parallel TTS warm-up while cuckoo plays (no awkward dead air)
 * - Silent IMPORTANCE_LOW notification with instant "Durdur" action
 */
public class SpeakService extends Service {

    public static final String ACTION_SPEAK = "com.serdarerkol.guguksaat.ACTION_SPEAK";
    public static final String ACTION_STOP = "com.serdarerkol.guguksaat.ACTION_STOP";

    public static final String EXTRA_HOUR = "extra_hour";
    public static final String EXTRA_MINUTE = "extra_minute";
    public static final String EXTRA_IS_TEST = "extra_is_test";

    private static final String CHANNEL_ID = "guguk_playback_silent";
    private static final int NOTIF_ID = 100;
    private static final String UTTERANCE_ID = "guguk_saat_duyuru";

    private static final long SR_POLL_INTERVAL_MS = 350L;
    private static final long TEST_SR_GRACE_MS = 1400L;
    private static final long TTS_WAIT_TIMEOUT_MS = 4500L;
    private static final long SAFETY_TIMEOUT_MS = 50000L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private AudioManager audioManager;
    private NotificationManager notificationManager;
    private PowerManager.WakeLock wakeLock;

    private AudioTrack track;
    private AudioFocusRequest focusRequest;
    private TextToSpeech tts;

    private volatile boolean cancelled = false;
    private boolean isPlaying = false;
    private boolean ttsInitFinished = false;
    private boolean ttsReady = false;
    private boolean cuckooFinished = false;
    private boolean speechStarted = false;
    private boolean triedFallbackEngine = false;

    private int targetHour = 0;
    private int targetMinute = 0;
    private boolean isTestRun = false;
    private int channelSetting = AppPrefs.CHANNEL_MEDIA;
    private float volumeFloat = 0.85f;
    private int pauseAfterCuckooMs = 300;
    private int cuckooCalls = 2;
    private String speechText = "";

    private long waitDeadlineMs = 0L;
    private long ttsDeadlineMs = 0L;
    private Thread synthThread;

    @Override
    public void onCreate() {
        super.onCreate();
        audioManager = getSystemService(AudioManager.class);
        notificationManager = getSystemService(NotificationManager.class);
        ensureNotificationChannel();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            cleanupAndStop();
            return START_NOT_STICKY;
        }

        boolean requestedTest = intent != null && intent.getBooleanExtra(EXTRA_IS_TEST, false);
        Notification initialNotif = buildNotification(getString(R.string.notif_playing));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, initialNotif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        } else {
            startForeground(NOTIF_ID, initialNotif);
        }

        if (isPlaying && !requestedTest) {
            return START_NOT_STICKY;
        }

        if (isPlaying && requestedTest) {
            resetSessionResources();
        }

        cancelled = false;
        isPlaying = true;
        ttsInitFinished = false;
        ttsReady = false;
        cuckooFinished = false;
        speechStarted = false;
        triedFallbackEngine = false;

        Calendar now = Calendar.getInstance();
        targetHour = intent != null ? intent.getIntExtra(EXTRA_HOUR, now.get(Calendar.HOUR_OF_DAY)) : now.get(Calendar.HOUR_OF_DAY);
        targetMinute = intent != null ? intent.getIntExtra(EXTRA_MINUTE, now.get(Calendar.MINUTE)) : now.get(Calendar.MINUTE);
        isTestRun = requestedTest;

        // Pre-checks for scheduled alarms (manual test always plays so user can hear settings)
        if (!isTestRun) {
            if (AppPrefs.isSkipInCallEnabled(this) && isInPhoneOrVoipCall()) {
                cleanupAndStop();
                return START_NOT_STICKY;
            }
            if (!AppPrefs.isPlayInSilentEnabled(this) && isDeviceSilentOrDnd()) {
                cleanupAndStop();
                return START_NOT_STICKY;
            }
        }

        acquireWakeLock();
        handler.postDelayed(this::cleanupAndStop, SAFETY_TIMEOUT_MS);

        // Snapshot preferences for consistent session behavior
        channelSetting = AppPrefs.getAudioChannel(this);
        volumeFloat = AppPrefs.getVolumePercent(this) / 100.0f;
        pauseAfterCuckooMs = AppPrefs.getPauseAfterCuckooMs(this);
        int speechStyle = AppPrefs.getSpeechStyle(this);
        speechText = TimeSpeakerFormatter.format(targetHour, targetMinute, speechStyle);

        int configuredMode = AppPrefs.getCuckooMode(this);
        if (isTestRun || targetMinute == 0) {
            cuckooCalls = CuckooSynthesizer.resolveCallCount(configuredMode, targetHour);
        } else if (AppPrefs.isCuckooOnCustomTimes(this)) {
            if (configuredMode == CuckooSynthesizer.MODE_OFF) {
                cuckooCalls = 0;
            } else if (configuredMode == CuckooSynthesizer.MODE_SINGLE || configuredMode == CuckooSynthesizer.MODE_BY_HOUR) {
                // Real cuckoo clocks chime once off the hour
                cuckooCalls = 1;
            } else {
                cuckooCalls = 2;
            }
        } else {
            cuckooCalls = 0;
        }

        // Start warming up TTS immediately in parallel with wait/cuckoo
        initTts(AppPrefs.getTtsEngine(this));

        boolean waitSr = AppPrefs.isWaitScreenReaderEnabled(this);
        if (waitSr) {
            int maxWaitSec = AppPrefs.getScreenReaderMaxWaitSec(this);
            waitDeadlineMs = System.currentTimeMillis() + (maxWaitSec * 1000L);
            if (isTestRun && isSpokenScreenReaderEnabled(this)) {
                // Let TalkBack finish announcing the pressed button label first
                updateNotification(getString(R.string.notif_waiting));
                handler.postDelayed(this::pollScreenReaderAndStart, TEST_SR_GRACE_MS);
            } else {
                pollScreenReaderAndStart();
            }
        } else {
            beginPlayback();
        }

        return START_NOT_STICKY;
    }

    private void pollScreenReaderAndStart() {
        if (cancelled) return;
        boolean srSpeaking = isScreenReaderCurrentlySpeaking();
        if (srSpeaking && System.currentTimeMillis() < waitDeadlineMs) {
            updateNotification(getString(R.string.notif_waiting));
            handler.postDelayed(this::pollScreenReaderAndStart, SR_POLL_INTERVAL_MS);
            return;
        }
        updateNotification(getString(R.string.notif_playing));
        beginPlayback();
    }

    private void beginPlayback() {
        if (cancelled) return;
        requestAudioFocusIfEnabled();

        if (cuckooCalls <= 0) {
            cuckooFinished = true;
            ttsDeadlineMs = System.currentTimeMillis() + TTS_WAIT_TIMEOUT_MS;
            trySpeakWhenReady();
            return;
        }

        final int calls = cuckooCalls;
        final float vol = volumeFloat;
        final int soundStyle = AppPrefs.getCuckooSoundStyle(this);
        synthThread = new Thread(() -> {
            final short[] pcm = CuckooSynthesizer.synthesize(calls, vol, soundStyle);
            handler.post(() -> {
                if (cancelled) return;
                playPcm(pcm);
            });
        }, "guguk-synth");
        synthThread.start();
    }

    private void playPcm(short[] pcm) {
        if (cancelled) return;
        if (pcm.length == 0) {
            cuckooFinished = true;
            ttsDeadlineMs = System.currentTimeMillis() + TTS_WAIT_TIMEOUT_MS;
            trySpeakWhenReady();
            return;
        }

        try {
            AudioAttributes attrs = AppPrefs.buildAudioAttributes(channelSetting, AudioAttributes.CONTENT_TYPE_SONIFICATION);
            AudioFormat format = new AudioFormat.Builder()
                    .setSampleRate(CuckooSynthesizer.SAMPLE_RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build();

            track = new AudioTrack.Builder()
                    .setAudioAttributes(attrs)
                    .setAudioFormat(format)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(pcm.length * 2)
                    .build();

            track.write(pcm, 0, pcm.length);
            track.play();

            long waitMs = CuckooSynthesizer.durationMs(pcm.length) + pauseAfterCuckooMs;
            handler.postDelayed(() -> {
                if (cancelled) return;
                releaseTrack();
                cuckooFinished = true;
                ttsDeadlineMs = System.currentTimeMillis() + TTS_WAIT_TIMEOUT_MS;
                trySpeakWhenReady();
            }, waitMs);
        } catch (RuntimeException e) {
            releaseTrack();
            cuckooFinished = true;
            ttsDeadlineMs = System.currentTimeMillis() + TTS_WAIT_TIMEOUT_MS;
            trySpeakWhenReady();
        }
    }

    private void initTts(String enginePkg) {
        if (cancelled) return;
        try {
            TextToSpeech.OnInitListener listener = status -> handler.post(() -> onTtsInitialized(status, enginePkg));
            if (enginePkg != null && !enginePkg.isEmpty()) {
                tts = new TextToSpeech(this, listener, enginePkg);
            } else {
                tts = new TextToSpeech(this, listener);
            }
        } catch (RuntimeException e) {
            onTtsInitialized(TextToSpeech.ERROR, enginePkg);
        }
    }

    private void onTtsInitialized(int status, String enginePkg) {
        if (cancelled) return;
        if (status != TextToSpeech.SUCCESS) {
            if (!triedFallbackEngine && enginePkg != null && !enginePkg.isEmpty()) {
                triedFallbackEngine = true;
                shutdownTts();
                initTts("");
                return;
            }
            ttsInitFinished = true;
            ttsReady = false;
            trySpeakWhenReady();
            return;
        }

        try {
            Locale trTR = Locale.forLanguageTag("tr-TR");
            int langRes = tts.setLanguage(trTR);
            if (langRes == TextToSpeech.LANG_MISSING_DATA || langRes == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts.setLanguage(Locale.forLanguageTag("tr"));
            }

            AudioAttributes speechAttrs = AppPrefs.buildAudioAttributes(channelSetting, AudioAttributes.CONTENT_TYPE_SPEECH);
            tts.setAudioAttributes(speechAttrs);
            tts.setSpeechRate(AppPrefs.getTtsRate(this));
            tts.setPitch(AppPrefs.getTtsPitch(this));

            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override
                public void onStart(String utteranceId) {}

                @Override
                public void onDone(String utteranceId) {
                    handler.post(() -> {
                        if (!cancelled) {
                            cleanupAndStop();
                        }
                    });
                }

                @Override
                public void onError(String utteranceId) {
                    handler.post(() -> {
                        if (!cancelled) {
                            cleanupAndStop();
                        }
                    });
                }

                @Override
                public void onError(String utteranceId, int errorCode) {
                    handler.post(() -> {
                        if (!cancelled) {
                            cleanupAndStop();
                        }
                    });
                }
            });

            ttsReady = true;
        } catch (RuntimeException e) {
            ttsReady = false;
        }
        ttsInitFinished = true;
        trySpeakWhenReady();
    }

    private void trySpeakWhenReady() {
        if (cancelled || !cuckooFinished || speechStarted) return;

        if (!ttsInitFinished) {
            if (System.currentTimeMillis() < ttsDeadlineMs) {
                handler.postDelayed(this::trySpeakWhenReady, 100L);
                return;
            }
            cleanupAndStop();
            return;
        }

        if (!ttsReady || tts == null) {
            cleanupAndStop();
            return;
        }

        // One final quick politeness check right before speaking if wait-for-SR is enabled
        if (AppPrefs.isWaitScreenReaderEnabled(this)
                && isScreenReaderCurrentlySpeaking()
                && System.currentTimeMillis() < waitDeadlineMs) {
            handler.postDelayed(this::trySpeakWhenReady, SR_POLL_INTERVAL_MS);
            return;
        }

        speechStarted = true;
        Bundle params = new Bundle();
        params.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volumeFloat);
        int res = tts.speak(speechText, TextToSpeech.QUEUE_FLUSH, params, UTTERANCE_ID);
        if (res != TextToSpeech.SUCCESS) {
            cleanupAndStop();
        }
    }

    private boolean isInPhoneOrVoipCall() {
        if (audioManager == null) return false;
        int mode = audioManager.getMode();
        return mode == AudioManager.MODE_IN_CALL
                || mode == AudioManager.MODE_IN_COMMUNICATION
                || mode == AudioManager.MODE_RINGTONE;
    }

    private boolean isDeviceSilentOrDnd() {
        if (audioManager != null && audioManager.getRingerMode() != AudioManager.RINGER_MODE_NORMAL) {
            return true;
        }
        if (notificationManager != null) {
            int filter = notificationManager.getCurrentInterruptionFilter();
            return filter != NotificationManager.INTERRUPTION_FILTER_ALL
                    && filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN;
        }
        return false;
    }

    private boolean isScreenReaderCurrentlySpeaking() {
        if (audioManager == null) return false;
        try {
            List<AudioPlaybackConfiguration> configs = audioManager.getActivePlaybackConfigurations();
            if (configs == null) return false;
            for (AudioPlaybackConfiguration cfg : configs) {
                AudioAttributes attrs = cfg.getAudioAttributes();
                if (attrs != null && attrs.getUsage() == AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY) {
                    return true;
                }
            }
        } catch (RuntimeException ignored) {
            // Some heavily modified ROMs may restrict playback inspection
        }
        return false;
    }

    public static boolean isSpokenScreenReaderEnabled(Context ctx) {
        AccessibilityManager am = ctx.getSystemService(AccessibilityManager.class);
        if (am == null || !am.isEnabled()) return false;
        try {
            List<AccessibilityServiceInfo> list = am.getEnabledAccessibilityServiceList(
                    AccessibilityServiceInfo.FEEDBACK_SPOKEN
            );
            return list != null && !list.isEmpty();
        } catch (RuntimeException e) {
            return false;
        }
    }

    private void requestAudioFocusIfEnabled() {
        if (audioManager == null || !AppPrefs.isAudioFocusDuckEnabled(this)) return;
        try {
            AudioAttributes focusAttrs = AppPrefs.buildAudioAttributes(channelSetting, AudioAttributes.CONTENT_TYPE_SPEECH);
            focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(focusAttrs)
                    .setAcceptsDelayedFocusGain(false)
                    .setOnAudioFocusChangeListener(change -> {})
                    .build();
            audioManager.requestAudioFocus(focusRequest);
        } catch (RuntimeException ignored) {
        }
    }

    private void abandonAudioFocus() {
        if (audioManager != null && focusRequest != null) {
            try {
                audioManager.abandonAudioFocusRequest(focusRequest);
            } catch (RuntimeException ignored) {
            }
            focusRequest = null;
        }
    }

    private void acquireWakeLock() {
        if (wakeLock != null && wakeLock.isHeld()) return;
        PowerManager pm = getSystemService(PowerManager.class);
        if (pm != null) {
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "guguksaat:seslendirme");
            wakeLock.acquire(SAFETY_TIMEOUT_MS + 5000L);
        }
    }

    private void releaseWakeLock() {
        if (wakeLock != null && wakeLock.isHeld()) {
            try {
                wakeLock.release();
            } catch (RuntimeException ignored) {
            }
        }
        wakeLock = null;
    }

    private void releaseTrack() {
        if (track != null) {
            try {
                track.stop();
            } catch (RuntimeException ignored) {
            }
            try {
                track.release();
            } catch (RuntimeException ignored) {
            }
            track = null;
        }
    }

    private void shutdownTts() {
        if (tts != null) {
            try {
                tts.stop();
            } catch (RuntimeException ignored) {
            }
            try {
                tts.shutdown();
            } catch (RuntimeException ignored) {
            }
            tts = null;
        }
    }

    private void resetSessionResources() {
        cancelled = true;
        handler.removeCallbacksAndMessages(null);
        releaseTrack();
        shutdownTts();
        abandonAudioFocus();
    }

    private void cleanupAndStop() {
        cancelled = true;
        isPlaying = false;
        handler.removeCallbacksAndMessages(null);
        releaseTrack();
        shutdownTts();
        abandonAudioFocus();
        releaseWakeLock();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        cancelled = true;
        isPlaying = false;
        handler.removeCallbacksAndMessages(null);
        releaseTrack();
        shutdownTts();
        abandonAudioFocus();
        releaseWakeLock();
        super.onDestroy();
    }

    private void ensureNotificationChannel() {
        if (notificationManager == null) return;
        NotificationChannel ch = new NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_LOW
        );
        ch.setDescription(getString(R.string.notif_channel_desc));
        ch.setSound(null, null);
        ch.enableVibration(false);
        ch.setShowBadge(false);
        notificationManager.createNotificationChannel(ch);
    }

    private void updateNotification(String content) {
        if (notificationManager != null) {
            notificationManager.notify(NOTIF_ID, buildNotification(content));
        }
    }

    private Notification buildNotification(String content) {
        PendingIntent openPi = PendingIntent.getActivity(
                this,
                201,
                new Intent(this, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        PendingIntent stopPi = PendingIntent.getService(
                this,
                202,
                new Intent(this, SpeakService.class).setAction(ACTION_STOP),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        Notification.Action stopAction = new Notification.Action.Builder(
                null,
                getString(R.string.action_stop),
                stopPi
        ).build();

        return new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_clock)
                .setContentTitle(getString(R.string.notif_title))
                .setContentText(content)
                .setContentIntent(openPi)
                .addAction(stopAction)
                .setOngoing(true)
                .setCategory(Notification.CATEGORY_ALARM)
                .build();
    }
}
