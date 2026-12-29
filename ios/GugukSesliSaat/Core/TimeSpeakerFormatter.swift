import Foundation

/// Pure-Swift 24-hour Turkish time phrasing for unambiguous TTS playback.
enum TimeSpeakerFormatter {

    enum SpeechStyle: Int, CaseIterable, Identifiable {
        case natural = 0      // "Saat on dört", "Saat on dört, sıfır beş", "Saat sıfır sıfır"
        case explicit24 = 1   // "Saat on dört, sıfır sıfır", "Saat sıfır dokuz, sıfır sıfır"
        case short = 2        // "On dört", "On dört, sıfır beş"

        var id: Int { rawValue }

        var title: String {
            switch self {
            case .natural:
                return "Doğal 24 saat (Saat on dört)"
            case .explicit24:
                return "Tam 24 saat (Saat on dört, sıfır sıfır)"
            case .short:
                return "Kısa (On dört)"
            }
        }
    }

    private static let ones = [
        "sıfır", "bir", "iki", "üç", "dört",
        "beş", "altı", "yedi", "sekiz", "dokuz"
    ]

    private static let tens = [
        "", "on", "yirmi", "otuz", "kırk", "elli"
    ]

    static func numberToTurkish(_ value: Int) -> String {
        let v = max(0, min(59, value))
        if v < 10 {
            return ones[v]
        }
        let t = v / 10
        let o = v % 10
        if o == 0 {
            return tens[t]
        }
        return "\(tens[t]) \(ones[o])"
    }

    static func twoDigitToTurkish(_ value: Int) -> String {
        let v = max(0, min(59, value))
        if v < 10 {
            return "sıfır \(ones[v])"
        }
        return numberToTurkish(v)
    }

    static func format(hour: Int, minute: Int, style: SpeechStyle) -> String {
        let h = ((hour % 24) + 24) % 24
        let m = max(0, min(59, minute))

        switch style {
        case .explicit24:
            return "Saat \(twoDigitToTurkish(h)), \(twoDigitToTurkish(m))"
        case .short:
            if h == 0 && m == 0 {
                return "Sıfır sıfır"
            }
            if m == 0 {
                return capitalize(numberToTurkish(h))
            }
            return "\(capitalize(numberToTurkish(h))), \(twoDigitToTurkish(m))"
        case .natural:
            if h == 0 && m == 0 {
                return "Saat sıfır sıfır"
            }
            if m == 0 {
                return "Saat \(numberToTurkish(h))"
            }
            return "Saat \(numberToTurkish(h)), \(twoDigitToTurkish(m))"
        }
    }

    private static func capitalize(_ text: String) -> String {
        guard let first = text.first else { return "" }
        return String(first).uppercased(with: Locale(identifier: "tr_TR")) + text.dropFirst()
    }
}
