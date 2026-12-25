package com.carunit.home;

import android.content.Context;
import android.content.SharedPreferences;

/** Saved settings plus the brightness curve shared by the service and the screens. */
final class Store {
    private static final String FILE = "home";

    /** Strongest dimming layer (0..1). The panel stays readable above it. */
    static final float MAX_DIM = 0.95f;

    private Store() {}

    static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    /** The clock face (ClockView.CLASSIC … DIGITAL), its seconds hand, and the weather line. */
    static int clockStyle(Context c) { return sp(c).getInt("clockStyle", ClockView.CLASSIC); }
    static void setClockStyle(Context c, int v) { sp(c).edit().putInt("clockStyle", v).apply(); }
    static boolean clockSeconds(Context c) { return sp(c).getBoolean("clockSeconds", true); }
    static void setClockSeconds(Context c, boolean v) { sp(c).edit().putBoolean("clockSeconds", v).apply(); }
    static boolean weatherOn(Context c) { return sp(c).getBoolean("weatherOn", true); }
    /** Reopen the cameras app when the unit has closed it (a screen that opens and closes at once). */
    static boolean camsKick(Context c) { return sp(c).getBoolean("camsKick", true); }
    static void setCamsKick(Context c, boolean v) { sp(c).edit().putBoolean("camsKick", v).apply(); }
    static void setWeatherOn(Context c, boolean v) { sp(c).edit().putBoolean("weatherOn", v).apply(); }

    /** The zone and a recent time the clock showed (so a restart can tell when they are not set yet). */
    static String lastZone(Context c) { return sp(c).getString("lastZone", null); }
    static void setLastZone(Context c, String v) { sp(c).edit().putString("lastZone", v).apply(); }
    static long lastGoodTime(Context c) { return sp(c).getLong("lastGoodTime", 0L); }
    static void setLastGoodTime(Context c, long v) { sp(c).edit().putLong("lastGoodTime", v).apply(); }

    static int level(Context c) { return sp(c).getInt("level", 100); }
    static void setLevel(Context c, int v) { sp(c).edit().putInt("level", v).apply(); }

    static boolean auto(Context c) { return sp(c).getBoolean("auto", true); }
    static void setAuto(Context c, boolean v) { sp(c).edit().putBoolean("auto", v).putString("period", "").apply(); }

    static int dayLevel(Context c) { return sp(c).getInt("day", 100); }
    static void setDayLevel(Context c, int v) { sp(c).edit().putInt("day", v).apply(); }

    static int nightLevel(Context c) { return sp(c).getInt("night", 30); }
    static void setNightLevel(Context c, int v) { sp(c).edit().putInt("night", v).apply(); }

    static boolean handleOn(Context c) { return sp(c).getBoolean("handle", true); }
    static void setHandleOn(Context c, boolean v) { sp(c).edit().putBoolean("handle", v).apply(); }

    static int handleY(Context c) { return sp(c).getInt("handleY", -1); }
    static void setHandleY(Context c, int v) { sp(c).edit().putInt("handleY", v).apply(); }

    static boolean cameraPause(Context c) { return sp(c).getBoolean("camera", true); }
    static void setCameraPause(Context c, boolean v) { sp(c).edit().putBoolean("camera", v).apply(); }

    /** The rear camera's button on the home screen. */
    static boolean rearButton(Context c) { return sp(c).getBoolean("rearButton", true); }
    static void setRearButton(Context c, boolean v) { sp(c).edit().putBoolean("rearButton", v).apply(); }

    /** The rear camera's screen runs in its own process, so its settings have their own file. */
    private static SharedPreferences rear(Context c) { return c.getSharedPreferences("rearcam", Context.MODE_PRIVATE); }
    /** The camera that last gave a picture. */
    static String rearGood(Context c) { return rear(c).getString("good", ""); }
    /** The one the unit's own reverse screen took from ours. */
    static String rearUnit(Context c) { return rear(c).getString("unit", ""); }
    static void setRearUnit(Context c, String v) { rear(c).edit().putString("unit", v).apply(); }
    static void setRearGood(Context c, String v) { rear(c).edit().putString("good", v).apply(); }
    /** The camera another app (the unit's reverse screen) last opened: tried first. */
    static String unitCamera(Context c) { return sp(c).getString("unitCamera", ""); }
    static void setUnitCamera(Context c, String v) { sp(c).edit().putString("unitCamera", v).apply(); }
    static boolean rearMirror(Context c) { return rear(c).getBoolean("mirror", false); }
    static void setRearMirror(Context c, boolean v) { rear(c).edit().putBoolean("mirror", v).apply(); }
    static boolean rearFill(Context c) { return rear(c).getBoolean("fill", false); }
    static void setRearFill(Context c, boolean v) { rear(c).edit().putBoolean("fill", v).apply(); }
    /** Quarter turns, 0 to 3, -1 until he chooses. */
    static int rearTurn(Context c) { return rear(c).getInt("turn", -1); }
    static void setRearTurn(Context c, int v) { rear(c).edit().putInt("turn", v).apply(); }

    static String period(Context c) { return sp(c).getString("period", ""); }
    static void setPeriod(Context c, String v) { sp(c).edit().putString("period", v).apply(); }

    static boolean setupShown(Context c) { return sp(c).getBoolean("setupShown", false); }
    static void setSetupShown(Context c) { sp(c).edit().putBoolean("setupShown", true).apply(); }

    static boolean hasLocation(Context c) { return sp(c).contains("lat"); }
    static double lat(Context c) { return sp(c).getFloat("lat", 0f); }
    static double lng(Context c) { return sp(c).getFloat("lng", 0f); }
    static long locTime(Context c) { return sp(c).getLong("locTime", 0L); }

    static void setLocation(Context c, double lat, double lng) {
        sp(c).edit().putFloat("lat", (float) lat).putFloat("lng", (float) lng)
                .putLong("locTime", System.currentTimeMillis()).apply();
    }

    static int clamp(int v) {
        return v < 0 ? 0 : (v > 100 ? 100 : v);
    }

    /** System brightness (0..255) for a slider level: full range from 100 down to 30, then held at the minimum. */
    static int sys(int level) {
        if (level <= 30) return 5;
        return Math.round(5 + (level - 30) / 70f * 250f);
    }

    /** Extra dimming layer for a slider level: none above 50, growing to MAX_DIM at 0. */
    static float dim(int level) {
        if (level >= 50) return 0f;
        float x = (50 - level) / 50f;
        return (float) Math.pow(x, 1.15) * MAX_DIM;
    }
}
