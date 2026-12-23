package com.carunit.home;

import android.os.Handler;
import android.os.Message;

import java.lang.reflect.Method;

/**
 * Hears from this make of unit (Topway) that the car was put in reverse. Its firmware has a class
 * for it that is only on these units, so it is looked up by name and only listened to, never
 * written to. On any other unit nothing happens: the system then takes the camera from us itself.
 */
final class Reverse extends Handler {
    /** The two words the unit's own car app takes as reverse: 1 in, 0 out. */
    private static final int WORD = 0x20B;
    private static final int WORD_2 = 0x9F1C;

    private final Runnable onReverse;
    private Object unit;

    private Reverse(Handler h, Runnable onReverse) {
        super(h.getLooper());
        this.onReverse = onReverse;
    }

    /** Null when the unit has no such class or refuses. */
    static Reverse listen(Handler h, Runnable onReverse) {
        Reverse r = new Reverse(h, onReverse);
        try {
            Class<?> k = Class.forName("android.tw.john.TWUtil");
            Object u = k.getConstructor().newInstance();
            Object got = k.getMethod("open", short[].class).invoke(u, (Object) new short[] {(short) WORD, (short) WORD_2});
            if (got instanceof Integer && (Integer) got != 0) return null;
            r.unit = u;
            k.getMethod("start").invoke(u);
            k.getMethod("addHandler", String.class, Handler.class).invoke(u, "carunit", r);
            return r;
        } catch (Throwable t) {
            r.stop();
            return null;
        }
    }

    @Override
    public void handleMessage(Message m) {
        int what = m.what & 0xFFFF;
        if ((what == WORD || what == WORD_2) && m.arg1 == 1) onReverse.run();
    }

    void stop() {
        Object u = unit;
        unit = null;
        if (u == null) return;
        call(u, "removeHandler", "carunit");
        call(u, "stop", null);
        call(u, "close", null);
    }

    private static void call(Object u, String name, String arg) {
        try {
            Method m = arg == null ? u.getClass().getMethod(name) : u.getClass().getMethod(name, String.class);
            if (arg == null) m.invoke(u);
            else m.invoke(u, arg);
        } catch (Throwable ignored) {
            // the process ends with the screen anyway
        }
    }
}
