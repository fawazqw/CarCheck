package com.carunit.home;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** Thin line icons drawn on a 24 x 24 grid. Paths are built once and reused. */
final class IconView extends View {
    static final int PLAY_CIRCLE = 0;
    static final int MUSIC = 1;
    static final int PIN = 2;
    static final int GRID = 3;
    static final int SUN = 4;
    static final int MOON = 5;
    static final int PREV = 6;
    static final int NEXT = 7;
    static final int PAUSE = 8;
    static final int PLAY = 9;
    static final int GEAR = 10;
    static final int BACK = 11;
    static final int CLOSE = 12;
    static final int CAM = 13;
    static final int REAR = 14;
    static final int FLAG = 15;

    private static final Path[] CACHE = new Path[16];

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int kind;

    IconView(Context c, int kind, int color) {
        super(c);
        this.kind = kind;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeWidth(1.6f);
        paint.setColor(color);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void setKind(int k) {
        if (k == kind) return;
        kind = k;
        invalidate();
    }

    void setColor(int color) {
        paint.setColor(color);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth();
        float h = getHeight();
        float s = Math.min(w, h) / 24f;
        c.save();
        c.translate((w - 24f * s) / 2f, (h - 24f * s) / 2f);
        c.scale(s, s);
        c.drawPath(path(kind), paint);
        c.restore();
    }

    private static synchronized Path path(int k) {
        Path p = CACHE[k];
        if (p != null) return p;
        p = new Path();
        switch (k) {
            case PLAY_CIRCLE:
                p.addCircle(12, 12, 9.5f, Path.Direction.CW);
                p.moveTo(10, 8.5f);
                p.lineTo(10, 15.5f);
                p.lineTo(16, 12);
                p.close();
                break;
            case MUSIC:
                p.moveTo(9, 18);
                p.lineTo(9, 5);
                p.lineTo(20, 3);
                p.lineTo(20, 16);
                p.addCircle(6, 18, 3, Path.Direction.CW);
                p.addCircle(17, 16, 3, Path.Direction.CW);
                break;
            case PIN:
                p.moveTo(12, 21);
                p.cubicTo(12, 21, 5, 14.8f, 5, 9.5f);
                p.arcTo(new RectF(5, 2.5f, 19, 16.5f), 180, 180, false);
                p.cubicTo(19, 14.8f, 12, 21, 12, 21);
                p.close();
                p.addCircle(12, 9.5f, 2.5f, Path.Direction.CW);
                break;
            case GRID:
                p.addRoundRect(new RectF(4, 4, 10.5f, 10.5f), 1.6f, 1.6f, Path.Direction.CW);
                p.addRoundRect(new RectF(13.5f, 4, 20, 10.5f), 1.6f, 1.6f, Path.Direction.CW);
                p.addRoundRect(new RectF(4, 13.5f, 10.5f, 20), 1.6f, 1.6f, Path.Direction.CW);
                p.addRoundRect(new RectF(13.5f, 13.5f, 20, 20), 1.6f, 1.6f, Path.Direction.CW);
                break;
            case SUN:
                p.addCircle(12, 12, 4, Path.Direction.CW);
                line(p, 12, 2, 12, 4);
                line(p, 12, 20, 12, 22);
                line(p, 4.9f, 4.9f, 6.3f, 6.3f);
                line(p, 17.7f, 17.7f, 19.1f, 19.1f);
                line(p, 2, 12, 4, 12);
                line(p, 20, 12, 22, 12);
                line(p, 4.9f, 19.1f, 6.3f, 17.7f);
                line(p, 17.7f, 6.3f, 19.1f, 4.9f);
                break;
            case MOON: {
                Path outer = new Path();
                outer.addCircle(12, 12, 9, Path.Direction.CW);
                Path inner = new Path();
                inner.addCircle(17, 7, 7.5f, Path.Direction.CW);
                outer.op(inner, Path.Op.DIFFERENCE);
                p.addPath(outer);
                break;
            }
            case PREV:
                p.moveTo(19, 20);
                p.lineTo(9, 12);
                p.lineTo(19, 4);
                p.close();
                line(p, 5, 19, 5, 5);
                break;
            case NEXT:
                p.moveTo(5, 4);
                p.lineTo(15, 12);
                p.lineTo(5, 20);
                p.close();
                line(p, 19, 5, 19, 19);
                break;
            case PAUSE:
                p.addRoundRect(new RectF(6, 4, 10, 20), 1, 1, Path.Direction.CW);
                p.addRoundRect(new RectF(14, 4, 18, 20), 1, 1, Path.Direction.CW);
                break;
            case PLAY:
                p.moveTo(7, 4);
                p.lineTo(19, 12);
                p.lineTo(7, 20);
                p.close();
                break;
            case GEAR:
                p.addCircle(12, 12, 3.2f, Path.Direction.CW);
                p.addCircle(12, 12, 7.2f, Path.Direction.CW);
                for (int i = 0; i < 8; i++) {
                    double a = Math.PI / 4 * i;
                    float x1 = (float) (12 + 7.2 * Math.cos(a));
                    float y1 = (float) (12 + 7.2 * Math.sin(a));
                    float x2 = (float) (12 + 9.6 * Math.cos(a));
                    float y2 = (float) (12 + 9.6 * Math.sin(a));
                    line(p, x1, y1, x2, y2);
                }
                break;
            case BACK:
                p.moveTo(9, 5);
                p.lineTo(16, 12);
                p.lineTo(9, 19);
                break;
            case CAM:
                p.addRoundRect(new RectF(2.5f, 7, 15.5f, 17), 2, 2, Path.Direction.CW);
                p.addCircle(9, 12, 2.6f, Path.Direction.CW);
                p.moveTo(15.5f, 10.5f);
                p.lineTo(20.5f, 8);
                p.lineTo(20.5f, 16);
                p.lineTo(15.5f, 13.5f);
                p.close();
                break;
            case REAR:
                // The back of a car.
                p.moveTo(5.6f, 10.2f);
                p.lineTo(7.4f, 5.4f);
                p.lineTo(16.6f, 5.4f);
                p.lineTo(18.4f, 10.2f);
                p.addRoundRect(new RectF(3.5f, 10.2f, 20.5f, 17), 2, 2, Path.Direction.CW);
                line(p, 6.2f, 17, 6.2f, 19.4f);
                line(p, 17.8f, 17, 17.8f, 19.4f);
                p.addCircle(7, 13.6f, 1.1f, Path.Direction.CW);
                p.addCircle(17, 13.6f, 1.1f, Path.Direction.CW);
                line(p, 10.4f, 13.6f, 13.6f, 13.6f);
                break;
            case FLAG:
                line(p, 6, 21, 6, 3.5f);
                p.moveTo(6, 4);
                p.lineTo(18.5f, 4);
                p.lineTo(15.5f, 8.5f);
                p.lineTo(18.5f, 13);
                p.lineTo(6, 13);
                break;
            case CLOSE:
            default:
                line(p, 6, 6, 18, 18);
                line(p, 18, 6, 6, 18);
                break;
        }
        CACHE[k] = p;
        return p;
    }

    private static void line(Path p, float x1, float y1, float x2, float y2) {
        p.moveTo(x1, y1);
        p.lineTo(x2, y2);
    }
}
