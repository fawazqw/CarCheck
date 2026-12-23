package com.carunit.home;

import com.carunit.shared.Report;
import android.content.Context;
import android.content.SharedPreferences;

/** The launcher's live state for the report: the home screen, the cameras link, dimming, weather. */
final class Diag {
    private Diag() {}

    static void state(Context c, StringBuilder b) {
        HomeActivity h = HomeActivity.live;
        Report.line(b, "home screen", h == null ? "not created in this process" : h.state());
        Report.line(b, "cameras app", (CamCard.installed(c) ? "installed" : "not installed") + " · bound " + HomeActivity.camsBound);
        DimHost d = DimHost.instance;
        Report.line(b, "dimming", d == null ? "not running" : d.state());
        Report.line(b, "brightness service", "connected " + DimService.connected);
        SharedPreferences p = Store.sp(c);
        long t = p.getLong("wTime", 0L);
        Report.line(b, "weather", "on " + Store.weatherOn(c) + " · last reading " + (t <= 0 ? "never"
                : Report.dur(System.currentTimeMillis() - t) + " old (" + Report.stamp(t) + ")")
                + " · showing " + (Weather.current(c) != null) + " · internet " + HomeActivity.net(c));
        Report.line(b, "position for sunset/weather", Store.hasLocation(c) ? "saved " + Report.stamp(Store.locTime(c)) : "none");
    }
}
