import Foundation

/// Pure-Swift wooden cuckoo clock PCM synthesizer (32 kHz, 16-bit mono).
/// Ported directly from Android CuckooSynthesizer.java with identical acoustics:
/// - Realistic Black Forest wooden pipes + bellows latch + room reverb
/// - Classic smooth flute
/// - Wild forest cuckoo bird (Cuculus canorus)
enum CuckooSynthesizer {

    static let sampleRate: Int = 32000

    enum CuckooMode: Int, CaseIterable, Identifiable {
        case double = 0   // 2x "gu-guk" (Klasik)
        case single = 1   // 1x "gu-guk"
        case byHour = 2   // 1..12x saate göre
        case off = 3      // Kapalı

        var id: Int { rawValue }

        var title: String {
            switch self {
            case .double: return "2 kez gu-guk (Klasik)"
            case .single: return "1 kez gu-guk"
            case .byHour: return "Saate göre (1–12 kez)"
            case .off: return "Kapalı"
            }
        }
    }

    enum SoundStyle: Int, CaseIterable, Identifiable {
        case realistic = 0   // Gerçekçi ahşap guguk (Orijinal)
        case classic = 1     // Klasik yumuşak flüt
        case natureBird = 2  // Doğal orman guguk kuşu

        var id: Int { rawValue }

        var title: String {
            switch self {
            case .realistic: return "Gerçekçi ahşap guguk (Orijinal)"
            case .classic: return "Klasik yumuşak flüt"
            case .natureBird: return "Doğal orman guguk kuşu"
            }
        }
    }

    // Classic mode constants
    private static let classicGuHz = 698.46
    private static let classicGukHz = 587.33
    private static let classicGuSec = 0.165
    private static let classicIntraGapSec = 0.105
    private static let classicGukSec = 0.215
    private static let classicCallGapSec = 0.360
    private static let classicTailSec = 0.080

    // Realistic Black Forest cuckoo clock constants
    private static let realGuHz = 783.99
    private static let realGukHz = 659.25
    private static let realLeadInSec = 0.035
    private static let realGuSec = 0.145
    private static let realIntraGapSec = 0.095
    private static let realGukSec = 0.190
    private static let realCallGapSec = 0.340
    private static let realTailSec = 0.180

    // Wild forest cuckoo bird constants
    private static let birdGuHz = 720.0
    private static let birdGukHz = 568.0
    private static let birdLeadInSec = 0.025
    private static let birdGuSec = 0.160
    private static let birdIntraGapSec = 0.120
    private static let birdGukSec = 0.205
    private static let birdCallGapSec = 0.420
    private static let birdTailSec = 0.260

    static func resolveCallCount(mode: CuckooMode, hour24: Int) -> Int {
        switch mode {
        case .off:
            return 0
        case .single:
            return 1
        case .byHour:
            let h12 = ((hour24 % 12) + 12) % 12
            return h12 == 0 ? 12 : h12
        case .double:
            return 2
        }
    }

    static func effectiveCallCount(mode: CuckooMode, hour24: Int, minute: Int, cuckooOnCustomTimes: Bool, isTest: Bool) -> Int {
        if isTest || minute == 0 {
            return resolveCallCount(mode: mode, hour24: hour24)
        }
        guard cuckooOnCustomTimes else { return 0 }
        switch mode {
        case .off: return 0
        case .single, .byHour: return 1
        case .double: return 2
        }
    }

    static func synthesize(callCount: Int, volume: Float, style: SoundStyle) -> [Int16] {
        let calls = max(0, min(12, callCount))
        if calls == 0 || volume <= 0.001 {
            return []
        }
        switch style {
        case .classic:
            return synthesizeClassic(calls: calls, volume: volume)
        case .natureBird:
            return synthesizeNatureBird(calls: calls, volume: volume)
        case .realistic:
            return synthesizeRealistic(calls: calls, volume: volume)
        }
    }

