package com.carunit.shared;

import android.app.ActivityManager;
import android.app.usage.UsageStatsManager;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.location.Location;
import android.location.LocationManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.BatteryManager;
import android.os.Build;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.DisplayMetrics;

import java.io.File;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.TreeMap;

/**
 * This app's part of the report sent for a diagnosis: the unit, the app's process and
 * permissions, what keeps it running, its settings, its live state, its saved crashes, its diary
 * and its own system log. The app's own live state comes from what it gave to Report.live.
 */
public final class Report {
    /** What the app itself knows about its state now. */
    public interface Live {
        void state(Context c, StringBuilder b);
    }

    /** Set when the app starts. */
    public static volatile Live live;

    public static final String HOME = "com.carunit.home";
    public static final String CAMS = "com.carunit.cams";
    public static final String CHECK = "com.carunit.check";
    public static final String CRASHES = "crashes.txt";

    private Report() {}

    public static String section(Context c) {
        StringBuilder b = new StringBuilder(64_000);
        String pkg = c.getPackageName();
        b.append("\n################################################################\n");
        b.append("## ").append(pkg).append('\n');
        b.append("################################################################\n");
        try {
            unit(c, b);
        } catch (Throwable t) {
            line(b, "unit", "failed: " + t);
        }
        try {
            process(c, b);
        } catch (Throwable t) {
            line(b, "process", "failed: " + t);
        }
        try {
            permissions(c, b);
        } catch (Throwable t) {
            line(b, "permissions", "failed: " + t);
        }
        try {
            location(c, b);
        } catch (Throwable t) {
            line(b, "location", "failed: " + t);
        }
        try {
            network(c, b);
        } catch (Throwable t) {
            line(b, "network", "failed: " + t);
        }
        head(b, "live state");
        try {
            if (live != null) live.state(c, b);
        } catch (Throwable t) {
            line(b, "state", "failed: " + t);
        }
        try {
            prefs(c, b);
        } catch (Throwable t) {
            line(b, "settings", "failed: " + t);
        }
        try {
            files(c, b);
        } catch (Throwable t) {
            line(b, "files", "failed: " + t);
        }
        head(b, "saved crashes");
        String crashes = readFile(new File(c.getFilesDir(), CRASHES), 60_000);
        b.append(crashes.isEmpty() ? "(none)\n" : crashes);
        head(b, "diary (oldest first)");
        String diary = Events.all(c);
        b.append(diary.isEmpty() ? "(empty)\n" : diary);
        head(b, "system log of this app (logcat, last 800 lines)");
        // Only this app's own lines, also when it may read the whole log.
        b.append(run(5000, "logcat", "-d", "-v", "threadtime", "-t", "800", "--pid=" + android.os.Process.myPid()));
        head(b, "crash log of this app (logcat -b crash)");
        b.append(run(4000, "logcat", "-d", "-b", "crash", "-v", "threadtime", "-t", "200"));
        return b.toString();
    }

    // ---------------------------------------------------------------- parts

