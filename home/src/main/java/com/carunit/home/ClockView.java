package com.carunit.home;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.icu.text.SimpleDateFormat;
import android.icu.util.ULocale;
import android.view.View;

import java.util.Calendar;
import java.util.Date;
import java.util.TimeZone;

/**
 * A clock face on the screen (see Faces). The dial is drawn into a picture when the minute, the
 * size or the style changes; each second only the hands are drawn over it.
 */
final class ClockView extends View {
    static final int CLASSIC = Faces.CLASSIC;
    static final int DIGITAL = Faces.DIGITAL;
    static final int COUNT = Faces.COUNT;
    static final String[] NAMES = Faces.NAMES;
    static final String[] NOTES = Faces.NOTES;

    private static final double NEW_MOON = 947_182_440_000.0;
    private static final double MONTH = 29.530588853 * 86_400_000.0;

    private final Faces faces = new Faces();
    private final Faces.Now now = new Faces.Now();
    private final Paint copy = new Paint(Paint.FILTER_BITMAP_FLAG);

    private int style = CLASSIC;
    private boolean seconds = true;
    private boolean blank;
    private String zone = TimeZone.getDefault().getID();
    private Calendar cal = Calendar.getInstance();
    private String formatZone;
    private SimpleDateFormat fPeriod;
    private SimpleDateFormat fWeekday;

    private Bitmap dial;
    /** What the kept dial shows: style, minute, darkness. */
    private long dialKey = -1;
    private long minute = -1;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            invalidate();
            schedule();
        }
    };

    ClockView(Context c) {
        super(c);
    }

    void setStyle(int s) {
        if (s < 0 || s >= COUNT) s = CLASSIC;
        if (s == style) return;
        style = s;
        setContentDescription("الساعة: " + NAMES[s]);
        invalidate();
        schedule();
    }

    void setSeconds(boolean on) {
        if (on == seconds) return;
        seconds = on;
        invalidate();
        schedule();
    }

    void setZone(String z) {
        if (z == null || z.equals(zone)) return;
        zone = z;
        minute = -1;
        invalidate();
    }

    /** Draws the face without hands while the unit has not set its clock yet. */
    void setBlank(boolean b) {
        if (b == blank) return;
        blank = b;
        invalidate();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        schedule();
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(tick);
        dial = null;
        dialKey = -1;
        super.onDetachedFromWindow();
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE) {
            invalidate();
            schedule();
        } else {
            removeCallbacks(tick);
        }
    }

    private void schedule() {
        removeCallbacks(tick);
        if (!isAttachedToWindow()) return;
        long t = Clock.now();
        boolean everySecond = seconds && Faces.everySecond(style);
        // The light faces follow the dimming, which can change at any time.
        if (!everySecond && Faces.light(style)) {
            postDelayed(tick, 5000);
            return;
        }
        postDelayed(tick, (everySecond ? 1000 - t % 1000 : 60_000 - t % 60_000) + 5);
    }

    @Override
    protected void onDraw(Canvas c) {
        int size = Math.min(getWidth(), getHeight());
        if (size <= 0) return;
        long ms = Clock.now();
        read(ms);
        int dark = Faces.light(style) ? Math.round(now.night * 20) : 0;
        long key = ((ms / 60_000L) * 64 + style) * 32 + dark + (blank ? 1L << 60 : 0);
        if (dial == null || dial.getWidth() != size || key != dialKey) {
            try {
                if (dial == null || dial.getWidth() != size) dial = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
                else dial.eraseColor(0);
                Canvas d = new Canvas(dial);
                d.scale(size / 300f, size / 300f);
                faces.still(d, style, now);
                dialKey = key;
            } catch (OutOfMemoryError e) {
                dial = null;
            }
        }
        c.save();
        c.translate((getWidth() - size) / 2f, (getHeight() - size) / 2f);
        if (dial != null) c.drawBitmap(dial, 0, 0, copy);
        c.scale(size / 300f, size / 300f);
        if (dial == null) faces.still(c, style, now);
        faces.moving(c, style, now);
        c.restore();
    }

    private void read(long ms) {
        now.s = (int) (ms / 1000 % 60);
        now.known = !blank;
        now.seconds = seconds;
        now.night = Math.min(1f, DimStateProvider.current() * 1.6f);
        if (ms / 60_000L == minute) return;
        minute = ms / 60_000L;
        if (!zone.equals(formatZone)) {
            ULocale g = new ULocale("ar_SA@calendar=gregorian;numbers=latn");
            android.icu.util.TimeZone tz = android.icu.util.TimeZone.getTimeZone(zone);
            fPeriod = new SimpleDateFormat("a", g);
            fWeekday = new SimpleDateFormat("EEEE", g);
            fPeriod.setTimeZone(tz);
            fWeekday.setTimeZone(tz);
            cal = Calendar.getInstance(TimeZone.getTimeZone(zone));
            formatZone = zone;
        }
        cal.setTimeInMillis(ms);
        now.h = cal.get(Calendar.HOUR);
        now.h24 = cal.get(Calendar.HOUR_OF_DAY);
        now.m = cal.get(Calendar.MINUTE);
        now.day = cal.get(Calendar.DAY_OF_MONTH);
        int h12 = now.h == 0 ? 12 : now.h;
        now.hh = two(h12);
        now.mm = two(now.m);
        now.time = h12 + ":" + now.mm;
        Date d = new Date(ms);
        now.period = fPeriod.format(d);
        now.weekday = fWeekday.format(d);
        double age = (ms - NEW_MOON) % MONTH;
        now.moonAge = (float) ((age < 0 ? age + MONTH : age) / 86_400_000.0);
    }

    private static String two(int v) {
        return v < 10 ? "0" + v : String.valueOf(v);
    }
}
