package com.carunit.cams;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/** All sites: kept in memory with a grid for quick "what is near me", saved in SQLite. */
final class SiteStore {
    interface Listener {
        void onSitesChanged();
    }

    private static SiteStore instance;

    static synchronized SiteStore get(Context c) {
        if (instance == null) instance = new SiteStore(c.getApplicationContext());
        return instance;
    }

    private final Db db;
    private final Map<String, Site> byId = new LinkedHashMap<>();
    private final Map<Long, List<Site>> grid = new HashMap<>();
    private final Map<String, List<Site>> byRoad = new HashMap<>();
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private final Handler main = new Handler(Looper.getMainLooper());

    private SiteStore(Context c) {
        db = new Db(c);
        load();
    }

    // ---------------------------------------------------------------- reading

    synchronized List<Site> all() {
        return new ArrayList<>(byId.values());
    }

    synchronized Site find(String id) {
        return id == null ? null : byId.get(id);
    }

    synchronized int count() {
        return byId.size();
    }

    synchronized int limitCount() {
        int n = 0;
        for (Site s : byId.values()) if (s.type == Site.LIMIT) n++;
        return n;
    }

    synchronized int confirmedSpeedCount() {
        int n = 0;
        for (Site s : byId.values()) if (s.type == Site.SPEED && s.status == Site.CONFIRMED) n++;
        return n;
    }

    /** Sites within radius metres (by grid cell, then by distance). */
    synchronized List<Site> near(double lat, double lng, double radius) {
        List<Site> out = new ArrayList<>();
        int span = (int) Math.ceil(radius / 1100.0);
        long r0 = (long) Math.floor(lat * 100);
        long c0 = (long) Math.floor(lng * 100);
        for (long r = r0 - span; r <= r0 + span; r++) {
            for (long c = c0 - span; c <= c0 + span; c++) {
                List<Site> cell = grid.get(cell(r, c));
                if (cell == null) continue;
                for (Site s : cell) if (Geo.dist(lat, lng, s.lat, s.lng) <= radius) out.add(s);
            }
        }
        return out;
    }

    synchronized List<Site> onRoad(String key) {
        List<Site> l = key == null ? null : byRoad.get(key);
        return l == null ? new ArrayList<Site>() : new ArrayList<>(l);
    }

    synchronized int waitingCount() {
        int n = 0;
        for (Site s : byId.values()) if (s.ways == null || s.roadKey == null) n++;
        return n;
    }

    synchronized List<Site> needingRoad() {
        List<Site> out = new ArrayList<>();
        for (Site s : byId.values()) if (s.ways == null || s.roadKey == null) out.add(s.copy());
        return out;
    }

    // ---------------------------------------------------------------- changes

    synchronized Importer.Summary importParsed(Importer.Parsed p) {
        Map<String, Site> copy = new LinkedHashMap<>();
        for (Map.Entry<String, Site> e : byId.entrySet()) copy.put(e.getKey(), e.getValue().copy());
        Importer.Summary sum = Importer.merge(copy, p);
        byId.clear();
        byId.putAll(copy);
        db.replaceAll(byId.values());
        reindex();
        notifyChanged();
        return sum;
    }

    synchronized void save(Site s) {
        byId.put(s.id, s);
        db.put(s);
        reindex();
        notifyChanged();
    }

    synchronized void rename(String oldId, Site s) {
        if (oldId != null && !oldId.equals(s.id)) {
            byId.remove(oldId);
            db.delete(oldId);
        }
        save(s);
    }

    synchronized void delete(String id) {
        if (byId.remove(id) == null) return;
        db.delete(id);
        reindex();
        notifyChanged();
    }

    synchronized void deleteAll() {
        byId.clear();
        db.replaceAll(byId.values());
        reindex();
        notifyChanged();
    }

    /** "There is a camera" (true) or "there isn't" (false) for a speed site. */
    synchronized void setConfirmed(String id, boolean confirmed, long now) {
        Site s = byId.get(id);
        if (s == null || s.type != Site.SPEED) return;
        s.status = confirmed ? Site.CONFIRMED : Site.POTENTIAL;
        if (confirmed) s.confirmedAt = now;
        db.put(s);
        notifyChanged();
    }

    synchronized void setMuted(String id, boolean muted) {
        Site s = byId.get(id);
        if (s == null) return;
        s.muted = muted;
        db.put(s);
        notifyChanged();
    }

    /** Where cameras stand on the map, worked out from the roads (by camera id). */
    synchronized void place(Map<String, Placement> places, boolean notify) {
        if (places.isEmpty()) return;
        List<Site> changed = new ArrayList<>();
        for (Map.Entry<String, Placement> e : places.entrySet()) {
            Site s = byId.get(e.getKey());
            if (s == null) continue;
            e.getValue().apply(s);
            changed.add(s);
        }
        db.putAll(changed);
        reindex();
        if (notify) notifyChanged();
    }

    /** The driver said a camera does not watch these ways (as "id:dir,id:dir"). */
    synchronized void setAway(String id, String ways) {
        Site s = byId.get(id);
        if (s == null || ways == null) return;
        if (ways.isEmpty()) {
            s.away = "";
        } else {
            for (String w : ways.split(",")) {
                if ((',' + s.away + ',').contains(',' + w + ',')) continue;
                s.away = s.away.isEmpty() ? w : s.away + "," + w;
            }
        }
        db.put(s);
        notifyChanged();
    }

    synchronized void clearRoadKeys() {
        for (Site s : byId.values()) s.unplace();
        db.replaceAll(byId.values());
        reindex();
    }

    void addListener(Listener l) {
        listeners.add(l);
    }

