package com.carunit.home;

import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/**
 * The home screen card fed by the cameras app: the nearest camera ahead with the road's limit
 * and your speed, turning into a countdown under a kilometre. Hidden when that app is absent.
 */
final class CamCard {
    static final String CAMS = "com.carunit.cams";
    static final String ACTION = "com.carunit.cams.LIVE";
    static final String PERMISSION = "com.carunit.permission.SHARED";

    static boolean installed(android.content.Context c) {
        try {
            c.getPackageManager().getPackageInfo(CAMS, 0);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static final int GOOD = 0xFF4CB782;
    private static final int WARN = 0xFFF5B83D;
    private static final int BAD = 0xFFFF5A4F;
    private static final int EDGE = 0xFF1C1C1C;

    final LinearLayout root;

    private final LinearLayout idle;
    private final TextView idleDist;
    private final TextView idleLabel;
    private final LinearLayout idleNext;
    private final View idleDivider;
    private final TextView idleSpeed;
    private final TextView idleRoad;
    private final Sign idleSign;
    private final LinearLayout idleSpeedBox;

    private final LinearLayout near;
    private final TextView nearDist;
    private final TextView nearUnit;
    private final TextView nearLabel;
    private final Bar nearBar;
    private final TextView nearSpeed;
    private final TextView nearDetect;
    private final Sign nearSign;
    private final LinearLayout nearSpeedBox;

    CamCard(Context c) {
        root = U.row(c);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setVisibility(View.GONE);

        // Far: nearest camera on the right, the road's limit and your speed on the left.
        idle = U.row(c);
        idle.setGravity(Gravity.CENTER_VERTICAL);
        // The sign sits in the rounded end with the same 9 units all round.
        idle.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        idle.setPaddingRelative(U.u(20), 0, U.u(9), 0);
        idleNext = U.row(c);
        idleNext.setGravity(Gravity.CENTER_VERTICAL);
        idleNext.addView(new IconView(c, IconView.CAM, U.ACCENT), U.lp(U.u(20), U.u(20)));
        idleNext.addView(U.text(c, "أقرب كاميرا", 15, U.TEXT2, U.W_REGULAR), U.m(U.wrap(), 12, 0, 0, 0));
        idleDist = U.text(c, "", 20, U.TEXT, U.W_MEDIUM);
        idleNext.addView(idleDist, U.m(U.wrap(), 12, 0, 0, 0));
        idleLabel = U.text(c, "", 13, U.TEXT3, U.W_REGULAR);
        idleNext.addView(idleLabel, U.m(U.wrap(), 12, 0, 0, 0));
        idle.addView(idleNext, U.wrap());
        idleDivider = new View(c);
        idleDivider.setBackgroundColor(0xFF222222);
        idle.addView(idleDivider, U.m(U.lp(Math.max(1, U.u(1)), U.u(37)), 15, 0, 15, 0));
        idleSpeedBox = U.row(c);
        idleSpeedBox.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout isc = U.col(c);
        LinearLayout isv = U.row(c);
        isv.setBaselineAligned(true);
        idleSpeed = U.text(c, "", 27, GOOD, U.W_MEDIUM);
        isv.addView(idleSpeed, U.wrap());
        isv.addView(U.text(c, "كم/س", 12, U.TEXT3, U.W_REGULAR), U.m(U.wrap(), 4, 0, 0, 0));
        isc.addView(isv, U.wrap());
        idleRoad = U.text(c, "", 12, U.TEXT3, U.W_REGULAR);
        idleRoad.setSingleLine(true);
        idleRoad.setEllipsize(TextUtils.TruncateAt.END);
        idleRoad.setMaxWidth(U.u(160));
        isc.addView(idleRoad, U.wrap());
        idleSpeedBox.addView(isc, U.wrap());
        idleSign = new Sign(c);
        idleSpeedBox.addView(idleSign, U.m(U.lp(U.u(51), U.u(51)), 15, 0, 0, 0));
        idle.addView(idleSpeedBox, U.wrap());
        // Fixed heights keep each sign concentric with the card's rounded end.
        root.addView(idle, U.lp(ViewGroup.LayoutParams.WRAP_CONTENT, U.u(69)));

        // Near: the countdown with a filling bar.
        near = U.row(c);
        near.setGravity(Gravity.CENTER_VERTICAL);
        near.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        near.setPaddingRelative(U.u(20), 0, U.u(11), 0);
        near.addView(new IconView(c, IconView.CAM, U.ACCENT), U.lp(U.u(23), U.u(23)));
        LinearLayout dc = U.col(c);
        LinearLayout dr = U.row(c);
        dr.setBaselineAligned(true);
        nearDist = U.text(c, "", 35, U.TEXT, U.W_MEDIUM);
        nearUnit = U.text(c, "", 15, U.TEXT2, U.W_REGULAR);
        dr.addView(nearDist, U.wrap());
        dr.addView(nearUnit, U.m(U.wrap(), 4, 0, 0, 0));
        dc.addView(dr, U.wrap());
        nearLabel = U.text(c, "", 13, U.TEXT3, U.W_REGULAR);
        nearLabel.setSingleLine(true);
        dc.addView(nearLabel, U.wrap());
        near.addView(dc, U.m(U.wrap(), 17, 0, 0, 0));
        nearBar = new Bar(c);
        near.addView(nearBar, U.m(U.lp(U.u(147), U.u(7)), 17, 0, 0, 0));
        nearSpeedBox = U.row(c);
        nearSpeedBox.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout nsc = U.col(c);
        LinearLayout nsv = U.row(c);
        nsv.setBaselineAligned(true);
        nearSpeed = U.text(c, "", 32, GOOD, U.W_MEDIUM);
        nsv.addView(nearSpeed, U.wrap());
        nsv.addView(U.text(c, "كم/س", 12, U.TEXT3, U.W_REGULAR), U.m(U.wrap(), 4, 0, 0, 0));
        nsc.addView(nsv, U.wrap());
        nearDetect = U.text(c, "", 12, U.TEXT2, U.W_REGULAR);
        nsc.addView(nearDetect, U.wrap());
        nearSpeedBox.addView(nsc, U.wrap());
        nearSign = new Sign(c);
        nearSpeedBox.addView(nearSign, U.m(U.lp(U.u(56), U.u(56)), 17, 0, 0, 0));
        near.addView(nearSpeedBox, U.m(U.wrap(), 17, 0, 0, 0));
        root.addView(near, U.lp(ViewGroup.LayoutParams.WRAP_CONTENT, U.u(78)));

        root.setClickable(true);
        root.setContentDescription("كرت الكاميرات");
        root.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = v.getContext().getPackageManager().getLaunchIntentForPackage(CAMS);
                if (i != null) {
                    try {
                        v.getContext().startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    } catch (Throwable ignored) {
                        // nothing to open
                    }
                }
            }
        });
        // A long press: a speed limit point from here (the cameras app takes the place at once).
        root.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                Intent i = new Intent();
                i.setComponent(new android.content.ComponentName(CAMS, CAMS + ".LimitActivity"));
                i.putExtra("from", "كرت الواجهة");
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
                try {
                    v.getContext().startActivity(i);
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                    Events.add(v.getContext(), "ضغطة طويلة على الكرت: نافذة حد السرعة");
                } catch (Throwable t) {
                    Events.add(v.getContext(), "ما قدرت أفتح نافذة حد السرعة: " + t);
                }
                return true;
            }
        });
    }

    /** Fills the card from the cameras app's broadcast; returns false when there is nothing to show. */
    boolean update(Intent i) {
        if (!i.getBooleanExtra("fix", false)) {
            root.setVisibility(View.GONE);
            return false;
        }
        boolean signOn = i.getBooleanExtra("signOn", true);
        int speed = i.getIntExtra("speed", 0);
        int limit = i.getIntExtra("limit", 0);
        boolean over = i.getBooleanExtra("over", false);
        boolean overDetect = i.getBooleanExtra("overDetect", false);
        // The cameras app's setting: the bubble alone on the home screen hides this card.
        if (i.getIntExtra("homeMode", 0) == 2) {
            root.setVisibility(View.GONE);
            return false;
        }
        if (i.getBooleanExtra("alert", false)) {
            int dist = i.getIntExtra("aDist", 0);
            int total = Math.max(1, i.getIntExtra("aTotal", 1000));
            int type = i.getIntExtra("aType", 0);
            int level = i.getIntExtra("aLevel", 0);
            boolean maybe = i.getBooleanExtra("aMaybe", false);
            int road = i.getIntExtra("aRoad", 0);
            int detect = i.getIntExtra("aDetect", 0);
            nearDist.setText(distNumber(dist));
            nearUnit.setText(dist >= 1000 ? "كم" : "م");
            nearLabel.setText(i.getStringExtra("aLabel"));
            int color = level == 2 ? BAD : level == 1 ? WARN : GOOD;
            nearBar.set(1f - dist / (float) total, maybe ? 0xFF7A7A7A : type == 1 ? 0xFF5AA9E6 : type == 2 ? 0xFFF2C14E : type == 3 ? 0xFFB98AF0 : U.ACCENT);
            boolean belt = type == 1;
            nearSpeedBox.setVisibility(belt ? View.GONE : View.VISIBLE);
            nearSpeed.setText(String.valueOf(speed));
            nearSpeed.setTextColor(color);
            nearDetect.setText(detect > 0 ? (type == 2 ? "إشارة · الرصد " : type == 3 ? "ثابتة · الرصد " : "الرصد ") + detect : "");
            nearSign.set(road > 0 ? road : limit);
            near.setVisibility(View.VISIBLE);
            idle.setVisibility(View.GONE);
            root.setBackground(edge(belt || maybe ? 0xFF2A2A2A : level == 2 ? BAD : level == 1 ? WARN : 0xFF2A2A2A, 60));
            root.setVisibility(View.VISIBLE);
            return true;
        }
        int nd = i.getIntExtra("nextDist", -1);
        boolean hasNext = nd >= 0 && i.getStringExtra("nextId") != null;
        if (!hasNext && !signOn) {
            root.setVisibility(View.GONE);
            return false;
        }
        idleNext.setVisibility(hasNext ? View.VISIBLE : View.GONE);
        if (hasNext) {
            idleDist.setText(nd >= 1000 ? String.format(Locale.US, "%.1f كم", nd / 1000f) : distNumber(nd) + " م");
            idleLabel.setText("موقع " + i.getStringExtra("nextId"));
        }
        idleDivider.setVisibility(hasNext && signOn ? View.VISIBLE : View.GONE);
        idleSpeedBox.setVisibility(signOn ? View.VISIBLE : View.GONE);
        idleSpeed.setText(String.valueOf(speed));
        idleSpeed.setTextColor(limit <= 0 ? U.TEXT : overDetect ? BAD : over ? WARN : GOOD);
        String road = i.getStringExtra("road");
        idleRoad.setText(road == null || road.isEmpty() ? "" : road);
        idleSign.set(limit);
        idle.setVisibility(View.VISIBLE);
        near.setVisibility(View.GONE);
        root.setBackground(edge(overDetect ? BAD : over ? WARN : EDGE, 60));
        root.setVisibility(View.VISIBLE);
        return true;
    }

    void hide() {
        root.setVisibility(View.GONE);
    }

    private static String distNumber(int m) {
        if (m >= 1000) return String.format(Locale.US, "%.1f", m / 1000f);
        return String.valueOf(Math.max(0, Math.round(m / 10f) * 10));
    }

    private static GradientDrawable edge(int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFF0A0A0A);
        g.setStroke(Math.max(1, U.u(1.3f)), color);
        g.setCornerRadius(U.u(radius));
        return g;
    }

    /** The round speed limit sign. */
    private static final class Sign extends View {
        private final Paint face = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int limit;

        Sign(Context c) {
            super(c);
            ring.setStyle(Paint.Style.STROKE);
            text.setTextAlign(Paint.Align.CENTER);
            Typeface t = U.face(U.W_BOLD);
            if (t != null) text.setTypeface(t);
        }

        void set(int v) {
            if (v == limit) return;
            limit = v;
            setContentDescription(v > 0 ? "حد السرعة " + v : "حد السرعة غير معروف");
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = Math.min(getWidth(), getHeight());
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            float sw = w * 0.1f;
            boolean known = limit > 0;
            face.setColor(known ? Color.WHITE : 0xFF151515);
            ring.setColor(known ? 0xFFD7261E : 0xFF3A3A3A);
            ring.setStrokeWidth(sw);
            c.drawCircle(cx, cy, w / 2f - sw / 2f, face);
            c.drawCircle(cx, cy, w / 2f - sw / 2f, ring);
            String s = known ? String.valueOf(limit) : "—";
            text.setColor(known ? 0xFF111111 : 0xFF8E8E8E);
            text.setTextSize(w * (s.length() >= 3 ? 0.34f : 0.4f));
            Paint.FontMetrics fm = text.getFontMetrics();
            c.drawText(s, cx, cy - (fm.ascent + fm.descent) / 2f, text);
        }
    }

    /** The countdown bar, filling from the right. */
    private static final class Bar extends View {
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private float p;

        Bar(Context c) {
            super(c);
            track.setColor(0xFF1F1F1F);
        }

        void set(float v, int color) {
            p = Math.max(0f, Math.min(1f, v));
            fill.setColor(color);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth();
            float h = getHeight();
            r.set(0, 0, w, h);
            c.drawRoundRect(r, h / 2f, h / 2f, track);
            if (p > 0.002f) {
                r.set(w - w * p, 0, w, h);
                c.drawRoundRect(r, h / 2f, h / 2f, fill);
            }
        }
    }
}
