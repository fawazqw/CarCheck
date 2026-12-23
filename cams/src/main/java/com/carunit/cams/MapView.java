package com.carunit.cams;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/** A dark map drawn from the bundled roads, with the sites and the car on top. Works offline. */
final class MapView extends View {
    interface Listener {
        void onSiteTap(Site s);

        void onLongPress(double lat, double lng);

        void onUserMoved();
    }

    private static final int[] ROAD_COLOR = {0xFF3D4653, 0xFF3D4653, 0xFF36404B, 0xFF303843, 0xFF2B323B, 0xFF262C34, 0xFF22282F};
    private static final float[] ROAD_WIDTH = {5.5f, 5f, 4.3f, 3.6f, 3f, 2.3f, 1.8f};

    private Listener listener;
    private Roads roads;
    private List<Site> sites = new ArrayList<>();
    private Site selected;

    private double cLat = 27.52;
    private double cLng = 41.69;
    private double mpp = 6;
    private boolean follow = true;
    private boolean headingUp;
    private float anchorFrac = 0.5f;

    private boolean hasMe;
    private double meLat;
    private double meLng;
    private float meHeading;
    private boolean meMoving;

    private final Paint road = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mark = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint icon = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final DashPathEffect dash;
    private final Path[] paths = new Path[7];
    private final List<Roads.Way> ways = new ArrayList<>();
    private final float[] pt = new float[2];
    private final GestureDetector gestures;
    private final ScaleGestureDetector scaler;

    MapView(Context c) {
        super(c);
        road.setStyle(Paint.Style.STROKE);
        road.setStrokeCap(Paint.Cap.ROUND);
        road.setStrokeJoin(Paint.Join.ROUND);
        mark.setStyle(Paint.Style.STROKE);
        Ico.setup(icon, U.ICON, 2f);
        dash = new DashPathEffect(new float[]{U.u(4), U.u(3)}, 0);
        for (int i = 0; i < paths.length; i++) paths[i] = new Path();
        setContentDescription("الخريطة");
        gestures = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onScroll(MotionEvent e1, MotionEvent e2, float dx, float dy) {
                pan(dx, dy);
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                zoomBy(0.5);
                return true;
            }

            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                Site s = hit(e.getX(), e.getY());
                if (listener != null) listener.onSiteTap(s);
                return true;
            }

