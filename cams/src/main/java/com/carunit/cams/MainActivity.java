package com.carunit.cams;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** The map with the sites, and the list with filters, search, import and adding by hand. */
public class MainActivity extends Activity implements Core.Watcher, SiteStore.Listener, MapView.Listener {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private final Handler main = new Handler(Looper.getMainLooper());
    private Core core;
    private MapView map;
    private TextView counts;
    private EditText search;
    private TextView confirmedBtn;
    private final TextView[] chips = new TextView[5];
    private static final int[] CHIP_TYPE = {-1, Site.SPEED, Site.BELT, Site.SIGNAL, Site.LIMIT};
    private int filter = -1;
    private boolean confirmedOnly;
    private final List<Site> shown = new ArrayList<>();
    private Adapter adapter;
    private LinearLayout callout;
    private boolean centered;
    private long listAt;

    @Override
    protected void onCreate(Bundle state) {
        Screen.dark(this);
        super.onCreate(state);
        core = Core.get(this);
        setContentView(build());
        if (state == null) openShared(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        openShared(intent);
    }

    /** A sites file opened with this app from a file manager, an email or a chat. */
    private void openShared(Intent i) {
        if (i == null) return;
        Uri uri = null;
        if (Intent.ACTION_VIEW.equals(i.getAction())) {
            uri = i.getData();
        } else if (Intent.ACTION_SEND.equals(i.getAction())) {
            Object o = i.getParcelableExtra(Intent.EXTRA_STREAM);
            if (o instanceof Uri) uri = (Uri) o;
        }
        if (uri == null) return;
        setIntent(new Intent(this, MainActivity.class));
        Import.fromUri(this, uri);
    }

    @Override
    protected void onResume() {
        super.onResume();
        core.addWatcher(this);
        core.store.addListener(this);
        Tracker.start(this);
        waitForRoads();
        refreshSites();
        Engine.Live l = core.live();
        if (l.hasFix) onLive(l);
        String crash = com.carunit.shared.Crash.take(this);
        if (crash != null) {
            Screen.message(this, "صار خطأ في التطبيق", "صوّر هذي الرسالة وأرسلها عشان ينصلح:\n\n" + crash);
        } else if (!Prefs.setupShown(this)) {
            Prefs.setSetupShown(this);
            startActivity(new Intent(this, SetupActivity.class));
        }
    }

    @Override
    protected void onPause() {
        core.removeWatcher(this);
        core.store.removeListener(this);
        super.onPause();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (!Import.onResult(this, req, res, data)) super.onActivityResult(req, res, data);
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] results) {
        Import.onPermission(this, req);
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

    // ---------------------------------------------------------------- layout

    private View build() {
        LinearLayout root = U.row(this);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setBackgroundColor(U.BG);

        FrameLayout mapFrame = new FrameLayout(this);
        map = new MapView(this);
        map.setListener(this);
        if (Prefs.hasLast(this)) map.center(Prefs.lastLat(this), Prefs.lastLng(this));
        mapFrame.addView(map, new FrameLayout.LayoutParams(MATCH, MATCH));

        callout = U.col(this);
        callout.setVisibility(View.GONE);
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(U.u(330), WRAP, Gravity.TOP | Gravity.START);
        cp.setMargins(U.u(16), U.u(16), U.u(16), U.u(16));
        mapFrame.addView(callout, cp);

        LinearLayout drive = Screen.button(this, Ico.NAV, "وضع القيادة", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, DriveActivity.class));
            }
        });
        FrameLayout.LayoutParams dp = new FrameLayout.LayoutParams(WRAP, U.u(46), Gravity.TOP | Gravity.END);
        dp.setMargins(U.u(16), U.u(16), U.u(16), U.u(16));
        mapFrame.addView(drive, dp);

        LinearLayout tools = U.col(this);
        tools.setGravity(Gravity.END);
        FrameLayout me = Screen.iconButton(this, Ico.CROSSHAIR, "موقعي", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                map.setFollow(true);
                map.setMpp(5);
                centered = true;
                if (!map.hasMe()) Screen.toast(MainActivity.this, "أنتظر إشارة GPS...");
            }
        });
        me.setBackground(U.press(0xFF0B0B0B, 0xFF2A2A2A, 24));
        tools.addView(me, U.lp(U.u(48), U.u(48)));
        LinearLayout here = Screen.button(this, Ico.PIN_PLUS, "احفظ هنا", true, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                saveHere();
            }
        });
        tools.addView(here, U.m(new LinearLayout.LayoutParams(WRAP, U.u(56)), 0, 12, 0, 0));
        FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM | Gravity.END);
        tp.setMargins(U.u(16), U.u(16), U.u(16), U.u(16));
        mapFrame.addView(tools, tp);

        root.addView(mapFrame, new LinearLayout.LayoutParams(0, MATCH, 1f));
        View line = new View(this);
        line.setBackgroundColor(0xFF191919);
        root.addView(line, new LinearLayout.LayoutParams(Math.max(1, U.u(1)), MATCH));
        root.addView(panel(), new LinearLayout.LayoutParams(U.u(427), MATCH));
        return root;
    }

    private View panel() {
        LinearLayout p = U.col(this);
        p.setPadding(U.u(19), U.u(18), U.u(19), U.u(12));

        LinearLayout head = U.row(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(U.text(this, "الكاميرات", 27, U.TEXT, U.W_BOLD), U.wrap());
        counts = U.text(this, "", 15, U.TEXT3, U.W_REGULAR);
        head.addView(counts, U.m(new LinearLayout.LayoutParams(0, WRAP, 1f), 12, 0, 8, 0));
        head.addView(Screen.iconButton(this, Ico.SLIDERS, "الإعدادات", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, SettingsActivity.class));
            }
        }), U.lp(U.u(43), U.u(43)));
        p.addView(head, U.matchWrap());

        LinearLayout actions = U.row(this);
        actions.addView(Screen.button(this, Ico.SHEET, "استيراد من إكسل", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Import.pick(MainActivity.this);
            }
        }), new LinearLayout.LayoutParams(0, U.u(51), 1f));
        actions.addView(Screen.button(this, Ico.PLUS, "إضافة يدوي", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                double lat = map.hasMe() ? map.meLat() : Prefs.lastLat(MainActivity.this);
                double lng = map.hasMe() ? map.meLng() : Prefs.lastLng(MainActivity.this);
                Engine.Live l = core.live();
                boolean fresh = Core.fresh(l, 15_000L) && map.hasMe();
                SiteDialog.show(MainActivity.this, null, lat, lng, fresh ? Math.round(l.heading) : -1);
            }
        }), U.m(new LinearLayout.LayoutParams(0, U.u(51), 1f), 9, 0, 0, 0));
        p.addView(actions, U.m(U.matchWrap(), 0, 12, 0, 0));

        LinearLayout chipRow = U.row(this);
        String[] names = {"الكل", "سرعة", "حزام", "إشارة", "حد سرعة"};
        int[] icons = {-1, Ico.CAM, Ico.BELT, Ico.SIGNAL, Ico.LIMIT};
        int[] colors = {0, U.ACCENT, U.BELT, U.SIGNAL, U.SIGN_RED};
        for (int i = 0; i < 5; i++) {
            final int type = CHIP_TYPE[i];
            LinearLayout chip = U.row(this);
            chip.setGravity(Gravity.CENTER);
            chip.setClickable(true);
            chip.setContentDescription(names[i]);
            if (icons[i] >= 0) chip.addView(new Ico(this, icons[i], colors[i]), U.lp(U.u(15), U.u(15)));
            TextView t = U.text(this, names[i], 13.5f, U.TEXT2, U.W_REGULAR);
            t.setSingleLine(true);
            chip.addView(t, U.m(U.wrap(), icons[i] >= 0 ? 4 : 0, 0, 0, 0));
            chips[i] = t;
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    filter = type;
                    paintChips();
                    refreshSites();
                }
            });
            chip.setTag(i);
            chipRow.addView(chip, U.m(new LinearLayout.LayoutParams(0, U.u(37), 1f), i > 0 ? 5 : 0, 0, 0, 0));
        }
        p.addView(chipRow, U.m(U.matchWrap(), 0, 12, 0, 0));

        LinearLayout sr = U.row(this);
        search = new EditText(this);
        search.setHint("ابحث برقم الموقع");
        search.setHintTextColor(0xFF7A7A7A);
        search.setTextColor(U.TEXT);
        search.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, U.u(15));
        search.setSingleLine(true);
        search.setBackground(U.box(0xFF0C0C0C, 0xFF232323, 15));
        search.setPadding(U.u(13), 0, U.u(13), 0);
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(Editable e) {
                refreshSites();
            }
        });
        sr.addView(search, new LinearLayout.LayoutParams(0, U.u(43), 1f));
        confirmedBtn = U.text(this, "المؤكدة بس", 14, U.TEXT2, U.W_REGULAR);
        confirmedBtn.setGravity(Gravity.CENTER);
        confirmedBtn.setClickable(true);
        confirmedBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                confirmedOnly = !confirmedOnly;
                paintChips();
                refreshSites();
            }
        });
        sr.addView(confirmedBtn, U.m(new LinearLayout.LayoutParams(U.u(113), U.u(43)), 8, 0, 0, 0));
        p.addView(sr, U.m(U.matchWrap(), 0, 12, 0, 0));
        paintChips();

        ListView list = new ListView(this);
        list.setDivider(null);
        list.setDividerHeight(U.u(7));
        list.setSelector(android.R.color.transparent);
        adapter = new Adapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int pos, long id) {
                Site s = shown.get(pos);
                select(s, true);
            }
        });
        p.addView(list, U.m(new LinearLayout.LayoutParams(MATCH, 0, 1f), 0, 12, 0, 0));
        return p;
    }

    private void paintChips() {
        for (int i = 0; i < 5; i++) {
            if (chips[i] == null) continue;
            boolean on = filter == CHIP_TYPE[i];
            View chip = (View) chips[i].getParent();
            if (chip != null) chip.setBackground(U.box(on ? 0xFF161616 : 0xFF0C0C0C, on ? U.ACCENT : 0xFF232323, 18.5f));
            chips[i].setTextColor(on ? U.TEXT : U.TEXT2);
        }
        if (confirmedBtn == null) return;
        confirmedBtn.setBackground(U.box(confirmedOnly ? 0xFF161616 : 0xFF0C0C0C, confirmedOnly ? U.ACCENT : 0xFF232323, 15));
        confirmedBtn.setTextColor(confirmedOnly ? U.TEXT : U.TEXT2);
    }

    // ---------------------------------------------------------------- data

    private void refreshSites() {
        SiteStore st = core.store;
        List<Site> all = st.all();
        map.setSites(all);
        int limits = st.limitCount();
        counts.setText(String.format(Locale.US, "%d كاميرا · %d مؤكد", st.count() - limits, st.confirmedSpeedCount())
                + (limits > 0 ? String.format(Locale.US, " · %d حد سرعة", limits) : ""));
        String q = Text.norm(search.getText().toString());
        shown.clear();
        for (Site s : all) {
            if (filter == Site.SPEED ? s.type != Site.SPEED && s.type != Site.FIXED : filter >= 0 && s.type != filter) continue;
            if (confirmedOnly && !s.confirmed()) continue;
            if (!q.isEmpty() && !Text.norm(s.id).contains(q) && !Text.norm(s.note).contains(q)) continue;
            shown.add(s);
        }
        final boolean me = map.hasMe();
        final double lat = me ? map.meLat() : 0;
        final double lng = me ? map.meLng() : 0;
        Collections.sort(shown, new Comparator<Site>() {
            @Override
            public int compare(Site a, Site b) {
                if (me) return Double.compare(Geo.dist(lat, lng, a.lat, a.lng), Geo.dist(lat, lng, b.lat, b.lng));
                return natural(a.id, b.id);
            }
        });
        adapter.notifyDataSetChanged();
        Site sel = map.selected();
        if (sel != null) {
            Site fresh = st.find(sel.id);
            if (fresh == null) select(null, false);
            else select(fresh, false);
        }
    }

    private static int natural(String a, String b) {
        int x = Text.parseInt(a);
        int y = Text.parseInt(b);
        if (x != y && x > 0 && y > 0) return Integer.compare(x, y);
        return a.compareTo(b);
    }

    @Override
    public void onSitesChanged() {
        refreshSites();
    }

    @Override
    public void onLive(Engine.Live l) {
        if (!l.hasFix) return;
        map.setMe(l.lat, l.lng, l.heading, l.moving);
        if (!centered) {
            centered = true;
            map.setFollow(true);
        }
        Site sel = map.selected();
        if (sel != null && awayText != null) U.set(awayText, away(sel));
        // The list is by distance: again only after the car has moved on.
        if (l.time - listAt > 10_000L && Geo.dist(listLat, listLng, l.lat, l.lng) > 150) {
            listAt = l.time;
            listLat = l.lat;
            listLng = l.lng;
            refreshSites();
        }
    }

    @Override
    public void onPrompt(Site s, boolean stale) {
        // the overlay service asks; here the list just refreshes when the answer lands
    }

    // ---------------------------------------------------------------- map events

    @Override
    public void onSiteTap(Site s) {
        select(s, false);
    }

    @Override
    public void onLongPress(double lat, double lng) {
        SiteDialog.show(this, null, lat, lng, -1);
    }

    @Override
    public void onUserMoved() {
        centered = true;
    }

    private void saveHere() {
        Engine.Live l = core.live();
        if (!Core.fresh(l, 15_000L)) {
            Screen.toast(this, "ما فيه إشارة GPS الحين");
            return;
        }
        SiteDialog.show(this, null, l.lat, l.lng, l.moving ? Math.round(l.heading) : -1);
    }

    private void select(Site s, boolean center) {
        map.setSelected(s);
        if (s == null) {
            callout.setVisibility(View.GONE);
            return;
        }
        if (center) {
            map.setFollow(false);
            map.center(s.lat, s.lng);
        }
        fillCallout(s);
        callout.setVisibility(View.VISIBLE);
        adapter.notifyDataSetChanged();
    }

    private TextView awayText;
    private double listLat;
    private double listLng;

    private String away(Site s) {
        return map.hasMe() ? Overlays.distText((int) Math.round(Geo.dist(map.meLat(), map.meLng(), s.lat, s.lng))) : "—";
    }

    private void fillCallout(final Site s) {
        callout.removeAllViews();
        callout.setBackground(U.box(0xF20B0B0B, 0xFF2A2A2A, 20));
        callout.setPadding(U.u(16), U.u(14), U.u(16), U.u(14));

        LinearLayout top = U.row(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(U.text(this, "موقع " + s.id, 20, U.TEXT, U.W_BOLD), new LinearLayout.LayoutParams(0, WRAP, 1f));
        top.addView(tag(s), U.wrap());
        callout.addView(top, U.matchWrap());

        String info = s.type == Site.SPEED ? "سرعة متنقلة" : s.typeName();
        if (s.type == Site.SPEED) info += s.status == Site.CONFIRMED ? " · مؤكد " + Screen.ago(s.confirmedAt) : " · ما تأكد بعد";
        else if (s.fixed() && s.type != Site.FIXED) info += " · ثابتة";
        int wb = s.watchBearing();
        info += wb >= 0 ? " · يرصد اللي رايحين " + Text.compass(wb) : " · يرصد الاتجاهين";
        if (s.muted) info += " · مكتوم";
        if (!s.away.isEmpty()) info += " · مستثناة من طريق";
        if (!TextUtils.isEmpty(s.note)) info += " · " + s.note;
        TextView it = U.text(this, info, 13.5f, U.TEXT2, U.W_REGULAR);
        callout.addView(it, U.m(U.matchWrap(), 0, 6, 0, 0));

        LinearLayout stats = U.row(this);
        int det = s.detectSpeed();
        stats.addView(stat(s.type == Site.LIMIT ? "حد السرعة" : "سرعة الطريق", s.road > 0 ? String.valueOf(s.road) : "—"), new LinearLayout.LayoutParams(0, WRAP, 1f));
        if (s.type != Site.LIMIT) {
            stats.addView(stat("سرعة الرصد", s.type == Site.BELT ? "—" : det > 0 ? String.valueOf(det) : "—"), new LinearLayout.LayoutParams(0, WRAP, 1f));
        }
        LinearLayout as = stat("يبعد", away(s));
        awayText = (TextView) as.getChildAt(1);
        stats.addView(as, new LinearLayout.LayoutParams(0, WRAP, 1f));
        callout.addView(stats, U.m(U.matchWrap(), 0, 10, 0, 0));

        if (s.type == Site.SPEED) {
            LinearLayout r1 = U.row(this);
            r1.addView(Screen.button(this, -1, "فيه كاميرا", true, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    core.store.setConfirmed(s.id, true, System.currentTimeMillis());
                }
            }), new LinearLayout.LayoutParams(0, U.u(40), 1f));
            r1.addView(Screen.button(this, -1, "ما فيه", false, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    core.store.setConfirmed(s.id, false, System.currentTimeMillis());
                }
            }), U.m(new LinearLayout.LayoutParams(0, U.u(40), 1f), 7, 0, 0, 0));
            callout.addView(r1, U.m(U.matchWrap(), 0, 12, 0, 0));
        }
        if (!s.away.isEmpty()) {
            callout.addView(Screen.button(this, -1, "رجّع تنبيهها على كل الطرق", false, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    core.store.setAway(s.id, "");
                }
            }), U.m(new LinearLayout.LayoutParams(MATCH, U.u(40)), 0, 12, 0, 0));
        }
        LinearLayout r2 = U.row(this);
        r2.addView(Screen.button(this, -1, "قوقل ماب", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openMaps(s);
            }
        }), new LinearLayout.LayoutParams(0, U.u(40), 1.3f));
        r2.addView(Screen.button(this, -1, "تعديل", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                SiteDialog.show(MainActivity.this, s, 0, 0, -1);
            }
        }), U.m(new LinearLayout.LayoutParams(0, U.u(40), 1f), 7, 0, 0, 0));
        if (s.camera()) {
            r2.addView(Screen.button(this, -1, s.muted ? "صوت" : "كتم", false, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    core.store.setMuted(s.id, !s.muted);
                }
            }), U.m(new LinearLayout.LayoutParams(0, U.u(40), 1f), 7, 0, 0, 0));
        }
        callout.addView(r2, U.m(U.matchWrap(), 0, 8, 0, 0));
    }

    private LinearLayout stat(String label, String value) {
        LinearLayout c = U.col(this);
        c.addView(U.text(this, label, 13, U.TEXT3, U.W_REGULAR), U.wrap());
        c.addView(U.text(this, value, 21, U.TEXT, U.W_BOLD), U.m(U.wrap(), 0, 2, 0, 0));
        return c;
    }

    private TextView tag(Site s) {
        String t;
        int color;
        int border;
        if (s.type == Site.LIMIT) {
            t = "حد " + (s.road > 0 ? s.road : "—");
            color = U.TEXT2;
            border = 0xFF2A2A2A;
        } else if (s.type != Site.SPEED) {
            t = "ثابتة";
            color = U.TEXT2;
            border = 0xFF2A2A2A;
        } else if (s.status == Site.CONFIRMED) {
            t = "مؤكد";
            color = U.ACCENT;
            border = U.ACCENT;
        } else {
            t = "محتمل";
            color = 0xFFBDBDBD;
            border = 0xFF6A6A6A;
        }
        TextView v = U.text(this, t, 12.5f, color, U.W_REGULAR);
        v.setGravity(Gravity.CENTER);
        v.setPadding(U.u(9), U.u(3), U.u(9), U.u(3));
        v.setBackground(U.box(0x00000000, border, 12));
        return v;
    }

    private void openMaps(Site s) {
        String q = String.format(Locale.US, "%.6f,%.6f", s.lat, s.lng);
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + q));
        i.setPackage("com.google.android.apps.maps");
        try {
            startActivity(i);
        } catch (Throwable t) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("geo:" + q + "?q=" + q)));
            } catch (Throwable t2) {
                Screen.toast(this, "قوقل ماب مو موجود");
            }
        }
    }

    // ---------------------------------------------------------------- list rows

    private final class Adapter extends BaseAdapter {
        @Override
        public int getCount() {
            return shown.size();
        }

        @Override
        public Object getItem(int i) {
            return shown.get(i);
        }

        @Override
        public long getItemId(int i) {
            return i;
        }

        @Override
        public View getView(int pos, View cv, ViewGroup parent) {
            Row r;
            if (cv == null) {
                r = new Row();
                cv = r.build();
            } else {
                r = (Row) cv.getTag();
            }
            r.bind(shown.get(pos));
            return cv;
        }
    }

    private final class Row {
        LinearLayout root;
        Ico icon;
        TextView title;
        TextView sub;
        TextView tag;
        TextView dist;

        View build() {
            root = U.row(MainActivity.this);
            root.setGravity(Gravity.CENTER_VERTICAL);
            root.setPadding(U.u(13), 0, U.u(13), 0);
            root.setMinimumHeight(U.u(56));
            icon = new Ico(MainActivity.this, Ico.CAM, U.ACCENT);
            root.addView(icon, U.lp(U.u(18), U.u(18)));
            LinearLayout col = U.col(MainActivity.this);
            title = U.text(MainActivity.this, "", 16, U.TEXT, U.W_MEDIUM);
            title.setSingleLine(true);
            sub = U.text(MainActivity.this, "", 13, U.TEXT3, U.W_REGULAR);
            sub.setSingleLine(true);
            sub.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(title, U.wrap());
            col.addView(sub, U.m(U.wrap(), 0, 2, 0, 0));
            root.addView(col, U.m(new LinearLayout.LayoutParams(0, WRAP, 1f), 11, 0, 8, 0));
            tag = U.text(MainActivity.this, "", 12, U.TEXT2, U.W_REGULAR);
            tag.setPadding(U.u(8), U.u(2), U.u(8), U.u(2));
            root.addView(tag, U.wrap());
            dist = U.text(MainActivity.this, "", 15, 0xFFCFCFCF, U.W_REGULAR);
            root.addView(dist, U.m(U.wrap(), 10, 0, 0, 0));
            root.setTag(this);
            return root;
        }

        void bind(Site s) {
            boolean sel = map.selected() != null && map.selected().id.equals(s.id);
            root.setBackground(U.box(sel ? 0xFF141414 : 0xFF0C0C0C, sel ? U.ACCENT : 0xFF1C1C1C, 15));
            int color = s.potential() ? 0xFFBDBDBD : U.typeColor(s.type);
            icon.set(Ico.forType(s.type), color);
            title.setText("موقع " + s.id);
            String line;
            int det = s.detectSpeed();
            if (s.type == Site.BELT) line = "حزام وجوال";
            else if (s.type == Site.SIGNAL) line = "إشارة · الرصد " + det;
            else if (s.type == Site.LIMIT) line = "حد سرعة " + (s.road > 0 ? s.road : "—");
            else line = (s.type == Site.FIXED ? "سرعة ثابتة" : "سرعة متنقلة") + " · الطريق " + (s.road > 0 ? s.road : "—") + " · الرصد " + (det > 0 ? det : "—");
            if (s.muted) line += " · مكتوم";
            sub.setText(line);
            if (s.type == Site.LIMIT) {
                tag.setText("حد");
                tag.setTextColor(U.TEXT2);
                tag.setBackground(U.box(0, 0xFF2A2A2A, 12));
            } else if (s.type != Site.SPEED) {
                tag.setText("ثابتة");
                tag.setTextColor(U.TEXT2);
                tag.setBackground(U.box(0, 0xFF2A2A2A, 12));
            } else if (s.status == Site.CONFIRMED) {
                tag.setText("مؤكد");
                tag.setTextColor(U.ACCENT);
                tag.setBackground(U.box(0, U.ACCENT, 12));
            } else {
                tag.setText("محتمل");
                tag.setTextColor(0xFFBDBDBD);
                tag.setBackground(U.box(0, 0xFF6A6A6A, 12));
            }
            dist.setText(map.hasMe() ? Overlays.distText((int) Math.round(Geo.dist(map.meLat(), map.meLng(), s.lat, s.lng))) : "");
        }
    }
}
