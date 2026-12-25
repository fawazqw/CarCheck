package app;

import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.IBinder;
import android.os.RemoteException;
import android.util.Log;

import com.syu.ipc.IModuleCallback;
import com.syu.ipc.IRemoteModule;
import com.syu.ipc.IRemoteToolkit;

import java.util.HashMap;
import java.util.Map;

/** Says a few values like the unit would, and "reverse" when the test tells it to. */
public class ToolkitService extends Service {
    private static final String TAG = "FakeUnit";
    private static final int REVERSE = 12;
    private final Map<IBinder, IModuleCallback> reverse = new HashMap<>();
    private int gear;
    private int asked;
    private int dropped;

    private final BroadcastReceiver test = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            gear = i.getIntExtra("reverse", 0);
            synchronized (reverse) {
                Log.i(TAG, "reverse " + gear + " to " + reverse.size() + " · asked " + asked + " · dropped " + dropped);
                for (IModuleCallback b : reverse.values()) {
                    try {
                        b.update(REVERSE, new int[] {gear}, null, null);
                    } catch (RemoteException e) {
                        Log.i(TAG, "gone: " + e);
                    }
                }
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        registerReceiver(test, new IntentFilter("com.syu.ms.TEST"));
    }

    @Override
    public void onDestroy() {
        unregisterReceiver(test);
        Log.i(TAG, "closed · asked " + asked + " · dropped " + dropped);
        super.onDestroy();
    }

    private final IRemoteToolkit.Stub toolkit = new IRemoteToolkit.Stub() {
        @Override
        public IRemoteModule getRemoteModule(int module) {
            Log.i(TAG, "module " + module);
            return module == 0 || module == 7 ? new Module(module) : null;
        }
    };

    private final class Module extends IRemoteModule.Stub {
        private final int id;

        Module(int id) {
            this.id = id;
        }

        @Override
        public void cmd(int code, int[] ints, float[] floats, String[] texts) {
            Log.i(TAG, "COMMAND " + id + ":" + code);
        }

        @Override
        public int get(int code, int[] ints, float[] floats, String[] texts) {
            Log.i(TAG, "GET " + id + ":" + code);
            return 0;
        }

        @Override
        public void register(IModuleCallback callback, int code, int now) throws RemoteException {
            asked++;
            if (id == 0 && code == REVERSE) {
                synchronized (reverse) {
                    reverse.put(callback.asBinder(), callback);
                }
            }
            if (now != 1) return;
            if (id == 0 && code == REVERSE) callback.update(code, new int[] {gear}, null, null);
            else if (id == 0 && code == 50) callback.update(code, new int[] {1}, null, null);
            else if (id == 7 && code == 27) callback.update(code, new int[] {44}, new float[] {1.5f}, new String[] {"22"});
            else if (id == 7 && code == 1000) callback.update(code, new int[] {6357447}, null, null);
            else callback.update(code, null, null, null);
        }

        @Override
        public void unregister(IModuleCallback callback, int code) {
            dropped++;
            if (id == 0 && code == REVERSE) {
                synchronized (reverse) {
                    reverse.remove(callback.asBinder());
                }
                Log.i(TAG, "reverse no longer wanted, left " + reverse.size());
            }
        }
    }

    @Override
    public IBinder onBind(Intent i) {
        return toolkit;
    }
}
