package com.EJ.ROvadiahYosefCalendar.classes;

import static android.content.Context.MODE_PRIVATE;
import static com.EJ.ROvadiahYosefCalendar.presentation.MainActivity.SHARED_PREF;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class BootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (ReminderClock.needsReminders(intent.getAction(), context.getSharedPreferences(SHARED_PREF, MODE_PRIVATE))) {
            context.sendBroadcast(new Intent(context, ZmanimNotifications.class));
        }
    }
}
