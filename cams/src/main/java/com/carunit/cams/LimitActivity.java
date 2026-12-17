package com.carunit.cams;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * A speed limit point from here, made while driving. The place and the direction are taken the
 * moment it opens (from the drive screen's button, or a long press on the launcher's card), then
 * big buttons pick the limit and whether it is for this direction only. With no touch for 15 s
 * it closes and saves nothing; after saving, «تراجع» takes it back for a few seconds.
 */
public class LimitActivity extends Activity {
    static final String EXTRA_LAT = "lat";
    static final String EXTRA_LNG = "lng";
    static final String EXTRA_HEADING = "heading";
    static final String EXTRA_ROAD = "road";
    static final String EXTRA_FROM = "from";

    private static final int[] SPEEDS = {70, 80, 90, 100, 110, 120};
    private static final int WAIT = 15;

    private final Handler h = new Handler(Looper.getMainLooper());
    private double lat;
    private double lng;
    private int heading;
    private String road;
    private int value = 80;
    private boolean both;
    private int left = WAIT;
    private boolean saved;
    private String savedId;

    private FrameLayout frame;
    private TextView valueText;
    private TextView cancelText;
    private final FrameLayout[] speedBtns = new FrameLayout[SPEEDS.length];
    private FrameLayout mineBtn;
    private FrameLayout bothBtn;

    /** From the drive screen: the place and direction of the moment the button was pressed. */
    static void open(Activity from, Engine.Live l) {
        Intent i = new Intent(from, LimitActivity.class);
        i.putExtra(EXTRA_LAT, l.lat);
        i.putExtra(EXTRA_LNG, l.lng);
        i.putExtra(EXTRA_HEADING, l.moving ? Math.round(l.heading) : -1);
        i.putExtra(EXTRA_ROAD, l.road);
        i.putExtra(EXTRA_FROM, "وضع القيادة");
        from.startActivity(i);
        from.overridePendingTransition(0, 0);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        U.init(this);
        Intent in = getIntent();
        String from = in.getStringExtra(EXTRA_FROM);
        if (in.hasExtra(EXTRA_LAT)) {
            lat = in.getDoubleExtra(EXTRA_LAT, 0);
            lng = in.getDoubleExtra(EXTRA_LNG, 0);
            heading = in.getIntExtra(EXTRA_HEADING, -1);
            road = in.getStringExtra(EXTRA_ROAD);
        } else {
            // From the launcher's card: here and now, before anything else.
            Engine.Live l = Core.get(this).live();
            if (!l.hasFix || System.currentTimeMillis() - l.time > 15_000L) {
                Screen.toast(this, "ما فيه إشارة GPS الحين");
                Events.add(this, "حد سرعة: ما فيه موقع حديث (" + (from == null ? "الواجهة" : from) + ")");
                finish();
                return;
            }
            lat = l.lat;
            lng = l.lng;
            heading = l.moving ? Math.round(l.heading) : -1;
            road = l.road;
            if (from == null) from = "الواجهة";
        }
        both = heading < 0;
        Events.add(this, "حد سرعة: فتحت النافذة من " + from + " · الطريق " + (road == null || road.isEmpty() ? "—" : road)
                + " · " + (heading < 0 ? "بدون اتجاه" : "باتجاه " + Text.compass(heading)));
        frame = new FrameLayout(this);
        frame.setBackgroundColor(0xCC000000);
        setContentView(frame);
        frame.addView(choices(), new FrameLayout.LayoutParams(U.u(1080), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        h.postDelayed(tick, 1000);
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            left--;
            if (saved) {
                if (left <= 0) close();
                else h.postDelayed(this, 1000);
                return;
            }
            if (left <= 0) {
                Events.add(LimitActivity.this, "حد سرعة: انقفلت بدون حفظ");
                close();
                return;
            }
            if (cancelText != null) cancelText.setText("إلغاء (" + left + ")");
            h.postDelayed(this, 1000);
        }
    };

    /** Any touch gives the full time again. */
    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        if (!saved && e.getAction() == MotionEvent.ACTION_DOWN) {
            left = WAIT;
            if (cancelText != null) cancelText.setText("إلغاء (" + left + ")");
        }
        return super.dispatchTouchEvent(e);
    }

