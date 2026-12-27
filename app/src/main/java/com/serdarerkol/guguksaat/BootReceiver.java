package com.serdarerkol.guguksaat;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Re-schedules alarms after device reboot, app update, time/timezone change,
 * or exact-alarm permission change.
 */
public class BootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        Scheduler.schedule(context);
    }
}
