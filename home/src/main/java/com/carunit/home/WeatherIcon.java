package com.carunit.home;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** The weather pictures (sun, moon, clouds, dust, fog, rain, thunder, snow), drawn as lines. */
final class WeatherIcon extends View {
    // Each part: S (outline), F (filled) or B (filled black, then outlined), the colour, then
    // the path in a 64-unit box: M/L/C/Z, or O for a circle (cx cy r).
    private static final String[][] PARTS = {
            /* SUN */ {"SF5B83D|O32 32 11", "SF5B83D|M32 15 L32 8 M44 20 L49 15 M49 32 L56 32 M44 44 L49 49 M32 49 L32 56 M20 44 L15 49 M15 32 L8 32 M20 20 L15 15"},
            /* MOON */ {"SC9D3E6|M44.5 39 C43.11 47.57 35.48 53.72 26.81 53.26 C18.14 52.79 11.21 45.86 10.74 37.19 C10.28 28.52 16.43 20.89 25 19.5 C19.62 24.88 19.62 33.62 25 39 C30.38 44.38 39.12 44.38 44.5 39 Z"},
            /* PARTLY */ {"SF5B83D|O24 22 8", "SF5B83D|M24 9.5 L24 4.5 M32.8 13.2 L36.4 9.6 M36.5 22 L41.5 22 M15.2 30.8 L11.6 34.4 M11.5 22 L6.5 22 M15.2 13.2 L11.6 9.6", "BD0D5DB|M22 54 L50 54 C55.33 54 59.72 49.82 59.99 44.5 C60.26 39.18 56.3 34.58 51 34.05 C49.8 28.55 45.19 24.45 39.59 23.9 C33.99 23.34 28.66 26.45 26.4 31.6 C20.21 30.38 14.22 34.41 13 40.6 C11.78 46.79 15.81 52.78 22 54 Z"},
            /* PARTLY_NIGHT */ {"SC9D3E6|M26.04 20.08 C25.04 26.25 19.55 30.68 13.3 30.34 C7.06 30.01 2.07 25.02 1.74 18.78 C1.4 12.53 5.83 7.04 12 6.04 C8.12 9.92 8.12 16.2 12 20.08 C15.88 23.96 22.16 23.96 26.04 20.08 Z", "BD0D5DB|M22 54 L50 54 C55.33 54 59.72 49.82 59.99 44.5 C60.26 39.18 56.3 34.58 51 34.05 C49.8 28.55 45.19 24.45 39.59 23.9 C33.99 23.34 28.66 26.45 26.4 31.6 C20.21 30.38 14.22 34.41 13 40.6 C11.78 46.79 15.81 52.78 22 54 Z"},
            /* CLOUDY */ {"B6E7378|M9.3 34.5 L33.1 34.5 C37.63 34.5 41.36 30.95 41.59 26.43 C41.82 21.9 38.46 17.99 33.95 17.54 C32.93 12.87 29.01 9.39 24.25 8.91 C19.49 8.44 14.97 11.08 13.04 15.46 C7.78 14.43 2.68 17.85 1.65 23.11 C0.62 28.37 4.04 33.47 9.3 34.5 Z", "BD0D5DB|M22 54 L50 54 C55.33 54 59.72 49.82 59.99 44.5 C60.26 39.18 56.3 34.58 51 34.05 C49.8 28.55 45.19 24.45 39.59 23.9 C33.99 23.34 28.66 26.45 26.4 31.6 C20.21 30.38 14.22 34.41 13 40.6 C11.78 46.79 15.81 52.78 22 54 Z"},
            /* DUST */ {"SD2A679|M8 22 L38 22 C41.31 22 44 19.31 44 16 C44 12.69 41.31 10 38 10 C34.69 10 32 12.69 32 16 M6 34 L50 34 C53.31 34 56 36.69 56 40 C56 43.31 53.31 46 50 46 C46.69 46 44 43.31 44 40 M12 46 L34 46", "FD2A679|O44 46 2", "FD2A679|O54 26 2", "FD2A679|O20 56 2"},
            /* FOG */ {"BD0D5DB|M18 42 L46 42 C51.33 42 55.72 37.82 55.99 32.5 C56.26 27.18 52.3 22.58 47 22.05 C45.8 16.55 41.19 12.45 35.59 11.9 C29.99 11.34 24.66 14.45 22.4 19.6 C16.21 18.38 10.22 22.41 9 28.6 C7.78 34.79 11.81 40.78 18 42 Z", "S9AA0A6|M12 50 L52 50 M18 58 L46 58"},
            /* RAIN */ {"BD0D5DB|M18 42 L46 42 C51.33 42 55.72 37.82 55.99 32.5 C56.26 27.18 52.3 22.58 47 22.05 C45.8 16.55 41.19 12.45 35.59 11.9 C29.99 11.34 24.66 14.45 22.4 19.6 C16.21 18.38 10.22 22.41 9 28.6 C7.78 34.79 11.81 40.78 18 42 Z", "S5AA9E6|M24 48 L21 57 M34 48 L31 57 M44 48 L41 57"},
            /* THUNDER */ {"BD0D5DB|M18 42 L46 42 C51.33 42 55.72 37.82 55.99 32.5 C56.26 27.18 52.3 22.58 47 22.05 C45.8 16.55 41.19 12.45 35.59 11.9 C29.99 11.34 24.66 14.45 22.4 19.6 C16.21 18.38 10.22 22.41 9 28.6 C7.78 34.79 11.81 40.78 18 42 Z", "FF5B83D|M35 44 L26 56 L32.5 56 L29 64 L41 50 L34.5 50 L38 44 Z"},
            /* SNOW */ {"BD0D5DB|M18 42 L46 42 C51.33 42 55.72 37.82 55.99 32.5 C56.26 27.18 52.3 22.58 47 22.05 C45.8 16.55 41.19 12.45 35.59 11.9 C29.99 11.34 24.66 14.45 22.4 19.6 C16.21 18.38 10.22 22.41 9 28.6 C7.78 34.79 11.81 40.78 18 42 Z", "SE8EEF5|M23 48 L23 56 M19 52 L27 52 M33 52 L33 60 M29 56 L37 56 M43 48 L43 56 M39 52 L47 52"}
    };

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path[][] paths = new Path[PARTS.length][];
    private int kind = Weather.SUN;

