package com.carunit.cams;

import java.util.Locale;

/**
 * The car's last minute and a half, a line a second: where it was, how it moved and which road the
 * app took it to be on. Written down only when something looked wrong, so the same drive can be
 * played again and the mistake found. No Android classes, so it is tested on its own.
 */
final class Track {
    static final String HEAD = "#### ";
    private static final int SIZE = 90;

    private final long[] at = new long[SIZE];
    private final double[] lat = new double[SIZE];
    private final double[] lng = new double[SIZE];
    private final float[] kmh = new float[SIZE];
    private final float[] bearing = new float[SIZE];
    private final float[] accuracy = new float[SIZE];
    private final String[] road = new String[SIZE];
    private final int[] sure = new int[SIZE];
    private final String[] cam = new String[SIZE];
    private int next;
    private int count;

    void add(long now, double la, double ln, float speed, float dir, float acc, String on, float prob, String alert) {
        at[next] = now;
        lat[next] = la;
        lng[next] = ln;
        kmh[next] = speed;
        bearing[next] = dir;
        accuracy[next] = acc;
        road[next] = on == null ? "" : on;
        sure[next] = Math.round(prob * 100);
        cam[next] = alert == null ? "" : alert;
        next = (next + 1) % SIZE;
        count = Math.min(SIZE, count + 1);
    }

    boolean isEmpty() {
        return count == 0;
    }

    /** seconds from the event, position, speed, direction, accuracy, road and how sure, the camera counted down to. */
    String text(String why, String when, long event) {
        StringBuilder b = new StringBuilder(5000);
        b.append(HEAD).append(when).append(" · ").append(why).append('\n');
        String lastRoad = null;
        for (int k = 0; k < count; k++) {
            int i = (next - count + k + SIZE) % SIZE;
            b.append(String.format(Locale.US, "%.1f,%.5f,%.5f,%.0f,%.0f,%.0f,", (at[i] - event) / 1000f, lat[i], lng[i],
                    kmh[i], bearing[i], accuracy[i]));
            b.append(road[i].equals(lastRoad) ? "\"" : road[i].replace(',', ' ')).append(',').append(sure[i]).append(',').append(cam[i]).append('\n');
            lastRoad = road[i];
        }
        return b.toString();
    }
}
