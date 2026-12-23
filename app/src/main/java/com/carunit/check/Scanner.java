package com.carunit.check;

import android.app.ActivityManager;
import android.app.AppOpsManager;
import android.app.WallpaperInfo;
import android.app.WallpaperManager;
import android.app.usage.StorageStats;
import android.app.usage.StorageStatsManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Process;
import android.os.StatFs;
import android.os.SystemClock;
import android.os.storage.StorageManager;
import android.provider.Settings;

import com.carunit.shared.Health;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileReader;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Collects everything the app shows. Every step is guarded so one failure never stops the scan. */
final class Scanner {
    interface Progress {
        void update(String step, int percent);
    }

    static final long MIN = 60_000L;
    static final long HOUR = 60 * MIN;
    static final long DAY = 24 * HOUR;

    static final String YT = "com.google.android.youtube";
    static final String YTM = "com.google.android.apps.youtube.music";
    static final String MAPS = "com.google.android.apps.maps";

    /** Parts of the system and the car itself: never suggested for disabling. */
    private static final String[] CRITICAL_PREFIX = {
            "com.android.", "android.", "com.google.android.gms", "com.google.android.gsf",
            "com.google.android.ext.", "com.google.android.webview", "com.google.android.trichromelibrary",
            "com.google.android.packageinstaller", "com.google.android.permissioncontroller",
            "com.google.android.modulemetadata", "com.google.android.networkstack",
            "com.google.android.tts", "com.google.android.syncadapters", "com.google.android.partnersetup",
            "com.google.android.configupdater", "com.google.android.onetimeinitializer",
            "com.google.android.setupwizard", "com.google.android.inputmethod", "com.google.android.documentsui",
            "com.google.android.providers", "com.google.android.backuptransport", "com.google.android.feedback",
            "com.google.android.overlay", "com.google.android.captiveportallogin", "com.google.android.cellbroadcast",
            "com.google.android.angle", "com.google.android.adservices", "com.google.mainline",
            "com.sprd.", "com.unisoc.", "com.spreadtrum.", "com.tw.", "com.syu.", "com.microntek.",
            "com.fyt.", "com.ts.", "com.topway.", "com.qf.", "com.bluetooth.", "com.mediatek."
    };

    /** Optional Google apps that are rarely needed on a car screen. */
    private static final String[] GOOGLE_OPTIONAL = {
            "com.google.android.apps.wellbeing", "com.google.ar.core", "com.google.android.gm",
            "com.google.android.apps.photos", "com.google.android.videos", "com.google.android.music",
            "com.google.android.apps.tachyon", "com.google.android.apps.docs", "com.google.android.apps.magazines",
            "com.google.android.apps.books", "com.google.android.play.games", "com.google.android.apps.subscriptions.red",
            "com.google.android.apps.youtube.kids", "com.google.android.apps.searchlite",
            "com.google.android.calendar", "com.google.android.keep", "com.google.android.apps.nbu.files",
            "com.google.android.apps.googleassistant", "com.google.android.apps.messaging",
            "com.google.android.apps.restore", "com.google.android.apps.turbo"
    };

    private static final String[] SOCIAL = {
            "com.facebook.", "com.instagram.", "com.zhiliaoapp.", "com.ss.android.", "com.snapchat.",
            "com.twitter.", "com.whatsapp", "org.telegram.", "com.ubercab", "com.netflix."
    };

    private Scanner() {}

