package com.carunit.cams;

/**
 * Reads the position out of the receiver's own text lines (NMEA: the RMC and GGA lines). After the
 * unit is started again its system sometimes says for minutes that it uses fifteen satellites and
 * still hands over no position; the receiver's own lines are a second way to it.
 * Plain Java so it can be tested off the device.
 */
final class Nmea {
    double lat;
    double lng;
    /** Metres per second and degrees; -1 when the line had none. */
    float speed = -1;
    float bearing = -1;
    /** 0 no position, 1 satellites, 2 with corrections, 6 guessed. */
    int quality = -1;
    /** 'A' valid, 'V' not, 0 no line yet. */
    char status;
    float hdop = -1;
    /** The time of day in the last valid RMC line, as written (it has to go on for the position to be new). */
    private String time = "";
    long lines;

    /** Takes one line; true when it gives a new valid position. */
    boolean read(String line) {
        if (line == null || line.length() < 12 || line.charAt(0) != '$') return false;
        int star = line.lastIndexOf('*');
        String kind = line.substring(3, 6);
        boolean rmc = "RMC".equals(kind);
        if (!rmc && !"GGA".equals(kind)) return false;
        if (star > 0 && !sum(line, star)) return false;
        lines++;
        String[] f = (star > 0 ? line.substring(0, star) : line).split(",", -1);
        try {
            if (!rmc) {
                if (f.length < 9) return false;
                quality = f[6].isEmpty() ? 0 : Integer.parseInt(f[6]);
                hdop = f[8].isEmpty() ? -1 : Float.parseFloat(f[8]);
                return false;
            }
            if (f.length < 9) return false;
            status = f[2].isEmpty() ? 'V' : f[2].charAt(0);
            if (status != 'A' || f[3].isEmpty() || f[5].isEmpty()) return false;
            double la = degrees(f[3], 2);
            double ln = degrees(f[5], 3);
            if ("S".equals(f[4])) la = -la;
            if ("W".equals(f[6])) ln = -ln;
            if (la == 0 && ln == 0 || Math.abs(la) > 90 || Math.abs(ln) > 180) return false;
            boolean fresh = !f[1].equals(time);
            time = f[1];
            lat = la;
            lng = ln;
            speed = f[7].isEmpty() ? -1 : Float.parseFloat(f[7]) * 0.514444f;
            bearing = f[8].isEmpty() ? -1 : Float.parseFloat(f[8]) % 360;
            // 6: the receiver only guesses from the last speed.
            return fresh && quality != 6;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** "2731.2345" to degrees: the first n digits are degrees, the rest minutes. */
    private static double degrees(String s, int n) {
        return Integer.parseInt(s.substring(0, n)) + Double.parseDouble(s.substring(n)) / 60.0;
    }

    private static boolean sum(String line, int star) {
        if (line.length() < star + 3) return false;
        int x = 0;
        for (int i = 1; i < star; i++) x ^= line.charAt(i);
        try {
            return x == Integer.parseInt(line.substring(star + 1, star + 3), 16);
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /** For the diary: what the lines say. */
    String state() {
        if (lines == 0) return "ما فيه أسطر";
        return "RMC " + (status == 0 ? "—" : String.valueOf(status)) + " GGA " + quality + (hdop >= 0 ? " HDOP " + hdop : "");
    }
}
