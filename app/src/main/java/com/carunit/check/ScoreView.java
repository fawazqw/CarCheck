package com.carunit.check;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Ring with the overall score in the middle. */
final class ScoreView extends View {
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint big = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint small = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private int score = -1;
    private String caption = "";

    ScoreView(Context c) {
        super(c);
        track.setStyle(Paint.Style.STROKE);
        track.setColor(0xFF1E1E22);
        track.setStrokeCap(Paint.Cap.ROUND);
        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeCap(Paint.Cap.ROUND);
        big.setColor(Ui.TEXT);
        big.setTypeface(Ui.face(Ui.W_BOLD));
        big.setTextAlign(Paint.Align.CENTER);
        small.setColor(Ui.TEXT2);
        small.setTypeface(Ui.face(Ui.W_REGULAR));
        small.setTextAlign(Paint.Align.CENTER);
    }

    void set(int score, String caption) {
        this.score = score;
        this.caption = caption == null ? "" : caption;
        invalidate();
    }

    static int levelFor(int score) {
        if (score >= 85) return Model.OK;
        if (score >= 65) return Model.WARN;
        return Model.BAD;
    }

    static String labelFor(int score) {
        if (score >= 85) return "ممتاز";
        if (score >= 65) return "جيد";
        return "يحتاج تحسين";
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth();
        float h = getHeight();
        float size = Math.min(w, h);
        float stroke = size * 0.075f;
        track.setStrokeWidth(stroke);
        arc.setStrokeWidth(stroke);
        float pad = stroke / 2f + 2f;
        float left = (w - size) / 2f + pad;
        float top = (h - size) / 2f + pad;
        box.set(left, top, left + size - 2 * pad, top + size - 2 * pad);
        c.drawArc(box, 135, 270, false, track);
        if (score >= 0) {
            arc.setColor(Ui.levelColor(levelFor(score)));
            c.drawArc(box, 135, 270f * score / 100f, false, arc);
        }
        big.setTextSize(size * 0.30f);
        small.setTextSize(size * 0.10f);
        float cy = h / 2f;
        c.drawText(score >= 0 ? String.valueOf(score) : "—", w / 2f, cy + size * 0.08f, big);
        c.drawText(caption, w / 2f, cy + size * 0.27f, small);
    }
}
