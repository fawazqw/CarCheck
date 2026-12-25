package com.carunit.home;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Binder;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.os.RemoteException;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Hears what this make of unit (FYT) tells its own apps about the car: reverse, lights, doors. Its
 * service answers any app. It is only listened to: the calls that command something are not in here.
 * On another make there is no such service, and a service with other names is left alone.
 */
final class Unit implements ServiceConnection {
    /** Called on a thread of the system's, not the main one. */
    interface Word {
        void heard(int module, int code, int[] ints, float[] floats, String[] texts);
    }

    /** The unit itself. */
    static final int MAIN = 0;
    /** What the car's box says. */
    static final int CAR = 7;
    /** Of MAIN: 1 when the car goes into reverse, 0 when it leaves it. */
    static final int REVERSE = 12;

    private static final String APP = "com.syu.ms";
    private static final String TOOLKIT = "com.syu.ipc.IRemoteToolkit";
    private static final String MODULE = "com.syu.ipc.IRemoteModule";
    private static final String CALLBACK = "com.syu.ipc.IModuleCallback";
    /** The numbers of the calls: getRemoteModule, register, unregister; and update on our side. */
    private static final int GET = 1;
    private static final int REGISTER = 3;
    private static final int UNREGISTER = 4;
    private static final int UPDATE = 1;

    private final Context ctx;
    private final int[][] wanted;
    private final Word word;
    private final HandlerThread thread = new HandlerThread("unit");
    private final Handler worker;
    private final List<Ear> ears = new ArrayList<>();
    private final CountDownLatch asked = new CountDownLatch(1);
    private volatile boolean closed;
    private volatile String trouble = "";

    private Unit(Context c, int[][] wanted, Word word) {
        ctx = c.getApplicationContext();
        this.wanted = wanted;
        this.word = word;
        thread.start();
        worker = new Handler(thread.getLooper());
    }

    /** wanted: {module, first code, last code} each. Null when the unit is of another make. */
    static Unit listen(Context c, int[][] wanted, Word word) {
        Unit u = new Unit(c, wanted, word);
        try {
            Intent i = new Intent().setComponent(new ComponentName(APP, "app.ToolkitService"));
            if (u.ctx.bindService(i, u, Context.BIND_AUTO_CREATE)) return u;
        } catch (Throwable ignored) {
            // it does not let us: the same as another make
        }
        u.close();
        return null;
    }

    void close() {
        if (closed) return;
        closed = true;
        try {
            ctx.unbindService(this);
        } catch (Throwable ignored) {
            // it was never bound
        }
        worker.post(new Runnable() {
            @Override
            public void run() {
                for (Ear e : ears) e.ask(UNREGISTER);
                ears.clear();
                thread.quitSafely();
            }
        });
    }

    @Override
    public void onServiceConnected(ComponentName name, final IBinder service) {
        worker.post(new Runnable() {
            @Override
            public void run() {
                try {
                    ask(service);
                } catch (Throwable t) {
                    trouble = t.toString();
                }
                asked.countDown();
            }
        });
    }

    @Override
    public void onServiceDisconnected(ComponentName name) {}

    private void ask(IBinder toolkit) throws RemoteException {
        if (closed) return;
        if (!TOOLKIT.equals(toolkit.getInterfaceDescriptor())) {
            trouble = "another service: " + toolkit.getInterfaceDescriptor();
            return;
        }
        for (int[] w : wanted) {
            IBinder module = null;
            for (Ear e : ears) if (e.module == w[0]) module = e.to;
            if (module == null) module = module(toolkit, w[0]);
            if (module == null || !MODULE.equals(module.getInterfaceDescriptor())) {
                trouble += (trouble.isEmpty() ? "" : ", ") + "no module " + w[0];
                continue;
            }
            Ear e = new Ear(module, w[0], w[1], w[2]);
            ears.add(e);
            e.ask(REGISTER);
        }
    }

    private static IBinder module(IBinder toolkit, int which) throws RemoteException {
        Parcel in = Parcel.obtain();
        Parcel out = Parcel.obtain();
        try {
            in.writeInterfaceToken(TOOLKIT);
            in.writeInt(which);
            toolkit.transact(GET, in, out, 0);
            out.readException();
            return out.readStrongBinder();
        } finally {
            in.recycle();
            out.recycle();
        }
    }

