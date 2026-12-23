package com.carunit.cams;

import com.carunit.shared.Bar;
import com.carunit.shared.LimitSign;
import android.content.Context;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/**
 * The windows drawn over other apps: the camera bubble (ring, bar or sign shape), the
 * persistent speed sign, and the question after passing a site. Sizes follow the approved
 * design, in units of a 1280 x 480 screen, times the size chosen in the settings.
 */
final class Overlays {
    private Overlays() {}

    static final int EDGE = 0xFF2A2A2A;

    // ---------------------------------------------------------------- shared wording

    static String distNumber(int m) {
        if (m >= 1000) return String.format(Locale.US, "%.1f", m / 1000f);
        return String.valueOf(Math.max(0, Math.round(m / 10f) * 10));
    }

    static String distUnit(int m) {
        return m >= 1000 ? "كم" : "م";
    }

    static String distText(int m) {
        return distNumber(m) + " " + distUnit(m);
    }

    static String label(Site s) {
        switch (s.type) {
            case Site.BELT:
                return "موقع " + s.id + " · حزام وجوال";
            case Site.SIGNAL:
                return "موقع " + s.id + " · إشارة";
            case Site.FIXED:
                return "موقع " + s.id + " · سرعة ثابتة";
            default:
                return "موقع " + s.id + " · سرعة · " + (s.potential() ? "محتمل" : "مؤكد");
        }
    }

    static int levelColor(int level) {
        return level == Engine.BAD ? U.BAD : level == Engine.WARN ? U.WARN : U.GOOD;
    }

    static int edgeColor(int level) {
        return level == Engine.BAD ? U.BAD : level == Engine.WARN ? U.WARN : EDGE;
    }

    static String stateText(Engine.Alert a, boolean quietMaybe) {
        if (a.site.type == Site.BELT) return "اربط الحزام وخلّ الجوال";
        if (a.maybe && quietMaybe) return "موقع محتمل · بدون صوت";
        if (a.muted) return "الصوت مكتوم لهذا الموقع";
        switch (a.level) {
            case Engine.BAD:
                return "فوق سرعة الرصد";
            case Engine.WARN:
                return "فوق حد الطريق";
            default:
                return a.site.type == Site.SIGNAL ? "انتبه للإشارة" : "ضمن الحد";
        }
    }

    static String detectText(Engine.Alert a) {
        if (a.site.type == Site.BELT) return "حزام وجوال";
        if (a.detect <= 0) return "الرصد غير معروف";
        return (a.site.type == Site.SIGNAL ? "إشارة · الرصد " : "الرصد ") + a.detect;
    }

    // ---------------------------------------------------------------- sizing

    static final class Sz {
        final float s;

        Sz(float scale) {
            s = scale;
        }

        int u(float v) {
            return Math.max(1, Math.round(v * U.unit * s));
        }

        TextView text(Context c, String t, float size, int color, int weight) {
            TextView v = U.text(c, t, size, color, weight);
            v.setTextSize(TypedValue.COMPLEX_UNIT_PX, u(size));
            v.setSingleLine(true);
            return v;
        }
    }

    static void setText(TextView v, String s) {
        if (!TextUtils.equals(v.getText(), s)) v.setText(s);
    }

    // ---------------------------------------------------------------- bubble

    abstract static class Bubble {
        final LinearLayout root;
        final Sz z;
        int edge = EDGE;

        Bubble(Context c, Sz z, boolean vertical) {
            this.z = z;
            root = vertical ? U.col(c) : U.row(c);
            root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            root.setClickable(true);
            root.setContentDescription("تنبيه كاميرا");
        }

        abstract void set(Engine.Live l, Engine.Alert a, boolean quietMaybe);

        void setEdge(int color, float radius) {
            if (color == edge && root.getBackground() != null) return;
            edge = color;
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
            g.setColor(0xF20A0A0A);
            g.setStroke(Math.max(2, z.u(1.4f)), color);
            g.setCornerRadius(z.u(radius));
            root.setBackground(g);
        }

        static Bubble create(Context c, int shape, float scale) {
            Sz z = new Sz(scale);
            if (shape == Prefs.SHAPE_BAR) return new BarBubble(c, z);
            if (shape == Prefs.SHAPE_SIGN) return new SignBubble(c, z);
            return new RingBubble(c, z);
        }
    }

