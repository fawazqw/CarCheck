package com.carunit.cams;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteOrder;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The roads of the region, read from a tiled file built from OpenStreetMap. Only the tiles
 * around the car (or the part of the map on screen) are read into memory.
 *
 * File (little endian): "HRD1", version, level count, name count, names offset; per level
 * min lat, min lng, tile size (all x1e6), rows, cols, index offset; each tile holds its ways:
 * id, name index, class, flags, point count and the points (lat, lng x1e6).
 */
final class Roads {
    static final int MOTORWAY = 0;
    static final int TRUNK = 1;
    static final int PRIMARY = 2;
    static final int SECONDARY = 3;
    static final int TERTIARY = 4;
    static final int MINOR = 5;
    static final int RESIDENTIAL = 6;

    static final int ONEWAY = 1;
    static final int ONEWAY_BACK = 2;
    static final int LINK = 4;
    /** Part of a roundabout (maps built before this flag: a closed one-way ring is one too). */
    static final int ROUNDABOUT = 8;

    static final int OVERVIEW = 0;
    static final int DETAIL = 1;

    static final class Way {
        long id;
        int name;
        int cls;
        int flags;
        int[] lat;
        int[] lng;
        int minLat;
        int maxLat;
        int minLng;
        int maxLng;
    }

    static final class Match {
        Way way;
        double dist;
        /** Direction of the matched segment as drawn (point k to k+1). */
        double bearing;
        String key;
    }

    private static final class Level {
        int minLat;
        int minLng;
        int tile;
        int rows;
        int cols;
        long index;
    }

