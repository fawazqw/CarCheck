package com.carunit.home;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.icu.text.SimpleDateFormat;
import android.icu.util.ULocale;
import android.view.View;

import java.util.Calendar;
import java.util.Date;
import java.util.TimeZone;

/**
 * The analog clock in five faces (classic, modern, Arabic numerals, sport, rings), plus a round
 * digital face used only for the preview in the settings. Drawn in a 300-unit square.
 */
final class ClockView extends View {
    static final int CLASSIC = 0;
    static final int MODERN = 1;
    static final int ARABIC = 2;
    static final int SPORT = 3;
    static final int RINGS = 4;
    static final int DIGITAL = 5;
    static final int COUNT = 6;

    static final String[] NAMES = {"كلاسيكي", "مودرن", "أرقام عربية", "رياضي", "حلقات", "رقمي"};
    static final String[] NOTES = {"أرقام رومانية وعقارب مدببة", "خطوط بسيطة وعقارب عريضة", "١ إلى ١٢ حول الساعة",
            "إطار دقائق وعقارب بارزة", "الساعة والدقيقة كحلقتين", "الأرقام الكبيرة مثل الحالي"};

    private static final String[] ARABIC_DIGITS = {"١", "٢", "٣", "٤", "٥", "٦", "٧", "٨", "٩", "١٠", "١١", "١٢"};
    private static final float C = 150f;

    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF oval = new RectF();
    private final Typeface serif = Typeface.create(Typeface.SERIF, Typeface.NORMAL);

