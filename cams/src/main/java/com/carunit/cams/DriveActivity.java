package com.carunit.cams;

import com.carunit.shared.LimitSign;
import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** The map follows the car with the road ahead pointing up; the panel shows speed, limit and the next cameras. */
public class DriveActivity extends Activity implements Core.Watcher {
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;

    private final Handler main = new Handler(Looper.getMainLooper());
    private Core core;
    private MapView map;
    private TextView speed;
    private TextView status;
    private TextView road;
    private LimitSign sign;
    private LinearLayout upcoming;

    @Override
    protected void onCreate(Bundle state) {
        Screen.dark(this);
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        core = Core.get(this);
        setContentView(build());
    }

    @Override
    protected void onResume() {
        super.onResume();
        core.addWatcher(this);
        Tracker.start(this);
        map.setSites(core.store.all());
        waitForRoads();
        Engine.Live l = core.live();
        if (l.hasFix) onLive(l);
        main.removeCallbacks(stale);
        main.post(stale);
    }

    @Override
    protected void onPause() {
        core.removeWatcher(this);
        main.removeCallbacks(stale);
        super.onPause();
    }

    private void waitForRoads() {
        if (core.roadsReady()) {
            map.setRoads(core.roads());
            return;
        }
        main.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!isFinishing()) waitForRoads();
            }
        }, 500);
    }

    private View build() {
        LinearLayout root = U.row(this);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setBackgroundColor(U.BG);
        map = new MapView(this);
        map.setDriveMode(true);
        map.setMpp(3.2);
        if (Prefs.hasLast(this)) map.center(Prefs.lastLat(this), Prefs.lastLng(this));
        root.addView(map, new LinearLayout.LayoutParams(0, MATCH, 1f));
        View line = new View(this);
        line.setBackgroundColor(0xFF191919);
        root.addView(line, new LinearLayout.LayoutParams(Math.max(1, U.u(1)), MATCH));

        LinearLayout p = U.col(this);
        p.setPadding(U.u(20), U.u(18), U.u(20), U.u(14));
        LinearLayout head = U.row(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout sc = U.col(this);
        LinearLayout sv = U.row(this);
        sv.setBaselineAligned(true);
        speed = U.text(this, "0", 67, U.TEXT, U.W_BOOK);
        sv.addView(speed, U.wrap());
        sv.addView(U.text(this, "كم/س", 17, U.TEXT3, U.W_REGULAR), U.m(U.wrap(), 7, 0, 0, 0));
        sc.addView(sv, U.wrap());
        status = U.text(this, "", 15, U.GOOD, U.W_MEDIUM);
        sc.addView(status, U.m(U.wrap(), 0, 3, 0, 0));
        road = U.text(this, "", 13.5f, U.TEXT3, U.W_REGULAR);
        road.setSingleLine(true);
        sc.addView(road, U.m(U.wrap(), 0, 2, 0, 0));
        head.addView(sc, new LinearLayout.LayoutParams(0, WRAP, 1f));
        sign = new LimitSign(this, 0.1f);
        head.addView(sign, U.lp(U.u(77), U.u(77)));
        p.addView(head, U.matchWrap());

        p.addView(U.text(this, "القادم على طريقك", 15, U.TEXT3, U.W_REGULAR), U.m(U.wrap(), 0, 14, 0, 0));
        upcoming = U.col(this);
        p.addView(upcoming, U.m(U.matchWrap(), 0, 8, 0, 0));
        p.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));

        LinearLayout btns = U.row(this);
        // The big one: a speed limit point from here, place and direction taken on the press.
        LinearLayout limit = Screen.button(this, Ico.LIMIT, "حد سرعة", true, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Engine.Live l = core.live();
                if (!Core.fresh(l, 15_000L)) {
                    Screen.toast(DriveActivity.this, "ما فيه إشارة GPS الحين");
                    return;
                }
                LimitActivity.open(DriveActivity.this, l);
            }
        });
        ((TextView) limit.getChildAt(limit.getChildCount() - 1)).setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, U.u(22));
        btns.addView(limit, new LinearLayout.LayoutParams(0, U.u(72), 1.5f));
        btns.addView(Screen.button(this, Ico.PIN_PLUS, "كاميرا", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Engine.Live l = core.live();
                if (!Core.fresh(l, 15_000L)) {
                    Screen.toast(DriveActivity.this, "ما فيه إشارة GPS الحين");
                    return;
                }
                SiteDialog.show(DriveActivity.this, null, l.lat, l.lng, l.moving ? Math.round(l.heading) : -1);
            }
        }), U.m(new LinearLayout.LayoutParams(0, U.u(72), 1.1f), 8, 0, 0, 0));
        btns.addView(Screen.button(this, -1, "خروج", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        }), U.m(new LinearLayout.LayoutParams(0, U.u(72), 0.8f), 8, 0, 0, 0));
        p.addView(btns, U.matchWrap());
        root.addView(p, new LinearLayout.LayoutParams(U.u(400), MATCH));
        return root;
    }

    @Override
    public void onLive(Engine.Live l) {
        if (!l.hasFix) return;
        map.setMe(l.lat, l.lng, l.heading, l.moving);
        U.set(speed, String.valueOf(Math.round(l.kmh)));
        sign.set(l.limit);
        if (l.limit <= 0) {
            U.set(status, "حد السرعة غير معروف هنا");
            status.setTextColor(U.TEXT2);
            speed.setTextColor(U.TEXT);
        } else if (l.overDetect) {
            U.set(status, "فوق سرعة الرصد");
            status.setTextColor(U.BAD);
            speed.setTextColor(U.BAD);
        } else if (l.over) {
            U.set(status, "فوق حد الطريق");
            status.setTextColor(U.WARN);
            speed.setTextColor(U.WARN);
        } else {
            U.set(status, "ضمن الحد");
            status.setTextColor(U.GOOD);
            speed.setTextColor(U.TEXT);
        }
        U.set(road, l.road == null || l.road.isEmpty() ? "" : "على " + l.road);
        fillUpcoming(l);
    }

    @Override
    public void onPrompt(Site s, boolean stale) {
        // shown by the overlay service
    }

    /** Which cameras the rows stand for, and the text of each distance. */
    private String rowsFor = "?";
    private final List<TextView> rowDist = new ArrayList<>();

    /** Up to three cameras along the road ahead, nearest first. The rows stay; only the metres change. */
    private void fillUpcoming(Engine.Live l) {
        StringBuilder key = new StringBuilder();
        for (Site s : l.upcoming) key.append(s.id).append('|').append(s.status).append('|');
        if (key.toString().equals(rowsFor)) {
            for (int i = 0; i < rowDist.size() && i < l.upcomingDist.length; i++) U.set(rowDist.get(i), Overlays.distText(l.upcomingDist[i]));
            return;
        }
        rowsFor = key.toString();
        rowDist.clear();
        upcoming.removeAllViews();
        if (l.upcoming.isEmpty()) {
            upcoming.addView(U.text(this, "ما فيه كاميرات على طريقك في الثمانية كيلو الجاية", 14, U.TEXT3, U.W_REGULAR), U.wrap());
            return;
        }
        for (int i = 0; i < l.upcoming.size(); i++) {
            Site s = l.upcoming.get(i);
            boolean first = i == 0;
            LinearLayout r = U.row(this);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setBackground(U.box(first ? 0xFF0E0E0E : 0xFF0C0C0C, first ? U.ACCENT : 0xFF1C1C1C, 17));
            r.setPadding(U.u(14), U.u(first ? 12 : 8), U.u(14), U.u(first ? 12 : 8));
            TextView dist = U.text(this, Overlays.distText(l.upcomingDist[i]), first ? 30 : 20, first ? U.TEXT : 0xFFCFCFCF, U.W_MEDIUM);
            rowDist.add(dist);
            r.addView(dist, U.lp(U.u(first ? 110 : 80), WRAP));
            LinearLayout col = U.col(this);
            col.addView(U.text(this, "موقع " + s.id, first ? 16 : 14.5f, U.TEXT, U.W_MEDIUM), U.wrap());
            String sub;
            int det = s.detectSpeed();
            if (s.type == Site.BELT) sub = "حزام وجوال";
            else if (s.type == Site.SIGNAL) sub = "إشارة · الرصد " + det;
            else if (s.type == Site.FIXED) sub = "ثابتة · الرصد " + (det > 0 ? det : "—");
            else sub = "الرصد " + (det > 0 ? det : "—") + (s.potential() ? " · محتمل" : " · مؤكد");
            col.addView(U.text(this, sub, 13, U.TEXT3, U.W_REGULAR), U.wrap());
            r.addView(col, U.m(new LinearLayout.LayoutParams(0, WRAP, 1f), 10, 0, 8, 0));
            r.addView(new Ico(this, Ico.forType(s.type), s.potential() ? 0xFFBDBDBD : U.typeColor(s.type)), U.lp(U.u(20), U.u(20)));
            upcoming.addView(r, U.m(U.matchWrap(), 0, i == 0 ? 0 : 8, 0, 0));
        }
    }

    /** Every two seconds: without a position the last speed must not stay up as if it were now. */
    private final Runnable stale = new Runnable() {
        @Override
        public void run() {
            main.postDelayed(this, 2000L);
            if (Core.fresh(core.live(), 5000L)) return;
            U.set(speed, "—");
            speed.setTextColor(U.TEXT3);
            U.set(status, "يبحث عن GPS");
            status.setTextColor(U.WARN);
            U.set(road, Gps.satSeen > 0 ? "الأقمار " + Math.max(0, Gps.satUsed) + " من " + Gps.satSeen : "");
        }
    };
}
