package com.carunit.cams;

import android.content.Context;

/** The cameras app's live state for the report: GPS, the core, the windows, the launcher link. */
final class Diag {
    private Diag() {}

    static void state(Context c, StringBuilder b) {
        Report.line(b, "location service", (Tracker.running ? "running" : "stopped")
                + " · last GPS callback " + Report.ago(Tracker.lastCallback)
                + " · receiver speed " + (Tracker.lastSpeed < 0 ? "—" : Math.round(Tracker.lastSpeed) + " km/h")
                + " · last movement " + Report.ago(Tracker.lastMove));
        Report.line(b, "GPS restarts", Tracker.restarts + (Tracker.restarts > 0
                ? " · last " + Report.ago(Tracker.lastRestart) + " (" + Tracker.lastWhy + ")" : ""));
        Report.line(b, "processing", "last step " + Core.lastStepMs + " ms · reading age "
                + (Core.lastFixAgeMs < 0 ? "—" : Core.lastFixAgeMs + " ms") + " · skipped readings " + Core.dropped);
        Core core = Core.peek();
        if (core == null) {
            Report.line(b, "core", "not started in this process");
        } else {
            Engine.Live l = core.live();
            Report.line(b, "now", "fix " + l.hasFix + " · " + Math.round(l.kmh) + " km/h · heading " + Math.round(l.heading)
                    + " · moving " + l.moving + " · road " + (l.road == null || l.road.isEmpty() ? "—" : l.road)
                    + " (" + l.roadKey + ") · limit " + l.limit + " · over " + l.over + " · over detection " + l.overDetect);
            if (l.alert != null && l.alert.site != null) {
                Report.line(b, "alert", Site.typeName(l.alert.site.type) + " " + l.alert.site.id + " at " + l.alert.dist
                        + " m · road " + l.alert.road + " · detect " + l.alert.detect + " · level " + l.alert.level
                        + (l.alert.maybe ? " · potential" : "") + (l.alert.stale ? " · stale" : "") + (l.alert.muted ? " · muted" : ""));
            }
            if (l.next != null) Report.line(b, "next", Site.typeName(l.next.type) + " " + l.next.id + " at " + l.nextDist + " m");
            Report.line(b, "sites", core.store.count() + " · limit points " + core.store.limitCount()
                    + " · confirmed speed " + core.store.confirmedSpeedCount() + " · waiting for a road " + core.store.needingRoad().size());
            Report.line(b, "roads map", core.roadsReady() ? (core.roads() != null ? "open" : "failed") : "preparing");
        }
        OverlayHost h = OverlayHost.instance;
        Report.line(b, "windows", h == null ? "not running" : h.state());
        Report.line(b, "launcher (this minute)", "home-shown words heard " + HomeShown.heard + " · sent to it " + Shared.sent
                + " (with a fresh position " + Shared.sentFresh + ") · its last word: home shown " + Prefs.homeShown(c));
        Report.line(b, "our screen in front", String.valueOf(App.inFront()));
    }
}
