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
        String unit;
        try {
            Class.forName("android.tw.john.TWUtil");
            unit = "yes";
        } catch (Throwable t) {
            unit = "no";
        }
        Report.line(b, "the maker's class for reverse", unit);
        StringBuilder own = new StringBuilder();
        try {
            int n = 0;
            for (android.content.pm.PackageInfo p : c.getPackageManager().getInstalledPackages(android.content.pm.PackageManager.GET_ACTIVITIES)) {
                if (p.packageName.startsWith("com.carunit") || p.activities == null) continue;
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
    }
}
