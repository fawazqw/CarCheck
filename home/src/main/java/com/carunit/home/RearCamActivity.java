package com.carunit.home;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.util.Size;
import android.view.Gravity;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.carunit.shared.Events;

import java.util.Collections;

/**
 * The rear camera with a button, without putting the car in reverse. The unit hands its camera
 * input to apps as an ordinary camera. The picture is let go the moment the car is put in reverse,
 * another app comes in front or two minutes pass, because the unit's own reverse screen needs the
 * same input. It runs in its own process: whatever happens to it, the launcher goes on.
 */
public class RearCamActivity extends Activity implements TextureView.SurfaceTextureListener {
    /** To the launcher's process: this screen came up or closed (it stops darkening the screen meanwhile). */
    static final String SHOWN = "com.carunit.home.REAR";
    private static final long MOST = 120_000L;
    private static final int REQUEST = 31;

    private final Handler main = new Handler(Looper.getMainLooper());
    /** The camera's own thread: opening and closing may take seconds there. */
    private Handler camera;
    private TextureView view;
    private TextView message;
    private View otherButton;
    private CameraManager manager;
    private String[] ids = {};
    /** Which of them now, how many had their turn, and how many times all of them did. */
    private int at;
    private int tried;
    private int round;
    private String id;
    /** Changed on the camera's thread only. */
    private volatile Opened device;
    /** Counts openings, so a late word from an earlier one is not taken for this one's. */
    private volatile int turns;
    private boolean running;
    private Size size = new Size(1280, 720);
    private int sensor;
    private boolean showing;
    private int frames;
    /** When the opening itself began: closing the one before it may take seconds. 0 until then. */
    private volatile long openedAt;
    /** This opening has shown a picture. */
    private boolean seen;
    /** The camera that sends frames of one colour: the right input, only nothing comes in on it yet. "" for none. */
    private String lit = "";
    /** Waiting on that one instead of going round. */
    private boolean stay;
    /** The one colour, for the diary. */
    private int tint;
    /** Only for the test on the emulator, whose camera always has a picture: until then it is taken for none. */
    private long blankUntil;
    /** What the unit says about reverse; null on another make. */
    private Unit unit;
    /** Screens of ours in this process: it ends with the last one. */
    private static int alive;

