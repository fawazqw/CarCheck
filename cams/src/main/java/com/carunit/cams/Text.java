package com.carunit.cams;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Text helpers for the sites file: Arabic-aware matching, numbers and coordinates. */
final class Text {
    private Text() {}

    private static final Pattern NUMBER = Pattern.compile("-?\\d+(?:\\.\\d+)?");
    private static final Pattern URL_AT = Pattern.compile("@(-?\\d+(?:\\.\\d+)?),\\s*(-?\\d+(?:\\.\\d+)?)");
    private static final Pattern URL_3D = Pattern.compile("!3d(-?\\d+(?:\\.\\d+)?)!4d(-?\\d+(?:\\.\\d+)?)");
    private static final Pattern URL_Q = Pattern.compile(
            "(?:[?&](?:q|ll|query|destination|daddr|center|sll)=)(?:loc:)?(-?\\d+(?:\\.\\d+)?)\\s*,\\s*(-?\\d+(?:\\.\\d+)?)");
    private static final Pattern DMS = Pattern.compile(
            "(\\d+(?:\\.\\d+)?)\\s*[°º]\\s*(?:(\\d+(?:\\.\\d+)?)\\s*['′’]\\s*)?(?:(\\d+(?:\\.\\d+)?)\\s*(?:\"|″|”|'')\\s*)?([NSEWnsew])?");

