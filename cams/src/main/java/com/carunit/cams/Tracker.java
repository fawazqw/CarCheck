package com.carunit.cams;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Looper;

/** Keeps GPS fixes coming once a second while the unit is on, and hands them to the engine. */
public class Tracker extends Service implements LocationListener {
    private static final String CHANNEL = "tracking";
    static volatile boolean running;

    private LocationManager lm;

    static boolean canRun(Context c) {
        return c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    static void start(Context c) {
        start(c, false);
    }

    /** again: also when it is running, so it picks up the windows (after the permission was given). */
    static void start(Context c, boolean again) {
        if ((running && !again) || !canRun(c)) return;
        try {
            c.startForegroundService(new Intent(c, Tracker.class));
        } catch (Throwable ignored) {
            // tried again from the next screen or service start
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        startForeground(1, notification());
        running = true;
        lm = (LocationManager) getSystemService(LOCATION_SERVICE);
        try {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, this, Looper.getMainLooper());
        } catch (SecurityException | IllegalArgumentException e) {
            stopSelf();
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        OverlayHost.startWithPermission(this);
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        running = false;
        OverlayHost.serviceGone(this);
        try {
            if (lm != null) lm.removeUpdates(this);
        } catch (Throwable ignored) {
            // already removed
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onLocationChanged(Location location) {
        if (location != null) Core.get(this).onFix(location);
    }

    @Override
    public void onStatusChanged(String provider, int status, Bundle extras) {
        // not needed
    }

    @Override
    public void onProviderEnabled(String provider) {
        // not needed
    }

    @Override
    public void onProviderDisabled(String provider) {
        // not needed
    }

    private Notification notification() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null && nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "تنبيهات الكاميرات", NotificationManager.IMPORTANCE_MIN);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("الكاميرات شغّال")
                .setContentText("يتابع موقعك عشان التنبيهات ولوحة السرعة")
                .setContentIntent(open)
                .setOngoing(true)
                .build();
    }
}