    /// Encodes 16-bit mono PCM samples into a standard WAV container.
    static func encodeWAV(pcm: [Int16], sampleRate: Int = CuckooSynthesizer.sampleRate) -> Data {
        let dataSize = pcm.count * 2
        let byteRate = sampleRate * 2
        var data = Data(capacity: 44 + dataSize)

        func appendASCII(_ s: String) {
            data.append(contentsOf: s.utf8)
        }
        func appendUInt32(_ v: UInt32) {
            var le = v.littleEndian
            data.append(Data(bytes: &le, count: 4))
        }
        func appendUInt16(_ v: UInt16) {
            var le = v.littleEndian
            data.append(Data(bytes: &le, count: 2))
        }

        appendASCII("RIFF")
        appendUInt32(UInt32(36 + dataSize))
        appendASCII("WAVE")
        appendASCII("fmt ")
        appendUInt32(16)
        appendUInt16(1) // PCM
        appendUInt16(1) // Mono
        appendUInt32(UInt32(sampleRate))
        appendUInt32(UInt32(byteRate))
        appendUInt16(2) // Block align
        appendUInt16(16) // Bits per sample
        appendASCII("data")
        appendUInt32(UInt32(dataSize))

        pcm.withUnsafeBufferPointer { buf in
            if let base = buf.baseAddress {
                let raw = UnsafeRawBufferPointer(start: base, count: dataSize)
                data.append(contentsOf: raw)
            }
        }
        return data
    }

    // MARK: - Synthesis Styles

    private static func synthesizeRealistic(calls: Int, volume: Float) -> [Int16] {
        let callDurSec = realGuSec + realIntraGapSec + realGukSec
        let totalSec = realLeadInSec + Double(calls) * callDurSec
            + Double(max(0, calls - 1)) * realCallGapSec + realTailSec
        let totalSamples = Int(ceil(totalSec * Double(sampleRate)))
        var dry = [Double](repeating: 0.0, count: totalSamples)
        var seed: UInt64 = 0xC0C0A1B2C3D4

        renderMechanicalClick(mix: &dry, startSample: Int((0.006 * Double(sampleRate)).rounded()), amp: 0.13, seed: &seed)

        for c in 0..<calls {
            let baseSec = realLeadInSec + Double(c) * (callDurSec + realCallGapSec)
            if c > 0 {
                let tickStart = max(0, Int(((baseSec - 0.024) * Double(sampleRate)).rounded()))
                renderMechanicalClick(mix: &dry, startSample: tickStart, amp: 0.055, seed: &seed)
            }
            let guStart = Int((baseSec * Double(sampleRate)).rounded())
            let gukStart = Int(((baseSec + realGuSec + realIntraGapSec) * Double(sampleRate)).rounded())

            let pitchMul = 1.0 + ((c % 3 == 1) ? -0.003 : (c % 3 == 2 ? 0.002 : 0.0))
            let ampMul = (c % 2 == 0) ? 1.0 : 0.96

            renderRealisticPipeNote(mix: &dry, startSample: guStart, durSec: realGuSec, targetHz: realGuHz * pitchMul, amp: 0.92 * ampMul, seed: &seed, isGu: true)
            renderRealisticPipeNote(mix: &dry, startSample: gukStart, durSec: realGukSec, targetHz: realGukHz * pitchMul, amp: 1.00 * ampMul, seed: &seed, isGu: false)
        }

        let wet = applyWoodCabinetAndRoomReverb(dry: dry)
        return normalizeToPcm16(mix: wet, volume: volume)
    }

    private static func synthesizeClassic(calls: Int, volume: Float) -> [Int16] {
        let callDurSec = classicGuSec + classicIntraGapSec + classicGukSec
        let totalSec = Double(calls) * callDurSec + Double(max(0, calls - 1)) * classicCallGapSec + classicTailSec
        let totalSamples = Int(ceil(totalSec * Double(sampleRate)))
        var mix = [Double](repeating: 0.0, count: totalSamples)
        var seed: UInt64 = 0x5EEDCAFE1234

        for c in 0..<calls {
            let baseSec = Double(c) * (callDurSec + classicCallGapSec)
            let guStart = Int((baseSec * Double(sampleRate)).rounded())
            let gukStart = Int(((baseSec + classicGuSec + classicIntraGapSec) * Double(sampleRate)).rounded())
            let pitchMul = (c % 2 == 0) ? 1.0 : 0.996

            renderPipeNote(mix: &mix, startSample: guStart, durSec: classicGuSec, targetHz: classicGuHz * pitchMul, amp: 0.95, seed: &seed, isGu: true)
            renderPipeNote(mix: &mix, startSample: gukStart, durSec: classicGukSec, targetHz: classicGukHz * pitchMul, amp: 1.0, seed: &seed, isGu: false)
        }

        return normalizeToPcm16(mix: mix, volume: volume)
    }

