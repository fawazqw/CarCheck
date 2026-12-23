package com.carunit.home;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.Typeface;

/**
 * The clock faces, drawn in a 300-unit square. Each is in two parts: still (the dial, drawn once a
 * minute at most and kept as a picture) and moving (the hands), so a second costs a few lines and
 * not the whole dial.
 */
final class Faces {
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
    static final int SKY = 12;
    static final int WORDS = 13;
    static final int GAUGE = 14;
    static final int CHRONO = 15;
    static final int EMERALD = 16;
    static final int STAR = 17;
    static final int FLIP = 18;
    static final int DOTS = 19;
    static final int TAPE = 20;
    static final int ORBIT = 21;
    static final int NEON = 22;
    static final int MOON = 23;
    static final int COUNT = 24;

    static final String[] NAMES = {"كلاسيكي", "مودرن", "أرقام عربية", "رياضي", "حلقات", "رقمي",
            "أبيض كروم", "عتيق", "مربع", "مربع أرقام", "طيار", "ذهبي",
            "سماء", "بالكلام", "عداد", "كرونوغراف", "زمردي", "نجمة",
            "قلاب", "نقاط", "شريط", "مدارات", "نيون", "قمري"};
    static final String[] NOTES = {"أرقام رومانية وعقارب مدببة", "خطوط بسيطة وعقارب عريضة", "١ إلى ١٢ حول الساعة",
            "إطار دقائق وعقارب بارزة", "الساعة والدقيقة كحلقتين", "الأرقام الكبيرة",
            "وجه أبيض وإطار كروم", "وجه كريمي وحلقة سوداء", "عقارب في إطار مربع", "الساعة فوق والدقايق تحت",
            "أرقام كبيرة ومثلث فوق", "وجه أسود وعلامات ذهبية",
            "الشمس والقمر فوق الجبال", "«التاسعة ونص» مكتوبة", "الساعة بالوسط والمؤشر للدقايق", "وجه أزرق وثلاث دوائر",
            "وجه أخضر ومربع تاريخ", "نقش ثماني وأرقام عربية",
            "بطاقات تنقلب", "لوحة نقاط مضيئة", "شريطين يتحركون", "الساعة والدقيقة كواكب", "أنبوب مضيء", "طور القمر الليلة"};

    /** What the clock shows now. */
    static final class Now {
        /** 0..11, 0..23, minutes, seconds. */
        int h;
        int h24;
        int m;
        int s;
        /** Texts: "9:41", "09", "41", "ص", "الأربعاء". */
        String time = "";
        String hh = "";
        String mm = "";
        String period = "";
        String weekday = "";
        int day;
        /** Days since the new moon, 0..29.5. */
        float moonAge;
        /** 0 by day; how much the light faces are darkened at night. */
        float night;
        /** False until the unit has set its clock: a face without hands. */
        boolean known = true;
        boolean seconds = true;

        float hourDeg() {
            return h * 30 + m * 0.5f;
        }

        float minDeg() {
            return m * 6 + s * 0.1f;
        }

        float secDeg() {
            return s * 6;
        }
    }

    private static final String[] ARABIC_DIGITS = {"١", "٢", "٣", "٤", "٥", "٦", "٧", "٨", "٩", "١٠", "١١", "١٢"};
    private static final String[] HOURS = {"الثانية عشرة", "الواحدة", "الثانية", "الثالثة", "الرابعة", "الخامسة",
            "السادسة", "السابعة", "الثامنة", "التاسعة", "العاشرة", "الحادية عشرة"};
    private static final String[] PARTS = {"تماماً", "وخمس", "وعشر", "وربع", "وثلث", "ونص إلا خمس", "ونص", "ونص وخمس",
            "إلا ثلث", "إلا ربع", "إلا عشر", "إلا خمس"};
    /** 5 by 7 dots for each digit, a row in each five bits. */
    private static final int[][] MATRIX = {
            {14, 17, 19, 21, 25, 17, 14}, {4, 12, 4, 4, 4, 4, 14}, {14, 17, 1, 2, 4, 8, 31}, {31, 2, 4, 2, 1, 17, 14},
            {2, 6, 10, 18, 31, 2, 2}, {31, 16, 30, 1, 1, 17, 14}, {6, 8, 16, 30, 17, 17, 14}, {31, 1, 2, 4, 8, 8, 8},
            {14, 17, 17, 14, 17, 17, 14}, {14, 17, 17, 15, 1, 2, 12}};

    private static final float C = 150f;

    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF oval = new RectF();
    private final Typeface serif = Typeface.create(Typeface.SERIF, Typeface.NORMAL);

    Faces() {
        line.setStyle(Paint.Style.STROKE);
        fill.setStyle(Paint.Style.FILL);
        text.setTextAlign(Paint.Align.CENTER);
    }

    /** Whether the hands (or the seconds) of a face move every second. */
    static boolean everySecond(int style) {
        return style != DIGITAL && style != WORDS && style != TAPE;
    }

    /** Light faces darken with the screen at night, so they do not glare next to the black. */
    static boolean light(int style) {
        return style == CHROME || style == VINTAGE;
    }

    // ---------------------------------------------------------------- the dial

