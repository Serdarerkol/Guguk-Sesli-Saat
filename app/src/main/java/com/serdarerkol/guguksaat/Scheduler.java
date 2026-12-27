package com.serdarerkol.guguksaat;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/**
 * Schedules and cancels exact talking-clock alarms using AlarmManager.
 */
public final class Scheduler {

    private static final int REQUEST_ALARM = 1001;
    private static final int REQUEST_SHOW = 1002;

    private Scheduler() {}

    public static boolean canScheduleExact(Context ctx) {
        AlarmManager am = ctx.getSystemService(AlarmManager.class);
        if (am == null) return false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return am.canScheduleExactAlarms();
        }
        return true;
    }

    /**
     * Computes the next scheduled trigger timestamp, or -1L if disabled / empty.
     */
    public static long getNextTriggerMillis(Context ctx) {
        if (!AppPrefs.isEnabled(ctx)) {
            return -1L;
        }
        return ScheduleCalculator.computeNextTriggerMillis(
                System.currentTimeMillis(),
                AppPrefs.getHoursMask(ctx),
                AppPrefs.getIntervalMinutes(ctx),
                AppPrefs.getDaysMask(ctx),
                AppPrefs.getCustomTimes(ctx)
        );
    }

    /**
     * Schedules the next upcoming alarm, or cancels any pending alarm if disabled.
     *
     * @return next scheduled epoch millis, or -1L if none scheduled.
     */
    public static long schedule(Context ctx) {
        AlarmManager am = ctx.getSystemService(AlarmManager.class);
        if (am == null) return -1L;

        PendingIntent alarmPi = PendingIntent.getBroadcast(
                ctx,
                REQUEST_ALARM,
                new Intent(ctx, AlarmReceiver.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        am.cancel(alarmPi);

        long nextMs = getNextTriggerMillis(ctx);
        if (nextMs <= 0L) {
            return -1L;
        }

        if (canScheduleExact(ctx)) {
            Intent showIntent = new Intent(ctx, MainActivity.class)
                    .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent showPi = PendingIntent.getActivity(
                    ctx,
                    REQUEST_SHOW,
                    showIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
            );
            try {
                am.setAlarmClock(new AlarmManager.AlarmClockInfo(nextMs, showPi), alarmPi);
            } catch (SecurityException e) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextMs, alarmPi);
            }
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextMs, alarmPi);
        }
        return nextMs;
    }
}