    private static func synthesizeNatureBird(calls: Int, volume: Float) -> [Int16] {
        let callDurSec = birdGuSec + birdIntraGapSec + birdGukSec
        let totalSec = birdLeadInSec + Double(calls) * callDurSec
            + Double(max(0, calls - 1)) * birdCallGapSec + birdTailSec
        let totalSamples = Int(ceil(totalSec * Double(sampleRate)))
        var dry = [Double](repeating: 0.0, count: totalSamples)
        var seed: UInt64 = 0xB16DCA115EED

        for c in 0..<calls {
            let baseSec = birdLeadInSec + Double(c) * (callDurSec + birdCallGapSec)
            let guStart = Int((baseSec * Double(sampleRate)).rounded())
            let gukStart = Int(((baseSec + birdGuSec + birdIntraGapSec) * Double(sampleRate)).rounded())
            let pitchMul = 1.0 + ((c % 3 == 1) ? -0.006 : (c % 3 == 2 ? 0.004 : 0.0))
            let ampMul = (c % 2 == 0) ? 1.0 : 0.94

            renderNatureBirdNote(mix: &dry, startSample: guStart, durSec: birdGuSec, targetHz: birdGuHz * pitchMul, amp: 0.94 * ampMul, seed: &seed, isGu: true)
            renderNatureBirdNote(mix: &dry, startSample: gukStart, durSec: birdGukSec, targetHz: birdGukHz * pitchMul, amp: 1.00 * ampMul, seed: &seed, isGu: false)
        }

        let wet = applyForestAmbienceAndEcho(dry: dry)
        return normalizeToPcm16(mix: wet, volume: volume)
    }

    // MARK: - Note Renderers

    @inline(__always)
    private static func nextWhiteNoise(seed: inout UInt64) -> Double {
        seed = seed &* 6364136223846793005 &+ 1442695040888963407
        return (Double(seed >> 33) / Double(0x7FFFFFFF)) * 2.0 - 1.0
    }

    private static func renderMechanicalClick(mix: inout [Double], startSample: Int, amp: Double, seed: inout UInt64) {
        let len = Int((0.028 * Double(sampleRate)).rounded())
        var prevNoise = 0.0
        for i in 0..<len where (startSample + i) < mix.count {
            let tSec = Double(i) / Double(sampleRate)
            let env = sin(.pi * min(1.0, Double(i) / (0.002 * Double(sampleRate))) * 0.5)
            let woodBody = sin(2.0 * .pi * 310.0 * tSec) * exp(-tSec * 190.0)
                + 0.45 * sin(2.0 * .pi * 690.0 * tSec) * exp(-tSec * 280.0)
            let white = nextWhiteNoise(seed: &seed)
            let lpNoise = 0.78 * prevNoise + 0.22 * white
            prevNoise = lpNoise
            let latch = lpNoise * exp(-tSec * 420.0) * 0.45
            mix[startSample + i] += (woodBody + latch) * env * amp
        }
    }

    private static func renderRealisticPipeNote(
        mix: inout [Double],
        startSample: Int,
        durSec: Double,
        targetHz: Double,
        amp: Double,
        seed: inout UInt64,
        isGu: Bool
    ) {
        let len = Int((durSec * Double(sampleRate)).rounded())
        let attackLen = Int((0.018 * Double(sampleRate)).rounded())
        let releaseLen = Int((0.048 * Double(sampleRate)).rounded())
        var phase = 0.0
        var lpNoise1 = 0.0
        var lpNoise2 = 0.0

        for i in 0..<len where (startSample + i) < mix.count {
            let t = Double(i) / Double(len)
            var env = 1.0
            if i < attackLen {
                env = 0.5 * (1.0 - cos(.pi * Double(i) / Double(attackLen)))
            } else if i > len - releaseLen {
                let r = len - i
                env = 0.5 * (1.0 - cos(.pi * Double(r) / Double(releaseLen)))
            }
            let bellowsContour = isGu
                ? (0.88 + 0.12 * sin(.pi * min(1.0, t * 1.15)))
                : (0.80 + 0.20 * exp(-t * 2.2))
            let pressure = env * bellowsContour

            let flutter = 0.0022 * sin(2.0 * .pi * 19.0 * (Double(i) / Double(sampleRate)))
            let freq: Double
            if isGu {
                let scoop = (t < 0.14) ? (-0.040 * (1.0 - t / 0.14)) : 0.0
                let droop = -0.016 * t * t
                freq = targetHz * (1.0 + scoop + droop + flutter)
            } else {
                let scoop = (t < 0.12) ? (0.020 * (1.0 - t / 0.12)) : 0.0
                let droop = -0.032 * t * t
                freq = targetHz * (1.0 + scoop + droop + flutter)
            }

            phase += (2.0 * .pi * freq) / Double(sampleRate)

            let hScale = 0.65 + 0.35 * pressure
            let tone = sin(phase)
                + 0.23 * hScale * sin(2.0 * phase + 0.12)
                + 0.17 * hScale * sin(3.0 * phase + 0.35)
                + 0.045 * pressure * sin(4.0 * phase + 0.60)
                + 0.018 * pressure * sin(5.0 * phase + 0.90)

            let white = nextWhiteNoise(seed: &seed)
            lpNoise1 = 0.72 * lpNoise1 + 0.28 * white
            let bandNoise = lpNoise1 - 0.68 * lpNoise2
            lpNoise2 = lpNoise1

            let chiffEnv = exp(-t * 15.0)
            let breath = bandNoise * (0.14 * chiffEnv + 0.035 * pressure)

            mix[startSample + i] += (tone + breath) * pressure * amp
        }
    }