    /** Shape 1: details on the right, a ring that fills with the distance on the left. */
    static final class RingBubble extends Bubble {
        private final TextView label;
        private final LinearLayout speedRow;
        private final LimitSign sign;
        private final TextView speed;
        private final TextView detect;
        private final LinearLayout beltRow;
        private final TextView state;
        private final Widgets.Ring ring;
        private final TextView dist;
        private final TextView unit;
        private final Ico icon;

        RingBubble(Context c, Sz z) {
            super(c, z, false);
            root.setGravity(Gravity.CENTER_VERTICAL);
            root.setPaddingRelative(z.u(27), z.u(15), z.u(15), z.u(15));

            LinearLayout info = U.col(c);
            label = z.text(c, "", 15, U.TEXT3, U.W_REGULAR);
            label.setEllipsize(TextUtils.TruncateAt.END);
            info.addView(label, U.matchWrap());

            speedRow = U.row(c);
            speedRow.setGravity(Gravity.CENTER_VERTICAL);
            sign = new LimitSign(c, 0.1f);
            speedRow.addView(sign, U.lp(z.u(75), z.u(75)));
            LinearLayout sc = U.col(c);
            LinearLayout sv = U.row(c);
            sv.setBaselineAligned(true);
            speed = z.text(c, "", 43, U.GOOD, U.W_MEDIUM);
            sv.addView(speed, U.wrap());
            TextView kmh = z.text(c, "كم/س", 15, U.TEXT3, U.W_REGULAR);
            LinearLayout.LayoutParams kp = U.wrap();
            kp.setMarginStart(z.u(5));
            sv.addView(kmh, kp);
            sc.addView(sv, U.wrap());
            detect = z.text(c, "", 15, U.TEXT2, U.W_REGULAR);
            sc.addView(detect, U.wrap());
            LinearLayout.LayoutParams scp = U.wrap();
            scp.setMarginStart(z.u(15));
            speedRow.addView(sc, scp);
            LinearLayout.LayoutParams srp = U.matchWrap();
            srp.topMargin = z.u(8);
            info.addView(speedRow, srp);

            beltRow = U.row(c);
            beltRow.setGravity(Gravity.CENTER_VERTICAL);
            beltRow.addView(new Ico(c, Ico.BELT, U.BELT), U.lp(z.u(64), z.u(64)));
            TextView bt = z.text(c, "حزام وجوال", 22, U.TEXT, U.W_MEDIUM);
            LinearLayout.LayoutParams btp = U.wrap();
            btp.setMarginStart(z.u(12));
            beltRow.addView(bt, btp);
            info.addView(beltRow, srp);

            state = z.text(c, "", 16, U.GOOD, U.W_MEDIUM);
            LinearLayout.LayoutParams stp = U.matchWrap();
            stp.topMargin = z.u(8);
            info.addView(state, stp);
            root.addView(info, U.lp(z.u(240), ViewGroup.LayoutParams.WRAP_CONTENT));

            FrameLayout rb = new FrameLayout(c);
            ring = new Widgets.Ring(c);
            rb.addView(ring, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            LinearLayout mid = U.col(c);
            mid.setGravity(Gravity.CENTER_HORIZONTAL);
            LinearLayout dr = U.row(c);
            dr.setBaselineAligned(true);
            dist = z.text(c, "", 40, U.TEXT, U.W_MEDIUM);
            unit = z.text(c, "", 16, U.TEXT2, U.W_REGULAR);
            dr.addView(dist, U.wrap());
            LinearLayout.LayoutParams up = U.wrap();
            up.setMarginStart(z.u(4));
            dr.addView(unit, up);
            mid.addView(dr, U.wrap());
            icon = new Ico(c, Ico.CAM, U.ICON);
            LinearLayout.LayoutParams ip = U.lp(z.u(19), z.u(19));
            ip.topMargin = z.u(5);
            mid.addView(icon, ip);
            rb.addView(mid, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
            LinearLayout.LayoutParams rp = U.lp(z.u(147), z.u(147));
            rp.setMarginStart(z.u(20));
            root.addView(rb, rp);
        }

        @Override
        void set(Engine.Live l, Engine.Alert a, boolean quietMaybe) {
            boolean belt = a.site.type == Site.BELT;
            setText(label, label(a.site));
            speedRow.setVisibility(belt ? View.GONE : View.VISIBLE);
            beltRow.setVisibility(belt ? View.VISIBLE : View.GONE);
            sign.set(a.road);
            setText(speed, String.valueOf(Math.round(l.kmh)));
            speed.setTextColor(levelColor(a.level));
            setText(detect, detectText(a));
            setText(state, stateText(a, quietMaybe));
            state.setTextColor(a.maybe ? U.TEXT2 : belt ? U.TEXT2 : levelColor(a.level));
            setText(dist, distNumber(a.dist));
            setText(unit, distUnit(a.dist));
            icon.set(Ico.forType(a.site.type), U.ICON);
            ring.set(1f - a.dist / (float) Math.max(1, a.total), a.maybe ? 0xFF7A7A7A : U.typeColor(a.site.type));
            setEdge(belt || a.maybe ? EDGE : edgeColor(a.level), 93);
        }
    }

    /** Shape 2: one wide bar with the distance, the speed and a progress line. */
    static final class BarBubble extends Bubble {
        private final Ico icon;
        private final TextView dist;
        private final TextView unit;
        private final TextView label;
        private final LinearLayout speedGroup;
        private final LimitSign sign;
        private final TextView speed;
        private final TextView detect;
        private final TextView beltText;
        private final TextView state;
        private final Bar bar;

        BarBubble(Context c, Sz z) {
            super(c, z, true);
            root.setPadding(z.u(20), z.u(16), z.u(20), z.u(16));

            LinearLayout row = U.row(c);
            row.setGravity(Gravity.CENTER_VERTICAL);
            FrameLayout ic = new FrameLayout(c);
            ic.setBackground(U.box(0xFF121212, 0xFF2A2A2A, 28));
            icon = new Ico(c, Ico.CAM, U.ACCENT);
            ic.addView(icon, new FrameLayout.LayoutParams(z.u(29), z.u(29), Gravity.CENTER));
            row.addView(ic, U.lp(z.u(56), z.u(56)));

            LinearLayout mid = U.col(c);
            LinearLayout dr = U.row(c);
            dr.setBaselineAligned(true);
            dist = z.text(c, "", 48, U.TEXT, U.W_MEDIUM);
            unit = z.text(c, "", 19, U.TEXT2, U.W_REGULAR);
            dr.addView(dist, U.wrap());
            LinearLayout.LayoutParams up = U.wrap();
            up.setMarginStart(z.u(5));
            dr.addView(unit, up);
            mid.addView(dr, U.wrap());
            label = z.text(c, "", 13.3f, U.TEXT3, U.W_REGULAR);
            label.setEllipsize(TextUtils.TruncateAt.END);
            mid.addView(label, U.matchWrap());
            LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            mp.setMarginStart(z.u(16));
            row.addView(mid, mp);

            speedGroup = U.row(c);
            speedGroup.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout sc = U.col(c);
            LinearLayout sv = U.row(c);
            sv.setBaselineAligned(true);
            speed = z.text(c, "", 37, U.GOOD, U.W_MEDIUM);
            sv.addView(speed, U.wrap());
            TextView kmh = z.text(c, "كم/س", 13, U.TEXT3, U.W_REGULAR);
            LinearLayout.LayoutParams kp = U.wrap();
            kp.setMarginStart(z.u(5));
            sv.addView(kmh, kp);
            sc.addView(sv, U.wrap());
            detect = z.text(c, "", 13, U.TEXT2, U.W_REGULAR);
            sc.addView(detect, U.wrap());
            speedGroup.addView(sc, U.wrap());
            sign = new LimitSign(c, 0.1f);
            LinearLayout.LayoutParams sp = U.lp(z.u(64), z.u(64));
            sp.setMarginStart(z.u(12));
            speedGroup.addView(sign, sp);
            LinearLayout.LayoutParams gp = U.wrap();
            gp.setMarginStart(z.u(16));
            row.addView(speedGroup, gp);
            beltText = z.text(c, "اربط الحزام", 20, U.TEXT, U.W_MEDIUM);
            row.addView(beltText, gp);
            root.addView(row, U.lp(z.u(493), ViewGroup.LayoutParams.WRAP_CONTENT));

            LinearLayout r2 = U.row(c);
            r2.setGravity(Gravity.CENTER_VERTICAL);
            state = z.text(c, "", 14.7f, U.GOOD, U.W_MEDIUM);
            r2.addView(state, U.wrap());
            bar = new Bar(c);
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, z.u(6.7f), 1f);
            bp.setMarginStart(z.u(13));
            r2.addView(bar, bp);
            LinearLayout.LayoutParams r2p = U.lp(z.u(493), ViewGroup.LayoutParams.WRAP_CONTENT);
            r2p.topMargin = z.u(12);
            root.addView(r2, r2p);
        }

        @Override
        void set(Engine.Live l, Engine.Alert a, boolean quietMaybe) {
            boolean belt = a.site.type == Site.BELT;
            icon.set(Ico.forType(a.site.type), a.maybe ? 0xFF9A9A9A : U.typeColor(a.site.type));
            setText(dist, distNumber(a.dist));
            setText(unit, distUnit(a.dist));
            setText(label, label(a.site));
            speedGroup.setVisibility(belt ? View.GONE : View.VISIBLE);
            beltText.setVisibility(belt ? View.VISIBLE : View.GONE);
            setText(speed, String.valueOf(Math.round(l.kmh)));
            speed.setTextColor(levelColor(a.level));
            setText(detect, detectText(a));
            sign.set(a.road);
            setText(state, stateText(a, quietMaybe));
            state.setTextColor(a.maybe || belt ? U.TEXT2 : levelColor(a.level));
            bar.set(1f - a.dist / (float) Math.max(1, a.total), a.maybe ? 0xFF7A7A7A : U.typeColor(a.site.type));
            setEdge(belt || a.maybe ? EDGE : edgeColor(a.level), 24);
        }
    }

