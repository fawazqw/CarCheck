package com.carunit.home;

import com.carunit.shared.Events;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.icu.text.SimpleDateFormat;
import android.icu.util.ULocale;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Date;
import java.util.List;

/** The home screen: clock and both dates, what is playing, and the dock on the driver's side. */
public class HomeActivity extends Activity {
    static final String YT = "com.google.android.youtube";
    static final String YTM = "com.google.android.apps.youtube.music";
    static final String MAPS = "com.google.android.apps.maps";

    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;

    private final Handler main = new Handler(Looper.getMainLooper());

    private TextView time;
    private TextView period;
    private TextView weekday;
    private TextView greg;
    private TextView hijri;
    private View digital;
    private ClockView dial;
    private LinearLayout weatherRow;
    private WeatherIcon weatherIcon;
    private TextView weatherTemp;
    private TextView weatherText;
    private LinearLayout musicTexts;
    private View musicGap;
    private TextView title;
    private TextView artist;

    private SimpleDateFormat fTime;
    private SimpleDateFormat fPeriod;
    private SimpleDateFormat fWeekday;
    private SimpleDateFormat fGreg;
    private SimpleDateFormat fHijri;

    private MediaSessionManager msm;
    private ComponentName listenerCn;
    private MediaController controller;
    private boolean noAccess;
    private boolean receiverOn;

