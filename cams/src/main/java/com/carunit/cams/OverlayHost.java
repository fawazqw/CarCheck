package com.carunit.cams;

import com.carunit.shared.Events;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.ResolveInfo;
import android.database.ContentObserver;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.graphics.drawable.ColorDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;

import java.util.Locale;

/**
 * Draws the camera bubble, the speed sign and the question after passing a site above every
 * app. It runs from the location service with the "display over other apps" permission, which
 * stays granted when the unit is switched off and on; without that permission it runs from the
 * accessibility service, as before. The accessibility service, when on, only tells it which app
 * is in front; the launcher tells it when its home screen shows. It reads nothing from the screen.
 */
final class OverlayHost implements Core.Watcher {
    static OverlayHost instance;

    private final Context ctx;
    private final int windowType;
    /** Started by the accessibility service (rather than with the overlay permission). */
    final boolean viaAccessibility;



    private final Handler handler = new Handler(Looper.getMainLooper());
    private WindowManager wm;
    private Core core;

    private Overlays.Bubble bubble;
    private WindowManager.LayoutParams bubbleLp;
    private boolean bubbleShown;
    private int bubbleShape = -1;
    private float bubbleScale = -1;

    private Overlays.SignPill sign;
    private WindowManager.LayoutParams signLp;
    private boolean signShown;
    private float signScale = -1;

    private Overlays.Prompt prompt;
    private WindowManager.LayoutParams promptLp;
    private long promptStart;

