package com.carunit.cams;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;

/** The hardest jolt lately, when the unit has a motion sensor: a unit that goes off after bumps has a loose wire. */
final class Shake implements SensorEventListener {
    private final SensorManager sm;
    private final Sensor sensor;
    private float rest = 9.8f;
    private float top;

    Shake(Context c) {
        sm = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
        sensor = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
    }

    boolean start(Handler h) {
        try {
            return sensor != null && sm.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI, h);
        } catch (Throwable t) {
            return false;
        }
    }

    void stop() {
        if (sensor != null) sm.unregisterListener(this);
    }

    /** In tenths of m/s² since the last call, -1 without a sensor. */
    synchronized int take() {
        if (sensor == null) return -1;
        int v = Math.round(top * 10);
        top = 0;
        return v;
    }

    @Override
    public synchronized void onSensorChanged(SensorEvent e) {
        float g = (float) Math.sqrt(e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2]);
        top = Math.max(top, Math.abs(g - rest));
        rest += (g - rest) * 0.02f;
    }

    @Override
    public void onAccuracyChanged(Sensor s, int accuracy) {
        // not needed
    }
}
