package com.carunit.cams;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** Thin line icons on a 24 x 24 grid, drawn as a view or straight onto a canvas. */
final class Ico extends View {
    static final int CAM = 0;
    static final int BELT = 1;
    static final int SIGNAL = 2;
    static final int PIN_PLUS = 3;
    static final int SHEET = 4;
    static final int PLUS = 5;
    static final int SLIDERS = 6;
    static final int CROSSHAIR = 7;
    static final int SEARCH = 8;
    static final int BACK = 9;
    static final int CLOSE = 10;
    static final int CHECK = 11;
    static final int NAV = 12;
    static final int TRASH = 13;
    static final int EDIT = 14;
    static final int MUTE = 15;
    static final int BELL = 16;
    static final int MAP = 17;
    static final int FIXED = 18;
    static final int LIMIT = 19;
    static final int ARROW = 20;
    static final int PLAY = 21;
    private static final int COUNT = 22;

    private static final Path[] CACHE = new Path[COUNT];

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int kind;

    Ico(Context c, int kind, int color) {
        super(c);
        this.kind = kind;
        setup(paint, color, 1.7f);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    static void setup(Paint p, int color, float width) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeWidth(width);
        p.setColor(color);
    }

    void set(int k, int color) {
        kind = k;
        paint.setColor(color);
        invalidate();
    }

