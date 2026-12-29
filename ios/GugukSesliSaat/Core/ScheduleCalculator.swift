import Foundation

/// Pure-Swift calculator for talking-clock trigger timestamps.
/// - 24-hour active hours bitmask (bit h = hour h)
/// - Interval minutes (60 = top of hour, 30 = :00/:30, 15 = :00/:15/:30/:45)
/// - Active days-of-week bitmask (bit 0 = Monday .. bit 6 = Sunday)
/// - Custom HH:mm times (always respected regardless of hour mask, within active days)
enum ScheduleCalculator {

    static let allHoursMask: Int = 0xFFFFFF
    static let daytimeHoursMask: Int = {
        var m = 0
        for h in 8...22 { m |= (1 << h) }
        return m
    }()
    static let workHoursMask: Int = {
        var m = 0
        for h in 9...18 { m |= (1 << h) }
        return m
    }()

    static let allDaysMask: Int = 0x7F
    static let weekdaysMask: Int = 0x1F
    static let weekendMask: Int = 0x60

    static let dayShortNames = ["Pzt", "Sal", "Çar", "Per", "Cum", "Cmt", "Paz"]
    static let dayFullNames = ["Pazartesi", "Salı", "Çarşamba", "Perşembe", "Cuma", "Cumartesi", "Pazar"]

    /// Converts Calendar weekday (Sunday=1 .. Saturday=7) to bit index (Mon=0 .. Sun=6).
    static func dayBitIndex(weekday: Int) -> Int {
        switch weekday {
        case 2: return 0 // Monday
        case 3: return 1 // Tuesday
        case 4: return 2 // Wednesday
        case 5: return 3 // Thursday
        case 6: return 4 // Friday
        case 7: return 5 // Saturday
        case 1: return 6 // Sunday
        default: return 0
        }
    }

    static func computeUpcomingTriggers(
        from now: Date = Date(),
        hourMask: Int,
        intervalMinutes: Int,
        daysMask: Int,
        customTimes: Set<String>,
        limit: Int = 60
    ) -> [Date] {
        guard daysMask != 0 else { return [] }
        let safeInterval = (intervalMinutes == 15 || intervalMinutes == 30) ? intervalMinutes : 60
        let hasCustom = !customTimes.isEmpty
        guard hourMask != 0 || hasCustom else { return [] }

        var cal = Calendar.current
        cal.locale = Locale(identifier: "tr_TR")

        let startCheck = now.addingTimeInterval(5)
        var comps = cal.dateComponents([.year, .month, .day, .hour, .minute], from: startCheck)
        comps.second = 0
        comps.nanosecond = 0
        guard var cursor = cal.date(from: comps)?.addingTimeInterval(60) else { return [] }

        var results: [Date] = []
        let maxMinutes = 8 * 24 * 60
        for _ in 0..<maxMinutes {
            let weekday = cal.component(.weekday, from: cursor)
            let bit = dayBitIndex(weekday: weekday)
            if (daysMask & (1 << bit)) != 0 {
                let h = cal.component(.hour, from: cursor)
                let m = cal.component(.minute, from: cursor)
                if isScheduledMinute(hour: h, minute: m, hourMask: hourMask, intervalMinutes: safeInterval, customTimes: customTimes) {
                    results.append(cursor)
                    if results.count >= limit {
                        break
                    }
                }
            }
            cursor = cursor.addingTimeInterval(60)
        }
        return results
    }

    static func isScheduledMinute(
        hour: Int,
        minute: Int,
        hourMask: Int,
        intervalMinutes: Int,
        customTimes: Set<String>
    ) -> Bool {
        let safeInterval = (intervalMinutes == 15 || intervalMinutes == 30) ? intervalMinutes : 60
        let hourEnabled = (hourMask & (1 << hour)) != 0
        if hourEnabled && (minute % safeInterval == 0) {
            return true
        }
        if !customTimes.isEmpty {
            return customTimes.contains(formatHHmm(hour: hour, minute: minute))
        }
        return false
    }

    static func formatHHmm(hour: Int, minute: Int) -> String {
        String(format: "%02d:%02d", hour, minute)
    }

    static func formatNextTriggerTurkish(now: Date = Date(), target: Date?) -> String {
        guard let target = target else {
            return "Planlanmış zaman yok"
        }
        let cal = Calendar.current
        let h = cal.component(.hour, from: target)
        let m = cal.component(.minute, from: target)
        let timeStr = formatHHmm(hour: h, minute: m)

        if cal.isDateInToday(target) {
            return "Bugün \(timeStr)"
        }
        if cal.isDateInTomorrow(target) {
            return "Yarın \(timeStr)"
        }
        let bit = dayBitIndex(weekday: cal.component(.weekday, from: target))
        return "\(dayFullNames[bit]) \(timeStr)"
    }
}
