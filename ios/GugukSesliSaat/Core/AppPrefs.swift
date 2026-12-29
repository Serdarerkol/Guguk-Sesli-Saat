import Foundation
import SwiftUI

/// Centralized UserDefaults-backed preferences for Guguk Sesli Saat (iOS).
@MainActor
final class AppPrefs: ObservableObject {

    static let shared = AppPrefs()

    private let defaults = UserDefaults.standard

    private enum Keys {
        static let enabled = "etkin"
        static let hoursMask = "saatler_mask"
        static let daysMask = "gunler_mask"
        static let intervalMinutes = "aralik_dk"
        static let customTimes = "ozel_zamanlar"

        static let cuckooMode = "guguk_mod"
        static let cuckooSoundStyle = "guguk_ses_tipi"
        static let cuckooOnCustomTimes = "guguk_ozel"
        static let pauseAfterCuckooMs = "guguk_bekleme_ms"

        static let speechStyle = "soylem_stili"
        static let volumePercent = "ses_yuzde"
        static let voiceIdentifier = "tts_ses_kimligi"
        static let ttsRate = "tts_hiz"
        static let ttsPitch = "tts_perde"

        static let audioDucking = "ses_odak_kis"
        static let waitVoiceOver = "ekran_okuyucu_bekle"
        static let voiceOverMaxWaitSec = "ekran_okuyucu_max_sn"
        static let skipInCall = "gorusmede_sus"
        static let keepAwakeInApp = "ekran_acik_tut"
    }

    @Published var isEnabled: Bool {
        didSet { defaults.set(isEnabled, forKey: Keys.enabled) }
    }

    @Published var hoursMask: Int {
        didSet { defaults.set(hoursMask & ScheduleCalculator.allHoursMask, forKey: Keys.hoursMask) }
    }

    @Published var daysMask: Int {
        didSet { defaults.set(daysMask & ScheduleCalculator.allDaysMask, forKey: Keys.daysMask) }
    }

    @Published var intervalMinutes: Int {
        didSet { defaults.set(intervalMinutes, forKey: Keys.intervalMinutes) }
    }

    @Published var customTimes: [String] {
        didSet { defaults.set(customTimes, forKey: Keys.customTimes) }
    }

    @Published var cuckooMode: CuckooSynthesizer.CuckooMode {
        didSet { defaults.set(cuckooMode.rawValue, forKey: Keys.cuckooMode) }
    }

    @Published var cuckooSoundStyle: CuckooSynthesizer.SoundStyle {
        didSet { defaults.set(cuckooSoundStyle.rawValue, forKey: Keys.cuckooSoundStyle) }
    }

    @Published var cuckooOnCustomTimes: Bool {
        didSet { defaults.set(cuckooOnCustomTimes, forKey: Keys.cuckooOnCustomTimes) }
    }

    @Published var pauseAfterCuckooMs: Int {
        didSet { defaults.set(pauseAfterCuckooMs, forKey: Keys.pauseAfterCuckooMs) }
    }

    @Published var speechStyle: TimeSpeakerFormatter.SpeechStyle {
        didSet { defaults.set(speechStyle.rawValue, forKey: Keys.speechStyle) }
    }

    @Published var volumePercent: Int {
        didSet {
            let clamped = max(10, min(100, volumePercent))
            if clamped != volumePercent {
                volumePercent = clamped
            } else {
                defaults.set(clamped, forKey: Keys.volumePercent)
            }
        }
    }

    @Published var voiceIdentifier: String {
        didSet { defaults.set(voiceIdentifier, forKey: Keys.voiceIdentifier) }
    }

    /// Speech rate multiplier (0.7 .. 1.6, default 1.0)
    @Published var ttsRate: Double {
        didSet { defaults.set(ttsRate, forKey: Keys.ttsRate) }
    }

    /// Speech pitch multiplier (0.7 .. 1.4, default 1.0)
    @Published var ttsPitch: Double {
        didSet { defaults.set(ttsPitch, forKey: Keys.ttsPitch) }
    }

    @Published var isAudioDuckingEnabled: Bool {
        didSet { defaults.set(isAudioDuckingEnabled, forKey: Keys.audioDucking) }
    }

    @Published var isWaitVoiceOverEnabled: Bool {
        didSet { defaults.set(isWaitVoiceOverEnabled, forKey: Keys.waitVoiceOver) }
    }

    @Published var voiceOverMaxWaitSec: Int {
        didSet { defaults.set(max(3, min(20, voiceOverMaxWaitSec)), forKey: Keys.voiceOverMaxWaitSec) }
    }

