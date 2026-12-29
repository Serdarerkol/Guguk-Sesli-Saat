import AVFoundation
import SwiftUI
import UIKit
import UserNotifications

struct ContentView: View {
    @ObservedObject private var prefs = AppPrefs.shared
    @ObservedObject private var playback = ClockPlaybackManager.shared
    @ObservedObject private var scheduler = NotificationScheduler.shared

    @Environment(\.scenePhase) private var scenePhase

    @State private var now = Date()
    @State private var showAddCustomTime = false
    @State private var customTimePickerDate = Date()
    @State private var customTimeToDelete: String?
    @State private var voiceOverRunning = UIAccessibility.isVoiceOverRunning

    private let clockTimer = Timer.publish(every: 1, on: .main, in: .common).autoconnect()

    private var turkishVoices: [AVSpeechSynthesisVoice] {
        ClockPlaybackManager.availableTurkishVoices()
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                headerSection
                bannersSection
                heroCard
                scheduleCard
                customTimesCard
                cuckooAndSpeechCard
                accessibilityCard
            }
            .padding(.horizontal, 16)
            .padding(.top, 12)
            .padding(.bottom, 32)
        }
        .background(AppTheme.bgPage.ignoresSafeArea())
        .onReceive(clockTimer) { date in
            now = date
            playback.handleForegroundTick(now: date, prefs: prefs)
        }
        .onReceive(NotificationCenter.default.publisher(for: UIAccessibility.voiceOverStatusDidChangeNotification)) { _ in
            voiceOverRunning = UIAccessibility.isVoiceOverRunning
        }
        .task {
            await scheduler.refreshAuthorizationStatus()
            if prefs.isEnabled {
                await scheduler.rescheduleNow(prefs: prefs)
            }
            UIApplication.shared.isIdleTimerDisabled = prefs.isKeepAwakeInApp
        }
        .onChange(of: scenePhase) { newPhase in
            if newPhase == .active {
                Task {
                    await scheduler.refreshAuthorizationStatus()
                    if prefs.isEnabled {
                        await scheduler.rescheduleNow(prefs: prefs)
                    }
                }
            }
        }
        .onChange(of: prefs.isKeepAwakeInApp) { keepAwake in
            UIApplication.shared.isIdleTimerDisabled = keepAwake
        }
        .onChange(of: scheduleSignature) { _ in
            scheduler.rescheduleDebounced(prefs: prefs)
        }
        .sheet(isPresented: $showAddCustomTime) {
            addCustomTimeSheet
        }
        .alert("Özel zaman silinsin mi?", isPresented: Binding(
            get: { customTimeToDelete != nil },
            set: { if !$0 { customTimeToDelete = nil } }
        )) {
            Button("Sil", role: .destructive) {
                if let item = customTimeToDelete {
                    prefs.removeCustomTime(item)
                }
                customTimeToDelete = nil
            }
            Button("Vazgeç", role: .cancel) {
                customTimeToDelete = nil
            }
        } message: {
            if let item = customTimeToDelete {
                Text("\(item) özel zamanı kaldırılacak.")
            }
        }
    }

    private var scheduleSignature: String {
        [
            String(prefs.isEnabled),
            String(prefs.hoursMask),
            String(prefs.daysMask),
            String(prefs.intervalMinutes),
            prefs.customTimes.joined(separator: ","),
            String(prefs.cuckooMode.rawValue),
            String(prefs.cuckooSoundStyle.rawValue),
            String(prefs.cuckooOnCustomTimes),
            String(prefs.pauseAfterCuckooMs),
            String(prefs.speechStyle.rawValue),
            String(prefs.volumePercent),
            prefs.voiceIdentifier,
            String(format: "%.2f", prefs.ttsRate),
            String(format: "%.2f", prefs.ttsPitch)
        ].joined(separator: "|")
    }

    // MARK: - Header & Banners

    private var headerSection: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text("Guguk Sesli Saat")
                .font(.system(size: 28, weight: .bold))
                .foregroundColor(AppTheme.textPrimary)
                .accessibilityAddTraits(.isHeader)

            Text("24 saat düzeni • Önce guguk sesi • VoiceOver dostu")
                .font(.subheadline)
                .foregroundColor(AppTheme.textSecondary)
        }
    }

    @ViewBuilder
    private var bannersSection: some View {
        if prefs.isEnabled && scheduler.authorizationStatus == .denied {
            bannerCard(
                title: "Bildirim izni kapalı",
                body: "Ekran kilitliyken saat seslendirmesi yapabilmek için iOS bildirim izni gereklidir.",
                buttonTitle: "Ayarları aç"
            ) {
                if let url = URL(string: UIApplication.openSettingsURLString) {
                    UIApplication.shared.open(url)
                }
            }
        } else if prefs.isEnabled && scheduler.authorizationStatus == .notDetermined {
            bannerCard(
                title: "Bildirim izni gerekli",
                body: "Uygulama kapalıyken de guguk sesi ve saati duyabilmeniz için bildirim izni verin.",
                buttonTitle: "İzin ver"
            ) {
                Task {
                    let granted = await scheduler.requestAuthorization()
                    if granted {
                        await scheduler.rescheduleNow(prefs: prefs)
                    }
                }
            }
        }

        if turkishVoices.isEmpty {
            bannerCard(
                title: "Türkçe konuşma sesi bulunamadı",
                body: "Ayarlar → Erişilebilirlik → Seslendirilen İçerik → Sesler bölümünden Türkçe bir ses indirin.",
                buttonTitle: nil,
                action: nil
            )
        }
    }

    // MARK: - Hero Control Card

    private var heroCard: some View {
        cardContainer {
            VStack(spacing: 12) {
                Text(formattedLiveClock)
                    .font(.system(size: 42, weight: .bold, design: .rounded))
                    .monospacedDigit()
                    .foregroundColor(AppTheme.brandPrimary)
                    .accessibilityHidden(true)

                Text(nextTriggerText)
                    .font(.subheadline.weight(.semibold))
                    .foregroundColor(AppTheme.textSecondary)
                    .multilineTextAlignment(.center)

                Toggle(isOn: Binding(
                    get: { prefs.isEnabled },
                    set: { newValue in
                        prefs.isEnabled = newValue
                        if newValue && scheduler.authorizationStatus == .notDetermined {
                            Task {
                                _ = await scheduler.requestAuthorization()
                                await scheduler.rescheduleNow(prefs: prefs)
                            }
                        }
                    }
                )) {
                    Text("Saat seslendirmeyi etkinleştir")
                        .font(.headline)
                        .foregroundColor(AppTheme.textPrimary)
                }
                .tint(AppTheme.brandPrimary)
                .padding(12)
                .background(AppTheme.brandSoft)
                .cornerRadius(12)

                if let msg = playback.statusMessage {
                    Text(msg)
                        .font(.footnote.weight(.medium))
                        .foregroundColor(AppTheme.accentAmber)
                }

                HStack(spacing: 10) {
                    Button {
                        let cal = Calendar.current
                        playback.playNow(
                            hour: cal.component(.hour, from: now),
                            minute: cal.component(.minute, from: now),
                            isTest: true,
                            prefs: prefs
                        )
                    } label: {
                        Text("Şimdi dene")
                            .font(.headline)
                            .frame(maxWidth: .infinity, minHeight: 46)
                            .foregroundColor(AppTheme.brandOnPrimary)
                            .background(AppTheme.brandPrimary)
                            .cornerRadius(12)
                    }
                    .accessibilityHint("Seçili guguk sesi ve okuma düzeniyle geçerli saati test eder")

                    Button {
                        playback.stop()
                    } label: {
                        Text("Durdur")
                            .font(.headline)
                            .frame(maxWidth: .infinity, minHeight: 46)
                            .foregroundColor(AppTheme.danger)
                            .background(AppTheme.dangerSoft)
                            .overlay(
                                RoundedRectangle(cornerRadius: 12)
                                    .stroke(AppTheme.danger, lineWidth: 1)
                            )
                            .cornerRadius(12)
                    }
                }

                Toggle(isOn: $prefs.isKeepAwakeInApp) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Ekranı açık tut (Masaüstü modu)")
                            .font(.subheadline.weight(.semibold))
                            .foregroundColor(AppTheme.textPrimary)
                        Text("Uygulama açıkken cihaz uyku moduna geçmez ve canlı seslendirme kullanılır.")
                            .font(.caption)
                            .foregroundColor(AppTheme.textSecondary)
                    }
                }
                .tint(AppTheme.brandPrimary)
            }
        }
    }

    // MARK: - Schedule Card

    private var scheduleCard: some View {
        cardContainer {
            VStack(alignment: .leading, spacing: 14) {
                sectionTitle("Zamanlama", subtitle: "Hangi günlerde ve saatlerde seslendirme yapılacağını seçin")

                Picker("Tekrar aralığı", selection: $prefs.intervalMinutes) {
                    Text("Sadece saat başı (:00)").tag(60)
                    Text("Her 30 dakikada (:00, :30)").tag(30)
                    Text("Her 15 dakikada").tag(15)
                }
                .pickerStyle(.menu)
                .tint(AppTheme.brandPrimary)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(10)
                .background(AppTheme.bgSurfaceAlt)
                .cornerRadius(10)
                .accessibilityLabel("Tekrar aralığı")

                VStack(alignment: .leading, spacing: 8) {
                    Text("Aktif günler")
                        .font(.subheadline.weight(.semibold))
                        .foregroundColor(AppTheme.textPrimary)

                    HStack(spacing: 6) {
                        ForEach(0..<7, id: \.self) { idx in
                            let isSelected = (prefs.daysMask & (1 << idx)) != 0
                            pillButton(
                                title: ScheduleCalculator.dayShortNames[idx],
                                isSelected: isSelected,
                                accessibilityLabel: ScheduleCalculator.dayFullNames[idx]
                            ) {
                                prefs.daysMask ^= (1 << idx)
                            }
                        }
                    }

                    HStack(spacing: 8) {
                        presetChip("Her gün") { prefs.daysMask = ScheduleCalculator.allDaysMask }
                        presetChip("Hafta içi") { prefs.daysMask = ScheduleCalculator.weekdaysMask }
                        presetChip("Hafta sonu") { prefs.daysMask = ScheduleCalculator.weekendMask }
                    }
                }

                VStack(alignment: .leading, spacing: 8) {
                    Text("Aktif saatler (24 saat düzeni)")
                        .font(.subheadline.weight(.semibold))
                        .foregroundColor(AppTheme.textPrimary)

                    LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 6), count: 6), spacing: 6) {
                        ForEach(0..<24, id: \.self) { h in
                            let isSelected = (prefs.hoursMask & (1 << h)) != 0
                            let label = String(format: "%02d", h)
                            pillButton(
                                title: label,
                                isSelected: isSelected,
                                accessibilityLabel: "Saat \(label)"
                            ) {
                                prefs.hoursMask ^= (1 << h)
                            }
                        }
                    }

                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            presetChip("Tümü") { prefs.hoursMask = ScheduleCalculator.allHoursMask }
                            presetChip("Gündüz 08–22") { prefs.hoursMask = ScheduleCalculator.daytimeHoursMask }
                            presetChip("Çalışma 09–18") { prefs.hoursMask = ScheduleCalculator.workHoursMask }
                            presetChip("Hiçbiri") { prefs.hoursMask = 0 }
                        }
                    }
                }
            }
        }
    }

    // MARK: - Custom Times Card

    private var customTimesCard: some View {
        cardContainer {
            VStack(alignment: .leading, spacing: 12) {
                sectionTitle(
                    "Özel zamanlar",
                    subtitle: "Saat başı ayarından bağımsız olarak her aktif günde okunur"
                )

                Button {
                    customTimePickerDate = Date()
                    showAddCustomTime = true
                } label: {
                    Text("+ Özel zaman ekle")
                        .font(.headline)
                        .frame(maxWidth: .infinity, minHeight: 44)
                        .foregroundColor(AppTheme.brandOnPrimary)
                        .background(AppTheme.accentAmber)
                        .cornerRadius(12)
                }

                if prefs.customTimes.isEmpty {
                    Text("Henüz özel zaman eklenmedi.")
                        .font(.subheadline)
                        .foregroundColor(AppTheme.textSecondary)
                } else {
                    VStack(spacing: 8) {
                        ForEach(prefs.customTimes, id: \.self) { time in
                            HStack {
                                Text(time)
                                    .font(.title3.weight(.bold))
                                    .monospacedDigit()
                                    .foregroundColor(AppTheme.textPrimary)
                                Spacer()
                                Button {
                                    customTimeToDelete = time
                                } label: {
                                    Text("Sil")
                                        .font(.subheadline.weight(.semibold))
                                        .padding(.horizontal, 14)
                                        .padding(.vertical, 8)
                                        .foregroundColor(AppTheme.danger)
                                        .background(AppTheme.dangerSoft)
                                        .overlay(
                                            RoundedRectangle(cornerRadius: 10)
                                                .stroke(AppTheme.danger, lineWidth: 1)
                                        )
                                        .cornerRadius(10)
                                }
                                .accessibilityLabel("\(time) özel zamanını sil")
                            }
                            .padding(10)
                            .background(AppTheme.bgSurfaceAlt)
                            .cornerRadius(10)
                        }
                    }
                }
            }
        }
    }

    // MARK: - Cuckoo & Speech Card

    private var cuckooAndSpeechCard: some View {
        cardContainer {
            VStack(alignment: .leading, spacing: 14) {
                sectionTitle("Guguk sesi ve konuşma", subtitle: "Ses tonu, tekrar sayısı ve Türkçe okuma ayarları")

                labeledPicker("Guguk sesi tonu", selection: $prefs.cuckooSoundStyle) {
                    ForEach(CuckooSynthesizer.SoundStyle.allCases) { style in
                        Text(style.title).tag(style)
                    }
                }

                labeledPicker("Guguk sesi sayısı", selection: $prefs.cuckooMode) {
                    ForEach(CuckooSynthesizer.CuckooMode.allCases) { mode in
                        Text(mode.title).tag(mode)
                    }
                }

                Toggle(isOn: $prefs.cuckooOnCustomTimes) {
                    Text("Özel zamanlarda ve ara dakikalarda guguk çal")
                        .font(.subheadline)
                        .foregroundColor(AppTheme.textPrimary)
                }
                .tint(AppTheme.brandPrimary)

                VStack(alignment: .leading, spacing: 4) {
                    HStack {
                        Text("Guguk sonrası bekleme")
                            .font(.subheadline.weight(.semibold))
                        Spacer()
                        Text("\(prefs.pauseAfterCuckooMs) ms")
                            .font(.subheadline.weight(.bold))
                            .foregroundColor(AppTheme.brandPrimary)
                    }
                    Slider(
                        value: Binding(
                            get: { Double(prefs.pauseAfterCuckooMs) },
                            set: { prefs.pauseAfterCuckooMs = Int($0.rounded()) }
                        ),
                        in: 150...1200,
                        step: 50
                    )
                    .tint(AppTheme.brandPrimary)
                }

                labeledPicker("Saat okuma düzeni", selection: $prefs.speechStyle) {
                    ForEach(TimeSpeakerFormatter.SpeechStyle.allCases) { style in
                        Text(style.title).tag(style)
                    }
                }

                Text("Önizleme: \"\(TimeSpeakerFormatter.format(hour: 14, minute: 5, style: prefs.speechStyle))\"")
                    .font(.footnote.weight(.medium))
                    .foregroundColor(AppTheme.accentAmber)

                if !turkishVoices.isEmpty {
                    Picker("Türkçe ses", selection: $prefs.voiceIdentifier) {
                        Text("Varsayılan sistem sesi").tag("")
                        ForEach(turkishVoices, id: \.identifier) { voice in
                            Text("\(voice.name) (\(voice.quality == .enhanced ? "Gelişmiş" : "Standart"))")
                                .tag(voice.identifier)
                        }
                    }
                    .pickerStyle(.menu)
                    .tint(AppTheme.brandPrimary)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(10)
                    .background(AppTheme.bgSurfaceAlt)
                    .cornerRadius(10)
                }

                VStack(alignment: .leading, spacing: 4) {
                    HStack {
                        Text("Ses seviyesi")
                            .font(.subheadline.weight(.semibold))
                        Spacer()
                        Text("%\(prefs.volumePercent)")
                            .font(.subheadline.weight(.bold))
                            .foregroundColor(AppTheme.brandPrimary)
                    }
                    Slider(
                        value: Binding(
                            get: { Double(prefs.volumePercent) },
                            set: { prefs.volumePercent = Int($0.rounded()) }
                        ),
                        in: 10...100,
                        step: 5
                    )
                    .tint(AppTheme.brandPrimary)
                }

                VStack(alignment: .leading, spacing: 4) {
                    HStack {
                        Text("Konuşma hızı")
                            .font(.subheadline.weight(.semibold))
                        Spacer()
                        Text(String(format: "%.2fx", prefs.ttsRate))
                            .font(.subheadline.weight(.bold))
                            .foregroundColor(AppTheme.brandPrimary)
                    }
                    Slider(value: $prefs.ttsRate, in: 0.7...1.6, step: 0.05)
                        .tint(AppTheme.brandPrimary)
                }

                VStack(alignment: .leading, spacing: 4) {
                    HStack {
                        Text("Ses perdesi")
                            .font(.subheadline.weight(.semibold))
                        Spacer()
                        Text(String(format: "%.2fx", prefs.ttsPitch))
                            .font(.subheadline.weight(.bold))
                            .foregroundColor(AppTheme.brandPrimary)
                    }
                    Slider(value: $prefs.ttsPitch, in: 0.7...1.4, step: 0.05)
                        .tint(AppTheme.brandPrimary)
                }
            }
        }
    }

    // MARK: - Accessibility Card

    private var accessibilityCard: some View {
        cardContainer {
            VStack(alignment: .leading, spacing: 12) {
                sectionTitle(
                    "Ekran okuyucu ve ses uyumu",
                    subtitle: "VoiceOver, medya sesleri ve telefon görüşmeleriyle uyumlu çalışma"
                )

                Text(voiceOverRunning ? "Durum: VoiceOver açık" : "Durum: VoiceOver kapalı")
                    .font(.subheadline.weight(.semibold))
                    .foregroundColor(AppTheme.brandPrimary)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 6)
                    .background(AppTheme.brandSoft)
                    .cornerRadius(8)

                Toggle(isOn: $prefs.isWaitVoiceOverEnabled) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("VoiceOver konuşurken bekle")
                            .font(.subheadline.weight(.semibold))
                        Text("Düğme etiketleri okunduktan sonra saati seslendirir.")
                            .font(.caption)
                            .foregroundColor(AppTheme.textSecondary)
                    }
                }
                .tint(AppTheme.brandPrimary)

                Toggle(isOn: $prefs.isAudioDuckingEnabled) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Diğer sesleri hafifçe kıs")
                            .font(.subheadline.weight(.semibold))
                        Text("Müzik/video sesini geçici olarak kısar; VoiceOver'ı durdurmaz.")
                            .font(.caption)
                            .foregroundColor(AppTheme.textSecondary)
                    }
                }
                .tint(AppTheme.brandPrimary)

                Toggle(isOn: $prefs.isSkipInCallEnabled) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Görüşme sırasında sessiz kal")
                            .font(.subheadline.weight(.semibold))
                        Text("Telefon veya internet görüşmesi aktifken otomatik okumayı atlar.")
                            .font(.caption)
                            .foregroundColor(AppTheme.textSecondary)
                    }
                }
                .tint(AppTheme.brandPrimary)
            }
        }
    }

    // MARK: - Add Custom Time Sheet

    private var addCustomTimeSheet: some View {
        NavigationStack {
            VStack(spacing: 20) {
                DatePicker(
                    "Saat seçin",
                    selection: $customTimePickerDate,
                    displayedComponents: .hourAndMinute
                )
                .datePickerStyle(.wheel)
                .labelsHidden()
                .environment(\.locale, Locale(identifier: "tr_TR"))

                Spacer()
            }
            .padding()
            .navigationTitle("Özel zaman ekle")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Vazgeç") {
                        showAddCustomTime = false
                    }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Ekle") {
                        let cal = Calendar.current
                        let h = cal.component(.hour, from: customTimePickerDate)
                        let m = cal.component(.minute, from: customTimePickerDate)
                        _ = prefs.addCustomTime(hour: h, minute: m)
                        showAddCustomTime = false
                    }
                }
            }
        }
        .presentationDetents([.medium])
    }

    // MARK: - Helper Views & Formatters

    private var formattedLiveClock: String {
        let cal = Calendar.current
        return String(
            format: "%02d:%02d:%02d",
            cal.component(.hour, from: now),
            cal.component(.minute, from: now),
            cal.component(.second, from: now)
        )
    }

    private var nextTriggerText: String {
        guard prefs.isEnabled else {
            return "Saat seslendirme kapalı"
        }
        let next = ScheduleCalculator.computeUpcomingTriggers(
            from: now,
            hourMask: prefs.hoursMask,
            intervalMinutes: prefs.intervalMinutes,
            daysMask: prefs.daysMask,
            customTimes: Set(prefs.customTimes),
            limit: 1
        ).first
        let label = ScheduleCalculator.formatNextTriggerTurkish(now: now, target: next)
        if scheduler.isScheduling {
            return "Sonraki seslendirme: \(label) • Bildirimler hazırlanıyor…"
        }
        return "Sonraki seslendirme: \(label)"
    }

    private func cardContainer<Content: View>(@ViewBuilder content: () -> Content) -> some View {
        content()
            .padding(16)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(AppTheme.bgSurface)
            .overlay(
                RoundedRectangle(cornerRadius: 16)
                    .stroke(AppTheme.borderSubtle, lineWidth: 1)
            )
            .cornerRadius(16)
    }

    private func bannerCard(title: String, body: String, buttonTitle: String?, action: (() -> Void)?) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(title)
                .font(.subheadline.weight(.bold))
                .foregroundColor(AppTheme.textPrimary)
            Text(body)
                .font(.caption)
                .foregroundColor(AppTheme.textSecondary)
            if let buttonTitle, let action {
                Button(action: action) {
                    Text(buttonTitle)
                        .font(.subheadline.weight(.semibold))
                        .padding(.horizontal, 14)
                        .padding(.vertical, 8)
                        .foregroundColor(AppTheme.accentAmber)
                        .background(AppTheme.bgSurface)
                        .overlay(
                            RoundedRectangle(cornerRadius: 10)
                                .stroke(AppTheme.accentAmber, lineWidth: 1)
                        )
                        .cornerRadius(10)
                }
            }
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(AppTheme.accentSoft)
        .overlay(
            RoundedRectangle(cornerRadius: 14)
                .stroke(AppTheme.accentAmber, lineWidth: 1)
        )
        .cornerRadius(14)
    }

    private func sectionTitle(_ title: String, subtitle: String) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(title)
                .font(.headline)
                .foregroundColor(AppTheme.textPrimary)
                .accessibilityAddTraits(.isHeader)
            Text(subtitle)
                .font(.caption)
                .foregroundColor(AppTheme.textSecondary)
        }
    }

    private func pillButton(title: String, isSelected: Bool, accessibilityLabel: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title)
                .font(.subheadline.weight(.semibold))
                .frame(maxWidth: .infinity, minHeight: 38)
                .foregroundColor(isSelected ? AppTheme.brandOnPrimary : AppTheme.textPrimary)
                .background(isSelected ? AppTheme.brandPrimary : AppTheme.bgSurfaceAlt)
                .overlay(
                    RoundedRectangle(cornerRadius: 10)
                        .stroke(isSelected ? AppTheme.brandPrimary : AppTheme.borderSubtle, lineWidth: 1)
                )
                .cornerRadius(10)
        }
        .accessibilityLabel(accessibilityLabel)
        .accessibilityValue(isSelected ? "Seçili" : "Seçili değil")
    }

    private func presetChip(_ title: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title)
                .font(.caption.weight(.semibold))
                .padding(.horizontal, 12)
                .padding(.vertical, 7)
                .foregroundColor(AppTheme.brandPrimary)
                .background(AppTheme.brandSoft)
                .cornerRadius(8)
        }
    }

    private func labeledPicker<SelectionValue: Hashable, Content: View>(
        _ title: String,
        selection: Binding<SelectionValue>,
        @ViewBuilder content: () -> Content
    ) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(title)
                .font(.subheadline.weight(.semibold))
                .foregroundColor(AppTheme.textPrimary)
            Picker(title, selection: selection, content: content)
                .pickerStyle(.menu)
                .tint(AppTheme.brandPrimary)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(10)
                .background(AppTheme.bgSurfaceAlt)
                .cornerRadius(10)
        }
    }
}
