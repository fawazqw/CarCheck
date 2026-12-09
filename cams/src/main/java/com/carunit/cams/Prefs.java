package com.carunit.cams;

import android.content.Context;
import android.content.SharedPreferences;

/** The app's settings. */
final class Prefs {
    static final int MAYBE_NORMAL = 0;
    static final int MAYBE_QUIET = 1;
    static final int MAYBE_OFF = 2;

    static final int SHAPE_RING = 0;
    static final int SHAPE_BAR = 1;
    static final int SHAPE_SIGN = 2;

    static final int SCOPE_ALL = 0;
    static final int SCOPE_HOME = 1;
    /** How an approaching camera shows over other apps: the big bubble, or inside the speed sign. */
    static final int ALERT_BUBBLE = 0;
    static final int ALERT_SIGN = 1;

    private static final int[] DEFAULT_DIST = {1000, 300, 300};

    private Prefs() {}

    static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("cams", Context.MODE_PRIVATE);
    }

    private static void put(Context c, String k, int v) {
        sp(c).edit().putInt(k, v).apply();
    }

    private static void put(Context c, String k, boolean v) {
        sp(c).edit().putBoolean(k, v).apply();
    }

    static boolean typeOn(Context c, int type) { return sp(c).getBoolean("on" + type, true); }
    static void setTypeOn(Context c, int type, boolean v) { put(c, "on" + type, v); }

    static int dist(Context c, int type) { return sp(c).getInt("dist" + type, DEFAULT_DIST[type]); }
    static void setDist(Context c, int type, int v) { put(c, "dist" + type, v); }

    static int maybeMode(Context c) { return sp(c).getInt("maybe", MAYBE_QUIET); }
    static void setMaybeMode(Context c, int v) { put(c, "maybe", v); }

    static int recheckDays(Context c) { return sp(c).getInt("recheck", 7); }
    static void setRecheckDays(Context c, int v) { put(c, "recheck", v); }

    static boolean askMaybe(Context c) { return sp(c).getBoolean("askMaybe", true); }
    static void setAskMaybe(Context c, boolean v) { put(c, "askMaybe", v); }

    static int shape(Context c) { return sp(c).getInt("shape", SHAPE_RING); }
    static void setShape(Context c, int v) { put(c, "shape", v); }

    static int size(Context c) { return sp(c).getInt("size", 1); }
    static void setSize(Context c, int v) { put(c, "size", v); }

    static float scale(Context c) {
        int s = size(c);
        return s == 0 ? 0.8f : s == 2 ? 1.25f : 1f;
    }

    static boolean signOn(Context c) { return sp(c).getBoolean("sign", true); }
    static void setSignOn(Context c, boolean v) { put(c, "sign", v); }

    static int signScope(Context c) { return sp(c).getInt("scope", SCOPE_ALL); }
    static void setSignScope(Context c, int v) { put(c, "scope", v); }

    static boolean overBeep(Context c) { return sp(c).getBoolean("overBeep", true); }
    static void setOverBeep(Context c, boolean v) { put(c, "overBeep", v); }

    static boolean sounds(Context c) { return sp(c).getBoolean("sounds", true); }
    static void setSounds(Context c, boolean v) { put(c, "sounds", v); }

    static int detectPct(Context c) { return sp(c).getInt("pct", 10); }
    static void setDetectPct(Context c, int v) { put(c, "pct", v); }

    static int anchorX(Context c) { return sp(c).getInt("ax", -1); }
    static int anchorY(Context c) { return sp(c).getInt("ay", -1); }
    static void setAnchor(Context c, int x, int y) { sp(c).edit().putInt("ax", x).putInt("ay", y).apply(); }

    static boolean setupShown(Context c) { return sp(c).getBoolean("setupShown", false); }
    static void setSetupShown(Context c) { put(c, "setupShown", true); }

    static boolean hasLast(Context c) { return sp(c).contains("lat"); }
    static double lastLat(Context c) { return sp(c).getFloat("lat", 27.52f); }
    static double lastLng(Context c) { return sp(c).getFloat("lng", 41.69f); }
    static void setLast(Context c, double lat, double lng) {
        sp(c).edit().putFloat("lat", (float) lat).putFloat("lng", (float) lng).apply();
    }

    static String roadsStamp(Context c) { return sp(c).getString("roads", ""); }
    static void setRoadsStamp(Context c, String v) { sp(c).edit().putString("roads", v).apply(); }

    static int alertStyle(Context c) {
        return sp(c).getInt("alertStyle", ALERT_BUBBLE);
    }

    static void setAlertStyle(Context c, int v) {
        sp(c).edit().putInt("alertStyle", v).apply();
    }

    /** The last time a window could not be shown over other apps, and why (for the setup screen). */
    static void setOverlayError(Context c, String why) {
        sp(c).edit().putString("overlayError", why).putLong("overlayErrorAt", System.currentTimeMillis()).apply();
    }

    static String overlayError(Context c) {
        long at = sp(c).getLong("overlayErrorAt", 0L);
        if (System.currentTimeMillis() - at > 24 * 3600_000L) return null;
        return sp(c).getString("overlayError", null);
    }

    /** What happened with the bubble for the last camera approached, for the settings screen. */
    static void setLastAlert(Context c, String note) {
        sp(c).edit().putString("lastAlert", note).apply();
    }

    static String lastAlert(Context c) {
        return sp(c).getString("lastAlert", null);
    }

    /** Show the bubble on the launcher's home screen too (its camera card counts down as well). */
    static boolean bubbleOnHome(Context c) {
        return sp(c).getBoolean("bubbleOnHome", true);
    }

    static void setBubbleOnHome(Context c, boolean v) {
        sp(c).edit().putBoolean("bubbleOnHome", v).apply();
    }
}
