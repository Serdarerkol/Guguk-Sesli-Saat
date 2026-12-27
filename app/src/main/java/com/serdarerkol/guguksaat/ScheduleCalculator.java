package com.serdarerkol.guguksaat;

import java.util.Calendar;
import java.util.Locale;
import java.util.Set;

/**
 * Pure-Java calculator for the next talking-clock trigger timestamp.
 * Supports:
 * - 24-hour active hours bitmask (bit h = hour h)
 * - Interval minutes (60 = top of hour, 30 = :00/:30, 15 = :00/:15/:30/:45)
 * - Active days-of-week bitmask (bit 0 = Monday .. bit 6 = Sunday)
 * - Custom HH:mm times (always respected regardless of hour mask, within active days)
 */
public final class ScheduleCalculator {

    public static final int ALL_HOURS_MASK = 0xFFFFFF; // bits 0..23
    public static final int ALL_DAYS_MASK = 0x7F;      // bits 0..6 (Mon..Sun)
    public static final int WEEKDAYS_MASK = 0x1F;      // bits 0..4 (Mon..Fri)
    public static final int WEEKEND_MASK = 0x60;       // bits 5..6 (Sat..Sun)

    private ScheduleCalculator() {}

    /**
     * Converts Calendar.DAY_OF_WEEK (SUNDAY=1..SATURDAY=7) to bit index (Mon=0..Sun=6).
     */
    public static int dayBitIndex(int calendarDayOfWeek) {
        switch (calendarDayOfWeek) {
            case Calendar.MONDAY:    return 0;
            case Calendar.TUESDAY:   return 1;
            case Calendar.WEDNESDAY: return 2;
            case Calendar.THURSDAY:  return 3;
            case Calendar.FRIDAY:    return 4;
            case Calendar.SATURDAY:  return 5;
            case Calendar.SUNDAY:    return 6;
            default:                 return 0;
        }
    }

    /**
     * Computes the next trigger time strictly after {@code nowMs + 5000ms}.
     *
     * @return epoch millis of next trigger, or {@code -1L} if nothing is scheduled in the next 8 days.
     */
    public static long computeNextTriggerMillis(
            long nowMs,
            int hourMask,
            int intervalMinutes,
            int daysMask,
            Set<String> customTimes
    ) {
        if (daysMask == 0) {
            return -1L;
        }
        int safeInterval = (intervalMinutes == 15 || intervalMinutes == 30) ? intervalMinutes : 60;
        boolean hasCustom = customTimes != null && !customTimes.isEmpty();
        if (hourMask == 0 && !hasCustom) {
            return -1L;
        }

        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(nowMs + 5000L);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        // Move to the start of the next full minute
        cal.add(Calendar.MINUTE, 1);

        // Scan up to 8 days (covers full week + DST edge)
        final int maxMinutes = 8 * 24 * 60;
        for (int i = 0; i < maxMinutes; i++) {
            int dayBit = dayBitIndex(cal.get(Calendar.DAY_OF_WEEK));
            if ((daysMask & (1 << dayBit)) != 0) {
                int h = cal.get(Calendar.HOUR_OF_DAY);
                int m = cal.get(Calendar.MINUTE);
                if (isScheduledMinute(h, m, hourMask, safeInterval, customTimes)) {
                    return cal.getTimeInMillis();
                }
            }
            cal.add(Calendar.MINUTE, 1);
        }
        return -1L;
    }

    /**
     * Checks whether the given (hour, minute) matches either the interval rule
     * (within enabled hours) or a custom HH:mm time.
     */
    public static boolean isScheduledMinute(
            int hour,
            int minute,
            int hourMask,
            int intervalMinutes,
            Set<String> customTimes
    ) {
        int safeInterval = (intervalMinutes == 15 || intervalMinutes == 30) ? intervalMinutes : 60;
        boolean hourEnabled = (hourMask & (1 << hour)) != 0;
        if (hourEnabled && (minute % safeInterval == 0)) {
            return true;
        }
        if (customTimes != null && !customTimes.isEmpty()) {
            String key = formatHHmm(hour, minute);
            return customTimes.contains(key);
        }
        return false;
    }

    public static String formatHHmm(int hour, int minute) {
        return String.format(Locale.US, "%02d:%02d", hour, minute);
    }

    /**
     * Formats a next-trigger timestamp as a human-friendly Turkish label relative to now.
     */
    public static String formatNextTriggerTurkish(long nowMs, long targetMs) {
        if (targetMs <= 0L) {
            return "Planlanmış zaman yok";
        }
        Calendar now = Calendar.getInstance();
        now.setTimeInMillis(nowMs);
        Calendar target = Calendar.getInstance();
        target.setTimeInMillis(targetMs);

        String timeStr = formatHHmm(target.get(Calendar.HOUR_OF_DAY), target.get(Calendar.MINUTE));
        if (sameDay(now, target)) {
            return "Bugün " + timeStr;
        }
        Calendar tomorrow = (Calendar) now.clone();
        tomorrow.add(Calendar.DAY_OF_YEAR, 1);
        if (sameDay(tomorrow, target)) {
            return "Yarın " + timeStr;
        }
        String[] dayNames = {"Pazartesi", "Salı", "Çarşamba", "Perşembe", "Cuma", "Cumartesi", "Pazar"};
        String dayName = dayNames[dayBitIndex(target.get(Calendar.DAY_OF_WEEK))];
        return dayName + " " + timeStr;
    }

    private static boolean sameDay(Calendar a, Calendar b) {
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR)
                && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
    }
}
