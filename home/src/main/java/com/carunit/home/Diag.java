package com.carunit.home;

import com.carunit.shared.Report;
import android.content.Context;
import android.content.SharedPreferences;

/** The launcher's live state for the report: the home screen, the cameras link, dimming, weather. */
final class Diag {
    private Diag() {}

    /** What the unit gives for the rear camera button: its cameras, and its own camera screens. */
    private static void cameras(Context c, StringBuilder b) {
        Report.line(b, "camera permission", c.checkSelfPermission(android.Manifest.permission.CAMERA)
                == android.content.pm.PackageManager.PERMISSION_GRANTED);
        try {
            android.hardware.camera2.CameraManager m = (android.hardware.camera2.CameraManager) c.getSystemService(Context.CAMERA_SERVICE);
            String[] ids = m.getCameraIdList();
            if (ids.length == 0) Report.line(b, "cameras", "none");
            for (String id : ids) {
                android.hardware.camera2.CameraCharacteristics ch = m.getCameraCharacteristics(id);
                android.hardware.camera2.params.StreamConfigurationMap map =
                        ch.get(android.hardware.camera2.CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
                Report.line(b, "camera " + id, "facing " + ch.get(android.hardware.camera2.CameraCharacteristics.LENS_FACING)
                        + " (0 front, 1 back, 2 external) · turned " + ch.get(android.hardware.camera2.CameraCharacteristics.SENSOR_ORIENTATION)
                        + " · level " + ch.get(android.hardware.camera2.CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)
                        + " · sizes " + (map == null ? "?" : java.util.Arrays.toString(map.getOutputSizes(android.graphics.SurfaceTexture.class))));
            }
        } catch (Throwable t) {
            Report.line(b, "cameras", "failed: " + t);
        }
        StringBuilder own = new StringBuilder();
        try {
            int n = 0;
            for (android.content.pm.PackageInfo p : c.getPackageManager().getInstalledPackages(android.content.pm.PackageManager.GET_ACTIVITIES)) {
                // The chip maker's own test screens and Google's say nothing about this unit.
                if (p.packageName.startsWith("com.carunit") || p.packageName.startsWith("com.sprd") || p.packageName.startsWith("com.google")
                        || p.activities == null) continue;
                for (android.content.pm.ActivityInfo a : p.activities) {
                    if (!DimHost.cameraName(a.name) && !DimHost.cameraName(p.packageName) || n >= 40) continue;
                    n++;
                    own.append(own.length() == 0 ? "" : ", ").append(p.packageName).append('/').append(a.name)
                            .append(a.exported ? "" : " (closed)");
                }
            }
        } catch (Throwable t) {
            own.append("failed: ").append(t);
        }
        Report.line(b, "the unit's camera screens", own.length() == 0 ? "none found" : own);
    }

    /** Which firmware the unit has: without it nobody can say which update fits. Never a serial or a phone number. */
    private static void firmware(Context c, StringBuilder b) {
        Report.head(b, "the unit's firmware");
        String[] tell = {"fyt", "syu", "mcu", "baseband", "ro.build.display", "ro.build.date]", "ro.build.version.incremental",
                "ro.product.model", "ro.product.name", "camera", "ahd"};
        String[] never = {"serial", "imei", "meid", "iccid", "imsi", "macaddr", ".mac", ".sn]"};
        int n = 0;
        for (String l : Report.run(3000, "getprop").split("\n")) {
            String name = l.substring(0, Math.max(0, l.indexOf(':'))).toLowerCase(java.util.Locale.US);
            if (n >= 90 || !has(name, tell) || has(name, never)) continue;
            n++;
            b.append(l.length() > 200 ? l.substring(0, 200) : l).append('\n');
        }
        if (n == 0) b.append("(nothing readable)\n");
        Report.head(b, "the maker's apps");
        android.content.pm.PackageManager pm = c.getPackageManager();
        n = 0;
        try {
            for (android.content.pm.PackageInfo p : pm.getInstalledPackages(android.content.pm.PackageManager.GET_ACTIVITIES)) {
                if (!p.packageName.startsWith("com.syu.") && !p.packageName.startsWith("com.fyt.") && !p.packageName.startsWith("com.tw.")) continue;
                n++;
                b.append(p.packageName).append(' ').append(p.versionName).append(" (").append(p.versionCode).append(')')
                        .append(p.applicationInfo != null && !p.applicationInfo.enabled ? " · off" : "")
                        .append(pm.getLaunchIntentForPackage(p.packageName) == null ? "" : " · has an icon");
                if (p.activities != null) {
                    int k = 0;
                    for (android.content.pm.ActivityInfo a : p.activities) {
                        if (a.exported && k++ < 8) b.append(k == 1 ? " · opens: " : ", ").append(a.name);
                    }
                }
                b.append('\n');
            }
        } catch (Throwable t) {
            b.append("failed: ").append(t).append('\n');
        }
        if (n == 0) b.append("(none)\n");
        Report.head(b, "what the maker's service says now (0 the unit, 7 the car: number = value)");
        b.append(Unit.values(c));
    }

    private static boolean has(String s, String[] words) {
        for (String w : words) if (s.contains(w)) return true;
        return false;
    }

    static void state(Context c, StringBuilder b) {
        HomeActivity h = HomeActivity.live;
        Report.line(b, "home screen", h == null ? "not created in this process" : h.state());
        Report.line(b, "cameras app", (CamCard.installed(c) ? "installed" : "not installed") + " · bound " + HomeActivity.camsBound);
        DimHost d = DimHost.instance;
        Report.line(b, "dimming", d == null ? "not running" : d.state());
        cameras(c, b);
        Report.line(b, "brightness service", "connected " + DimService.connected);
        SharedPreferences p = Store.sp(c);
        long t = p.getLong("wTime", 0L);
        Report.line(b, "weather", "on " + Store.weatherOn(c) + " · last reading " + (t <= 0 ? "never"
                : Report.dur(System.currentTimeMillis() - t) + " old (" + Report.stamp(t) + ")")
                + " · showing " + (Weather.current(c) != null) + " · internet " + HomeActivity.net(c));
        Report.line(b, "position for sunset/weather", Store.hasLocation(c) ? "saved " + Report.stamp(Store.locTime(c)) : "none");
        firmware(c, b);
    }
}
