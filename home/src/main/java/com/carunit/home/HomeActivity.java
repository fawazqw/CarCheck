package com.carunit.home;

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
import android.provider.Settings;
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
    private TextView title;
    private TextView artist;
    private IconView playPause;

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
    private boolean camReceiverOn;
    private final Runnable camStale = new Runnable() {
        @Override
        public void run() {
            if (camCard != null) camCard.hide();
        }
    };
    private final BroadcastReceiver camReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            if (camCard == null) return;
            main.removeCallbacks(camStale);
            if (camCard.update(i)) main.postDelayed(camStale, 6000);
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

    private final BroadcastReceiver clockReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_TIME_CHANGED.equals(i.getAction())) timeSet = true;
            updateClock();
        }
    };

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

    @Override
    protected void onCreate(Bundle state) {
        setTheme(android.R.style.Theme_Material_NoActionBar);
        super.onCreate(state);
        U.init(this);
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
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_TIME_TICK);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        f.addAction(Intent.ACTION_DATE_CHANGED);
        registerReceiver(clockReceiver, f);
        receiverOn = true;
        updateClock();
        connectMedia();
        try {
            registerReceiver(camReceiver, new IntentFilter(CamCard.ACTION), CamCard.PERMISSION, main);
            camReceiverOn = true;
        } catch (Throwable ignored) {
            camReceiverOn = false;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        boolean cams = installed(CamCard.CAMS);
        if (camDock != null) camDock.setVisibility(cams ? View.VISIBLE : View.GONE);
        if (!cams && camCard != null) camCard.hide();
        if (!Store.setupShown(this)) {
            Store.setSetupShown(this);
            startActivity(new Intent(this, SetupActivity.class));
        }
    }

    @Override
    protected void onStop() {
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
        root.setPadding(U.u(37), U.u(22), U.u(37), U.u(28));

        LinearLayout mainCol = U.col(this);
        mainCol.setPaddingRelative(U.u(27), 0, 0, 0);

        LinearLayout top = U.row(this);
        top.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout clock = U.row(this);
        clock.setBaselineAligned(true);
        time = U.text(this, "", 167, U.TEXT, U.W_LIGHT);
        time.setTextDirection(View.TEXT_DIRECTION_LTR);
        time.setSingleLine(true);
        time.setLetterSpacing(-0.02f);
        period = U.text(this, "", 37, U.TEXT3, U.W_BOOK);
        clock.addView(time, U.wrap());
        clock.addView(period, U.m(U.wrap(), 12, 0, 0, 0));
        clock.setLongClickable(true);
        clock.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                startActivity(new Intent(HomeActivity.this, SetupActivity.class));
                return true;
            }
        });
        top.addView(clock, U.wrap());

        View divider = new View(this);
        divider.setBackgroundColor(0xFF222222);
        top.addView(divider, U.m(U.lp(Math.max(1, U.u(1)), U.u(127)), 37, 0, 37, 0));

        LinearLayout dates = U.col(this);
        weekday = U.text(this, "", 33, U.TEXT, U.W_MEDIUM);
        greg = U.text(this, "", 23, U.TEXT2, U.W_BOOK);
        hijri = U.text(this, "", 23, U.TEXT2, U.W_BOOK);
        dates.addView(weekday, U.wrap());
        dates.addView(greg, U.m(U.wrap(), 0, 10, 0, 0));
        dates.addView(hijri, U.m(U.wrap(), 0, 8, 0, 0));
        top.addView(dates, U.wrap());
        mainCol.addView(top, U.m(U.matchWrap(), 0, 6, 0, 0));

        mainCol.addView(new View(this), new LinearLayout.LayoutParams(MATCH, 0, 1f));
        camCard = new CamCard(this);
        mainCol.addView(camCard.root, U.wrap());
        mainCol.addView(new View(this), new LinearLayout.LayoutParams(MATCH, 0, 1f));

        FrameLayout horizon = new FrameLayout(this);
        View line = new View(this);
        line.setBackgroundColor(0xFF1A1A1A);
        horizon.addView(line, new FrameLayout.LayoutParams(MATCH, Math.max(1, U.u(1)), Gravity.CENTER_VERTICAL));
        View accent = new View(this);
        accent.setBackground(U.box(U.ACCENT, 0, 2));
        horizon.addView(accent, new FrameLayout.LayoutParams(U.u(93), Math.max(2, U.u(3)), Gravity.CENTER_VERTICAL | Gravity.START));
        mainCol.addView(horizon, new LinearLayout.LayoutParams(MATCH, U.u(4)));

        mainCol.addView(musicRow(), U.m(U.matchWrap(), 0, 16, 0, 0));
        root.addView(mainCol, new LinearLayout.LayoutParams(0, MATCH, 1f));

        LinearLayout dock = U.col(this);
        dock.setBackground(U.box(0xFF0A0A0A, 0xFF191919, 27));
        dock.setPadding(U.u(10), U.u(12), U.u(10), U.u(12));
        dock.addView(dockItem(IconView.PLAY_CIRCLE, "يوتيوب", false, launcher(YT)), dockLp());
        dock.addView(dockItem(IconView.MUSIC, "ميوزك", false, launcher(YTM)), dockLp());
        dock.addView(dockItem(IconView.PIN, "قوقل ماب", false, launcher(MAPS)), dockLp());
        camDock = dockItem(IconView.CAM, "الكاميرات", false, launcher(CamCard.CAMS));
        camDock.setVisibility(installed(CamCard.CAMS) ? View.VISIBLE : View.GONE);
        dock.addView(camDock, dockLp());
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
        root.addView(dock, U.m(new LinearLayout.LayoutParams(U.u(100), MATCH), 43, 0, 0, 0));
        return root;
    }

    private View musicRow() {
        LinearLayout music = U.row(this);
        music.setGravity(Gravity.CENTER_VERTICAL);
        music.addView(new IconView(this, IconView.MUSIC, U.ACCENT), U.lp(U.u(28), U.u(28)));

        LinearLayout texts = U.row(this);
        texts.setGravity(Gravity.CENTER_VERTICAL);
        texts.setBaselineAligned(true);
        title = U.text(this, "", 21, U.TEXT, U.W_MEDIUM);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setMaxWidth(U.u(560));
        artist = U.text(this, "", 17, U.TEXT3, U.W_REGULAR);
        artist.setSingleLine(true);
        artist.setEllipsize(TextUtils.TruncateAt.END);
        artist.setMaxWidth(U.u(300));
        texts.addView(title, U.wrap());
        texts.addView(artist, U.m(U.wrap(), 12, 0, 0, 0));
        texts.setClickable(true);
        texts.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (controller != null) open(controller.getPackageName());
                else if (noAccess) settings(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
                else open(YTM);
            }
        });
        music.addView(texts, U.m(new LinearLayout.LayoutParams(0, U.u(59), 1f), 17, 0, 17, 0));

        LinearLayout controls = U.row(this);
        controls.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        controls.addView(roundButton(new IconView(this, IconView.PREV, U.ICON), false, "السابق", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (controller != null) controller.getTransportControls().skipToPrevious();
            }
        }), U.lp(U.u(59), U.u(59)));
        playPause = new IconView(this, IconView.PLAY, U.ACCENT);
        controls.addView(roundButton(playPause, true, "تشغيل أو إيقاف", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                togglePlay();
            }
        }), U.m(U.lp(U.u(59), U.u(59)), 9, 0, 9, 0));
        controls.addView(roundButton(new IconView(this, IconView.NEXT, U.ICON), false, "التالي", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (controller != null) controller.getTransportControls().skipToNext();
            }
        }), U.lp(U.u(59), U.u(59)));
        music.addView(controls, U.wrap());
        return music;
    }

    private View roundButton(IconView icon, boolean main, String label, View.OnClickListener l) {
        FrameLayout b = new FrameLayout(this);
        b.setBackground(U.press(main ? 0xFF181818 : 0xFF0F0F0F, main ? 0xFF2A2A2A : 0, 30));
        b.setContentDescription(label);
        b.setClickable(true);
        b.setOnClickListener(l);
        b.addView(icon, new FrameLayout.LayoutParams(U.u(23), U.u(23), Gravity.CENTER));
        return b;
    }

    private View dockItem(int icon, String label, boolean highlight, View.OnClickListener l) {
        LinearLayout item = U.col(this);
        item.setGravity(Gravity.CENTER);
        item.setBackground(U.press(highlight ? 0xFF121212 : 0xFF0A0A0A, highlight ? 0xFF222222 : 0, 16));
        item.setContentDescription(label);
        item.setClickable(true);
        item.setOnClickListener(l);
        item.addView(new IconView(this, icon, highlight ? U.ACCENT : U.ICON), U.lp(U.u(29), U.u(29)));
        TextView t = U.text(this, label, 13, 0xFFB8B8B8, U.W_REGULAR);
        t.setSingleLine(true);
        t.setGravity(Gravity.CENTER);
        item.addView(t, U.m(U.wrap(), 0, 6, 0, 0));
        return item;
    }

    private LinearLayout.LayoutParams dockLp() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(MATCH, 0, 1f);
        p.topMargin = U.u(3);
        p.bottomMargin = U.u(3);
        return p;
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
        long ms = System.currentTimeMillis();
        if (Clock.unsure(this, ms, timeSet)) {
            // Just started and the unit has not set its clock yet: no wrong time on screen.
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
            time.setText(fTime.format(now));
            period.setText(fPeriod.format(now));
            weekday.setText(fWeekday.format(now));
            greg.setText(fGreg.format(now));
            hijri.setText(fHijri.format(now) + " هـ");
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
        if (controller == null) {
            title.setText(noAccess ? "فعّل «الوصول للإشعارات» عشان تظهر الأغنية" : "ما فيه شي شغّال");
            artist.setText(noAccess ? "" : "اضغط لفتح يوتيوب ميوزك");
            playPause.setKind(IconView.PLAY);
            return;
        }
        MediaMetadata md = controller.getMetadata();
        String t = md == null ? null : md.getString(MediaMetadata.METADATA_KEY_TITLE);
        String a = md == null ? null : md.getString(MediaMetadata.METADATA_KEY_ARTIST);
        if (a == null && md != null) a = md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST);
        title.setText(t != null ? t : appLabel(controller.getPackageName()));
        artist.setText(a != null ? a : "");
        PlaybackState s = controller.getPlaybackState();
        boolean playing = s != null && s.getState() == PlaybackState.STATE_PLAYING;
        playPause.setKind(playing ? IconView.PAUSE : IconView.PLAY);
    }

    private void togglePlay() {
        if (controller == null) {
            open(YTM);
            return;
        }
        PlaybackState s = controller.getPlaybackState();
        boolean playing = s != null && s.getState() == PlaybackState.STATE_PLAYING;
        if (playing) controller.getTransportControls().pause();
        else controller.getTransportControls().play();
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
        DimService s = DimService.instance;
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
}