    void removeListener(Listener l) {
        listeners.remove(l);
    }

    private void notifyChanged() {
        main.post(new Runnable() {
            @Override
            public void run() {
                for (Listener l : listeners) l.onSitesChanged();
            }
        });
    }

    // ---------------------------------------------------------------- index

    private void load() {
        byId.clear();
        for (Site s : db.loadAll()) byId.put(s.id, s);
        reindex();
    }

    private void reindex() {
        grid.clear();
        byRoad.clear();
        for (Site s : byId.values()) {
            long k = cell((long) Math.floor(s.lat * 100), (long) Math.floor(s.lng * 100));
            List<Site> l = grid.get(k);
            if (l == null) grid.put(k, l = new ArrayList<>());
            l.add(s);
            if (s.roadKey != null && !s.roadKey.isEmpty()) {
                List<Site> r = byRoad.get(s.roadKey);
                if (r == null) byRoad.put(s.roadKey, r = new ArrayList<>());
                r.add(s);
            }
        }
    }

    private static long cell(long r, long c) {
        return (r << 32) ^ (c & 0xFFFFFFFFL);
    }

    // ---------------------------------------------------------------- SQLite

    private static final class Db extends SQLiteOpenHelper {
        Db(Context c) {
            super(c, "cams.db", null, 2);
        }

        @Override
        public void onCreate(SQLiteDatabase d) {
            d.execSQL("CREATE TABLE sites (id TEXT PRIMARY KEY, lat REAL, lng REAL, type INTEGER, road INTEGER,"
                    + " detect INTEGER, bearing INTEGER, status INTEGER, confirmedAt INTEGER, muted INTEGER,"
                    + " manual INTEGER, note TEXT, roadKey TEXT, autoBearing INTEGER, ways TEXT, away TEXT)");
        }

        @Override
        public void onUpgrade(SQLiteDatabase d, int oldV, int newV) {
            if (oldV < 2) {
                // Version 2: the ways each camera watches, and the ones the driver ruled out.
                d.execSQL("ALTER TABLE sites ADD COLUMN ways TEXT");
                d.execSQL("ALTER TABLE sites ADD COLUMN away TEXT");
            }
        }

        List<Site> loadAll() {
            List<Site> out = new ArrayList<>();
            Cursor c = null;
            try {
                c = getReadableDatabase().rawQuery("SELECT id, lat, lng, type, road, detect, bearing, status, confirmedAt,"
                        + " muted, manual, note, roadKey, autoBearing, ways, away FROM sites", null);
                while (c.moveToNext()) {
                    Site s = new Site();
                    s.id = c.getString(0);
                    s.lat = c.getDouble(1);
                    s.lng = c.getDouble(2);
                    s.type = c.getInt(3);
                    s.road = c.getInt(4);
                    s.detect = c.getInt(5);
                    s.bearing = c.getInt(6);
                    s.status = c.getInt(7);
                    s.confirmedAt = c.getLong(8);
                    s.muted = c.getInt(9) != 0;
                    s.manual = c.getInt(10) != 0;
                    s.note = c.isNull(11) ? "" : c.getString(11);
                    s.roadKey = c.isNull(12) ? null : c.getString(12);
                    s.autoBearing = c.isNull(13) ? -1 : c.getInt(13);
                    s.ways = c.isNull(14) ? null : c.getString(14);
                    s.away = c.isNull(15) ? "" : c.getString(15);
                    out.add(s);
                }
            } catch (Throwable ignored) {
                // an unreadable database starts empty
            } finally {
                if (c != null) c.close();
            }
            return out;
        }

        private static ContentValues values(Site s) {
            ContentValues v = new ContentValues();
            v.put("id", s.id);
            v.put("lat", s.lat);
            v.put("lng", s.lng);
            v.put("type", s.type);
            v.put("road", s.road);
            v.put("detect", s.detect);
            v.put("bearing", s.bearing);
            v.put("status", s.status);
            v.put("confirmedAt", s.confirmedAt);
            v.put("muted", s.muted ? 1 : 0);
            v.put("manual", s.manual ? 1 : 0);
            v.put("note", s.note);
            if (s.roadKey == null) v.putNull("roadKey");
            else v.put("roadKey", s.roadKey);
            v.put("autoBearing", s.autoBearing);
            if (s.ways == null) v.putNull("ways");
            else v.put("ways", s.ways);
            v.put("away", s.away);
            return v;
        }

        void put(Site s) {
            try {
                getWritableDatabase().insertWithOnConflict("sites", null, values(s), SQLiteDatabase.CONFLICT_REPLACE);
            } catch (Throwable ignored) {
                // kept in memory
            }
        }

        void putAll(Collection<Site> sites) {
            SQLiteDatabase d = getWritableDatabase();
            d.beginTransaction();
            try {
                for (Site s : sites) d.insertWithOnConflict("sites", null, values(s), SQLiteDatabase.CONFLICT_REPLACE);
                d.setTransactionSuccessful();
            } catch (Throwable ignored) {
                // kept in memory
            } finally {
                d.endTransaction();
            }
        }

        void replaceAll(Collection<Site> sites) {
            SQLiteDatabase d = getWritableDatabase();
            d.beginTransaction();
            try {
                d.delete("sites", null, null);
                for (Site s : sites) d.insert("sites", null, values(s));
                d.setTransactionSuccessful();
            } catch (Throwable ignored) {
                // kept in memory
            } finally {
                d.endTransaction();
            }
        }

        void delete(String id) {
            try {
                getWritableDatabase().delete("sites", "id = ?", new String[]{id});
            } catch (Throwable ignored) {
                // gone already
            }
        }
    }
}
