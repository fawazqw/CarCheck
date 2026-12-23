package com.carunit.shared;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/** Colours, fonts and sizes. Sizes are design units on a 1280 x 480 canvas, scaled to the real screen. */
public class U {
    public static final int BG = 0xFF000000;
    public static final int SURFACE = 0xFF0A0A0A;
    public static final int SURFACE2 = 0xFF141414;
    public static final int BORDER = 0xFF1F1F1F;
    public static final int TEXT = 0xFFF2F2F2;
    public static final int TEXT2 = 0xFFA3A3A3;
    public static final int TEXT3 = 0xFF8E8E8E;
    public static final int ICON = 0xFFD0D0D0;
    public static final int ACCENT = 0xFFE0603D;
    public static final int GOOD = 0xFF4CB782;

    public static final int W_LIGHT = 200;
    public static final int W_BOOK = 300;
    public static final int W_REGULAR = 400;
    public static final int W_MEDIUM = 500;
    public static final int W_BOLD = 600;

    public static float unit = 1.5f;
    private static boolean ready;
    private static Typeface light;
    private static Typeface book;
    private static Typeface regular;
    private static Typeface medium;
    private static Typeface bold;

    protected U() {}

    public static void init(Context c) {
        try {
            WindowManager wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
            DisplayMetrics dm = new DisplayMetrics();
            wm.getDefaultDisplay().getRealMetrics(dm);
            float w = Math.max(dm.widthPixels, dm.heightPixels);
            float h = Math.min(dm.widthPixels, dm.heightPixels);
            float f = Math.min(w / 1280f, h / 480f);
            unit = Math.max(0.7f, Math.min(3f, f));
        } catch (Throwable t) {
            unit = c.getResources().getDisplayMetrics().density;
        }
        if (!ready) {
            light = font(c, 200, Typeface.create("sans-serif-light", Typeface.NORMAL));
            book = font(c, 300, Typeface.create("sans-serif-light", Typeface.NORMAL));
            regular = font(c, 400, Typeface.create("sans-serif", Typeface.NORMAL));
            medium = font(c, 500, Typeface.create("sans-serif-medium", Typeface.NORMAL));
            bold = font(c, 600, Typeface.create("sans-serif", Typeface.BOLD));
            ready = true;
        }
    }

    /** Readex Pro is bundled as one variable font; if it is missing the system font is used. */
    private static Typeface font(Context c, int weight, Typeface fallback) {
        try {
            String[] files = c.getAssets().list("fonts");
            if (files == null) return fallback;
            for (String f : files) {
                if (f.toLowerCase(Locale.US).endsWith(".ttf")) {
                    Typeface t = new Typeface.Builder(c.getAssets(), "fonts/" + f)
                            .setFontVariationSettings("'wght' " + weight)
                            .build();
                    if (t != null) return t;
                }
            }
        } catch (Throwable ignored) {
            // fall back below
        }
        return fallback;
    }

    public static Typeface face(int weight) {
        if (weight <= 200) return light;
        if (weight <= 300) return book;
        if (weight <= 400) return regular;
        if (weight <= 500) return medium;
        return bold;
    }

    public static int u(float v) {
        return Math.round(v * unit);
    }

    /**
     * A TextView with room under the last line: Readex Pro's line box ends at 0.25 em below the
     * baseline, but the dots under letters such as ي reach 0.47 em and were cut off.
     */
    public static final class Txt extends TextView {
        private int padBottom;
        private int extra;

        public Txt(Context c) {
            super(c);
        }

        private void room() {
            int e = (int) Math.ceil(getTextSize() * 0.24f);
            if (e == extra) return;
            extra = e;
            super.setPadding(getPaddingLeft(), getPaddingTop(), getPaddingRight(), padBottom + extra);
        }

        @Override
        public void setTextSize(int unit, float size) {
            super.setTextSize(unit, size);
            room();
        }

        @Override
        public void setPadding(int l, int t, int r, int b) {
            padBottom = b;
            super.setPadding(l, t, r, b + extra);
        }

        @Override
        public void setPaddingRelative(int s, int t, int e, int b) {
            padBottom = b;
            super.setPaddingRelative(s, t, e, b + extra);
        }
    }

    public static TextView text(Context c, CharSequence s, float size, int color, int weight) {
        TextView t = new Txt(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, u(size));
        t.setTextColor(color);
        Typeface f = face(weight);
        if (f != null) t.setTypeface(f);
        t.setIncludeFontPadding(false);
        return t;
    }

    /** Sets a text only when it is another one: setting it lays the whole row out again. */
    public static void set(TextView t, CharSequence s) {
        if (!TextUtils.equals(t.getText(), s)) t.setText(s);
    }

    /** Shows or hides a view, without a new layout when nothing changed. */
    public static void show(View v, boolean on) {
        int want = on ? View.VISIBLE : View.GONE;
        if (v.getVisibility() != want) v.setVisibility(want);
    }

    public static GradientDrawable box(int fill, int stroke, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        if (stroke != 0) g.setStroke(Math.max(1, u(1)), stroke);
        g.setCornerRadius(u(radius));
        return g;
    }

    public static Drawable press(int fill, int stroke, float radius) {
        return new RippleDrawable(ColorStateList.valueOf(0x30FFFFFF), box(fill, stroke, radius), box(0xFFFFFFFF, 0, radius));
    }

    public static TextView button(Context c, String label, boolean primary, View.OnClickListener l) {
        TextView b = text(c, label, 17, primary ? 0xFF0A0A0A : TEXT, primary ? W_BOLD : W_MEDIUM);
        b.setGravity(Gravity.CENTER);
        b.setSingleLine(true);
        b.setPadding(u(20), 0, u(20), 0);
        b.setMinHeight(u(46));
        b.setMinimumHeight(u(46));
        b.setBackground(press(primary ? ACCENT : SURFACE2, primary ? 0 : BORDER, 23));
        b.setClickable(true);
        b.setFocusable(true);
        b.setOnClickListener(l);
        return b;
    }

    public static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setBaselineAligned(false);
        return l;
    }

    public static LinearLayout col(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    public static LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    public static LinearLayout.LayoutParams wrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    public static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    public static LinearLayout.LayoutParams weight(float w) {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w);
    }

    public static LinearLayout.LayoutParams m(LinearLayout.LayoutParams p, float start, float top, float end, float bottom) {
        p.setMarginStart(u(start));
        p.topMargin = u(top);
        p.setMarginEnd(u(end));
        p.bottomMargin = u(bottom);
        return p;
    }

    public static String num(String fmt, Object... args) {
        return String.format(Locale.US, fmt, args);
    }
}