    @Published var isSkipInCallEnabled: Bool {
        didSet { defaults.set(isSkipInCallEnabled, forKey: Keys.skipInCall) }
    }

    @Published var isKeepAwakeInApp: Bool {
        didSet { defaults.set(isKeepAwakeInApp, forKey: Keys.keepAwakeInApp) }
    }

    private init() {
        self.isEnabled = defaults.bool(forKey: Keys.enabled)

        if defaults.object(forKey: Keys.hoursMask) != nil {
            self.hoursMask = defaults.integer(forKey: Keys.hoursMask) & ScheduleCalculator.allHoursMask
        } else {
            self.hoursMask = ScheduleCalculator.allHoursMask
        }

        if defaults.object(forKey: Keys.daysMask) != nil {
            self.daysMask = defaults.integer(forKey: Keys.daysMask) & ScheduleCalculator.allDaysMask
        } else {
            self.daysMask = ScheduleCalculator.allDaysMask
        }

        let storedInterval = defaults.integer(forKey: Keys.intervalMinutes)
        self.intervalMinutes = (storedInterval == 15 || storedInterval == 30 || storedInterval == 60) ? storedInterval : 60

        self.customTimes = (defaults.stringArray(forKey: Keys.customTimes) ?? []).sorted()

        let rawMode = defaults.object(forKey: Keys.cuckooMode) != nil ? defaults.integer(forKey: Keys.cuckooMode) : 0
        self.cuckooMode = CuckooSynthesizer.CuckooMode(rawValue: rawMode) ?? .double

        let rawSound = defaults.object(forKey: Keys.cuckooSoundStyle) != nil ? defaults.integer(forKey: Keys.cuckooSoundStyle) : 0
        self.cuckooSoundStyle = CuckooSynthesizer.SoundStyle(rawValue: rawSound) ?? .realistic

        self.cuckooOnCustomTimes = defaults.object(forKey: Keys.cuckooOnCustomTimes) != nil
            ? defaults.bool(forKey: Keys.cuckooOnCustomTimes)
            : true

        let storedPause = defaults.object(forKey: Keys.pauseAfterCuckooMs) != nil ? defaults.integer(forKey: Keys.pauseAfterCuckooMs) : 300
        self.pauseAfterCuckooMs = storedPause

        let rawSpeech = defaults.object(forKey: Keys.speechStyle) != nil ? defaults.integer(forKey: Keys.speechStyle) : 0
        self.speechStyle = TimeSpeakerFormatter.SpeechStyle(rawValue: rawSpeech) ?? .natural

        let storedVol = defaults.object(forKey: Keys.volumePercent) != nil ? defaults.integer(forKey: Keys.volumePercent) : 85
        self.volumePercent = max(10, min(100, storedVol))

        self.voiceIdentifier = defaults.string(forKey: Keys.voiceIdentifier) ?? ""

        let storedRate = defaults.object(forKey: Keys.ttsRate) != nil ? defaults.double(forKey: Keys.ttsRate) : 1.0
        self.ttsRate = max(0.7, min(1.6, storedRate))

        let storedPitch = defaults.object(forKey: Keys.ttsPitch) != nil ? defaults.double(forKey: Keys.ttsPitch) : 1.0
        self.ttsPitch = max(0.7, min(1.4, storedPitch))

        self.isAudioDuckingEnabled = defaults.object(forKey: Keys.audioDucking) != nil
            ? defaults.bool(forKey: Keys.audioDucking)
            : true

        self.isWaitVoiceOverEnabled = defaults.object(forKey: Keys.waitVoiceOver) != nil
            ? defaults.bool(forKey: Keys.waitVoiceOver)
            : true

        let storedMaxWait = defaults.object(forKey: Keys.voiceOverMaxWaitSec) != nil ? defaults.integer(forKey: Keys.voiceOverMaxWaitSec) : 10
        self.voiceOverMaxWaitSec = max(3, min(20, storedMaxWait))

        self.isSkipInCallEnabled = defaults.object(forKey: Keys.skipInCall) != nil
            ? defaults.bool(forKey: Keys.skipInCall)
            : true

        self.isKeepAwakeInApp = defaults.bool(forKey: Keys.keepAwakeInApp)
    }

    func addCustomTime(hour: Int, minute: Int) -> String {
        let formatted = ScheduleCalculator.formatHHmm(hour: hour, minute: minute)
        if !customTimes.contains(formatted) {
            customTimes = (customTimes + [formatted]).sorted()
        }
        return formatted
    }

    func removeCustomTime(_ time: String) {
        customTimes = customTimes.filter { $0 != time }
    }
}
