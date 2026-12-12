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
 * The clock faces: classic, modern, Arabic numerals, sport, rings, white with chrome, vintage,
 * square, square digits, pilot and gold, plus a round digital face used only for the preview in
 * the settings (the home screen shows big digits for it). Drawn in a 300-unit square.
 */
final class ClockView extends View {
    static final int CLASSIC = 0;
    static final int MODERN = 1;
    static final int ARABIC = 2;
    static final int SPORT = 3;
    static final int RINGS = 4;
    static final int DIGITAL = 5;
    static final int CHROME = 6;
    static final int VINTAGE = 7;
    static final int SQUARE = 8;
    static final int SQUARE_DIGITS = 9;
    static final int PILOT = 10;
    static final int GOLD = 11;
    static final int COUNT = 12;

    static final String[] NAMES = {"كلاسيكي", "مودرن", "أرقام عربية", "رياضي", "حلقات", "رقمي",
            "أبيض كروم", "عتيق", "مربع", "مربع أرقام", "طيار", "ذهبي"};
    static final String[] NOTES = {"أرقام رومانية وعقارب مدببة", "خطوط بسيطة وعقارب عريضة", "١ إلى ١٢ حول الساعة",
            "إطار دقائق وعقارب بارزة", "الساعة والدقيقة كحلقتين", "الأرقام الكبيرة مثل الحالي",
            "وجه أبيض وإطار كروم", "وجه كريمي وحلقة سوداء", "عقارب في إطار مربع", "الساعة فوق والدقايق تحت",
            "أرقام كبيرة ومثلث فوق", "وجه أسود وعلامات ذهبية"};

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
        // The light faces follow the dimming, which can change at any time.
        if (!everySecond && (style == CHROME || style == VINTAGE)) {
            postDelayed(tick, 5000);
            return;
        }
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
        // Light faces darken with the screen at night, so they do not glare next to the black.
        float night = Math.min(1f, DimStateProvider.current() * 1.6f);
        switch (style) {
            case CHROME: {
                chrome(c, night);
                circle(c, 135, mix(0xFFF6F6F6, 0xFF4A4A4A, night));
                int ink = mix(0xFF1E1E1E, 0xFF0A0A0A, night);
                ticks(c, 128, 118, 60, 5, 2.4f, ink, Paint.Cap.BUTT);
                ticks(c, 128, 106, 12, 0, 5, ink, Paint.Cap.BUTT);
                line(c, 150, 21, 150, 46, 9, ink, Paint.Cap.BUTT);
                Typeface tf = U.face(U.W_REGULAR);
                int num = mix(0xFF2B211B, 0xFF0A0A0A, night);
                label(c, "12", C, 66, 36, tf, num);
                label(c, "3", 234, C, 36, tf, num);
                label(c, "6", C, 234, 36, tf, num);
                label(c, "9", 66, C, 36, tf, num);
                int hand = 0xFF3A2A22;
                if (hands) {
                    polygon(c, hourDeg, hand, 150, 80, 155, 150, 150, 164, 145, 150);
                    polygon(c, minDeg, hand, 150, 34, 153.5f, 150, 150, 166, 146.5f, 150);
                }
                if (showSec) lineHand(c, secDeg, 176, 32, 1.8f, accent);
                circle(c, 11, hand);
                fill.setColor(0xFF7A6050);
                c.drawCircle(147, 147, 4, fill);
                break;
            }
            case VINTAGE: {
                chrome(c, night);
                circle(c, 135, mix(0xFFEFE4CC, 0xFF4A4438, night));
                // The black band round the edge, open at the bottom.
                line.setStrokeWidth(29);
                line.setColor(0xFF111111);
                line.setStrokeCap(Paint.Cap.BUTT);
                oval.set(C - 114.5f, C - 114.5f, C + 114.5f, C + 114.5f);
                c.drawArc(oval, 208 - 90, 304, false, line);
                int cream = mix(0xFFEADBBC, 0xFF5A5246, night);
                for (int i = 0; i < 60; i++) {
                    int deg = i * 6;
                    if (deg > 152 && deg < 208) continue;
                    boolean big = i % 5 == 0;
                    radial(c, deg, 99, big ? 117 : 109, big ? 5 : 3.2f, cream);
                }
                Typeface tf = U.face(U.W_REGULAR);
                label(c, "12", C, 74, 36, tf, 0xFF1A1A1A);
                label(c, "3", 226, C, 36, tf, 0xFF1A1A1A);
                label(c, "6", C, 236, 36, tf, 0xFF1A1A1A);
                label(c, "9", 74, C, 36, tf, 0xFF1A1A1A);
                int red = 0xFFC93A2A;
                if (hands) {
                    lineHand(c, hourDeg, 166, 118, 7, 0xFF111111);
                    lineHand(c, hourDeg, 118, 80, 8, red);
                    lineHand(c, minDeg, 168, 62, 5, 0xFF111111);
                    lineHand(c, minDeg, 62, 26, 5.5f, red);
                }
                if (showSec) lineHand(c, secDeg, 176, 30, 1.6f, red);
                circle(c, 11, 0xFF111111);
                circle(c, 4, 0xFF3A3A3A);
                break;
            }
            case SQUARE: {
                square(c);
                for (int i = 0; i < 60; i++) {
                    boolean big = i % 5 == 0;
                    squareTick(c, i * 6, big ? 18 : 8, big ? 5 : 1.8f, big ? 0xFFD9D9D9 : 0xFF4E4E4E);
                }
                Typeface tf = U.face(U.W_REGULAR);
                label(c, "12", C, 68, 34, tf, 0xFFEDEDED);
                label(c, "3", 232, C, 34, tf, 0xFFEDEDED);
                label(c, "6", C, 232, 34, tf, 0xFFEDEDED);
                label(c, "9", 68, C, 34, tf, 0xFFEDEDED);
                if (hands) {
                    lineHand(c, hourDeg, 160, 88, 11, 0xFFF2F2F2);
                    lineHand(c, minDeg, 162, 40, 7, 0xFFF2F2F2);
                }
                if (showSec) lineHand(c, secDeg, 172, 32, 2.4f, accent);
                circle(c, 8, 0xFFF2F2F2);
                circle(c, 3, accent);
                break;
            }
            case SQUARE_DIGITS: {
                square(c);
                formats();
                Date now = new Date();
                String hh = hands ? fHour.format(now) : "--";
                String mm = hands ? fMinute.format(now) : "--";
                label(c, hh, C, 98, 118, U.face(U.W_MEDIUM), 0xFFF2F2F2);
                label(c, mm, C, 208, 118, U.face(U.W_LIGHT), 0xFF9A9A9A);
                if (hands) label(c, fPeriod.format(now), 246, 40, 22, U.face(U.W_REGULAR), accent);
                fill.setColor(0xFF1E1E1E);
                oval.set(74, 266, 226, 271);
                c.drawRoundRect(oval, 2.5f, 2.5f, fill);
                if (showSec) {
                    fill.setColor(accent);
                    oval.set(74, 266, 74 + 152 * sec / 59f, 271);
                    c.drawRoundRect(oval, 2.5f, 2.5f, fill);
                }
                break;
            }
            case PILOT: {
                circle(c, 146, 0xFF0A0A0A);
                ring(c, 146, 3, 0xFF2A2A2A);
                ticks(c, 134, 124, 60, 5, 1.6f, 0xFF6A6A6A, Paint.Cap.BUTT);
                for (int i = 1; i < 12; i++) radial(c, i * 30, 118, 134, 4, 0xFFE8E8E8);
                polygon(c, 0, 0xFFF2F2F2, 136, 18, 164, 18, 150, 46);
                Typeface tf = U.face(U.W_MEDIUM);
                for (int hr = 1; hr <= 11; hr++) {
                    double a = Math.toRadians(hr * 30);
                    label(c, String.valueOf(hr), C + 96 * (float) Math.sin(a), C - 96 * (float) Math.cos(a), 29, tf, 0xFFF2F2F2);
                }
                if (hands) {
                    polygon(c, hourDeg, 0xFFF2F2F2, 150, 84, 158, 128, 154, 162, 146, 162, 142, 128);
                    polygon(c, hourDeg, 0xFFC9D9C2, 150, 94, 154, 126, 146, 126);
                    polygon(c, minDeg, 0xFFF2F2F2, 150, 30, 155, 126, 152, 164, 148, 164, 145, 126);
                    polygon(c, minDeg, 0xFFC9D9C2, 150, 42, 152.5f, 120, 147.5f, 120);
                }
                if (showSec) lineHand(c, secDeg, 178, 26, 2, accent);
                circle(c, 9, 0xFFF2F2F2);
                circle(c, 7, 0xFF1A1A1A);
                break;
            }
            case GOLD: {
                int gold = 0xFFD9B460;
                int goldDark = 0xFF8C6420;
                circle(c, 148, goldDark);
                ring(c, 144, 5, gold);
                circle(c, 138, 0xFF0B0B0B);
                ticks(c, 130, 122, 60, 5, 1.4f, 0xFF6B5530, Paint.Cap.BUTT);
                for (int i = 1; i < 12; i++) radial(c, i * 30, 96, 124, 7, gold);
                line(c, 144, 24, 144, 58, 7, gold, Paint.Cap.BUTT);
                line(c, 156, 24, 156, 58, 7, gold, Paint.Cap.BUTT);
                if (hands) {
                    polygon(c, hourDeg, 0xFFE7C878, 150, 86, 157, 150, 150, 160, 143, 150);
                    polygon(c, hourDeg, 0xFFA8822F, 150, 86, 150, 160, 143, 150);
                    polygon(c, minDeg, 0xFFE7C878, 150, 36, 155, 150, 150, 162, 145, 150);
                    polygon(c, minDeg, 0xFFA8822F, 150, 36, 150, 162, 145, 150);
                }
                if (showSec) lineHand(c, secDeg, 176, 34, 1.6f, 0xFFE7C878);
                circle(c, 7, 0xFFE7C878);
                circle(c, 2.5f, 0xFF050505);
                break;
            }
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

    private SimpleDateFormat fHour;
    private SimpleDateFormat fMinute;

    private void formats() {
        if (fTime != null && zone.equals(formatZone)) return;
        ULocale g = new ULocale("ar_SA@calendar=gregorian;numbers=latn");
        android.icu.util.TimeZone tz = android.icu.util.TimeZone.getTimeZone(zone);
        fTime = new SimpleDateFormat("h:mm", g);
        fPeriod = new SimpleDateFormat("a", g);
        fTime.setTimeZone(tz);
        fHour = new SimpleDateFormat("hh", g);
        fMinute = new SimpleDateFormat("mm", g);
        fHour.setTimeZone(tz);
        fMinute.setTimeZone(tz);
        fPeriod.setTimeZone(tz);
        formatZone = zone;
    }

    // ---------------------------------------------------------------- drawing helpers (300-unit square)

    /** A polished metal ring round the face. */
    private void chrome(Canvas c, float night) {
        fill.setShader(new android.graphics.LinearGradient(0, 0, 300, 300,
                new int[]{0xFFFBFBFB, 0xFF9C9C9C, 0xFFF2F2F2, 0xFF6E6E6E, 0xFFDADADA},
                new float[]{0f, 0.28f, 0.5f, 0.74f, 1f}, android.graphics.Shader.TileMode.CLAMP));
        c.drawCircle(C, C, 148, fill);
        fill.setShader(null);
        if (night > 0.01f) {
            fill.setColor(android.graphics.Color.argb(Math.round(night * 170), 0, 0, 0));
            c.drawCircle(C, C, 148, fill);
        }
        circle(c, 137, 0xFF4A4A4A);
    }

    private void square(Canvas c) {
        fill.setColor(0xFF0B0B0B);
        oval.set(5, 5, 295, 295);
        c.drawRoundRect(oval, 58, 58, fill);
        line.setStrokeWidth(2);
        line.setColor(0xFF262626);
        c.drawRoundRect(oval, 58, 58, line);
    }

    /** A mark along the inside of the square face, pointing at the centre. */
    private void squareTick(Canvas c, float deg, float len, float width, int color) {
        double a = Math.toRadians(deg);
        float sn = (float) Math.sin(a);
        float cs = (float) -Math.cos(a);
        float k = 128f / Math.max(Math.abs(sn), Math.abs(cs));
        float x1 = C + k * sn;
        float y1 = C + k * cs;
        line.setStrokeWidth(width);
        line.setColor(color);
        line.setStrokeCap(Paint.Cap.ROUND);
        c.drawLine(x1, y1, x1 - len * sn, y1 - len * cs, line);
    }

    private void radial(Canvas c, float deg, float r1, float r2, float width, int color) {
        double a = Math.toRadians(deg);
        float sx = (float) Math.sin(a);
        float cy = (float) Math.cos(a);
        line.setStrokeWidth(width);
        line.setColor(color);
        line.setStrokeCap(Paint.Cap.BUTT);
        c.drawLine(C + r1 * sx, C - r1 * cy, C + r2 * sx, C - r2 * cy, line);
    }

    private static int mix(int a, int b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int ar = (a >> 16) & 0xFF;
        int ag = (a >> 8) & 0xFF;
        int ab = a & 0xFF;
        int br = (b >> 16) & 0xFF;
        int bg = (b >> 8) & 0xFF;
        int bb = b & 0xFF;
        return 0xFF000000 | (Math.round(ar + (br - ar) * t) << 16) | (Math.round(ag + (bg - ag) * t) << 8) | Math.round(ab + (bb - ab) * t);
    }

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