    static int forType(int type) {
        switch (type) {
            case Site.BELT:
                return BELT;
            case Site.SIGNAL:
                return SIGNAL;
            case Site.FIXED:
                return FIXED;
            case Site.LIMIT:
                return LIMIT;
            default:
                return CAM;
        }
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

    /** Draws icon k centred at cx, cy with the given size (paint already set for a 24 grid stroke). */
    static void draw(Canvas c, int k, float cx, float cy, float size, Paint p) {
        float s = size / 24f;
        c.save();
        c.translate(cx - size / 2f, cy - size / 2f);
        c.scale(s, s);
        c.drawPath(path(k), p);
        c.restore();
    }

    static synchronized Path path(int k) {
        Path p = CACHE[k];
        if (p != null) return p;
        p = new Path();
        switch (k) {
            case CAM:
                p.addRoundRect(new RectF(2.5f, 7, 15.5f, 17), 2, 2, Path.Direction.CW);
                p.addCircle(9, 12, 2.6f, Path.Direction.CW);
                p.moveTo(15.5f, 10.5f);
                p.lineTo(20.5f, 8);
                p.lineTo(20.5f, 16);
                p.lineTo(15.5f, 13.5f);
                p.close();
                break;
            case BELT:
                p.addCircle(12, 5, 2.3f, Path.Direction.CW);
                p.moveTo(6, 21);
                p.lineTo(6, 15.5f);
                p.arcTo(new RectF(6, 9.5f, 18, 21.5f), 180, 180, false);
                p.lineTo(18, 21);
                line(p, 8, 10.5f, 16.5f, 20);
                break;
            case SIGNAL:
                p.addRoundRect(new RectF(8, 2.5f, 16, 21.5f), 3, 3, Path.Direction.CW);
                p.addCircle(12, 7, 1.5f, Path.Direction.CW);
                p.addCircle(12, 12, 1.5f, Path.Direction.CW);
                p.addCircle(12, 17, 1.5f, Path.Direction.CW);
                break;
            case PIN_PLUS:
                p.moveTo(12, 21);
                p.cubicTo(12, 21, 5, 14.8f, 5, 9.5f);
                p.arcTo(new RectF(5, 2.5f, 19, 16.5f), 180, 180, false);
                p.cubicTo(19, 14.8f, 12, 21, 12, 21);
                p.close();
                line(p, 12, 6.5f, 12, 12.5f);
                line(p, 9, 9.5f, 15, 9.5f);
                break;
            case SHEET:
                p.addRoundRect(new RectF(3.5f, 3.5f, 20.5f, 20.5f), 2.5f, 2.5f, Path.Direction.CW);
                line(p, 3.5f, 9, 20.5f, 9);
                line(p, 3.5f, 14.5f, 20.5f, 14.5f);
                line(p, 9.5f, 3.5f, 9.5f, 20.5f);
                break;
            case PLUS:
                line(p, 12, 5, 12, 19);
                line(p, 5, 12, 19, 12);
                break;
            case SLIDERS:
                line(p, 4, 6, 13, 6);
                line(p, 17, 6, 20, 6);
                line(p, 4, 12, 7, 12);
                line(p, 11, 12, 20, 12);
                line(p, 4, 18, 15, 18);
                line(p, 19, 18, 20, 18);
                p.addCircle(15, 6, 2, Path.Direction.CW);
                p.addCircle(9, 12, 2, Path.Direction.CW);
                p.addCircle(17, 18, 2, Path.Direction.CW);
                break;
            case CROSSHAIR:
                p.addCircle(12, 12, 6.5f, Path.Direction.CW);
                p.addCircle(12, 12, 2, Path.Direction.CW);
                line(p, 12, 2, 12, 5);
                line(p, 12, 19, 12, 22);
                line(p, 2, 12, 5, 12);
                line(p, 19, 12, 22, 12);
                break;
            case SEARCH:
                p.addCircle(11, 11, 6.5f, Path.Direction.CW);
                line(p, 20, 20, 15.8f, 15.8f);
                break;
            case BACK:
                p.moveTo(9, 5);
                p.lineTo(16, 12);
                p.lineTo(9, 19);
                break;
            case CHECK:
                p.moveTo(5, 12.5f);
                p.lineTo(9.5f, 17);
                p.lineTo(19, 7);
                break;
            case NAV:
                p.moveTo(12, 3);
                p.lineTo(19, 20);
                p.lineTo(12, 16);
                p.lineTo(5, 20);
                p.close();
                break;
            case TRASH:
                line(p, 4, 7, 20, 7);
                p.moveTo(9, 7);
                p.lineTo(9, 4.5f);
                p.lineTo(15, 4.5f);
                p.lineTo(15, 7);
                p.moveTo(6.5f, 7);
                p.lineTo(7.5f, 20);
                p.lineTo(16.5f, 20);
                p.lineTo(17.5f, 7);
                break;
            case EDIT:
                p.moveTo(4, 20);
                p.lineTo(8, 20);
                p.lineTo(19, 9);
                p.lineTo(15, 5);
                p.lineTo(4, 16);
                p.close();
                break;
            case MUTE:
            case BELL:
                p.moveTo(6, 16);
                p.lineTo(6, 11);
                p.arcTo(new RectF(6, 5, 18, 17), 180, 180, false);
                p.lineTo(18, 16);
                p.lineTo(20, 18);
                p.lineTo(4, 18);
                p.close();
                p.moveTo(10, 20.5f);
                p.arcTo(new RectF(10, 18.5f, 14, 22.5f), 180, -180, false);
                if (k == MUTE) line(p, 4, 4, 20, 20);
                break;
            case MAP:
                p.moveTo(3, 6);
                p.lineTo(9, 4);
                p.lineTo(15, 6);
                p.lineTo(21, 4);
                p.lineTo(21, 18);
                p.lineTo(15, 20);
                p.lineTo(9, 18);
                p.lineTo(3, 20);
                p.close();
                line(p, 9, 4, 9, 18);
                line(p, 15, 6, 15, 20);
                break;
            case FIXED:
                // A camera on a pole.
                p.addRoundRect(new RectF(3, 4, 15, 12.5f), 2, 2, Path.Direction.CW);
                p.addCircle(8.5f, 8.25f, 2.1f, Path.Direction.CW);
                p.moveTo(15, 6.5f);
                p.lineTo(20, 4.5f);
                p.lineTo(20, 12);
                p.lineTo(15, 10);
                line(p, 9, 12.5f, 9, 21);
                line(p, 5.5f, 21, 12.5f, 21);
                break;
            case LIMIT:
                p.addCircle(12, 12, 9, Path.Direction.CW);
                p.addCircle(12, 12, 5.5f, Path.Direction.CW);
                break;
            case ARROW:
                p.moveTo(12, 3);
                p.lineTo(18, 11);
                p.moveTo(12, 3);
                p.lineTo(6, 11);
                line(p, 12, 3, 12, 21);
                break;
            case PLAY:
                p.moveTo(8, 5);
                p.lineTo(19, 12);
                p.lineTo(8, 19);
                p.close();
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
