package com.carunit.cams;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** All settings on one screen: alerts, the bubble and speed sign, and the data. */
public class SettingsActivity extends Activity implements SiteStore.Listener {
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;

    private TextView sitesCount;
    private TextView confirmedCount;
    private TextView lastAlert;

    @Override
    protected void onCreate(Bundle state) {
        Screen.dark(this);
        super.onCreate(state);
        LinearLayout root = U.col(this);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setBackgroundColor(U.BG);
        root.setPadding(U.u(27), U.u(16), U.u(27), U.u(16));
        root.addView(Screen.header(this, "الإعدادات", "تطبيق الكاميرات"), U.matchWrap());

        LinearLayout cols = U.row(this);
        cols.addView(column("التنبيهات", alerts()), new LinearLayout.LayoutParams(0, MATCH, 1f));
        cols.addView(column("الفقاعة ولوحة السرعة", bubble()), U.m(new LinearLayout.LayoutParams(0, MATCH, 1f), 19, 0, 0, 0));
        cols.addView(column("البيانات", data()), U.m(new LinearLayout.LayoutParams(0, MATCH, 1f), 19, 0, 0, 0));
        root.addView(cols, U.m(new LinearLayout.LayoutParams(MATCH, 0, 1f), 0, 13, 0, 0));
        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        Core.get(this).store.addListener(this);
        onSitesChanged();
    }

