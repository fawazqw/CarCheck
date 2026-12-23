package com.carunit.cams;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * Turns the sheets of the sites file into sites and confirmations. Columns are found by their
 * header names, in any order. A sheet with coordinates is a sites list; a sheet named
 * "المؤكدة" (or with site numbers only) is the confirmed list.
 */
final class Importer {
    static final int ID = 0;
    static final int COORD = 1;
    static final int LAT = 2;
    static final int LNG = 3;
    static final int TYPE = 4;
    static final int ROAD = 5;
    static final int DETECT = 6;
    static final int BEARING = 7;
    static final int STATUS = 8;
    static final int DATE = 9;
    static final int NOTE = 10;
    static final int BOTHWAYS = 11;
    private static final int PLACE = 12;
    private static final int ROLES = 13;

    static final class Parsed {
        final List<Site> sites = new ArrayList<>();
        final Map<String, Long> confirms = new LinkedHashMap<>();
        int skipped;
        int noDirection;
        int sitesSheets;
        int confirmSheets;
    }

    static final class Summary {
        int added;
        int updated;
        int confirmed;
        int unknownConfirms;
        int skipped;
        /** Rows marked "one way" with no direction given: kept as both ways. */
        int noDirection;
    }

    private Importer() {}

    static Parsed parse(List<Xlsx.Sheet> sheets, long now) {
        Parsed p = new Parsed();
        for (Xlsx.Sheet s : sheets) parseSheet(s, now, p);
        return p;
    }

    // ---------------------------------------------------------------- one sheet

    private static void parseSheet(Xlsx.Sheet sheet, long now, Parsed out) {
        List<List<String>> rows = sheet.rows;
        if (rows.isEmpty()) return;
        String sheetName = Text.norm(sheet.name);
        if (Text.has(sheetName, "شرح", "طريقه", "تعليمات", "مثال", "help", "readme", "instruction")) return;
        boolean confirmName = sheetName.contains("موكد") || sheetName.contains("confirm");

        int headerRow = -1;
        int[] cols = null;
        int bestScore = 0;
        for (int r = 0; r < Math.min(12, rows.size()); r++) {
            int[] c = roles(rows.get(r));
            int score = 0;
            for (int k = 0; k < ROLES; k++) if (c[k] >= 0) score++;
            if (score > bestScore) {
                bestScore = score;
                headerRow = r;
                cols = c;
            }
        }

        if (cols != null && cols[PLACE] >= 0) {
            // "الموقع" alone: coordinates when the cells look like coordinates, else the site number.
            if (looksLikeCoords(rows, headerRow + 1, cols[PLACE]) && cols[COORD] < 0) cols[COORD] = cols[PLACE];
            else if (cols[ID] < 0) cols[ID] = cols[PLACE];
        }

        boolean hasCoords = cols != null && (cols[COORD] >= 0 || (cols[LAT] >= 0 && cols[LNG] >= 0));
        if (hasCoords && !confirmName) {
            out.sitesSheets++;
            readSites(rows, headerRow + 1, cols, now, out);
            return;
        }
        if (confirmName || (cols != null && cols[ID] >= 0 && bestScore <= 3)) {
            out.confirmSheets++;
            int idCol = cols != null && cols[ID] >= 0 ? cols[ID] : 0;
            int dateCol = cols != null ? cols[DATE] : -1;
            int start = cols != null && bestScore > 0 ? headerRow + 1 : 0;
            for (int r = start; r < rows.size(); r++) {
                List<String> row = rows.get(r);
                String id = Text.cleanId(cell(row, idCol));
                if (id.isEmpty() || !id.matches(".*\\d.*")) continue;
                long t = dateCol >= 0 ? date(cell(row, dateCol), now) : now;
                out.confirms.put(id, t);
            }
        }
    }