    private final RandomAccessFile raf;
    private final MappedByteBuffer buf;
    private final Level[] levels;
    private final int[] nameOffsets;
    private final String[] names;
    private final LinkedHashMap<Long, List<Way>> cache = new LinkedHashMap<Long, List<Way>>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, List<Way>> e) {
            return size() > 40;
        }
    };

    private Roads(RandomAccessFile raf, MappedByteBuffer buf) throws IOException {
        this.raf = raf;
        this.buf = buf;
        buf.order(ByteOrder.LITTLE_ENDIAN);
        if (buf.capacity() < 24 || buf.get(0) != 'H' || buf.get(1) != 'R' || buf.get(2) != 'D' || buf.get(3) != '1') {
            throw new IOException("not a roads file");
        }
        int levelCount = buf.getInt(8);
        int nameCount = buf.getInt(12);
        long namesOff = buf.getLong(16);
        if (levelCount < 1 || levelCount > 4 || nameCount < 0) throw new IOException("bad header");
        levels = new Level[levelCount];
        int p = 24;
        for (int i = 0; i < levelCount; i++) {
            Level l = new Level();
            l.minLat = buf.getInt(p);
            l.minLng = buf.getInt(p + 4);
            l.tile = buf.getInt(p + 8);
            l.rows = buf.getInt(p + 12);
            l.cols = buf.getInt(p + 16);
            l.index = buf.getLong(p + 20);
            if (l.tile <= 0 || l.rows <= 0 || l.cols <= 0) throw new IOException("bad level");
            levels[i] = l;
            p += 28;
        }
        nameOffsets = new int[nameCount];
        names = new String[nameCount];
        int q = (int) namesOff;
        for (int i = 0; i < nameCount; i++) {
            nameOffsets[i] = q;
            int len = buf.getShort(q) & 0xFFFF;
            q += 2 + len;
        }
    }

    static Roads open(File f) throws IOException {
        RandomAccessFile raf = new RandomAccessFile(f, "r");
        try {
            FileChannel ch = raf.getChannel();
            MappedByteBuffer b = ch.map(FileChannel.MapMode.READ_ONLY, 0, ch.size());
            return new Roads(raf, b);
        } catch (IOException | RuntimeException e) {
            raf.close();
            throw e instanceof IOException ? (IOException) e : new IOException(e);
        }
    }

    void close() {
        try {
            raf.close();
        } catch (IOException ignored) {
            // nothing to do
        }
    }

    int levels() {
        return levels.length;
    }

    synchronized String name(int i) {
        if (i < 0 || i >= names.length) return "";
        String s = names[i];
        if (s == null) {
            int q = nameOffsets[i];
            int len = buf.getShort(q) & 0xFFFF;
            byte[] b = new byte[len];
            for (int k = 0; k < len; k++) b[k] = buf.get(q + 2 + k);
            s = new String(b, StandardCharsets.UTF_8);
            names[i] = s;
        }
        return s;
    }

    static String key(Way w) {
        return w.name >= 0 ? "n" + w.name : "w" + w.id;
    }

    /** The ways of every tile that touches the box. A way crossing tiles comes once per tile. */
    void ways(int level, double minLat, double minLng, double maxLat, double maxLng, List<Way> out) {
        if (level >= levels.length) level = levels.length - 1;
        Level l = levels[level];
        int r0 = (int) Math.floor((minLat * 1e6 - l.minLat) / l.tile);
        int r1 = (int) Math.floor((maxLat * 1e6 - l.minLat) / l.tile);
        int c0 = (int) Math.floor((minLng * 1e6 - l.minLng) / l.tile);
        int c1 = (int) Math.floor((maxLng * 1e6 - l.minLng) / l.tile);
        r0 = Math.max(0, r0);
        c0 = Math.max(0, c0);
        r1 = Math.min(l.rows - 1, r1);
        c1 = Math.min(l.cols - 1, c1);
        if (r0 > r1 || c0 > c1) return;
        if ((long) (r1 - r0 + 1) * (c1 - c0 + 1) > 400) return;
        for (int r = r0; r <= r1; r++) {
            for (int c = c0; c <= c1; c++) out.addAll(tile(level, r, c));
        }
    }

    /** Number of tiles a box covers on a level (to choose the level for drawing). */
    int tilesFor(int level, double minLat, double minLng, double maxLat, double maxLng) {
        if (level >= levels.length) return Integer.MAX_VALUE;
        Level l = levels[level];
        double rows = (maxLat - minLat) * 1e6 / l.tile + 1;
        double cols = (maxLng - minLng) * 1e6 / l.tile + 1;
        return (int) Math.min(Integer.MAX_VALUE, Math.ceil(rows) * Math.ceil(cols));
    }

    private synchronized List<Way> tile(int level, int r, int c) {
        Level l = levels[level];
        long key = ((long) level << 40) | ((long) r << 20) | c;
        List<Way> ways = cache.get(key);
        if (ways != null) return ways;
        ways = new ArrayList<>();
        int idx = r * l.cols + c;
        long start = buf.getLong((int) (l.index + idx * 8L));
        long end = buf.getLong((int) (l.index + (idx + 1) * 8L));
        if (end > start + 4) {
            int p = (int) start;
            int count = buf.getInt(p);
            p += 4;
            for (int i = 0; i < count && p < end; i++) {
                Way w = new Way();
                w.id = buf.getLong(p);
                w.name = buf.getInt(p + 8);
                w.cls = buf.get(p + 12) & 0xFF;
                w.flags = buf.get(p + 13) & 0xFF;
                int n = buf.getShort(p + 14) & 0xFFFF;
                p += 16;
                w.lat = new int[n];
                w.lng = new int[n];
                int minLat = Integer.MAX_VALUE;
                int maxLat = Integer.MIN_VALUE;
                int minLng = Integer.MAX_VALUE;
                int maxLng = Integer.MIN_VALUE;
                for (int k = 0; k < n; k++) {
                    int a = buf.getInt(p);
                    int b = buf.getInt(p + 4);
                    p += 8;
                    w.lat[k] = a;
                    w.lng[k] = b;
                    if (a < minLat) minLat = a;
                    if (a > maxLat) maxLat = a;
                    if (b < minLng) minLng = b;
                    if (b > maxLng) maxLng = b;
                }
                w.minLat = minLat;
                w.maxLat = maxLat;
                w.minLng = minLng;
                w.maxLng = maxLng;
                if (n >= 2) ways.add(w);
            }
        }
        cache.put(key, ways);
        return ways;
    }

    /**
     * The road under a point: the nearest segment within maxDist metres, preferring segments that
     * run the way the car is heading and the road it was already on.
     */
    /** The nearest point of every way within maxDist (one match per way), nearest first. */
    List<Match> candidates(double lat, double lng, double maxDist) {
        int level = levels.length - 1;
        double dLat = maxDist / Geo.M_PER_DEG;
        double dLng = dLat / Math.max(0.2, Math.cos(Math.toRadians(lat)));
        List<Way> ways = new ArrayList<>();
        ways(level, lat - dLat, lng - dLng, lat + dLat, lng + dLng, ways);
        double[] seg = new double[3];
        List<Match> out = new ArrayList<>();
        for (Way w : ways) {
            Match m = null;
            for (int k = 0; k + 1 < w.lat.length; k++) {
                Geo.toSegment(lat, lng, w.lat[k] / 1e6, w.lng[k] / 1e6, w.lat[k + 1] / 1e6, w.lng[k + 1] / 1e6, seg);
                if (seg[0] > maxDist) continue;
                if (m == null || seg[0] < m.dist) {
                    if (m == null) m = new Match();
                    m.way = w;
                    m.dist = seg[0];
                    m.bearing = seg[1];
                }
            }
            if (m != null) {
                m.key = key(w);
                out.add(m);
            }
        }
        java.util.Collections.sort(out, new java.util.Comparator<Match>() {
            @Override
            public int compare(Match a, Match b) {
                return Double.compare(a.dist, b.dist);
            }
        });
        return out;
    }

    /** The direction traffic moves on a matched one-way way, or -1 when it is two-way. */
    static int travel(Match m) {
        if ((m.way.flags & ONEWAY) != 0) return (int) Math.round(m.bearing + 360) % 360;
        if ((m.way.flags & ONEWAY_BACK) != 0) return (int) Math.round(m.bearing + 180) % 360;
        return -1;
    }

    Match match(double lat, double lng, double heading, boolean useHeading, double maxDist, long preferId) {
        int level = levels.length - 1;
        double dLat = maxDist / Geo.M_PER_DEG;
        double dLng = dLat / Math.max(0.2, Math.cos(Math.toRadians(lat)));
        List<Way> ways = new ArrayList<>();
        ways(level, lat - dLat, lng - dLng, lat + dLat, lng + dLng, ways);
        int pLat = (int) Math.round(lat * 1e6);
        int pLng = (int) Math.round(lng * 1e6);
        int padLat = (int) Math.ceil(dLat * 1e6);
        int padLng = (int) Math.ceil(dLng * 1e6);
        double[] seg = new double[3];
        Match best = null;
        double bestScore = Double.MAX_VALUE;
        for (Way w : ways) {
            if (pLat < w.minLat - padLat || pLat > w.maxLat + padLat || pLng < w.minLng - padLng || pLng > w.maxLng + padLng) continue;
            for (int k = 0; k + 1 < w.lat.length; k++) {
                Geo.toSegment(lat, lng, w.lat[k] / 1e6, w.lng[k] / 1e6, w.lat[k + 1] / 1e6, w.lng[k + 1] / 1e6, seg);
                double d = seg[0];
                if (d > maxDist) continue;
                double score = d;
                if (useHeading) {
                    double diff;
                    if ((w.flags & ONEWAY) != 0) diff = Geo.diff(seg[1], heading);
                    else if ((w.flags & ONEWAY_BACK) != 0) diff = Geo.diff(seg[1] + 180, heading);
                    else diff = Math.min(Geo.diff(seg[1], heading), Geo.diff(seg[1] + 180, heading));
                    score += diff * 0.35;
                    if (diff > 60) score += 25;
                }
                if (w.id == preferId) score -= 6;
                if (score < bestScore) {
                    bestScore = score;
                    if (best == null) best = new Match();
                    best.way = w;
                    best.dist = d;
                    best.bearing = seg[1];
                }
            }
        }
        if (best != null) best.key = key(best.way);
        return best;
    }
}
