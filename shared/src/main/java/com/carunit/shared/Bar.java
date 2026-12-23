package com.carunit.shared;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** A thin bar that fills from the right (the start in Arabic) as the camera gets closer. */
public final class Bar extends View {
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private float progress;

    public Bar(Context c) {
        super(c);
        track.setColor(0xFF1F1F1F);
        fill.setColor(U.ACCENT);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public void set(float p, int color) {
        p = Math.max(0f, Math.min(1f, p));
        if (Math.abs(p - progress) < 0.002f && fill.getColor() == color) return;
        progress = p;
        fill.setColor(color);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth();
        float h = getHeight();
        r.set(0, 0, w, h);
        c.drawRoundRect(r, h / 2f, h / 2f, track);
        if (progress > 0.002f) {
            r.set(w - w * progress, 0, w, h);
            c.drawRoundRect(r, h / 2f, h / 2f, fill);
        }
    }
}
