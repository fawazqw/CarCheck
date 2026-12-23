package com.carunit.shared;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.View;

/** The round speed limit sign: white face, red ring, the number in the middle ("—" when unknown). */
public final class LimitSign extends View {
    private final Paint face = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private String value = "—";
    private boolean known;
    private final float ringFrac;

    public LimitSign(Context c, float ringFrac) {
        super(c);
        this.ringFrac = ringFrac;
        ring.setStyle(Paint.Style.STROKE);
        text.setTextAlign(Paint.Align.CENTER);
        Typeface t = U.face(U.W_BOLD);
        if (t != null) text.setTypeface(t);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    public void set(int limit) {
        String v = limit > 0 ? String.valueOf(limit) : "—";
        if (v.equals(value) && known == (limit > 0)) return;
        value = v;
        known = limit > 0;
        setContentDescription(known ? "حد السرعة " + limit : "حد السرعة غير معروف");
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = Math.min(getWidth(), getHeight());
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float sw = w * ringFrac;
        face.setColor(known ? Color.WHITE : 0xFF151515);
        ring.setColor(known ? 0xFFD7261E : 0xFF3A3A3A);
        ring.setStrokeWidth(sw);
        c.drawCircle(cx, cy, w / 2f - sw / 2f, face);
        c.drawCircle(cx, cy, w / 2f - sw / 2f, ring);
        text.setColor(known ? 0xFF111111 : 0xFF8E8E8E);
        float size = w * (value.length() >= 3 ? 0.34f : 0.4f);
        text.setTextSize(size);
        Paint.FontMetrics fm = text.getFontMetrics();
        c.drawText(value, cx, cy - (fm.ascent + fm.descent) / 2f, text);
    }
}
