package com.carunit.cams;

/** Off-device checks of the small helpers: the log's filter, the kept drive, the "no alerts" note. */
public class Small {
    static int fails;

    static void ok(String what, boolean good) {
        System.out.println((good ? "ok   " : "FAIL ") + what);
        if (!good) fails++;
    }

    public static void main(String[] a) {
        filter();
        track();
        silence();
        System.out.println(fails == 0 ? "ALL OK" : fails + " FAILED");
        if (fails > 0) System.exit(1);
    }

    static String line(String level, String tag, String text) {
        return "12-22 11:52:08.123  1234  5678 " + level + " " + tag + ": " + text;
    }

    static void filter() {
        LogFilter f = new LogFilter();
        ok("power line kept", "12-22 11:52:08.123 W PowerManagerService: Going to sleep".equals(f.take(line("W", "PowerManagerService", "Going to sleep"), 0)));
        ok("padded tag kept", f.take(line("E", "DEBUG   ", "signal 11 (SIGSEGV)"), 0) != null);
        ok("a tag with debug in it dropped", f.take(line("I", "OpenGLRendererDebug", "frame"), 0) == null);
        ok("other apps dropped", f.take(line("W", "WhatsApp", "message from Ali"), 0) == null);
        ok("accounts dropped", f.take(line("I", "AccountManagerService", "account a@b.com"), 0) == null);
        ok("the maker's phone lines dropped", f.take(line("I", "TWBluetooth", "incoming call 0555123456"), 0) == null);
        String s = f.take(line("I", "TWUtil", "acc off, volt 11.8 id 0555123456 mail a@b.com"), 0);
        ok("the maker's power lines kept and cleaned: " + s, s != null && !s.contains("0555") && !s.contains("a@b") && s.contains("11.8"));
        ok("ActivityManager only about ours", f.take(line("I", "ActivityManager", "Killing 1:com.whatsapp/u0"), 0) == null
                && f.take(line("I", "ActivityManager", "Killing 1:com.carunit.cams/u0"), 0) != null);
        ok("receiver sentences dropped", f.take(line("I", "GnssHal", "$GNRMC,101112,A,2731.12345,N"), 0) == null);
        s = f.take(line("W", "GnssLocationProvider", "fix 27.512345 41.690001 sv 17"), 0);
        ok("coordinates taken out: " + s, s != null && !s.contains("27.5") && s.contains("sv 17"));
        f = new LogFilter();
        int n = 0;
        for (int i = 0; i < 50; i++) if (f.take(line("I", "GnssHal", "tick " + i), 100 + i) != null) n++;
        ok("with a position one receiver line: " + n, n == 1);
        f.searching = true;
        n = 0;
        for (int i = 0; i < 50; i++) if (f.take(line("I", "GnssHal", "tick " + i), 20_000 + i) != null) n++;
        ok("while searching eight: " + n, n == 8);
        ok("the unit's noise dropped", f.take(line("E", "PowerHintCallback", "sceneId: 0 is invalid"), 40_000) == null
                && f.take(line("E", "GNSSMGT", "__ring_buffer_get: ringbuffer has not enough data to get!"), 40_000) == null
                && f.take(line("E", "GNSSMGT", "gps_power_Statusync: idle off fail, tried [1] times"), 40_000) != null);
        ok("the unit's word on reverse kept", f.take(line("I", "HandlerMain", "backcar : 1"), 60_000) != null
                && f.take(line("W", "com.syu.us", "camera open 1"), 60_000) != null && f.take(line("I", "SyuBt", "call from 0555123456"), 60_000) == null
                && f.take(line("I", "Cam3PowerPerf", "52, SprdCameraSystemPerformance: E"), 60_000) == null);
        ok("not a log line", f.take("--------- beginning of main", 0) == null && f.take("", 0) == null && f.take(null, 0) == null
                && f.take("12-22 11:52:08.123  1234  5678 W", 0) == null && f.take("12-22 11:52:08.123  1234  5678 W Tag without colon", 0) == null);
    }

    static void track() {
        Track t = new Track();
        ok("empty", t.isEmpty());
        for (int i = 0; i < 200; i++) t.add(i * 1000L, 27.5 + i * 1e-4, 41.7, 100, 90, 3, i < 150 ? "12 طريق, الملك" : "13 آخر", 0.9f, i > 180 ? "90001@400" : null);
        String s = t.text("سبب", "وقت", 180_000L);
        String[] l = s.split("\n");
        ok("90 lines and a head", l.length == 91 && l[0].startsWith(Track.HEAD));
        ok("oldest first: " + l[1], l[1].startsWith("-70.0,27.51100,41.70000,100,90,3,12 طريق  الملك,90,"));
        ok("same road as a mark: " + l[2], l[2].contains(",3,\",90,"));
        ok("last: " + l[90], l[90].startsWith("19.0,") && l[90].endsWith("90001@400"));
    }

    /** Steps every 5 s; returns the first moment (s) the wanted word is said, or -1. */
    static int say(Silence s, int from, int to, boolean fix, float kmh, int want) {
        for (int t = from; t <= to; t += 5) if (s.look(t * 1000L, t * 1000L, fix, kmh) == want) return t;
        return -1;
    }

    static void silence() {
        Silence s = new Silence();
        ok("just started: said after a minute", say(s, 0, 200, false, 0, Silence.LOST) == 60);
        ok("said once", say(s, 205, 900, false, 0, Silence.LOST) == -1);
        ok("back with the first reading", say(s, 905, 905, true, 80, Silence.BACK) == 905);
        ok("driving: said after 15 s", say(s, 910, 1000, false, 80, Silence.LOST) == 920);
        say(s, 1005, 1005, true, 5, Silence.BACK);
        ok("standing: a minute", say(s, 1010, 1200, false, 5, Silence.LOST) == 1065);
        // Parked: the unit sleeps for an hour of the clock, not of its own time.
        ok("slept: taken down without a word", s.look(4_800_000L, 1_205_000L, false, 5) == Silence.FORGET);
        int at = -1;
        for (int t = 5; t < 100; t += 5) if (s.look(4_800_000L + t * 1000L, 1_205_000L + t * 1000L, false, 5) == Silence.LOST) at = t;
        ok("after the sleep a minute again: " + at, at == 60);
        s = new Silence();
        ok("usual start says nothing", say(s, 0, 40, false, 0, Silence.LOST) == -1 && say(s, 45, 300, true, 60, Silence.BACK) == -1);
    }
}
