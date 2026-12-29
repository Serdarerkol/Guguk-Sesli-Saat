import Foundation
import UserNotifications

/// Schedules upcoming UNNotificationRequests with pre-rendered cuckoo + Turkish speech
/// WAV files so locked-screen iPhones announce the hour even when the app is closed.
@MainActor
final class NotificationScheduler: ObservableObject {

    static let shared = NotificationScheduler()

    @Published private(set) var authorizationStatus: UNAuthorizationStatus = .notDetermined
    @Published private(set) var scheduledCount: Int = 0
    @Published private(set) var isScheduling: Bool = false

    private let center = UNUserNotificationCenter.current()
    private var rescheduleTask: Task<Void, Never>?

    private init() {}

    func refreshAuthorizationStatus() async {
        let settings = await center.notificationSettings()
        authorizationStatus = settings.authorizationStatus
    }

    func requestAuthorization() async -> Bool {
        do {
            let granted = try await center.requestAuthorization(options: [.alert, .sound, .badge])
            await refreshAuthorizationStatus()
            return granted
        } catch {
            await refreshAuthorizationStatus()
            return false
        }
    }

    func rescheduleDebounced(prefs: AppPrefs) {
        rescheduleTask?.cancel()
        rescheduleTask = Task { [weak self] in
            try? await Task.sleep(nanoseconds: 350_000_000)
            guard !Task.isCancelled else { return }
            await self?.rescheduleNow(prefs: prefs)
        }
    }

    func rescheduleNow(prefs: AppPrefs) async {
        center.removeAllPendingNotificationRequests()

        guard prefs.isEnabled else {
            SpeechAudioRenderer.clearGeneratedSounds()
            scheduledCount = 0
            return
        }

        await refreshAuthorizationStatus()
        guard authorizationStatus == .authorized || authorizationStatus == .provisional else {
            scheduledCount = 0
            return
        }

        isScheduling = true
        defer { isScheduling = false }

        let upcoming = ScheduleCalculator.computeUpcomingTriggers(
            from: Date(),
            hourMask: prefs.hoursMask,
            intervalMinutes: prefs.intervalMinutes,
            daysMask: prefs.daysMask,
            customTimes: Set(prefs.customTimes),
            limit: 60
        )

        SpeechAudioRenderer.clearGeneratedSounds()

        let cal = Calendar.current
        var soundCache: [String: String] = [:]
        var added = 0

        for date in upcoming {
            if Task.isCancelled { return }

            let hour = cal.component(.hour, from: date)
            let minute = cal.component(.minute, from: date)
            let cuckooCalls = CuckooSynthesizer.effectiveCallCount(
                mode: prefs.cuckooMode,
                hour24: hour,
                minute: minute,
                cuckooOnCustomTimes: prefs.cuckooOnCustomTimes,
                isTest: false
            )

            let cacheKey = "\(hour)_\(minute)_\(cuckooCalls)"
            let soundFileName: String?
            if let cached = soundCache[cacheKey] {
                soundFileName = cached
            } else {
                let name = String(format: "guguk_%02d_%02d_%d.wav", hour, minute, cuckooCalls)
                let rendered = await SpeechAudioRenderer.shared.renderNotificationSound(
                    fileName: name,
                    hour: hour,
                    minute: minute,
                    cuckooCalls: cuckooCalls,
                    cuckooStyle: prefs.cuckooSoundStyle,
                    pauseMs: prefs.pauseAfterCuckooMs,
                    speechStyle: prefs.speechStyle,
                    volumePercent: prefs.volumePercent,
                    voiceIdentifier: prefs.voiceIdentifier,
                    rateMultiplier: prefs.ttsRate,
                    pitchMultiplier: prefs.ttsPitch
                )
                if let rendered {
                    soundCache[cacheKey] = rendered
                }
                soundFileName = rendered
            }

            let content = UNMutableNotificationContent()
            content.title = "Guguk Sesli Saat"
            content.body = TimeSpeakerFormatter.format(hour: hour, minute: minute, style: prefs.speechStyle)
            content.interruptionLevel = .timeSensitive
            if let soundFileName {
                content.sound = UNNotificationSound(named: UNNotificationSoundName(rawValue: soundFileName))
            } else {
                content.sound = .default
            }

            let comps = cal.dateComponents([.year, .month, .day, .hour, .minute, .second], from: date)
            let trigger = UNCalendarNotificationTrigger(dateMatching: comps, repeats: false)
            let id = String(format: "guguk_%04d%02d%02d_%02d%02d", comps.year ?? 0, comps.month ?? 0, comps.day ?? 0, hour, minute)
            let req = UNNotificationRequest(identifier: id, content: content, trigger: trigger)

            do {
                try await center.add(req)
                added += 1
            } catch {
                // Continue scheduling remaining notifications
            }
        }

        scheduledCount = added
    }
}
