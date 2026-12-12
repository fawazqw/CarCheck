package com.carunit.cams;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.net.Uri;
import android.view.accessibility.AccessibilityEvent;

import java.util.Locale;

/**
 * The accessibility service. With the "display over other apps" permission it only tells the
 * windows which app is in front (when the user turned it on); without that permission it shows
 * the windows itself, as the older versions did. It reads nothing from the screen.
 */
public class CamService extends AccessibilityService {
    static volatile boolean connected;

    static final String CARHOME = "com.carunit.home";
    static final Uri DIM_URI = Uri.parse("content://com.carunit.home.dim/state");
    private static final String[] TRANSIENT = {"com.android.systemui", "inputmethod", "keyboard", "toast", "dialog", "popup"};

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        connected = true;
        Tracker.start(this);
        OverlayHost.startWithAccessibility(this);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e == null || e.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        String pkg = e.getPackageName() == null ? "" : e.getPackageName().toString();
        String cls = e.getClassName() == null ? "" : e.getClassName().toString();
        String key = (pkg + "/" + cls).toLowerCase(Locale.US);
        for (String w : TRANSIENT) if (key.contains(w)) return;
        if (pkg.isEmpty()) return;
        OverlayHost.onWindow(pkg, cls.endsWith("Activity"), getPackageName());
    }

    @Override
    public void onInterrupt() {
        // nothing to stop
    }

    @Override
    public boolean onUnbind(Intent intent) {
        gone();
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        gone();
        super.onDestroy();
    }

    private void gone() {
        connected = false;
        OverlayHost.serviceGone(this);
        // The location service takes the windows over when it may.
        if (Tracker.running) Tracker.start(this, true);
    }
}
