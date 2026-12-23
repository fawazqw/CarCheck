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
    private HandlerThread thread;
    private Handler camera;
    private TextureView view;
    private TextView message;
    private View otherButton;
    private CameraManager manager;
    private String[] ids = {};
    private String id;
    private CameraDevice device;
    private CameraCaptureSession session;
    private Surface surface;
    @SuppressWarnings("deprecation")
    private android.hardware.Camera old;
    private Size size = new Size(1280, 720);
    private int sensor;
    private boolean showing;
    private int opening;
    private int frames;
    private long openedAt;
    private boolean told;
    private Reverse reverse;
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
        manager = (CameraManager) getSystemService(Context.CAMERA_SERVICE);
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
        root.addView(message, new FrameLayout.LayoutParams(U.u(760), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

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
                next();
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
                Store.setRearTurn(RearCamActivity.this, (Store.rearTurn(RearCamActivity.this) + 1) % 4);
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
        reverse = Reverse.listen(main, new Runnable() {
            @Override
            public void run() {
                Events.add(RearCamActivity.this, "الكاميرا الخلفية: رجّعت ريوس، تركتها لشاشة المسجل");
                finish();
            }
        });
        main.postDelayed(enough, MOST);
        open();
    }

    @Override
    protected void onPause() {
        showing = false;
        close();
        if (reverse != null) reverse.stop();
        reverse = null;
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
        }, 1500);
    }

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

    private void open() {
        if (!showing || !view.isAvailable() || device != null || old != null || opening != 0) return;
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return;
        try {
            ids = manager.getCameraIdList();
        } catch (Throwable t) {
            ids = new String[0];
        }
        if (ids.length == 0) {
            Events.add(this, "الكاميرا الخلفية: المسجل ما يعطي التطبيقات أي كاميرا");
            say("المسجل ما يعطي التطبيقات صورة الكاميرا.\nصدّر السجل وأرسله، وأدوّر لها طريقة ثانية.");
            return;
        }
        otherButton.setVisibility(ids.length > 1 ? View.VISIBLE : View.GONE);
        id = Store.rearId(this);
        boolean known = false;
        for (String x : ids) known |= x.equals(id);
        if (!known) id = ids[0];
        frames = 0;
        told = false;
        openedAt = android.os.SystemClock.elapsedRealtime();
        say("أفتح الكاميرا…");
        thread = new HandlerThread("rear");
        thread.start();
        camera = new Handler(thread.getLooper());
        final int turn = ++turns;
        opening = turn;
        try {
            CameraCharacteristics ch = manager.getCameraCharacteristics(id);
            Integer so = ch.get(CameraCharacteristics.SENSOR_ORIENTATION);
            sensor = so == null ? 0 : so;
            size = best(ch);
            manager.openCamera(id, new CameraDevice.StateCallback() {
                @Override
                public void onOpened(final CameraDevice d) {
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!showing || opening != turn) {
                                d.close();
                                return;
                            }
                            opening = 0;
                            device = d;
                            start();
                        }
                    });
                }

                @Override
                public void onDisconnected(final CameraDevice d) {
                    d.close();
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!showing || turns != turn) return;
                            // Something stronger took it: the unit's reverse screen.
                            Events.add(RearCamActivity.this, "الكاميرا الخلفية: أخذها تطبيق ثاني (شاشة الريوس غالبًا)");
                            finish();
                        }
                    });
                }

                @Override
                public void onError(final CameraDevice d, final int error) {
                    d.close();
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            if (showing && turns == turn) failed("خطأ " + error);
                        }
                    });
                }
            }, camera);
        } catch (Throwable t) {
            failed(t.getClass().getSimpleName() + " " + t.getMessage());
        }
        main.removeCallbacks(look);
        main.postDelayed(look, 1500);
        shape();
    }

    private int turns;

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

    private void start() {
        try {
            SurfaceTexture st = view.getSurfaceTexture();
            if (st == null) return;
            st.setDefaultBufferSize(size.getWidth(), size.getHeight());
            surface = new Surface(st);
            final CameraDevice d = device;
            final CaptureRequest.Builder b = d.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
            b.addTarget(surface);
            d.createCaptureSession(Collections.singletonList(surface), new CameraCaptureSession.StateCallback() {
                @Override
                public void onConfigured(CameraCaptureSession s) {
                    try {
                        if (device != d) return;
                        session = s;
                        s.setRepeatingRequest(b.build(), null, camera);
                    } catch (Throwable t) {
                        later("ما بدأت الصورة: " + t.getMessage());
                    }
                }

                @Override
                public void onConfigureFailed(CameraCaptureSession s) {
                    later("ما قبلت المقاس " + size);
                }

                private void later(final String why) {
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            if (showing && device == d) failed(why);
                        }
                    });
                }
            }, camera);
        } catch (Throwable t) {
            failed(t.getClass().getSimpleName() + " " + t.getMessage());
        }
    }

    /** The newer way didn't work: the older one, which some units answer better. */
    @SuppressWarnings("deprecation")
    private void failed(String why) {
        if (old != null) return;
        close();
        Events.add(this, "الكاميرا الخلفية: الطريقة الأولى ما نفعت (كاميرا " + id + " · " + why + ")، أجرب الثانية");
        if (!showing) return;
        try {
            int n = 0;
            for (int i = 0; i < ids.length; i++) if (ids[i].equals(id)) n = i;
            old = android.hardware.Camera.open(n);
            android.hardware.Camera.Size s = old.getParameters().getPreviewSize();
            size = new Size(s.width, s.height);
            // This way hands over the picture as it is.
            sensor = 0;
            old.setPreviewTexture(view.getSurfaceTexture());
            old.startPreview();
            shape();
            main.removeCallbacks(look);
            main.postDelayed(look, 1500);
        } catch (Throwable t) {
            close();
            Events.add(this, "الكاميرا الخلفية: ما انفتحت (" + t + ")");
            say("ما قدرت أفتح الكاميرا.\nصدّر السجل وأرسله، وأدوّر لها طريقة ثانية.");
        }
    }

    @SuppressWarnings("deprecation")
    private void close() {
        opening = 0;
        turns++;
        try {
            if (session != null) session.close();
        } catch (Throwable ignored) {
            // already closed
        }
        session = null;
        try {
            if (device != null) device.close();
        } catch (Throwable ignored) {
            // already closed
        }
        device = null;
        if (surface != null) surface.release();
        surface = null;
        if (old != null) {
            try {
                old.stopPreview();
                old.release();
            } catch (Throwable ignored) {
                // already released
            }
        }
        old = null;
        if (thread != null) thread.quitSafely();
        thread = null;
    }

    private void next() {
        if (ids.length < 2) return;
        int at = 0;
        for (int i = 0; i < ids.length; i++) if (ids[i].equals(id)) at = i;
        Store.setRearId(this, ids[(at + 1) % ids.length]);
        close();
        open();
    }

    // ---------------------------------------------------------------- is there a picture

    /** No picture, or one even colour: most often the camera only has power in reverse. */
    private final Runnable look = new Runnable() {
        @Override
        public void run() {
            if (!showing || (device == null && old == null && opening == 0)) return;
            main.postDelayed(this, 1000);
            long open = android.os.SystemClock.elapsedRealtime() - openedAt;
            boolean flat = frames == 0 || even();
            if (!flat) {
                say("");
                if (!told) {
                    told = true;
                    Events.add(RearCamActivity.this, "الكاميرا الخلفية: فيه صورة · كاميرا " + id + " من " + ids.length + " · " + size + " · دوران " + sensor
                            + (old != null ? " · الطريقة الثانية" : "") + " · يسمع الريوس " + (reverse != null ? "نعم" : "لا") + " · بعد " + open / 1000 + " ث");
                }
            } else if (open > 5000) {
                say(frames == 0 ? "ما وصلت صورة من الكاميرا.\nالأغلب إن كهربها يجي من الريوس بس."
                        : "الكاميرا فاضية.\nالأغلب إن كهربها يجي من الريوس بس.");
                if (!told) {
                    told = true;
                    Events.add(RearCamActivity.this, "الكاميرا الخلفية: ما فيه صورة · كاميرا " + id + " من " + ids.length + " · " + size
                            + (frames == 0 ? " · ولا إطار" : " · لون واحد"));
                }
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
        for (int p : px) {
            int g = ((p >> 16 & 255) + (p >> 8 & 255) + (p & 255)) / 3;
            min = Math.min(min, g);
            max = Math.max(max, g);
        }
        return max - min < 8;
    }

    private void say(String s) {
        U.set(message, s);
        U.show(message, !s.isEmpty());
    }

    /** Fits the picture: its own shape or the whole screen, turned and mirrored as chosen. */
    private void shape() {
        float w = view.getWidth();
        float h = view.getHeight();
        if (w <= 0 || h <= 0) return;
        boolean lying = sensor % 180 == 0;
        float pw = lying ? size.getWidth() : size.getHeight();
        float ph = lying ? size.getHeight() : size.getWidth();
        int turn = Store.rearTurn(this) * 90;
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