    private void close() {
        h.removeCallbacksAndMessages(null);
        finish();
        overridePendingTransition(0, 0);
    }

    @Override
    protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    // ---------------------------------------------------------------- the choices

    private View choices() {
        LinearLayout p = U.col(this);
        p.setBackground(U.box(0xFF0D0D0D, 0xFF2A2A2A, 28));
        p.setPadding(U.u(24), U.u(18), U.u(24), U.u(20));
        p.setClickable(true);

        p.addView(U.text(this, "حد سرعة من هنا", 26, U.TEXT, U.W_BOLD), U.wrap());
        TextView where = U.text(this, "انحفظ المكان: " + (road == null || road.isEmpty() ? "طريق بدون اسم" : road)
                + (heading < 0 ? " · ما عُرف اتجاه سيرك" : " · باتجاه " + Text.compass(heading)), 16, U.TEXT2, U.W_REGULAR);
        where.setSingleLine(true);
        p.addView(where, U.m(U.wrap(), 0, 2, 0, 0));

        LinearLayout speeds = U.row(this);
        for (int i = 0; i < SPEEDS.length; i++) {
            final int v = SPEEDS[i];
            speedBtns[i] = big(String.valueOf(v), 34, new View.OnClickListener() {
                @Override
                public void onClick(View x) {
                    value = v;
                    refresh();
                }
            });
            speeds.addView(speedBtns[i], U.m(new LinearLayout.LayoutParams(0, U.u(92), 1f), i == 0 ? 0 : 10, 0, 0, 0));
        }
        p.addView(speeds, U.m(U.matchWrap(), 0, 16, 0, 0));

        LinearLayout second = U.row(this);
        second.addView(big("−10", 30, new View.OnClickListener() {
            @Override
            public void onClick(View x) {
                value = Math.max(20, value - 10);
                refresh();
            }
        }), new LinearLayout.LayoutParams(0, U.u(92), 1f));
        valueText = U.text(this, "", 44, U.ACCENT, U.W_BOLD);
        valueText.setGravity(Gravity.CENTER);
        second.addView(valueText, U.m(new LinearLayout.LayoutParams(0, U.u(92), 1f), 10, 0, 0, 0));
        second.addView(big("+10", 30, new View.OnClickListener() {
            @Override
            public void onClick(View x) {
                value = Math.min(140, value + 10);
                refresh();
            }
        }), U.m(new LinearLayout.LayoutParams(0, U.u(92), 1f), 10, 0, 0, 0));
        mineBtn = big("اتجاهي", 24, new View.OnClickListener() {
            @Override
            public void onClick(View x) {
                if (heading < 0) {
                    Screen.toast(LimitActivity.this, "ما عُرف اتجاه سيرك، بينحفظ للاتجاهين");
                    return;
                }
                both = false;
                refresh();
            }
        });
        second.addView(mineBtn, U.m(new LinearLayout.LayoutParams(0, U.u(92), 1.5f), 26, 0, 0, 0));
        bothBtn = big("الاتجاهين", 24, new View.OnClickListener() {
            @Override
            public void onClick(View x) {
                both = true;
                refresh();
            }
        });
        second.addView(bothBtn, U.m(new LinearLayout.LayoutParams(0, U.u(92), 1.5f), 10, 0, 0, 0));
        p.addView(second, U.m(U.matchWrap(), 0, 12, 0, 0));

        LinearLayout third = U.row(this);
        FrameLayout save = big("حفظ", 30, new View.OnClickListener() {
            @Override
            public void onClick(View x) {
                save();
            }
        });
        save.setBackground(U.press(U.ACCENT, 0, 20));
        ((TextView) save.getChildAt(0)).setTextColor(0xFF0A0A0A);
        third.addView(save, new LinearLayout.LayoutParams(0, U.u(96), 2f));
        FrameLayout cancel = big("إلغاء (" + WAIT + ")", 22, new View.OnClickListener() {
            @Override
            public void onClick(View x) {
                Events.add(LimitActivity.this, "حد سرعة: ألغيت");
                close();
            }
        });
        cancelText = (TextView) cancel.getChildAt(0);
        third.addView(cancel, U.m(new LinearLayout.LayoutParams(0, U.u(96), 1f), 12, 0, 0, 0));
        p.addView(third, U.m(U.matchWrap(), 0, 16, 0, 0));
        refresh();
        return p;
    }