    private static func renderPipeNote(
        mix: inout [Double],
        startSample: Int,
        durSec: Double,
        targetHz: Double,
        amp: Double,
        seed: inout UInt64,
        isGu: Bool
    ) {
        let len = Int((durSec * Double(sampleRate)).rounded())
        let attackLen = Int((0.016 * Double(sampleRate)).rounded())
        let releaseLen = Int((0.055 * Double(sampleRate)).rounded())
        var phase = 0.0
        var prevNoise = 0.0

        for i in 0..<len where (startSample + i) < mix.count {
            let t = Double(i) / Double(len)
            let freq: Double
            if isGu {
                let scoop = (t < 0.14) ? (-0.028 * (1.0 - t / 0.14)) : 0.0
                let droop = -0.012 * t * t
                freq = targetHz * (1.0 + scoop + droop)
            } else {
                let scoop = (t < 0.10) ? (0.016 * (1.0 - t / 0.10)) : 0.0
                let droop = -0.022 * t * t
                freq = targetHz * (1.0 + scoop + droop)
            }

            phase += (2.0 * .pi * freq) / Double(sampleRate)

            let tone = sin(phase)
                + 0.20 * sin(2.0 * phase + 0.15)
                + 0.06 * sin(3.0 * phase + 0.4)

            let white = nextWhiteNoise(seed: &seed)
            let smoothedNoise = 0.72 * prevNoise + 0.28 * white
            prevNoise = smoothedNoise
            let breath = smoothedNoise * exp(-t * 14.0) * 0.06

            var env = 1.0
            if i < attackLen {
                env = 0.5 * (1.0 - cos(.pi * Double(i) / Double(attackLen)))
            } else if i > len - releaseLen {
                let r = len - i
                env = 0.5 * (1.0 - cos(.pi * Double(r) / Double(releaseLen)))
            }
            let sustain = 0.85 + 0.15 * exp(-t * 3.0)

            mix[startSample + i] += (tone + breath) * env * sustain * amp
        }
    }