    private String fgPkg = "";
    private boolean inApp;
    private String homePkg = "";
    private boolean carHomeCard;
    private float dim;
    private long previewUntil;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            refresh();
            handler.postDelayed(this, 2000);
        }
    };

    private final Runnable refreshLater = new Runnable() {
        @Override
        public void run() {
            refresh();
        }
    };

    /**
     * Our own screens report when they come and go: the service may have started while one was
     * already in front, before any window change told it so.
     */
    static void ownScreen(boolean shown) {
        OverlayHost s = instance;
        if (s == null) return;
        s.handler.removeCallbacks(s.refreshLater);
        if (shown) s.refresh();
        // Leaving one screen for another of ours should not flash the windows.
        else s.handler.postDelayed(s.refreshLater, 600);
    }

    private final Runnable promptTick = new Runnable() {
        @Override
        public void run() {
            if (prompt == null) return;
            float left = 1f - (SystemClock.uptimeMillis() - promptStart) / 12000f;
            if (left <= 0) {
                hidePrompt();
                return;
            }
            prompt.left(left);
            handler.postDelayed(this, 200);
        }
    };

    private final ContentObserver dimObserver = new ContentObserver(handler) {
        @Override
        public void onChange(boolean selfChange) {
            readDim();
        }
    };

    /** Overlay windows may be shown with the "display over other apps" permission. */
    static boolean canDraw(Context c) {
        try {
            return Settings.canDrawOverlays(c);
        } catch (Throwable t) {
            return false;
        }
    }

    private OverlayHost(Context c, int type, boolean viaA11y) {
        ctx = c;
        windowType = type;
        viaAccessibility = viaA11y;
    }

    /** From the location service: take over with the overlay permission when it is granted. */
    static synchronized void startWithPermission(Context service) {
        if (!canDraw(service)) {
            if (instance == null) Events.add(service, "النوافذ ما بدأت: ما فيه إذن الظهور فوق التطبيقات");
            return;
        }
        OverlayHost h = instance;
        if (h != null && !h.viaAccessibility) return;
        if (h != null) h.stop();
        new OverlayHost(service, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, false).start();
    }

    /** From the accessibility service: run from it only when the overlay permission is missing. */
    static synchronized void startWithAccessibility(Context service) {
        if (instance != null) return;
        if (canDraw(service) && Tracker.running) return;
        new OverlayHost(service, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, true).start();
    }

    /** A service that started a host is going away. */
    static synchronized void serviceGone(Context service) {
        OverlayHost h = instance;
        if (h != null && h.ctx == service) h.stop();
    }

    private void start() {
        instance = this;
        Events.add(ctx, viaAccessibility ? "بدأت النوافذ من إمكانية الوصول" : "بدأت النوافذ فوق التطبيقات");
        U.init(ctx);
        wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
        core = Core.get(ctx);
        core.addWatcher(this);
        homePkg = defaultHome();
        carHomeCard = carHomeHasCard();
        homeShown = Prefs.homeShown(ctx);
        try {
            ctx.getContentResolver().registerContentObserver(CamService.DIM_URI, false, dimObserver);
        } catch (Throwable ignored) {
            // the launcher is not installed
        }
        readDim();
        handler.removeCallbacks(tick);
        handler.post(tick);
    }

    /** What the accessibility service saw come to the front (only when it is on). */
    static void onWindow(String pkg, boolean ownActivity, String ownPkg) {
        OverlayHost h = instance;
        if (h == null) return;
        if (pkg.equals(ownPkg)) {
            if (!ownActivity) return;
            h.inApp = true;
        } else {
            h.inApp = false;
        }
        boolean wasCarHome = CamService.CARHOME.equals(h.fgPkg);
        h.fgPkg = pkg;
        h.knowFg = true;
        if (CamService.CARHOME.equals(pkg) && !wasCarHome) {
            h.homePkg = h.defaultHome();
            h.carHomeCard = h.carHomeHasCard();
            Shared.toHome(h.ctx, h.core.live());
        }
        h.refresh();
    }

    /** For the report: what the windows are doing now. */
    String state() {
        long now = SystemClock.uptimeMillis();
        return "via " + (viaAccessibility ? "accessibility" : "overlay permission") + " · type " + windowType
                + " · bubble " + (bubbleShown ? "shown" : "hidden") + " · sign " + (signShown ? "shown" : "hidden")
                + " · prompt " + (prompt != null ? "up " + (now - promptStart) / 1000 + "s" : "none")
                + " · front app " + (knowFg ? fgPkg : "unknown") + " · in our app " + inApp
                + " · launcher home shown " + homeShown + " (" + homePkg + ") · launcher card " + carHomeCard
                + " · dim " + dim + " · no-position note " + (noticeShown ? "shown" : silence == QUIET ? "off" : "hidden") + (previewUntil > now ? " · previewing" : "");
    }

    /** The launcher says its home screen came to the front (or left). */
    private boolean homeShown;
    private boolean knowFg;

    /** From the launcher (through HomeShown): its home screen came to the front, or left it. */
    static void homeChanged(boolean shown) {
        OverlayHost h = instance;
        if (h == null) return;
        h.homeShown = shown;
        if (shown) {
            h.carHomeCard = h.carHomeHasCard();
            Shared.toHome(h.ctx, h.core.live());
        }
        h.refresh();
    }

    void stop() {
        Events.add(ctx, "وقفت النوافذ");
        cleanup();
    }

    private void cleanup() {
        handler.removeCallbacksAndMessages(null);
        if (core != null) core.removeWatcher(this);
        try {
            ctx.getContentResolver().unregisterContentObserver(dimObserver);
        } catch (Throwable ignored) {
            // not registered
        }

        remove(bubble == null ? null : bubble.root);
        remove(sign == null ? null : sign.root);
        remove(prompt == null ? null : prompt.root);
        showNotice(false);
        notice = null;
        bubble = null;
        sign = null;
        prompt = null;
        bubbleShown = false;
        signShown = false;
        if (instance == this) instance = null;
        wm = null;
    }

    // ---------------------------------------------------------------- Core.Watcher

    @Override
    public void onLive(Engine.Live l) {
        refresh();
    }

    @Override
    public void onPrompt(final Site s, final boolean stale) {
        ask(Overlays.Prompt.passed(ctx, s, stale, new Overlays.Answer() {
            @Override
            public void on(boolean yes) {
                core.answer(s.id, stale, yes);
                hidePrompt();
            }
        }));
    }

    /** The bubble was held: "this camera is not on my road". */
    private void askNotMine() {
        Engine.Live l = core.live();
        if (l.alert == null) return;
        ask(Overlays.Prompt.notMine(ctx, l.alert.site, l.road, new Overlays.Answer() {
            @Override
            public void on(boolean yes) {
                if (yes) core.notMine();
                hidePrompt();
            }
        }));
    }

    private void ask(Overlays.Prompt p) {
        hidePrompt();
        if (wm == null) return;
        prompt = p;
        promptLp = params();
        promptLp.x = anchorX();
        promptLp.y = anchorY() + U.u(118);
        applyDim(prompt.root);
        if (add(prompt.root, promptLp)) {
            promptStart = SystemClock.uptimeMillis();
            handler.post(promptTick);
        } else {
            prompt = null;
        }
    }

    // ---------------------------------------------------------------- no position, no alerts

    private static final int QUIET = 0;
    private static final int LOST = 1;
    private static final int BACK = 2;
    /** Kept here, not in a host: the windows may start after it was decided. */
    private static int silence = QUIET;
    private Overlays.Notice notice;
    private WindowManager.LayoutParams noticeLp;
    private boolean noticeShown;

    private final Runnable endNotice = new Runnable() {
        @Override
        public void run() {
            if (silence == BACK) silence = QUIET;
            refresh();
        }
    };

    /** The alerts stopped (no position), or are back. */
    static void silence(boolean lost) {
        silence = lost ? LOST : BACK;
        OverlayHost h = instance;
        if (h == null) return;
        h.handler.removeCallbacks(h.endNotice);
        if (!lost) h.handler.postDelayed(h.endNotice, 5000L);
        h.refresh();
    }

    /** Switched off in the settings. */
    static void quiet() {
        silence = QUIET;
        if (instance != null) instance.refresh();
    }

    /** Our own screens and the launcher's card say it themselves; over every other app this window does. */
    private void showNotice(boolean show) {
        if (!show) {
            if (noticeShown) remove(notice.root);
            noticeShown = false;
            return;
        }
        if (notice == null) {
            notice = new Overlays.Notice(ctx);
            notice.root.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    silence = QUIET;
                    refresh();
                }
            });
            noticeLp = params();
            noticeLp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            applyDim(notice.root);
        }
        notice.set(silence == LOST);
        if (noticeShown) return;
        noticeLp.x = 0;
        noticeLp.y = U.u(16);
        try {
            wm.addView(notice.root, noticeLp);
            noticeShown = true;
        } catch (Throwable t) {
            Prefs.setOverlayError(ctx, t.getClass().getSimpleName() + ": " + t.getMessage());
        }
    }

    // ---------------------------------------------------------------- settings changed

    /** Rebuilds the windows after the shape or size changed in the settings. */
    void rebuild() {
        remove(bubble == null ? null : bubble.root);
        remove(sign == null ? null : sign.root);
        bubble = null;
        sign = null;
        bubbleShown = false;
        signShown = false;
        refresh();
    }

    /** Shows the bubble with an example camera for a few seconds (from the settings). */
    void preview() {
        previewUntil = SystemClock.uptimeMillis() + 6000;
        rebuild();
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                refresh();
            }
        }, 6100);
    }

    private static Engine.Live example() {
        Engine.Live f = new Engine.Live();
        f.hasFix = true;
        f.time = SystemClock.elapsedRealtime();
        f.kmh = 126;
        f.limit = 120;
        f.road = "الدائري الشمالي";
        Site s = new Site();
        s.id = "1043";
        s.type = Site.SPEED;
        s.status = Site.CONFIRMED;
        s.road = 120;
        Engine.Alert a = new Engine.Alert();
        a.site = s;
        a.dist = 450;
        a.total = 1000;
        a.road = 120;
        a.detect = 132;
        a.level = Engine.WARN;
        f.alert = a;
        return f;
    }

    // ---------------------------------------------------------------- deciding what shows

    private void refresh() {
        if (wm == null || core == null) return;
        if (SystemClock.uptimeMillis() < previewUntil) {
            Engine.Live f = example();
            ensureBubble();
            if (bubble != null) {
                bubble.set(f, f.alert, false);
                if (!bubbleShown) bubbleShown = add(bubble.root, bubbleLp);
            }
            if (signShown) {
                remove(sign.root);
                signShown = false;
            }
            return;
        }
        Engine.Live l = core.live();
        boolean fresh = Core.fresh(l, 10_000L);
        boolean ownScreen = inApp || App.inFront();
        // The launcher shows its own camera card; the bubble joins it there as chosen in the settings.
        boolean onCarHome = onCarHome() && carHomeCard;
        int homeMode = Prefs.homeMode(ctx);
        boolean bubbleOnHome = homeMode != Prefs.HOME_CARD;
        boolean hidden = ownScreen || onCarHome;
        // "Speed sign only": no bubble; the sign carries the countdown instead.
        boolean inSign = Prefs.alertStyle(ctx) == Prefs.ALERT_SIGN;
        boolean alert = fresh && l.alert != null;
        boolean showBubble = alert && !inSign && !ownScreen && (!onCarHome || bubbleOnHome);
        boolean onHome = onCarHome() || (knowFg && fgPkg.equals(homePkg));
        boolean showSign = !hidden && !showBubble && fresh
                && ((inSign && alert) || (Prefs.signOn(ctx) && (Prefs.signScope(ctx) == Prefs.SCOPE_ALL || onHome)));

        showNotice(silence != QUIET && !hidden);

        if (showBubble) {
            ensureBubble();
            if (bubble != null) {
                boolean quiet = Prefs.maybeMode(ctx) == Prefs.MAYBE_QUIET;
                bubble.set(l, l.alert, quiet);
                if (!bubbleShown) bubbleShown = add(bubble.root, bubbleLp);
            }
        } else if (bubbleShown) {
            remove(bubble.root);
            bubbleShown = false;
        }

        if (alert) noteAlert(l, inSign, ownScreen, onCarHome && !bubbleOnHome);

        if (showSign) {
            ensureSign();
            if (sign != null) {
                sign.set(l, inSign ? l.alert : null);
                if (!signShown) signShown = add(sign.root, signLp);
            }
        } else if (signShown) {
            remove(sign.root);
            signShown = false;
        }
    }

    /** The launcher's home screen is in front: from the launcher itself, else from the accessibility service. */
    private boolean onCarHome() {
        if (knowFg) return CamService.CARHOME.equals(fgPkg);
        return Prefs.homeShown(ctx);
    }

    private void ensureBubble() {
        int shape = Prefs.shape(ctx);
        float scale = Prefs.scale(ctx);
        if (bubble != null && shape == bubbleShape && scale == bubbleScale) return;
        if (bubbleShown) remove(bubble.root);
        bubbleShown = false;
        bubbleShape = shape;
        bubbleScale = scale;
        bubble = Overlays.Bubble.create(ctx, shape, scale);
        // The tall shape at the large size can be taller than the screen: shrink it to fit,
        // measured with every line showing.
        Engine.Live sample = example();
        bubble.set(sample, sample.alert, false);
        int room = screen().y - U.u(8);
        int h = measure(bubble.root).y;
        if (h > room && room > 0) bubble = Overlays.Bubble.create(ctx, shape, scale * room / (float) h);
        bubbleLp = params();
        bubbleLp.x = anchorX();
        bubbleLp.y = anchorY();
        draggable(bubble.root, bubbleLp, true);
        applyDim(bubble.root);
    }

    private void ensureSign() {
        float scale = Prefs.scale(ctx);
        if (sign != null && scale == signScale) return;
        if (signShown) remove(sign.root);
        signShown = false;
        signScale = scale;
        sign = new Overlays.SignPill(ctx, scale);
        signLp = params();
        signLp.x = anchorX();
        signLp.y = anchorY();
        draggable(sign.root, signLp, false);
        applyDim(sign.root);
    }

    // ---------------------------------------------------------------- windows

    private WindowManager.LayoutParams params() {
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                windowType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.LEFT;
        return p;
    }

    private int anchorX() {
        int x = Prefs.anchorX(ctx);
        return x < 0 ? U.u(26) : x;
    }

    private int anchorY() {
        int y = Prefs.anchorY(ctx);
        return y < 0 ? U.u(26) : y;
    }

    /** Drag to move (the bubble, the sign and the question move together); a tap on the bubble mutes it,
     *  holding it says the camera is not on this road. */
    private void draggable(final View v, final WindowManager.LayoutParams lp, final boolean isBubble) {
        final int slop = ViewConfiguration.get(ctx).getScaledTouchSlop();
        v.setOnTouchListener(new View.OnTouchListener() {
            float downX;
            float downY;
            int startX;
            int startY;
            boolean dragging;
            boolean held;
            final Runnable hold = new Runnable() {
                @Override
                public void run() {
                    held = true;
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                    askNotMine();
                }
            };

            @Override
            public boolean onTouch(View view, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = e.getRawX();
                        downY = e.getRawY();
                        startX = lp.x;
                        startY = lp.y;
                        dragging = false;
                        held = false;
                        if (isBubble) handler.postDelayed(hold, 700);
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        float dx = e.getRawX() - downX;
                        float dy = e.getRawY() - downY;
                        if (!dragging && !held && Math.hypot(dx, dy) > slop) {
                            dragging = true;
                            handler.removeCallbacks(hold);
                        }
                        if (dragging) {
                            Point real = new Point();
                            wm.getDefaultDisplay().getRealSize(real);
                            lp.x = Math.max(0, Math.min(real.x - view.getWidth(), startX + Math.round(dx)));
                            lp.y = Math.max(0, Math.min(real.y - view.getHeight(), startY + Math.round(dy)));
                            try {
                                wm.updateViewLayout(view, lp);
                            } catch (Throwable ignored) {
                                // window gone
                            }
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_CANCEL:
                        handler.removeCallbacks(hold);
                        return true;
                    case MotionEvent.ACTION_UP:
                        handler.removeCallbacks(hold);
                        if (held) return true;
                        if (dragging) {
                            Prefs.setAnchor(ctx, lp.x, lp.y);
                            if (bubbleLp != null && bubbleLp != lp) {
                                bubbleLp.x = lp.x;
                                bubbleLp.y = lp.y;
                            }
                            if (signLp != null && signLp != lp) {
                                signLp.x = lp.x;
                                signLp.y = lp.y;
                            }
                        } else if (isBubble) {
                            core.muteCurrent();
                        }
                        return true;
                    default:
                        return false;
                }
            }
        });
    }

    private String lastNote = "";

    /** Keeps one line about the camera ahead: whether the bubble showed, and if not, why. */
    private void noteAlert(Engine.Live l, boolean inSign, boolean ownScreen, boolean homeOff) {
        String why;
        if (inSign) {
            why = "مختار «لوحة السرعة بس»، فالعدّ يطلع داخل لوحة السرعة";
        } else if (ownScreen) {
            why = "ما طلعت الفقاعة لأن تطبيق الكاميرات كان قدامك";
        } else if (homeOff) {
            why = "ما طلعت الفقاعة لأن الشاشة الرئيسية كانت قدامك ومختار «الكرت بس»، والعدّ في كرت الكاميرات";
        } else if (bubbleShown) {
            why = "طلعت الفقاعة فوق " + appLabel(fgPkg);
        } else {
            String err = Prefs.overlayError(ctx);
            why = "ما قدرت تطلع الفقاعة فوق " + appLabel(fgPkg) + (err != null ? " (" + err + ")" : "");
        }
        String key = l.alert.site.id + "|" + why;
        if (key.equals(lastNote)) return;
        lastNote = key;
        String time = new java.text.SimpleDateFormat("h:mm", Locale.US).format(new java.util.Date());
        Prefs.setLastAlert(ctx, time + " · موقع " + l.alert.site.id + " على " + Overlays.distText(l.alert.dist) + ": " + why);
    }

    private String appLabel(String pkg) {
        if (!knowFg) return onCarHome() ? "الشاشة الرئيسية" : "التطبيق اللي قدامك";
        if (pkg == null || pkg.isEmpty()) return "تطبيق ما عرفته";
        try {
            return String.valueOf(ctx.getPackageManager().getApplicationLabel(ctx.getPackageManager().getApplicationInfo(pkg, 0)));
        } catch (Throwable t) {
            return pkg;
        }
    }

    private boolean add(View v, WindowManager.LayoutParams lp) {
        try {
            // Keep the whole window on screen, wherever it was dragged before (or by another shape).
            Point real = screen();
            Point size = measure(v);
            lp.x = Math.max(0, Math.min(lp.x, real.x - size.x));
            lp.y = Math.max(0, Math.min(lp.y, real.y - size.y));
            wm.addView(v, lp);
            return true;
        } catch (Throwable t) {
            Prefs.setOverlayError(ctx, t.getClass().getSimpleName() + ": " + t.getMessage());
            return false;
        }
    }

    private Point screen() {
        Point real = new Point();
        try {
            wm.getDefaultDisplay().getRealSize(real);
        } catch (Throwable t) {
            real.set(1920, 720);
        }
        return real;
    }

    private static Point measure(View v) {
        int spec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        v.measure(spec, spec);
        return new Point(v.getMeasuredWidth(), v.getMeasuredHeight());
    }

    private void remove(View v) {
        if (v == null || wm == null) return;
        try {
            wm.removeViewImmediate(v);
        } catch (Throwable ignored) {
            // not attached
        }
    }

    private void hidePrompt() {
        handler.removeCallbacks(promptTick);
        if (prompt != null) remove(prompt.root);
        prompt = null;
    }

    // ---------------------------------------------------------------- night dimming from the launcher

    private void readDim() {
        float d = 0f;
        Cursor c = null;
        try {
            c = ctx.getContentResolver().query(CamService.DIM_URI, null, null, null, null);
            if (c != null && c.moveToFirst()) d = (float) c.getDouble(0);
        } catch (Throwable ignored) {
            d = 0f;
        } finally {
            if (c != null) c.close();
        }
        dim = Math.max(0f, Math.min(0.95f, d));
        if (bubble != null) applyDim(bubble.root);
        if (sign != null) applyDim(sign.root);
        if (prompt != null) applyDim(prompt.root);
        if (notice != null) applyDim(notice.root);
    }

    /** Darkens our windows as much as the launcher dims the rest of the screen. */
    private void applyDim(View v) {
        if (v == null) return;
        // Only inside the window's rounded shape: a dark box round it showed over a light app.
        v.setClipToOutline(true);
        v.setForeground(dim > 0.01f ? new ColorDrawable(Color.argb(Math.round(dim * 255f), 0, 0, 0)) : null);
    }

    // ---------------------------------------------------------------- launcher info

    private String defaultHome() {
        try {
            ResolveInfo ri = ctx.getPackageManager().resolveActivity(
                    new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0);
            if (ri != null && ri.activityInfo != null) return ri.activityInfo.packageName;
        } catch (Throwable ignored) {
            // unknown
        }
        return "";
    }

    /** The launcher shows its own camera card from version 2. */
    private boolean carHomeHasCard() {
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(CamService.CARHOME, 0);
            return pi.versionCode >= 2;
        } catch (Throwable t) {
            return false;
        }
    }
}
