package com.carunit.cams;

import com.carunit.shared.Events;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Starts the location service (and with it the windows) when the unit starts or the app is updated. */
public class Boot extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        Events.add(c, "النظام: " + i.getAction());
        Tracker.start(c, true);
    }
}