    /** Shape 3: a tall card like a road sign, with a big distance and the speed underneath. */
    static final class SignBubble extends Bubble {
        private final TextView label;
        private final Ico smallIcon;
        private final LimitSign sign;
        private final Ico bigIcon;
        private final TextView detect;
        private final TextView dist;
        private final TextView unit;
        private final Bar bar;
        private final TextView chip;
        private final TextView state;

        SignBubble(Context c, Sz z) {
            super(c, z, true);
            root.setGravity(Gravity.CENTER_HORIZONTAL);
            root.setPadding(z.u(17), z.u(19), z.u(17), z.u(19));

            LinearLayout top = U.row(c);
            top.setGravity(Gravity.CENTER_VERTICAL);
            label = z.text(c, "", 13, U.TEXT3, U.W_REGULAR);
            top.addView(label, U.wrap());
            smallIcon = new Ico(c, Ico.CAM, U.ICON);
            LinearLayout.LayoutParams sip = U.lp(z.u(17), z.u(17));
            sip.setMarginStart(z.u(7));
            top.addView(smallIcon, sip);
            root.addView(top, U.wrap());

            root.addView(new View(c), new LinearLayout.LayoutParams(1, 0, 1f));
            FrameLayout big = new FrameLayout(c);
            sign = new LimitSign(c, 0.09f);
            big.addView(sign, new FrameLayout.LayoutParams(z.u(120), z.u(120), Gravity.CENTER));
            bigIcon = new Ico(c, Ico.BELT, U.BELT);
            big.addView(bigIcon, new FrameLayout.LayoutParams(z.u(100), z.u(100), Gravity.CENTER));
            root.addView(big, U.lp(z.u(120), z.u(120)));
            detect = z.text(c, "", 16, U.TEXT2, U.W_REGULAR);
            LinearLayout.LayoutParams dp = U.wrap();
            dp.topMargin = z.u(10);
            root.addView(detect, dp);

            root.addView(new View(c), new LinearLayout.LayoutParams(1, 0, 1f));
            LinearLayout dr = U.row(c);
            dr.setBaselineAligned(true);
            dist = z.text(c, "", 67, U.TEXT, U.W_MEDIUM);
            unit = z.text(c, "", 23, U.TEXT2, U.W_REGULAR);
            dr.addView(dist, U.wrap());
            LinearLayout.LayoutParams up = U.wrap();
            up.setMarginStart(z.u(5));
            dr.addView(unit, up);
            root.addView(dr, U.wrap());
            bar = new Bar(c);
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, z.u(6.7f));
            bp.topMargin = z.u(9);
            root.addView(bar, bp);