    /** Western digits and separators for Arabic-Indic input. */
    static String digits(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch >= '٠' && ch <= '٩') b.append((char) ('0' + (ch - '٠')));
            else if (ch >= '۰' && ch <= '۹') b.append((char) ('0' + (ch - '۰')));
            else if (ch == '٫') b.append('.');
            else if (ch == '٬' || ch == '،') b.append(',');
            else b.append(ch);
        }
        return b.toString();
    }

    /** Lower case, no spaces, marks or tatweel, one form of alef, ya and ta marbuta. */
    static String norm(String s) {
        if (s == null) return "";
        String d = digits(s).toLowerCase(Locale.ROOT);
        StringBuilder b = new StringBuilder(d.length());
        for (int i = 0; i < d.length(); i++) {
            char ch = d.charAt(i);
            if (ch == 'ـ') continue;
            if (ch >= 'ً' && ch <= 'ٟ') continue;
            if (ch == 'ٰ') continue;
            if (ch == 'أ' || ch == 'إ' || ch == 'آ' || ch == 'ٱ') ch = 'ا';
            else if (ch == 'ى') ch = 'ي';
            else if (ch == 'ة') ch = 'ه';
            else if (ch == 'ؤ') ch = 'و';
            else if (ch == 'ئ') ch = 'ي';
            if (Character.isLetterOrDigit(ch)) b.append(ch);
        }
        return b.toString();
    }

    static boolean has(String norm, String... words) {
        for (String w : words) if (norm.contains(norm(w))) return true;
        return false;
    }

    /** A site number as written: "1043.0" from a number cell becomes "1043". */
    static String cleanId(String raw) {
        String s = digits(raw == null ? "" : raw).trim().replaceAll("\\s+", " ");
        if (s.matches("-?\\d+\\.0+")) s = s.substring(0, s.indexOf('.'));
        if (s.matches("-?\\d+(\\.\\d+)?[eE]\\+?\\d+")) {
            try {
                double v = Double.parseDouble(s);
                if (v == Math.rint(v) && Math.abs(v) < 1e15) s = String.valueOf((long) v);
            } catch (NumberFormatException ignored) {
                // keep as text
            }
        }
        return s;
    }

    /** First whole number in the text, or 0. "120 كم" gives 120, "١٢٠" gives 120. */
    static int parseInt(String raw) {
        Matcher m = NUMBER.matcher(digits(raw));
        if (!m.find()) return 0;
        try {
            return (int) Math.round(Double.parseDouble(m.group()));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    static List<Double> numbers(String raw) {
        List<Double> out = new ArrayList<>();
        Matcher m = NUMBER.matcher(digits(raw));
        while (m.find()) {
            try {
                out.add(Double.parseDouble(m.group()));
            } catch (NumberFormatException ignored) {
                // skip
            }
        }
        return out;
    }

    /** Latitude and longitude from text, a Google Maps link or degrees-minutes-seconds; null if none. */
    static double[] coord(String raw) {
        if (raw == null) return null;
        String s = digits(raw).trim();
        if (s.isEmpty()) return null;
        Matcher m = URL_3D.matcher(s);
        if (m.find()) return check(m.group(1), m.group(2));
        m = URL_Q.matcher(s);
        if (m.find()) return check(m.group(1), m.group(2));
        m = URL_AT.matcher(s);
        if (m.find()) return check(m.group(1), m.group(2));
        if (s.indexOf('°') >= 0 || s.indexOf('º') >= 0) {
            double[] d = dms(s);
            if (d != null) return d;
        }
        if (s.startsWith("http")) return null;
        List<Double> n = numbers(s);
        if (n.size() < 2) return null;
        return check(n.get(0), n.get(1));
    }

    static double[] latLng(String lat, String lng) {
        List<Double> a = numbers(lat);
        List<Double> b = numbers(lng);
        if (a.isEmpty() || b.isEmpty()) return null;
        return check(a.get(0), b.get(0));
    }

    private static double[] check(String a, String b) {
        try {
            return check(Double.parseDouble(a), Double.parseDouble(b));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static double[] check(double lat, double lng) {
        // Saudi Arabia lies at 16..33 N and 34..56 E: a pair the other way round was swapped.
        if (lat >= 34 && lat <= 57 && lng >= 15 && lng <= 33) {
            double t = lat;
            lat = lng;
            lng = t;
        }
        if (Math.abs(lat) > 90 || Math.abs(lng) > 180) return null;
        if (Math.abs(lat) < 1e-9 && Math.abs(lng) < 1e-9) return null;
        return new double[]{lat, lng};
    }

    private static double[] dms(String s) {
        Matcher m = DMS.matcher(s);
        Double lat = null;
        Double lng = null;
        List<Double> plain = new ArrayList<>();
        while (m.find()) {
            double v = Double.parseDouble(m.group(1));
            if (m.group(2) != null) v += Double.parseDouble(m.group(2)) / 60.0;
            if (m.group(3) != null) v += Double.parseDouble(m.group(3)) / 3600.0;
            String h = m.group(4) == null ? "" : m.group(4).toUpperCase(Locale.ROOT);
            if (h.equals("S") || h.equals("W")) v = -v;
            if (h.equals("N") || h.equals("S")) lat = v;
            else if (h.equals("E") || h.equals("W")) lng = v;
            else plain.add(v);
        }
        for (Double v : plain) {
            if (lat == null) lat = v;
            else if (lng == null) lng = v;
        }
        if (lat == null || lng == null) return null;
        return check(lat, lng);
    }

    /** A direction in degrees from a number or a word (شمال، شرق ... N, NE ...); -1 if none. */
    static int bearing(String raw) {
        String n = norm(raw);
        if (n.isEmpty()) return -1;
        List<Double> nums = numbers(raw);
        if (!nums.isEmpty()) {
            double v = nums.get(0);
            if (v >= 0 && v <= 360) return (int) Math.round(v) % 360;
        }
        int[] pts = {0, 22, 45, 67, 90, 112, 135, 157, 180, 202, 225, 247, 270, 292, 315, 337};
        String[] codes = {"n", "nne", "ne", "ene", "e", "ese", "se", "sse", "s", "ssw", "sw", "wsw", "w", "wnw", "nw", "nnw"};
        for (int i = 0; i < codes.length; i++) if (n.equals(codes[i])) return pts[i];
        boolean north = n.contains("شمال") || n.equals("n") || n.startsWith("north") || n.equals("ne") || n.equals("nw");
        boolean south = n.contains("جنوب") || n.equals("s") || n.startsWith("south") || n.equals("se") || n.equals("sw");
        boolean east = n.contains("شرق") || n.equals("e") || n.endsWith("east") || n.equals("ne") || n.equals("se");
        boolean west = n.contains("غرب") || n.equals("w") || n.endsWith("west") || n.equals("nw") || n.equals("sw");
        if (north && east) return 45;
        if (south && east) return 135;
        if (south && west) return 225;
        if (north && west) return 315;
        if (north) return 0;
        if (east) return 90;
        if (south) return 180;
        if (west) return 270;
        return -1;
    }

    /** "الاتجاهين", "both", "كلا الاتجاهين" written in the direction column. */
    static boolean bothWays(String raw) {
        String n = norm(raw);
        return n.contains("اتجاهين") || n.contains("both") || n.contains("twoway");
    }

    static boolean no(String raw) {
        String n = norm(raw);
        if (n.isEmpty()) return false;
        return n.equals("0") || n.equals("لا") || n.equals("no") || n.equals("n") || n.equals("false")
                || n.contains("اتجاهواحد") || n.contains("oneway") || raw.contains("✗") || raw.contains("✘");
    }

    /** شمال، شمال شرق، ... for a direction in degrees. */
    static String compass(int deg) {
        String[] n = {"شمال", "شمال شرق", "شرق", "جنوب شرق", "جنوب", "جنوب غرب", "غرب", "شمال غرب"};
        int i = (int) Math.round(((deg % 360) + 360) % 360 / 45.0) % 8;
        return n[i];
    }

    static boolean yes(String raw) {
        String n = norm(raw);
        if (n.isEmpty()) return false;
        return n.equals("1") || n.contains("مؤكد") || n.contains("موكد") || n.equals("نعم") || n.equals("ايوه")
                || n.equals("yes") || n.equals("y") || n.equals("true") || n.contains("confirm") || raw.contains("✓") || raw.contains("✔");
    }
}
