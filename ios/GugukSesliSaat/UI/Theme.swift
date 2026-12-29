import SwiftUI
import UIKit

enum AppTheme {
    static let bgPage = Color(lightHex: 0xF6F2EB, darkHex: 0x111614)
    static let bgSurface = Color(lightHex: 0xFFFFFF, darkHex: 0x1B231F)
    static let bgSurfaceAlt = Color(lightHex: 0xEFEAE0, darkHex: 0x242F2A)
    static let borderSubtle = Color(lightHex: 0xDDD5C7, darkHex: 0x303E37)

    static let textPrimary = Color(lightHex: 0x1A201D, darkHex: 0xEEF3F0)
    static let textSecondary = Color(lightHex: 0x4C5751, darkHex: 0xB0BCB6)

    static let brandPrimary = Color(lightHex: 0x285943, darkHex: 0x78C299)
    static let brandOnPrimary = Color(lightHex: 0xFFFFFF, darkHex: 0x0E2017)
    static let brandSoft = Color(lightHex: 0xE2EFE8, darkHex: 0x1E3529)

    static let accentAmber = Color(lightHex: 0xB4651D, darkHex: 0xE6A660)
    static let accentSoft = Color(lightHex: 0xF7EBDD, darkHex: 0x362717)

    static let danger = Color(lightHex: 0xA93226, darkHex: 0xF08A80)
    static let dangerSoft = Color(lightHex: 0xFBEAE8, darkHex: 0x3A201E)
}

extension Color {
    init(lightHex: UInt32, darkHex: UInt32) {
        self.init(UIColor { traits in
            let hex = (traits.userInterfaceStyle == .dark) ? darkHex : lightHex
            let r = CGFloat((hex >> 16) & 0xFF) / 255.0
            let g = CGFloat((hex >> 8) & 0xFF) / 255.0
            let b = CGFloat(hex & 0xFF) / 255.0
            return UIColor(red: r, green: g, blue: b, alpha: 1.0)
        })
    }
}