            root.addView(new View(c), new LinearLayout.LayoutParams(1, 0, 1f));
            chip = z.text(c, "", 24, 0xFF0A0A0A, U.W_BOLD);
            chip.setGravity(Gravity.CENTER);
            root.addView(chip, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, z.u(51)));
            state = z.text(c, "", 13, U.GOOD, U.W_MEDIUM);
            LinearLayout.LayoutParams stp = U.wrap();
            stp.topMargin = z.u(7);
            root.addView(state, stp);
        }

        @Override
        void set(Engine.Live l, Engine.Alert a, boolean quietMaybe) {
            boolean belt = a.site.type == Site.BELT;
            String st = a.site.type == Site.SPEED ? (a.maybe ? " · محتمل" : " · مؤكد") : "";
            setText(label, "موقع " + a.site.id + st);
            smallIcon.set(Ico.forType(a.site.type), U.ICON);
            sign.setVisibility(belt ? View.GONE : View.VISIBLE);
            bigIcon.setVisibility(belt ? View.VISIBLE : View.GONE);
            sign.set(a.road);
            setText(detect, detectText(a));
            setText(dist, distNumber(a.dist));
            setText(unit, distUnit(a.dist));
            bar.set(1f - a.dist / (float) Math.max(1, a.total), a.maybe ? 0xFF7A7A7A : U.typeColor(a.site.type));
            if (belt) {
                setText(chip, "اربط الحزام");
                chip.setTextSize(TypedValue.COMPLEX_UNIT_PX, z.u(19));
                chip.setBackground(U.box(0xFFF2F2F2, 0, 25.5f * z.s));
            } else {
                setText(chip, Math.round(l.kmh) + " كم/س");
                chip.setTextSize(TypedValue.COMPLEX_UNIT_PX, z.u(24));
                chip.setBackground(U.box(levelColor(a.level), 0, 25.5f * z.s));
            }
            setText(state, stateText(a, quietMaybe));
            state.setTextColor(a.maybe || belt ? U.TEXT2 : levelColor(a.level));
            setEdge(belt || a.maybe ? EDGE : edgeColor(a.level), 29);
        }
    }

    // ---------------------------------------------------------------- persistent sign

    /** The road's limit and the car's speed, always on screen (when enabled). */
    static final class SignPill {
        final LinearLayout root;
        private final Sz z;
        private final TextView speed;
        private final TextView road;
        private final LimitSign sign;
        private final LinearLayout cam;
        private final Ico camIcon;
        private final TextView camDist;
        private final TextView camUnit;
        private final TextView camLabel;
        private final View camLine;
        private int edge = -1;

        SignPill(Context c, float scale) {
            z = new Sz(scale);
            root = U.row(c);
            root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            root.setGravity(Gravity.CENTER_VERTICAL);
            root.setPaddingRelative(z.u(23), z.u(11), z.u(11), z.u(11));
            root.setClickable(true);
            root.setContentDescription("حد السرعة");

            // The countdown, shown here instead of the bubble when the settings ask for the sign only.
            cam = U.row(c);
            cam.setGravity(Gravity.CENTER_VERTICAL);
            camIcon = new Ico(c, Ico.CAM, U.ACCENT);
            cam.addView(camIcon, U.lp(z.u(26), z.u(26)));
            LinearLayout cc = U.col(c);
            LinearLayout cr = U.row(c);
            cr.setBaselineAligned(true);
            camDist = z.text(c, "", 36, U.TEXT, U.W_MEDIUM);
            cr.addView(camDist, U.wrap());
            camUnit = z.text(c, "", 15, U.TEXT2, U.W_REGULAR);
            LinearLayout.LayoutParams up = U.wrap();
            up.setMarginStart(z.u(4));
            cr.addView(camUnit, up);
            cc.addView(cr, U.wrap());
            camLabel = z.text(c, "", 12.5f, U.TEXT3, U.W_REGULAR);
            cc.addView(camLabel, U.wrap());
            LinearLayout.LayoutParams ccp = U.wrap();
            ccp.setMarginStart(z.u(10));
            cam.addView(cc, ccp);
            root.addView(cam, U.wrap());
            camLine = new View(c);
            camLine.setBackgroundColor(0xFF2A2A2A);
            LinearLayout.LayoutParams lp = U.lp(Math.max(1, z.u(1)), z.u(46));
            lp.setMarginStart(z.u(16));
            lp.setMarginEnd(z.u(16));
            root.addView(camLine, lp);
            cam.setVisibility(View.GONE);
            camLine.setVisibility(View.GONE);

            LinearLayout col = U.col(c);
            col.setMinimumWidth(z.u(133));
            LinearLayout sv = U.row(c);
            sv.setBaselineAligned(true);
            speed = z.text(c, "0", 43, U.TEXT, U.W_MEDIUM);
            sv.addView(speed, U.wrap());
            TextView kmh = z.text(c, "كم/س", 15, U.TEXT3, U.W_REGULAR);
            LinearLayout.LayoutParams kp = U.wrap();
            kp.setMarginStart(z.u(5));
            sv.addView(kmh, kp);
            col.addView(sv, U.wrap());
            road = z.text(c, "", 13, U.TEXT2, U.W_REGULAR);
            road.setEllipsize(TextUtils.TruncateAt.END);
            road.setMaxWidth(z.u(200));
            col.addView(road, U.wrap());
            root.addView(col, U.wrap());
            sign = new LimitSign(c, 0.1f);
            LinearLayout.LayoutParams sp = U.lp(z.u(72), z.u(72));
            sp.setMarginStart(z.u(16));
            root.addView(sign, sp);
            paintEdge(EDGE);
        }

        /** {@code a}: the camera ahead to count down to inside the sign, or null. */
        void set(Engine.Live l, Engine.Alert a) {
            setText(speed, String.valueOf(Math.round(l.kmh)));
            boolean unknown = l.limit <= 0;
            speed.setTextColor(unknown ? U.TEXT : l.overDetect ? U.BAD : l.over ? U.WARN : U.GOOD);
            setText(road, l.road == null || l.road.isEmpty() ? "طريق بدون اسم" : l.road);
            if (a != null) {
                boolean belt = a.site.type == Site.BELT;
                camIcon.set(Ico.forType(a.site.type), a.maybe ? 0xFF9A9A9A : U.typeColor(a.site.type));
                setText(camDist, distNumber(a.dist));
                setText(camUnit, distUnit(a.dist));
                setText(camLabel, belt ? "حزام وجوال" : a.site.type == Site.SIGNAL ? "إشارة · الرصد " + a.detect
                        : (a.maybe ? "محتمل" : (a.site.type == Site.FIXED ? "ثابتة · " : "") + "الرصد " + (a.detect > 0 ? a.detect : "—")));
                cam.setVisibility(View.VISIBLE);
                camLine.setVisibility(View.VISIBLE);
                // The sign shows the limit at the camera.
                sign.set(a.road > 0 ? a.road : l.limit);
                paintEdge(belt || a.maybe ? EDGE : edgeColor(a.level));
                root.setContentDescription("كاميرا بعد " + distText(a.dist));
            } else {
                cam.setVisibility(View.GONE);
                camLine.setVisibility(View.GONE);
                sign.set(l.limit);
                paintEdge(l.overDetect ? U.BAD : l.over ? U.WARN : EDGE);
                root.setContentDescription("حد السرعة");
            }
        }

        private void paintEdge(int color) {
            if (color == edge) return;
            edge = color;
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
            g.setColor(0xF20A0A0A);
            g.setStroke(Math.max(2, z.u(1.4f)), color);
            g.setCornerRadius(z.u(48));
            root.setBackground(g);
        }
    }

    // ---------------------------------------------------------------- no position, no alerts

    /** Over any app: the alerts are off because there is no position; then, for a moment, that they are back. */
    static final class Notice {
        final LinearLayout root;
        private final Ico icon;
        private final TextView title;
        private final TextView about;

        Notice(Context c) {
            Sz z = new Sz(1f);
            root = U.row(c);
            root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            root.setGravity(Gravity.CENTER_VERTICAL);
            root.setPadding(z.u(20), z.u(11), z.u(24), z.u(11));
            icon = new Ico(c, Ico.CROSSHAIR, U.WARN);
            root.addView(icon, U.lp(z.u(26), z.u(26)));
            LinearLayout col = U.col(c);
            title = z.text(c, "", 19, U.TEXT, U.W_MEDIUM);
            col.addView(title, U.wrap());
            about = z.text(c, "", 13, U.TEXT2, U.W_REGULAR);
            col.addView(about, U.wrap());
            LinearLayout.LayoutParams p = U.wrap();
            p.setMarginStart(z.u(13));
            root.addView(col, p);
        }

        void set(boolean lost) {
            int color = lost ? U.WARN : U.GOOD;
            icon.set(lost ? Ico.CROSSHAIR : Ico.CHECK, color);
            setText(title, lost ? "التنبيهات واقفة" : "رجعت التنبيهات");
            setText(about, !lost ? "رجع موقع GPS" : "ما فيه موقع من GPS" + (Gps.satSeen >= 0 ? " · الأقمار " + Gps.satUsed + " من " + Gps.satSeen : ""));
            root.setBackground(U.box(0xF20A0A0A, color, 40));
            root.setContentDescription(title.getText());
        }
    }

    // ---------------------------------------------------------------- question after passing

    interface Answer {
        void on(boolean yes);
    }

    static final class Prompt {
        final LinearLayout root;
        private final Bar timer;

        /** "Was there a camera?" or "is it still there?" after passing a camera. */
        static Prompt passed(Context c, Site s, boolean stale, Answer answer) {
            String days = "";
            if (stale && s.confirmedAt > 0) {
                long d = Math.max(1, (System.currentTimeMillis() - s.confirmedAt) / Engine.DAY);
                days = " · مؤكد قبل " + d + (d >= 3 && d <= 10 ? " أيام" : " يوم");
            }
            return new Prompt(c, "مريت موقع " + s.id + (stale ? days : " · سرعة · محتمل"),
                    stale ? "لازالت الكاميرا موجودة؟" : "كان فيه كاميرا؟",
                    stale ? "موجودة" : "فيه كاميرا", stale ? "شالوها" : "ما فيه", stale, answer);
        }

        /** Held on the bubble: this camera is not on the road the car is on. */
        static Prompt notMine(Context c, Site s, String road, Answer answer) {
            return new Prompt(c, s.typeName() + " " + s.id + (road == null || road.isEmpty() ? "" : " · أنت على " + road),
                    "هالكاميرا مو على طريقك؟", "مو على طريقي", "رجوع", true, answer);
        }

        private Prompt(Context c, String about, String question, String yesText, String noText, boolean strong, final Answer answer) {
            Sz z = new Sz(1f);
            root = U.col(c);
            root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            root.setBackground(U.box(0xF20A0A0A, 0xFF2A2A2A, 20));
            root.setPadding(z.u(16), z.u(15), z.u(16), z.u(12));

            LinearLayout top = U.row(c);
            top.setGravity(Gravity.CENTER_VERTICAL);
            top.addView(new Ico(c, Ico.CAM, strong ? U.ACCENT : 0xFF9A9A9A), U.lp(z.u(19), z.u(19)));
            TextView where = z.text(c, about, 13, U.TEXT3, U.W_REGULAR);
            LinearLayout.LayoutParams wp = U.wrap();
            wp.setMarginStart(z.u(8));
            top.addView(where, wp);
            root.addView(top, U.wrap());

            TextView q = z.text(c, question, 20, U.TEXT, U.W_MEDIUM);
            LinearLayout.LayoutParams qp = U.wrap();
            qp.topMargin = z.u(9);
            root.addView(q, qp);

            LinearLayout btns = U.row(c);
            TextView yes = z.text(c, yesText, 15, 0xFF0A0A0A, U.W_BOLD);
            yes.setGravity(Gravity.CENTER);
            yes.setBackground(U.press(U.ACCENT, 0, 13));
            yes.setClickable(true);
            yes.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    answer.on(true);
                }
            });
            TextView no = z.text(c, noText, 15, U.TEXT, U.W_REGULAR);
            no.setGravity(Gravity.CENTER);
            no.setBackground(U.press(0xFF141414, 0xFF2A2A2A, 13));
            no.setClickable(true);
            no.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    answer.on(false);
                }
            });
            btns.addView(yes, new LinearLayout.LayoutParams(0, z.u(43), 1f));
            LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, z.u(43), 1f);
            np.setMarginStart(z.u(8));
            btns.addView(no, np);
            LinearLayout.LayoutParams bp = U.lp(z.u(301), ViewGroup.LayoutParams.WRAP_CONTENT);
            bp.topMargin = z.u(10);
            root.addView(btns, bp);

            timer = new Bar(c);
            LinearLayout.LayoutParams tp = U.lp(z.u(301), z.u(2.7f));
            tp.topMargin = z.u(10);
            root.addView(timer, tp);
            timer.set(1f, 0xFF5A5A5A);
        }

        void left(float fraction) {
            timer.set(fraction, 0xFF5A5A5A);
        }
    }
}