            @Override
            public void onLongPress(MotionEvent e) {
                double[] ll = toLatLng(e.getX(), e.getY());
                if (listener != null) listener.onLongPress(ll[0], ll[1]);
            }
        });
        scaler = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector d) {
                zoomBy(1.0 / d.getScaleFactor());
                return true;
            }
        });
    }

    // ---------------------------------------------------------------- setup

    void setListener(Listener l) {
        listener = l;
    }

    void setRoads(Roads r) {
        roads = r;
        invalidate();
    }

    void setSites(List<Site> s) {
        sites = s == null ? new ArrayList<Site>() : s;
        invalidate();
    }

    void setSelected(Site s) {
        selected = s;
        invalidate();
    }

    Site selected() {
        return selected;
    }

    void setMe(double lat, double lng, float heading, boolean moving) {
        hasMe = true;
        meLat = lat;
        meLng = lng;
        meHeading = heading;
        meMoving = moving;
        if (follow) {
            cLat = lat;
            cLng = lng;
        }
        invalidate();
    }

    boolean hasMe() {
        return hasMe;
    }

    double meLat() {
        return meLat;
    }

    double meLng() {
        return meLng;
    }

    void setFollow(boolean f) {
        follow = f;
        if (f && hasMe) {
            cLat = meLat;
            cLng = meLng;
        }
        invalidate();
    }

    /** Drive mode: the car low on the screen with the road ahead pointing up. */
    void setDriveMode(boolean on) {
        headingUp = on;
        anchorFrac = on ? 0.72f : 0.5f;
        invalidate();
    }

    void center(double lat, double lng) {
        cLat = lat;
        cLng = lng;
        invalidate();
    }

    void setMpp(double m) {
        mpp = Math.max(0.6, Math.min(3000, m));
        invalidate();
    }

    private void zoomBy(double f) {
        setMpp(mpp * f);
    }

    // ---------------------------------------------------------------- projection

    private float rot() {
        return headingUp && hasMe ? meHeading : 0f;
    }

    /** Pixels for a degree east and north, turned with the map: worked out once for all the points of a frame. */
    private double lngX;
    private double lngY;
    private double latX;
    private double latY;
    private double midX;
    private double midY;

    private void prepare() {
        double perLat = Geo.M_PER_DEG / mpp;
        double perLng = perLat * Math.cos(Math.toRadians(cLat));
        double a = Math.toRadians(-rot());
        double ca = Math.cos(a);
        double sa = Math.sin(a);
        lngX = perLng * ca;
        lngY = perLng * sa;
        latX = perLat * sa;
        latY = -perLat * ca;
        midX = getWidth() / 2.0;
        midY = getHeight() * anchorFrac;
    }

    private void toScreen(double lat, double lng, float[] out) {
        double dx = lng - cLng;
        double dy = lat - cLat;
        out[0] = (float) (midX + dx * lngX + dy * latX);
        out[1] = (float) (midY + dx * lngY + dy * latY);
    }

    private double[] toLatLng(float x, float y) {
        double dx = x - getWidth() / 2.0;
        double dy = y - getHeight() * anchorFrac;
        float r = rot();
        if (r != 0f) {
            double a = Math.toRadians(r);
            double ca = Math.cos(a);
            double sa = Math.sin(a);
            double x2 = dx * ca - dy * sa;
            double y2 = dx * sa + dy * ca;
            dx = x2;
            dy = y2;
        }
        double k = Math.cos(Math.toRadians(cLat));
        double lat = cLat - dy * mpp / Geo.M_PER_DEG;
        double lng = cLng + dx * mpp / (Geo.M_PER_DEG * k);
        return new double[]{lat, lng};
    }

    private void pan(float dx, float dy) {
        follow = false;
        double[] a = toLatLng(getWidth() / 2f, getHeight() * anchorFrac);
        double[] b = toLatLng(getWidth() / 2f + dx, getHeight() * anchorFrac + dy);
        cLat += b[0] - a[0];
        cLng += b[1] - a[1];
        invalidate();
        if (listener != null) listener.onUserMoved();
    }

    private Site hit(float x, float y) {
        prepare();
        Site best = null;
        float bestD = U.u(22);
        for (Site s : sites) {
            toScreen(s.lat, s.lng, pt);
            float d = (float) Math.hypot(pt[0] - x, pt[1] - y);
            if (d < bestD) {
                bestD = d;
                best = s;
            }
        }
        return best;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        scaler.onTouchEvent(e);
        if (!scaler.isInProgress()) gestures.onTouchEvent(e);
        return true;
    }

    // ---------------------------------------------------------------- drawing

    @Override
    protected void onDraw(Canvas c) {
        c.drawColor(0xFF0F1215);
        int w = getWidth();
        int h = getHeight();
        if (w == 0 || h == 0) return;
        prepare();
        double half = Math.hypot(w, h) * mpp / 2.0 + 50;
        double dLat = half / Geo.M_PER_DEG;
        double dLng = dLat / Math.max(0.2, Math.cos(Math.toRadians(cLat)));
        drawRoads(c, cLat - dLat, cLng - dLng, cLat + dLat, cLng + dLng);
        drawSites(c);
        drawMe(c);
    }

    private void drawRoads(Canvas c, double minLat, double minLng, double maxLat, double maxLng) {
        Roads r = roads;
        if (r == null) return;
        int level = Roads.DETAIL;
        if (mpp > 30 || r.tilesFor(Roads.DETAIL, minLat, minLng, maxLat, maxLng) > 36) level = Roads.OVERVIEW;
        int maxCls = mpp > 14 ? Roads.TERTIARY : mpp > 4 ? Roads.RESIDENTIAL : Roads.SERVICE;
        ways.clear();
        try {
            r.ways(level, minLat, minLng, maxLat, maxLng, ways);
        } catch (RuntimeException e) {
            return;
        }
        for (Path p : paths) p.rewind();
        int loLat = (int) (minLat * 1e6);
        int hiLat = (int) (maxLat * 1e6);
        int loLng = (int) (minLng * 1e6);
        int hiLng = (int) (maxLng * 1e6);
        for (Roads.Way wy : ways) {
            if (wy.cls > maxCls || wy.maxLat < loLat || wy.minLat > hiLat || wy.maxLng < loLng || wy.minLng > hiLng) continue;
            Path p = paths[Math.min(6, wy.cls)];
            for (int k = 0; k < wy.lat.length; k++) {
                toScreen(wy.lat[k] / 1e6, wy.lng[k] / 1e6, pt);
                if (k == 0) p.moveTo(pt[0], pt[1]);
                else p.lineTo(pt[0], pt[1]);
            }
        }
        float zoomK = (float) Math.max(0.6, Math.min(1.6, 6.0 / mpp + 0.4));
        for (int cls = 6; cls >= 0; cls--) {
            road.setColor(ROAD_COLOR[cls]);
            road.setStrokeWidth(U.u(ROAD_WIDTH[cls]) * zoomK);
            c.drawPath(paths[cls], road);
        }
    }

    private final Path arrow = new Path();
    private final Paint label = labelPaint();

    private static Paint labelPaint() {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFF111111);
        p.setTextAlign(Paint.Align.CENTER);
        Typeface f = U.face(U.W_BOLD);
        if (f != null) p.setTypeface(f);
        p.setFakeBoldText(f == null);
        return p;
    }

    private void drawSites(Canvas c) {
        float r = U.u(11);
        for (Site s : sites) {
            toScreen(s.lat, s.lng, pt);
            if (pt[0] < -r || pt[1] < -r || pt[0] > getWidth() + r || pt[1] > getHeight() + r) continue;
            boolean sel = selected != null && selected.id.equals(s.id);
            int color = s.potential() ? 0xFF8E8E8E : U.typeColor(s.type);
            float rr = sel ? r * 1.3f : r;
            if (sel) {
                fill.setColor(U.ACCENT);
                fill.setAlpha(46);
                c.drawCircle(pt[0], pt[1], rr * 1.6f, fill);
                fill.setAlpha(255);
            }
            int wb = s.watchBearing();
            if (wb >= 0) {
                // A small arrow outside the circle: the way the watched cars go.
                c.save();
                c.rotate(wb - rot(), pt[0], pt[1]);
                Path ar = arrow;
                ar.rewind();
                float tip = rr * 1.95f;
                float base = rr * 1.3f;
                float half = rr * 0.42f;
                ar.moveTo(pt[0], pt[1] - tip);
                ar.lineTo(pt[0] + half, pt[1] - base);
                ar.lineTo(pt[0] - half, pt[1] - base);
                ar.close();
                fill.setColor(s.type == Site.LIMIT ? 0xFFE6E6E6 : color);
                fill.setAlpha(s.muted ? 110 : 255);
                c.drawPath(ar, fill);
                fill.setAlpha(255);
                c.restore();
            }
            if (s.type == Site.LIMIT) {
                // A small speed limit sign with its number.
                fill.setColor(0xFFFFFFFF);
                c.drawCircle(pt[0], pt[1], rr, fill);
                mark.setColor(U.SIGN_RED);
                mark.setPathEffect(null);
                mark.setStrokeWidth(rr * 0.24f);
                c.drawCircle(pt[0], pt[1], rr - rr * 0.12f, mark);
                if (s.road > 0) {
                    label.setTextSize(rr * (s.road >= 100 ? 0.78f : 0.95f));
                    Paint.FontMetrics fm = label.getFontMetrics();
                    c.drawText(String.valueOf(s.road), pt[0], pt[1] - (fm.ascent + fm.descent) / 2f, label);
                }
                continue;
            }
            fill.setColor(0xFF0A0A0A);
            c.drawCircle(pt[0], pt[1], rr, fill);
            mark.setColor(color);
            mark.setStrokeWidth(U.u(sel ? 2.6f : 2f));
            mark.setPathEffect(s.potential() ? dash : null);
            mark.setAlpha(s.muted ? 110 : 255);
            c.drawCircle(pt[0], pt[1], rr, mark);
            icon.setColor(color);
            icon.setAlpha(s.muted ? 110 : 255);
            icon.setStrokeWidth(2f);
            Ico.draw(c, Ico.forType(s.type), pt[0], pt[1], rr * 1.15f, icon);
        }
        mark.setPathEffect(null);
        icon.setAlpha(255);
    }

    private final Path me = new Path();

    private void drawMe(Canvas c) {
        if (!hasMe) return;
        toScreen(meLat, meLng, pt);
        fill.setColor(0xFF4E86DB);
        fill.setAlpha(50);
        c.drawCircle(pt[0], pt[1], U.u(16), fill);
        fill.setAlpha(255);
        if (meMoving) {
            c.save();
            c.rotate(meHeading - rot(), pt[0], pt[1]);
            Path a = me;
            a.rewind();
            float s = U.u(13);
            a.moveTo(pt[0], pt[1] - s);
            a.lineTo(pt[0] + s * 0.7f, pt[1] + s * 0.8f);
            a.lineTo(pt[0], pt[1] + s * 0.4f);
            a.lineTo(pt[0] - s * 0.7f, pt[1] + s * 0.8f);
            a.close();
            fill.setColor(0xFFF2F2F2);
            c.drawPath(a, fill);
            c.restore();
        } else {
            fill.setColor(0xFF4E86DB);
            c.drawCircle(pt[0], pt[1], U.u(7), fill);
            mark.setColor(0xFFF2F2F2);
            mark.setStrokeWidth(U.u(2.4f));
            c.drawCircle(pt[0], pt[1], U.u(7), mark);
        }
    }
}
