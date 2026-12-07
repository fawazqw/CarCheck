package com.carunit.home;

import java.util.Calendar;
import java.util.TimeZone;

/** Sunrise and sunset in local minutes after midnight (NOAA "Almanac for Computers" method). */
final class Sun {
    private static final double ZENITH = 90.833;

    private Sun() {}

    /** @return {sunrise, sunset} in local minutes, or null in polar day/night. */
    static double[] times(Calendar day, double lat, double lng) {
        double rise = calc(day, lat, lng, true);
        double set = calc(day, lat, lng, false);
        if (Double.isNaN(rise) || Double.isNaN(set)) return null;
        return new double[] {rise, set};
    }

    /** True between sunset and the next sunrise. Falls back to 18:00-06:00 when the sun math fails. */
    static boolean isNight(Calendar now, double lat, double lng) {
        double minutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        double[] t = times(now, lat, lng);
        if (t == null) return minutes >= 18 * 60 || minutes < 6 * 60;
        return minutes >= t[1] || minutes < t[0];
    }

    private static double calc(Calendar day, double lat, double lng, boolean rising) {
        int n = day.get(Calendar.DAY_OF_YEAR);
        double lngHour = lng / 15.0;
        double t = n + ((rising ? 6.0 : 18.0) - lngHour) / 24.0;
        double m = 0.9856 * t - 3.289;
        double l = m + 1.916 * sin(m) + 0.020 * sin(2 * m) + 282.634;
        l = norm360(l);
        double ra = Math.toDegrees(Math.atan(0.91764 * tan(l)));
        ra = norm360(ra);
        double lq = Math.floor(l / 90.0) * 90.0;
        double raq = Math.floor(ra / 90.0) * 90.0;
        ra = (ra + (lq - raq)) / 15.0;
        double sinDec = 0.39782 * sin(l);
        double cosDec = Math.cos(Math.asin(sinDec));
        double cosH = (cos(ZENITH) - sinDec * sin(lat)) / (cosDec * cos(lat));
        if (cosH > 1 || cosH < -1) return Double.NaN;
        double h = rising ? 360.0 - Math.toDegrees(Math.acos(cosH)) : Math.toDegrees(Math.acos(cosH));
        h = h / 15.0;
        double localMean = h + ra - 0.06571 * t - 6.622;
        double ut = localMean - lngHour;
        ut = ((ut % 24.0) + 24.0) % 24.0;
        TimeZone tz = day.getTimeZone();
        double offset = tz.getOffset(day.getTimeInMillis()) / 3600000.0;
        double local = ut + offset;
        local = ((local % 24.0) + 24.0) % 24.0;
        return local * 60.0;
    }

    private static double sin(double deg) {
        return Math.sin(Math.toRadians(deg));
    }

    private static double cos(double deg) {
        return Math.cos(Math.toRadians(deg));
    }

    private static double tan(double deg) {
        return Math.tan(Math.toRadians(deg));
    }

    private static double norm360(double v) {
        return ((v % 360.0) + 360.0) % 360.0;
    }
}
