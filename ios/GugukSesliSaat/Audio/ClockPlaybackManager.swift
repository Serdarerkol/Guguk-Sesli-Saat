import AVFoundation
import CallKit
import Foundation
import UIKit

/// Manages foreground live playback of the synthesized cuckoo sound followed by
/// Turkish AVSpeechSynthesizer time announcement, with VoiceOver and call protection.
@MainActor
final class ClockPlaybackManager: NSObject, ObservableObject, AVAudioPlayerDelegate, AVSpeechSynthesizerDelegate {

    static let shared = ClockPlaybackManager()

    @Published private(set) var isPlaying = false
    @Published private(set) var statusMessage: String?

    private var audioPlayer: AVAudioPlayer?
    private let synthesizer = AVSpeechSynthesizer()
    private let callObserver = CXCallObserver()
    private var pendingSpeechText: String?
    private var playbackTask: Task<Void, Never>?
    private var lastAutoSpokenKey: String = ""

    private override init() {
        super.init()
        synthesizer.delegate = self
    }

    static func availableTurkishVoices() -> [AVSpeechSynthesisVoice] {
        AVSpeechSynthesisVoice.speechVoices()
            .filter { $0.language.lowercased().hasPrefix("tr") }
            .sorted { $0.name < $1.name }
    }

    func isInPhoneOrVoipCall() -> Bool {
        callObserver.calls.contains { !$0.hasEnded }
    }

    func playNow(hour: Int, minute: Int, isTest: Bool, prefs: AppPrefs) {
        stop()

        if !isTest && prefs.isSkipInCallEnabled && isInPhoneOrVoipCall() {
            return
        }

        isPlaying = true
        statusMessage = isTest && UIAccessibility.isVoiceOverRunning && prefs.isWaitVoiceOverEnabled
            ? "Ekran okuyucunun susması bekleniyor…"
            : "Saat seslendiriliyor…"

        let cuckooCalls = CuckooSynthesizer.effectiveCallCount(
            mode: prefs.cuckooMode,
            hour24: hour,
            minute: minute,
            cuckooOnCustomTimes: prefs.cuckooOnCustomTimes,
            isTest: isTest
        )
        let soundStyle = prefs.cuckooSoundStyle
        let volume = Float(prefs.volumePercent) / 100.0
        let pauseMs = prefs.pauseAfterCuckooMs
        let speechText = TimeSpeakerFormatter.format(hour: hour, minute: minute, style: prefs.speechStyle)
        let voiceId = prefs.voiceIdentifier
        let rate = prefs.ttsRate
        let pitch = prefs.ttsPitch
        let ducking = prefs.isAudioDuckingEnabled
        let waitVO = prefs.isWaitVoiceOverEnabled

        playbackTask = Task { [weak self] in
            guard let self else { return }

            // Give VoiceOver a short grace period on manual button press so it finishes reading the button
            if isTest && waitVO && UIAccessibility.isVoiceOverRunning {
                try? await Task.sleep(nanoseconds: 1_200_000_000)
                if Task.isCancelled { return }
            }

            self.statusMessage = "Saat seslendiriliyor…"
            self.configureAudioSession(duckOthers: ducking)

            if cuckooCalls > 0 {
                let pcm = await Task.detached(priority: .userInitiated) {
                    let samples = CuckooSynthesizer.synthesize(callCount: cuckooCalls, volume: volume, style: soundStyle)
                    return CuckooSynthesizer.encodeWAV(pcm: samples)
                }.value

                if Task.isCancelled { return }

                do {
                    let player = try AVAudioPlayer(data: pcm)
                    player.delegate = self
                    player.prepareToPlay()
                    self.audioPlayer = player
                    self.pendingSpeechText = speechText
                    player.play()
                    return
                } catch {
                    // Fall through to direct speech if audio player fails
                }
            }

            self.speak(
                text: speechText,
                voiceIdentifier: voiceId,
                rate: rate,
                pitch: pitch,
                volume: volume,
                delayMs: 0
            )
        }
    }

