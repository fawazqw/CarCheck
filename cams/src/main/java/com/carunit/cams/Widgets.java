package com.carunit.cams;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Small drawn pieces (the progress ring) and settings controls. */
final class Widgets {
    private Widgets() {}

    /** A ring that fills as the camera gets closer. */
    static final class Ring extends View {
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();
        private float progress;

        Ring(Context c) {
            super(c);
            track.setStyle(Paint.Style.STROKE);
            track.setColor(0xFF1F1F1F);
            fill.setStyle(Paint.Style.STROKE);
            fill.setStrokeCap(Paint.Cap.ROUND);
            fill.setColor(U.ACCENT);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void set(float p, int color) {
            p = Math.max(0f, Math.min(1f, p));
            if (Math.abs(p - progress) < 0.002f && fill.getColor() == color) return;
            progress = p;
            fill.setColor(color);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = Math.min(getWidth(), getHeight());
            float sw = w * 0.064f;
            track.setStrokeWidth(sw);
            fill.setStrokeWidth(sw);
            float r = (w - sw) / 2f;
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            box.set(cx - r, cy - r, cx + r, cy + r);
            c.drawCircle(cx, cy, r, track);
            if (progress > 0.002f) c.drawArc(box, -90f, 360f * progress, false, fill);
        }
    }

    // ---------------------------------------------------------------- settings controls

    interface IntChange {
        void on(int v);
    }

    /** A switch drawn like the design: accent track with a dark knob when on. */
    static TextView toggle(final Context c, final String label, boolean on, final IntChange change) {
        final TextView t = new TextView(c);
        t.setContentDescription(label);
        t.setClickable(true);
        t.setFocusable(true);
        final boolean[] state = {on};
        final Runnable paint = new Runnable() {
            @Override
            public void run() {
                t.setBackground(new SwitchDrawable(state[0]));
                t.setSelected(state[0]);
            }
        };
        paint.run();
        t.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                state[0] = !state[0];
                paint.run();
                change.on(state[0] ? 1 : 0);
            }
        });
        return t;
    }

    private static final class SwitchDrawable extends android.graphics.drawable.Drawable {
        private final boolean on;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        SwitchDrawable(boolean on) {
            this.on = on;
        }

        @Override
        public void draw(Canvas c) {
            RectF b = new RectF(getBounds());
            float h = b.height();
            p.setColor(on ? U.ACCENT : 0xFF2E2E2E);
            c.drawRoundRect(b, h / 2f, h / 2f, p);
            float knob = h * 0.75f;
            float pad = (h - knob) / 2f;
            // On is to the left, as in an Arabic layout.
            float cx = on ? b.left + pad + knob / 2f : b.right - pad - knob / 2f;
            p.setColor(on ? 0xFF0A0A0A : 0xFF8E8E8E);
            c.drawCircle(cx, b.centerY(), knob / 2f, p);
        }

        @Override
        public void setAlpha(int alpha) {
            p.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter cf) {
            p.setColorFilter(cf);
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }

    /** Options side by side; the chosen one is lit. */
    static LinearLayout segmented(Context c, String[] labels, int selected, final IntChange change) {
        final LinearLayout row = U.row(c);
        row.setBackground(U.box(0xFF1A1A1A, 0, 10));
        row.setPadding(U.u(3), U.u(3), U.u(3), U.u(3));
        final TextView[] items = new TextView[labels.length];
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            TextView t = U.text(c, labels[i], 13, U.TEXT2, U.W_REGULAR);
            t.setGravity(Gravity.CENTER);
            t.setSingleLine(true);
            t.setPadding(U.u(9), 0, U.u(9), 0);
            t.setClickable(true);
            t.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    for (int k = 0; k < items.length; k++) paintSeg(items[k], k == idx);
                    change.on(idx);
                }
            });
            items[i] = t;
            paintSeg(t, i == selected);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, U.u(26));
            if (i > 0) lp.setMarginStart(U.u(3));
            row.addView(t, lp);
        }
        return row;
    }

    private static void paintSeg(TextView t, boolean on) {
        t.setBackground(on ? U.box(0xFF333333, 0, 8) : null);
        t.setTextColor(on ? U.TEXT : U.TEXT2);
        t.setSelected(on);
    }

    /** [−] value [+] */
    static LinearLayout stepper(Context c, final int min, final int max, final int step, int value, final String unit, final IntChange change) {
        LinearLayout row = U.row(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        final int[] v = {value};
        final TextView val = U.text(c, value + " " + unit, 14, U.TEXT, U.W_REGULAR);
        val.setGravity(Gravity.CENTER);
        val.setMinWidth(U.u(64));
        TextView minus = U.text(c, "−", 16, U.ICON, U.W_REGULAR);
        TextView plus = U.text(c, "+", 16, U.ICON, U.W_REGULAR);
        for (TextView b : new TextView[]{minus, plus}) {
            b.setGravity(Gravity.CENTER);
            b.setBackground(U.press(0xFF161616, 0xFF2A2A2A, 8));
            b.setClickable(true);
        }
        minus.setContentDescription("أقل");
        plus.setContentDescription("أكثر");
        minus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View x) {
                v[0] = Math.max(min, v[0] - step);
                val.setText(v[0] + " " + unit);
                change.on(v[0]);
            }
        });
        plus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View x) {
                v[0] = Math.min(max, v[0] + step);
                val.setText(v[0] + " " + unit);
                change.on(v[0]);
            }
        });
        row.addView(minus, U.lp(U.u(30), U.u(30)));
        row.addView(val, U.wrap());
        row.addView(plus, U.lp(U.u(30), U.u(30)));
        return row;
    }
}
