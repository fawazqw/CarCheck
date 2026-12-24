package com.carunit.cams;

import android.Manifest;
import android.app.AppOpsManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.DropBoxManager;
import android.os.Process;
import android.os.SystemClock;
import android.provider.Settings;

import com.carunit.shared.Events;
import com.carunit.shared.Health;
import com.carunit.shared.Report;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * Keeps the last stretch of the unit's own log (LogFilter chooses the lines), with the permission
 * given once by a command (READ_LOGS). The log is gone when the unit restarts, so ours is what is
 * left of the minutes before; the pieces before the last three restarts are kept apart. After a
 * restart it also notes what the system says about why it started.
 */
final class SysLog {
    private static final String NOW = "syslog.txt";
    private static final String OLD = "syslog.1.txt";
    private static final String BOOTS = "boots.txt";
    private static final int PART = 200_000;
    private static final int KEEP = 3;
    private static final String[] TAGS = {"SYSTEM_BOOT", "SYSTEM_RESTART", "SYSTEM_LAST_KMSG", "SYSTEM_RECOVERY_KMSG", "APANIC_CONSOLE",
            "system_server_watchdog", "system_server_crash", "system_server_anr", "SYSTEM_TOMBSTONE"};

    private static final LogFilter FILTER = new LogFilter();
    private static final StringBuilder WAITING = new StringBuilder();
    private static boolean running;
    private static boolean bootNoted;
    private static volatile int kept;
    private static volatile String problem = "";

    private SysLog() {}

    /** The permission that only a command can give. */
    static boolean allowed(Context c) {
        return c.checkSelfPermission(Manifest.permission.READ_LOGS) == PackageManager.PERMISSION_GRANTED;
    }