    void still(Canvas c, int style, Now n) {
        int accent = U.ACCENT;
        switch (style) {
            case CHROME: {
                chrome(c, n.night);
                circle(c, 135, mix(0xFFF6F6F6, 0xFF4A4A4A, n.night));
                int ink = mix(0xFF1E1E1E, 0xFF0A0A0A, n.night);
                ticks(c, 128, 118, 60, 5, 2.4f, ink, Paint.Cap.BUTT);
                ticks(c, 128, 106, 12, 0, 5, ink, Paint.Cap.BUTT);
                line(c, 150, 21, 150, 46, 9, ink, Paint.Cap.BUTT);
                quarters(c, 84, 36, U.face(U.W_REGULAR), mix(0xFF2B211B, 0xFF0A0A0A, n.night));
                break;
            }
            case VINTAGE: {
                chrome(c, n.night);
                circle(c, 135, mix(0xFFEFE4CC, 0xFF4A4438, n.night));
                // The black band round the edge, open at the bottom.
                line.setStrokeWidth(29);
                line.setColor(0xFF111111);
                line.setStrokeCap(Paint.Cap.BUTT);
                oval.set(C - 114.5f, C - 114.5f, C + 114.5f, C + 114.5f);
                c.drawArc(oval, 208 - 90, 304, false, line);
                int cream = mix(0xFFEADBBC, 0xFF5A5246, n.night);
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
                break;
            }
            case SQUARE:
                square(c);
                for (int i = 0; i < 60; i++) {
                    boolean big = i % 5 == 0;
                    squareTick(c, i * 6, big ? 18 : 8, big ? 5 : 1.8f, big ? 0xFFD9D9D9 : 0xFF4E4E4E);
                }
                quarters(c, 82, 34, U.face(U.W_REGULAR), 0xFFEDEDED);
                break;
            case SQUARE_DIGITS:
                square(c);
                label(c, n.known ? n.hh : "--", C, 98, 118, U.face(U.W_MEDIUM), 0xFFF2F2F2);
                label(c, n.known ? n.mm : "--", C, 208, 118, U.face(U.W_LIGHT), 0xFF9A9A9A);
                if (n.known) label(c, n.period, 246, 40, 22, U.face(U.W_REGULAR), accent);
                bar(c, 74, 266, 152, 5, 1f, 0xFF1E1E1E);
                break;
            case PILOT: {
                circle(c, 146, 0xFF0A0A0A);
                ring(c, 146, 3, 0xFF2A2A2A);
                ticks(c, 134, 124, 60, 5, 1.6f, 0xFF6A6A6A, Paint.Cap.BUTT);
                for (int i = 1; i < 12; i++) radial(c, i * 30, 118, 134, 4, 0xFFE8E8E8);
                polygon(c, 0, 0xFFF2F2F2, 136, 18, 164, 18, 150, 46);
                Typeface tf = U.face(U.W_MEDIUM);
                for (int hr = 1; hr <= 11; hr++) around(c, String.valueOf(hr), hr * 30, 96, 29, tf, 0xFFF2F2F2);
                break;
            }
            case GOLD: {
                int gold = 0xFFD9B460;
                circle(c, 148, 0xFF8C6420);
                ring(c, 144, 5, gold);
                circle(c, 138, 0xFF0B0B0B);
                ticks(c, 130, 122, 60, 5, 1.4f, 0xFF6B5530, Paint.Cap.BUTT);
                for (int i = 1; i < 12; i++) radial(c, i * 30, 96, 124, 7, gold);
                line(c, 144, 24, 144, 58, 7, gold, Paint.Cap.BUTT);
                line(c, 156, 24, 156, 58, 7, gold, Paint.Cap.BUTT);
                break;
            }
            case MODERN:
                circle(c, 146, 0xFF101010);
                ticks(c, 134, 118, 12, 12, 6, 0xFF7A7A7A, Paint.Cap.ROUND);
                line(c, 150, 14, 150, 40, 7, accent, Paint.Cap.ROUND);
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
                    around(c, ARABIC_DIGITS[hr - 1], hr * 30, 106, main ? 29 : 25, U.face(main ? U.W_MEDIUM : U.W_BOOK),
                            main ? 0xFFF2F2F2 : 0xFF9A9A9A);
                }
                break;
            case SPORT:
                ring(c, 137, 18, 0xFF181818);
                circle(c, 128, 0xFF0A0A0A);
                polygon(c, 0, accent, 141, 6, 159, 6, 150, 20);
                for (int min = 10; min <= 50; min += 10) around(c, String.valueOf(min), min * 6, 137, 13, U.face(U.W_BOLD), 0xFFBDBDBD);
                for (int min = 5; min < 60; min += 10) dot(c, 137, min * 6, 1.8f, 0xFF8A8A8A);
                ticks(c, 124, 119, 60, 5, 1.3f, 0xFF454545, Paint.Cap.BUTT);
                ticks(c, 122, 100, 12, 12, 8, 0xFFE6E6E6, Paint.Cap.BUTT);
                line(c, 146, 28, 146, 52, 6, accent, Paint.Cap.BUTT);
                line(c, 154, 28, 154, 52, 6, accent, Paint.Cap.BUTT);
                break;
            case RINGS:
                ring(c, 130, 16, 0xFF1A1A1A);
                ring(c, 102, 16, 0xFF1A1A1A);
                label(c, n.known ? n.time : "--:--", C, 144, 56, U.face(U.W_BOOK), 0xFFF2F2F2);
                if (n.known) label(c, n.period, C, 190, 22, U.face(U.W_REGULAR), 0xFF8E8E8E);
                break;
            case DIGITAL:
                circle(c, 148, 0xFF0B0B0B);
                ring(c, 148, 1.5f, 0xFF1E1E1E);
                label(c, n.known ? n.time : "--:--", C, 140, 90, U.face(U.W_LIGHT), 0xFFF2F2F2);
                if (n.known) label(c, n.period, C, 200, 27, U.face(U.W_BOOK), 0xFF8E8E8E);
                break;
            case SKY:
                sky(c, n);
                break;
            case WORDS:
                words(c, n);
                break;
            case GAUGE:
                gauge(c, n);
                break;
            case CHRONO:
                chrono(c, n);
                break;
            case EMERALD:
                emerald(c, n);
                break;
            case STAR:
                star(c);
                break;
            case FLIP:
                flip(c, n);
                break;
            case DOTS:
                dots(c, n);
                break;
            case TAPE:
                tape(c, n);
                break;
            case ORBIT:
                orbit(c);
                break;
            case NEON:
                neon(c, n);
                break;
            case MOON:
                moon(c, n);
                break;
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
                break;
        }
    }

    // ---------------------------------------------------------------- the hands

    void moving(Canvas c, int style, Now n) {
        if (!n.known) return;
        int accent = U.ACCENT;
        float hourDeg = n.hourDeg();
        float minDeg = n.minDeg();
        float secDeg = n.secDeg();
        boolean sec = n.seconds;
        switch (style) {
            case CHROME: {
                int hand = 0xFF3A2A22;
                polygon(c, hourDeg, hand, 150, 80, 155, 150, 150, 164, 145, 150);
                polygon(c, minDeg, hand, 150, 34, 153.5f, 150, 150, 166, 146.5f, 150);
                if (sec) lineHand(c, secDeg, 176, 32, 1.8f, accent);
                circle(c, 11, hand);
                fill.setColor(0xFF7A6050);
                c.drawCircle(147, 147, 4, fill);
                break;
            }
            case VINTAGE: {
                int red = 0xFFC93A2A;
                lineHand(c, hourDeg, 166, 118, 7, 0xFF111111);
                lineHand(c, hourDeg, 118, 80, 8, red);
                lineHand(c, minDeg, 168, 62, 5, 0xFF111111);
                lineHand(c, minDeg, 62, 26, 5.5f, red);
                if (sec) lineHand(c, secDeg, 176, 30, 1.6f, red);
                circle(c, 11, 0xFF111111);
                circle(c, 4, 0xFF3A3A3A);
                break;
            }
            case SQUARE:
                lineHand(c, hourDeg, 160, 88, 11, 0xFFF2F2F2);
                lineHand(c, minDeg, 162, 40, 7, 0xFFF2F2F2);
                if (sec) lineHand(c, secDeg, 172, 32, 2.4f, accent);
                circle(c, 8, 0xFFF2F2F2);
                circle(c, 3, accent);
                break;
            case SQUARE_DIGITS:
                if (sec) bar(c, 74, 266, 152, 5, n.s / 59f, accent);
                break;
            case PILOT:
                polygon(c, hourDeg, 0xFFF2F2F2, 150, 84, 158, 128, 154, 162, 146, 162, 142, 128);
                polygon(c, hourDeg, 0xFFC9D9C2, 150, 94, 154, 126, 146, 126);
                polygon(c, minDeg, 0xFFF2F2F2, 150, 30, 155, 126, 152, 164, 148, 164, 145, 126);
                polygon(c, minDeg, 0xFFC9D9C2, 150, 42, 152.5f, 120, 147.5f, 120);
                if (sec) lineHand(c, secDeg, 178, 26, 2, accent);
                circle(c, 9, 0xFFF2F2F2);
                circle(c, 7, 0xFF1A1A1A);
                break;
            case GOLD:
                facet(c, hourDeg, 86, 160, 7, 0xFFE7C878, 0xFFA8822F);
                facet(c, minDeg, 36, 162, 5, 0xFFE7C878, 0xFFA8822F);
                if (sec) lineHand(c, secDeg, 176, 34, 1.6f, 0xFFE7C878);
                circle(c, 7, 0xFFE7C878);
                circle(c, 2.5f, 0xFF050505);
                break;
            case MODERN:
                lineHand(c, hourDeg, 150, 86, 12, 0xFFF2F2F2);
                lineHand(c, minDeg, 150, 46, 8, 0xFFF2F2F2);
                if (sec) lineHand(c, secDeg, 170, 36, 2.5f, accent);
                circle(c, 9, 0xFFF2F2F2);
                circle(c, 3.5f, accent);
                break;
            case ARABIC:
                lineHand(c, hourDeg, 158, 88, 7, 0xFFF2F2F2);
                lineHand(c, minDeg, 160, 52, 4.5f, 0xFFF2F2F2);
                if (sec) lineHand(c, secDeg, 172, 34, 2, accent);
                circle(c, 6, accent);
                break;
            case SPORT:
                polygon(c, hourDeg, 0xFFF2F2F2, 150, 84, 158, 140, 150, 162, 142, 140);
                polygon(c, hourDeg, accent, 150, 84, 154, 112, 146, 112);
                polygon(c, minDeg, 0xFFF2F2F2, 150, 36, 155.5f, 140, 150, 162, 144.5f, 140);
                polygon(c, minDeg, accent, 150, 36, 153, 70, 147, 70);
                if (sec) {
                    lineHand(c, secDeg, 178, 40, 2, accent);
                    line.setStrokeWidth(2);
                    line.setColor(accent);
                    c.save();
                    c.rotate(secDeg, C, C);
                    c.drawCircle(C, 64, 6, line);
                    c.restore();
                }
                circle(c, 7, 0xFFF2F2F2);
                circle(c, 3, accent);
                break;
            case RINGS:
                arc(c, 130, 16, (n.m + n.s / 60f) / 60f, accent);
                arc(c, 102, 16, (n.h + n.m / 60f) / 12f, 0xFFEDEDED);
                if (sec) dot(c, 145, secDeg, 4, accent);
                break;
            case SKY:
                if (sec) dot(c, 143, secDeg, 3.2f, accent);
                break;
            case GAUGE:
                gaugeHand(c, n);
                break;
            case CHRONO:
                if (sec) subHand(c, 92, 150, 30, secDeg, accent);
                polygon(c, hourDeg, 0xFFF4F6F8, 150, 84, 156, 100, 154, 158, 146, 158, 144, 100);
                polygon(c, hourDeg, 0xFFBFE3D0, 150, 92, 152.6f, 104, 152, 136, 148, 136, 147.4f, 104);
                polygon(c, minDeg, 0xFFF4F6F8, 150, 34, 154.6f, 52, 153, 160, 147, 160, 145.4f, 52);
                polygon(c, minDeg, 0xFFBFE3D0, 150, 44, 151.8f, 56, 151.4f, 130, 148.6f, 130, 148.2f, 56);
                circle(c, 8, 0xFFF4F6F8);
                circle(c, 3, 0xFF15304E);
                break;
            case EMERALD:
                facet(c, hourDeg, 84, 162, 7.5f, 0xFFF3F5F4, 0xFF9AA6A1);
                facet(c, minDeg, 34, 164, 5.5f, 0xFFF3F5F4, 0xFF9AA6A1);
                if (sec) {
                    lineHand(c, secDeg, 180, 30, 1.5f, 0xFFE8D6A0);
                    c.save();
                    c.rotate(secDeg, C, C);
                    fill.setColor(0xFFE8D6A0);
                    c.drawCircle(C, 172, 4.5f, fill);
                    c.restore();
                }
                circle(c, 7, 0xFFF3F5F4);
                circle(c, 2.6f, 0xFF0C2E22);
                break;
            case STAR:
                facet(c, hourDeg, 92, 160, 6.5f, 0xFFF1E2BC, 0xFFB08D45);
                facet(c, minDeg, 48, 162, 4.8f, 0xFFF1E2BC, 0xFFB08D45);
                if (sec) dot(c, 139, secDeg, 3.4f, accent);
                circle(c, 7, 0xFFF1E2BC);
                circle(c, 2.6f, 0xFF101418);
                break;
            case FLIP:
                if (sec) for (int i = 0; i < 6; i++) bar(c, 63 + i * 30, 256, 24, 5, Math.max(0, Math.min(1, (n.s - i * 10 + 1) / 10f)), accent);
                break;
            case DOTS:
                if (sec) {
                    for (int i = 0; i <= n.s; i++) {
                        float x = 30 + i % 30 * 8.28f;
                        fill.setColor(accent);
                        c.drawCircle(x, i < 30 ? 283 : 291, 1.9f, fill);
                    }
                }
                break;
            case ORBIT:
                orbitBodies(c, n);
                break;
            case NEON:
                if (sec) {
                    int glow = accent & 0x00FFFFFF;
                    for (int k = 3; k >= 0; k--) {
                        line.setStrokeWidth(4 + k * 5);
                        line.setColor(k == 0 ? 0xFFFFD9CC : glow | (k == 1 ? 0x80000000 : k == 2 ? 0x38000000 : 0x18000000));
                        line.setStrokeCap(Paint.Cap.ROUND);
                        oval.set(C - 132, C - 132, C + 132, C + 132);
                        c.drawArc(oval, -90, Math.max(1f, secDeg), false, line);
                    }
                }
                break;
            case MOON:
                facet(c, hourDeg, 88, 158, 5.5f, 0xFFE9ECF5, 0xFF8D95AE);
                facet(c, minDeg, 40, 160, 4, 0xFFE9ECF5, 0xFF8D95AE);
                if (sec) lineHand(c, secDeg, 172, 30, 1.3f, 0xFFF1D58A);
                circle(c, 6, 0xFFE9ECF5);
                circle(c, 2.2f, 0xFF0B1226);
                break;
            case DIGITAL:
            case WORDS:
            case TAPE:
                break;
            case CLASSIC:
            default:
                polygon(c, hourDeg, 0xFFF2F2F2, 150, 82, 157.5f, 150, 150, 166, 142.5f, 150);
                polygon(c, minDeg, 0xFFF2F2F2, 150, 40, 154.5f, 150, 150, 166, 145.5f, 150);
                if (sec) {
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
    }

    // ---------------------------------------------------------------- the newer dials

    /** The sky over the mountains at this hour, with the sun by day and the moon by night. */
    private void sky(Canvas c, Now n) {
        float t = n.known ? n.h24 + n.m / 60f : 0;
        // How much day there is: 0 at night, 1 at noon; and how near the sun is to the horizon.
        float up = Math.max(0, Math.min(1, (float) Math.min(t - 5.2, 18.8 - t) / 2f));
        float dusk = Math.max(0, 1 - Math.min(Math.abs(t - 6.2f), Math.abs(t - 17.8f)) / 1.4f);
        int top = mix(0xFF060A1C, 0xFF2F6FB4, up);
        int low = mix(mix(0xFF141C3A, 0xFF9CC7E6, up), 0xFFE8895A, dusk * 0.85f);
        fill.setShader(new LinearGradient(0, 6, 0, 210, top, low, Shader.TileMode.CLAMP));
        c.drawCircle(C, C, 134, fill);
        fill.setShader(null);
        if (up < 0.6f) {
            int[][] stars = {{70, 70}, {98, 44}, {128, 66}, {182, 38}, {214, 62}, {236, 92}, {60, 108}, {160, 92}, {196, 108}, {110, 96}, {226, 128}, {84, 134}};
            for (int i = 0; i < stars.length; i++) {
                fill.setColor(Color.argb(Math.round((1 - up / 0.6f) * (i % 3 == 0 ? 230 : 140)), 255, 255, 255));
                c.drawCircle(stars[i][0], stars[i][1], i % 3 == 0 ? 1.8f : 1.2f, fill);
            }
        }
        boolean day = t >= 6 && t < 18;
        float along = day ? (t - 6) / 12f : ((t < 6 ? t + 24 : t) - 18) / 12f;
        double a = Math.PI * (1 - along);
        // From east (left) to west (right), as seen facing south.
        float x = C + 104 * (float) Math.cos(a);
        float y = 178 - 118 * (float) Math.sin(a);
        c.save();
        path.reset();
        path.addCircle(C, C, 134, Path.Direction.CW);
        c.clipPath(path);
        if (n.known) {
            if (day) {
                fill.setShader(new RadialGradient(x, y, 46, new int[] {0x90FFE7A8, 0x00FFE7A8}, null, Shader.TileMode.CLAMP));
                c.drawCircle(x, y, 46, fill);
                fill.setShader(null);
                fill.setColor(mix(0xFFFFE28A, 0xFFFFB066, dusk));
                c.drawCircle(x, y, 17, fill);
            } else {
                phase(c, x, y, 15, n.moonAge, 0xFFF0ECDD, 0xFF2A3150);
            }
        }
        c.restore();
        // The ridges, nearer ones darker, cut to the round face.
        ridge(c, mix(0xFF1B2140, 0xFF5E6F86, up), 168, 178, 150, 172, 146, 166, 158, 174);
        ridge(c, mix(0xFF0E1328, 0xFF37424F, up), 196, 184, 192, 170, 190, 182, 194, 186);
        ridge(c, 0xFF0A0A0A, 208, 204, 206, 202, 205, 207, 203, 208);
        label(c, n.known ? n.time : "--:--", C, 232, 50, U.face(U.W_BOOK), 0xFFF2F2F2);
        ring(c, 139, 13, 0xFF0A0A0A);
        ring(c, 143, 1.2f, 0xFF242424);
    }

    /** A line of hills across the face at the given heights, filled down to the rim. */
    private void ridge(Canvas c, int color, float... ys) {
        path.reset();
        float step = 268f / (ys.length - 1);
        double r = 134;
        float x0 = 16;
        path.moveTo(x0, ys[0]);
        for (int i = 1; i < ys.length; i++) path.lineTo(x0 + i * step, ys[i]);
        path.lineTo(284, 284);
        path.lineTo(16, 284);
        path.close();
        Path rim = new Path();
        rim.addCircle(C, C, (float) r, Path.Direction.CW);
        c.save();
        c.clipPath(rim);
        fill.setColor(color);
        c.drawPath(path, fill);
        c.restore();
    }

    private void words(Canvas c, Now n) {
        if (!n.known) {
            label(c, "—", C, C, 60, U.face(U.W_LIGHT), 0xFF8E8E8E);
            return;
        }
        int five = n.m / 5;
        int hour = (n.h + (five >= 8 ? 1 : 0)) % 12;
        label(c, "الساعة", C, 66, 25, U.face(U.W_BOOK), 0xFF8E8E8E);
        String h = HOURS[hour];
        fit(c, h, C, 124, 62, 276, U.face(U.W_MEDIUM), 0xFFF2F2F2);
        fit(c, PARTS[five], C, 194, 50, 270, U.face(U.W_LIGHT), U.ACCENT);
        // The minutes between two fives.
        for (int i = 0; i < 4; i++) {
            fill.setColor(i < n.m % 5 ? 0xFFF2F2F2 : 0xFF2A2A2A);
            c.drawCircle(C + 27 - i * 18, 250, 4, fill);
        }
        label(c, n.period, C, 276, 17, U.face(U.W_REGULAR), 0xFF8E8E8E);
    }

    /** From the lower left round to the lower right, as in a car: minutes 0 to 60. */
    private static float gaugeDeg(float minute) {
        return -135 + minute * 4.5f;
    }

    private void gauge(Canvas c, Now n) {
        fill.setShader(new RadialGradient(C, C, 146, new int[] {0xFF1B1D21, 0xFF0C0D0F, 0xFF050505}, new float[] {0f, 0.72f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(C, C, 146, fill);
        fill.setShader(null);
        ring(c, 146, 2.4f, 0xFF34373D);
        oval.set(C - 130, C - 130, C + 130, C + 130);
        line.setStrokeWidth(5);
        line.setStrokeCap(Paint.Cap.BUTT);
        line.setColor(0xFF2C2F35);
        c.drawArc(oval, gaugeDeg(0) - 90, 225, false, line);
        line.setColor(0xFFD9402E);
        c.drawArc(oval, gaugeDeg(50) - 90, 45, false, line);
        for (int m = 0; m <= 60; m++) {
            boolean big = m % 10 == 0;
            boolean mid = m % 5 == 0;
            radial(c, gaugeDeg(m), big ? 108 : mid ? 114 : 119, 126, big ? 4 : mid ? 2.4f : 1.3f, m >= 50 ? 0xFFFF6A55 : big ? 0xFFF2F2F2 : 0xFF7D828B);
        }
        for (int m = 0; m <= 60; m += 10) around(c, String.valueOf(m), gaugeDeg(m), 92, 19, U.face(U.W_MEDIUM), m >= 50 ? 0xFFFF6A55 : 0xFFCDD1D8);
        label(c, n.known ? String.valueOf(n.h == 0 ? 12 : n.h) : "-", C, 236, 62, U.face(U.W_MEDIUM), 0xFFF2F2F2);
        if (n.known) label(c, n.period, C, 277, 16, U.face(U.W_REGULAR), 0xFF8E8E8E);
    }

    private void gaugeHand(Canvas c, Now n) {
        float deg = gaugeDeg(n.m + (n.seconds ? n.s / 60f : 0));
        polygon(c, deg, 0x55000000, 153, 36, 158, 158, 146, 158);
        polygon(c, deg, U.ACCENT, 150, 32, 154.5f, 160, 145.5f, 160);
        circle(c, 20, 0xFF24272C);
        ring(c, 20, 1.5f, 0xFF4A4E56);
        circle(c, 6, 0xFF0A0A0A);
    }

    private void chrono(Canvas c, Now n) {
        sunburst(c, 146, 0xFF2C5F93, 0xFF122B47, 0xFF1D4470);
        ring(c, 145, 3.5f, 0xFFB9C3CE);
        ring(c, 141.5f, 1.2f, 0xFF0B1C30);
        for (int i = 0; i < 60; i++) radial(c, i * 6, i % 5 == 0 ? 124 : 130, 137, i % 5 == 0 ? 2.6f : 1.1f, 0xFFDDE5EE);
        for (int i = 0; i < 12; i++) {
            if (i == 3 || i == 6 || i == 9) continue;
            if (i == 0) {
                radialAt(c, 143.5f, 34, 58, 6, 0xFFF4F6F8);
                radialAt(c, 156.5f, 34, 58, 6, 0xFFF4F6F8);
            } else {
                radial(c, i * 30, 92, 116, 7, 0xFFF4F6F8);
            }
        }
        sub(c, 92, 150, 36);
        for (int i = 0; i < 12; i++) subTick(c, 92, 150, i * 30, 27, 32, i % 3 == 0 ? 2 : 1, 0xFFDDE5EE);
        sub(c, 208, 150, 36);
        for (int i = 0; i < 8; i++) subTick(c, 208, 150, i * 45, 27, 32, i % 2 == 0 ? 2 : 1, 0xFFDDE5EE);
        label(c, "24", 208, 130, 11, U.face(U.W_MEDIUM), 0xFFDDE5EE);
        label(c, "12", 208, 171, 11, U.face(U.W_MEDIUM), 0xFFDDE5EE);
        sub(c, C, 212, 36);
        if (n.known) {
            subHand(c, 208, 150, 26, (n.h24 + n.m / 60f) * 15, 0xFFF4F6F8);
            fit(c, n.weekday, C, 201, 13, 58, U.face(U.W_REGULAR), 0xFFDDE5EE);
            label(c, String.valueOf(n.day), C, 221, 24, U.face(U.W_MEDIUM), 0xFFFFFFFF);
        }
    }

    private void radialAt(Canvas c, float x, float y1, float y2, float w, int color) {
        line(c, x, y1, x, y2, w, color, Paint.Cap.BUTT);
    }

    private void sub(Canvas c, float x, float y, float r) {
        fill.setShader(new RadialGradient(x, y, r, new int[] {0xFF0E2238, 0xFF0A1828}, null, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, r, fill);
        fill.setShader(null);
        line.setStrokeWidth(1.4f);
        line.setColor(0xFF7E93AB);
        c.drawCircle(x, y, r, line);
    }

    private void subTick(Canvas c, float x, float y, float deg, float r1, float r2, float w, int color) {
        double a = Math.toRadians(deg);
        float sn = (float) Math.sin(a);
        float cs = (float) Math.cos(a);
        line(c, x + r1 * sn, y - r1 * cs, x + r2 * sn, y - r2 * cs, w, color, Paint.Cap.BUTT);
    }

    private void subHand(Canvas c, float x, float y, float len, float deg, int color) {
        subTick(c, x, y, deg, -8, len, 2.2f, color);
        fill.setColor(color);
        c.drawCircle(x, y, 3.4f, fill);
    }

    private void emerald(Canvas c, Now n) {
        circle(c, 147, 0xFF8F9A95);
        ring(c, 146, 2, 0xFFDDE4E0);
        sunburst(c, 141, 0xFF2E9A71, 0xFF0A2E22, 0xFF14543C);
        ticks(c, 134, 128, 60, 5, 1.2f, 0xFFBFD8CC, Paint.Cap.BUTT);
        for (int i = 0; i < 12; i++) {
            if (i == 3) continue;
            c.save();
            c.rotate(i * 30, C, C);
            float w = i == 0 ? 11 : 6.5f;
            fill.setColor(0xFFF3F5F4);
            c.drawRect(C - w / 2, 22, C, 50, fill);
            fill.setColor(0xFFA7B3AD);
            c.drawRect(C, 22, C + w / 2, 50, fill);
            c.restore();
        }
        fill.setColor(0xFFF3F5F4);
        oval.set(227, 134, 267, 166);
        c.drawRoundRect(oval, 4, 4, fill);
        fill.setColor(0xFF111815);
        oval.set(229.5f, 136.5f, 264.5f, 163.5f);
        c.drawRoundRect(oval, 3, 3, fill);
        if (n.known) label(c, String.valueOf(n.day), 247, C, 21, U.face(U.W_MEDIUM), 0xFFF3F5F4);
    }

    /** An eight-pointed star of two squares, laid over and over, as on old doors and ceilings. */
    private void star(Canvas c) {
        int gold = 0xFFC9A45A;
        int dim = 0xFF5A4A2A;
        fill.setShader(new RadialGradient(C, C, 146, new int[] {0xFF17212B, 0xFF0B0F14}, null, Shader.TileMode.CLAMP));
        c.drawCircle(C, C, 146, fill);
        fill.setShader(null);
        ring(c, 145, 2.4f, gold);
        ring(c, 128, 1f, dim);
        for (int k = 0; k < 4; k++) {
            polyline(c, k * 22.5f + 22.5f, 92, 4, 1f, dim);
        }
        for (int k = 0; k < 2; k++) polyline(c, k * 45, 92, 4, 1.8f, gold);
        for (int k = 0; k < 2; k++) polyline(c, k * 45, 50, 4, 1.2f, 0xFF8A7040);
        for (int i = 0; i < 8; i++) radial(c, i * 45 + 22.5f, 38, 70, 1f, dim);
        for (int i = 0; i < 60; i++) if (i % 5 != 0) dot(c, 139, i * 6, 1f, 0xFF7A6540);
        for (int hr = 1; hr <= 12; hr++) {
            boolean main = hr % 3 == 0;
            around(c, ARABIC_DIGITS[hr - 1], hr * 30, 111, main ? 27 : 21, U.face(main ? U.W_MEDIUM : U.W_BOOK), main ? 0xFFF1E2BC : 0xFFB89E68);
        }
    }

    /** A regular polygon round the centre, outlined. */
    private void polyline(Canvas c, float deg, float r, int sides, float w, int color) {
        path.reset();
        for (int i = 0; i < sides; i++) {
            double a = Math.toRadians(deg + i * 360.0 / sides);
            float x = C + r * (float) Math.sin(a);
            float y = C - r * (float) Math.cos(a);
            if (i == 0) path.moveTo(x, y);
            else path.lineTo(x, y);
        }
        path.close();
        line.setStrokeWidth(w);
        line.setColor(color);
        line.setStrokeCap(Paint.Cap.BUTT);
        c.drawPath(path, line);
    }

    private void flip(Canvas c, Now n) {
        card(c, 8, n.known ? n.hh : "--");
        card(c, 154, n.known ? n.mm : "--");
        for (int i = 0; i < 6; i++) bar(c, 63 + i * 30, 256, 24, 5, 1f, 0xFF1E1E1E);
        if (n.known) label(c, n.period, C, 284, 17, U.face(U.W_REGULAR), 0xFF8E8E8E);
    }

    private void card(Canvas c, float x, String s) {
        float top = 58;
        float h = 178;
        float w = 138;
        fill.setShader(new LinearGradient(0, top, 0, top + h, new int[] {0xFF26282C, 0xFF1C1E21, 0xFF141518, 0xFF1A1B1F},
                new float[] {0f, 0.495f, 0.505f, 1f}, Shader.TileMode.CLAMP));
        oval.set(x, top, x + w, top + h);
        c.drawRoundRect(oval, 16, 16, fill);
        fill.setShader(null);
        line.setStrokeWidth(1);
        line.setColor(0xFF303338);
        c.drawRoundRect(oval, 16, 16, line);
        fit(c, s, x + w / 2, top + h / 2, 112, w - 14, U.face(U.W_MEDIUM), 0xFFF2F2F2);
        // The fold, and the two pins it turns on.
        line(c, x, top + h / 2, x + w, top + h / 2, 2.4f, 0xFF050505, Paint.Cap.BUTT);
        fill.setColor(0xFF050505);
        c.drawRect(x, top + h / 2 - 9, x + 5, top + h / 2 + 9, fill);
        c.drawRect(x + w - 5, top + h / 2 - 9, x + w, top + h / 2 + 9, fill);
    }

    private void dots(Canvas c, Now n) {
        for (int row = 0; row < 2; row++) {
            for (int k = 0; k < 2; k++) {
                String s = row == 0 ? n.hh : n.mm;
                int d = n.known && s.length() == 2 ? s.charAt(k) - '0' : -1;
                for (int y = 0; y < 7; y++) {
                    for (int x = 0; x < 5; x++) {
                        boolean on = d >= 0 && d < 10 && (MATRIX[d][y] >> (4 - x) & 1) == 1;
                        fill.setColor(on ? row == 0 ? 0xFFF2F2F2 : U.ACCENT : 0xFF1A1A1C);
                        c.drawCircle(44 + k * 116 + x * 19.2f, 16 + row * 136 + y * 17.6f, on ? 7.6f : 5.8f, fill);
                    }
                }
            }
        }
        for (int i = 0; i < 60; i++) {
            fill.setColor(0xFF1F1F21);
            c.drawCircle(30 + i % 30 * 8.28f, i < 30 ? 283 : 291, 1.6f, fill);
        }
    }

    /** Two tapes behind a window, the hours and the minutes, as in a cockpit. */
    private void tape(Canvas c, Now n) {
        square(c);
        Path in = new Path();
        oval.set(16, 16, 284, 284);
        in.addRoundRect(oval, 46, 46, Path.Direction.CW);
        c.save();
        c.clipPath(in);
        fill.setColor(0xFF111214);
        c.drawRect(16, 16, 146, 284, fill);
        c.drawRect(154, 16, 284, 284, fill);
        if (n.known) {
            for (int k = -2; k <= 2; k++) {
                float y = C + k * 72;
                int v = ((n.h + k) % 12 + 12) % 12;
                if (k != 0) label(c, String.valueOf(v == 0 ? 12 : v), 88, y, 46, U.face(U.W_LIGHT), 0xFF6E7178);
                for (int q = 0; q < 4; q++) line(c, 16, y + q * 18, q == 0 ? 34 : 26, y + q * 18, q == 0 ? 3 : 1.6f, q == 0 ? 0xFF8A8E96 : 0xFF4A4D54, Paint.Cap.BUTT);
            }
            for (int k = -14; k <= 14; k++) {
                int m = n.m + k;
                float y = C + k * 11.5f;
                boolean ten = ((m % 60) + 60) % 5 == 0;
                line(c, ten ? 262 : 272, y, 284, y, ten ? 3 : 1.4f, ten ? 0xFF8A8E96 : 0xFF4A4D54, Paint.Cap.BUTT);
                if (ten && Math.abs(k) > 3) label(c, String.format(java.util.Locale.US, "%02d", ((m % 60) + 60) % 60), 220, y, 30, U.face(U.W_LIGHT), 0xFF6E7178);
            }
        }
        // Fading out above and below.
        fill.setShader(new LinearGradient(0, 16, 0, 284, new int[] {0xF00B0B0B, 0x000B0B0B, 0x000B0B0B, 0xF00B0B0B}, new float[] {0f, 0.32f, 0.68f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(16, 16, 284, 284, fill);
        fill.setShader(null);
        c.restore();
        window(c, 42, n.known ? String.valueOf(n.h == 0 ? 12 : n.h) : "-");
        window(c, 166, n.known ? n.mm : "--");
        fill.setColor(U.ACCENT);
        c.drawCircle(C, 140, 3.4f, fill);
        c.drawCircle(C, 160, 3.4f, fill);
    }

    private void window(Canvas c, float x, String s) {
        fill.setColor(0xFF0B0B0B);
        oval.set(x, 116, x + 92, 184);
        c.drawRoundRect(oval, 13, 13, fill);
        line.setStrokeWidth(2);
        line.setColor(U.ACCENT);
        c.drawRoundRect(oval, 13, 13, line);
        label(c, s, x + 46, C, 54, U.face(U.W_MEDIUM), 0xFFF2F2F2);
    }

    private void orbit(Canvas c) {
        fill.setShader(new RadialGradient(C, C, 146, new int[] {0xFF15182A, 0xFF08090F}, null, Shader.TileMode.CLAMP));
        c.drawCircle(C, C, 146, fill);
        fill.setShader(null);
        ring(c, 146, 1.4f, 0xFF23263A);
        int[][] stars = {{66, 96}, {104, 48}, {212, 58}, {246, 118}, {238, 196}, {188, 250}, {92, 238}, {50, 176}, {126, 96}, {190, 118}, {112, 192}, {196, 196}};
        for (int[] s : stars) {
            fill.setColor(0x66FFFFFF);
            c.drawCircle(s[0], s[1], 1.1f, fill);
        }
        ring(c, 116, 1.2f, 0xFF343A58);
        ring(c, 70, 1.2f, 0xFF343A58);
        for (int i = 0; i < 12; i++) {
            dot(c, 116, i * 30, i % 3 == 0 ? 2.6f : 1.6f, 0xFF7E88B8);
            dot(c, 70, i * 30, i % 3 == 0 ? 2.2f : 1.3f, 0xFF7E88B8);
        }
        for (int i = 0; i < 4; i++) around(c, String.valueOf(i == 0 ? 12 : i * 3), i * 90, 136, 15, U.face(U.W_REGULAR), 0xFF9AA3CC);
        fill.setShader(new RadialGradient(C, C, 40, new int[] {0xFFFFE9B0, 0xFFF0A23C, 0x00F0A23C}, new float[] {0f, 0.42f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(C, C, 40, fill);
        fill.setShader(null);
    }

    private void orbitBodies(Canvas c, Now n) {
        float hd = n.hourDeg();
        float md = n.minDeg();
        planet(c, 70, hd, 14, 0xFFE8D2B0, 0xFF7A5638, true);
        planet(c, 116, md, 11, 0xFFA9D4FF, 0xFF1F4E86, false);
        if (n.seconds) {
            double a = Math.toRadians(md);
            float x = C + 116 * (float) Math.sin(a);
            float y = C - 116 * (float) Math.cos(a);
            double b = Math.toRadians(n.secDeg());
            fill.setColor(0xFFF2F2F2);
            c.drawCircle(x + 19 * (float) Math.sin(b), y - 19 * (float) Math.cos(b), 2.6f, fill);
        }
    }

    private void planet(Canvas c, float r, float deg, float size, int bright, int dark, boolean ringed) {
        double a = Math.toRadians(deg);
        float x = C + r * (float) Math.sin(a);
        float y = C - r * (float) Math.cos(a);
        // Lit from the sun in the middle.
        fill.setShader(new RadialGradient(x - size * 0.5f * (float) Math.sin(a), y + size * 0.5f * (float) Math.cos(a), size * 1.5f,
                new int[] {bright, dark}, null, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, size, fill);
        fill.setShader(null);
        if (ringed) {
            c.save();
            c.rotate(-24, x, y);
            line.setStrokeWidth(2.2f);
            line.setColor(0xFFD8B98C);
            oval.set(x - size * 1.75f, y - size * 0.5f, x + size * 1.75f, y + size * 0.5f);
            c.drawArc(oval, -10, 200, false, line);
            c.restore();
        }
    }

    private void neon(Canvas c, Now n) {
        circle(c, 148, 0xFF07070A);
        ring(c, 132, 3, 0xFF1C1C22);
        String s = n.known ? n.time : "--:--";
        Typeface tf = U.face(U.W_LIGHT);
        int blue = 0x005CC8FF;
        // The glow: the same strokes, wider and fainter.
        text.setTypeface(tf);
        text.setTextSize(84);
        Paint.FontMetrics fm = text.getFontMetrics();
        float y = 146 - (fm.ascent + fm.descent) / 2f;
        text.setStyle(Paint.Style.STROKE);
        for (int k = 4; k >= 1; k--) {
            text.setStrokeWidth(k * 4.5f);
            text.setColor(blue | (k == 1 ? 0x70000000 : k == 2 ? 0x34000000 : k == 3 ? 0x1C000000 : 0x0E000000));
            c.drawText(s, C, y, text);
        }
        text.setStyle(Paint.Style.FILL);
        text.setColor(0xFFE9F8FF);
        c.drawText(s, C, y, text);
        if (n.known) label(c, n.period, C, 206, 24, U.face(U.W_BOOK), 0xFF5CC8FF);
    }

    private void moon(Canvas c, Now n) {
        fill.setShader(new RadialGradient(C, 110, 190, new int[] {0xFF1D2A57, 0xFF0B1226, 0xFF070A16}, new float[] {0f, 0.7f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(C, C, 146, fill);
        fill.setShader(null);
        ring(c, 145, 2.2f, 0xFF8D95AE);
        ticks(c, 136, 130, 60, 5, 1f, 0xFF6B7494, Paint.Cap.BUTT);
        for (int i = 0; i < 12; i++) if (i != 6) radial(c, i * 30, 112, 134, i % 3 == 0 ? 4 : 2.2f, 0xFFE9ECF5);
        int[][] stars = {{96, 92}, {200, 86}, {120, 120}, {184, 126}, {84, 140}, {218, 142}, {108, 70}, {192, 62}};
        for (int[] s : stars) {
            fill.setColor(0x80F1D58A);
            c.drawCircle(s[0], s[1], 1.3f, fill);
        }
        fill.setColor(0xFF060914);
        c.drawCircle(C, 214, 42, fill);
        line.setStrokeWidth(1.6f);
        line.setColor(0xFF8D95AE);
        c.drawCircle(C, 214, 42, line);
        phase(c, C, 214, 34, n.known ? n.moonAge : 0, 0xFFF1E3BC, 0xFF1A2240);
    }

    /** The moon as it looks at this age (days since the new moon), its lit side growing from the right. */
    private void phase(Canvas c, float x, float y, float r, float age, int bright, int dark) {
        fill.setColor(dark);
        c.drawCircle(x, y, r, fill);
        float turn = age / 29.53f;
        // Half of the disc is always lit; the edge between light and dark is half an ellipse.
        boolean growing = turn < 0.5f;
        float k = (float) Math.cos(turn * 2 * Math.PI);
        path.reset();
        oval.set(x - r, y - r, x + r, y + r);
        path.arcTo(oval, -90, growing ? 180 : -180, true);
        float w = Math.abs(k) * r;
        oval.set(x - w, y - r, x + w, y + r);
        boolean crescent = k > 0;
        path.arcTo(oval, 90, crescent == growing ? -180 : 180, false);
        path.close();
        fill.setColor(bright);
        c.drawPath(path, fill);
    }

    // ---------------------------------------------------------------- drawing helpers (300-unit square)

    /** A dial that shines like brushed metal: light and dark in turn round the centre. */
    private void sunburst(Canvas c, float r, int bright, int dark, int mid) {
        fill.setShader(new SweepGradient(C, C, new int[] {mid, bright, mid, dark, mid, bright, mid, dark, mid},
                new float[] {0f, 0.1f, 0.22f, 0.36f, 0.5f, 0.6f, 0.72f, 0.86f, 1f}));
        c.drawCircle(C, C, r, fill);
        fill.setShader(new RadialGradient(C, C, r, new int[] {0x00000000, 0x14000000, 0x90000000}, new float[] {0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(C, C, r, fill);
        fill.setShader(null);
    }

    /** A polished metal ring round the face. */
    private void chrome(Canvas c, float night) {
        fill.setShader(new LinearGradient(0, 0, 300, 300,
                new int[]{0xFFFBFBFB, 0xFF9C9C9C, 0xFFF2F2F2, 0xFF6E6E6E, 0xFFDADADA},
                new float[]{0f, 0.28f, 0.5f, 0.74f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(C, C, 148, fill);
        fill.setShader(null);
        if (night > 0.01f) {
            fill.setColor(Color.argb(Math.round(night * 170), 0, 0, 0));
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

    private void bar(Canvas c, float x, float y, float w, float h, float part, int color) {
        if (part <= 0.01f) return;
        fill.setColor(color);
        oval.set(x, y, x + Math.max(h, w * part), y + h);
        c.drawRoundRect(oval, h / 2, h / 2, fill);
    }

    /** 12, 3, 6 and 9 at a distance from the centre. */
    private void quarters(Canvas c, float r, float size, Typeface tf, int color) {
        label(c, "12", C, C - r, size, tf, color);
        label(c, "3", C + r, C, size, tf, color);
        label(c, "6", C, C + r, size, tf, color);
        label(c, "9", C - r, C, size, tf, color);
    }

    private void around(Canvas c, String s, float deg, float r, float size, Typeface tf, int color) {
        double a = Math.toRadians(deg);
        label(c, s, C + r * (float) Math.sin(a), C - r * (float) Math.cos(a), size, tf, color);
    }

    /** A mark along the inside of the square face, pointing at the centre. */
    private void squareTick(Canvas c, float deg, float len, float width, int color) {
        double a = Math.toRadians(deg);
        float sn = (float) Math.sin(a);
        float cs = (float) -Math.cos(a);
        float k = 128f / Math.max(Math.abs(sn), Math.abs(cs));
        float x1 = C + k * sn;
        float y1 = C + k * cs;
        line(c, x1, y1, x1 - len * sn, y1 - len * cs, width, color, Paint.Cap.ROUND);
    }

    private void radial(Canvas c, float deg, float r1, float r2, float width, int color) {
        double a = Math.toRadians(deg);
        float sx = (float) Math.sin(a);
        float cy = (float) Math.cos(a);
        line(c, C + r1 * sx, C - r1 * cy, C + r2 * sx, C - r2 * cy, width, color, Paint.Cap.BUTT);
    }

    static int mix(int a, int b, float t) {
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

    private void arc(Canvas c, float r, float width, float fraction, int color) {
        float sweep = Math.max(0.5f, Math.min(360f, fraction * 360f));
        line.setStrokeWidth(width);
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
        for (int i = 0; i < count; i++) {
            if (skipEvery > 0 && i % skipEvery == 0) continue;
            double a = Math.toRadians(i * 360.0 / count);
            float sx = (float) Math.sin(a);
            float cy = (float) Math.cos(a);
            line(c, C + r1 * sx, C - r1 * cy, C + r2 * sx, C - r2 * cy, width, color, cap);
        }
    }

    /** A hand drawn pointing at 12 from y1 (tail) to y2 (tip), turned to {@code deg}. */
    private void lineHand(Canvas c, float deg, float y1, float y2, float width, int color) {
        c.save();
        c.rotate(deg, C, C);
        line(c, C, y1, C, y2, width, color, Paint.Cap.ROUND);
        c.restore();
    }

    /** A pointed hand with a ridge along it: one side in the light, the other in the shade. */
    private void facet(Canvas c, float deg, float tip, float tail, float half, int bright, int dark) {
        polygon(c, deg, bright, C, tip, C + half, C, C, tail, C - half, C);
        polygon(c, deg, dark, C, tip, C, tail, C - half, C);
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

    /** A label made smaller when it would be wider than there is room. */
    private void fit(Canvas c, String s, float x, float y, float size, float room, Typeface tf, int color) {
        text.setTypeface(tf);
        text.setTextSize(size);
        float w = text.measureText(s);
        label(c, s, x, y, w > room ? size * room / w : size, tf, color);
    }
}
