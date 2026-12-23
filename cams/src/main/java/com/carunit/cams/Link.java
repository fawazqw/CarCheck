package com.carunit.cams;

import com.carunit.shared.Events;
import android.app.Service;
import android.content.Intent;
import android.os.Binder;
import android.os.IBinder;

/**
 * The launcher stays bound to this while it runs: the unit then keeps the app alive (and Android
 * brings it back if it is closed), and the location service is started with it.
 */
public class Link extends Service {
    private final IBinder binder = new Binder();

    @Override
    public boolean onUnbind(Intent intent) {
        Events.add(this, "الواجهة فكّت الارتباط");
        return super.onUnbind(intent);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        Tracker.start(this, true);
    }

    @Override
    public IBinder onBind(Intent intent) {
        Events.add(this, "الواجهة ارتبطت بالتطبيق");
        Tracker.start(this, true);
        return binder;
    }
}
