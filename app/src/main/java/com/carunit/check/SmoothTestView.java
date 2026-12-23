package com.carunit.check;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.Choreographer;
import android.view.Display;
import android.view.View;

/**
 * Draws a steady animation for a few seconds and records the time between frames.
 * A healthy unit shows almost every frame on time; a busy one skips frames.
 */
final class SmoothTestView extends View implements Choreographer.FrameCallback {
    interface Listener {
        void onTick(int secondsLeft);

        void onDone(Result r);
    }

    static final class Result {
        float refresh;
        float fps;
        float jankPct;
        float worstMs;
        int score;
        int frames;
    }

    private static final long DURATION_NS = 6_000_000_000L;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final long[] intervals = new long[2400];
    private int count;
    private long startNs;
    private long lastNs;
    private boolean running;
    private int lastTick = -1;
    private Listener listener;

    SmoothTestView(Context c) {
        super(c);
        text.setColor(Ui.TEXT2);
        text.setTypeface(Ui.face(Ui.W_REGULAR));
    }

    void start(Listener l) {
        listener = l;
        count = 0;
        startNs = 0;
        lastNs = 0;
        lastTick = -1;
        running = true;
        Choreographer.getInstance().postFrameCallback(this);
    }

    void cancel() {
        running = false;
        Choreographer.getInstance().removeFrameCallback(this);
    }

    @Override
    protected void onDetachedFromWindow() {
        cancel();
        super.onDetachedFromWindow();
    }

    @Override
    public void doFrame(long now) {
        if (!running) return;
        if (startNs == 0) {
            startNs = now;
            lastNs = now;
        } else {
            if (count < intervals.length) intervals[count++] = now - lastNs;
            lastNs = now;
        }
        long elapsed = now - startNs;
        int left = (int) Math.ceil((DURATION_NS - elapsed) / 1e9);
        if (left != lastTick && listener != null) {
            lastTick = left;
            listener.onTick(Math.max(0, left));
        }
        invalidate();
        if (elapsed >= DURATION_NS) {
            running = false;
            if (listener != null) listener.onDone(compute(elapsed));
        } else {
            Choreographer.getInstance().postFrameCallback(this);
        }
    }

    private Result compute(long elapsedNs) {
        Result res = new Result();
        float refresh = 60f;
        try {
            Display d = getDisplay();
            if (d != null && d.getRefreshRate() > 20) refresh = d.getRefreshRate();
        } catch (Throwable ignored) {
            refresh = 60f;
        }
        res.refresh = refresh;
        res.frames = count;
        double expected = 1e9 / refresh;
        int onTime = 0;
        int janky = 0;
        long worst = 0;
        long sum = 0;
        for (int i = 0; i < count; i++) {
            long v = intervals[i];
            sum += v;
            if (v > worst) worst = v;
            if (v > expected * 1.5) janky++;
            else onTime++;
        }
        double seconds = Math.max(0.001, elapsedNs / 1e9);
        res.fps = count > 0 ? (float) (count / (sum / 1e9)) : 0f;
        res.jankPct = count > 0 ? 100f * janky / count : 100f;
        res.worstMs = worst / 1e6f;
        double possible = seconds * refresh;
        int score = (int) Math.round(100.0 * onTime / Math.max(1.0, possible));
        if (score > 100) score = 100;
        if (score < 0) score = 0;
        res.score = score;
        return res;
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth();
        float h = getHeight();
        c.drawColor(Ui.BG);
        double t = startNs == 0 ? 0 : (System.nanoTime() - startNs) / 1e9;

        int bars = 36;
        float bw = w / bars;
        for (int i = 0; i < bars; i++) {
            double phase = t * 2.4 + i * 0.35;
            float bh = (float) ((0.25 + 0.6 * (0.5 + 0.5 * Math.sin(phase))) * h * 0.55);
            paint.setColor(i % 3 == 0 ? Ui.ACCENT : (i % 3 == 1 ? 0xFF3A3A40 : 0xFF2A2A2E));
            r.set(i * bw + bw * 0.18f, h * 0.62f - bh, (i + 1) * bw - bw * 0.18f, h * 0.62f);
            c.drawRoundRect(r, bw * 0.3f, bw * 0.3f, paint);
        }

        for (int k = 0; k < 24; k++) {
            double a = t * (0.8 + k * 0.05) + k;
            float cx = (float) (w * (0.5 + 0.42 * Math.sin(a)));
            float cy = (float) (h * (0.80 + 0.12 * Math.cos(a * 1.3)));
            paint.setColor(k % 2 == 0 ? 0xFF4CB782 : 0xFF5A5A62);
            c.drawCircle(cx, cy, h * 0.025f, paint);
        }

        text.setTextSize(h * 0.045f);
        float y = (float) ((t * h * 0.4) % (h * 0.5));
        for (int i = 0; i < 8; i++) {
            c.drawText("اختبار السلاسة • Smoothness test • " + i, w * 0.04f, h * 0.70f + y + i * h * 0.06f - h * 0.25f, text);
        }
    }
}
