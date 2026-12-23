package com.carunit.home;

import com.carunit.shared.Events;
import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * The weather where the car is, from Open-Meteo (free, no account): the temperature and the
 * sky now, plus dust from its air quality service. Kept for a few hours so it survives a drive
 * without internet.
 */
final class Weather {
    static final int SUN = 0;
    static final int MOON = 1;
    static final int PARTLY = 2;
    static final int PARTLY_NIGHT = 3;
    static final int CLOUDY = 4;
    static final int DUST = 5;
    static final int FOG = 6;
    static final int RAIN = 7;
    static final int THUNDER = 8;
    static final int SNOW = 9;

    /** Ask again after this long, or sooner once the car is 10 km away. */
    static final long FRESH = 30 * 60_000L;
    /** Stop showing a reading this old. */
    private static final long SHOW_FOR = 6 * 3600_000L;
    /** Dust in µg/m³ from which the sky is called dusty. */
    private static final double DUSTY = 200;
    private static final double VERY_DUSTY = 800;

    private static volatile boolean busy;

    static final class Now {
        int kind;
        int temp;
        String text;
        long time;
    }

    private Weather() {}

    /** The last reading, or null when there is none recent enough to show. */
    static Now current(Context c) {
        SharedPreferences p = Store.sp(c);
        long t = p.getLong("wTime", 0L);
        long age = Clock.now() - t;
        // A clock behind (right after the unit starts) makes the reading look new: still show it.
        if (t <= 0 || age > SHOW_FOR || age < -SHOW_FOR) return null;
        Now n = new Now();
        n.kind = p.getInt("wKind", SUN);
        n.temp = p.getInt("wTemp", 0);
        n.text = p.getString("wText", "");
        n.time = t;
        return n;
    }

    /** Fetches a new reading in the background when the last one is old or from elsewhere. */
    static void refresh(Context c, final Runnable done) {
        if (busy || !Store.weatherOn(c)) return;
        // No network at all: nothing to ask, and nothing to write about each minute.
        if (HomeActivity.net(c).equals("ما فيه")) return;
        final double[] ll = location(c);
        if (ll == null) {
            Events.add(c, "الطقس: ما فيه موقع بعد");
            return;
        }
        final Context app = c.getApplicationContext();
        final SharedPreferences p = Store.sp(c);
        long age = Clock.now() - p.getLong("wTime", 0L);
        double moved = km(ll[0], ll[1], p.getFloat("wLat", 0f), p.getFloat("wLng", 0f));
        if (age >= 0 && age < FRESH && moved < 10) return;
        Events.add(c, "الطقس: أطلب قراءة (النت " + HomeActivity.net(c) + ")");
        busy = true;
        final Handler main = new Handler(Looper.getMainLooper());
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    fetch(p, ll[0], ll[1]);
                    Events.add(app, "الطقس: وصلت قراءة جديدة");
                    if (done != null) main.post(done);
                } catch (Throwable t) {
                    // no internet now: the next refresh tries again
                    Events.add(app, "الطقس: ما وصل (" + t.getClass().getSimpleName() + (t.getMessage() == null ? "" : " " + t.getMessage()) + ")");
                } finally {
                    busy = false;
                }
            }
        }, "weather").start();
    }

    private static void fetch(SharedPreferences p, double lat, double lng) throws Exception {
        String q = String.format(Locale.US, "latitude=%.3f&longitude=%.3f", lat, lng);
        JSONObject cur = new JSONObject(get("https://api.open-meteo.com/v1/forecast?" + q
                + "&current=temperature_2m,weather_code,is_day&timezone=auto")).getJSONObject("current");
        double temp = cur.getDouble("temperature_2m");
        int code = cur.getInt("weather_code");
        boolean day = cur.optInt("is_day", 1) == 1;
        double dust = -1;
        try {
            dust = new JSONObject(get("https://air-quality-api.open-meteo.com/v1/air-quality?" + q + "&current=dust"))
                    .getJSONObject("current").optDouble("dust", -1);
        } catch (Throwable ignored) {
            // the sky alone is fine
        }
        int kind;
        String text;
        if (code <= 3 && dust >= DUSTY) {
            kind = DUST;
            text = dust >= VERY_DUSTY ? "غبار كثيف" : "غبار";
        } else if (code <= 1) {
            kind = day ? SUN : MOON;
            text = day ? "مشمس" : "صافي";
        } else if (code == 2) {
            kind = day ? PARTLY : PARTLY_NIGHT;
            text = "غائم جزئياً";
        } else if (code == 3) {
            kind = CLOUDY;
            text = "غائم";
        } else if (code == 45 || code == 48) {
            kind = FOG;
            text = "ضباب";
        } else if (code >= 51 && code <= 57) {
            kind = RAIN;
            text = "رذاذ";
        } else if ((code >= 61 && code <= 67) || (code >= 80 && code <= 82)) {
            kind = RAIN;
            text = code == 65 || code == 82 ? "مطر غزير" : "مطر";
        } else if ((code >= 71 && code <= 77) || code == 85 || code == 86) {
            kind = SNOW;
            text = "ثلج";
        } else if (code >= 95) {
            kind = THUNDER;
            text = code >= 96 ? "رعد وبَرَد" : "رعد";
        } else {
            kind = CLOUDY;
            text = "غائم";
        }
        p.edit()
                .putLong("wTime", Clock.now())
                .putInt("wKind", kind)
                .putInt("wTemp", (int) Math.round(temp))
                .putString("wText", text)
                .putFloat("wLat", (float) lat)
                .putFloat("wLng", (float) lng)
                .apply();
    }

    private static String get(String url) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(8000);
        h.setReadTimeout(8000);
        h.setRequestProperty("User-Agent", "CarHome");
        try {
            int status = h.getResponseCode();
            if (status != 200) throw new IOException("HTTP " + status);
            InputStream in = h.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) > 0) out.write(b, 0, n);
            in.close();
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            h.disconnect();
        }
    }

    /** Where the car is: the newest fix the system has (the cameras app keeps GPS on), else the saved place. */
    static double[] location(Context c) {
        boolean fine = c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        boolean coarse = c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        if (fine || coarse) {
            try {
                LocationManager lm = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
                Location best = null;
                String[] providers = {LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER};
                for (String pr : providers) {
                    try {
                        Location l = lm.getLastKnownLocation(pr);
                        if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
                    } catch (Throwable ignored) {
                        // provider missing or not allowed
                    }
                }
                if (best != null) {
                    Store.setLocation(c, best.getLatitude(), best.getLongitude());
                    return new double[]{best.getLatitude(), best.getLongitude()};
                }
            } catch (Throwable ignored) {
                // fall back to the saved place
            }
        }
        if (Store.hasLocation(c)) return new double[]{Store.lat(c), Store.lng(c)};
        return null;
    }

    private static double km(double lat1, double lng1, double lat2, double lng2) {
        double r = 6371.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1) * Math.cos(Math.toRadians((lat1 + lat2) / 2));
        return r * Math.sqrt(dLat * dLat + dLng * dLng);
    }
}