    private static void readSites(List<List<String>> rows, int start, int[] c, long now, Parsed out) {
        for (int r = start; r < rows.size(); r++) {
            List<String> row = rows.get(r);
            if (Xlsx.blank(row)) continue;
            double[] ll = c[COORD] >= 0 ? Text.coord(cell(row, c[COORD])) : null;
            if (ll == null && c[LAT] >= 0 && c[LNG] >= 0) ll = Text.latLng(cell(row, c[LAT]), cell(row, c[LNG]));
            if (ll == null) {
                out.skipped++;
                continue;
            }
            Site s = new Site();
            s.lat = ll[0];
            s.lng = ll[1];
            String id = c[ID] >= 0 ? Text.cleanId(cell(row, c[ID])) : "";
            s.id = id.isEmpty() ? String.format(Locale.US, "%.5f,%.5f", s.lat, s.lng) : id;
            s.type = c[TYPE] >= 0 ? Site.parseType(cell(row, c[TYPE])) : Site.SPEED;
            int road = c[ROAD] >= 0 ? Text.parseInt(cell(row, c[ROAD])) : 0;
            s.road = road >= 10 && road <= 160 ? road : 0;
            int det = c[DETECT] >= 0 ? Text.parseInt(cell(row, c[DETECT])) : 0;
            s.detect = det >= 10 && det <= 220 ? det : 0;
            String dirRaw = c[BEARING] >= 0 ? cell(row, c[BEARING]) : "";
            s.bearing = Text.bothWays(dirRaw) ? Site.BOTH : Text.bearing(dirRaw);
            String both = c[BOTHWAYS] >= 0 ? cell(row, c[BOTHWAYS]) : "";
            if (Text.yes(both)) {
                s.bearing = Site.BOTH;
            } else if (Text.no(both) && s.bearing < 0) {
                s.bearing = Site.BOTH;
                out.noDirection++;
            }
            s.note = c[NOTE] >= 0 ? cell(row, c[NOTE]).trim() : "";
            if (c[STATUS] >= 0 && Text.yes(cell(row, c[STATUS]))) {
                long t = c[DATE] >= 0 ? date(cell(row, c[DATE]), now) : now;
                out.confirms.put(s.id, t);
            }
            out.sites.add(s);
        }
    }

    // ---------------------------------------------------------------- headers

    static int[] roles(List<String> row) {
        int[] c = new int[ROLES];
        for (int k = 0; k < ROLES; k++) c[k] = -1;
        for (int i = 0; i < row.size(); i++) {
            int r = role(row.get(i));
            if (r >= 0 && c[r] < 0) c[r] = i;
        }
        return c;
    }

    static int role(String header) {
        String n = Text.norm(header);
        if (n.isEmpty() || n.length() > 40) return -1;
        if (Text.has(n, "رصد", "detect", "trigger")) return DETECT;
        if (Text.has(n, "خطالعرض", "latitude") || n.equals("lat") || n.equals("العرض") || n.equals("y")) return LAT;
        if (Text.has(n, "خطالطول", "longitude") || n.equals("lng") || n.equals("lon") || n.equals("long")
                || n.equals("الطول") || n.equals("x")) return LNG;
        if (Text.has(n, "احداث", "coord", "location", "latlng", "رابط", "link", "url", "gps", "جغرافي", "خريطه", "map")) return COORD;
        if (Text.has(n, "سرعه", "speed", "limit", "الحد")) return ROAD;
        if (Text.has(n, "تاريخ", "date")) return DATE;
        if (Text.has(n, "حاله", "موكد", "status", "confirm", "تاكيد")) return STATUS;
        if (Text.has(n, "اتجاهين", "الاتجاهين", "both", "twoway", "bidirection", "بالاتجاهين")) return BOTHWAYS;
        if (Text.has(n, "اتجاه", "direction", "bearing", "heading")) return BEARING;
        if (Text.has(n, "نوع", "type", "category", "تصنيف", "الفئه")) return TYPE;
        if (Text.has(n, "رقم", "كود", "code", "serial", "تسلسل") || n.equals("id") || n.startsWith("site")) return ID;
        if (n.equals("الموقع") || n.equals("موقع") || n.equals("place")) return PLACE;
        if (Text.has(n, "ملاحظ", "note", "وصف", "description", "اسم", "name", "طريق", "street", "road", "شارع")) return NOTE;
        return -1;
    }

