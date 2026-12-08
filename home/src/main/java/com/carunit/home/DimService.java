package com.carunit.home;

import android.Manifest;
import android.accessibilityservice.AccessibilityService;
import android.content.ContentResolver;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.location.Location;
import android.location.LocationManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.FrameLayout;

import java.util.Calendar;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Draws the dimming layer, the floating brightness button and its panel above every app,
 * switches between the day and night levels at sunset and sunrise, and lifts the dimming
 * while a reverse-camera screen is in front. It listens to window changes only.
 */
public class DimService extends AccessibilityService implements Panel.Host {
    static DimService instance;

    private static final String[] CAMERA_WORDS = {
            "reverse", "revers", "backcar", "rearview", "rear_view", "carback", "backview", "avm",
            "panoram", "parking", "camera", "cam360", "360cam", "rearcam", "backsight"
    };
    private static final String[] TRANSIENT_WORDS = {
            "dialog", "toast", "popup", "inputmethod", "keyboard", "com.android.systemui"
    };

    private final Handler handler = new Handler(Looper.getMainLooper());
    private WindowManager wm;
    private View dimView;
    private View handle;
    private WindowManager.LayoutParams handleLp;
    private Panel panel;
    private int level = 100;
    private boolean cameraActive;
    private long lastClose;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            autoCheck(false);
            handler.postDelayed(this, 60_000L);
        }
    };

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        U.init(this);
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        level = Store.clamp(Store.level(this));
        try {
            addDim();
        } catch (Throwable ignored) {
            dimView = null;
        }
        if (Store.handleOn(this)) showHandle(true);
        applySystem();
        applyDim();
        autoCheck(true);
        handler.removeCallbacks(tick);
        handler.postDelayed(tick, 60_000L);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e == null || e.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        CharSequence pkg = e.getPackageName();
        CharSequence cls = e.getClassName();
        String key = ((pkg == null ? "" : pkg.toString()) + "/" + (cls == null ? "" : cls.toString())).toLowerCase(Locale.US);
        for (String w : TRANSIENT_WORDS) if (key.contains(w)) return;
        boolean cam = false;
        if (Store.cameraPause(this)) {
            for (String w : CAMERA_WORDS) {
                if (key.contains(w)) {
                    cam = true;
                    break;
                }
            }
        }
        if (cam != cameraActive) {
            cameraActive = cam;
            if (cam) hidePanel();
            applyDim();
        }
    }

    @Override
    public void onInterrupt() {
        // nothing to stop
    }

    @Override
    public boolean onUnbind(Intent intent) {
        cleanup();
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        cleanup();
        super.onDestroy();
    }

    private void cleanup() {
        handler.removeCallbacksAndMessages(null);
        removeView(panel == null ? null : panel.root);
        panel = null;
        removeView(handle);
        handle = null;
        removeView(dimView);
        dimView = null;
        if (instance == this) instance = null;
        DimStateProvider.set(this, 0f);
    }

    // ---------------------------------------------------------------- public controls

    int level() {
        return level;
    }

    void setLevel(int v, boolean save) {
        level = Store.clamp(v);
        applySystem();
        applyDim();
        if (save) Store.setLevel(this, level);
        if (panel != null) panel.set(level, Store.auto(this));
    }

    void togglePanel() {
        if (panel != null) {
            hidePanel();
            return;
        }
        // A tap on the handle first reaches the open panel as an outside touch; don't reopen it.
        if (SystemClock.uptimeMillis() - lastClose < 400) return;
        showPanel();
    }

    void showHandle(boolean on) {
        if (on && handle == null) {
            try {
                addHandle();
            } catch (Throwable ignored) {
                handle = null;
            }
        } else if (!on) {
            removeView(handle);
            handle = null;
        }
    }

    /** Apply the day or night level for the current time right away (after its settings change). */
    void reapplyAuto() {
        Store.setPeriod(this, "");
        autoCheck(true);
    }

    // ---------------------------------------------------------------- Panel.Host

    @Override
    public void onLevel(int lv, boolean done) {
        setLevel(lv, done);
    }

    @Override
    public void onAuto(boolean on) {
        Store.setAuto(this, on);
        if (on) autoCheck(true);
    }

    @Override
    public void onClose() {
        hidePanel();
        lastClose = SystemClock.uptimeMillis();
    }

    // ---------------------------------------------------------------- windows

    private WindowManager.LayoutParams overlay(int w, int h, int flags) {
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                w, h, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, flags, PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.LEFT;
        return p;
    }

    private void addDim() {
        Point real = new Point();
        wm.getDefaultDisplay().getRealSize(real);
        int big = Math.max(real.x, real.y) + 200;
        WindowManager.LayoutParams p = overlay(big, big,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
        p.x = -100;
        p.y = -100;
        dimView = new View(this);
        dimView.setBackgroundColor(Color.TRANSPARENT);
        wm.addView(dimView, p);
    }

    private void addHandle() {
        final FrameLayout h = new FrameLayout(this);
        h.setBackground(U.box(0xE6141414, 0xFF2E2E2E, 23));
        h.setContentDescription("التحكم بالسطوع");
        h.addView(new IconView(this, IconView.SUN, U.ACCENT), new FrameLayout.LayoutParams(U.u(26), U.u(26), Gravity.CENTER));
        Point real = new Point();
        wm.getDefaultDisplay().getRealSize(real);
        final int hh = U.u(92);
        final int maxY = Math.max(0, real.y - hh);
        int y = Store.handleY(this);
        if (y < 0 || y > maxY) y = (real.y - hh) / 2;
        handleLp = overlay(U.u(46), hh,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
        handleLp.x = U.u(4);
        handleLp.y = y;
        final int slop = ViewConfiguration.get(this).getScaledTouchSlop();
        h.setOnTouchListener(new View.OnTouchListener() {
            float downY;
            int startY;
            boolean dragging;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downY = e.getRawY();
                        startY = handleLp.y;
                        dragging = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dy = e.getRawY() - downY;
                        if (!dragging && Math.abs(dy) > slop) dragging = true;
                        if (dragging) {
                            handleLp.y = Math.max(0, Math.min(maxY, startY + Math.round(dy)));
                            try {
                                wm.updateViewLayout(h, handleLp);
                            } catch (Throwable ignored) {
                                // window gone
                            }
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (dragging) Store.setHandleY(DimService.this, handleLp.y);
                        else togglePanel();
                        return true;
                    default:
                        return false;
                }
            }
        });
        handle = h;
        wm.addView(h, handleLp);
    }

    private void showPanel() {
        if (panel != null || wm == null) return;
        panel = new Panel(this, this, level, Store.auto(this));
        WindowManager.LayoutParams p = overlay(U.u(560), WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
        p.x = U.u(60);
        p.y = U.u(36);
        try {
            wm.addView(panel.root, p);
        } catch (Throwable t) {
            panel = null;
        }
    }

    private void hidePanel() {
        if (panel == null) return;
        removeView(panel.root);
        panel = null;
    }

    private void removeView(View v) {
        if (v == null || wm == null) return;
        try {
            wm.removeViewImmediate(v);
        } catch (Throwable ignored) {
            // already removed
        }
    }

    // ---------------------------------------------------------------- brightness

    private void applySystem() {
        try {
            if (!Settings.System.canWrite(this)) return;
            ContentResolver cr = getContentResolver();
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, Store.sys(level));
        } catch (Throwable ignored) {
            // some units lock this setting
        }
    }

    private void applyDim() {
        if (dimView == null) return;
        float a = cameraActive ? 0f : Store.dim(level);
        dimView.setBackgroundColor(Color.argb(Math.round(a * 255f), 0, 0, 0));
        DimStateProvider.set(this, a);
    }

    // ---------------------------------------------------------------- day and night

    private void autoCheck(boolean force) {
        if (!Store.auto(this)) return;
        String now = isNightNow() ? "night" : "day";
        String last = Store.period(this);
        if (now.equals(last) && !(force && last.isEmpty())) return;
        Store.setPeriod(this, now);
        setLevel("night".equals(now) ? Store.nightLevel(this) : Store.dayLevel(this), true);
    }

    private boolean isNightNow() {
        refreshLocation();
        double lat;
        double lng;
        if (Store.hasLocation(this)) {
            lat = Store.lat(this);
            lng = Store.lng(this);
        } else {
            TimeZone tz = TimeZone.getDefault();
            if ("Asia/Riyadh".equals(tz.getID())) {
                lat = 24.71;
                lng = 46.68;
            } else {
                lat = 25.0;
                lng = tz.getRawOffset() / 3600000.0 * 15.0;
            }
        }
        return Sun.isNight(Calendar.getInstance(), lat, lng);
    }

    private void refreshLocation() {
        if (Store.hasLocation(this) && System.currentTimeMillis() - Store.locTime(this) < 6 * 3600_000L) return;
        boolean fine = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        boolean coarse = checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        if (!fine && !coarse) return;
        try {
            LocationManager lm = (LocationManager) getSystemService(LOCATION_SERVICE);
            Location best = null;
            String[] providers = {LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER};
            for (String pr : providers) {
                try {
                    Location l = lm.getLastKnownLocation(pr);
                    if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
                } catch (Throwable ignored) {
                    // provider missing or not allowed
                }
            }
            if (best != null) Store.setLocation(this, best.getLatitude(), best.getLongitude());
        } catch (Throwable ignored) {
            // keep the last known value
        }
    }
}
