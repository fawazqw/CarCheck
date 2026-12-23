package com.carunit.home;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

/** The brightness panel shown over any app. All changes go straight to the service. */
final class Panel {
    interface Host {
        void onLevel(int level, boolean done);

        void onAuto(boolean on);

        /** The rear camera, without reverse. */
        void onRear();

        /** "Something happened now": a mark in the diary. */
        void onMark();

        void onClose();
    }

    private static final int[] PRESET_LEVELS = {100, 60, 30, 0};
    private static final String[] PRESET_NAMES = {"نهار", "مساء", "ليل", "أقصى تعتيم"};

    final View root;
    private final TextView value;
    private final SeekBar bar;
    private final TextView[] presets = new TextView[PRESET_LEVELS.length];
    private final Switch auto;
    private boolean updating;

    Panel(final Context c, final Host host, int level, boolean autoOn) {
        LinearLayout card = U.col(c);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        card.setBackground(U.box(0xFF0E0E0E, 0xFF2A2A2A, 26));
        card.setPadding(U.u(24), U.u(18), U.u(24), U.u(20));

        LinearLayout head = U.row(c);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(U.text(c, "السطوع", 22, U.TEXT, U.W_BOLD), U.wrap());
        value = U.text(c, "", 22, U.ACCENT, U.W_MEDIUM);
        head.addView(value, U.m(U.weight(1f), 12, 0, 0, 0));
        FrameLayout close = new FrameLayout(c);
        close.setBackground(U.press(0xFF161616, 0, 20));
        close.setContentDescription("إغلاق");
        close.addView(new IconView(c, IconView.CLOSE, U.TEXT2), new FrameLayout.LayoutParams(U.u(22), U.u(22), Gravity.CENTER));
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.onClose();
            }
        });
        head.addView(close, U.lp(U.u(40), U.u(40)));
        card.addView(head, U.matchWrap());

        bar = new SeekBar(c);
        bar.setMax(100);
        bar.setProgressTintList(ColorStateList.valueOf(U.ACCENT));
        bar.setThumbTintList(ColorStateList.valueOf(U.ACCENT));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(0xFF3A3A3A));
        bar.setPadding(U.u(16), 0, U.u(16), 0);
        bar.setContentDescription("مستوى السطوع");
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                if (updating || !fromUser) return;
                showValue(p);
                host.onLevel(p, false);
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
                // nothing
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
                host.onLevel(s.getProgress(), true);
            }
        });
        card.addView(bar, U.m(U.lp(ViewGroup.LayoutParams.MATCH_PARENT, U.u(48)), 0, 10, 0, 0));

        LinearLayout zones = U.row(c);
        TextView dimZone = U.text(c, "تعتيم إضافي", 13, U.TEXT3, U.W_REGULAR);
        TextView sysZone = U.text(c, "سطوع الجهاز", 13, U.TEXT3, U.W_REGULAR);
        sysZone.setGravity(Gravity.END);
        zones.addView(dimZone, U.weight(1f));
        zones.addView(sysZone, U.weight(1f));
        card.addView(zones, U.m(U.matchWrap(), 0, 2, 0, 0));

        LinearLayout row = U.row(c);
        for (int i = 0; i < PRESET_LEVELS.length; i++) {
            final int lv = PRESET_LEVELS[i];
            TextView b = U.text(c, PRESET_NAMES[i], 16, U.TEXT, U.W_MEDIUM);
            b.setGravity(Gravity.CENTER);
            b.setSingleLine(true);
            b.setClickable(true);
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    set(lv, auto.isChecked());
                    host.onLevel(lv, true);
                }
            });
            presets[i] = b;
            row.addView(b, U.m(new LinearLayout.LayoutParams(0, U.u(48), 1f), i == 0 ? 0 : 5, 0, i == PRESET_LEVELS.length - 1 ? 0 : 5, 0));
        }
        card.addView(row, U.m(U.matchWrap(), 0, 14, 0, 0));

        LinearLayout autoRow = U.row(c);
        autoRow.setGravity(Gravity.CENTER_VERTICAL);
        autoRow.addView(U.text(c, "ليلي تلقائي مع الغروب", 17, U.TEXT, U.W_REGULAR), U.weight(1f));
        auto = new Switch(c);
        auto.setThumbTintList(new ColorStateList(new int[][] {{android.R.attr.state_checked}, {}}, new int[] {U.ACCENT, 0xFF8A8A8A}));
        auto.setTrackTintList(new ColorStateList(new int[][] {{android.R.attr.state_checked}, {}}, new int[] {0x80E0603D, 0xFF3A3A3A}));
        auto.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean on) {
                if (!updating) host.onAuto(on);
            }
        });
        autoRow.addView(auto, U.wrap());
        card.addView(autoRow, U.m(U.matchWrap(), 0, 14, 0, 0));

        LinearLayout more = U.row(c);
        more.addView(action(c, IconView.REAR, "الكاميرا الخلفية", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.onRear();
            }
        }), U.m(new LinearLayout.LayoutParams(0, U.u(52), 1f), 0, 0, 5, 0));
        more.addView(action(c, IconView.FLAG, "صار شي الحين", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.onMark();
            }
        }), U.m(new LinearLayout.LayoutParams(0, U.u(52), 1f), 5, 0, 0, 0));
        card.addView(more, U.m(U.matchWrap(), 0, 14, 0, 0));

        TextView note = U.text(c, "اسحب لليمين للتعتيم. الزر وهذي اللوحة يظلون واضحين حتى على أقصى تعتيم.", 13, U.TEXT3, U.W_REGULAR);
        card.addView(note, U.m(U.matchWrap(), 0, 10, 0, 0));

        card.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                if (e.getAction() == MotionEvent.ACTION_OUTSIDE) {
                    host.onClose();
                    return true;
                }
                return false;
            }
        });
        root = card;
        set(level, autoOn);
    }

    private static View action(Context c, int icon, String label, View.OnClickListener l) {
        LinearLayout b = U.row(c);
        b.setGravity(Gravity.CENTER);
        b.setBackground(U.press(0xFF161616, 0xFF262626, 22));
        b.setClickable(true);
        b.setContentDescription(label);
        b.setOnClickListener(l);
        b.addView(new IconView(c, icon, U.ACCENT), U.lp(U.u(26), U.u(26)));
        TextView t = U.text(c, label, 16, U.TEXT, U.W_MEDIUM);
        t.setSingleLine(true);
        b.addView(t, U.m(U.wrap(), 10, 0, 0, 0));
        return b;
    }

    void set(int level, boolean autoOn) {
        updating = true;
        bar.setProgress(level);
        auto.setChecked(autoOn);
        updating = false;
        showValue(level);
    }

    private void showValue(int level) {
        value.setText(level + "%");
        for (int i = 0; i < presets.length; i++) {
            boolean sel = PRESET_LEVELS[i] == level;
            presets[i].setBackground(sel ? U.box(0xFF1E1410, U.ACCENT, 22) : U.press(0xFF161616, 0xFF262626, 22));
        }
    }
}
