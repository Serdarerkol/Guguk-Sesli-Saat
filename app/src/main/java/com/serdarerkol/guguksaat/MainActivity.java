package com.serdarerkol.guguksaat;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.speech.tts.TextToSpeech;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Clean, high-contrast, fully TalkBack-accessible Turkish settings UI
 * for Guguk Sesli Saat.
 */
public class MainActivity extends Activity {

    private static final int REQ_NOTIF_PERM = 501;

    private static final String[] DAY_SHORT = {"Pzt", "Sal", "Çar", "Per", "Cum", "Cmt", "Paz"};
    private static final String[] DAY_FULL = {"Pazartesi", "Salı", "Çarşamba", "Perşembe", "Cuma", "Cumartesi", "Pazar"};

    private final Handler clockHandler = new Handler(Looper.getMainLooper());
    private final Runnable clockTick = new Runnable() {
        @Override
        public void run() {
            updateLiveClockAndNext();
            clockHandler.postDelayed(this, 1000L);
        }
    };

    private LinearLayout rootContent;
    private LinearLayout bannerContainer;
    private TextView liveClockView;
    private TextView nextTriggerView;
    private TextView srStatusBadge;
    private TextView speechPreviewView;
    private TextView customEmptyView;
    private LinearLayout customListContainer;

    private final Button[] hourButtons = new Button[24];
    private final Button[] dayButtons = new Button[7];

    private TextToSpeech probeTts;
    private boolean turkishVoiceMissing = false;
    private final List<TextToSpeech.EngineInfo> installedEngines = new ArrayList<>();

