package com.carunit.home;

import android.Manifest;
import android.content.ContentResolver;
import android.content.Context;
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
import android.widget.FrameLayout;

import java.util.Calendar;
import java.util.TimeZone;

/**
 * Draws the dimming layer, the floating brightness button and its panel above every app and
 * switches between the day and night levels at sunset and sunrise. It runs from the launcher with
 * the "display over other apps" permission (which stays granted when the unit restarts), or from
 * the accessibility service when that permission is missing. With the accessibility service on it
 * also lifts the dimming while a reverse-camera screen is in front.
 */
final class DimHost implements Panel.Host {

    static DimHost instance;

    private final Context ctx;
    private final int windowType;
    /** Started by the accessibility service (rather than with the overlay permission). */
    final boolean viaAccessibility;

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
    /** Our own rear camera screen is up (it runs in another process and says so). */
    private boolean rearShown;
    private final Runnable rearGone = new Runnable() {
        @Override
        public void run() {
            rearShown = false;
            applyDim();
        }
    };
    /**
     * Notes which camera the unit's own reverse screen opens, without opening any: it is the one to
     * show on the button, and the diary then says what reverse really does on this unit.
     */
    private final android.hardware.camera2.CameraManager.AvailabilityCallback cameras =
            new android.hardware.camera2.CameraManager.AvailabilityCallback() {
                private final java.util.Map<String, Long> busy = new java.util.HashMap<>();

                @Override
                public void onCameraUnavailable(String id) {
                    if (rearShown || busy.containsKey(id)) return;
                    busy.put(id, android.os.SystemClock.elapsedRealtime());
                    Store.setUnitCamera(ctx, id);
                    com.carunit.shared.Events.add(ctx, "المسجل فتح كاميرا " + id + " (ريوس أو تطبيق ثاني)");
                }

                @Override
                public void onCameraAvailable(String id) {
                    Long at = busy.remove(id);
                    if (at != null) com.carunit.shared.Events.add(ctx, "المسجل قفل كاميرا " + id + " بعد "
                            + (android.os.SystemClock.elapsedRealtime() - at) / 1000 + " ث");
                }
            };
    private final android.content.BroadcastReceiver rearReceiver = new android.content.BroadcastReceiver() {
        @Override
        public void onReceive(Context c, android.content.Intent i) {
            handler.removeCallbacks(rearGone);
            rearShown = i.getBooleanExtra("shown", false);
            // In case it never gets to say that it closed.
            if (rearShown) handler.postDelayed(rearGone, 130_000L);
            applyDim();
        }
    };
    private long lastClose;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            // Every minute: bring the cameras app back if it was closed (it binds again).
            if (CamCard.installed(ctx)) HomeActivity.bindCams(ctx.getApplicationContext());
            autoCheck(false);
            handler.postDelayed(this, 60_000L);
        }
    };

    static boolean canDraw(Context c) {
        try {
            return Settings.canDrawOverlays(c);
        } catch (Throwable t) {
            return false;
        }
    }

    /** A name that sounds like the unit's own camera screen (for the report). */
    static boolean cameraName(String name) {
        if (name == null) return false;
        String low = name.toLowerCase(java.util.Locale.US);
        for (String w : CAMERA_WORDS) if (low.contains(w)) return true;
        return low.contains("avin") || low.contains("cvbs") || low.contains(".ahd") || low.contains("dvr");
    }

    private DimHost(Context c, int type, boolean viaA11y) {
        ctx = c;
        windowType = type;
        viaAccessibility = viaA11y;
    }

    /** From the launcher itself: run with the "display over other apps" permission when it is granted. */
    static synchronized void startWithPermission(Context c) {
        if (!canDraw(c)) return;
        DimHost h = instance;
        if (h != null && !h.viaAccessibility) return;
        if (h != null) h.stop();
        new DimHost(c.getApplicationContext(), WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, false).start();
    }

    /** From the accessibility service: run from it only when the overlay permission is missing. */
    static synchronized void startWithAccessibility(Context service) {
        if (instance != null) return;
        if (canDraw(service)) {
            startWithPermission(service);
            return;
        }
        new DimHost(service, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, true).start();
    }

    static synchronized void serviceGone(Context service) {
        DimHost h = instance;
        if (h != null && h.ctx == service) h.stop();
    }

    private void start() {
        instance = this;
        U.init(ctx);
        wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
        level = Store.clamp(Store.level(ctx));
        try {
            addDim();
        } catch (Throwable ignored) {
            dimView = null;
        }
        if (Store.handleOn(ctx)) showHandle(true);
        try {
            ((android.hardware.camera2.CameraManager) ctx.getSystemService(Context.CAMERA_SERVICE)).registerAvailabilityCallback(cameras, handler);
        } catch (Throwable ignored) {
            // only the note is missing
        }
        try {
            ctx.registerReceiver(rearReceiver, new android.content.IntentFilter(RearCamActivity.SHOWN), CamCard.PERMISSION, handler);
        } catch (Throwable ignored) {
            // the rear camera only stays as dark as the rest
        }
        applySystem();
        applyDim();
        autoCheck(true);
        handler.removeCallbacks(tick);
        handler.postDelayed(tick, 60_000L);
    }

    /** What the accessibility service saw come to the front (only when it is on): lift the dimming on the reverse camera. */
    static void onWindow(String key) {
        DimHost h = instance;
        if (h == null) return;
        for (String w : TRANSIENT_WORDS) if (key.contains(w)) return;
        boolean cam = false;
        if (Store.cameraPause(h.ctx)) {
            for (String w : CAMERA_WORDS) {
                if (key.contains(w)) {
                    cam = true;
                    break;
                }
            }
        }
        if (cam != h.cameraActive) {
            h.cameraActive = cam;
            if (cam) h.hidePanel();
            h.applyDim();
        }
    }

    void stop() {
        cleanup();
    }

    private void cleanup() {
        handler.removeCallbacksAndMessages(null);
        try {
            ((android.hardware.camera2.CameraManager) ctx.getSystemService(Context.CAMERA_SERVICE)).unregisterAvailabilityCallback(cameras);
        } catch (Throwable ignored) {
            // not registered
        }
        try {
            ctx.unregisterReceiver(rearReceiver);
        } catch (Throwable ignored) {
            // not registered
        }
        removeView(panel == null ? null : panel.root);
        panel = null;
        removeView(handle);
        handle = null;
        removeView(dimView);
        dimView = null;
        if (instance == this) instance = null;
        DimStateProvider.set(ctx, 0f);
        wm = null;
    }

    // ---------------------------------------------------------------- public controls

    /** For the report: what the dimming is doing now. */
    String state() {
        return "via " + (viaAccessibility ? "accessibility" : "overlay permission") + " · type " + windowType
                + " · level " + level + " · dim window " + (dimView != null) + " · handle " + (handle != null)
                + " · reverse camera " + cameraActive + " · our rear screen " + rearShown;
    }

    int level() {
        return level;
    }

    void setLevel(int v, boolean save) {
        level = Store.clamp(v);
        applySystem();
        applyDim();
        if (save) Store.setLevel(ctx, level);
        if (panel != null) panel.set(level, Store.auto(ctx));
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
        Store.setPeriod(ctx, "");
        autoCheck(true);
    }

    // ---------------------------------------------------------------- Panel.Host

    @Override
    public void onLevel(int lv, boolean done) {
        setLevel(lv, done);
    }

    @Override
    public void onAuto(boolean on) {
        Store.setAuto(ctx, on);
        if (on) autoCheck(true);
    }

    @Override
    public void onRear() {
        hidePanel();
        openRear(ctx);
    }

    static void openRear(Context c) {
        // Before the camera opens, so that it is not taken for the unit's own reverse screen.
        if (instance != null) {
            instance.rearShown = true;
            instance.handler.removeCallbacks(instance.rearGone);
            instance.handler.postDelayed(instance.rearGone, 130_000L);
        }
        try {
            c.startActivity(new android.content.Intent(c, RearCamActivity.class).putExtra("first", Store.unitCamera(c))
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_ACTIVITY_NO_ANIMATION));
        } catch (Throwable t) {
            com.carunit.shared.Events.add(c, "ما قدرت أفتح شاشة الكاميرا الخلفية: " + t);
        }
    }

    @Override
    public void onMark() {
        hidePanel();
        com.carunit.shared.Events.add(ctx, "★★ ضغطت «صار شي الحين»");
        try {
            ctx.sendBroadcast(new android.content.Intent("com.carunit.home.MARK")
                    .setComponent(new android.content.ComponentName(CamCard.CAMS, CamCard.CAMS + ".HomeShown"))
                    .addFlags(android.content.Intent.FLAG_INCLUDE_STOPPED_PACKAGES), CamCard.PERMISSION);
        } catch (Throwable ignored) {
            // ours has it
        }
        android.widget.Toast.makeText(ctx, "سجّلت اللحظة. كمّل طريقك، وصدّر السجل بعدين.", android.widget.Toast.LENGTH_LONG).show();
    }

    @Override
    public void onClose() {
        hidePanel();
        lastClose = SystemClock.uptimeMillis();
    }

    // ---------------------------------------------------------------- windows

    private WindowManager.LayoutParams overlay(int w, int h, int flags) {
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                w, h, windowType, flags, PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.LEFT;
        return p;
    }

    private void addDim() {
        Point real = new Point();
        wm.getDefaultDisplay().getRealSize(real);
        WindowManager.LayoutParams p = overlay(real.x + 200, real.y + 200,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
        p.x = -100;
        p.y = -100;
        dimView = new View(ctx);
        dimView.setBackgroundColor(Color.TRANSPARENT);
        wm.addView(dimView, p);
    }

    private void addHandle() {
        final FrameLayout h = new FrameLayout(ctx);
        h.setBackground(U.box(0xE6141414, 0xFF2E2E2E, 23));
        h.setContentDescription("التحكم بالسطوع");
        h.addView(new IconView(ctx, IconView.SUN, U.ACCENT), new FrameLayout.LayoutParams(U.u(26), U.u(26), Gravity.CENTER));
        Point real = new Point();
        wm.getDefaultDisplay().getRealSize(real);
        final int hh = U.u(92);
        final int maxY = Math.max(0, real.y - hh);
        int y = Store.handleY(ctx);
        if (y < 0 || y > maxY) y = (real.y - hh) / 2;
        handleLp = overlay(U.u(46), hh,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
        handleLp.x = U.u(4);
        handleLp.y = y;
        final int slop = ViewConfiguration.get(ctx).getScaledTouchSlop();
        h.setOnTouchListener(new View.OnTouchListener() {
            float downY;
            int startY;
            boolean dragging;
            boolean held;
            /** Held: the rear camera right away, over any app. */
            final Runnable hold = new Runnable() {
                @Override
                public void run() {
                    held = true;
                    h.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                    onRear();
                }
            };

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downY = e.getRawY();
                        startY = handleLp.y;
                        dragging = false;
                        held = false;
                        handler.postDelayed(hold, 700);
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dy = e.getRawY() - downY;
                        if (!dragging && !held && Math.abs(dy) > slop) {
                            dragging = true;
                            handler.removeCallbacks(hold);
                        }
                        if (dragging) {
                            handleLp.y = Math.max(0, Math.min(maxY, startY + Math.round(dy)));
                            try {
                                wm.updateViewLayout(h, handleLp);
                            } catch (Throwable ignored) {
                                // window gone
                            }
                        }
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        handler.removeCallbacks(hold);
                        return true;
                    case MotionEvent.ACTION_UP:
                        handler.removeCallbacks(hold);
                        if (held) return true;
                        if (dragging) Store.setHandleY(ctx, handleLp.y);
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
        panel = new Panel(ctx, this, level, Store.auto(ctx));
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
            if (!Settings.System.canWrite(ctx)) return;
            ContentResolver cr = ctx.getContentResolver();
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, Store.sys(level));
        } catch (Throwable ignored) {
            // some units lock this setting
        }
    }

    private void applyDim() {
        if (dimView == null) return;
        float a = cameraActive || rearShown && Store.cameraPause(ctx) ? 0f : Store.dim(level);
        dimView.setBackgroundColor(Color.argb(Math.round(a * 255f), 0, 0, 0));
        // By day there is nothing to darken: without the layer over the whole screen every app draws lighter.
        dimView.setVisibility(a > 0.004f ? View.VISIBLE : View.GONE);
        DimStateProvider.set(ctx, a);
    }

    // ---------------------------------------------------------------- day and night

    private void autoCheck(boolean force) {
        if (!Store.auto(ctx)) return;
        // Just started, and the clock is still months back: the wrong time would light the screen up at night.
        if (Clock.unsure(ctx, Clock.now(), Clock.bySatellites())) return;
        String now = isNightNow() ? "night" : "day";
        String last = Store.period(ctx);
        if (now.equals(last) && !(force && last.isEmpty())) return;
        Store.setPeriod(ctx, now);
        setLevel("night".equals(now) ? Store.nightLevel(ctx) : Store.dayLevel(ctx), true);
    }

    private boolean isNightNow() {
        refreshLocation();
        double lat;
        double lng;
        if (Store.hasLocation(ctx)) {
            lat = Store.lat(ctx);
            lng = Store.lng(ctx);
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
        Calendar now = Calendar.getInstance();
        now.setTimeInMillis(Clock.now());
        return Sun.isNight(now, lat, lng);
    }

    private void refreshLocation() {
        if (Store.hasLocation(ctx) && System.currentTimeMillis() - Store.locTime(ctx) < 6 * 3600_000L) return;
        boolean fine = ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        boolean coarse = ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        if (!fine && !coarse) return;
        try {
            LocationManager lm = (LocationManager) ctx.getSystemService(Context.LOCATION_SERVICE);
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
            if (best != null) Store.setLocation(ctx, best.getLatitude(), best.getLongitude());
        } catch (Throwable ignored) {
            // keep the last known value
        }
    }
}
