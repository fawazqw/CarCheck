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

    /** Asking "was there a camera?" after a potential site. */
    static final int ASK_NEVER = 0;
    static final int ASK_ONCE = 1;
    static final int ASK_ALWAYS = 2;

    /** What shows while the launcher's home screen is in front. */
    static final int HOME_BOTH = 0;
    static final int HOME_CARD = 1;
    static final int HOME_BUBBLE = 2;

    /** The first-alert sound of a camera type. */
    static final int SOUND_DEFAULT = 0;
    static final int SOUND_TONE = 1;
    static final int SOUND_FILE = 2;
    static final int SOUND_NONE = 3;

    private static final int[] DEFAULT_DIST = {1000, 300, 300, 1000};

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

    /** Days before asking again whether a confirmed mobile camera is still there; 0 never. */
    static int recheckDays(Context c) { return sp(c).getInt("recheck2", 7); }
    static void setRecheckDays(Context c, int v) { put(c, "recheck2", v); }

    static int askMode(Context c) { return sp(c).getInt("askMode", ASK_NEVER); }
    static void setAskMode(Context c, int v) { put(c, "askMode", v); }

    /** Metres a passed speed point keeps its limit, and how near the next one must be to take over. */
    static int limitHold(Context c) { return sp(c).getInt("limitHold", 2000); }
    static void setLimitHold(Context c, int v) { put(c, "limitHold", v); }

    static int limitSwitch(Context c) { return sp(c).getInt("limitSwitch", 3000); }

    /** Alert distance by the road's speed (bands up to 60, 80, 100, 120, over 120) instead of by type. */
    static final int[] DEFAULT_SPEED_DIST = {250, 300, 700, 1200, 2000};
    static boolean distBySpeed(Context c) { return sp(c).getBoolean("distBySpeed", true); }
    static void setDistBySpeed(Context c, boolean v) { sp(c).edit().putBoolean("distBySpeed", v).apply(); }
    static int speedDist(Context c, int band) { return sp(c).getInt("speedDist" + band, DEFAULT_SPEED_DIST[band]); }
    static void setSpeedDist(Context c, int band, int v) { put(c, "speedDist" + band, v); }

    /** Alert only for cameras on the road the car is on. */
    static boolean roadFocus(Context c) { return sp(c).getBoolean("roadFocus", true); }
    static void setRoadFocus(Context c, boolean v) { sp(c).edit().putBoolean("roadFocus", v).apply(); }
    static void setLimitSwitch(Context c, int v) { put(c, "limitSwitch", v); }

    /** When a potential site may be asked about again (per site), and when the last question was. */
    static long noAskUntil(Context c, String id) {
        return c.getSharedPreferences("asked", Context.MODE_PRIVATE).getLong(id, 0L);
    }

    static void setNoAskUntil(Context c, String id, long t) {
        c.getSharedPreferences("asked", Context.MODE_PRIVATE).edit().putLong(id, t).apply();
    }

    static long lastAsk(Context c) { return sp(c).getLong("lastAsk", 0L); }
    static void setLastAsk(Context c, long t) { sp(c).edit().putLong("lastAsk", t).apply(); }

    /** A site added by hand watches: the way I drive, the other way, or both. */
    static final int DIR_MINE = 0;
    static final int DIR_OPPOSITE = 1;
    static final int DIR_BOTH = 2;

    static int soundKind(Context c, int type) { return sp(c).getInt("snd" + type, SOUND_DEFAULT); }
    static String soundUri(Context c, int type) { return sp(c).getString("sndUri" + type, null); }
    static String soundName(Context c, int type) { return sp(c).getString("sndName" + type, ""); }

    static void setSound(Context c, int type, int kind, String uri, String name) {
        sp(c).edit().putInt("snd" + type, kind).putString("sndUri" + type, uri).putString("sndName" + type, name).apply();
    }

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

    static boolean overBeep(Context c) { return sp(c).getBoolean("overBeep2", false); }
    static void setOverBeep(Context c, boolean v) { put(c, "overBeep2", v); }

    static boolean sounds(Context c) { return sp(c).getBoolean("sounds", true); }
    static void setSounds(Context c, boolean v) { put(c, "sounds", v); }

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

    /** On the launcher's home screen: its camera card and the bubble, the card only, or the bubble only. */
    static int homeMode(Context c) {
        return sp(c).getInt("homeMode", HOME_BOTH);
    }

    static void setHomeMode(Context c, int v) {
        sp(c).edit().putInt("homeMode", v).apply();
    }

    /** Say it (a sound and a small window) when there is no position, so no alerts. */
    static boolean silenceNote(Context c) { return sp(c).getBoolean("silenceNote", true); }
    static void setSilenceNote(Context c, boolean v) { put(c, "silenceNote", v); }

    /** Keep the car's last minute and a half when an alert looked wrong (it goes in the report). */
    static boolean saveTracks(Context c) { return sp(c).getBoolean("saveTracks", true); }
    static void setSaveTracks(Context c, boolean v) { put(c, "saveTracks", v); }

    /** The last time the launcher said its home screen came to the front or left it. */
    static boolean homeShown(Context c) {
        return sp(c).getBoolean("homeShown", false);
    }

    static void setHomeShown(Context c, boolean v) {
        sp(c).edit().putBoolean("homeShown", v).apply();
    }
}
