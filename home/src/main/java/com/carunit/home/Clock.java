package com.carunit.home;

import android.content.Context;
import android.os.SystemClock;

import java.util.TimeZone;

/**
 * Covers the first moments after the unit starts, before it has set its time zone or its
 * time: the clock keeps the zone it was showing before the restart, and shows dashes rather
 * than a time that went back in time, until the unit settles.
 */
final class Clock {
    /** How long after a restart the unit may still be setting its zone and time. */
    private static final long SETTLING = 3 * 60_000L;
    /** Show dashes at most this long, in case the clock was really set back while off. */
    private static final long GIVE_UP = 90_000L;

    private static long unsureSince = -1;

    private Clock() {}

    private static boolean settling() {
        return SystemClock.elapsedRealtime() < SETTLING;
    }

    /** The zone to show the time in. */
    static String zone(Context c) {
        String sys = TimeZone.getDefault().getID();
        String last = Store.lastZone(c);
        if (last == null) {
            Store.setLastZone(c, sys);
            return sys;
        }
        if (sys.equals(last)) return sys;
        if (settling() && !sameOffsetNow(sys, last)) return last;
        if (!settling()) Store.setLastZone(c, sys);
        return sys;
    }

    private static boolean sameOffsetNow(String a, String b) {
        long now = System.currentTimeMillis();
        return TimeZone.getTimeZone(a).getOffset(now) == TimeZone.getTimeZone(b).getOffset(now);
    }

    /**
     * True when the time is earlier than one already shown before the restart, so the unit has
     * not set its clock yet. {@code timeSet} is whether the system changed the time since this
     * screen started; then the time is trusted.
     */
    static boolean unsure(Context c, long now, boolean timeSet) {
        long good = Store.lastGoodTime(c);
        if (timeSet || !settling() || good <= 0 || now >= good - 10 * 60_000L) {
            unsureSince = -1;
            return false;
        }
        long t = SystemClock.elapsedRealtime();
        if (unsureSince < 0) unsureSince = t;
        return t - unsureSince < GIVE_UP;
    }

    /** Notes a time that was shown, at most once a minute. */
    static void shown(Context c, long now) {
        long good = Store.lastGoodTime(c);
        if (now < good || now - good >= 60_000L) Store.setLastGoodTime(c, now);
    }
}