    /** "Usage access" from the settings: with it the system also shows its own crash records. */
    static boolean usage(Context c) {
        try {
            AppOpsManager a = (AppOpsManager) c.getSystemService(Context.APP_OPS_SERVICE);
            int mode = a.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.getPackageName());
            return mode == AppOpsManager.MODE_ALLOWED || mode == AppOpsManager.MODE_DEFAULT
                    && c.checkSelfPermission("android.permission.PACKAGE_USAGE_STATS") == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    static void searching(boolean on) {
        FILTER.searching = on;
    }

    /** Safe to call again and again: it starts once, when the permission is there. */
    static synchronized void start(Context c) {
        if (running || bootNoted && !allowed(c)) return;
        running = true;
        bootNoted = true;
        final Context app = c.getApplicationContext();
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
                boolean fresh = false;
                try {
                    fresh = newBoot(app);
                } catch (Throwable e) {
                    problem = "boot: " + e;
                }
                if (allowed(app)) follow(app, fresh);
                synchronized (SysLog.class) {
                    running = false;
                }
            }
        }, "syslog");
        t.start();
    }

    // ---------------------------------------------------------------- the unit started again

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("syslog", Context.MODE_PRIVATE);
    }

    private static int boot(Context c) {
        try {
            return Settings.Global.getInt(c.getContentResolver(), Settings.Global.BOOT_COUNT);
        } catch (Throwable t) {
            return -1;
        }
    }

    /** True the first time in this run of the unit: the log of the one before is put aside. */
    private static boolean newBoot(Context c) {
        int n = boot(c);
        SharedPreferences p = sp(c);
        if (n >= 0 && n == p.getInt("boot", -2)) return false;
        p.edit().putInt("boot", n).apply();
        File dir = c.getFilesDir();
        String was = Report.readFile(new File(dir, OLD), PART) + Report.readFile(new File(dir, NOW), PART);
        if (!was.isEmpty()) {
            if (was.length() > 150_000) was = was.substring(was.length() - 150_000);
            write(new File(dir, "before-" + String.format(java.util.Locale.US, "%06d", Math.max(0, n)) + ".txt"), was, false);
            keepNewest(dir, "before-");
        }
        delete(new File(dir, OLD));
        delete(new File(dir, NOW));
        String facts = Health.bootFacts();
        String minutes = Health.lastMinutes(c);
        append(c, "\n#### boot " + n + " · " + stamp() + "\n" + (facts.isEmpty() ? "(the system gives no reason)\n" : facts)
                + (minutes.isEmpty() ? "" : "before it (heat/free MB/jolt/speed, every 15 s): " + minutes + "\n"));
        if (!facts.isEmpty()) Events.add(c, "سبب التشغيل عند النظام: " + facts.trim().replace("\n", " · "));
        return true;
    }

    private static String stamp() {
        return Report.stamp(System.currentTimeMillis()) + " (+" + SystemClock.elapsedRealtime() / 1000 + "s)";
    }

    /** The system's own records of crashes and of its start, those not noted before. */
    private static void records(Context c) {
        if (!usage(c)) return;
        DropBoxManager box = (DropBoxManager) c.getSystemService(Context.DROPBOX_SERVICE);
        if (box == null) return;
        SharedPreferences p = sp(c);
        Set<String> seen = new HashSet<>(p.getStringSet("seen", new HashSet<String>()));
        Set<String> now = new HashSet<>();
        StringBuilder names = new StringBuilder();
        for (String tag : TAGS) {
            long at = 0;
            for (int i = 0; i < 40; i++) {
                DropBoxManager.Entry e = box.getNextEntry(tag, at);
                if (e == null) break;
                at = e.getTimeMillis();
                String key = tag + at;
                now.add(key);
                String text = seen.contains(key) ? null : e.getText(60_000);
                e.close();
                if (text == null) continue;
                boolean kernel = tag.contains("KMSG") || tag.contains("APANIC");
                String part = shorten(text, kernel);
                // The kernel knows no places or people, and its numbers are the times.
                append(c, "\n---- " + tag + " · " + Report.stamp(at) + "\n" + (kernel ? part : LogFilter.clean(part)));
                if (!tag.equals("SYSTEM_BOOT")) names.append(names.length() == 0 ? "" : "، ").append(tag);
            }
        }
        p.edit().putStringSet("seen", now).apply();
        if (names.length() > 0) Events.add(c, "النظام مسجّل عنده: " + names);
    }

    /** The head of a record; of a kernel log also its end, where it stopped. */
    private static String shorten(String text, boolean end) {
        String[] l = text.split("\n");
        StringBuilder b = new StringBuilder();
        int head = Math.min(l.length, end ? 15 : 45);
        for (int i = 0; i < head; i++) b.append(cut(l[i])).append('\n');
        if (end && l.length > head) {
            b.append("…\n");
            for (int i = Math.max(head, l.length - 90); i < l.length; i++) b.append(cut(l[i])).append('\n');
        }
        return b.toString();
    }

    private static String cut(String s) {
        return s.length() > 240 ? s.substring(0, 240) + "…" : s;
    }

    // ---------------------------------------------------------------- following the log

    /** fresh: the unit has just started, so the lines from before this app ran are read too. */
    private static void follow(Context c, boolean fresh) {
        java.lang.Process p = null;
        Thread writer = null;
        try {
            java.util.List<String> cmd = new java.util.ArrayList<>(Arrays.asList("logcat", "-b", "main,system,crash", "-v", "threadtime"));
            if (!fresh) cmd.addAll(Arrays.asList("-T", "1"));
            cmd.add("*:I");
            p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
            writer = new Thread(new Flusher(c), "syslog-write");
            writer.start();
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8), 32768);
            String mine = String.format(java.util.Locale.US, " %5d ", Process.myPid());
            String line;
            while ((line = r.readLine()) != null) {
                // Our own lines are in the diary already.
                if (line.length() > 24 && line.startsWith(mine, 18)) continue;
                String keep = FILTER.take(line, SystemClock.elapsedRealtime());
                if (keep == null) continue;
                kept++;
                if (fresh) why(c, keep);
                synchronized (WAITING) {
                    if (WAITING.length() < 100_000) WAITING.append(keep).append('\n');
                }
            }
            problem = "logcat ended";
        } catch (Throwable t) {
            problem = String.valueOf(t);
        } finally {
            if (writer != null) writer.interrupt();
            if (p != null) p.destroy();
        }
    }

    private static boolean whySaid;

    /** The system says once, early on, why it started: "reboot", "kernel_panic", "cold"… */
    private static void why(Context c, String line) {
        String mark = "Canonical boot reason: ";
        int i = whySaid ? -1 : line.indexOf(mark);
        if (i < 0) return;
        whySaid = true;
        String reason = line.substring(i + mark.length()).trim();
        Events.add(c, "سبب التشغيل من سجل النظام: " + reason);
        Health.reason(c, reason);
    }

    /** Puts what came in on the disk every ten seconds, so it is there if the power goes. */
    private static final class Flusher implements Runnable {
        private final Context c;
        /** Looks at the system's records done: right away, a little later, and once all is up. */
        private int looks;

        Flusher(Context c) {
            this.c = c;
        }

        @Override
        public void run() {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
            try {
                while (true) {
                    Thread.sleep(10_000L);
                    flush(c);
                    // The system files them a little after it starts, under a clock months back, and
                    // may throw them away as too old once it finds the time: so the first look is early.
                    long up = SystemClock.elapsedRealtime();
                    if (looks == 0 || looks == 1 && up > 50_000L || looks == 2 && up > 100_000L) {
                        looks++;
                        try {
                            records(c);
                        } catch (Throwable t) {
                            problem = "records: " + t;
                        }
                    }
                }
            } catch (InterruptedException e) {
                flush(c);
            }
        }
    }

    private static synchronized void flush(Context c) {
        String s;
        synchronized (WAITING) {
            if (WAITING.length() == 0) return;
            s = WAITING.toString();
            WAITING.setLength(0);
        }
        File now = new File(c.getFilesDir(), NOW);
        if (now.length() > PART) {
            File old = new File(c.getFilesDir(), OLD);
            delete(old);
            //noinspection ResultOfMethodCallIgnored
            now.renameTo(old);
        }
        write(now, s, true);
    }

    /** Something worth a look just happened: a copy of the last lines that later ones can't push out. */
    static void snap(final Context c, final String why) {
        if (!allowed(c)) return;
        new Thread(new Runnable() {
            @Override
            public void run() {
                // The lines about it may still be on their way.
                SystemClock.sleep(3000);
                flush(c);
                File dir = c.getFilesDir();
                String s = Report.readFile(new File(dir, NOW), 60_000);
                if (s.length() < 30_000) s = Report.readFile(new File(dir, OLD), 60_000 - s.length()) + s;
                if (s.isEmpty()) return;
                write(new File(dir, "snap-" + System.currentTimeMillis() + ".txt"), "(" + why + " · " + stamp() + ")\n" + s, false);
                keepNewest(dir, "snap-");
            }
        }, "syslog-snap").start();
    }

    // ---------------------------------------------------------------- files

    private static File[] list(File dir, final String prefix) {
        File[] f = dir.listFiles(new java.io.FilenameFilter() {
            @Override
            public boolean accept(File d, String name) {
                return name.startsWith(prefix);
            }
        });
        if (f == null) return new File[0];
        Arrays.sort(f, new java.util.Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return Long.compare(order(a), order(b));
            }
        });
        return f;
    }

    /** By the number in the name: the unit's clock is months back when it starts. */
    private static long order(File f) {
        String n = f.getName().replaceAll("\\D", "");
        try {
            return Long.parseLong(n);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static void keepNewest(File dir, String prefix) {
        File[] f = list(dir, prefix);
        for (int i = 0; i < f.length - KEEP; i++) delete(f[i]);
    }

    private static void append(Context c, String s) {
        File f = new File(c.getFilesDir(), BOOTS);
        if (f.length() > 120_000) {
            String half = Report.readFile(f, 60_000);
            int cut = half.indexOf("\n#### ");
            write(f, cut > 0 ? half.substring(cut) : half, false);
        }
        write(f, s, true);
    }

    private static void write(File f, String s, boolean more) {
        try {
            FileOutputStream o = new FileOutputStream(f, more);
            try {
                o.write(s.getBytes(StandardCharsets.UTF_8));
                o.getFD().sync();
            } finally {
                o.close();
            }
        } catch (Throwable t) {
            problem = "write: " + t;
        }
    }

    private static void delete(File f) {
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }

    // ---------------------------------------------------------------- the report

    static String state(Context c) {
        return "permission " + allowed(c) + " · usage access " + usage(c) + " · following " + running + " · lines kept " + kept
                + (problem.isEmpty() ? "" : " · " + problem);
    }

    /** Everything kept, for the report. */
    static void report(Context c, StringBuilder b) {
        flush(c);
        File dir = c.getFilesDir();
        Report.head(b, "why the unit started (each time)");
        String boots = Report.readFile(new File(dir, BOOTS), 120_000);
        b.append(boots.isEmpty() ? "(nothing yet)\n" : boots);
        if (!allowed(c)) {
            Report.head(b, "the unit's log");
            b.append("(no permission: only the command can give it)\n");
            return;
        }
        for (File f : list(dir, "before-")) part(b, "the unit's log before start " + order(f), f, 150_000);
        for (File f : list(dir, "snap-")) part(b, "the unit's log when it happened", f, 70_000);
        Report.head(b, "the unit's log now");
        String now = Report.readFile(new File(dir, NOW), 120_000);
        b.append(now.isEmpty() ? "(nothing kept yet)\n" : now);
    }

    private static void part(StringBuilder b, String title, File f, int max) {
        Report.head(b, title);
        b.append(Report.readFile(f, max));
    }
}