    private static void unit(Context c, StringBuilder b) {
        head(b, "unit");
        long now = System.currentTimeMillis();
        long up = SystemClock.elapsedRealtime();
        line(b, "time", stamp(now) + " (" + TimeZone.getDefault().getID() + ")");
        line(b, "since boot", dur(up) + " (awake " + dur(SystemClock.uptimeMillis()) + ") → booted " + stamp(now - up));
        line(b, "auto time", setting(c, Settings.Global.AUTO_TIME) + " · auto zone " + setting(c, Settings.Global.AUTO_TIME_ZONE));
        line(b, "device", Build.MANUFACTURER + " / " + Build.BRAND + " / " + Build.MODEL + " / " + Build.DEVICE
                + " / " + Build.PRODUCT + " / board " + Build.BOARD + " / hw " + Build.HARDWARE);
        line(b, "android", Build.VERSION.RELEASE + " (sdk " + Build.VERSION.SDK_INT + ", patch "
                + (Build.VERSION.SDK_INT >= 23 ? Build.VERSION.SECURITY_PATCH : "?") + ")");
        line(b, "build", Build.DISPLAY + " · " + Build.FINGERPRINT);
        DisplayMetrics dm = c.getResources().getDisplayMetrics();
        line(b, "screen", dm.widthPixels + "x" + dm.heightPixels + " @" + dm.densityDpi + "dpi · font scale "
                + c.getResources().getConfiguration().fontScale + " · " + Locale.getDefault());
        for (String p : new String[] {HOME, CAMS, CHECK}) line(b, "app " + p, version(c, p));
        line(b, "home screen app", homeApp(c));
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        if (pm != null) {
            line(b, "power", "screen on " + pm.isInteractive() + " · saver " + pm.isPowerSaveMode()
                    + " · idle " + pm.isDeviceIdleMode());
        }
        Intent bat = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (bat != null) {
            line(b, "power supply", "level " + bat.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) + "/"
                    + bat.getIntExtra(BatteryManager.EXTRA_SCALE, -1) + " · plugged " + bat.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1)
                    + " · " + bat.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1) + " mV · "
                    + bat.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) / 10f + " °C");
        }
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        if (am != null) {
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            line(b, "memory", (mi.availMem >> 20) + " MB free of " + (mi.totalMem >> 20) + " MB · low " + mi.lowMemory
                    + " (threshold " + (mi.threshold >> 20) + " MB) · app class " + am.getMemoryClass() + " MB");
        }
    }

    private static void process(Context c, StringBuilder b) {
        head(b, "process");
        long up = SystemClock.elapsedRealtime();
        long started = android.os.Process.getStartElapsedRealtime();
        long age = up - started;
        line(b, "pid", android.os.Process.myPid() + " · uid " + android.os.Process.myUid() + " · running for " + dur(age)
                + (age < 8000 ? " (started just now, for this report: it was not running)" : ""));
        ActivityManager.RunningAppProcessInfo me = new ActivityManager.RunningAppProcessInfo();
        ActivityManager.getMyMemoryState(me);
        line(b, "importance", me.importance + " (100 front, 125 fg service, 200 visible, 300 service, 400 cached)"
                + " · lru " + me.lru + " · trim " + me.lastTrimLevel);
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        if (am != null) {
            if (Build.VERSION.SDK_INT >= 28) line(b, "background restricted", String.valueOf(am.isBackgroundRestricted()));
            try {
                @SuppressWarnings("deprecation")
                List<ActivityManager.RunningServiceInfo> list = am.getRunningServices(50);
                if (list == null || list.isEmpty()) line(b, "services", "none running");
                if (list != null) {
                    for (ActivityManager.RunningServiceInfo s : list) {
                        if (!c.getPackageName().equals(s.service.getPackageName())) continue;
                        line(b, "service " + s.service.getShortClassName(), "started " + s.started + " · foreground " + s.foreground
                                + " · clients " + s.clientCount + " · since " + dur(up - s.activeSince)
                                + " · last activity " + dur(Math.max(0, up - s.lastActivityTime)) + " ago"
                                + " · crashes " + s.crashCount + (s.restarting != 0 ? " · restarting" : ""));
                    }
                }
            } catch (Throwable t) {
                line(b, "services", "? " + t);
            }
        }
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        if (pm != null) line(b, "battery optimisation off", String.valueOf(pm.isIgnoringBatteryOptimizations(c.getPackageName())));
        if (Build.VERSION.SDK_INT >= 28) {
            UsageStatsManager us = (UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE);
            if (us != null) {
                int bucket = us.getAppStandbyBucket();
                line(b, "standby bucket", bucket + " (10 active, 20 working set, 30 frequent, 40 rare, 45 restricted)");
            }
        }
    }

    private static void permissions(Context c, StringBuilder b) throws Exception {
        head(b, "permissions");
        PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), PackageManager.GET_PERMISSIONS);
        StringBuilder yes = new StringBuilder();
        StringBuilder no = new StringBuilder();
        if (pi.requestedPermissions != null) {
            for (int i = 0; i < pi.requestedPermissions.length; i++) {
                boolean granted = pi.requestedPermissionsFlags != null
                        && (pi.requestedPermissionsFlags[i] & PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0;
                String n = pi.requestedPermissions[i].replace("android.permission.", "");
                StringBuilder to = granted ? yes : no;
                if (to.length() > 0) to.append(", ");
                to.append(n);
            }
        }
        line(b, "granted", yes.toString());
        line(b, "not granted", no.length() == 0 ? "—" : no.toString());
        line(b, "display over other apps", String.valueOf(Settings.canDrawOverlays(c)));
        line(b, "modify system settings", String.valueOf(Settings.System.canWrite(c)));
        line(b, "accessibility on", secure(c, Settings.Secure.ACCESSIBILITY_ENABLED));
        line(b, "accessibility services", secure(c, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES));
        line(b, "notification listeners", secure(c, "enabled_notification_listeners"));
    }

    private static void location(Context c, StringBuilder b) {
        head(b, "location");
        LocationManager lm = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
        if (lm == null) {
            line(b, "manager", "none");
            return;
        }
        if (Build.VERSION.SDK_INT >= 28) line(b, "location on", String.valueOf(lm.isLocationEnabled()));
        StringBuilder p = new StringBuilder();
        for (String name : lm.getAllProviders()) {
            if (p.length() > 0) p.append(", ");
            p.append(name).append(lm.isProviderEnabled(name) ? " on" : " off");
        }
        line(b, "providers", p.toString());
        boolean allowed = c.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || c.checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        if (!allowed) {
            line(b, "last known", "no permission");
            return;
        }
        for (String name : new String[] {LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, "fused", LocationManager.PASSIVE_PROVIDER}) {
            try {
                @SuppressWarnings("MissingPermission")
                Location l = lm.getLastKnownLocation(name);
                if (l == null) continue;
                long age = (SystemClock.elapsedRealtimeNanos() - l.getElapsedRealtimeNanos()) / 1_000_000L;
                // No coordinates: only how old and how good the last reading was.
                line(b, "last " + name, dur(age) + " ago · accuracy " + Math.round(l.getAccuracy()) + " m"
                        + (l.hasSpeed() ? " · speed " + Math.round(l.getSpeed() * 3.6f) + " km/h" : "")
                        + (l.hasBearing() ? " · bearing " + Math.round(l.getBearing()) : "")
                        + " · clock " + stamp(l.getTime()));
            } catch (Throwable ignored) {
                // that provider is not there
            }
        }
    }

    private static void network(Context c, StringBuilder b) {
        head(b, "network");
        ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) {
            line(b, "manager", "none");
            return;
        }
        try {
            Network active = cm.getActiveNetwork();
            for (Network n : cm.getAllNetworks()) {
                NetworkCapabilities nc = cm.getNetworkCapabilities(n);
                if (nc == null) continue;
                StringBuilder t = new StringBuilder();
                if (nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) t.append("wifi ");
                if (nc.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) t.append("cellular ");
                if (nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) t.append("ethernet ");
                if (nc.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH)) t.append("bluetooth ");
                if (nc.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) t.append("vpn ");
                line(b, "network " + n, t + "· internet " + nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                        + " · validated " + nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                        + (n.equals(active) ? " · ACTIVE" : ""));
            }
            if (active == null) line(b, "active", "none");
        } catch (SecurityException e) {
            line(b, "networks", "this app may not look (no network-state permission)");
        }
    }

    private static void prefs(Context c, StringBuilder b) {
        head(b, "settings");
        File dir = new File(c.getApplicationInfo().dataDir, "shared_prefs");
        String[] names = dir.list();
        if (names == null || names.length == 0) {
            line(b, "files", "none");
            return;
        }
        java.util.Arrays.sort(names);
        for (String file : names) {
            if (!file.endsWith(".xml")) continue;
            String name = file.substring(0, file.length() - 4);
            SharedPreferences sp = c.getSharedPreferences(name, Context.MODE_PRIVATE);
            Map<String, ?> all = new TreeMap<>(sp.getAll());
            b.append("[").append(name).append("] ").append(all.size()).append(" values\n");
            int shown = 0;
            for (Map.Entry<String, ?> e : all.entrySet()) {
                if (shown++ >= 250) {
                    b.append("  … ").append(all.size() - 250).append(" more\n");
                    break;
                }
                b.append("  ").append(e.getKey()).append(" = ").append(value(e.getKey(), e.getValue())).append('\n');
            }
        }
    }

    private static void files(Context c, StringBuilder b) {
        head(b, "files");
        File[] list = c.getFilesDir().listFiles();
        if (list != null) {
            List<String> rows = new ArrayList<>();
            for (File f : list) {
                rows.add(f.getName() + (f.isDirectory() ? "/" : "") + " " + (f.isDirectory() ? size(f) : f.length())
                        + " B · changed " + stamp(f.lastModified()));
            }
            Collections.sort(rows);
            for (String r : rows) b.append("  ").append(r).append('\n');
        }
        line(b, "cache", size(c.getCacheDir()) + " B");
    }

    // ---------------------------------------------------------------- helpers

    /** No exact position in the report: coordinates are cut to about a kilometre. */
    private static String value(String key, Object v) {
        String k = key.toLowerCase(Locale.US);
        if (v instanceof Number && (k.contains("lat") || k.contains("lng") || k.contains("lon"))) {
            return String.format(Locale.US, "%.2f (rounded)", ((Number) v).doubleValue());
        }
        String s = String.valueOf(v);
        if (v instanceof Long && ((Long) v) > 1_000_000_000_000L && ((Long) v) < 4_000_000_000_000L) {
            s = s + " (" + stamp((Long) v) + ")";
        }
        return s.length() > 160 ? s.substring(0, 160) + "…" : s;
    }

    public static void head(StringBuilder b, String title) {
        b.append("\n=== ").append(title).append(" ===\n");
    }

    public static void line(StringBuilder b, String key, Object value) {
        b.append(key).append(": ").append(value).append('\n');
    }

    public static String stamp(long wall) {
        return wall <= 0 ? "—" : new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date(wall));
    }

    /** "how long ago" for an elapsedRealtime mark; "never" for 0. */
    public static String ago(long elapsedMark) {
        if (elapsedMark <= 0) return "never";
        return dur(SystemClock.elapsedRealtime() - elapsedMark) + " ago";
    }

    public static String dur(long ms) {
        if (ms < 0) return "-" + dur(-ms);
        long s = ms / 1000;
        if (s < 120) return s + "s";
        if (s < 7200) return (s / 60) + "m" + (s % 60) + "s";
        if (s < 172_800) return (s / 3600) + "h" + (s % 3600) / 60 + "m";
        return (s / 86400) + "d" + (s % 86400) / 3600 + "h";
    }

    private static String version(Context c, String pkg) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(pkg, 0);
            return pi.versionName + " (" + pi.versionCode + ") · installed " + stamp(pi.firstInstallTime)
                    + " · updated " + stamp(pi.lastUpdateTime) + (pi.applicationInfo.enabled ? "" : " · DISABLED");
        } catch (Throwable t) {
            return "not installed";
        }
    }

    private static String homeApp(Context c) {
        try {
            Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
            ResolveInfo r = c.getPackageManager().resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY);
            return r == null || r.activityInfo == null ? "?" : r.activityInfo.packageName + "/" + r.activityInfo.name;
        } catch (Throwable t) {
            return "? " + t;
        }
    }

    private static String setting(Context c, String name) {
        try {
            return String.valueOf(Settings.Global.getInt(c.getContentResolver(), name));
        } catch (Throwable t) {
            return "?";
        }
    }

    private static String secure(Context c, String name) {
        try {
            ContentResolver cr = c.getContentResolver();
            String v = Settings.Secure.getString(cr, name);
            return v == null || v.isEmpty() ? "—" : v;
        } catch (Throwable t) {
            return "?";
        }
    }

    private static long size(File f) {
        if (f == null) return 0;
        if (f.isFile()) return f.length();
        long n = 0;
        File[] list = f.listFiles();
        if (list != null) for (File x : list) n += size(x);
        return n;
    }

    public static String readFile(File f, int max) {
        if (!f.exists()) return "";
        try {
            RandomAccessFile r = new RandomAccessFile(f, "r");
            try {
                long len = r.length();
                int n = (int) Math.min(len, max);
                r.seek(len - n);
                byte[] b = new byte[n];
                r.readFully(b);
                return new String(b, StandardCharsets.UTF_8);
            } finally {
                r.close();
            }
        } catch (Throwable t) {
            return "(couldn't read " + f.getName() + ": " + t + ")\n";
        }
    }

    /** Runs a command and returns what it printed (at most 400 kB), giving up after a few seconds. */
    public static String run(long timeoutMs, String... cmd) {
        final StringBuilder out = new StringBuilder();
        try {
            final Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
            Thread reader = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        InputStream in = p.getInputStream();
                        byte[] buf = new byte[16384];
                        java.io.ByteArrayOutputStream all = new java.io.ByteArrayOutputStream();
                        int n;
                        while ((n = in.read(buf)) > 0) {
                            if (all.size() < 400_000) all.write(buf, 0, n);
                        }
                        synchronized (out) {
                            out.append(new String(all.toByteArray(), StandardCharsets.UTF_8));
                        }
                    } catch (Throwable ignored) {
                        // what was read is kept
                    }
                }
            });
            reader.start();
            reader.join(timeoutMs);
            p.destroy();
            reader.join(500);
        } catch (Throwable t) {
            synchronized (out) {
                out.append("(couldn't run ").append(cmd[0]).append(": ").append(t).append(")\n");
            }
        }
        synchronized (out) {
            return out.length() == 0 ? "(nothing)\n" : out.toString();
        }
    }
}