    private static boolean looksLikeCoords(List<List<String>> rows, int start, int col) {
        int seen = 0;
        int ok = 0;
        for (int r = start; r < rows.size() && seen < 20; r++) {
            String v = cell(rows.get(r), col);
            if (v.trim().isEmpty()) continue;
            seen++;
            if (Text.coord(v) != null) ok++;
        }
        return seen > 0 && ok * 2 >= seen;
    }

    private static String cell(List<String> row, int i) {
        if (i < 0 || i >= row.size() || row.get(i) == null) return "";
        return row.get(i);
    }

    // ---------------------------------------------------------------- dates

    /** An Excel date number, yyyy-mm-dd or dd/mm/yyyy; anything else is "now". Never later than now. */
    static long date(String raw, long now) {
        String s = Text.digits(raw == null ? "" : raw).trim();
        if (s.isEmpty()) return now;
        long t = -1;
        try {
            if (s.matches("\\d+(\\.\\d+)?")) {
                double serial = Double.parseDouble(s);
                if (serial > 20000 && serial < 90000) t = Math.round((serial - 25569) * 86400000.0) - TimeZone.getDefault().getOffset(now);
            } else {
                String[] p = s.split("[^0-9]+");
                List<Integer> v = new ArrayList<>();
                for (String x : p) if (!x.isEmpty()) v.add(Integer.parseInt(x));
                if (v.size() >= 3) {
                    int y;
                    int m;
                    int d;
                    if (v.get(0) > 1000) {
                        y = v.get(0);
                        m = v.get(1);
                        d = v.get(2);
                    } else {
                        d = v.get(0);
                        m = v.get(1);
                        y = v.get(2);
                    }
                    if (y >= 1900 && y < 2200 && m >= 1 && m <= 12 && d >= 1 && d <= 31) {
                        Calendar c = Calendar.getInstance();
                        c.clear();
                        c.set(y, m - 1, d, 12, 0, 0);
                        t = c.getTimeInMillis();
                    }
                }
            }
        } catch (RuntimeException ignored) {
            t = -1;
        }
        if (t <= 0 || t > now) return now;
        return t;
    }

    // ---------------------------------------------------------------- merge

    /** Adds new sites, updates known ones (keeping what the user set in the app) and applies confirmations. */
    static Summary merge(Map<String, Site> store, Parsed p) {
        Summary sum = new Summary();
        sum.skipped = p.skipped;
        sum.noDirection = p.noDirection;
        for (Site s : p.sites) {
            Site old = store.get(s.id);
            if (old == null) {
                store.put(s.id, s);
                sum.added++;
                continue;
            }
            boolean moved = Math.abs(old.lat - s.lat) > 1e-7 || Math.abs(old.lng - s.lng) > 1e-7;
            old.lat = s.lat;
            old.lng = s.lng;
            boolean other = old.type != s.type || old.road != s.road;
            if (old.type != s.type) old.status = Site.POTENTIAL;
            old.type = s.type;
            old.road = s.road;
            old.detect = s.detect;
            boolean turned = old.bearing != s.bearing;
            old.bearing = s.bearing;
            if (!s.note.isEmpty()) old.note = s.note;
            old.manual = false;
            if (moved || turned || other) old.unplace();
            sum.updated++;
        }
        for (Map.Entry<String, Long> e : p.confirms.entrySet()) {
            Site s = store.get(e.getKey());
            if (s == null) {
                sum.unknownConfirms++;
                continue;
            }
            if (s.type == Site.SPEED) {
                s.status = Site.CONFIRMED;
                s.confirmedAt = Math.max(s.confirmedAt, e.getValue());
            }
            sum.confirmed++;
        }
        return sum;
    }
}