    /// Called by the foreground 1-second timer to announce scheduled times while the app is open.
    func handleForegroundTick(now: Date = Date(), prefs: AppPrefs) {
        guard prefs.isEnabled else { return }
        let cal = Calendar.current
        let second = cal.component(.second, from: now)
        guard second <= 2 else { return }

        let weekday = cal.component(.weekday, from: now)
        let dayBit = ScheduleCalculator.dayBitIndex(weekday: weekday)
        guard (prefs.daysMask & (1 << dayBit)) != 0 else { return }

        let hour = cal.component(.hour, from: now)
        let minute = cal.component(.minute, from: now)
        let customSet = Set(prefs.customTimes)
        guard ScheduleCalculator.isScheduledMinute(
            hour: hour,
            minute: minute,
            hourMask: prefs.hoursMask,
            intervalMinutes: prefs.intervalMinutes,
            customTimes: customSet
        ) else { return }

        let key = String(
            format: "%04d-%02d-%02d-%02d-%02d",
            cal.component(.year, from: now),
            cal.component(.month, from: now),
            cal.component(.day, from: now),
            hour,
            minute
        )
        guard key != lastAutoSpokenKey else { return }
        lastAutoSpokenKey = key

        playNow(hour: hour, minute: minute, isTest: false, prefs: prefs)
    }

    func stop() {
        playbackTask?.cancel()
        playbackTask = nil
        pendingSpeechText = nil

        if let player = audioPlayer {
            player.stop()
            audioPlayer = nil
        }
        if synthesizer.isSpeaking {
            synthesizer.stopSpeaking(at: .immediate)
        }
        deactivateAudioSession()
        isPlaying = false
        statusMessage = nil
    }

    // MARK: - Private Helpers

    private func speak(
        text: String,
        voiceIdentifier: String,
        rate: Double,
        pitch: Double,
        volume: Float,
        delayMs: Int
    ) {
        playbackTask = Task { [weak self] in
            guard let self else { return }
            if delayMs > 0 {
                try? await Task.sleep(nanoseconds: UInt64(delayMs) * 1_000_000)
                if Task.isCancelled { return }
            }
            let utterance = SpeechAudioRenderer.shared.makeUtterance(
                text: text,
                voiceIdentifier: voiceIdentifier,
                rateMultiplier: rate,
                pitchMultiplier: pitch,
                volume: volume
            )
            self.synthesizer.speak(utterance)
        }
    }

    private func configureAudioSession(duckOthers: Bool) {
        let session = AVAudioSession.sharedInstance()
        let options: AVAudioSession.CategoryOptions = duckOthers ? [.duckOthers] : [.mixWithOthers]
        try? session.setCategory(.playback, mode: .spokenAudio, options: options)
        try? session.setActive(true)
    }

    private func deactivateAudioSession() {
        let session = AVAudioSession.sharedInstance()
        try? session.setActive(false, options: .notifyOthersOnDeactivation)
    }

    // MARK: - AVAudioPlayerDelegate

    nonisolated func audioPlayerDidFinishPlaying(_ player: AVAudioPlayer, successfully flag: Bool) {
        Task { @MainActor [weak self] in
            guard let self else { return }
            self.audioPlayer = nil
            guard self.isPlaying, let text = self.pendingSpeechText else {
                self.stop()
                return
            }
            self.pendingSpeechText = nil
            let prefs = AppPrefs.shared
            self.speak(
                text: text,
                voiceIdentifier: prefs.voiceIdentifier,
                rate: prefs.ttsRate,
                pitch: prefs.ttsPitch,
                volume: Float(prefs.volumePercent) / 100.0,
                delayMs: prefs.pauseAfterCuckooMs
            )
        }
    }

    // MARK: - AVSpeechSynthesizerDelegate

    nonisolated func speechSynthesizer(_ synthesizer: AVSpeechSynthesizer, didFinish utterance: AVSpeechUtterance) {
        Task { @MainActor [weak self] in
            self?.stop()
        }
    }

    nonisolated func speechSynthesizer(_ synthesizer: AVSpeechSynthesizer, didCancel utterance: AVSpeechUtterance) {
        Task { @MainActor [weak self] in
            self?.stop()
        }
    }
}