    @Override
    protected void onCreate(Bundle state) {
        alive++;
        setTheme(android.R.style.Theme_Material_NoActionBar_Fullscreen);
        super.onCreate(state);
        U.init(this);
        Window w = getWindow();
        w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        w.getDecorView().setBackgroundColor(0xFF000000);
        w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        blankUntil = android.os.SystemClock.elapsedRealtime() + getIntent().getIntExtra("blank", 0) * 1000L;
        manager = (CameraManager) getSystemService(Context.CAMERA_SERVICE);
        HandlerThread thread = new HandlerThread("rear");
        thread.start();
        camera = new Handler(thread.getLooper());
        setContentView(build());
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] {Manifest.permission.CAMERA}, REQUEST);
        }
    }

    private View build() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        view = new TextureView(this);
        view.setSurfaceTextureListener(this);
        view.setContentDescription("صورة الكاميرا الخلفية، اضغطها تقفل");
        // The quickest way out while driving: anywhere on the picture.
        view.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        root.addView(view, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        message = U.text(this, "", 22, U.TEXT, U.W_MEDIUM);
        message.setGravity(Gravity.CENTER);
        message.setLineSpacing(0, 1.3f);
        message.setTextDirection(View.TEXT_DIRECTION_RTL);
        // An input with nothing on it may be blue, grey or white: the words stand on their own ground.
        message.setBackground(U.press(0xE6101010, 0, 20));
        message.setPadding(U.u(24), U.u(16), U.u(24), U.u(16));
        FrameLayout.LayoutParams mp = new FrameLayout.LayoutParams(U.u(640), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        // Clear of the camera bubble above it.
        mp.topMargin = U.u(70);
        root.addView(message, mp);

        LinearLayout side = U.col(this);
        side.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        side.addView(button("إغلاق", true, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        }), lp(0));
        otherButton = button("كاميرا ثانية", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (running && ids.length > 1) step(false);
            }
        });
        otherButton.setVisibility(View.GONE);
        side.addView(otherButton, lp(10));
        side.addView(button("اعكس الصورة", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Store.setRearMirror(RearCamActivity.this, !Store.rearMirror(RearCamActivity.this));
                shape();
            }
        }), lp(10));
        side.addView(button("لف الصورة", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Store.setRearTurn(RearCamActivity.this, (turned() + 1) % 4);
                shape();
            }
        }), lp(10));
        side.addView(button("ملء الشاشة", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Store.setRearFill(RearCamActivity.this, !Store.rearFill(RearCamActivity.this));
                shape();
            }
        }), lp(10));
        // On the right: the camera bubble and the floating button live on the left.
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(U.u(150), ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER_VERTICAL | Gravity.RIGHT);
        sp.rightMargin = U.u(16);
        root.addView(side, sp);
        return root;
    }

    private View button(String s, boolean strong, View.OnClickListener l) {
        TextView t = U.text(this, s, 16, strong ? 0xFF0A0A0A : U.TEXT, U.W_MEDIUM);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setBackground(strong ? U.press(U.ACCENT, 0, 16) : U.press(0xCC141414, 0xFF333333, 16));
        t.setClickable(true);
        t.setContentDescription(s);
        t.setOnClickListener(l);
        return t;
    }

    private static LinearLayout.LayoutParams lp(int top) {
        return U.m(U.lp(ViewGroup.LayoutParams.MATCH_PARENT, U.u(50)), 0, top, 0, 0);
    }

    // ---------------------------------------------------------------- when it may hold the camera

    @Override
    protected void onResume() {
        super.onResume();
        showing = true;
        tell(true);
        unit = Unit.listen(this, new int[][] {{Unit.MAIN, Unit.REVERSE, Unit.REVERSE}}, new Unit.Word() {
            @Override
            public void heard(int module, int code, int[] ints, float[] floats, String[] texts) {
                if (ints != null && ints.length > 0 && ints[0] == 1) main.post(inReverse);
            }
        });
        main.postDelayed(enough, MOST);
        open();
    }

    @Override
    protected void onPause() {
        showing = false;
        close();
        if (unit != null) unit.close();
        unit = null;
        main.removeCallbacksAndMessages(null);
        tell(false);
        super.onPause();
        // Not kept behind another app: next time it starts afresh.
        if (!isFinishing() && !isChangingConfigurations() && checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) finish();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        alive--;
        Events.write();
        // Nothing else lives in this process.
        main.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (alive == 0) android.os.Process.killProcess(android.os.Process.myPid());
            }
        }, 600);
    }

    /** The unit's own screen needs the camera now. */
    private final Runnable inReverse = new Runnable() {
        @Override
        public void run() {
            if (!showing || isFinishing()) return;
            Events.add(RearCamActivity.this, "الكاميرا الخلفية: رجّعت ريوس، تركتها لشاشة المسجل");
            finish();
        }
    };

    private final Runnable enough = new Runnable() {
        @Override
        public void run() {
            finish();
        }
    };

    private void tell(boolean shown) {
        try {
            sendBroadcast(new Intent(SHOWN).setPackage(getPackageName()).putExtra("shown", shown), CamCard.PERMISSION);
        } catch (Throwable ignored) {
            // the screen only stays darker
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) open();
        else say("اسمح لـ«واجهة المسجل» باستخدام الكاميرا عشان تطلع الصورة.");
    }

    // ---------------------------------------------------------------- the camera

    /** Opens the camera to try now. Everything that can block is done on the camera's own thread, in order. */
    private void open() {
        if (!showing || !view.isAvailable() || running) return;
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return;
        if (ids.length == 0) list();
        if (ids.length == 0) {
            Events.add(this, "الكاميرا الخلفية: المسجل ما يعطي التطبيقات أي كاميرا");
            say("المسجل ما يعطي التطبيقات صورة الكاميرا.\nصدّر السجل وأرسله، وأدوّر لها طريقة ثانية.");
            return;
        }
        otherButton.setVisibility(ids.length > 1 ? View.VISIBLE : View.GONE);
        id = ids[at];
        running = true;
        frames = 0;
        seen = false;
        openedAt = 0;
        if (round == 0) say(ids.length == 1 ? "أفتح الكاميرا…" : "أدوّر الصورة: كاميرا " + (tried + 1) + " من " + ids.length + "…");
        final int turn = ++turns;
        final String which = id;
        try {
            CameraCharacteristics ch = manager.getCameraCharacteristics(which);
            Integer so = ch.get(CameraCharacteristics.SENSOR_ORIENTATION);
            sensor = so == null ? 0 : so;
            size = best(ch);
        } catch (Throwable t) {
            sensor = 0;
            size = new Size(1280, 720);
        }
        final Size want = size;
        final SurfaceTexture st = view.getSurfaceTexture();
        shape();
        main.removeCallbacks(look);
        main.postDelayed(look, 800);
        camera.post(new Runnable() {
            @Override
            public void run() {
                if (turns != turn) return;
                openedAt = android.os.SystemClock.elapsedRealtime();
                try {
                    st.setDefaultBufferSize(want.getWidth(), want.getHeight());
                    manager.openCamera(which, new Opened(turn, new Surface(st)), camera);
                } catch (Throwable t) {
                    nothing(turn, t.getClass().getSimpleName() + " " + t.getMessage());
                }
            }
        });
    }

    /** The cameras in the order to try: the one that gave a picture, those the unit itself opened, the rest. */
    private void list() {
        try {
            ids = manager.getCameraIdList();
        } catch (Throwable t) {
            ids = new String[0];
        }
        String[] first = {getIntent().getStringExtra("first"), Store.rearUnit(this), Store.rearGood(this)};
        for (String f : first) {
            for (int i = 1; i < ids.length; i++) {
                if (!ids[i].equals(f)) continue;
                System.arraycopy(ids, 0, ids, 1, i);
                ids[0] = f;
                break;
            }
        }
        at = 0;
    }

    /** One opened camera, on the camera's thread. */
    private final class Opened extends CameraDevice.StateCallback {
        private final int turn;
        private final Surface surface;
        private CameraDevice mine;

        Opened(int turn, Surface surface) {
            this.turn = turn;
            this.surface = surface;
        }

        @Override
        public void onOpened(CameraDevice d) {
            mine = d;
            if (turns != turn) {
                shut();
                return;
            }
            device = this;
            try {
                final CaptureRequest.Builder b = d.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
                b.addTarget(surface);
                d.createCaptureSession(Collections.singletonList(surface), new CameraCaptureSession.StateCallback() {
                    @Override
                    public void onConfigured(CameraCaptureSession s) {
                        try {
                            if (turns == turn) s.setRepeatingRequest(b.build(), null, camera);
                        } catch (Throwable t) {
                            nothing(turn, "ما بدأت: " + t.getMessage());
                        }
                    }

                    @Override
                    public void onConfigureFailed(CameraCaptureSession s) {
                        nothing(turn, "ما قبلت المقاس " + size);
                    }
                }, camera);
            } catch (Throwable t) {
                nothing(turn, t.getClass().getSimpleName() + " " + t.getMessage());
            }
        }

        @Override
        public void onDisconnected(CameraDevice d) {
            mine = d;
            shut();
            main.post(new Runnable() {
                @Override
                public void run() {
                    if (!showing || turns != turn) return;
                    // Something stronger took it: the unit's reverse screen. So this is the one to begin with.
                    Store.setRearUnit(RearCamActivity.this, id);
                    Events.add(RearCamActivity.this, "الكاميرا الخلفية: كاميرا " + id + " أخذها تطبيق ثاني (شاشة الريوس غالبًا)");
                    finish();
                }
            });
        }

        @Override
        public void onError(CameraDevice d, int error) {
            mine = d;
            shut();
            nothing(turn, "خطأ " + error);
        }

        void shut() {
            if (device == this) device = null;
            try {
                if (mine != null) mine.close();
            } catch (Throwable ignored) {
                // already closed
            }
            mine = null;
            surface.release();
        }
    }

    private static Size best(CameraCharacteristics ch) {
        StreamConfigurationMap map = ch.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
        Size[] all = map == null ? null : map.getOutputSizes(SurfaceTexture.class);
        Size best = null;
        if (all != null) {
            for (Size s : all) {
                if (s.getWidth() > 1920 || s.getHeight() > 1080) continue;
                if (best == null || (long) s.getWidth() * s.getHeight() > (long) best.getWidth() * best.getHeight()) best = s;
            }
        }
        return best == null ? new Size(1280, 720) : best;
    }

    /** From any thread: this camera gives no picture. The next one gets its turn. */
    private void nothing(final int turn, final String why) {
        main.post(new Runnable() {
            @Override
            public void run() {
                if (!showing || turns != turn || !running) return;
                if (round == 0) {
                    Events.add(RearCamActivity.this, "الكاميرا الخلفية: كاميرا " + id + " بدون صورة · " + size + " · "
                            + (frames == 0 ? "ولا إطار" : String.format(java.util.Locale.US, "لون واحد #%06X (%d إطار)", tint & 0xFFFFFF, frames)) + " · " + why);
                }
                if (frames > 0) lit = id;
                step(true);
            }
        });
    }

    /**
     * On to the next camera. After the last one it stays with the one that sends frames, so that the
     * picture shows the moment something comes in; without one it says so and goes round again.
     */
    private void step(boolean itself) {
        close();
        stay = false;
        at = (at + 1) % ids.length;
        if (itself && ++tried >= ids.length) {
            tried = 0;
            if (round++ == 0) {
                Events.add(this, "الكاميرا الخلفية: ولا كاميرا من " + ids.length + " أعطت صورة"
                        + (lit.isEmpty() ? "" : "، أنتظرها على كاميرا " + lit));
            }
            for (int i = 0; i < ids.length; i++) {
                if (!ids[i].equals(lit)) continue;
                at = i;
                stay = true;
            }
            if (!stay) {
                say("ولا كاميرا من " + ids.length + " أعطت صورة.\n\nوأنت واقف: حط ريوس مرة، وارجع افتح هالشاشة.\n"
                        + "بعض المسجلات ما تشغّل مدخل الكاميرا إلا بعد أول ريوس.");
            } else {
                say("وصلت لكاميرا الريوس، بس ما تجيها صورة.\nالغالب إن كهربها ما يشتغل إلا مع الريوس.\n\n"
                        + (unit != null ? "من إعدادات المصنع شغّل «Reverse power supply»،\nوتطلع الصورة هنا."
                        : "خل الفني يوصل كهربها على ACC، وتطلع الصورة هنا."));
            }
        }
        main.postDelayed(new Runnable() {
            @Override
            public void run() {
                open();
            }
        }, 250);
    }

    /** Lets the camera go. Never waits for it here: a camera without a signal takes seconds to close. */
    private void close() {
        turns++;
        running = false;
        main.removeCallbacks(look);
        camera.post(new Runnable() {
            @Override
            public void run() {
                if (device != null) device.shut();
            }
        });
    }

    // ---------------------------------------------------------------- is there a picture

    /** Looks at the picture itself: a camera without power gives nothing, or one even colour. */
    private final Runnable look = new Runnable() {
        @Override
        public void run() {
            if (!showing || !running) return;
            main.postDelayed(this, 700);
            long open = openedAt == 0 ? 0 : android.os.SystemClock.elapsedRealtime() - openedAt;
            if (frames > 0 && !even()) {
                say("");
                if (seen) return;
                seen = true;
                tried = 0;
                round = 0;
                Store.setRearGood(RearCamActivity.this, id);
                Events.add(RearCamActivity.this, "الكاميرا الخلفية: فيه صورة · كاميرا " + id + " من " + ids.length + " · " + size + " · دوران " + sensor
                        + " · بعد " + open / 100 / 10f + " ث");
            } else if (!seen && open > 4500 && (!stay || frames == 0)) {
                nothing(turns, "بعد " + open / 1000 + " ث");
            }
        }
    };

    private Bitmap small;

    private boolean even() {
        if (small == null) small = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888);
        try {
            view.getBitmap(small);
        } catch (Throwable t) {
            return false;
        }
        int[] px = new int[32 * 18];
        small.getPixels(px, 0, 32, 0, 0, 32, 18);
        int min = 255;
        int max = 0;
        int red = 0;
        int green = 0;
        int blue = 0;
        for (int p : px) {
            int g = ((p >> 16 & 255) + (p >> 8 & 255) + (p & 255)) / 3;
            min = Math.min(min, g);
            max = Math.max(max, g);
            red += p >> 16 & 255;
            green += p >> 8 & 255;
            blue += p & 255;
        }
        tint = red / px.length << 16 | green / px.length << 8 | blue / px.length;
        return max - min < 8 || android.os.SystemClock.elapsedRealtime() < blankUntil;
    }

    private void say(String s) {
        U.set(message, s);
        U.show(message, !s.isEmpty());
    }

    /**
     * Quarter turns to add. The unit describes its camera input as a phone's sensor, a quarter turn
     * off, though the picture of a car camera comes upright: until he chooses, that turn is undone.
     */
    private int turned() {
        int t = Store.rearTurn(this);
        return t >= 0 ? t : ((360 - sensor) / 90) % 4;
    }

    /** Fits the picture: its own shape or the whole screen, turned and mirrored as chosen. */
    private void shape() {
        float w = view.getWidth();
        float h = view.getHeight();
        if (w <= 0 || h <= 0) return;
        boolean lying = sensor % 180 == 0;
        float pw = lying ? size.getWidth() : size.getHeight();
        float ph = lying ? size.getHeight() : size.getWidth();
        int turn = turned() * 90;
        boolean side = turn % 180 != 0;
        // The picture's box after turning.
        float bw = side ? ph : pw;
        float bh = side ? pw : ph;
        float k = Math.min(w / bw, h / bh);
        float tw = Store.rearFill(this) ? w : bw * k;
        float th = Store.rearFill(this) ? h : bh * k;
        Matrix m = new Matrix();
        m.postScale((side ? th : tw) / w, (side ? tw : th) / h, w / 2, h / 2);
        m.postRotate(turn, w / 2, h / 2);
        if (Store.rearMirror(this)) m.postScale(-1, 1, w / 2, h / 2);
        view.setTransform(m);
    }

    // ---------------------------------------------------------------- TextureView

    @Override
    public void onSurfaceTextureAvailable(SurfaceTexture st, int w, int h) {
        open();
    }

    @Override
    public void onSurfaceTextureSizeChanged(SurfaceTexture st, int w, int h) {
        shape();
    }

    @Override
    public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
        close();
        return true;
    }

    @Override
    public void onSurfaceTextureUpdated(SurfaceTexture st) {
        frames++;
    }
}