    private int cBgPage, cBgSurface, cBgSurfaceAlt, cBorder;
    private int cTextPrimary, cTextSecondary;
    private int cPrimary, cOnPrimary, cPrimarySoft;
    private int cAccent, cAccentSoft;
    private int cDanger, cDangerSoft;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        loadThemeColors();

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(cBgPage);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);

        rootContent = new LinearLayout(this);
        rootContent.setOrientation(LinearLayout.VERTICAL);
        rootContent.setPadding(dp(16), dp(14), dp(16), dp(28));
        scroll.addView(rootContent, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Android 15 edge-to-edge inset handling
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            int top, bottom, left, right;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                android.graphics.Insets sys = insets.getInsets(WindowInsets.Type.systemBars());
                top = sys.top;
                bottom = sys.bottom;
                left = sys.left;
                right = sys.right;
            } else {
                top = insets.getSystemWindowInsetTop();
                bottom = insets.getSystemWindowInsetBottom();
                left = insets.getSystemWindowInsetLeft();
                right = insets.getSystemWindowInsetRight();
            }
            rootContent.setPadding(dp(16) + left, dp(14) + top, dp(16) + right, dp(28) + bottom);
            return insets;
        });

        setContentView(scroll);
        buildUi();
        probeTtsEngines();
        maybeRequestNotificationPermission();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshBanners();
        refreshScreenReaderBadge();
        updateLiveClockAndNext();
        clockHandler.removeCallbacks(clockTick);
        clockHandler.post(clockTick);
    }

    @Override
    protected void onPause() {
        clockHandler.removeCallbacks(clockTick);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        clockHandler.removeCallbacks(clockTick);
        if (probeTts != null) {
            try {
                probeTts.shutdown();
            } catch (RuntimeException ignored) {
            }
            probeTts = null;
        }
        super.onDestroy();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_NOTIF_PERM) {
            refreshBanners();
        }
    }

    private void loadThemeColors() {
        cBgPage = getColor(R.color.bg_page);
        cBgSurface = getColor(R.color.bg_surface);
        cBgSurfaceAlt = getColor(R.color.bg_surface_alt);
        cBorder = getColor(R.color.border_subtle);
        cTextPrimary = getColor(R.color.text_primary);
        cTextSecondary = getColor(R.color.text_secondary);
        cPrimary = getColor(R.color.brand_primary);
        cOnPrimary = getColor(R.color.brand_on_primary);
        cPrimarySoft = getColor(R.color.brand_soft);
        cAccent = getColor(R.color.accent_amber);
        cAccentSoft = getColor(R.color.accent_soft);
        cDanger = getColor(R.color.danger);
        cDangerSoft = getColor(R.color.danger_soft);
    }

    private void maybeRequestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF_PERM);
            }
        }
    }

    private void probeTtsEngines() {
        try {
            probeTts = new TextToSpeech(this, status -> runOnUiThread(() -> {
                if (probeTts == null) return;
                if (status == TextToSpeech.SUCCESS) {
                    installedEngines.clear();
                    List<TextToSpeech.EngineInfo> list = probeTts.getEngines();
                    if (list != null) {
                        installedEngines.addAll(list);
                    }
                    int langRes = probeTts.isLanguageAvailable(Locale.forLanguageTag("tr-TR"));
                    if (langRes == TextToSpeech.LANG_MISSING_DATA || langRes == TextToSpeech.LANG_NOT_SUPPORTED) {
                        int fallback = probeTts.isLanguageAvailable(Locale.forLanguageTag("tr"));
                        turkishVoiceMissing = (fallback == TextToSpeech.LANG_MISSING_DATA || fallback == TextToSpeech.LANG_NOT_SUPPORTED);
                    } else {
                        turkishVoiceMissing = false;
                    }
                    refreshBanners();
                }
            }));
        } catch (RuntimeException ignored) {
        }
    }

    private void buildUi() {
        rootContent.removeAllViews();

        // App Header
        TextView title = makeText("Guguk Sesli Saat", 26, cTextPrimary, true);
        setAccessibilityHeading(title);
        rootContent.addView(title);

        TextView subtitle = makeText("24 saat düzeni • Önce guguk sesi • Ekran okuyucu dostu", 13.5f, cTextSecondary, false);
        subtitle.setPadding(0, dp(2), 0, dp(12));
        rootContent.addView(subtitle);

        // Conditional permission/status banners
        bannerContainer = new LinearLayout(this);
        bannerContainer.setOrientation(LinearLayout.VERTICAL);
        rootContent.addView(bannerContainer);

        // Hero Control Card
        LinearLayout heroCard = makeCard();
        liveClockView = makeText("00:00:00", 40, cPrimary, true);
        liveClockView.setFontFeatureSettings("tnum");
        liveClockView.setGravity(Gravity.CENTER_HORIZONTAL);
        liveClockView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        heroCard.addView(liveClockView);

        nextTriggerView = makeText("", 14.5f, cTextSecondary, true);
        nextTriggerView.setGravity(Gravity.CENTER_HORIZONTAL);
        nextTriggerView.setPadding(0, dp(4), 0, dp(12));
        nextTriggerView.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        heroCard.addView(nextTriggerView);

        Switch masterSwitch = new Switch(this);
        masterSwitch.setText("Saat seslendirmeyi etkinleştir");
        masterSwitch.setTextColor(cTextPrimary);
        masterSwitch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        masterSwitch.setTypeface(null, Typeface.BOLD);
        masterSwitch.setMinimumHeight(dp(52));
        masterSwitch.setPadding(dp(12), dp(8), dp(12), dp(8));
        masterSwitch.setBackground(makeRoundRect(cPrimarySoft, cBorder, 12, 1));
        masterSwitch.setChecked(AppPrefs.isEnabled(this));
        masterSwitch.setOnCheckedChangeListener((btn, checked) -> {
            AppPrefs.setEnabled(this, checked);
            Scheduler.schedule(this);
            updateLiveClockAndNext();
        });
        heroCard.addView(masterSwitch, marginBottom(12));

        LinearLayout actionRow = new LinearLayout(this);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);

        Button testBtn = makeFilledButton("Şimdi dene", cPrimary, cOnPrimary);
        testBtn.setContentDescription("Guguk sesini ve şu anki 24 saat duyurusunu şimdi dene");
        testBtn.setOnClickListener(v -> startTestSpeak());
        LinearLayout.LayoutParams lpTest = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f);
        lpTest.setMarginEnd(dp(8));
        actionRow.addView(testBtn, lpTest);

        Button stopBtn = makeOutlinedButton("Durdur", cDanger, cDangerSoft, cDanger);
        stopBtn.setContentDescription("Devam eden guguk sesini ve konuşmayı durdur");
        stopBtn.setOnClickListener(v -> stopSpeaking());
        LinearLayout.LayoutParams lpStop = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        actionRow.addView(stopBtn, lpStop);

        heroCard.addView(actionRow);
        rootContent.addView(heroCard);

        // Card 1: Schedule (Interval, Days, 24-Hour Grid)
        buildScheduleCard();

        // Card 2: Custom Times
        buildCustomTimesCard();

        // Card 3: Cuckoo & Speech Settings
        buildAudioSpeechCard();

        // Card 4: Screen Reader Compatibility
        buildScreenReaderCard();

        refreshBanners();
        refreshScreenReaderBadge();
        updateLiveClockAndNext();
    }

    private void buildScheduleCard() {
        LinearLayout card = makeCard();
        addSectionHeader(card, "Saatler ve tekrar aralığı",
                "Hangi gün, hangi saatlerde ve kaç dakikada bir seslendirme yapılacağını seçin.");

        // Interval selector
        Button intervalBtn = makeSettingRowButton(
                "Tekrar aralığı",
                intervalLabel(AppPrefs.getIntervalMinutes(this))
        );
        intervalBtn.setOnClickListener(v -> {
            String[] labels = {
                    "Sadece saat başı (:00)",
                    "Her 30 dakikada (:00 ve :30)",
                    "Her 15 dakikada (:00, :15, :30, :45)"
            };
            int[] values = {60, 30, 15};
            int curIdx = 0;
            int curVal = AppPrefs.getIntervalMinutes(this);
            for (int i = 0; i < values.length; i++) {
                if (values[i] == curVal) curIdx = i;
            }
            new AlertDialog.Builder(this)
                    .setTitle("Tekrar aralığı")
                    .setSingleChoiceItems(labels, curIdx, (d, which) -> {
                        AppPrefs.setIntervalMinutes(this, values[which]);
                        updateSettingRowSubtitle(intervalBtn, "Tekrar aralığı", intervalLabel(values[which]));
                        Scheduler.schedule(this);
                        updateLiveClockAndNext();
                        d.dismiss();
                    })
                    .setNegativeButton("Vazgeç", null)
                    .show();
        });
        card.addView(intervalBtn, marginBottom(12));

        // Days of week
        TextView daysLabel = makeText("Aktif günler", 14.5f, cTextPrimary, true);
        daysLabel.setPadding(0, dp(2), 0, dp(6));
        card.addView(daysLabel);

        LinearLayout dayPresets = new LinearLayout(this);
        dayPresets.setOrientation(LinearLayout.HORIZONTAL);
        dayPresets.addView(makeChip("Her gün", () -> applyDaysMask(ScheduleCalculator.ALL_DAYS_MASK)), chipLp());
        dayPresets.addView(makeChip("Hafta içi", () -> applyDaysMask(ScheduleCalculator.WEEKDAYS_MASK)), chipLp());
        dayPresets.addView(makeChip("Hafta sonu", () -> applyDaysMask(ScheduleCalculator.WEEKEND_MASK)), chipLp(true));
        card.addView(dayPresets, marginBottom(8));

        LinearLayout dayRow = new LinearLayout(this);
        dayRow.setOrientation(LinearLayout.HORIZONTAL);
        int daysMask = AppPrefs.getDaysMask(this);
        for (int i = 0; i < 7; i++) {
            final int bit = 1 << i;
            final int idx = i;
            Button b = new Button(this);
            b.setAllCaps(false);
            b.setText(DAY_SHORT[i]);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            b.setTypeface(null, Typeface.BOLD);
            b.setPadding(0, 0, 0, 0);
            b.setMinimumHeight(dp(44));
            b.setMinHeight(dp(44));
            b.setMinWidth(0);
            b.setMinimumWidth(0);
            setCheckboxAccessibility(b, () -> (AppPrefs.getDaysMask(this) & bit) != 0);
            styleTogglePill(b, (daysMask & bit) != 0, DAY_FULL[i]);
            b.setOnClickListener(v -> {
                int mask = AppPrefs.getDaysMask(this);
                int next = ((mask & bit) != 0) ? (mask & ~bit) : (mask | bit);
                AppPrefs.setDaysMask(this, next);
                styleTogglePill(dayButtons[idx], (next & bit) != 0, DAY_FULL[idx]);
                Scheduler.schedule(this);
                updateLiveClockAndNext();
            });
            dayButtons[i] = b;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(44), 1f);
            if (i < 6) lp.setMarginEnd(dp(4));
            dayRow.addView(b, lp);
        }
        card.addView(dayRow, marginBottom(16));

        // 24-Hour Grid
        TextView hoursLabel = makeText("Aktif saatler (24 saat düzeni)", 14.5f, cTextPrimary, true);
        hoursLabel.setPadding(0, dp(2), 0, dp(6));
        card.addView(hoursLabel);

        LinearLayout presetRow1 = new LinearLayout(this);
        presetRow1.setOrientation(LinearLayout.HORIZONTAL);
        presetRow1.addView(makeChip("Tümü", () -> applyHoursMask(ScheduleCalculator.ALL_HOURS_MASK)), chipLp());
        presetRow1.addView(makeChip("Gündüz 08–22", () -> applyHoursMask(rangeMask(8, 22))), chipLp(true));
        card.addView(presetRow1, marginBottom(6));

        LinearLayout presetRow2 = new LinearLayout(this);
        presetRow2.setOrientation(LinearLayout.HORIZONTAL);
        presetRow2.addView(makeChip("Çalışma 09–18", () -> applyHoursMask(rangeMask(9, 18))), chipLp());
        presetRow2.addView(makeChip("Hiçbiri", () -> applyHoursMask(0)), chipLp(true));
        card.addView(presetRow2, marginBottom(10));

        int hourMask = AppPrefs.getHoursMask(this);
        for (int row = 0; row < 6; row++) {
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.HORIZONTAL);
            for (int col = 0; col < 4; col++) {
                final int h = row * 4 + col;
                final int bit = 1 << h;
                final String label = String.format(Locale.US, "%02d:00", h);

                Button hb = new Button(this);
                hb.setAllCaps(false);
                hb.setText(label);
                hb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                hb.setTypeface(null, Typeface.BOLD);
                hb.setPadding(0, 0, 0, 0);
                hb.setMinimumHeight(dp(48));
                hb.setMinHeight(dp(48));
                setCheckboxAccessibility(hb, () -> (AppPrefs.getHoursMask(this) & bit) != 0);
                styleTogglePill(hb, (hourMask & bit) != 0, label);
                hb.setOnClickListener(v -> {
                    int mask = AppPrefs.getHoursMask(this);
                    int next = ((mask & bit) != 0) ? (mask & ~bit) : (mask | bit);
                    AppPrefs.setHoursMask(this, next);
                    styleTogglePill(hourButtons[h], (next & bit) != 0, label);
                    Scheduler.schedule(this);
                    updateLiveClockAndNext();
                });
                hourButtons[h] = hb;
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(48), 1f);
                if (col < 3) lp.setMarginEnd(dp(6));
                r.addView(hb, lp);
            }
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (row < 5) rlp.bottomMargin = dp(6);
            card.addView(r, rlp);
        }

        rootContent.addView(card);
    }

    private void buildCustomTimesCard() {
        LinearLayout card = makeCard();
        addSectionHeader(card, "Özel zamanlar",
                "Saat başı seçiminden bağımsız olarak istediğiniz dakika ve saatlerde seslendirme ekleyin.");

        Button addBtn = makeFilledButton("+ Özel zaman ekle", cAccent, getColor(R.color.brand_on_primary));
        // Ensure crisp white text on amber in light mode
        addBtn.setTextColor(isDarkMode() ? cBgPage : 0xFFFFFFFF);
        addBtn.setOnClickListener(v -> {
            Calendar now = Calendar.getInstance();
            new TimePickerDialog(this, (picker, h, m) -> {
                Set<String> set = AppPrefs.getCustomTimes(this);
                String formatted = ScheduleCalculator.formatHHmm(h, m);
                set.add(formatted);
                AppPrefs.setCustomTimes(this, set);
                Scheduler.schedule(this);
                refreshCustomTimesList();
                updateLiveClockAndNext();
                Toast.makeText(this, formatted + " eklendi", Toast.LENGTH_SHORT).show();
            }, now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE), true).show();
        });
        card.addView(addBtn, marginBottom(10));

        customEmptyView = makeText("Henüz özel zaman eklenmedi.", 13.5f, cTextSecondary, false);
        customEmptyView.setPadding(dp(4), dp(4), dp(4), dp(2));
        card.addView(customEmptyView);

        customListContainer = new LinearLayout(this);
        customListContainer.setOrientation(LinearLayout.VERTICAL);
        card.addView(customListContainer);

        refreshCustomTimesList();
        rootContent.addView(card);
    }

    private void refreshCustomTimesList() {
        customListContainer.removeAllViews();
        Set<String> times = AppPrefs.getCustomTimes(this);
        customEmptyView.setVisibility(times.isEmpty() ? View.VISIBLE : View.GONE);

        for (String time : times) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), dp(6), dp(8), dp(6));
            row.setBackground(makeRoundRect(cBgSurfaceAlt, cBorder, 10, 1));

            TextView tv = makeText(time, 18, cTextPrimary, true);
            tv.setFontFeatureSettings("tnum");
            row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            Button del = makeOutlinedButton("Sil", cDanger, cDangerSoft, cDanger);
            del.setContentDescription(time + " özel zamanını sil");
            del.setMinimumHeight(dp(44));
            del.setMinHeight(dp(44));
            del.setPadding(dp(14), dp(4), dp(14), dp(4));
            del.setOnClickListener(v -> new AlertDialog.Builder(this)
                    .setTitle("Özel zamanı sil")
                    .setMessage(time + " silinsin mi?")
                    .setPositiveButton("Sil", (d, w) -> {
                        Set<String> cur = AppPrefs.getCustomTimes(this);
                        cur.remove(time);
                        AppPrefs.setCustomTimes(this, cur);
                        Scheduler.schedule(this);
                        refreshCustomTimesList();
                        updateLiveClockAndNext();
                    })
                    .setNegativeButton("Vazgeç", null)
                    .show());
            row.addView(del, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)));

            customListContainer.addView(row, marginBottom(6));
        }
    }

    private void buildAudioSpeechCard() {
        LinearLayout card = makeCard();
        addSectionHeader(card, "Guguk sesi ve 24 saat okuma",
                "Önce çalan guguk sesini ve ardından okunan Türkçe saatin biçimini kişiselleştirin.");

        // Cuckoo sound style
        Button cuckooSoundBtn = makeSettingRowButton("Guguk sesi tonu", cuckooSoundStyleLabel(AppPrefs.getCuckooSoundStyle(this)));
        cuckooSoundBtn.setOnClickListener(v -> {
            String[] labels = {
                    "Gerçekçi ahşap guguk (Orijinal - Önerilen)",
                    "Klasik yumuşak flüt",
                    "Doğal orman guguk kuşu"
            };
            int cur = AppPrefs.getCuckooSoundStyle(this);
            new AlertDialog.Builder(this)
                    .setTitle("Guguk sesi tonu")
                    .setSingleChoiceItems(labels, cur, (d, which) -> {
                        AppPrefs.setCuckooSoundStyle(this, which);
                        updateSettingRowSubtitle(cuckooSoundBtn, "Guguk sesi tonu", cuckooSoundStyleLabel(which));
                        d.dismiss();
                    })
                    .setNegativeButton("Vazgeç", null)
                    .show();
        });
        card.addView(cuckooSoundBtn, marginBottom(8));

        // Cuckoo mode
        Button cuckooBtn = makeSettingRowButton("Guguk sesi sayısı", cuckooModeLabel(AppPrefs.getCuckooMode(this)));
        cuckooBtn.setOnClickListener(v -> {
            String[] labels = {
                    "2 kez \"gu-guk\" (Klasik)",
                    "1 kez \"gu-guk\" (Kısa)",
                    "Saate göre (1–12 kez)",
                    "Kapalı (Sadece saati söyle)"
            };
            int cur = AppPrefs.getCuckooMode(this);
            new AlertDialog.Builder(this)
                    .setTitle("Guguk sesi sayısı")
                    .setSingleChoiceItems(labels, cur, (d, which) -> {
                        AppPrefs.setCuckooMode(this, which);
                        updateSettingRowSubtitle(cuckooBtn, "Guguk sesi sayısı", cuckooModeLabel(which));
                        d.dismiss();
                    })
                    .setNegativeButton("Vazgeç", null)
                    .show();
        });
        card.addView(cuckooBtn, marginBottom(8));

        // Cuckoo on custom / off-hour times
        Switch cuckooCustom = makeSwitchRow(
                "Özel ve ara dakikalarda da guguk sesi çal",
                "Kapalıysa sadece saat başında (:00) guguk sesi çalar.",
                AppPrefs.isCuckooOnCustomTimes(this),
                checked -> AppPrefs.setCuckooOnCustomTimes(this, checked)
        );
        card.addView(cuckooCustom, marginBottom(8));

        // Pause after cuckoo
        Button pauseBtn = makeSettingRowButton(
                "Guguk sesi sonrası bekleme",
                AppPrefs.getPauseAfterCuckooMs(this) + " ms"
        );
        pauseBtn.setOnClickListener(v -> {
            int[] values = {150, 300, 500, 800, 1200};
            String[] labels = {"150 ms (Hızlı)", "300 ms (Doğal)", "500 ms (Rahat)", "800 ms", "1200 ms"};
            int cur = AppPrefs.getPauseAfterCuckooMs(this);
            int curIdx = 1;
            for (int i = 0; i < values.length; i++) if (values[i] == cur) curIdx = i;
            new AlertDialog.Builder(this)
                    .setTitle("Guguk sesi sonrası bekleme")
                    .setSingleChoiceItems(labels, curIdx, (d, which) -> {
                        AppPrefs.setPauseAfterCuckooMs(this, values[which]);
                        updateSettingRowSubtitle(pauseBtn, "Guguk sesi sonrası bekleme", values[which] + " ms");
                        d.dismiss();
                    })
                    .setNegativeButton("Vazgeç", null)
                    .show();
        });
        card.addView(pauseBtn, marginBottom(8));

        // Speech format style
        Button styleBtn = makeSettingRowButton("Saat okuma düzeni", speechStyleLabel(AppPrefs.getSpeechStyle(this)));
        styleBtn.setOnClickListener(v -> {
            String[] labels = {
                    "Doğal 24 saat (\"Saat on dört\")",
                    "Tam 24 saat (\"Saat on dört, sıfır sıfır\")",
                    "Kısa (\"On dört\")"
            };
            int cur = AppPrefs.getSpeechStyle(this);
            new AlertDialog.Builder(this)
                    .setTitle("24 saat okuma düzeni")
                    .setSingleChoiceItems(labels, cur, (d, which) -> {
                        AppPrefs.setSpeechStyle(this, which);
                        updateSettingRowSubtitle(styleBtn, "Saat okuma düzeni", speechStyleLabel(which));
                        updateSpeechPreview();
                        d.dismiss();
                    })
                    .setNegativeButton("Vazgeç", null)
                    .show();
        });
        card.addView(styleBtn, marginBottom(4));

        speechPreviewView = makeText("", 13, cAccent, false);
        speechPreviewView.setPadding(dp(12), dp(2), dp(12), dp(10));
        updateSpeechPreview();
        card.addView(speechPreviewView);

        // Volume slider (10..100%)
        card.addView(makeSliderRow(
                "Uygulama ses seviyesi",
                "%",
                10,
                100,
                AppPrefs.getVolumePercent(this),
                val -> AppPrefs.setVolumePercent(this, val)
        ), marginBottom(8));

        // TTS Rate slider (70..160 -> 0.7x..1.6x)
        card.addView(makeSliderRow(
                "Konuşma hızı",
                "x",
                70,
                160,
                Math.round(AppPrefs.getTtsRate(this) * 100f),
                val -> AppPrefs.setTtsRate(this, val / 100f),
                true
        ), marginBottom(8));

        // TTS Pitch slider (70..140 -> 0.7x..1.4x)
        card.addView(makeSliderRow(
                "Ses perdesi (ton)",
                "x",
                70,
                140,
                Math.round(AppPrefs.getTtsPitch(this) * 100f),
                val -> AppPrefs.setTtsPitch(this, val / 100f),
                true
        ), marginBottom(10));

        // TTS Engine selector (key accessibility perk: pick a different voice than TalkBack!)
        Button engineBtn = makeSettingRowButton(
                "Ses motoru (TTS)",
                ttsEngineDisplayName(AppPrefs.getTtsEngine(this))
        );
        engineBtn.setOnClickListener(v -> showTtsEngineDialog(engineBtn));
        card.addView(engineBtn, marginBottom(8));

        Button openTtsBtn = makeOutlinedButton("Telefon TTS ayarlarını aç", cPrimary, cBgSurfaceAlt, cBorder);
        openTtsBtn.setOnClickListener(v -> openTtsSettings());
        card.addView(openTtsBtn);

        rootContent.addView(card);
    }

    private void buildScreenReaderCard() {
        LinearLayout card = makeCard();
        addSectionHeader(card, "Ekran okuyucu uyumu",
                "TalkBack ve diğer ekran okuyucularla çakışmaması için özel koruma ayarları.");

        srStatusBadge = makeText("", 13.5f, cPrimary, true);
        srStatusBadge.setPadding(dp(12), dp(8), dp(12), dp(8));
        srStatusBadge.setBackground(makeRoundRect(cPrimarySoft, cBorder, 10, 1));
        card.addView(srStatusBadge, marginBottom(10));

        card.addView(makeSwitchRow(
                "Ekran okuyucu konuşurken bekle",
                "Erişilebilirlik sesi çalıyorsa bitene kadar bekler, sonra guguk ve saati okur.",
                AppPrefs.isWaitScreenReaderEnabled(this),
                checked -> AppPrefs.setWaitScreenReaderEnabled(this, checked)
        ), marginBottom(8));

        Button maxWaitBtn = makeSettingRowButton(
                "En fazla bekleme süresi",
                AppPrefs.getScreenReaderMaxWaitSec(this) + " saniye"
        );
        maxWaitBtn.setOnClickListener(v -> {
            int[] vals = {5, 10, 15, 20};
            String[] labels = {"5 saniye", "10 saniye (Önerilen)", "15 saniye", "20 saniye"};
            int cur = AppPrefs.getScreenReaderMaxWaitSec(this);
            int idx = 1;
            for (int i = 0; i < vals.length; i++) if (vals[i] == cur) idx = i;
            new AlertDialog.Builder(this)
                    .setTitle("En fazla bekleme süresi")
                    .setSingleChoiceItems(labels, idx, (d, which) -> {
                        AppPrefs.setScreenReaderMaxWaitSec(this, vals[which]);
                        updateSettingRowSubtitle(maxWaitBtn, "En fazla bekleme süresi", vals[which] + " saniye");
                        d.dismiss();
                    })
                    .setNegativeButton("Vazgeç", null)
                    .show();
        });
        card.addView(maxWaitBtn, marginBottom(8));

        Button channelBtn = makeSettingRowButton(
                "Ses kanalı",
                audioChannelLabel(AppPrefs.getAudioChannel(this))
        );
        channelBtn.setOnClickListener(v -> {
            String[] labels = {
                    "Alarm — Sessiz modda da çalar, ayrı ses düzeyi",
                    "Medya (Önerilen) — TalkBack'ten bağımsız kanal",
                    "Bildirim — Bildirim ses düzeyini izler",
                    "Erişilebilirlik — Ekran okuyucuyla aynı kanal"
            };
            int cur = AppPrefs.getAudioChannel(this);
            new AlertDialog.Builder(this)
                    .setTitle("Ses kanalı")
                    .setSingleChoiceItems(labels, cur, (d, which) -> {
                        AppPrefs.setAudioChannel(this, which);
                        updateSettingRowSubtitle(channelBtn, "Ses kanalı", audioChannelLabel(which));
                        d.dismiss();
                    })
                    .setNegativeButton("Vazgeç", null)
                    .show();
        });
        card.addView(channelBtn, marginBottom(8));

        card.addView(makeSwitchRow(
                "Diğer sesleri hafifçe kıs (Audio Ducking)",
                "Müzik veya video sesini geçici olarak kısar; ekran okuyucuyu durdurmaz.",
                AppPrefs.isAudioFocusDuckEnabled(this),
                checked -> AppPrefs.setAudioFocusDuckEnabled(this, checked)
        ), marginBottom(8));

        card.addView(makeSwitchRow(
                "Telefon ve internet görüşmesinde sessiz kal",
                "Arama veya toplantı sırasında guguk sesi ve saat duyurusu çalınmaz.",
                AppPrefs.isSkipInCallEnabled(this),
                checked -> AppPrefs.setSkipInCallEnabled(this, checked)
        ), marginBottom(8));

        card.addView(makeSwitchRow(
                "Sessiz modda / Rahatsız Etmeyin'de de seslendir",
                "Kapalıysa telefon sessizdeyken veya DND açıkken saat okunmaz.",
                AppPrefs.isPlayInSilentEnabled(this),
                checked -> AppPrefs.setPlayInSilentEnabled(this, checked)
        ));

        rootContent.addView(card);
    }

    private void showTtsEngineDialog(Button targetBtn) {
        List<String> labels = new ArrayList<>();
        List<String> pkgs = new ArrayList<>();
        labels.add("Sistem varsayılanı");
        pkgs.add("");
        for (TextToSpeech.EngineInfo info : installedEngines) {
            String name = TextUtils.isEmpty(info.label) ? info.name : info.label;
            labels.add(name);
            pkgs.add(info.name);
        }
        String curPkg = AppPrefs.getTtsEngine(this);
        int curIdx = 0;
        for (int i = 0; i < pkgs.size(); i++) {
            if (pkgs.get(i).equals(curPkg)) {
                curIdx = i;
                break;
            }
        }
        new AlertDialog.Builder(this)
                .setTitle("Ses motoru seç (TalkBack'ten farklı bir ses seçebilirsiniz)")
                .setSingleChoiceItems(labels.toArray(new String[0]), curIdx, (d, which) -> {
                    AppPrefs.setTtsEngine(this, pkgs.get(which));
                    updateSettingRowSubtitle(targetBtn, "Ses motoru (TTS)", labels.get(which));
                    d.dismiss();
                })
                .setNegativeButton("Vazgeç", null)
                .show();
    }

    private void refreshBanners() {
        bannerContainer.removeAllViews();

        // Exact alarm permission check (Android 12+)
        if (!Scheduler.canScheduleExact(this)) {
            bannerContainer.addView(makeBannerCard(
                    "Tam zamanlı alarm izni kapalı",
                    "Saatin tam saat başında şaşmadan çalması için alarm iznini açın.",
                    "İzin ayarını aç",
                    () -> {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            Intent i = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                                    .setData(Uri.parse("package:" + getPackageName()));
                            safeStartActivity(i);
                        }
                    }
            ));
        }

        // Notification permission check (Android 13+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            bannerContainer.addView(makeBannerCard(
                    "Bildirim izni verilmedi",
                    "Saat okunurken \"Durdur\" düğmesini görebilmek için bildirim izni verin.",
                    "İzin ver",
                    () -> requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF_PERM)
            ));
        }

        // Battery optimization exemption check
        PowerManager pm = getSystemService(PowerManager.class);
        if (pm != null && !pm.isIgnoringBatteryOptimizations(getPackageName())) {
            bannerContainer.addView(makeBannerCard(
                    "Pil kısıtlaması açık",
                    "Arka planda saat başı duyuruların gecikmemesi için pil kısıtlamasını kapatmanız önerilir.",
                    "Pil ayarını aç",
                    () -> {
                        Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                                .setData(Uri.parse("package:" + getPackageName()));
                        if (i.resolveActivity(getPackageManager()) != null) {
                            safeStartActivity(i);
                        } else {
                            safeStartActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                        }
                    }
            ));
        }

        // Turkish TTS voice check
        if (turkishVoiceMissing) {
            bannerContainer.addView(makeBannerCard(
                    "Türkçe ses verisi bulunamadı",
                    "TTS ayarlarından Türkçe dil paketini indirerek net seslendirme alabilirsiniz.",
                    "TTS ayarlarını aç",
                    this::openTtsSettings
            ));
        }
    }

    private void refreshScreenReaderBadge() {
        boolean active = SpeakService.isSpokenScreenReaderEnabled(this);
        if (active) {
            srStatusBadge.setText("Ekran okuyucu algılandı — Akıllı bekleme koruması hazır.");
            srStatusBadge.setTextColor(cPrimary);
            srStatusBadge.setBackground(makeRoundRect(cPrimarySoft, cBorder, 10, 1));
        } else {
            srStatusBadge.setText("Şu anda aktif bir sesli ekran okuyucu algılanmadı (koruma yine de hazır).");
            srStatusBadge.setTextColor(cTextSecondary);
            srStatusBadge.setBackground(makeRoundRect(cBgSurfaceAlt, cBorder, 10, 1));
        }
    }

    private void updateLiveClockAndNext() {
        Calendar now = Calendar.getInstance();
        liveClockView.setText(String.format(Locale.US, "%02d:%02d:%02d",
                now.get(Calendar.HOUR_OF_DAY),
                now.get(Calendar.MINUTE),
                now.get(Calendar.SECOND)));

        if (!AppPrefs.isEnabled(this)) {
            nextTriggerView.setText("Durum: Kapalı");
            nextTriggerView.setTextColor(cTextSecondary);
            return;
        }
        long nextMs = Scheduler.getNextTriggerMillis(this);
        String nextLabel = ScheduleCalculator.formatNextTriggerTurkish(System.currentTimeMillis(), nextMs);
        nextTriggerView.setText("Sonraki seslendirme: " + nextLabel);
        nextTriggerView.setTextColor(nextMs > 0 ? cPrimary : cDanger);
    }

    private void updateSpeechPreview() {
        int style = AppPrefs.getSpeechStyle(this);
        String p0 = TimeSpeakerFormatter.format(0, 0, style);
        String p1 = TimeSpeakerFormatter.format(14, 0, style);
        String p2 = TimeSpeakerFormatter.format(14, 5, style);
        speechPreviewView.setText("Örnek: \"" + p0 + "\"  •  \"" + p1 + "\"  •  \"" + p2 + "\"");
    }

    private void startTestSpeak() {
        Calendar now = Calendar.getInstance();
        Intent svc = new Intent(this, SpeakService.class)
                .setAction(SpeakService.ACTION_SPEAK)
                .putExtra(SpeakService.EXTRA_HOUR, now.get(Calendar.HOUR_OF_DAY))
                .putExtra(SpeakService.EXTRA_MINUTE, now.get(Calendar.MINUTE))
                .putExtra(SpeakService.EXTRA_IS_TEST, true);
        startForegroundService(svc);
        if (SpeakService.isSpokenScreenReaderEnabled(this) && AppPrefs.isWaitScreenReaderEnabled(this)) {
            Toast.makeText(this, "Ekran okuyucunun susması bekleniyor…", Toast.LENGTH_SHORT).show();
        }
    }

    private void stopSpeaking() {
        Intent svc = new Intent(this, SpeakService.class).setAction(SpeakService.ACTION_STOP);
        startService(svc);
    }

    private void applyDaysMask(int mask) {
        AppPrefs.setDaysMask(this, mask);
        for (int i = 0; i < 7; i++) {
            styleTogglePill(dayButtons[i], (mask & (1 << i)) != 0, DAY_FULL[i]);
        }
        Scheduler.schedule(this);
        updateLiveClockAndNext();
    }

    private void applyHoursMask(int mask) {
        AppPrefs.setHoursMask(this, mask);
        for (int h = 0; h < 24; h++) {
            String label = String.format(Locale.US, "%02d:00", h);
            styleTogglePill(hourButtons[h], (mask & (1 << h)) != 0, label);
        }
        Scheduler.schedule(this);
        updateLiveClockAndNext();
    }

    private int rangeMask(int startHour, int endHour) {
        int mask = 0;
        for (int h = startHour; h <= endHour; h++) {
            mask |= (1 << h);
        }
        return mask;
    }

    private void openTtsSettings() {
        safeStartActivity(new Intent("com.android.settings.TTS_SETTINGS"));
    }

    private void safeStartActivity(Intent intent) {
        try {
            startActivity(intent);
        } catch (RuntimeException e) {
            Toast.makeText(this, "Ayar ekranı açılamadı.", Toast.LENGTH_SHORT).show();
        }
    }

    private String intervalLabel(int interval) {
        if (interval == 15) return "Her 15 dakikada (:00, :15, :30, :45)";
        if (interval == 30) return "Her 30 dakikada (:00 ve :30)";
        return "Sadece saat başı (:00)";
    }

    private String cuckooSoundStyleLabel(int style) {
        if (style == CuckooSynthesizer.SOUND_CLASSIC) {
            return "Klasik yumuşak flüt";
        }
        if (style == CuckooSynthesizer.SOUND_NATURE_BIRD) {
            return "Doğal orman guguk kuşu";
        }
        return "Gerçekçi ahşap guguk (Orijinal)";
    }

    private String cuckooModeLabel(int mode) {
        switch (mode) {
            case CuckooSynthesizer.MODE_SINGLE: return "1 kez \"gu-guk\"";
            case CuckooSynthesizer.MODE_BY_HOUR: return "Saate göre (1–12 kez)";
            case CuckooSynthesizer.MODE_OFF: return "Kapalı (Sadece saati söyle)";
            case CuckooSynthesizer.MODE_DOUBLE:
            default: return "2 kez \"gu-guk\" (Klasik)";
        }
    }

    private String speechStyleLabel(int style) {
        switch (style) {
            case TimeSpeakerFormatter.STYLE_EXPLICIT_24: return "Tam 24 saat (\"sıfır sıfır\" ile)";
            case TimeSpeakerFormatter.STYLE_SHORT: return "Kısa (sadece rakam okuma)";
            case TimeSpeakerFormatter.STYLE_NATURAL:
            default: return "Doğal 24 saat (\"Saat on dört\")";
        }
    }

    private String audioChannelLabel(int ch) {
        switch (ch) {
            case AppPrefs.CHANNEL_ALARM: return "Alarm";
            case AppPrefs.CHANNEL_NOTIFICATION: return "Bildirim";
            case AppPrefs.CHANNEL_ACCESSIBILITY: return "Erişilebilirlik";
            case AppPrefs.CHANNEL_MEDIA:
            default: return "Medya (Önerilen)";
        }
    }

    private String ttsEngineDisplayName(String pkg) {
        if (pkg == null || pkg.isEmpty()) return "Sistem varsayılanı";
        for (TextToSpeech.EngineInfo info : installedEngines) {
            if (pkg.equals(info.name)) {
                return TextUtils.isEmpty(info.label) ? info.name : info.label;
            }
        }
        return pkg;
    }

    // --- UI helper builders ---

    private LinearLayout makeCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.setBackground(makeRoundRect(cBgSurface, cBorder, 16, 1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(14);
        card.setLayoutParams(lp);
        return card;
    }

    private LinearLayout makeBannerCard(String heading, String body, String buttonLabel, Runnable onClick) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.setBackground(makeRoundRect(cAccentSoft, cAccent, 14, 1));

        TextView h = makeText(heading, 15, cTextPrimary, true);
        card.addView(h);
        TextView b = makeText(body, 13, cTextSecondary, false);
        b.setPadding(0, dp(2), 0, dp(8));
        card.addView(b);

        Button act = makeOutlinedButton(buttonLabel, cAccent, cBgSurface, cAccent);
        act.setMinimumHeight(dp(42));
        act.setMinHeight(dp(42));
        act.setOnClickListener(v -> onClick.run());
        card.addView(act);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(12);
        card.setLayoutParams(lp);
        return card;
    }

    private void addSectionHeader(LinearLayout parent, String title, String subtitle) {
        TextView h = makeText(title, 18, cTextPrimary, true);
        setAccessibilityHeading(h);
        parent.addView(h);

        TextView s = makeText(subtitle, 13, cTextSecondary, false);
        s.setPadding(0, dp(2), 0, dp(12));
        parent.addView(s);
    }

    private Button makeSettingRowButton(String title, String value) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        b.setPadding(dp(14), dp(10), dp(14), dp(10));
        b.setMinimumHeight(dp(56));
        b.setBackground(makeRoundRect(cBgSurfaceAlt, cBorder, 12, 1));
        b.setTextColor(cTextPrimary);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        updateSettingRowSubtitle(b, title, value);
        return b;
    }

    private void updateSettingRowSubtitle(Button b, String title, String value) {
        b.setText(title + "\n" + value);
        b.setContentDescription(title + ": " + value + ". Değiştirmek için dokunun.");
    }

    private Switch makeSwitchRow(String title, String subtitle, boolean checked, java.util.function.Consumer<Boolean> onChange) {
        Switch sw = new Switch(this);
        sw.setText(title + "\n" + subtitle);
        sw.setTextColor(cTextPrimary);
        sw.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        sw.setPadding(dp(12), dp(10), dp(12), dp(10));
        sw.setMinimumHeight(dp(56));
        sw.setBackground(makeRoundRect(cBgSurfaceAlt, cBorder, 12, 1));
        sw.setChecked(checked);
        sw.setOnCheckedChangeListener((btn, isChecked) -> onChange.accept(isChecked));
        return sw;
    }

    private LinearLayout makeSliderRow(String label, String unit, int min, int max, int initial, java.util.function.IntConsumer onChange) {
        return makeSliderRow(label, unit, min, max, initial, onChange, false);
    }

    private LinearLayout makeSliderRow(String label, String unit, int min, int max, int initial, java.util.function.IntConsumer onChange, boolean divideBy100) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(dp(12), dp(10), dp(12), dp(8));
        wrap.setBackground(makeRoundRect(cBgSurfaceAlt, cBorder, 12, 1));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        TextView titleTv = makeText(label, 14, cTextPrimary, true);
        header.addView(titleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView valTv = makeText(formatSliderValue(initial, unit, divideBy100), 14, cPrimary, true);
        valTv.setFontFeatureSettings("tnum");
        header.addView(valTv);
        wrap.addView(header);

        SeekBar bar = new SeekBar(this);
        bar.setMax(max - min);
        bar.setProgress(Math.max(0, Math.min(max - min, initial - min)));
        bar.setMinimumHeight(dp(44));
        bar.setContentDescription(label + ", " + formatSliderValue(initial, unit, divideBy100));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int v = min + progress;
                String txt = formatSliderValue(v, unit, divideBy100);
                valTv.setText(txt);
                seekBar.setContentDescription(label + ", " + txt);
                if (fromUser) {
                    onChange.accept(v);
                }
            }

            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        wrap.addView(bar);
        return wrap;
    }

    private String formatSliderValue(int val, String unit, boolean divideBy100) {
        if (divideBy100) {
            return String.format(Locale.US, "%.2f%s", val / 100f, unit);
        }
        return "%" + val;
    }

    private Button makeFilledButton(String text, int bg, int fg) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(text);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        b.setTypeface(null, Typeface.BOLD);
        b.setTextColor(fg);
        b.setMinimumHeight(dp(50));
        b.setBackground(makeRoundRect(bg, bg, 12, 0));
        return b;
    }

    private Button makeOutlinedButton(String text, int textColor, int bg, int stroke) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(text);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        b.setTypeface(null, Typeface.BOLD);
        b.setTextColor(textColor);
        b.setMinimumHeight(dp(50));
        b.setBackground(makeRoundRect(bg, stroke, 12, 1));
        return b;
    }

    private Button makeChip(String text, Runnable onClick) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(text);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        b.setTextColor(cTextPrimary);
        b.setMinimumHeight(dp(42));
        b.setMinHeight(dp(42));
        b.setPadding(dp(10), dp(4), dp(10), dp(4));
        b.setBackground(makeRoundRect(cBgSurfaceAlt, cBorder, 10, 1));
        b.setOnClickListener(v -> onClick.run());
        return b;
    }

    private void styleTogglePill(Button b, boolean selected, String spokenLabel) {
        if (selected) {
            b.setBackground(makeRoundRect(cPrimary, cPrimary, 10, 1));
            b.setTextColor(cOnPrimary);
            b.setContentDescription(spokenLabel + ", seçili");
        } else {
            b.setBackground(makeRoundRect(cBgSurfaceAlt, cBorder, 10, 1));
            b.setTextColor(cTextSecondary);
            b.setContentDescription(spokenLabel + ", seçili değil");
        }
    }

    private void setCheckboxAccessibility(View v, java.util.function.BooleanSupplier isChecked) {
        v.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(CheckBox.class.getName());
                info.setCheckable(true);
                info.setChecked(isChecked.getAsBoolean());
            }
        });
    }

    private void setAccessibilityHeading(View v) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            v.setAccessibilityHeading(true);
        }
    }

    private TextView makeText(String text, float sp, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(null, Typeface.BOLD);
        return tv;
    }

    private GradientDrawable makeRoundRect(int fill, int stroke, int radiusDp, int strokeDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.RECTANGLE);
        gd.setColor(fill);
        gd.setCornerRadius(dp(radiusDp));
        if (strokeDp > 0) {
            gd.setStroke(dp(strokeDp), stroke);
        }
        return gd;
    }

    private LinearLayout.LayoutParams marginBottom(int bottomDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(bottomDp);
        return lp;
    }

    private LinearLayout.LayoutParams chipLp() {
        return chipLp(false);
    }

    private LinearLayout.LayoutParams chipLp(boolean last) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(42), 1f);
        if (!last) lp.setMarginEnd(dp(6));
        return lp;
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics()));
    }

    private boolean isDarkMode() {
        int mode = getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
        return mode == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }
}
