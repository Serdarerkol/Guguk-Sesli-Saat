package com.serdarerkol.guguksaat;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import java.util.Calendar;

/**
 * Fires when a scheduled talking-clock alarm triggers.
 */
public class AlarmReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (!AppPrefs.isEnabled(context)) {
            return;
        }

        // Round near-boundary wake-ups (e.g., 12:59:59.950 -> 13:00)
        long now = System.currentTimeMillis();
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(now + 15000L);
        int h = cal.get(Calendar.HOUR_OF_DAY);
        int m = cal.get(Calendar.MINUTE);
        String key = cal.get(Calendar.YEAR) + "-" + cal.get(Calendar.DAY_OF_YEAR) + "-" + ScheduleCalculator.formatHHmm(h, m);

        // Always reschedule the next occurrence first
        Scheduler.schedule(context);

        // Guard against duplicate firing in the same minute
        if (key.equals(AppPrefs.getLastSpokenKey(context))) {
            return;
        }
        AppPrefs.setLastSpokenKey(context, key);

        Intent svc = new Intent(context, SpeakService.class)
                .setAction(SpeakService.ACTION_SPEAK)
                .putExtra(SpeakService.EXTRA_HOUR, h)
                .putExtra(SpeakService.EXTRA_MINUTE, m)
                .putExtra(SpeakService.EXTRA_IS_TEST, false);
        try {
            context.startForegroundService(svc);
        } catch (RuntimeException ignored) {
            // Defensive guard for vendor background-start edge cases
        }
    }
}