    @Override
    protected void onPause() {
        Core.get(this).store.removeListener(this);
        super.onPause();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (SoundPick.onResult(this, req, res, data, refreshSounds)) return;
        if (!Import.onResult(this, req, res, data)) super.onActivityResult(req, res, data);
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] results) {
        if (SoundPick.onPermission(this, req, results, refreshSounds)) return;
        Import.onPermission(this, req);
    }

    @Override
    public void onSitesChanged() {
        if (lastAlert != null) {
            String note = Prefs.lastAlert(this);
            lastAlert.setText(note == null ? "آخر تنبيه: ما فيه للحين" : "آخر تنبيه: " + note);
        }
        SiteStore st = Core.get(this).store;
        if (sitesCount != null) sitesCount.setText(st.count() + " موقع");
        if (confirmedCount != null) confirmedCount.setText(st.confirmedSpeedCount() + " موقع");
    }

    // ---------------------------------------------------------------- columns

    private View column(String title, LinearLayout body) {
        LinearLayout card = U.col(this);
        card.setBackground(U.box(0xFF070707, 0xFF161616, 20));
        card.setPadding(U.u(15), U.u(14), U.u(15), U.u(10));
        card.addView(U.text(this, title, 17, U.TEXT, U.W_BOLD), U.wrap());
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(body, new FrameLayout.LayoutParams(MATCH, WRAP));
        card.addView(sv, U.m(new LinearLayout.LayoutParams(MATCH, 0, 1f), 0, 8, 0, 0));
        return card;
    }

    private LinearLayout rowBox() {
        LinearLayout r = U.row(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackground(U.box(0xFF0F0F0F, 0, 12));
        r.setPadding(U.u(11), U.u(8), U.u(11), U.u(8));
        r.setMinimumHeight(U.u(45));
        return r;
    }

    private LinearLayout.LayoutParams rowLp() {
        return U.m(U.matchWrap(), 0, 0, 0, 5);
    }

    private TextView label(String s) {
        TextView t = U.text(this, s, 14.5f, U.TEXT, U.W_REGULAR);
        t.setMaxLines(2);
        return t;
    }

    private void addRow(LinearLayout col, String text, View control) {
        LinearLayout r = rowBox();
        r.addView(label(text), new LinearLayout.LayoutParams(0, WRAP, 1f));
        r.addView(control, U.m(U.wrap(), 8, 0, 0, 0));
        col.addView(r, rowLp());
    }

    private View toggle(String label, boolean on, Widgets.IntChange ch) {
        TextView t = Widgets.toggle(this, label, on, ch);
        FrameLayout f = new FrameLayout(this);
        f.addView(t, new FrameLayout.LayoutParams(U.u(48), U.u(27), Gravity.CENTER));
        return f;
    }

    // ---------------------------------------------------------------- alerts

    private static final int[] RECHECK = {7, 14, 30, 90, 0};

    private static final String[] BAND_NAMES = {"60 وأقل", "70 و 80", "90 و 100", "110 و 120", "130 وفوق"};

    private LinearLayout alerts() {
        LinearLayout c = U.col(this);
        addRow(c, "ينبه بس للكاميرات اللي على طريقك", toggle("على طريقك", Prefs.roadFocus(this), new Widgets.IntChange() {
            @Override
            public void on(int v) {
                Prefs.setRoadFocus(SettingsActivity.this, v == 1);
            }
        }));
        TextView focusHint = U.text(this, "يتتبع الطريق اللي أنت عليه قدّامك، فالكاميرا اللي على طريق موازي أو بعد تقاطع لازم تلف عنده ما تنبه. "
                + "طفّه إذا حسّيت إنه فوّت تنبيه.", 13, U.TEXT3, U.W_REGULAR);
        focusHint.setSingleLine(false);
        c.addView(focusHint, U.m(U.matchWrap(), 2, 0, 2, 8));

        final LinearLayout bands = U.col(this);
        addStack(c, "مسافة بداية التنبيه", Widgets.segmented(this, new String[]{"حسب سرعة الطريق", "ثابتة لكل نوع"},
                Prefs.distBySpeed(this) ? 0 : 1, new Widgets.IntChange() {
                    @Override
                    public void on(int v) {
                        Prefs.setDistBySpeed(SettingsActivity.this, v == 0);
                        bands.setVisibility(v == 0 ? View.VISIBLE : View.GONE);
                    }
                }));
        for (int b = 0; b < BAND_NAMES.length; b++) {
            final int band = b;
            addRow(bands, "طريق سرعته " + BAND_NAMES[b], Widgets.stepper(this, 100, 3000, 100, Prefs.speedDist(this, b), "م",
                    new Widgets.IntChange() {
                        @Override
                        public void on(int v) {
                            Prefs.setSpeedDist(SettingsActivity.this, band, v);
                        }
                    }));
        }
        TextView bandHint = U.text(this, "سرعة الطريق من الكاميرا نفسها، وإذا ما لها فمن حد الطريق اللي أنت عليه. "
                + "والكاميرا اللي ما يُعرف لها سرعة تاخذ المسافة الثابتة لنوعها تحت.", 13, U.TEXT3, U.W_REGULAR);
        bandHint.setSingleLine(false);
        bands.addView(bandHint, U.m(U.matchWrap(), 2, 0, 2, 4));
        bands.setVisibility(Prefs.distBySpeed(this) ? View.VISIBLE : View.GONE);
        c.addView(bands, U.matchWrap());

        section(c, "الأنواع والمسافة الثابتة لكل نوع");
        int[] types = {Site.SPEED, Site.FIXED, Site.BELT, Site.SIGNAL};
        String[] names = {"سرعة متنقلة", "سرعة ثابتة", "حزام وجوال", "الإشارات"};
        for (int i = 0; i < types.length; i++) {
            final int type = types[i];
            LinearLayout r = rowBox();
            r.addView(new Ico(this, Ico.forType(type), U.typeColor(type)), U.lp(U.u(18), U.u(18)));
            r.addView(label(names[i]), U.m(new LinearLayout.LayoutParams(0, WRAP, 1f), 9, 0, 0, 0));
            boolean speed = type == Site.SPEED || type == Site.FIXED;
            int min = speed ? 300 : 100;
            int max = speed ? 2000 : 1000;
            int step = speed ? 100 : 50;
            r.addView(Widgets.stepper(this, min, max, step, Prefs.dist(this, type), "م", new Widgets.IntChange() {
                @Override
                public void on(int v) {
                    Prefs.setDist(SettingsActivity.this, type, v);
                }
            }), U.wrap());
            r.addView(toggle(names[i], Prefs.typeOn(this, type), new Widgets.IntChange() {
                @Override
                public void on(int v) {
                    Prefs.setTypeOn(SettingsActivity.this, type, v == 1);
                }
            }), U.m(U.wrap(), 8, 0, 0, 0));
            c.addView(r, rowLp());
        }

        section(c, "صوت أول تنبيه");
        for (int i = 0; i < types.length; i++) {
            final int type = types[i];
            LinearLayout r = rowBox();
            r.addView(new Ico(this, Ico.forType(type), U.typeColor(type)), U.lp(U.u(18), U.u(18)));
            r.addView(label(names[i]), U.m(new LinearLayout.LayoutParams(0, WRAP, 1f), 9, 0, 0, 0));
            final TextView pick = U.text(this, SoundPick.describe(this, type), 13.5f, U.TEXT, U.W_REGULAR);
            pick.setSingleLine(true);
            pick.setEllipsize(android.text.TextUtils.TruncateAt.END);
            pick.setMaxWidth(U.u(120));
            pick.setGravity(Gravity.CENTER);
            pick.setPadding(U.u(11), 0, U.u(11), 0);
            pick.setBackground(U.press(0xFF121212, 0xFF2A2A2A, 12));
            pick.setContentDescription("صوت " + names[i]);
            soundLabels[type] = pick;
            pick.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    SoundPick.choose(SettingsActivity.this, type, refreshSounds);
                }
            });
            r.addView(pick, U.lp(WRAP, U.u(30)));
            FrameLayout play = new FrameLayout(this);
            play.setBackground(U.press(0xFF121212, 0xFF2A2A2A, 12));
            play.setContentDescription("اسمع صوت " + names[i]);
            play.addView(new Ico(this, Ico.PLAY, U.ACCENT), new FrameLayout.LayoutParams(U.u(16), U.u(16), Gravity.CENTER));
            play.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Core.get(SettingsActivity.this).previewSound(type);
                }
            });
            r.addView(play, U.m(U.lp(U.u(36), U.u(30)), 6, 0, 0, 0));
            c.addView(r, rowLp());
        }

        section(c, "المواقع");
        addRow(c, "المواقع المحتملة", Widgets.segmented(this, new String[]{"عادي", "هادئ", "بدون"}, Prefs.maybeMode(this),
                new Widgets.IntChange() {
                    @Override
                    public void on(int v) {
                        Prefs.setMaybeMode(SettingsActivity.this, v);
                    }
                }));
        addStack(c, "التحقق من المواقع المحتملة (فيه كاميرا؟)", Widgets.segmented(this, new String[]{"أبد", "مرة وحدة لكل موقع", "كل مرة"},
                Prefs.askMode(this), new Widgets.IntChange() {
                    @Override
                    public void on(int v) {
                        Prefs.setAskMode(SettingsActivity.this, v);
                    }
                }));
        int rc = Prefs.recheckDays(this);
        int sel = 0;
        for (int i = 0; i < RECHECK.length; i++) if (RECHECK[i] == rc) sel = i;
        addStack(c, "«لازالت الكاميرا موجودة؟» للمتنقلة، كل", Widgets.segmented(this, new String[]{"أسبوع", "أسبوعين", "شهر", "3 شهور", "أبد"},
                sel, new Widgets.IntChange() {
                    @Override
                    public void on(int v) {
                        Prefs.setRecheckDays(SettingsActivity.this, RECHECK[v]);
                    }
                }));

        section(c, "إذا راح GPS");
        addRow(c, "نبهني إن التنبيهات واقفة", toggle("نبهني إن التنبيهات واقفة", Prefs.silenceNote(this), new Widgets.IntChange() {
            @Override
            public void on(int v) {
                Prefs.setSilenceNote(SettingsActivity.this, v == 1);
                if (v == 0) OverlayHost.quiet();
            }
        }));

        section(c, "حد السرعة في لوحة السرعة");
        addRow(c, "يبقى حد النقطة بعدها", Widgets.stepper(this, 500, 5000, 500, Prefs.limitHold(this), "م", new Widgets.IntChange() {
            @Override
            public void on(int v) {
                Prefs.setLimitHold(SettingsActivity.this, v);
            }
        }));
        addRow(c, "يتغير لحد النقطة الجاية قبلها", Widgets.stepper(this, 500, 5000, 500, Prefs.limitSwitch(this), "م", new Widgets.IntChange() {
            @Override
            public void on(int v) {
                Prefs.setLimitSwitch(SettingsActivity.this, v);
            }
        }));
        TextView hint = U.text(this, "الحد ياخذ من النقاط اللي باتجاه سيرك على نفس الطريق: الكاميرات اللي لها سرعة طريق ونقاط «حد سرعة». وإذا تعارضوا يطلع الأقل.", 13, U.TEXT3, U.W_REGULAR);
        hint.setSingleLine(false);
        c.addView(hint, U.m(U.matchWrap(), 2, 4, 2, 0));
        return c;
    }

    private final TextView[] soundLabels = new TextView[Site.CAM_TYPES];

    private final Runnable refreshSounds = new Runnable() {
        @Override
        public void run() {
            for (int t = 0; t < soundLabels.length; t++) {
                if (soundLabels[t] != null) soundLabels[t].setText(SoundPick.describe(SettingsActivity.this, t));
            }
        }
    };

    private void section(LinearLayout c, String title) {
        TextView t = U.text(this, title, 14, U.TEXT3, U.W_MEDIUM);
        c.addView(t, U.m(U.matchWrap(), 2, 10, 2, 6));
    }

    /** A label with its control under it, for controls too wide to sit beside the label. */
    private void addStack(LinearLayout col, String text, View control) {
        LinearLayout r = U.col(this);
        r.setBackground(U.box(0xFF0F0F0F, 0, 12));
        r.setPadding(U.u(11), U.u(8), U.u(11), U.u(9));
        r.addView(label(text), U.matchWrap());
        r.addView(control, U.m(U.wrap(), 0, 7, 0, 0));
        col.addView(r, rowLp());
    }

    // ---------------------------------------------------------------- bubble and sign

    private LinearLayout bubble() {
        LinearLayout c = U.col(this);
        addRow(c, "التنبيه فوق التطبيقات", Widgets.segmented(this, new String[]{"الفقاعة", "لوحة السرعة بس"}, Prefs.alertStyle(this),
                new Widgets.IntChange() {
                    @Override
                    public void on(int v) {
                        Prefs.setAlertStyle(SettingsActivity.this, v);
                        OverlayHost s = OverlayHost.instance;
                        if (s != null) s.rebuild();
                    }
                }));
        addRow(c, "شكل الفقاعة", Widgets.segmented(this, new String[]{"حلقة", "شريط", "لوحة"}, Prefs.shape(this), new Widgets.IntChange() {
            @Override
            public void on(int v) {
                Prefs.setShape(SettingsActivity.this, v);
                preview();
            }
        }));
        addRow(c, "حجم الفقاعة", Widgets.segmented(this, new String[]{"صغير", "وسط", "كبير"}, Prefs.size(this), new Widgets.IntChange() {
            @Override
            public void on(int v) {
                Prefs.setSize(SettingsActivity.this, v);
                preview();
            }
        }));
        addStack(c, "في الشاشة الرئيسية", Widgets.segmented(this, new String[]{"الكرت والفقاعة", "الكرت بس", "الفقاعة بس"},
                Prefs.homeMode(this), new Widgets.IntChange() {
                    @Override
                    public void on(int v) {
                        Prefs.setHomeMode(SettingsActivity.this, v);
                        Shared.sendHomeMode(SettingsActivity.this);
                    }
                }));
        LinearLayout tryRow = rowBox();
        tryRow.addView(label("شوف الفقاعة"), new LinearLayout.LayoutParams(0, WRAP, 1f));
        tryRow.addView(Screen.button(this, -1, "جرّبها", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                preview();
            }
        }), U.lp(WRAP, U.u(32)));
        c.addView(tryRow, rowLp());
        addRow(c, "لوحة السرعة", toggle("لوحة السرعة", Prefs.signOn(this), new Widgets.IntChange() {
            @Override
            public void on(int v) {
                Prefs.setSignOn(SettingsActivity.this, v == 1);
            }
        }));
        addRow(c, "وين تطلع اللوحة", Widgets.segmented(this, new String[]{"فوق كل التطبيقات", "الرئيسية بس"}, Prefs.signScope(this),
                new Widgets.IntChange() {
                    @Override
                    public void on(int v) {
                        Prefs.setSignScope(SettingsActivity.this, v);
                    }
                }));
        addRow(c, "صفارة تجاوز حد الطريق", toggle("صفارة تجاوز حد الطريق", Prefs.overBeep(this), new Widgets.IntChange() {
            @Override
            public void on(int v) {
                Prefs.setOverBeep(SettingsActivity.this, v == 1);
            }
        }));
        LinearLayout snd = rowBox();
        snd.addView(label("الأصوات"), new LinearLayout.LayoutParams(0, WRAP, 1f));
        snd.addView(Screen.button(this, -1, "جرّب", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Core.get(SettingsActivity.this).testSound();
            }
        }), U.lp(WRAP, U.u(32)));
        snd.addView(toggle("الأصوات", Prefs.sounds(this), new Widgets.IntChange() {
            @Override
            public void on(int v) {
                Prefs.setSounds(SettingsActivity.this, v == 1);
            }
        }), U.m(U.wrap(), 8, 0, 0, 0));
        c.addView(snd, rowLp());
        TextView hint = U.text(this, "تقدر تسحب الفقاعة واللوحة لأي مكان في الشاشة. ضغطة على الفقاعة تسكّت التنبيه الحالي، وضغطة طويلة عليها تعني «هالكاميرا مو على طريقي»: ما تنبهك منها مرة ثانية على نفس الطريق.", 13, U.TEXT3, U.W_REGULAR);
        hint.setSingleLine(false);
        c.addView(hint, U.m(U.matchWrap(), 2, 6, 2, 0));
        lastAlert = U.text(this, "", 13.5f, U.TEXT2, U.W_REGULAR);
        lastAlert.setSingleLine(false);
        lastAlert.setLineSpacing(0, 1.2f);
        c.addView(lastAlert, U.m(U.matchWrap(), 2, 10, 2, 0));
        return c;
    }

    private void preview() {
        OverlayHost s = OverlayHost.instance;
        if (s != null) s.preview();
        else Screen.toast(this, "اسمح بـ«الظهور فوق التطبيقات» من خطوات التشغيل عشان تطلع الفقاعة");
    }

    // ---------------------------------------------------------------- data

    private LinearLayout data() {
        LinearLayout c = U.col(this);
        LinearLayout r1 = rowBox();
        r1.addView(label("ملف المواقع"), new LinearLayout.LayoutParams(0, WRAP, 1f));
        sitesCount = U.text(this, "", 13, U.TEXT3, U.W_REGULAR);
        r1.addView(sitesCount, U.m(U.wrap(), 0, 0, 8, 0));
        r1.addView(Screen.button(this, -1, "استيراد", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Import.pick(SettingsActivity.this);
            }
        }), U.lp(WRAP, U.u(32)));
        c.addView(r1, rowLp());

        LinearLayout r2 = rowBox();
        r2.addView(label("المواقع المؤكدة"), new LinearLayout.LayoutParams(0, WRAP, 1f));
        confirmedCount = U.text(this, "", 13, U.TEXT3, U.W_REGULAR);
        r2.addView(confirmedCount, U.m(U.wrap(), 0, 0, 8, 0));
        r2.addView(Screen.button(this, -1, "استيراد", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Import.pick(SettingsActivity.this);
            }
        }), U.lp(WRAP, U.u(32)));
        c.addView(r2, rowLp());

        Core core = Core.get(this);
        LinearLayout r3 = rowBox();
        r3.addView(label("خريطة منطقة حائل"), new LinearLayout.LayoutParams(0, WRAP, 1f));
        boolean ok = core.roads() != null;
        r3.addView(U.text(this, ok ? "محمّلة" : core.roadsReady() ? "غير موجودة" : "تتجهز...", 13, ok ? U.GOOD : U.TEXT3, U.W_REGULAR), U.wrap());
        c.addView(r3, rowLp());

        LinearLayout r4 = rowBox();
        r4.addView(label("نسخة احتياطية"), new LinearLayout.LayoutParams(0, WRAP, 1f));
        r4.addView(Screen.button(this, -1, "تصدير", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Import.export(SettingsActivity.this);
            }
        }), U.lp(WRAP, U.u(32)));
        c.addView(r4, rowLp());

        LinearLayout r5 = rowBox();
        r5.addView(label("خطوات التشغيل"), new LinearLayout.LayoutParams(0, WRAP, 1f));
        r5.addView(Screen.button(this, -1, "افتح", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(SettingsActivity.this, SetupActivity.class));
            }
        }), U.lp(WRAP, U.u(32)));
        c.addView(r5, rowLp());

        LinearLayout r6 = rowBox();
        r6.addView(label("حذف كل المواقع"), new LinearLayout.LayoutParams(0, WRAP, 1f));
        r6.addView(Screen.button(this, -1, "حذف", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Screen.confirm(SettingsActivity.this, "حذف كل المواقع", "تحذف كل المواقع والتأكيدات؟ خذ نسخة احتياطية قبل إذا تحتاجها.", "حذف", new Runnable() {
                    @Override
                    public void run() {
                        Core.get(SettingsActivity.this).store.deleteAll();
                    }
                });
            }
        }), U.lp(WRAP, U.u(32)));
        c.addView(r6, rowLp());

        addRow(c, "حفظ مسار دقيقة وقت التنبيه الغلط", toggle("حفظ مسار دقيقة وقت التنبيه الغلط", Prefs.saveTracks(this), new Widgets.IntChange() {
            @Override
            public void on(int v) {
                Prefs.setSaveTracks(SettingsActivity.this, v == 1);
                if (v == 0) Core.get(SettingsActivity.this).forgetTracks();
            }
        }));
        TextView trackNote = U.text(this, "إذا غلط تنبيه أو ضغطت «صار شي الحين»، يحفظ وين كنت بالضبط قبلها وبعدها. يبقى في المسجل، وما يطلع إلا في التقرير اللي تصدّره أنت. "
                + "إذا طفّيته ينحذف المحفوظ.", 13, U.TEXT3, U.W_REGULAR);
        trackNote.setSingleLine(false);
        c.addView(trackNote, U.m(U.matchWrap(), 2, 0, 2, 6));

        TextView note = U.text(this, "شيت «المؤكدة» يتقرأ من نفس الملف أو من ملف لحاله: أرقام المواقع بس، ومعها التاريخ إذا تبي.", 13, U.TEXT3, U.W_REGULAR);
        note.setSingleLine(false);
        c.addView(note, U.m(U.matchWrap(), 2, 6, 2, 0));
        return c;
    }
}