    static boolean hasUsageAccess(Context c) {
        try {
            AppOpsManager aom = (AppOpsManager) c.getSystemService(Context.APP_OPS_SERVICE);
            @SuppressWarnings("deprecation")
            int mode = aom.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.getPackageName());
            if (mode == AppOpsManager.MODE_DEFAULT) {
                return c.checkCallingOrSelfPermission("android.permission.PACKAGE_USAGE_STATS")
                        == PackageManager.PERMISSION_GRANTED;
            }
            return mode == AppOpsManager.MODE_ALLOWED;
        } catch (Throwable t) {
            return false;
        }
    }

    static Model.ScanResult scan(Context c, Progress p) {
        Model.ScanResult r = new Model.ScanResult();
        r.time = System.currentTimeMillis();

        p.update("معلومات الجهاز", 5);
        try { device(r); } catch (Throwable t) { r.notes.add("device: " + t); }
        try { memory(c, r); } catch (Throwable t) { r.notes.add("memory: " + t); }
        try { storage(r); } catch (Throwable t) { r.notes.add("storage: " + t); }
        r.uptimeMs = SystemClock.elapsedRealtime();

        p.update("الحرارة والمعالج", 15);
        try { thermal(r); } catch (Throwable t) { r.notes.add("thermal: " + t); }
        try { reboots(c, r); } catch (Throwable t) { r.notes.add("reboots: " + t); }
        try { cpu(r); } catch (Throwable t) { r.notes.add("cpu: " + t); }

        p.update("الإعدادات", 25);
        try { settings(c, r); } catch (Throwable t) { r.notes.add("settings: " + t); }

        r.usageAccess = hasUsageAccess(c);
        try { apps(c, r, p); } catch (Throwable t) { r.notes.add("apps: " + t); }

        p.update("التحليل", 97);
        try { recommend(c, r); } catch (Throwable t) { r.notes.add("recommend: " + t); }
        try { score(r); } catch (Throwable t) { r.notes.add("score: " + t); }
        p.update("انتهى", 100);
        return r;
    }

    // ---------------------------------------------------------------- device health

    private static void device(Model.ScanResult r) {
        r.deviceLine = Build.MANUFACTURER + " " + Build.MODEL + " (" + Build.DEVICE + ")";
        r.androidLine = "Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")";
        r.buildLine = Build.DISPLAY;
    }

    private static void memory(Context c, Model.ScanResult r) {
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(mi);
        r.ramTotal = mi.totalMem;
        r.ramAvail = mi.availMem;
        r.ramLow = mi.lowMemory;
    }

    private static void storage(Model.ScanResult r) {
        StatFs fs = new StatFs(Environment.getDataDirectory().getPath());
        r.storTotal = fs.getTotalBytes();
        r.storFree = fs.getAvailableBytes();
    }

    private static void thermal(Model.ScanResult r) {
        r.maxTemp = Health.hottest(r.temps);
    }

    /** Times the whole unit went off by itself, as the cameras app wrote them down. */
    private static void reboots(Context c, Model.ScanResult r) {
        r.rebootsKnown = false;
        InputStream in = null;
        try {
            in = c.getContentResolver().openInputStream(Uri.parse("content://com.carunit.cams.report/reboots"));
            if (in == null) return;
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            r.reboots.addAll(Health.parse(b.toString("UTF-8")));
            Collections.reverse(r.reboots);
            r.rebootsKnown = true;
            long week = System.currentTimeMillis() - 7 * DAY;
            for (Health.Reboot x : r.reboots) if (x.driving() && x.at > week) r.rebootsDriving++;
        } catch (Throwable t) {
            r.notes.add("reboots: " + t);
        } finally {
            try {
                if (in != null) in.close();
            } catch (Throwable ignored) {
                // read already
            }
        }
    }

    private static void cpu(Model.ScanResult r) {
        r.cores = Runtime.getRuntime().availableProcessors();
        int readable = 0;
        int capped = 0;
        for (int i = 0; i < 16; i++) {
            File base = new File("/sys/devices/system/cpu/cpu" + i + "/cpufreq");
            if (!base.exists()) continue;
            long hwMax = readLong(new File(base, "cpuinfo_max_freq"));
            long scMax = readLong(new File(base, "scaling_max_freq"));
            if (hwMax > 0) r.cpuMaxHz = Math.max(r.cpuMaxHz, hwMax * 1000L);
            if (hwMax > 0 && scMax > 0) {
                readable++;
                if (scMax < hwMax * 0.85) capped++;
            }
        }
        r.cpuReadable = readable > 0;
        r.throttled = readable > 0 && capped * 2 >= readable;

        String load = firstLine(new File("/proc/loadavg"));
        if (load != null) {
            String[] parts = load.trim().split("\\s+");
            if (parts.length >= 3) {
                try {
                    r.load1 = Float.parseFloat(parts[0]);
                    r.load5 = Float.parseFloat(parts[1]);
                    r.load15 = Float.parseFloat(parts[2]);
                } catch (NumberFormatException ignored) {
                    r.load1 = -1f;
                }
            }
        }
    }

    // ---------------------------------------------------------------- settings

    private static void settings(Context c, Model.ScanResult r) {
        ContentResolver cr = c.getContentResolver();
        boolean devOn = Settings.Global.getInt(cr, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1;
        Intent dev = devOn ? new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                : new Intent(Settings.ACTION_DEVICE_INFO_SETTINGS);
        String devLabel = devOn ? "خيارات المطور" : "حول الجهاز";
        String devHint = devOn ? "" : " «خيارات المطور» مقفولة: افتح «حول الجهاز» واضغط «رقم الإصدار» ٧ مرات، وإذا طلب رمز تجاوزها.";

        float w = Settings.Global.getFloat(cr, Settings.Global.WINDOW_ANIMATION_SCALE, 1f);
        float t = Settings.Global.getFloat(cr, Settings.Global.TRANSITION_ANIMATION_SCALE, 1f);
        float a = Settings.Global.getFloat(cr, Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
        float maxAnim = Math.max(w, Math.max(t, a));
        String animVal = Ui.num("%sx • %sx • %sx", trim(w), trim(t), trim(a));
        if (maxAnim > 1f) {
            r.checks.add(new Model.Check("الرسوم المتحركة", animVal + " — أبطأ من الطبيعي. خلّ الثلاثة على 0.5x." + devHint, Model.BAD, dev, devLabel));
        } else if (maxAnim > 0.5f) {
            r.checks.add(new Model.Check("الرسوم المتحركة", animVal + " — خلّها 0.5x عشان التنقل يصير أسرع." + devHint, Model.WARN, dev, devLabel));
        } else {
            r.checks.add(new Model.Check("الرسوم المتحركة", animVal + " — ممتاز.", Model.OK, null, null));
        }

        try {
            WallpaperInfo wi = WallpaperManager.getInstance(c).getWallpaperInfo();
            if (wi != null) {
                String name = String.valueOf(wi.loadLabel(c.getPackageManager()));
                r.checks.add(new Model.Check("خلفية متحركة", "«" + name + "» ترسم طول الوقت وتستهلك المعالج. خلّ الخلفية صورة ثابتة.", Model.WARN, new Intent(Intent.ACTION_SET_WALLPAPER), "تغيير الخلفية"));
            } else {
                r.checks.add(new Model.Check("الخلفية", "صورة ثابتة — ممتاز.", Model.OK, null, null));
            }
        } catch (Throwable ignored) {
            // some head units restrict the wallpaper service
        }

        int alwaysFinish = Settings.Global.getInt(cr, Settings.Global.ALWAYS_FINISH_ACTIVITIES, 0);
        if (alwaysFinish == 1) {
            r.checks.add(new Model.Check("عدم الاحتفاظ بالأنشطة", "مفعّل في «خيارات المطور»، ويخلّي كل تطبيق يبدأ من الصفر. اقفله.", Model.BAD, dev, "خيارات المطور"));
        }

        int wifiScan = safeGlobalInt(cr, "wifi_scan_always_enabled");
        int bleScan = safeGlobalInt(cr, "ble_scan_always_enabled");
        Intent loc = new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS);
        if (wifiScan == 1 || bleScan == 1) {
            String which = wifiScan == 1 && bleScan == 1 ? "الواي فاي والبلوتوث" : wifiScan == 1 ? "الواي فاي" : "البلوتوث";
            r.checks.add(new Model.Check("البحث المستمر عن " + which, "الجهاز يدوّر على الشبكات حتى لو ما تحتاجها. اقفله من: الموقع ← البحث (Scanning).", Model.WARN, loc, "إعدادات الموقع"));
        } else if (wifiScan == 0 || bleScan == 0) {
            r.checks.add(new Model.Check("البحث المستمر عن الشبكات", "مقفول — ممتاز.", Model.OK, null, null));
        }

        String acc = safeSecure(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        List<String> accNames = componentLabels(c, acc);
        if (!accNames.isEmpty()) {
            r.checks.add(new Model.Check("خدمات تشتغل طول الوقت (إمكانية الوصول)", join(accNames) + ". كل وحدة تراقب الشاشة باستمرار. اقفل اللي ما تحتاجه.", accNames.size() > 1 ? Model.BAD : Model.WARN, new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS), "إمكانية الوصول"));
        }

        String assistant = safeSecure(cr, "assistant");
        String voice = safeSecure(cr, "voice_interaction_service");
        boolean googleAssist = (assistant != null && assistant.contains("googlequicksearchbox"))
                || (voice != null && voice.contains("googlequicksearchbox"));
        if (googleAssist) {
            r.checks.add(new Model.Check("مساعد قوقل (Ok Google)", "مفعّل كمساعد افتراضي. إذا ما تستخدم «Ok Google»، اقفل Voice Match أو خلّ المساعد «بدون».", Model.WARN, new Intent(Settings.ACTION_VOICE_INPUT_SETTINGS), "المساعد الصوتي"));
        }

        String listeners = safeSecure(cr, "enabled_notification_listeners");
        List<String> lis = componentLabels(c, listeners);
        if (!lis.isEmpty()) {
            r.checks.add(new Model.Check("تطبيقات تقرأ الإشعارات", join(lis) + ". تشتغل بالخلفية دايم، وعادي إذا تحتاجها.", Model.INFO, new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS), "الوصول للإشعارات"));
        }

        try {
            Intent home = new Intent(Intent.ACTION_MAIN);
            home.addCategory(Intent.CATEGORY_HOME);
            ResolveInfo ri = c.getPackageManager().resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
            if (ri != null && ri.activityInfo != null) {
                r.homeApp = ri.activityInfo.packageName;
                String lbl = String.valueOf(ri.loadLabel(c.getPackageManager()));
                r.checks.add(new Model.Check("الواجهة الرئيسية الحالية", lbl + " (" + r.homeApp + ")", Model.INFO, new Intent(Settings.ACTION_HOME_SETTINGS), "تغيير"));
            }
        } catch (Throwable ignored) {
            // optional
        }

        Intent store = c.getPackageManager().getLaunchIntentForPackage("com.android.vending");
        r.checks.add(new Model.Check("تحديث التطبيقات التلقائي", "ما أقدر أقرأ هالإعداد. تأكد بنفسك: متجر Play ← صورة حسابك ← الإعدادات ← إعدادات الشبكة ← لا تحدّث التطبيقات تلقائياً.", Model.INFO, store, "فتح المتجر"));

        int issues = 0;
        for (Model.Check ch : r.checks) if (ch.level == Model.WARN || ch.level == Model.BAD) issues++;
        r.settingsIssues = issues;
    }

    // ---------------------------------------------------------------- apps

    private static void apps(Context c, Model.ScanResult r, Progress p) {
        PackageManager pm = c.getPackageManager();
        long now = System.currentTimeMillis();
        p.update("قائمة التطبيقات", 30);

        List<ApplicationInfo> list = pm.getInstalledApplications(PackageManager.MATCH_DISABLED_COMPONENTS);

        Set<String> boot = new HashSet<>();
        String[] bootActions = {Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_LOCKED_BOOT_COMPLETED, "android.intent.action.QUICKBOOT_POWERON"};
        for (String act : bootActions) {
            try {
                for (ResolveInfo ri : pm.queryBroadcastReceivers(new Intent(act), 0)) {
                    if (ri.activityInfo != null) boot.add(ri.activityInfo.packageName);
                }
            } catch (Throwable ignored) {
                // keep going
            }
        }

        Set<String> protect = new HashSet<>();
        protect.add(c.getPackageName());
        if (r.homeApp != null && r.homeApp.length() > 0) protect.add(r.homeApp);
        String ime = safeSecure(c.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
        if (ime != null && ime.contains("/")) protect.add(ime.substring(0, ime.indexOf('/')));

        Map<String, UsageStats> usage = new HashMap<>();
        Map<String, long[]> fgs = new HashMap<>();
        Set<String> resumed = new HashSet<>();
        if (r.usageAccess) {
            p.update("الاستخدام آخر ٣٠ يوم", 40);
            try {
                UsageStatsManager usm = (UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE);
                Map<String, UsageStats> agg = usm.queryAndAggregateUsageStats(now - 30L * DAY, now);
                if (agg != null) usage.putAll(agg);
                p.update("التطبيقات اللي اشتغلت بالخلفية", 50);
                events(usm, now, fgs, resumed);
            } catch (Throwable t) {
                r.notes.add("usage: " + t);
            }
        }

        StorageStatsManager ssm = null;
        if (r.usageAccess) {
            try {
                ssm = (StorageStatsManager) c.getSystemService(Context.STORAGE_STATS_SERVICE);
            } catch (Throwable ignored) {
                ssm = null;
            }
        }

        int n = list.size();
        int i = 0;
        for (ApplicationInfo ai : list) {
            i++;
            if (i % 10 == 0) p.update("فحص التطبيقات " + i + "/" + n, 55 + (40 * i) / Math.max(1, n));
            Model.AppItem it = new Model.AppItem();
            it.pkg = ai.packageName;
            try {
                it.label = String.valueOf(ai.loadLabel(pm));
            } catch (Throwable t) {
                it.label = ai.packageName;
            }
            it.system = (ai.flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
            it.enabled = ai.enabled;
            it.persistent = (ai.flags & ApplicationInfo.FLAG_PERSISTENT) != 0;
            try {
                it.launchable = pm.getLaunchIntentForPackage(ai.packageName) != null;
            } catch (Throwable ignored) {
                it.launchable = false;
            }
            it.boot = boot.contains(ai.packageName);
            it.critical = protect.contains(ai.packageName) || isCritical(ai.packageName);
            it.favorite = YT.equals(ai.packageName) || YTM.equals(ai.packageName) || MAPS.equals(ai.packageName);

            UsageStats us = usage.get(ai.packageName);
            if (us != null) {
                it.lastUsed = us.getLastTimeUsed();
                it.fgTime30d = us.getTotalTimeInForeground();
                if (it.lastUsed < 946684800000L) it.lastUsed = 0;
            }
            long[] f = fgs.get(ai.packageName);
            if (f != null) {
                it.bgServiceMs24h = f[0];
                it.bgStarts24h = (int) f[1];
            }
            it.usedToday = resumed.contains(ai.packageName);

            if (ssm != null && !it.critical && (it.launchable || !it.system)) {
                try {
                    StorageStats st = ssm.queryStatsForPackage(StorageManager.UUID_DEFAULT, ai.packageName, Process.myUserHandle());
                    it.sizeBytes = st.getAppBytes() + st.getDataBytes();
                } catch (Throwable ignored) {
                    it.sizeBytes = -1;
                }
            }

            classify(it, r.usageAccess, now);
            r.apps.add(it);
        }

        Collections.sort(r.apps, new Comparator<Model.AppItem>() {
            @Override
            public int compare(Model.AppItem a, Model.AppItem b) {
                int ra = rank(a);
                int rb = rank(b);
                if (ra != rb) return rb - ra;
                if (a.score != b.score) return b.score - a.score;
                return a.label.compareToIgnoreCase(b.label);
            }
        });

        for (Model.AppItem it : r.apps) {
            if (it.critical || it.favorite || !it.enabled) continue;
            if (it.level == Model.BAD) r.appsBad++;
            else if (it.level == Model.WARN) r.appsWarn++;
            if (it.boot) r.bootCount++;
            if (it.bgServiceMs24h > 5 * MIN) r.bgCount++;
            if (r.usageAccess && it.launchable && isUnused(it, now)) r.unusedCount++;
        }
    }

    private static int rank(Model.AppItem a) {
        if (!a.enabled) return 0;
        if (a.critical) return 1;
        if (a.favorite) return 2;
        if (a.level == Model.BAD) return 6;
        if (a.level == Model.WARN) return 5;
        return a.system ? 3 : 4;
    }

    private static void events(UsageStatsManager usm, long now, Map<String, long[]> fgs, Set<String> resumed) {
        long from = now - DAY;
        UsageEvents ev = usm.queryEvents(from, now);
        if (ev == null) return;
        UsageEvents.Event e = new UsageEvents.Event();
        Map<String, Long> open = new HashMap<>();
        while (ev.hasNextEvent()) {
            ev.getNextEvent(e);
            int type = e.getEventType();
            String pkg = e.getPackageName();
            if (pkg == null) continue;
            if (type == UsageEvents.Event.FOREGROUND_SERVICE_START) {
                open.put(pkg + "/" + e.getClassName(), e.getTimeStamp());
                long[] acc = acc(fgs, pkg);
                acc[1]++;
            } else if (type == UsageEvents.Event.FOREGROUND_SERVICE_STOP) {
                Long start = open.remove(pkg + "/" + e.getClassName());
                long s = start != null ? start : from;
                acc(fgs, pkg)[0] += Math.max(0, e.getTimeStamp() - s);
            } else if (type == UsageEvents.Event.ACTIVITY_RESUMED) {
                resumed.add(pkg);
            }
        }
        for (Map.Entry<String, Long> en : open.entrySet()) {
            String key = en.getKey();
            String pkg = key.substring(0, key.indexOf('/'));
            acc(fgs, pkg)[0] += Math.max(0, now - en.getValue());
        }
    }

    private static long[] acc(Map<String, long[]> m, String pkg) {
        long[] a = m.get(pkg);
        if (a == null) {
            a = new long[2];
            m.put(pkg, a);
        }
        return a;
    }

    static boolean isCritical(String pkg) {
        if ("android".equals(pkg)) return true;
        for (String p : CRITICAL_PREFIX) if (pkg.startsWith(p)) return true;
        return false;
    }

    private static boolean isUnused(Model.AppItem it, long now) {
        return it.lastUsed <= 0 || now - it.lastUsed > 30L * DAY;
    }

    private static String kindOf(Model.AppItem it) {
        String p = it.pkg.toLowerCase(Locale.US);
        String l = it.label == null ? "" : it.label.toLowerCase(Locale.US);
        if (p.contains("zlink") || p.contains("zjinnova") || l.contains("zlink") || l.contains("carplay")
                || l.contains("car auto") || p.contains("carbit") || p.contains("easyconn") || l.contains("tlink")
                || p.contains("autokit") || l.contains("android auto")) return "carplay";
        if (p.startsWith("com.txznet.") || l.contains("voice assistant")) return "voice";
        if ("com.google.android.googlequicksearchbox".equals(it.pkg)) return "google-app";
        for (String g : GOOGLE_OPTIONAL) if (it.pkg.equals(g)) return "google-optional";
        for (String s : SOCIAL) if (it.pkg.startsWith(s)) return "social";
        return null;
    }

    private static void classify(Model.AppItem it, boolean usage, long now) {
        StringBuilder badges = new StringBuilder();
        if (!it.enabled) {
            it.level = Model.OK;
            it.advice = "معطّل — ما يشتغل.";
            it.badges = "معطّل";
            return;
        }
        if (it.critical) {
            it.level = Model.INFO;
            it.advice = "من النظام أو السيارة — لا تلمسه.";
            it.badges = "لا تلمسه";
            if (it.bgServiceMs24h > 5 * MIN) it.badges += " • بالخلفية " + Ui.dur(it.bgServiceMs24h);
            return;
        }
        if (it.favorite) {
            it.level = Model.INFO;
            it.advice = "من تطبيقاتك المفضلة — خلّه.";
            it.badges = "مفضّل";
            if (it.lastUsed > 0) it.badges += " • آخر استخدام " + Ui.ago(it.lastUsed, now);
            return;
        }

        it.kind = kindOf(it);

        // A system package without an icon and of no known kind is plumbing: leave it alone.
        if (it.system && !it.launchable && it.kind == null) {
            it.critical = true;
            it.level = Model.INFO;
            it.advice = "جزء من النظام بدون أيقونة — لا تلمسه.";
            it.badges = "لا تلمسه";
            if (it.bgServiceMs24h > 5 * MIN) it.badges += " • بالخلفية " + Ui.dur(it.bgServiceMs24h);
            return;
        }

        int s = 0;
        List<String> why = new ArrayList<>();

        if (it.boot) {
            s += 1;
            add(badges, "يبدأ مع التشغيل");
        }
        if (it.bgServiceMs24h > 30 * MIN && !it.usedToday) {
            s += 3;
            add(badges, "بالخلفية " + Ui.dur(it.bgServiceMs24h));
            why.add("اشتغل بالخلفية " + Ui.dur(it.bgServiceMs24h) + " آخر ٢٤ ساعة وأنت ما فتحته");
        } else if (it.bgServiceMs24h > 5 * MIN) {
            s += 1;
            add(badges, "بالخلفية " + Ui.dur(it.bgServiceMs24h));
        }
        if (usage && it.launchable) {
            if (isUnused(it, now)) {
                s += 2;
                add(badges, it.lastUsed <= 0 ? "ما انفتح آخر ٣٠ يوم" : "آخر استخدام " + Ui.ago(it.lastUsed, now));
                why.add("ما استخدمته من أكثر من ٣٠ يوم");
            } else {
                add(badges, "آخر استخدام " + Ui.ago(it.lastUsed, now));
            }
        }
        if (it.sizeBytes > 0) add(badges, Ui.bytes(it.sizeBytes));
        if (it.persistent) add(badges, "دائم التشغيل");

        String hint = null;
        if ("carplay".equals(it.kind)) {
            s += 1;
            hint = "تطبيق الكاربلاي والأندرويد أوتو. إذا ما تستخدمها، عطّله أو اقفل «الاتصال في الخلفية» من إعداداته.";
        } else if ("voice".equals(it.kind)) {
            s += 2;
            hint = "مساعد صوتي يسمع طول الوقت. إذا ما تستخدمه، عطّله.";
        } else if ("google-app".equals(it.kind)) {
            s += 1;
            hint = "تطبيق قوقل، ومنه «Ok Google». إذا ما تستخدم البحث الصوتي، اقفل Voice Match أو عطّله.";
        } else if ("google-optional".equals(it.kind)) {
            s += 1;
            hint = "تطبيق قوقل إضافي ما له داعي غالباً في السيارة.";
        } else if ("social".equals(it.kind)) {
            s += 1;
            hint = "تطبيق يشتغل بالخلفية كثير.";
        }

        it.score = s;
        it.level = s >= 4 ? Model.BAD : s >= 2 ? Model.WARN : Model.OK;
        // Unknown apps that came with the unit are never pushed beyond "watch it".
        boolean unknownSystem = it.system && it.kind == null;
        if (unknownSystem && it.level == Model.BAD) it.level = Model.WARN;
        it.badges = badges.toString();

        StringBuilder adv = new StringBuilder();
        if (it.level == Model.BAD) adv.append("ينصح تعطيله. ");
        else if (it.level == Model.WARN) adv.append("راقبه، وعطّله إذا ما تحتاجه. ");
        if (!why.isEmpty()) adv.append(join(why)).append(". ");
        if (hint != null) adv.append(hint).append(" ");
        if (unknownSystem && it.level != Model.OK) adv.append("جاء مع المسجل: إذا ما تعرف وش هو، اتركه.");
        if (adv.length() == 0) adv.append("ما فيه ملاحظات.");
        it.advice = adv.toString().trim();
    }

    // ---------------------------------------------------------------- analysis

    private static void recommend(Context c, Model.ScanResult r) {
        if (r.rebootsDriving > 0) {
            r.recs.add(new Model.Rec("المسجل يطفي ويشتغل من نفسه وأنت تسوق (" + r.rebootsDriving + " آخر أسبوع)",
                    "هذا مو من تطبيق: الجهاز كله ينقطع. غالباً من الكهرب (سلك البطارية الأصفر أو الأرضي الأسود أو علبة الكان باص مو ثابتة) أو من الحرارة. "
                            + "شيّك التوصيلات، وإذا استمر كلّم البائع. التفاصيل في صفحة «الانطفاء».",
                    Model.BAD, 100, null, null, Model.GO_REBOOTS));
        }
        long now = System.currentTimeMillis();
        Intent usageSettings = new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS);

        if (!r.usageAccess) {
            r.recs.add(new Model.Rec("فعّل «الوصول لبيانات الاستخدام»", "بدونها ما أقدر أعرف وش يشتغل بالخلفية ولا وش ما تستخدمه. فعّلها لـ«فحص المسجل» وارجع، والفحص يتعاد لحاله.", Model.BAD, 100, usageSettings, "فتح الإعداد", Model.GO_NONE));
        }

        long days = r.uptimeMs / DAY;
        if (r.uptimeMs > 7 * DAY) {
            r.recs.add(new Model.Rec("سوّ إعادة تشغيل كاملة", "صار للمسجل " + Ui.dur(r.uptimeMs) + " بدون إعادة تشغيل. إطفاء السيارة يدخله وضع سكون بس، والمخلفات تتراكم.", Model.BAD, 90, null, null, Model.GO_NONE));
        } else if (days >= 3) {
            r.recs.add(new Model.Rec("سوّ إعادة تشغيل كاملة", "صار للمسجل " + Ui.dur(r.uptimeMs) + " بدون إعادة تشغيل كاملة.", Model.WARN, 60, null, null, Model.GO_NONE));
        }

        if (!Float.isNaN(r.maxTemp) && r.maxTemp >= 70) {
            r.recs.add(new Model.Rec("الجهاز حار (" + Ui.num("%.0f°", r.maxTemp) + ")", "الحرارة تخلّي المعالج يبطّئ نفسه. تأكد إن مروحة المسجل شغالة وإن التهوية خلفه مو مسدودة، وأعد الفحص بعد ما يبرد.", r.maxTemp >= 80 ? Model.BAD : Model.WARN, r.maxTemp >= 80 ? 95 : 70, null, null, Model.GO_NONE));
        }
        if (r.throttled) {
            r.recs.add(new Model.Rec("المعالج مقيّد", "السرعة القصوى للمعالج أقل من الطبيعي، وغالباً السبب الحرارة.", Model.WARN, 65, null, null, Model.GO_NONE));
        }

        if (r.ramTotal > 0) {
            double free = (double) r.ramAvail / r.ramTotal;
            if (r.ramLow || free < 0.12) {
                r.recs.add(new Model.Rec("الذاكرة شبه ممتلئة", "المتاح " + Ui.bytes(r.ramAvail) + " بس. سكّر التطبيقات المفتوحة، وعطّل اللي تشتغل بالخلفية.", Model.BAD, 85, null, null, Model.GO_APPS));
            } else if (free < 0.22) {
                r.recs.add(new Model.Rec("الذاكرة المتاحة قليلة", "المتاح " + Ui.bytes(r.ramAvail) + " من " + Ui.bytes(r.ramTotal) + ".", Model.WARN, 55, null, null, Model.GO_APPS));
            }
        }

        if (r.storTotal > 0) {
            double free = (double) r.storFree / r.storTotal;
            if (free < 0.08 || r.storFree < 3L * 1024 * 1024 * 1024) {
                r.recs.add(new Model.Rec("المساحة قليلة", "الفاضي " + Ui.bytes(r.storFree) + " بس. امسح الملفات والتطبيقات اللي ما تحتاجها.", Model.BAD, 80, new Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS), "التخزين", Model.GO_NONE));
            }
        }

        if (r.appsBad > 0 || r.appsWarn > 0) {
            StringBuilder names = new StringBuilder();
            int shown = 0;
            for (Model.AppItem it : r.apps) {
                if (it.critical || it.favorite || !it.enabled) continue;
                if (it.level != Model.BAD && it.level != Model.WARN) continue;
                if (shown > 0) names.append("، ");
                names.append(it.label);
                if (++shown >= 4) break;
            }
            int total = r.appsBad + r.appsWarn;
            String more = total > shown ? " وغيرها" : "";
            r.recs.add(new Model.Rec("عطّل التطبيقات اللي تثقله (" + total + ")", names + more + ". من صفحة كل تطبيق اضغط «تعطيل» أو «إيقاف إجباري».", r.appsBad > 0 ? Model.BAD : Model.WARN, r.appsBad > 0 ? 88 : 58, null, "عرض التطبيقات", Model.GO_APPS));
        }

        for (Model.Check ch : r.checks) {
            if (ch.level != Model.WARN && ch.level != Model.BAD) continue;
            r.recs.add(new Model.Rec(ch.title, ch.detail, ch.level, ch.level == Model.BAD ? 75 : 45, ch.action, ch.actionLabel, Model.GO_NONE));
        }

        Intent store = c.getPackageManager().getLaunchIntentForPackage("com.android.vending");
        r.recs.add(new Model.Rec("وقّف تحديث التطبيقات التلقائي", "التحديث وأنت تسوق يثقّل الجهاز. متجر Play ← صورة حسابك ← الإعدادات ← إعدادات الشبكة ← لا تحدّث تلقائياً.", Model.INFO, 10, store, "فتح المتجر", Model.GO_NONE));

        Collections.sort(r.recs, new Comparator<Model.Rec>() {
            @Override
            public int compare(Model.Rec a, Model.Rec b) {
                return b.weight - a.weight;
            }
        });
    }

    private static void score(Model.ScanResult r) {
        int s = 100;
        if (r.ramTotal > 0) {
            double free = (double) r.ramAvail / r.ramTotal;
            if (r.ramLow || free < 0.12) s -= 15;
            else if (free < 0.22) s -= 7;
        }
        if (r.storTotal > 0 && ((double) r.storFree / r.storTotal < 0.08)) s -= 10;
        if (!Float.isNaN(r.maxTemp)) {
            if (r.maxTemp >= 80) s -= 20;
            else if (r.maxTemp >= 70) s -= 10;
        }
        if (r.throttled) s -= 8;
        s -= Math.min(30, r.rebootsDriving * 10);
        if (r.uptimeMs > 7 * DAY) s -= 10;
        else if (r.uptimeMs > 3 * DAY) s -= 5;
        for (Model.Check ch : r.checks) {
            if (ch.level == Model.BAD) s -= 7;
            else if (ch.level == Model.WARN) s -= 3;
        }
        s -= Math.min(24, r.appsBad * 4);
        s -= Math.min(8, r.appsWarn);
        if (r.bootCount > 6) s -= 4;
        if (s < 0) s = 0;
        if (s > 100) s = 100;
        r.score = s;
    }

    // ---------------------------------------------------------------- helpers

    static Intent appDetails(String pkg) {
        Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
        i.setData(Uri.fromParts("package", pkg, null));
        return i;
    }

    private static List<String> componentLabels(Context c, String flat) {
        List<String> out = new ArrayList<>();
        if (flat == null || flat.trim().isEmpty()) return out;
        PackageManager pm = c.getPackageManager();
        for (String part : flat.split(":")) {
            ComponentName cn = ComponentName.unflattenFromString(part.trim());
            if (cn == null) continue;
            String name = cn.getPackageName();
            try {
                name = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(cn.getPackageName(), 0)));
            } catch (Throwable ignored) {
                // keep package name
            }
            if (!out.contains(name)) out.add(name);
        }
        return out;
    }

    private static String safeSecure(ContentResolver cr, String key) {
        try {
            return Settings.Secure.getString(cr, key);
        } catch (Throwable t) {
            return null;
        }
    }

    private static int safeGlobalInt(ContentResolver cr, String key) {
        try {
            return Settings.Global.getInt(cr, key, -1);
        } catch (Throwable t) {
            return -1;
        }
    }

    private static String firstLine(File f) {
        BufferedReader br = null;
        try {
            br = new BufferedReader(new FileReader(f), 256);
            return br.readLine();
        } catch (Throwable t) {
            return null;
        } finally {
            if (br != null) {
                try {
                    br.close();
                } catch (Throwable ignored) {
                    // ignore
                }
            }
        }
    }

    private static long readLong(File f) {
        String s = firstLine(f);
        if (s == null) return -1;
        try {
            return Long.parseLong(s.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static String trim(float v) {
        if (v == Math.round(v)) return String.valueOf(Math.round(v));
        return Ui.num("%.1f", v);
    }

    private static void add(StringBuilder sb, String s) {
        if (sb.length() > 0) sb.append(" • ");
        sb.append(s);
    }

    static String join(List<String> parts) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) sb.append("، ");
            sb.append(parts.get(i));
        }
        return sb.toString();
    }
}