    private FrameLayout big(String label, float sp, View.OnClickListener l) {
        FrameLayout f = new FrameLayout(this);
        f.setClickable(true);
        f.setFocusable(true);
        f.setContentDescription(label);
        f.setOnClickListener(l);
        f.setBackground(U.press(0xFF161616, 0xFF2F2F2F, 20));
        TextView t = U.text(this, label, sp, U.TEXT, U.W_MEDIUM);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        f.addView(t, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return f;
    }

    private void mark(FrameLayout f, boolean on) {
        f.setBackground(on ? U.press(0xFF3A1D14, U.ACCENT, 20) : U.press(0xFF161616, 0xFF2F2F2F, 20));
        ((TextView) f.getChildAt(0)).setTextColor(on ? U.ACCENT : U.TEXT);
    }

    private void refresh() {
        for (int i = 0; i < SPEEDS.length; i++) mark(speedBtns[i], SPEEDS[i] == value);
        valueText.setText(String.valueOf(value));
        mark(mineBtn, !both);
        mark(bothBtn, both);
    }

    // ---------------------------------------------------------------- saving and taking back

    private void save() {
        SiteStore store = Core.get(this).store;
        Site s = new Site();
        s.type = Site.LIMIT;
        s.lat = lat;
        s.lng = lng;
        s.road = value;
        s.bearing = both ? Site.BOTH : heading % 360;
        s.manual = true;
        s.status = Site.CONFIRMED;
        int n = store.limitCount() + 1;
        String id = "حد " + n;
        while (store.find(id) != null) id = "حد " + (++n);
        s.id = id;
        store.save(s);
        savedId = id;
        saved = true;
        left = 6;
        Events.add(this, "حد سرعة: انحفظ " + id + " = " + value + " · " + (both ? "الاتجاهين" : "اتجاهي " + Text.compass(heading))
                + " · الطريق " + (road == null || road.isEmpty() ? "—" : road));
        frame.removeAllViews();
        frame.addView(done(), new FrameLayout.LayoutParams(U.u(760), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
    }

    private View done() {
        LinearLayout p = U.col(this);
        p.setBackground(U.box(0xFF0D0D0D, 0xFF2A2A2A, 28));
        p.setPadding(U.u(24), U.u(20), U.u(24), U.u(20));
        p.setGravity(Gravity.CENTER_HORIZONTAL);
        p.setClickable(true);
        TextView t = U.text(this, "انحفظ حد " + value + (both ? " للاتجاهين" : " لاتجاهك"), 28, U.TEXT, U.W_BOLD);
        t.setGravity(Gravity.CENTER);
        p.addView(t, U.wrap());
        LinearLayout row = U.row(this);
        FrameLayout undo = big("تراجع", 26, new View.OnClickListener() {
            @Override
            public void onClick(View x) {
                if (savedId != null) {
                    Core.get(LimitActivity.this).store.delete(savedId);
                    Events.add(LimitActivity.this, "حد سرعة: تراجعت عن " + savedId);
                    Screen.toast(LimitActivity.this, "تراجعت: ما انحفظ الحد");
                }
                close();
            }
        });
        row.addView(undo, new LinearLayout.LayoutParams(0, U.u(90), 1f));
        FrameLayout ok = big("تم", 26, new View.OnClickListener() {
            @Override
            public void onClick(View x) {
                close();
            }
        });
        ok.setBackground(U.press(U.ACCENT, 0, 20));
        ((TextView) ok.getChildAt(0)).setTextColor(0xFF0A0A0A);
        row.addView(ok, U.m(new LinearLayout.LayoutParams(0, U.u(90), 1f), 12, 0, 0, 0));
        p.addView(row, U.m(U.matchWrap(), 0, 18, 0, 0));
        return p;
    }
}
