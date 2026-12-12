package com.carunit.home;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.view.accessibility.AccessibilityEvent;

import java.util.Locale;

/**
 * The accessibility service: it shows the dimming itself only when the launcher may not draw over
 * other apps, and otherwise just tells it when a reverse-camera screen comes to the front.
 */
public class DimService extends AccessibilityService {
    static volatile boolean connected;

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        connected = true;
        DimHost.startWithAccessibility(this);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e == null || e.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        CharSequence pkg = e.getPackageName();
        CharSequence cls = e.getClassName();
        String key = ((pkg == null ? "" : pkg.toString()) + "/" + (cls == null ? "" : cls.toString())).toLowerCase(Locale.US);
        DimHost.onWindow(key);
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
        DimHost.serviceGone(this);
        DimHost.startWithPermission(getApplicationContext());
    }
}
