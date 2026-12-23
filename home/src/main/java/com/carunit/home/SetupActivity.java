package com.carunit.home;

import com.carunit.shared.Events;
import com.carunit.shared.Export;
import android.Manifest;
import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.CompoundButton;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/** One screen for the permissions and the brightness settings. */
public class SetupActivity extends Activity {
    private static final int REQ_LOCATION = 7;
    private LinearLayout steps;

    @Override
    protected void onCreate(Bundle state) {
        setTheme(android.R.style.Theme_Material_NoActionBar);
        super.onCreate(state);
        U.init(this);
        Window w = getWindow();
        w.setStatusBarColor(U.BG);
        w.setNavigationBarColor(U.BG);
        w.getDecorView().setBackgroundColor(U.BG);

        LinearLayout col = U.col(this);
        col.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        col.setPadding(U.u(30), U.u(16), U.u(30), U.u(24));

        LinearLayout head = U.row(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout back = new FrameLayout(this);
        back.setBackground(U.press(0xFF111111, 0xFF222222, 23));
        back.setContentDescription("رجوع");
        back.setClickable(true);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        back.addView(new IconView(this, IconView.BACK, U.ICON), new FrameLayout.LayoutParams(U.u(24), U.u(24), Gravity.CENTER));
        head.addView(back, U.lp(U.u(46), U.u(46)));
        head.addView(U.text(this, "إعدادات الواجهة", 24, U.TEXT, U.W_MEDIUM), U.m(U.weight(1f), 16, 0, 0, 0));
        col.addView(head, U.matchWrap());

        col.addView(section("خطوات التشغيل"), U.matchWrap());
        steps = U.col(this);
        col.addView(steps, U.matchWrap());

        col.addView(section("الساعة"), U.matchWrap());
        col.addView(clockCard(), U.matchWrap());

        col.addView(section("السطوع"), U.matchWrap());
        col.addView(brightnessCard(), U.matchWrap());

        col.addView(section("الطقس"), U.matchWrap());
        col.addView(weatherCard(), U.matchWrap());

        col.addView(section("الكاميرا الخلفية"), U.matchWrap());
        col.addView(rearCard(), U.matchWrap());

        if (CamCard.installed(this)) {
            col.addView(section("الكاميرات"), U.matchWrap());
            col.addView(camsCard(), U.matchWrap());
        }

        // The launcher's diary: what happened before this screen was opened (newest first).
        col.addView(section("سجل الأحداث"), U.matchWrap());
        LinearLayout exportRow = U.row(this);
        exportRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView hint = U.text(this, "«تصدير» يجمع سجل الواجهة وسجل الكاميرات وحالة المسجل في ملف واحد ترسله للتشخيص. تحت آخر الأحداث (الأحدث فوق).",
                14, U.TEXT2, U.W_REGULAR);
        hint.setSingleLine(false);
        exportRow.addView(hint, U.weight(1f));
        exportRow.addView(U.button(this, "تصدير", true, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Export.start(SetupActivity.this);
            }
        }), U.m(U.lp(ViewGroup.LayoutParams.WRAP_CONTENT, U.u(46)), 14, 0, 0, 0));
        col.addView(exportRow, U.m(U.matchWrap(), 0, 0, 0, 12));
        java.util.List<String> lines = Events.last(this, 80);
        StringBuilder b = new StringBuilder();
        for (int i = lines.size() - 1; i >= 0; i--) b.append(lines.get(i)).append('\n');
        TextView diary = U.text(this, b.length() == 0 ? "ما فيه أحداث بعد" : b.toString().trim(), 13, U.TEXT2, U.W_REGULAR);
        diary.setSingleLine(false);
        diary.setTextDirection(View.TEXT_DIRECTION_RTL);
        col.addView(diary, U.m(U.matchWrap(), 0, 0, 0, 20));

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(U.BG);
        sv.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(sv);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshSteps();
        // Opened with "export" (the test on the emulator does this): make the report right away.
        if (getIntent().getBooleanExtra("export", false)) {
            getIntent().removeExtra("export");
            Export.start(this);
        }
    }

    private TextView section(String s) {
        TextView t = U.text(this, s, 19, U.TEXT2, U.W_MEDIUM);
        t.setPadding(0, U.u(20), 0, U.u(10));
        return t;
    }

    // ---------------------------------------------------------------- steps

    private void refreshSteps() {
        steps.removeAllViews();
        steps.addView(step("الواجهة الرئيسية", "اختر «واجهة المسجل» كتطبيق الشاشة الرئيسية.",
                isDefaultHome(), "تعيين", Settings.ACTION_HOME_SETTINGS, null), stepLp());
        boolean draw = DimHost.canDraw(this);
        steps.addView(step("الظهور فوق التطبيقات", "اسمح لـ«واجهة المسجل» بالظهور فوق التطبيقات. منها يطلع التعتيم وزر السطوع فوق أي تطبيق، وتبقى مسموحة بعد ما تطفي السيارة وتشغلها.",
                draw, "سماح", Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())), stepLp());
        steps.addView(step(draw ? "خدمة السطوع (اختياري)" : "خدمة السطوع",
                draw ? "إذا فعّلتها من «إمكانية الوصول» يوقف التعتيم مع كاميرا الرجوع. بعض المسجلات تطفيها لما تطفي السيارة."
                        : "إذا مسجلك ما يسمح بالظهور فوق التطبيقات: فعّل «واجهة المسجل: السطوع» من «إمكانية الوصول». هي ترسم التعتيم وتوقفه مع كاميرا الرجوع، وما تقرأ أي محتوى من الشاشة.",
                serviceOn() && DimService.connected, "تفعيل", Settings.ACTION_ACCESSIBILITY_SETTINGS, null), stepLp());
        steps.addView(step("سطوع النظام", "اسمح لـ«واجهة المسجل» بتعديل إعدادات النظام، عشان تتحكم بسطوع الشاشة نفسه.",
                Settings.System.canWrite(this), "سماح", Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + getPackageName())), stepLp());
        steps.addView(step("الأغنية الشغالة", "فعّل «الوصول للإشعارات» لـ«واجهة المسجل: الموسيقى»، عشان تظهر الأغنية وأزرار التحكم.",
                listenerOn(), "تفعيل", Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS, null), stepLp());
        boolean loc = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        View locStep = step("وقت الغروب", "اسمح بالموقع عشان الوضع الليلي يشتغل مع غروب الشمس بالضبط. بدونه أستخدم وقت تقريبي.",
                loc, "سماح", null, null);
        steps.addView(locStep, stepLp());
    }

    private LinearLayout.LayoutParams stepLp() {
        return U.m(U.matchWrap(), 0, 0, 0, 10);
    }

    private View step(String title, String detail, boolean done, String action, final String settingsAction, final Uri data) {
        LinearLayout row = U.row(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(U.box(0xFF0D0D0D, 0xFF1F1F1F, 18));
        row.setPadding(U.u(18), U.u(14), U.u(18), U.u(14));

        View dot = new View(this);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(done ? U.GOOD : U.ACCENT);
        dot.setBackground(g);
        row.addView(dot, U.m(U.lp(U.u(12), U.u(12)), 0, 0, 14, 0));

        LinearLayout t = U.col(this);
        t.addView(U.text(this, title + (done ? " — تم" : ""), 18, U.TEXT, U.W_MEDIUM), U.matchWrap());
        TextView d = U.text(this, detail, 15, U.TEXT2, U.W_REGULAR);
        d.setLineSpacing(0f, 1.2f);
        t.addView(d, U.m(U.matchWrap(), 0, 6, 0, 0));
        row.addView(t, U.weight(1f));

        if (!done) {
            row.addView(U.button(this, action, true, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (settingsAction == null) {
                        requestPermissions(new String[] {Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_LOCATION);
                    } else {
                        openSettings(settingsAction, data);
                    }
                }
            }), U.m(U.lp(ViewGroup.LayoutParams.WRAP_CONTENT, U.u(46)), 14, 0, 0, 0));
        }
        return row;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        refreshSteps();
        DimHost s = DimHost.instance;
        if (s != null) s.reapplyAuto();
    }

    private void openSettings(String action, Uri data) {
        Intent i = new Intent(action);
        if (data != null) i.setData(data);
        try {
            startActivity(i);
        } catch (Throwable t) {
            try {
                startActivity(new Intent(Settings.ACTION_SETTINGS));
                Toast.makeText(this, "ما لقيت الصفحة مباشرة، ففتحت الإعدادات", Toast.LENGTH_LONG).show();
            } catch (Throwable ignored) {
                Toast.makeText(this, "ما قدرت أفتح الإعدادات", Toast.LENGTH_LONG).show();
            }
        }
    }

    private boolean isDefaultHome() {
        try {
            Intent h = new Intent(Intent.ACTION_MAIN);
            h.addCategory(Intent.CATEGORY_HOME);
            ResolveInfo ri = getPackageManager().resolveActivity(h, PackageManager.MATCH_DEFAULT_ONLY);
            return ri != null && ri.activityInfo != null && getPackageName().equals(ri.activityInfo.packageName);
        } catch (Throwable t) {
            return false;
        }
    }

    private boolean serviceOn() {
        return enabledIn(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, new ComponentName(this, DimService.class));
    }

    private boolean listenerOn() {
        return enabledIn("enabled_notification_listeners", new ComponentName(this, MediaListener.class));
    }

    private boolean enabledIn(String key, ComponentName cn) {
        try {
            String v = Settings.Secure.getString(getContentResolver(), key);
            if (v == null) return false;
            for (String part : v.split(":")) {
                ComponentName c = ComponentName.unflattenFromString(part.trim());
                if (cn.equals(c)) return true;
            }
        } catch (Throwable ignored) {
            // unknown
        }
        return false;
    }

    // ---------------------------------------------------------------- brightness settings

    // ---------------------------------------------------------------- clock and weather

    /** The faces in two rows, live; a tap picks one for the home screen. */
    private View clockCard() {
        LinearLayout card = U.col(this);
        card.setBackground(U.box(0xFF0D0D0D, 0xFF1F1F1F, 18));
        card.setPadding(U.u(16), U.u(16), U.u(16), U.u(8));
        LinearLayout grid = U.col(this);
        LinearLayout gridRow = null;
        final LinearLayout[] tiles = new LinearLayout[ClockView.COUNT];
        final TextView[] names = new TextView[ClockView.COUNT];
        final ClockView[] faces = new ClockView[ClockView.COUNT];
        final Runnable paint = new Runnable() {
            @Override
            public void run() {
                int chosen = Store.clockStyle(SetupActivity.this);
                for (int i = 0; i < tiles.length; i++) {
                    boolean on = i == chosen;
                    tiles[i].setBackground(U.box(on ? 0xFF141414 : 0xFF0A0A0A, on ? U.ACCENT : 0xFF1C1C1C, 20));
                    tiles[i].setSelected(on);
                    names[i].setTextColor(on ? U.ACCENT : U.TEXT);
                }
            }
        };
        for (int i = 0; i < ClockView.COUNT; i++) {
            final int style = i;
            LinearLayout tile = U.col(this);
            tile.setGravity(Gravity.CENTER_HORIZONTAL);
            tile.setPadding(U.u(8), U.u(14), U.u(8), U.u(12));
            tile.setClickable(true);
            tile.setContentDescription("شكل الساعة " + ClockView.NAMES[i]);
            ClockView face = new ClockView(this);
            face.setStyle(i);
            face.setSeconds(Store.clockSeconds(this));
            face.setZone(Clock.zone(this));
            faces[i] = face;
            tile.addView(face, U.lp(U.u(118), U.u(118)));
            names[i] = U.text(this, ClockView.NAMES[i], 17, U.TEXT, U.W_MEDIUM);
            tile.addView(names[i], U.m(U.wrap(), 0, 10, 0, 0));
            TextView note = U.text(this, ClockView.NOTES[i], 12, U.TEXT3, U.W_REGULAR);
            note.setGravity(Gravity.CENTER);
            tile.addView(note, U.m(U.wrap(), 0, 3, 0, 0));
            tile.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Store.setClockStyle(SetupActivity.this, style);
                    paint.run();
                }
            });
            tiles[i] = tile;
            if (i % 6 == 0) {
                gridRow = U.row(this);
                grid.addView(gridRow, U.m(U.matchWrap(), 0, i == 0 ? 0 : 10, 0, 0));
            }
            gridRow.addView(tile, U.m(U.weight(1f), i % 6 == 0 ? 0 : 10, 0, 0, 0));
        }
        paint.run();
        card.addView(grid, U.matchWrap());
        card.addView(toggle("عقرب الثواني", "يتحرك كل ثانية في الساعة الانالوق.", Store.clockSeconds(this),
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton b, boolean on) {
                        Store.setClockSeconds(SetupActivity.this, on);
                        for (ClockView f : faces) f.setSeconds(on);
                    }
                }), U.m(U.matchWrap(), 0, 8, 0, 0));
        return card;
    }

    private View weatherCard() {
        LinearLayout card = U.col(this);
        card.setBackground(U.box(0xFF0D0D0D, 0xFF1F1F1F, 18));
        card.setPadding(U.u(20), U.u(10), U.u(20), U.u(10));
        card.addView(toggle("الطقس تحت التاريخ", "حسب موقع السيارة، ويتحدّث كل نص ساعة. يحتاج نت في المسجل.", Store.weatherOn(this),
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton b, boolean on) {
                        Store.setWeatherOn(SetupActivity.this, on);
                    }
                }), U.matchWrap());
        return card;
    }

    private View rearCard() {
        LinearLayout card = U.col(this);
        card.setBackground(U.box(0xFF0D0D0D, 0xFF1F1F1F, 18));
        card.setPadding(U.u(20), U.u(10), U.u(20), U.u(16));
        card.addView(toggle("زرها في الشاشة الرئيسية",
                "تفتح كاميرا الرجوع بدون ريوس. وفوق أي تطبيق: اضغط مطول على زر السطوع العائم. "
                        + "تقفل لحالها إذا رجّعت ريوس أو بعد دقيقتين.",
                Store.rearButton(this),
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton b, boolean on) {
                        Store.setRearButton(SetupActivity.this, on);
                    }
                }), U.matchWrap());
        card.addView(U.button(this, "جرّبها الحين", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                DimHost.openRear(SetupActivity.this);
            }
        }), U.m(U.lp(ViewGroup.LayoutParams.WRAP_CONTENT, U.u(46)), 0, 10, 0, 0));
        return card;
    }

    private View camsCard() {
        LinearLayout card = U.col(this);
        card.setBackground(U.box(0xFF0D0D0D, 0xFF1F1F1F, 18));
        card.setPadding(U.u(20), U.u(10), U.u(20), U.u(10));
        card.addView(toggle("إعادة تشغيل الكاميرات إذا انقفلت",
                "المسجل يقفل تطبيق الكاميرات لما تطفي السيارة، وما يخليه يرجع لحاله. إذا ظهرت الواجهة والكاميرات مقفولة، "
                        + "تفتحه لحظة بشاشة مخفية عشان يرجع يشتغل. طفّه إذا لقيت إعداد في المسجل يخليه يشتغل لحاله.",
                Store.camsKick(this),
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton b, boolean on) {
                        Store.setCamsKick(SetupActivity.this, on);
                        Events.add(SetupActivity.this, "إعادة تشغيل الكاميرات: " + (on ? "شغّلتها" : "طفّيتها"));
                    }
                }), U.matchWrap());
        return card;
    }

    private View brightnessCard() {
        LinearLayout card = U.col(this);
        card.setBackground(U.box(0xFF0D0D0D, 0xFF1F1F1F, 18));
        card.setPadding(U.u(20), U.u(10), U.u(20), U.u(16));

        card.addView(toggle("زر السطوع العائم", "يظهر على طرف الشاشة فوق أي تطبيق، وتقدر تسحبه لفوق وتحت.", Store.handleOn(this),
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton b, boolean on) {
                        Store.setHandleOn(SetupActivity.this, on);
                        DimHost s = DimHost.instance;
                        if (s != null) s.showHandle(on);
                    }
                }), U.matchWrap());
        card.addView(toggle("ليلي تلقائي مع الغروب", "ينقل السطوع لمستوى الليل وقت الغروب، ولمستوى النهار وقت الشروق.", Store.auto(this),
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton b, boolean on) {
                        Store.setAuto(SetupActivity.this, on);
                        DimHost s = DimHost.instance;
                        if (s != null && on) s.reapplyAuto();
                    }
                }), U.matchWrap());
        card.addView(toggle("إيقاف التعتيم مع كاميرا الرجوع", "يرجع السطوع طبيعي طول ما شاشة الكاميرا ظاهرة.", Store.cameraPause(this),
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton b, boolean on) {
                        Store.setCameraPause(SetupActivity.this, on);
                    }
                }), U.matchWrap());

        card.addView(slider("مستوى النهار", Store.dayLevel(this), true), U.m(U.matchWrap(), 0, 10, 0, 0));
        card.addView(slider("مستوى الليل", Store.nightLevel(this), false), U.m(U.matchWrap(), 0, 10, 0, 0));

        card.addView(U.button(this, "رجّع السطوع طبيعي الحين", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Store.setLevel(SetupActivity.this, 100);
                DimHost s = DimHost.instance;
                if (s != null) s.setLevel(100, true);
                Toast.makeText(SetupActivity.this, "رجع السطوع ١٠٠٪", Toast.LENGTH_SHORT).show();
            }
        }), U.m(U.lp(ViewGroup.LayoutParams.WRAP_CONTENT, U.u(46)), 0, 16, 0, 0));
        return card;
    }

    private View toggle(String title, String detail, boolean on, CompoundButton.OnCheckedChangeListener l) {
        LinearLayout row = U.row(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, U.u(10), 0, U.u(10));
        LinearLayout t = U.col(this);
        t.addView(U.text(this, title, 17, U.TEXT, U.W_MEDIUM), U.matchWrap());
        t.addView(U.text(this, detail, 14, U.TEXT3, U.W_REGULAR), U.m(U.matchWrap(), 0, 4, 0, 0));
        row.addView(t, U.weight(1f));
        Switch sw = new Switch(this);
        sw.setChecked(on);
        sw.setThumbTintList(new ColorStateList(new int[][] {{android.R.attr.state_checked}, {}}, new int[] {U.ACCENT, 0xFF8A8A8A}));
        sw.setTrackTintList(new ColorStateList(new int[][] {{android.R.attr.state_checked}, {}}, new int[] {0x80E0603D, 0xFF3A3A3A}));
        sw.setOnCheckedChangeListener(l);
        row.addView(sw, U.m(U.wrap(), 14, 0, 0, 0));
        return row;
    }

    private View slider(final String title, int value, final boolean day) {
        LinearLayout box = U.col(this);
        final TextView label = U.text(this, title + ": " + value + "%", 16, U.TEXT, U.W_REGULAR);
        box.addView(label, U.matchWrap());
        SeekBar bar = new SeekBar(this);
        bar.setMax(100);
        bar.setProgress(value);
        bar.setProgressTintList(ColorStateList.valueOf(U.ACCENT));
        bar.setThumbTintList(ColorStateList.valueOf(U.ACCENT));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(0xFF3A3A3A));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                label.setText(title + ": " + p + "%");
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
                // nothing
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
                if (day) Store.setDayLevel(SetupActivity.this, s.getProgress());
                else Store.setNightLevel(SetupActivity.this, s.getProgress());
                DimHost svc = DimHost.instance;
                if (svc != null && Store.auto(SetupActivity.this)) svc.reapplyAuto();
            }
        });
        box.addView(bar, U.m(U.lp(ViewGroup.LayoutParams.MATCH_PARENT, U.u(44)), 0, 4, 0, 0));
        return box;
    }
}