    private static func renderNatureBirdNote(
        mix: inout [Double],
        startSample: Int,
        durSec: Double,
        targetHz: Double,
        amp: Double,
        seed: inout UInt64,
        isGu: Bool
    ) {
        let len = Int((durSec * Double(sampleRate)).rounded())
        let attackLen = Int(((isGu ? 0.032 : 0.024) * Double(sampleRate)).rounded())
        let releaseLen = Int(((isGu ? 0.056 : 0.072) * Double(sampleRate)).rounded())
        var phase = 0.0
        var lpNoise1 = 0.0
        var lpNoise2 = 0.0

        for i in 0..<len where (startSample + i) < mix.count {
            let t = Double(i) / Double(len)
            let tSec = Double(i) / Double(sampleRate)

            var env = 1.0
            if i < attackLen {
                env = 0.5 * (1.0 - cos(.pi * Double(i) / Double(attackLen)))
            } else if i > len - releaseLen {
                let r = len - i
                env = 0.5 * (1.0 - cos(.pi * Double(r) / Double(releaseLen)))
            }
            let vocalShape = isGu
                ? (0.82 + 0.18 * sin(.pi * min(1.0, t * 1.1)))
                : (0.76 + 0.24 * exp(-t * 2.0))
            let pressure = env * vocalShape

            let vibrato = 0.0045 * sin(2.0 * .pi * 5.5 * tSec) * min(1.0, t * 3.0)
            let freq: Double
            if isGu {
                let rise = (t < 0.22) ? (-0.028 * (1.0 - t / 0.22)) : 0.0
                let fall = -0.010 * t * t
                freq = targetHz * (1.0 + rise + fall + vibrato)
            } else {
                let rise = (t < 0.14) ? (0.016 * (1.0 - t / 0.14)) : 0.0
                let fall = -0.038 * t * t
                freq = targetHz * (1.0 + rise + fall + vibrato)
            }

            phase += (2.0 * .pi * freq) / Double(sampleRate)

            let tone = sin(phase)
                + 0.11 * pressure * sin(2.0 * phase + 0.08)
                + 0.025 * pressure * sin(3.0 * phase + 0.25)

            let white = nextWhiteNoise(seed: &seed)
            lpNoise1 = 0.80 * lpNoise1 + 0.20 * white
            let bandNoise = lpNoise1 - 0.72 * lpNoise2
            lpNoise2 = lpNoise1

            let breathEnv = 0.055 * exp(-t * 8.0) + 0.022 * pressure
            let breath = bandNoise * breathEnv

            mix[startSample + i] += (tone + breath) * pressure * amp
        }
    }

    // MARK: - Reverb & Normalization

    private static func applyWoodCabinetAndRoomReverb(dry: [Double]) -> [Double] {
        var out = [Double](repeating: 0.0, count: dry.count)
        let tapMs = [9.5, 17.3, 27.1, 41.0, 58.5, 79.0]
        let tapGain = [0.21, 0.15, 0.105, 0.070, 0.042, 0.024]
        let tapSamples = tapMs.map { Int((($0 / 1000.0) * Double(sampleRate)).rounded()) }

        var lpWet = 0.0
        for i in 0..<dry.count {
            var reflections = 0.0
            for k in 0..<tapSamples.count {
                let idx = i - tapSamples[k]
                if idx >= 0 {
                    reflections += dry[idx] * tapGain[k]
                }
            }
            lpWet = 0.62 * lpWet + 0.38 * reflections
            out[i] = dry[i] + lpWet
        }

        let fadeOut = min(dry.count, Int((0.010 * Double(sampleRate)).rounded()))
        for i in 0..<fadeOut {
            let idx = dry.count - 1 - i
            out[idx] *= Double(i) / Double(fadeOut)
        }
        return out
    }

    private static func applyForestAmbienceAndEcho(dry: [Double]) -> [Double] {
        var out = [Double](repeating: 0.0, count: dry.count)
        let tapMs = [32.0, 68.0, 118.0, 175.0]
        let tapGain = [0.16, 0.105, 0.062, 0.032]
        let tapSamples = tapMs.map { Int((($0 / 1000.0) * Double(sampleRate)).rounded()) }

        var lpWet = 0.0
        for i in 0..<dry.count {
            var reflections = 0.0
            for k in 0..<tapSamples.count {
                let idx = i - tapSamples[k]
                if idx >= 0 {
                    reflections += dry[idx] * tapGain[k]
                }
            }
            lpWet = 0.72 * lpWet + 0.28 * reflections
            out[i] = dry[i] + lpWet
        }

        let fadeOut = min(dry.count, Int((0.015 * Double(sampleRate)).rounded()))
        for i in 0..<fadeOut {
            let idx = dry.count - 1 - i
            out[idx] *= Double(i) / Double(fadeOut)
        }
        return out
    }

    private static func normalizeToPcm16(mix: [Double], volume: Float) -> [Int16] {
        var maxAbs = 0.0
        for s in mix {
            let a = abs(s)
            if a > maxAbs { maxAbs = a }
        }
        let clampedVol = max(0.0, min(1.0, Double(volume)))
        let targetPeak = 28500.0 * clampedVol
        let scale = (maxAbs > 1e-6) ? (targetPeak / maxAbs) : 0.0

        return mix.map { sample in
            let val = Int((sample * scale).rounded())
            return Int16(max(Int(Int16.min), min(Int(Int16.max), val)))
        }
    }
}