    WeatherIcon(Context c) {
        super(c);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void setKind(int k) {
        if (k < 0 || k >= PARTS.length || k == kind) return;
        kind = k;
        invalidate();
    }

    private Path[] paths(int k) {
        if (paths[k] == null) {
            Path[] out = new Path[PARTS[k].length];
            for (int i = 0; i < out.length; i++) out[i] = parse(PARTS[k][i].substring(PARTS[k][i].indexOf('|') + 1));
            paths[k] = out;
        }
        return paths[k];
    }

    @Override
    protected void onDraw(Canvas c) {
        float s = Math.min(getWidth(), getHeight()) / 64f;
        if (s <= 0) return;
        c.save();
        c.translate((getWidth() - 64 * s) / 2f, (getHeight() - 64 * s) / 2f);
        c.scale(s, s);
        Path[] ps = paths(kind);
        for (int i = 0; i < ps.length; i++) {
            String part = PARTS[kind][i];
            char type = part.charAt(0);
            int color = Color.parseColor("#" + part.substring(1, 7));
            if (type == 'F' || type == 'B') {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(type == 'B' ? 0xFF000000 : color);
                c.drawPath(ps[i], paint);
            }
            if (type == 'S' || type == 'B') {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(3.2f);
                paint.setColor(color);
                c.drawPath(ps[i], paint);
            }
        }
        c.restore();
    }

    private static Path parse(String d) {
        Path p = new Path();
        String[] t = d.trim().split("\\s+");
        int i = 0;
        while (i < t.length) {
            String tok = t[i];
            char cmd = tok.charAt(0);
            String first = tok.substring(1);
            switch (cmd) {
                case 'O': {
                    float cx = Float.parseFloat(first);
                    float cy = Float.parseFloat(t[i + 1]);
                    float r = Float.parseFloat(t[i + 2]);
                    p.addCircle(cx, cy, r, Path.Direction.CW);
                    i += 3;
                    break;
                }
                case 'M':
                    p.moveTo(Float.parseFloat(first), Float.parseFloat(t[i + 1]));
                    i += 2;
                    break;
                case 'L':
                    p.lineTo(Float.parseFloat(first), Float.parseFloat(t[i + 1]));
                    i += 2;
                    break;
                case 'C':
                    p.cubicTo(Float.parseFloat(first), Float.parseFloat(t[i + 1]), Float.parseFloat(t[i + 2]),
                            Float.parseFloat(t[i + 3]), Float.parseFloat(t[i + 4]), Float.parseFloat(t[i + 5]));
                    i += 6;
                    break;
                case 'Z':
                    p.close();
                    i += 1;
                    break;
                default:
                    i += 1;
            }
        }
        return p;
    }
}
