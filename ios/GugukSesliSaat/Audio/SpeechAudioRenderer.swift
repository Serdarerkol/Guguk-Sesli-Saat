import AVFoundation
import Foundation

/// Pre-renders Turkish AVSpeechSynthesizer utterances into 32 kHz 16-bit mono PCM
/// and combines them with CuckooSynthesizer PCM into a <30s WAV file in Library/Sounds/
/// for reliable locked-screen / background iOS notifications.
final class SpeechAudioRenderer {

    static let shared = SpeechAudioRenderer()
    private init() {}

    static var soundsDirectoryURL: URL {
        let library = FileManager.default.urls(for: .libraryDirectory, in: .userDomainMask).first!
        return library.appendingPathComponent("Sounds", isDirectory: true)
    }

    static func ensureSoundsDirectory() throws {
        let dir = soundsDirectoryURL
        if !FileManager.default.fileExists(atPath: dir.path) {
            try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        }
    }

    static func clearGeneratedSounds() {
        let dir = soundsDirectoryURL
        guard let files = try? FileManager.default.contentsOfDirectory(at: dir, includingPropertiesForKeys: nil) else {
            return
        }
        for url in files where url.lastPathComponent.hasPrefix("guguk_") && url.pathExtension == "wav" {
            try? FileManager.default.removeItem(at: url)
        }
    }

    /// Renders `cuckoo PCM + pause + spoken Turkish time` to a WAV file in `Library/Sounds/`.
    /// Returns the filename (e.g. `guguk_14_00.wav`) suitable for `UNNotificationSound(named:)`.
    func renderNotificationSound(
        fileName: String,
        hour: Int,
        minute: Int,
        cuckooCalls: Int,
        cuckooStyle: CuckooSynthesizer.SoundStyle,
        pauseMs: Int,
        speechStyle: TimeSpeakerFormatter.SpeechStyle,
        volumePercent: Int,
        voiceIdentifier: String,
        rateMultiplier: Double,
        pitchMultiplier: Double
    ) async -> String? {
        do {
            try Self.ensureSoundsDirectory()
        } catch {
            return nil
        }

        let vol = Float(max(10, min(100, volumePercent))) / 100.0
        let cuckooPcm = CuckooSynthesizer.synthesize(callCount: cuckooCalls, volume: vol, style: cuckooStyle)

        let text = TimeSpeakerFormatter.format(hour: hour, minute: minute, style: speechStyle)
        let speechPcm = await synthesizeSpeechTo32kMono(
            text: text,
            voiceIdentifier: voiceIdentifier,
            rateMultiplier: rateMultiplier,
            pitchMultiplier: pitchMultiplier,
            volume: vol
        )

        let pauseSamples = Int((Double(max(0, pauseMs)) / 1000.0) * Double(CuckooSynthesizer.sampleRate))
        var combined = [Int16]()
        combined.reserveCapacity(cuckooPcm.count + pauseSamples + speechPcm.count)
        combined.append(contentsOf: cuckooPcm)
        if !cuckooPcm.isEmpty && !speechPcm.isEmpty && pauseSamples > 0 {
            combined.append(contentsOf: repeatElement(Int16(0), count: pauseSamples))
        }
        combined.append(contentsOf: speechPcm)

        guard !combined.isEmpty else { return nil }

        // iOS local notification sounds must be strictly under 30 seconds
        let maxSamples = Int(29.0 * Double(CuckooSynthesizer.sampleRate))
        if combined.count > maxSamples {
            combined = Array(combined.prefix(maxSamples))
        }

        let wavData = CuckooSynthesizer.encodeWAV(pcm: combined, sampleRate: CuckooSynthesizer.sampleRate)
        let outURL = Self.soundsDirectoryURL.appendingPathComponent(fileName)
        do {
            try wavData.write(to: outURL, options: .atomic)
            return fileName
        } catch {
            return nil
        }
    }

    private func synthesizeSpeechTo32kMono(
        text: String,
        voiceIdentifier: String,
        rateMultiplier: Double,
        pitchMultiplier: Double,
        volume: Float
    ) async -> [Int16] {
        await withCheckedContinuation { continuation in
            let synthesizer = AVSpeechSynthesizer()
            let utterance = makeUtterance(
                text: text,
                voiceIdentifier: voiceIdentifier,
                rateMultiplier: rateMultiplier,
                pitchMultiplier: pitchMultiplier,
                volume: volume
            )

            let targetFormat = AVAudioFormat(
                commonFormat: .pcmFormatInt16,
                sampleRate: Double(CuckooSynthesizer.sampleRate),
                channels: 1,
                interleaved: true
            )!

            var converter: AVAudioConverter?
            var collected: [Int16] = []
            var finished = false

            synthesizer.write(utterance) { buffer in
                guard !finished else { return }
                guard let pcmBuffer = buffer as? AVAudioPCMBuffer else { return }

                if pcmBuffer.frameLength == 0 {
                    finished = true
                    continuation.resume(returning: collected)
                    return
                }

                if converter == nil || converter?.inputFormat != pcmBuffer.format {
                    converter = AVAudioConverter(from: pcmBuffer.format, to: targetFormat)
                }
                guard let conv = converter else { return }

                let ratio = targetFormat.sampleRate / pcmBuffer.format.sampleRate
                let outCapacity = AVAudioFrameCount(ceil(Double(pcmBuffer.frameLength) * ratio)) + 64
                guard let outBuffer = AVAudioPCMBuffer(pcmFormat: targetFormat, frameCapacity: outCapacity) else {
                    return
                }

                var inputConsumed = false
                var error: NSError?
                conv.convert(to: outBuffer, error: &error) { _, outStatus in
                    if inputConsumed {
                        outStatus.pointee = .noDataNow
                        return nil
                    }
                    inputConsumed = true
                    outStatus.pointee = .haveData
                    return pcmBuffer
                }

                if error == nil, let ch = outBuffer.int16ChannelData?[0] {
                    let count = Int(outBuffer.frameLength)
                    collected.append(contentsOf: UnsafeBufferPointer(start: ch, count: count))
                }
            }
        }
    }

    func makeUtterance(
        text: String,
        voiceIdentifier: String,
        rateMultiplier: Double,
        pitchMultiplier: Double,
        volume: Float
    ) -> AVSpeechUtterance {
        let utterance = AVSpeechUtterance(string: text)
        if !voiceIdentifier.isEmpty, let chosen = AVSpeechSynthesisVoice(identifier: voiceIdentifier) {
            utterance.voice = chosen
        } else {
            utterance.voice = AVSpeechSynthesisVoice(language: "tr-TR")
                ?? AVSpeechSynthesisVoice(language: "tr")
        }
        let defaultRate = AVSpeechUtteranceDefaultSpeechRate
        let mappedRate = defaultRate * Float(rateMultiplier)
        utterance.rate = max(AVSpeechUtteranceMinimumSpeechRate, min(AVSpeechUtteranceMaximumSpeechRate, mappedRate))
        utterance.pitchMultiplier = max(0.7, min(1.4, Float(pitchMultiplier)))
        utterance.volume = max(0.1, min(1.0, volume))
        return utterance
    }
}