    private int style = CLASSIC;
    private boolean seconds = true;
    private boolean blank;
    private String zone = TimeZone.getDefault().getID();
    private String formatZone;
    private SimpleDateFormat fTime;
    private SimpleDateFormat fPeriod;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            invalidate();
            schedule();
        }
    };

    ClockView(Context c) {
        super(c);
        line.setStyle(Paint.Style.STROKE);
        fill.setStyle(Paint.Style.FILL);
        text.setTextAlign(Paint.Align.CENTER);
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
        long now = System.currentTimeMillis();
        boolean everySecond = seconds && style != DIGITAL;
        long delay = everySecond ? 1000 - now % 1000 : 60_000 - now % 60_000;
        postDelayed(tick, delay + 5);
    }

    @Override
    protected void onDraw(Canvas c) {
        float s = Math.min(getWidth(), getHeight()) / 300f;
        if (s <= 0) return;
        c.save();
        c.translate((getWidth() - 300 * s) / 2f, (getHeight() - 300 * s) / 2f);
        c.scale(s, s);
        Calendar cal = Calendar.getInstance(TimeZone.getTimeZone(zone));
        int h = cal.get(Calendar.HOUR);
        int m = cal.get(Calendar.MINUTE);
        int sec = cal.get(Calendar.SECOND);
        float hourDeg = h * 30 + m * 0.5f;
        float minDeg = m * 6 + sec * 0.1f;
        float secDeg = sec * 6;
        boolean hands = !blank;
        boolean showSec = hands && seconds;
        int accent = U.ACCENT;
        switch (style) {
            case MODERN:
                circle(c, 146, 0xFF101010);
                ticks(c, 134, 118, 12, 12, 6, 0xFF7A7A7A, Paint.Cap.ROUND);
                line(c, 150, 14, 150, 40, 7, accent, Paint.Cap.ROUND);
                if (hands) {
                    lineHand(c, hourDeg, 150, 86, 12, 0xFFF2F2F2);
                    lineHand(c, minDeg, 150, 46, 8, 0xFFF2F2F2);
                }
                if (showSec) lineHand(c, secDeg, 170, 36, 2.5f, accent);
                circle(c, 9, 0xFFF2F2F2);
                circle(c, 3.5f, accent);
                break;
            case ARABIC:
                circle(c, 146, 0xFF0B0B0B);
                ring(c, 146, 1.5f, 0xFF242424);
                for (int i = 0; i < 60; i++) {
                    boolean big = i % 5 == 0;
                    dot(c, 134, i * 6, big ? 2.6f : 1.4f, big ? 0xFF9A9A9A : 0xFF4A4A4A);
                }
                for (int hr = 1; hr <= 12; hr++) {
                    boolean main = hr % 3 == 0;
                    double a = Math.toRadians(hr * 30);
                    label(c, ARABIC_DIGITS[hr - 1], C + 106 * (float) Math.sin(a), C - 106 * (float) Math.cos(a),
                            main ? 29 : 25, U.face(main ? U.W_MEDIUM : U.W_BOOK), main ? 0xFFF2F2F2 : 0xFF9A9A9A);
                }
                if (hands) {
                    lineHand(c, hourDeg, 158, 88, 7, 0xFFF2F2F2);
                    lineHand(c, minDeg, 160, 52, 4.5f, 0xFFF2F2F2);
                }
                if (showSec) lineHand(c, secDeg, 172, 34, 2, accent);
                circle(c, 6, accent);
                break;
            case SPORT:
                ring(c, 137, 18, 0xFF181818);
                circle(c, 128, 0xFF0A0A0A);
                polygon(c, 0, accent, 141, 6, 159, 6, 150, 20);
                for (int min = 10; min <= 50; min += 10) {
                    double a = Math.toRadians(min * 6);
                    label(c, String.valueOf(min), C + 137 * (float) Math.sin(a), C - 137 * (float) Math.cos(a), 13,
                            U.face(U.W_BOLD), 0xFFBDBDBD);
                }
                for (int min = 5; min < 60; min += 10) dot(c, 137, min * 6, 1.8f, 0xFF8A8A8A);
                ticks(c, 124, 119, 60, 5, 1.3f, 0xFF454545, Paint.Cap.BUTT);
                ticks(c, 122, 100, 12, 12, 8, 0xFFE6E6E6, Paint.Cap.BUTT);
                line(c, 146, 28, 146, 52, 6, accent, Paint.Cap.BUTT);
                line(c, 154, 28, 154, 52, 6, accent, Paint.Cap.BUTT);
                if (hands) {
                    polygon(c, hourDeg, 0xFFF2F2F2, 150, 84, 158, 140, 150, 162, 142, 140);
                    polygon(c, hourDeg, accent, 150, 84, 154, 112, 146, 112);
                    polygon(c, minDeg, 0xFFF2F2F2, 150, 36, 155.5f, 140, 150, 162, 144.5f, 140);
                    polygon(c, minDeg, accent, 150, 36, 153, 70, 147, 70);
                }
                if (showSec) {
                    lineHand(c, secDeg, 178, 40, 2, accent);
                    c.save();
                    c.rotate(secDeg, C, C);
                    line.setStrokeWidth(2);
                    line.setColor(accent);
                    c.drawCircle(C, 64, 6, line);
                    c.restore();
                }
                circle(c, 7, 0xFFF2F2F2);
                circle(c, 3, accent);
                break;
            case RINGS: {
                ring(c, 130, 16, 0xFF1A1A1A);
                ring(c, 102, 16, 0xFF1A1A1A);
                if (hands) {
                    arc(c, 130, (m + sec / 60f) / 60f, accent);
                    arc(c, 102, (h + m / 60f) / 12f, 0xFFEDEDED);
                }
                if (showSec) {
                    c.save();
                    c.rotate(secDeg, C, C);
                    fill.setColor(accent);
                    c.drawCircle(C, 5, 4, fill);
                    c.restore();
                }
                formats();
                Date now = new Date();
                label(c, hands ? fTime.format(now) : "--:--", C, 144, 56, U.face(U.W_BOOK), 0xFFF2F2F2);
                if (hands) label(c, fPeriod.format(now), C, 190, 22, U.face(U.W_REGULAR), 0xFF8E8E8E);
                break;
            }
            case DIGITAL: {
                circle(c, 148, 0xFF0B0B0B);
                ring(c, 148, 1.5f, 0xFF1E1E1E);
                formats();
                Date now = new Date();
                label(c, hands ? fTime.format(now) : "--:--", C, 140, 90, U.face(U.W_LIGHT), 0xFFF2F2F2);
                if (hands) label(c, fPeriod.format(now), C, 200, 27, U.face(U.W_BOOK), 0xFF8E8E8E);
                break;
            }
            case CLASSIC:
            default:
                circle(c, 146, 0xFF0B0B0B);
                ring(c, 146, 2, 0xFF2C2C2C);
                ring(c, 137, 1, 0xFF1A1A1A);
                ticks(c, 130, 123, 60, 5, 1.6f, 0xFF5C5C5C, Paint.Cap.BUTT);
                ticks(c, 130, 111, 12, 0, 4, 0xFFD9D9D9, Paint.Cap.BUTT);
                label(c, "XII", C, 58, 30, serif, 0xFFEDEDED);
                label(c, "III", 242, C, 30, serif, 0xFFEDEDED);
                label(c, "VI", C, 242, 30, serif, 0xFFEDEDED);
                label(c, "IX", 58, C, 30, serif, 0xFFEDEDED);
                if (hands) {
                    polygon(c, hourDeg, 0xFFF2F2F2, 150, 82, 157.5f, 150, 150, 166, 142.5f, 150);
                    polygon(c, minDeg, 0xFFF2F2F2, 150, 40, 154.5f, 150, 150, 166, 145.5f, 150);
                }
                if (showSec) {
                    lineHand(c, secDeg, 178, 30, 2, accent);
                    c.save();
                    c.rotate(secDeg, C, C);
                    fill.setColor(accent);
                    c.drawCircle(C, 171, 5, fill);
                    c.restore();
                }
                circle(c, 7, accent);
                circle(c, 2.5f, 0xFF0B0B0B);
                break;
        }
        c.restore();
    }

    private void formats() {
        if (fTime != null && zone.equals(formatZone)) return;
        ULocale g = new ULocale("ar_SA@calendar=gregorian;numbers=latn");
        android.icu.util.TimeZone tz = android.icu.util.TimeZone.getTimeZone(zone);
        fTime = new SimpleDateFormat("h:mm", g);
        fPeriod = new SimpleDateFormat("a", g);
        fTime.setTimeZone(tz);
        fPeriod.setTimeZone(tz);
        formatZone = zone;
    }

    // ---------------------------------------------------------------- drawing helpers (300-unit square)

    private void circle(Canvas c, float r, int color) {
        fill.setColor(color);
        c.drawCircle(C, C, r, fill);
    }

    private void ring(Canvas c, float r, float width, int color) {
        line.setStrokeWidth(width);
        line.setColor(color);
        line.setStrokeCap(Paint.Cap.BUTT);
        c.drawCircle(C, C, r, line);
    }

    private void arc(Canvas c, float r, float fraction, int color) {
        float sweep = Math.max(0.5f, Math.min(360f, fraction * 360f));
        line.setStrokeWidth(16);
        line.setColor(color);
        line.setStrokeCap(Paint.Cap.ROUND);
        oval.set(C - r, C - r, C + r, C + r);
        c.drawArc(oval, -90, sweep, false, line);
    }

    private void dot(Canvas c, float r, float deg, float size, int color) {
        double a = Math.toRadians(deg);
        fill.setColor(color);
        c.drawCircle(C + r * (float) Math.sin(a), C - r * (float) Math.cos(a), size, fill);
    }

    private void line(Canvas c, float x1, float y1, float x2, float y2, float width, int color, Paint.Cap cap) {
        line.setStrokeWidth(width);
        line.setColor(color);
        line.setStrokeCap(cap);
        c.drawLine(x1, y1, x2, y2, line);
    }

    /** Marks round the face; every {@code skipEvery}-th one (from 12 o'clock) is left out. */
    private void ticks(Canvas c, float r1, float r2, int count, int skipEvery, float width, int color, Paint.Cap cap) {
        line.setStrokeWidth(width);
        line.setColor(color);
        line.setStrokeCap(cap);
        for (int i = 0; i < count; i++) {
            if (skipEvery > 0 && i % skipEvery == 0) continue;
            double a = Math.toRadians(i * 360.0 / count);
            float sx = (float) Math.sin(a);
            float cy = (float) Math.cos(a);
            c.drawLine(C + r1 * sx, C - r1 * cy, C + r2 * sx, C - r2 * cy, line);
        }
    }

    /** A hand drawn pointing at 12 from y1 (tail) to y2 (tip), turned to {@code deg}. */
    private void lineHand(Canvas c, float deg, float y1, float y2, float width, int color) {
        c.save();
        c.rotate(deg, C, C);
        line.setStrokeWidth(width);
        line.setColor(color);
        line.setStrokeCap(Paint.Cap.ROUND);
        c.drawLine(C, y1, C, y2, line);
        c.restore();
    }

    private void polygon(Canvas c, float deg, int color, float... pts) {
        c.save();
        c.rotate(deg, C, C);
        path.reset();
        path.moveTo(pts[0], pts[1]);
        for (int i = 2; i + 1 < pts.length; i += 2) path.lineTo(pts[i], pts[i + 1]);
        path.close();
        fill.setColor(color);
        c.drawPath(path, fill);
        c.restore();
    }

    private void label(Canvas c, String s, float x, float y, float size, Typeface tf, int color) {
        text.setTypeface(tf);
        text.setTextSize(size);
        text.setColor(color);
        Paint.FontMetrics fm = text.getFontMetrics();
        c.drawText(s, x, y - (fm.ascent + fm.descent) / 2f, text);
    }
}