    /** Our end of one module: the unit calls it at once with the value it has, then at every change. */
    private final class Ear extends Binder {
        private final IBinder to;
        private final int module;
        private final int from;
        private final int until;

        Ear(IBinder to, int module, int from, int until) {
            this.to = to;
            this.module = module;
            this.from = from;
            this.until = until;
            attachInterface(null, CALLBACK);
        }

        void ask(int call) {
            for (int code = from; code <= until; code++) {
                Parcel in = Parcel.obtain();
                try {
                    in.writeInterfaceToken(MODULE);
                    in.writeStrongBinder(this);
                    in.writeInt(code);
                    if (call == REGISTER) in.writeInt(1);
                    // Never waits for the unit.
                    if (!to.transact(call, in, null, IBinder.FLAG_ONEWAY)) return;
                    if (code % 16 == 15) Thread.sleep(5);
                } catch (Throwable t) {
                    if (call == REGISTER) trouble = t.toString();
                    return;
                } finally {
                    in.recycle();
                }
            }
        }

        @Override
        protected boolean onTransact(int call, Parcel in, Parcel out, int flags) throws RemoteException {
            if (call != UPDATE) return super.onTransact(call, in, out, flags);
            in.enforceInterface(CALLBACK);
            int code = in.readInt();
            int[] ints = in.createIntArray();
            float[] floats = in.createFloatArray();
            String[] texts = in.createStringArray();
            if (!closed) {
                try {
                    word.heard(module, code, ints, floats, texts);
                } catch (Throwable ignored) {
                    // never the unit's problem
                }
            }
            if (out != null) out.writeNoException();
            return true;
        }
    }

    // ---------------------------------------------------------------- for the report

    /**
     * Everything the unit says now about itself and the car, one value a line, for the report. Only
     * these two parts: the others hold the phone's calls and the radio. Takes about two seconds.
     */
    static String values(Context c) {
        if (Looper.myLooper() == Looper.getMainLooper()) return "(not from here)\n";
        final Map<Long, String> got = new TreeMap<>();
        Unit u = listen(c, new int[][] {{MAIN, 0, 129}, {CAR, 0, 199}, {CAR, 1000, 1039}}, new Word() {
            @Override
            public void heard(int module, int code, int[] ints, float[] floats, String[] texts) {
                String v = text(ints, floats, texts);
                if (v.isEmpty()) return;
                synchronized (got) {
                    got.put(module * 1_000_000L + code, v);
                }
            }
        });
        if (u == null) return "(this make has no such service)\n";
        try {
            if (u.asked.await(4, TimeUnit.SECONDS)) Thread.sleep(1200);
            else u.trouble = "no answer";
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        u.close();
        StringBuilder b = new StringBuilder();
        if (!u.trouble.isEmpty()) b.append("trouble: ").append(u.trouble).append('\n');
        synchronized (got) {
            for (Map.Entry<Long, String> e : got.entrySet()) {
                b.append(e.getKey() / 1_000_000L).append(':').append(e.getKey() % 1_000_000L).append(" = ").append(e.getValue()).append('\n');
            }
        }
        return b.length() == 0 ? "(it said nothing)\n" : b.toString();
    }

    private static String text(int[] ints, float[] floats, String[] texts) {
        StringBuilder b = new StringBuilder();
        if (ints != null && ints.length > 0) b.append(Arrays.toString(ints.length > 24 ? Arrays.copyOf(ints, 24) : ints));
        if (floats != null && floats.length > 0) b.append(b.length() == 0 ? "" : " ").append(Arrays.toString(floats.length > 8 ? Arrays.copyOf(floats, 8) : floats));
        if (texts != null) {
            for (int i = 0; i < texts.length && i < 6; i++) {
                String s = String.valueOf(texts[i]);
                b.append(b.length() == 0 ? "" : " ").append('"').append(s.length() > 40 ? s.substring(0, 40) + "…" : s).append('"');
            }
        }
        return b.toString();
    }
}
