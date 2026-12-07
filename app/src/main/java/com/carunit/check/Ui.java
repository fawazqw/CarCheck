package com.carunit.check;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Colours, sizes and small view factories. Sizes are in "units" relative to the real screen. */
final class Ui {
    static final int BG = 0xFF000000;
    static final int SURFACE = 0xFF0D0D0F;
    static final int SURFACE2 = 0xFF17171A;
    static final int BORDER = 0xFF232327;
    static final int TEXT = 0xFFEDEDED;
    static final int TEXT2 = 0xFFB4B4B4;
    static final int TEXT3 = 0xFF8C8C8C;
    static final int ACCENT = 0xFFD9A24A;
    static final int GOOD = 0xFF4CB782;
    static final int WARN = 0xFFD9A24A;
    static final int BAD = 0xFFE5684A;

    static final Typeface REGULAR = Typeface.create("sans-serif", Typeface.NORMAL);
    static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    static final Typeface BOLD = Typeface.create("sans-serif", Typeface.BOLD);
    static final Typeface LIGHT = Typeface.create("sans-serif-light", Typeface.NORMAL);

    static final int W_REGULAR = 0;
    static final int W_BOLD = 1;
    static final int W_MEDIUM = 2;
    static final int W_LIGHT = 3;

    /** Pixels per design unit. The layout is designed for a 1280 x 480 unit canvas. */
    static float unit = 1.5f;

    private Ui() {}

    static void init(Activity a) {
        try {
            DisplayMetrics dm = new DisplayMetrics();
            a.getWindowManager().getDefaultDisplay().getRealMetrics(dm);
            float w = Math.max(dm.widthPixels, dm.heightPixels);
            float h = Math.min(dm.widthPixels, dm.heightPixels);
            float f = Math.min(w / 1280f, h / 480f);
            if (f < 0.7f) f = 0.7f;
            if (f > 3f) f = 3f;
            unit = f;
        } catch (Throwable t) {
            unit = a.getResources().getDisplayMetrics().density;
        }
    }

    static int u(float v) {
        return Math.round(v * unit);
    }

    static int line() {
        return Math.max(1, u(1));
    }

    static TextView text(Context c, CharSequence s, float size, int color, int weight) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, u(size));
        t.setTextColor(color);
        switch (weight) {
            case W_BOLD: t.setTypeface(BOLD); break;
            case W_MEDIUM: t.setTypeface(MEDIUM); break;
            case W_LIGHT: t.setTypeface(LIGHT); break;
            default: t.setTypeface(REGULAR); break;
        }
        return t;
    }

    static GradientDrawable box(int fill, int stroke, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        if (stroke != 0) g.setStroke(line(), stroke);
        g.setCornerRadius(u(radius));
        return g;
    }

    static Drawable pressable(int fill, int stroke, float radius) {
        return new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), box(fill, stroke, radius), null);
    }

    static TextView button(Context c, String label, boolean primary, View.OnClickListener l) {
        TextView b = text(c, label, 18, primary ? 0xFF111111 : TEXT, W_BOLD);
        b.setGravity(Gravity.CENTER);
        b.setSingleLine(true);
        b.setPadding(u(22), 0, u(22), 0);
        b.setMinHeight(u(50));
        b.setMinimumHeight(u(50));
        b.setBackground(pressable(primary ? ACCENT : SURFACE2, primary ? 0 : BORDER, 25));
        b.setClickable(true);
        b.setFocusable(true);
        b.setOnClickListener(l);
        return b;
    }

    static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setBaselineAligned(false);
        return l;
    }

    static LinearLayout col(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static LinearLayout card(Context c) {
        LinearLayout l = col(c);
        l.setBackground(box(SURFACE, BORDER, 22));
        l.setPadding(u(22), u(18), u(22), u(18));
        return l;
    }

    static LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    static LinearLayout.LayoutParams wrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    static LinearLayout.LayoutParams weight(float w) {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w);
    }

    static LinearLayout.LayoutParams margins(LinearLayout.LayoutParams p, float start, float top, float end, float bottom) {
        p.setMarginStart(u(start));
        p.topMargin = u(top);
        p.setMarginEnd(u(end));
        p.bottomMargin = u(bottom);
        return p;
    }

    static int levelColor(int level) {
        switch (level) {
            case Model.OK: return GOOD;
            case Model.WARN: return WARN;
            case Model.BAD: return BAD;
            default: return TEXT3;
        }
    }

    static View dot(Context c, int color, float size) {
        View v = new View(c);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        v.setBackground(g);
        v.setLayoutParams(new LinearLayout.LayoutParams(u(size), u(size)));
        return v;
    }

    static View hline(Context c) {
        View v = new View(c);
        v.setBackgroundColor(BORDER);
        return v;
    }

    /** Section title used on every page. */
    static TextView section(Context c, String s) {
        TextView t = text(c, s, 20, TEXT, W_BOLD);
        t.setPadding(0, u(14), 0, u(10));
        return t;
    }

    static String num(String fmt, Object... args) {
        return String.format(Locale.US, fmt, args);
    }

    static String bytes(long b) {
        if (b < 0) return "؟";
        double gb = b / (1024.0 * 1024.0 * 1024.0);
        if (gb >= 1) return num(gb >= 10 ? "%.0f GB" : "%.1f GB", gb);
        double mb = b / (1024.0 * 1024.0);
        return num("%.0f MB", mb);
    }

    static String dur(long ms) {
        long min = ms / 60000L;
        if (min < 1) return "أقل من دقيقة";
        if (min < 60) return min + " دقيقة";
        long h = min / 60;
        long m = min % 60;
        if (h < 24) return m == 0 ? h + " ساعة" : h + " ساعة و" + m + " د";
        long d = h / 24;
        long hh = h % 24;
        return hh == 0 ? d + " يوم" : d + " يوم و" + hh + " ساعة";
    }

    static String ago(long whenMs, long nowMs) {
        if (whenMs <= 0) return "ما انفتح أبداً";
        long d = nowMs - whenMs;
        if (d < 0) d = 0;
        return "قبل " + dur(d);
    }

    static String clock(long ms) {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date(ms));
    }
}
