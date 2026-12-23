package com.carunit.cams;

import com.carunit.shared.Events;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** The launcher says when its home screen comes to the front or leaves it. */
public class HomeShown extends BroadcastReceiver {
    static volatile int heard;
    /** The launcher's "something happened now" button. */
    static final String MARK = "com.carunit.home.MARK";

    @Override
    public void onReceive(Context c, Intent i) {
        if (MARK.equals(i.getAction())) {
            Core.get(c).mark();
            return;
        }
        heard++;
        boolean shown = i.getBooleanExtra("shown", false);
        boolean was = Prefs.homeShown(c);
        if (shown != was) Events.add(c, shown ? "الواجهة: الشاشة الرئيسية ظاهرة" : "الواجهة: الشاشة الرئيسية راحت");
        Prefs.setHomeShown(c, shown);
        if (shown == was && OverlayHost.instance != null && Tracker.running) return;
        OverlayHost.homeChanged(shown);
        if (shown) {
            Shared.toHome(c, Core.get(c).live());
            if (Tracker.running) Tracker.nudge();
            else Tracker.start(c, true);
        }
    }
}
