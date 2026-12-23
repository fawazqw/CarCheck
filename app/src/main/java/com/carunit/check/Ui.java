package com.carunit.check;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.carunit.shared.U;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** The shared look, with what only this app's pages need. */
final class Ui extends U {
    static final int WARN = 0xFFF5B83D;
    static final int BAD = 0xFFFF5A4F;

    static int line() {
        return Math.max(1, u(1));
    }

    static Drawable pressable(int fill, int stroke, float radius) {
        return press(fill, stroke, radius);
    }

    static LinearLayout card(Context c) {
        LinearLayout l = col(c);
        l.setBackground(box(SURFACE, BORDER, 22));
        l.setPadding(u(22), u(18), u(22), u(18));
        return l;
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