    private CamCard camCard;
    private View camDock;
    private View rearDock;
    private boolean camReceiverOn;
    private final Runnable camStale = new Runnable() {
        @Override
        public void run() {
            // The cameras app says something every five seconds, position or not: silence means it is closed.
            if (cardShown) Events.add(HomeActivity.this, "ما وصل من الكاميرات شي 12 ث");
            if (camCard != null) camCard.closed();
            cardShown = false;
        }
    };
    /** Uptime of the last word from the cameras app, and whether the card is up. */
    private long lastCamWord;
    private int wordsThisMinute;
    private int freshThisMinute;
    private boolean cardShown;
    private boolean cardFix;
    private boolean heardSinceStart;
    private long startedAt;
    private final BroadcastReceiver camReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            if (camCard == null) return;
            // A word from an app whose location service could not start is not a sign that it works.
            if (i.getBooleanExtra("running", true)) lastCamWord = android.os.SystemClock.elapsedRealtime();
            boolean fix = i.getBooleanExtra("fix", false);
            wordsThisMinute++;
            if (fix) freshThisMinute++;
            if (!heardSinceStart) {
                heardSinceStart = true;
                Events.add(HomeActivity.this, "أول كلمة من الكاميرات بعد " + (android.os.SystemClock.elapsedRealtime() - startedAt) / 1000 + " ث، فيها موقع: " + (fix ? "نعم" : "لا"));
            }
            main.removeCallbacks(camStale);
            boolean up = camCard.update(i);
            if (up != cardShown || fix != cardFix) {
                Events.add(HomeActivity.this, !up ? "الكرت اختفى حسب الإعداد" : fix ? "الكرت ظهر" : "الكرت: يبحث عن GPS");
            }
            cardShown = up;
            cardFix = fix;
            main.postDelayed(camStale, 12_000);
            Clock.satellites(i.getLongExtra("gpsTime", 0L));
        }
    };

    private String formatZone;
    private boolean timeSet;
    private final Runnable clockRecheck = new Runnable() {
        @Override
        public void run() {
            updateClock();
        }
    };

    private final Runnable weatherDone = new Runnable() {
        @Override
        public void run() {
            updateWeather();
        }
    };
    private final Runnable weatherTick = new Runnable() {
        @Override
        public void run() {
            Weather.refresh(HomeActivity.this, weatherDone);
            updateWeather();
            // No reading to show yet (no internet or no position right after starting): try again sooner.
            boolean none = weatherRow == null || weatherRow.getVisibility() != View.VISIBLE;
            main.postDelayed(this, none ? 60_000L : 5 * 60_000L);
        }
    };

    private final BroadcastReceiver clockReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_TIME_TICK.equals(i.getAction())) {
                minute();
                wordsThisMinute = 0;
                freshThisMinute = 0;
            }
            if (Intent.ACTION_TIME_CHANGED.equals(i.getAction())) {
                timeSet = true;
                Events.add(HomeActivity.this, "تغير وقت الجهاز");
                // The weather reading may now look too old or too new: check it again.
                main.removeCallbacks(weatherTick);
                main.postDelayed(weatherTick, 2000);
            }
            updateClock();
        }
    };

    private long minuteAt;
    private String minuteState = "";

    /** One line every ten minutes, and sooner when something in it changed (the unit says each minute twice). */
    private void minute() {
        long now = android.os.SystemClock.elapsedRealtime();
        String state = (cardShown ? cardFix ? "الكرت ظاهر" : "الكرت يبحث عن GPS" : "الكرت مخفي")
                + " · مربوطة " + (camsConnected ? "نعم" : "لا") + " · النت " + net(this)
                + " · الطقس " + (weatherRow != null && weatherRow.getVisibility() == View.VISIBLE ? "ظاهر" : "مخفي");
        if (state.equals(minuteState) && now - minuteAt < 600_000L) return;
        minuteAt = now;
        minuteState = state;
        Events.add(this, "دقيقة: " + state + " · كلمات الكاميرات " + wordsThisMinute + " (بموقع " + freshThisMinute + ")");
    }

    private final MediaSessionManager.OnActiveSessionsChangedListener sessions =
            new MediaSessionManager.OnActiveSessionsChangedListener() {
                @Override
                public void onActiveSessionsChanged(List<MediaController> list) {
                    pick(list);
                }
            };

    private final MediaController.Callback mediaCallback = new MediaController.Callback() {
        @Override
        public void onPlaybackStateChanged(PlaybackState state) {
            updateMusic();
        }

        @Override
        public void onMetadataChanged(MediaMetadata metadata) {
            updateMusic();
        }

        @Override
        public void onSessionDestroyed() {
            setController(null);
            refreshSessions();
        }
    };

    /** The home screen now running, for the report. */
    static volatile HomeActivity live;
    private boolean started;

    /** For the report: what the home screen is doing now. */
    String state() {
        long now = android.os.SystemClock.elapsedRealtime();
        return "showing " + started + " · listening to the cameras " + camReceiverOn + " · clock receiver " + receiverOn
                + " · last word from the cameras " + (lastCamWord == 0 ? "never" : (now - lastCamWord) / 1000 + "s ago")
                + " · heard since showing " + heardSinceStart + " · card " + (cardShown ? "shown" : "hidden")
                + " · words this minute " + wordsThisMinute + " (fresh " + freshThisMinute + ")"
                + " · woke the cameras " + (camsWoken == 0 ? "never" : (now - camsWoken) / 1000 + "s ago")
                + " · last self-heal " + (lastHeal == 0 ? "never" : (now - lastHeal) / 1000 + "s ago")
                + " · linked " + camsConnected + " · reopen " + (Store.camsKick(this) ? "on" : "off")
                + " (this showing " + kicks + ", in all " + kicksTotal
                + (lastKick == 0 ? "" : ", last " + (now - lastKick) / 1000 + "s ago") + ")"
                + " · weather row " + (weatherRow != null && weatherRow.getVisibility() == View.VISIBLE ? "shown" : "hidden")
                + " · music access " + !noAccess + " · clock set by the system " + timeSet;
    }

    @Override
    protected void onDestroy() {
        if (live == this) live = null;
        super.onDestroy();
    }

    @Override
    protected void onCreate(Bundle state) {
        setTheme(android.R.style.Theme_Material_NoActionBar);
        super.onCreate(state);
        live = this;
        U.init(this);
        String ver = com.carunit.shared.Crash.version(this);
        Events.add(this, "—— بدأت الواجهة " + ver + " · النت " + net(this) + " · فوق التطبيقات " + (DimHost.canDraw(this) ? "نعم" : "لا"));
        Window w = getWindow();
        w.setStatusBarColor(U.BG);
        w.setNavigationBarColor(U.BG);
        w.getDecorView().setBackgroundColor(U.BG);
        setContentView(build());
        msm = (MediaSessionManager) getSystemService(Context.MEDIA_SESSION_SERVICE);
        listenerCn = new ComponentName(this, MediaListener.class);
    }

    @Override
    protected void onStart() {
        super.onStart();
        Events.add(this, "الواجهة: ظهرت");
        started = true;
        wordsThisMinute = 0;
        freshThisMinute = 0;
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_TIME_TICK);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        f.addAction(Intent.ACTION_DATE_CHANGED);
        registerReceiver(clockReceiver, f);
        receiverOn = true;
        updateClock();
        connectMedia();
        main.removeCallbacks(weatherTick);
        main.post(weatherTick);
        listenCams();
        startedAt = android.os.SystemClock.elapsedRealtime();
        heardSinceStart = false;
    }

    @Override
    protected void onResume() {
        super.onResume();
        DimHost.startWithPermission(this);
        boolean cams = installed(CamCard.CAMS);
        resumedAt = android.os.SystemClock.elapsedRealtime();
        // Coming back from the cameras' hidden screen is not a new showing: keep its count.
        if (lastKick == 0 || resumedAt - lastKick > 10_000L) kicks = 0;
        if (cams) {
            bindCams(getApplicationContext());
            tellCams(true);
            wakeCams();
            main.removeCallbacks(homePing);
            // The unit refused the link: the cameras app is closed, so it is opened without waiting.
            main.postDelayed(homePing, camsBound ? 5000 : 1200);
        }
        if (camDock != null) camDock.setVisibility(cams ? View.VISIBLE : View.GONE);
        if (rearDock != null) rearDock.setVisibility(Store.rearButton(this) ? View.VISIBLE : View.GONE);
        if (!cams && camCard != null) camCard.hide();
        applyClockStyle();
        updateClock();
        updateWeather();
        if (!Store.setupShown(this)) {
            Store.setSetupShown(this);
            startActivity(new Intent(this, SetupActivity.class));
        }
    }

    @Override
    protected void onPause() {
        main.removeCallbacks(homePing);
        tellCams(false);
        super.onPause();
    }

    /**
     * Says again every few seconds that the home screen is showing: when the unit starts, the
     * first word can be lost (the cameras app was not running yet), and the cameras app then
     * thought another app was in front.
     */
    private final Runnable homePing = new Runnable() {
        @Override
        public void run() {
            tellCams(true);
            // Nothing from the cameras app for 15 s while showing: listen again and wake it.
            long nowUp = android.os.SystemClock.elapsedRealtime();
            long quiet = nowUp - Math.max(lastCamWord, startedAt);
            if (quiet > 15_000L && nowUp - lastHeal > 60_000L) {
                lastHeal = nowUp;
                Events.add(HomeActivity.this, "ما وصل من الكاميرات شي " + quiet / 1000 + " ث: أعيد الاستماع وأصحّيها");
                listenCams();
                camsWoken = 0;
                unbindCams();
                bindCams(getApplicationContext());
                wakeCams();
                lastCamWord = android.os.SystemClock.elapsedRealtime();
            }
            kickCamsIfClosed();
            main.postDelayed(this, 5000);
        }
    };

    private long lastHeal;
    private long resumedAt;
    private long lastKick;
    private int kicks;

    /**
     * The unit's power manager closes the cameras app when the car is switched off, and then
     * refuses every way the launcher has of starting it (binding, its service, its boot word), so
     * it stayed off until it was opened by hand. Opening one of its screens is allowed (it is what
     * a tap on its icon does): a screen with nothing in it opens and closes at once. Only while
     * the home screen is in front, a few seconds after it came up, once a minute, three times at
     * most each time it comes up; and it can be switched off in the launcher settings.
     */
    private void kickCamsIfClosed() {
        long now = android.os.SystemClock.elapsedRealtime();
        if (!Store.camsKick(this) || camsConnected || !installed(CamCard.CAMS)) return;
        if (now - resumedAt < (camsBound ? 4_500L : 1_000L) || now - lastCamWord < 5_000L) return;
        if (kicks >= 3 || (lastKick != 0 && now - lastKick < 60_000L)) return;
        lastKick = now;
        kicks++;
        try {
            Intent i = new Intent();
            i.setComponent(new ComponentName(CamCard.CAMS, CamCard.CAMS + ".WakeActivity"));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION
                    | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
            startActivity(i);
            overridePendingTransition(0, 0);
            kicksTotal++;
            Events.add(this, "الكاميرات مقفولة: فتحتها بشاشة مخفية (المحاولة " + kicks + ")");
        } catch (android.content.ActivityNotFoundException e) {
            Events.add(this, "الكاميرات مقفولة، وتطبيقها قديم ما فيه الشاشة المخفية");
            kicks = 3;
        } catch (Throwable t) {
            Events.add(this, "ما قدرت أفتح الكاميرات: " + t);
        }
        // Once it runs, the unit lets the launcher bind to it again.
        main.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!camsBound) bindCams(getApplicationContext());
            }
        }, 2500);
    }

    static int kicksTotal;

    private void listenCams() {
        if (camReceiverOn) {
            try {
                unregisterReceiver(camReceiver);
            } catch (Throwable ignored) {
                // not registered
            }
        }
        try {
            registerReceiver(camReceiver, new IntentFilter(CamCard.ACTION), CamCard.PERMISSION, main);
            camReceiverOn = true;
        } catch (Throwable t) {
            camReceiverOn = false;
            Events.add(this, "ما قدرت أستمع للكاميرات: " + t);
        }
    }

    /** The cameras app shows its bubble and sign by what is in front: say when the home screen is. */
    private void tellCams(boolean shown) {
        try {
            Intent i = new Intent("com.carunit.home.SHOWN");
            i.setPackage(CamCard.CAMS);
            i.putExtra("shown", shown);
            i.addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES);
            sendBroadcast(i, CamCard.PERMISSION);
        } catch (Throwable t) {
            // the cameras app is not there
            Events.add(this, "ما قدرت أكلم الكاميرات: " + t);
        }
    }

    static boolean camsBound;
    /** The cameras app's process is running and linked (its Link service answered). */
    static volatile boolean camsConnected;

    private static final android.content.ServiceConnection CAMS_LINK = new android.content.ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName n, android.os.IBinder b) {
            // nothing to call: being bound keeps the cameras app running
            camsConnected = true;
            if (boundWith != null) Events.add(boundWith, "الارتباط بالكاميرات: متصل");
        }

        @Override
        public void onServiceDisconnected(ComponentName n) {
            // Android binds it again when it comes back
            camsConnected = false;
            if (boundWith != null) Events.add(boundWith, "الارتباط بالكاميرات: انقطع (التطبيق انقفل)");
        }

        @Override
        public void onBindingDied(ComponentName n) {
            // Force-stopped ("close all apps"): bind again on the next check.
            camsConnected = false;
            if (boundWith != null) Events.add(boundWith, "الارتباط بالكاميرات: مات، بعيد الربط");
            unbindCams();
        }
    };

    private static Context boundWith;
    private static boolean refused;

    private static void unbindCams() {
        Context c = boundWith;
        camsBound = false;
        camsConnected = false;
        boundWith = null;
        if (c != null) {
            try {
                c.unbindService(CAMS_LINK);
            } catch (Throwable ignored) {
                // not bound
            }
        }
    }

    /**
     * Stays bound to the cameras app while the launcher runs: the unit then leaves it running, and
     * Android starts it again (with its location service) if it is closed.
     */
    static void bindCams(Context app) {
        if (camsBound) return;
        try {
            Intent i = new Intent();
            i.setComponent(new ComponentName(CamCard.CAMS, CamCard.CAMS + ".Link"));
            camsBound = app.bindService(i, CAMS_LINK, Context.BIND_AUTO_CREATE | Context.BIND_IMPORTANT);
            if (camsBound) boundWith = app;
            // Refused while the unit keeps it closed: one line, not one for every try.
            if (camsBound || !refused) Events.add(app, camsBound ? "ارتبطت بتطبيق الكاميرات" : "ما قدرت أرتبط بتطبيق الكاميرات (المسجل مانعه)");
            refused = !camsBound;
        } catch (Throwable ignored) {
            camsBound = false;
        }
    }

    private long camsWoken;

    /**
     * Starts the cameras app's location service: the unit may have force-stopped it when the car
     * was switched off, and nothing else would start it again.
     */
    private void wakeCams() {
        long now = android.os.SystemClock.elapsedRealtime();
        if (now - camsWoken < 60_000L && camsWoken != 0) return;
        camsWoken = now;
        try {
            Intent i = new Intent();
            i.setComponent(new ComponentName(CamCard.CAMS, CamCard.CAMS + ".Tracker"));
            startForegroundService(i);
        } catch (Throwable t) {
            // an older cameras app, or no location permission there yet
            Events.add(this, "ما قدرت أصحّي الكاميرات: " + t);
        }
    }

    @Override
    protected void onStop() {
        Events.add(this, "الواجهة: توقفت (تطبيق ثاني قدام)");
        started = false;
        if (receiverOn) {
            try {
                unregisterReceiver(clockReceiver);
            } catch (Throwable ignored) {
                // already gone
            }
            receiverOn = false;
        }
        disconnectMedia();
        if (camReceiverOn) {
            try {
                unregisterReceiver(camReceiver);
            } catch (Throwable ignored) {
                // already gone
            }
            camReceiverOn = false;
        }
        main.removeCallbacks(camStale);
        main.removeCallbacks(clockRecheck);
        main.removeCallbacks(weatherTick);
        super.onStop();
    }

    @Override
    public void onBackPressed() {
        // This is the home screen: there is nothing behind it.
    }

    // ---------------------------------------------------------------- layout

    private View build() {
        LinearLayout root = U.row(this);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setBackgroundColor(U.BG);
        root.setPadding(U.u(37), U.u(37), U.u(37), U.u(37));

        LinearLayout mainCol = U.col(this);
        // Set the direction before the start padding: a view not yet in the window would put a
        // relative padding on the left and keep it there.
        mainCol.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        mainCol.setPaddingRelative(0, 0, 0, 0);

        LinearLayout top = U.row(this);
        top.setGravity(Gravity.CENTER_VERTICAL);

        // The clock: an analog face, or the big digits. A long press opens the settings.
        FrameLayout clockBox = new FrameLayout(this);
        LinearLayout digits = U.row(this);
        digits.setBaselineAligned(true);
        time = U.text(this, "", 167, U.TEXT, U.W_LIGHT);
        time.setTextDirection(View.TEXT_DIRECTION_LTR);
        time.setSingleLine(true);
        time.setLetterSpacing(-0.02f);
        period = U.text(this, "", 37, U.TEXT3, U.W_BOOK);
        digits.addView(time, U.wrap());
        digits.addView(period, U.m(U.wrap(), 12, 0, 0, 0));
        digital = digits;
        clockBox.addView(digits, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER_VERTICAL));
        dial = new ClockView(this);
        clockBox.addView(dial, new FrameLayout.LayoutParams(U.u(253), U.u(253), Gravity.CENTER_VERTICAL));
        clockBox.setLongClickable(true);
        clockBox.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                startActivity(new Intent(HomeActivity.this, SetupActivity.class));
                return true;
            }
        });
        top.addView(clockBox, U.wrap());

        View divider = new View(this);
        divider.setBackgroundColor(0xFF222222);
        top.addView(divider, U.m(U.lp(Math.max(1, U.u(1)), U.u(173)), 37, 0, 37, 0));

        LinearLayout dates = U.col(this);
        weekday = U.text(this, "", 37, U.TEXT, U.W_MEDIUM);
        greg = U.text(this, "", 25, U.TEXT2, U.W_BOOK);
        hijri = U.text(this, "", 25, U.TEXT2, U.W_BOOK);
        dates.addView(weekday, U.wrap());
        dates.addView(greg, U.m(U.wrap(), 0, 4, 0, 0));
        dates.addView(hijri, U.m(U.wrap(), 0, 4, 0, 0));

        // The weather where the car is, under the dates.
        weatherRow = U.row(this);
        weatherRow.setGravity(Gravity.CENTER_VERTICAL);
        weatherIcon = new WeatherIcon(this);
        weatherRow.addView(weatherIcon, U.lp(U.u(40), U.u(40)));
        weatherTemp = U.text(this, "", 33, U.TEXT, U.W_REGULAR);
        weatherTemp.setTextDirection(View.TEXT_DIRECTION_LTR);
        weatherRow.addView(weatherTemp, U.m(U.wrap(), 11, 0, 0, 0));
        weatherText = U.text(this, "", 23, U.TEXT2, U.W_BOOK);
        weatherRow.addView(weatherText, U.m(U.wrap(), 11, 0, 0, 0));
        weatherRow.setVisibility(View.GONE);
        dates.addView(weatherRow, U.m(U.wrap(), 0, 10, 0, 0));
        top.addView(dates, U.wrap());
        mainCol.addView(top, U.matchWrap());

        mainCol.addView(new View(this), new LinearLayout.LayoutParams(MATCH, 0, 1f));

        FrameLayout horizon = new FrameLayout(this);
        View line = new View(this);
        line.setBackgroundColor(0xFF1A1A1A);
        horizon.addView(line, new FrameLayout.LayoutParams(MATCH, Math.max(1, U.u(1)), Gravity.CENTER_VERTICAL));
        View accent = new View(this);
        accent.setBackground(U.box(U.ACCENT, 0, 2));
        horizon.addView(accent, new FrameLayout.LayoutParams(U.u(93), Math.max(2, U.u(3)), Gravity.CENTER_VERTICAL | Gravity.START));
        mainCol.addView(horizon, new LinearLayout.LayoutParams(MATCH, U.u(4)));

        mainCol.addView(bottomRow(), U.m(U.matchWrap(), 0, 17, 0, 0));
        root.addView(mainCol, new LinearLayout.LayoutParams(0, MATCH, 1f));

        LinearLayout dock = U.col(this);
        dock.setBackground(U.box(0xFF0A0A0A, 0xFF191919, 29));
        dock.setPadding(U.u(11), U.u(16), U.u(11), U.u(16));
        dock.addView(dockItem(IconView.PLAY_CIRCLE, "يوتيوب", false, launcher(YT)), dockLp());
        dock.addView(dockItem(IconView.MUSIC, "ميوزك", false, launcher(YTM)), dockLp());
        dock.addView(dockItem(IconView.PIN, "قوقل ماب", false, launcher(MAPS)), dockLp());
        camDock = dockItem(IconView.CAM, "الكاميرات", false, launcher(CamCard.CAMS));
        camDock.setVisibility(installed(CamCard.CAMS) ? View.VISIBLE : View.GONE);
        dock.addView(camDock, dockLp());
        rearDock = dockItem(IconView.REAR, "الكاميرا الخلفية", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                DimHost.openRear(HomeActivity.this);
            }
        });
        dock.addView(rearDock, dockLp());
        dock.addView(dockItem(IconView.GRID, "التطبيقات", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(HomeActivity.this, AppsActivity.class));
            }
        }), dockLp());
        dock.addView(dockItem(IconView.SUN, "السطوع", true, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                brightness();
            }
        }), dockLp());
        root.addView(dock, U.m(new LinearLayout.LayoutParams(U.u(91), MATCH), 43, 0, 0, 0));
        return root;
    }

    /** The music logo (and the song when one is playing), then the cameras window. */
    private View bottomRow() {
        LinearLayout row = U.row(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(U.u(69));

        FrameLayout logo = new FrameLayout(this);
        logo.setBackground(U.press(0xFF0F0F0F, 0xFF222222, 30));
        logo.setContentDescription("الموسيقى");
        logo.setClickable(true);
        logo.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openMusic();
            }
        });
        logo.setBackground(U.press(0xFF0F0F0F, 0xFF222222, 35));
        logo.addView(new IconView(this, IconView.MUSIC, U.ACCENT), new FrameLayout.LayoutParams(U.u(35), U.u(35), Gravity.CENTER));
        row.addView(logo, U.lp(U.u(69), U.u(69)));

        musicTexts = U.col(this);
        musicTexts.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        musicTexts.setGravity(Gravity.CENTER_VERTICAL);
        title = U.text(this, "", 21, U.TEXT, U.W_MEDIUM);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        // Always on the right, Arabic or English; each still reads in its own direction.
        title.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        title.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        artist = U.text(this, "", 16, U.TEXT3, U.W_REGULAR);
        artist.setSingleLine(true);
        artist.setEllipsize(TextUtils.TruncateAt.END);
        artist.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        artist.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        musicTexts.addView(title, U.matchWrap());
        musicTexts.addView(artist, U.m(U.matchWrap(), 0, 2, 0, 0));
        musicTexts.setClickable(true);
        musicTexts.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openMusic();
            }
        });
        musicTexts.setVisibility(View.GONE);
        row.addView(musicTexts, U.m(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f), 17, 0, 17, 0));
        musicGap = new View(this);
        row.addView(musicGap, new LinearLayout.LayoutParams(0, 1, 1f));

        camCard = new CamCard(this);
        row.addView(camCard.root, U.wrap());
        return row;
    }

    private View dockItem(int icon, String label, boolean highlight, View.OnClickListener l) {
        FrameLayout item = new FrameLayout(this);
        item.setBackground(U.press(highlight ? 0xFF121212 : 0xFF0A0A0A, highlight ? 0xFF222222 : 0, 16));
        item.setContentDescription(label);
        item.setClickable(true);
        item.setOnClickListener(l);
        item.addView(new IconView(this, icon, highlight ? U.ACCENT : U.ICON), new FrameLayout.LayoutParams(U.u(43), U.u(43), Gravity.CENTER));
        return item;
    }

    private LinearLayout.LayoutParams dockLp() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(MATCH, 0, 1f);
        p.topMargin = U.u(4);
        p.bottomMargin = U.u(4);
        return p;
    }

    private void applyClockStyle() {
        if (dial == null) return;
        int style = Store.clockStyle(this);
        boolean analog = style != ClockView.DIGITAL;
        dial.setStyle(analog ? style : ClockView.CLASSIC);
        dial.setSeconds(Store.clockSeconds(this));
        dial.setVisibility(analog ? View.VISIBLE : View.GONE);
        digital.setVisibility(analog ? View.GONE : View.VISIBLE);
    }

    private void updateWeather() {
        if (weatherRow == null) return;
        Weather.Now w = Store.weatherOn(this) ? Weather.current(this) : null;
        if (w == null) {
            weatherRow.setVisibility(View.GONE);
            return;
        }
        weatherIcon.setKind(w.kind);
        weatherTemp.setText(w.temp + "°");
        weatherText.setText(w.text);
        weatherRow.setContentDescription("الطقس " + w.text + " " + w.temp + " درجة");
        weatherRow.setVisibility(View.VISIBLE);
    }

    // ---------------------------------------------------------------- clock

    private void makeFormats(String zone) {
        ULocale g = new ULocale("ar_SA@calendar=gregorian;numbers=latn");
        ULocale h = new ULocale("ar_SA@calendar=islamic-umalqura;numbers=latn");
        android.icu.util.TimeZone tz = android.icu.util.TimeZone.getTimeZone(zone);
        fTime = new SimpleDateFormat("h:mm", g);
        fPeriod = new SimpleDateFormat("a", g);
        fWeekday = new SimpleDateFormat("EEEE", g);
        fGreg = new SimpleDateFormat("d MMMM y", g);
        fHijri = new SimpleDateFormat("d MMMM y", h);
        for (SimpleDateFormat f : new SimpleDateFormat[]{fTime, fPeriod, fWeekday, fGreg, fHijri}) f.setTimeZone(tz);
        formatZone = zone;
    }

    private void updateClock() {
        if (time == null) return;
        main.removeCallbacks(clockRecheck);
        long ms = Clock.now();
        if (Clock.unsure(this, ms, timeSet || Clock.bySatellites())) {
            // Just started and the unit has not set its clock yet: no wrong time on screen.
            if (dial != null) dial.setBlank(true);
            time.setText("--:--");
            time.setTextColor(U.TEXT3);
            period.setText("");
            weekday.setText("يضبط الوقت...");
            greg.setText("");
            hijri.setText("");
            main.postDelayed(clockRecheck, 5000);
            return;
        }
        time.setTextColor(U.TEXT);
        Date now = new Date(ms);
        try {
            String zone = Clock.zone(this);
            if (!zone.equals(formatZone)) makeFormats(zone);
            if (dial != null) {
                dial.setBlank(false);
                dial.setZone(zone);
                dial.invalidate();
            }
            U.set(time, fTime.format(now));
            U.set(period, fPeriod.format(now));
            U.set(weekday, fWeekday.format(now));
            U.set(greg, fGreg.format(now));
            U.set(hijri, fHijri.format(now) + " هـ");
        } catch (Throwable t) {
            time.setText(android.text.format.DateFormat.format("h:mm", now));
        }
        Clock.shown(this, ms);
        // While the unit may still be settling its zone, look again soon rather than in a minute.
        if (android.os.SystemClock.elapsedRealtime() < 4 * 60_000L) main.postDelayed(clockRecheck, 10_000);
    }

    // ---------------------------------------------------------------- music

    private void connectMedia() {
        if (msm == null) return;
        try {
            msm.addOnActiveSessionsChangedListener(sessions, listenerCn, main);
            noAccess = false;
            pick(msm.getActiveSessions(listenerCn));
        } catch (SecurityException e) {
            noAccess = true;
            setController(null);
        } catch (Throwable t) {
            setController(null);
        }
    }

    private void refreshSessions() {
        if (msm == null || noAccess) return;
        try {
            pick(msm.getActiveSessions(listenerCn));
        } catch (Throwable ignored) {
            setController(null);
        }
    }

    private void disconnectMedia() {
        try {
            if (msm != null) msm.removeOnActiveSessionsChangedListener(sessions);
        } catch (Throwable ignored) {
            // not registered
        }
        setController(null);
    }

    private void pick(List<MediaController> list) {
        MediaController best = null;
        if (list != null) {
            for (MediaController mc : list) {
                PlaybackState s = mc.getPlaybackState();
                if (s != null && s.getState() == PlaybackState.STATE_PLAYING) {
                    best = mc;
                    break;
                }
                if (best == null) best = mc;
            }
        }
        setController(best);
    }

    private void setController(MediaController mc) {
        if (controller != null) {
            try {
                controller.unregisterCallback(mediaCallback);
            } catch (Throwable ignored) {
                // gone
            }
        }
        controller = mc;
        if (controller != null) {
            try {
                controller.registerCallback(mediaCallback, main);
            } catch (Throwable ignored) {
                controller = null;
            }
        }
        updateMusic();
    }

    private void updateMusic() {
        if (title == null) return;
        String t = null;
        String a = null;
        if (controller != null) {
            MediaMetadata md = controller.getMetadata();
            PlaybackState st = controller.getPlaybackState();
            int state = st == null ? PlaybackState.STATE_NONE : st.getState();
            boolean active = state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_PAUSED
                    || state == PlaybackState.STATE_BUFFERING;
            if (md != null && active) {
                t = md.getString(MediaMetadata.METADATA_KEY_TITLE);
                a = md.getString(MediaMetadata.METADATA_KEY_ARTIST);
                if (a == null) a = md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST);
            }
        }
        boolean show = t != null && !t.isEmpty();
        if (show) {
            title.setText(t);
            String app = appLabel(controller.getPackageName());
            artist.setText(a != null && !a.isEmpty() ? a + " · " + app : app);
        }
        musicTexts.setVisibility(show ? View.VISIBLE : View.GONE);
        musicGap.setVisibility(show ? View.GONE : View.VISIBLE);
    }

    /** The app that is playing, else YouTube Music. */
    private void openMusic() {
        if (controller != null) {
            try {
                android.app.PendingIntent pi = controller.getSessionActivity();
                if (pi != null) {
                    pi.send();
                    return;
                }
            } catch (Throwable ignored) {
                // open the app instead
            }
            open(controller.getPackageName());
        } else {
            open(YTM);
        }
    }

    private boolean installed(String pkg) {
        try {
            getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private String appLabel(String pkg) {
        try {
            PackageManager pm = getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            return String.valueOf(pm.getApplicationLabel(ai));
        } catch (Throwable t) {
            return pkg;
        }
    }

    // ---------------------------------------------------------------- actions

    private View.OnClickListener launcher(final String pkg) {
        return new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                open(pkg);
            }
        };
    }

    void open(String pkg) {
        Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
        if (i != null) {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                startActivity(i);
                return;
            } catch (Throwable ignored) {
                // try the store
            }
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + pkg)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Throwable t) {
            toast("التطبيق مو مثبّت");
        }
    }

    private void brightness() {
        DimHost s = DimHost.instance;
        if (s != null) {
            s.togglePanel();
        } else {
            toast("فعّل «خدمة السطوع» من إعدادات الواجهة");
            startActivity(new Intent(this, SetupActivity.class));
        }
    }

    private void settings(String action) {
        try {
            startActivity(new Intent(action));
        } catch (Throwable t) {
            toast("ما قدرت أفتح الإعداد");
        }
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    static String net(Context c) {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            android.net.Network n = cm == null ? null : cm.getActiveNetwork();
            if (n == null) return "ما فيه";
            android.net.NetworkCapabilities nc = cm.getNetworkCapabilities(n);
            if (nc == null) return "؟";
            return nc.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED) ? "شغال" : "متصل بدون نت";
        } catch (Throwable t) {
            return "؟";
        }
    }
}
