package com.carunit.cams;

/** Distances and directions on the ground (metres and degrees). */
final class Geo {
    static final double R = 6371008.8;
    static final double M_PER_DEG = Math.PI * R / 180.0;

    private Geo() {}

    /** Great-circle distance in metres. */
    static double dist(double lat1, double lng1, double lat2, double lng2) {
        double p1 = Math.toRadians(lat1);
        double p2 = Math.toRadians(lat2);
        double dp = p2 - p1;
        double dl = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dp / 2) * Math.sin(dp / 2) + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2) * Math.sin(dl / 2);
        return 2 * R * Math.asin(Math.min(1, Math.sqrt(a)));
    }

    /** Direction from the first point to the second, 0..360 clockwise from north. */
    static double bearing(double lat1, double lng1, double lat2, double lng2) {
        double p1 = Math.toRadians(lat1);
        double p2 = Math.toRadians(lat2);
        double dl = Math.toRadians(lng2 - lng1);
        double y = Math.sin(dl) * Math.cos(p2);
        double x = Math.cos(p1) * Math.sin(p2) - Math.sin(p1) * Math.cos(p2) * Math.cos(dl);
        return (Math.toDegrees(Math.atan2(y, x)) + 360.0) % 360.0;
    }

    /** Smallest angle between two directions, 0..180. */
    static double diff(double a, double b) {
        double d = Math.abs(((a - b) % 360.0 + 360.0) % 360.0);
        return d > 180 ? 360 - d : d;
    }

    /**
     * Distance in metres from point p to the segment a-b, using a flat projection around p
     * (exact enough for the few hundred metres this is used for). out[0] = distance,
     * out[1] = segment direction in degrees, out[2] = 0..1 position along the segment.
     */
    static void toSegment(double plat, double plng, double alat, double alng, double blat, double blng, double[] out) {
        double k = Math.cos(Math.toRadians(plat));
        double ax = (alng - plng) * k * M_PER_DEG;
        double ay = (alat - plat) * M_PER_DEG;
        double bx = (blng - plng) * k * M_PER_DEG;
        double by = (blat - plat) * M_PER_DEG;
        double dx = bx - ax;
        double dy = by - ay;
        double len2 = dx * dx + dy * dy;
        double t = len2 <= 1e-9 ? 0 : -(ax * dx + ay * dy) / len2;
        if (t < 0) t = 0;
        else if (t > 1) t = 1;
        double cx = ax + t * dx;
        double cy = ay + t * dy;
        out[0] = Math.sqrt(cx * cx + cy * cy);
        out[1] = (Math.toDegrees(Math.atan2(dx, dy)) + 360.0) % 360.0;
        out[2] = t;
    }
}
