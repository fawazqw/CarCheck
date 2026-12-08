package com.carunit.cams;

/** One camera site from the sites file or added in the app. */
final class Site {
    /** Speed cameras move between the possible sites. */
    static final int SPEED = 0;
    /** Seat belt and phone cameras (fixed). */
    static final int BELT = 1;
    /** Traffic light cameras (fixed); they also catch speed at a fixed 80. */
    static final int SIGNAL = 2;

    /** A possible speed site with no camera seen there yet. */
    static final int POTENTIAL = 0;
    /** A speed site the user confirmed. */
    static final int CONFIRMED = 1;

    static final int SIGNAL_DETECT = 80;

    String id = "";
    double lat;
    double lng;
    int type = SPEED;
    /** Road speed limit, 0 when unknown. */
    int road;
    /** Detection speed from the file, 0 to work it out from the road speed. */
    int detect;
    /** Direction the camera watches (degrees), -1 for both ways. */
    int bearing = -1;
    int status = POTENTIAL;
    long confirmedAt;
    boolean muted;
    boolean manual;
    String note = "";
    /** Road this site sits on (from the roads data), "" when none, null when not worked out yet. */
    String roadKey;
    /** Travel direction of the one-way carriageway the site sits on, -1 when the road is two-way. */
    int autoBearing = -1;

    Site copy() {
        Site s = new Site();
        s.id = id;
        s.lat = lat;
        s.lng = lng;
        s.type = type;
        s.road = road;
        s.detect = detect;
        s.bearing = bearing;
        s.status = status;
        s.confirmedAt = confirmedAt;
        s.muted = muted;
        s.manual = manual;
        s.note = note;
        s.roadKey = roadKey;
        s.autoBearing = autoBearing;
        return s;
    }

    /** Fixed cameras are always there; a speed site only once it is confirmed. */
    boolean confirmed() {
        return type != SPEED || status == CONFIRMED;
    }

    /** The direction the camera watches: from the file, else from its one-way carriageway. */
    int watchBearing() {
        return bearing >= 0 ? bearing : autoBearing;
    }

    boolean potential() {
        return type == SPEED && status != CONFIRMED;
    }

    /** Speed that triggers the camera: the file's value, 80 for lights, else the road speed plus pct. */
    int detectSpeed(int pct) {
        if (type == BELT) return 0;
        if (detect > 0) return detect;
        if (type == SIGNAL) return SIGNAL_DETECT;
        if (road <= 0) return 0;
        return (int) Math.round(road * (100 + pct) / 100.0);
    }

    String typeName() {
        switch (type) {
            case BELT:
                return "حزام وجوال";
            case SIGNAL:
                return "إشارة";
            default:
                return "سرعة";
        }
    }

    static int parseType(String raw) {
        String n = Text.norm(raw);
        if (n.isEmpty()) return SPEED;
        if (n.contains("اشار") || n.contains("signal") || n.contains("light") || n.contains("red")) return SIGNAL;
        if (n.contains("حزام") || n.contains("جوال") || n.contains("هاتف") || n.contains("belt")
                || n.contains("phone") || n.contains("mobile") || n.contains("seat")) return BELT;
        return SPEED;
    }
}
