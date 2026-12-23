package com.carunit.check;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.carunit.shared.Crash;
import com.carunit.shared.Health;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int TAB_SUMMARY = 0;
    private static final int TAB_APPS = 1;
    private static final int TAB_SETTINGS = 2;
    private static final int TAB_REBOOTS = 3;
    private static final int TAB_TESTS = 4;
    private static final int TAB_REPORT = 5;
    private static final String[] TAB_NAMES = {"الملخص", "التطبيقات", "الإعدادات", "الانطفاء", "الاختبارات", "التقرير"};
    private static final String[] FILTERS = {"تحتاج انتباه", "تبدأ مع التشغيل", "تشتغل بالخلفية", "ما تستخدمها", "الكل"};
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final TextView[] tabs = new TextView[TAB_NAMES.length];

    private FrameLayout content;
    private TextView scanBtn;
    private TextView subtitle;
    private int tab = TAB_SUMMARY;
    private int appFilter = 0;

    private Model.ScanResult result;
    private boolean scanning;
    private boolean testRunning;
    private String lastTestLine;
    /** The last crash, shown until it is cleared. */
    private String crash;

    @Override
    protected void onCreate(Bundle state) {
        setTheme(android.R.style.Theme_Material_NoActionBar);
        super.onCreate(state);
        crash = Crash.take(this);
        Crash.watch(this);
        Ui.init(this);
        Window w = getWindow();
        w.setStatusBarColor(Ui.BG);
        w.setNavigationBarColor(Ui.BG);
        w.getDecorView().setBackgroundColor(Ui.BG);
        buildShell();
        showTab(TAB_SUMMARY);
        startScan();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Coming back from the usage-access screen: scan again with the new permission.
        if (result != null && !scanning && !testRunning && !result.usageAccess && Scanner.hasUsageAccess(this)) {
            startScan();
        }
    }

    @Override
    protected void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }

    // ---------------------------------------------------------------- shell

    private void buildShell() {
        LinearLayout root = Ui.col(this);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setBackgroundColor(Ui.BG);
        root.setPadding(Ui.u(22), Ui.u(12), Ui.u(22), Ui.u(10));

        LinearLayout header = Ui.row(this);
        header.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout titles = Ui.col(this);
        titles.addView(Ui.text(this, "فحص المسجل", 26, Ui.TEXT, Ui.W_BOLD), Ui.wrap());
        subtitle = Ui.text(this, "جاري التجهيز…", 14, Ui.TEXT3, Ui.W_REGULAR);
        subtitle.setSingleLine(true);
        subtitle.setEllipsize(TextUtils.TruncateAt.END);
        titles.addView(subtitle, Ui.wrap());
        header.addView(titles, Ui.margins(Ui.lp(Ui.u(250), WRAP), 0, 0, 12, 0));

        LinearLayout tabRow = Ui.row(this);
        tabRow.setGravity(Gravity.CENTER);
        for (int i = 0; i < TAB_NAMES.length; i++) {
            final int idx = i;
            TextView t = Ui.text(this, TAB_NAMES[i], 18, Ui.TEXT2, Ui.W_MEDIUM);
            t.setGravity(Gravity.CENTER);
            t.setSingleLine(true);
            t.setPadding(Ui.u(15), 0, Ui.u(15), 0);
            t.setClickable(true);
            t.setFocusable(true);
            t.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (testRunning) {
                        toast("انتظر لين يخلص الاختبار");
                        return;
                    }
                    showTab(idx);
                }
            });
            tabs[i] = t;
            tabRow.addView(t, Ui.margins(Ui.lp(WRAP, Ui.u(50)), 4, 0, 4, 0));
        }
        header.addView(tabRow, Ui.weight(1f));

        scanBtn = Ui.button(this, "افحص الآن", true, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startScan();
            }
        });
        header.addView(scanBtn, Ui.margins(Ui.lp(WRAP, Ui.u(52)), 12, 0, 0, 0));

        root.addView(header, Ui.matchWrap());
        root.addView(Ui.hline(this), Ui.margins(Ui.lp(MATCH, Ui.line()), 0, 10, 0, 0));

        content = new FrameLayout(this);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(MATCH, 0, 1f);
        clp.topMargin = Ui.u(12);
        root.addView(content, clp);
        setContentView(root);
    }

    private void showTab(int i) {
        tab = i;
        for (int k = 0; k < tabs.length; k++) {
            boolean sel = k == i;
            tabs[k].setTextColor(sel ? Ui.TEXT : Ui.TEXT2);
            tabs[k].setBackground(sel ? Ui.box(Ui.SURFACE2, Ui.ACCENT, 25) : Ui.pressable(Ui.BG, 0, 25));
        }
        content.removeAllViews();
        View page;
        try {
            switch (i) {
                case TAB_APPS: page = appsPage(); break;
                case TAB_SETTINGS: page = settingsPage(); break;
                case TAB_REBOOTS: page = rebootsPage(); break;
                case TAB_TESTS: page = testsPage(); break;
                case TAB_REPORT: page = reportPage(); break;
                default: page = summaryPage(); break;
            }
        } catch (Throwable t) {
            page = errorView(t);
        }
        content.addView(page, new FrameLayout.LayoutParams(MATCH, MATCH));
    }

    private ScrollView scroll(View inner) {
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(true);
        sv.addView(inner, new FrameLayout.LayoutParams(MATCH, WRAP));
        return sv;
    }

    // ---------------------------------------------------------------- summary

    private View summaryPage() {
        LinearLayout col = Ui.col(this);
        addCrashCard(col);
        if (result == null) {
            col.addView(loadingCard(), Ui.matchWrap());
            return scroll(col);
        }
        Model.ScanResult r = result;
        if (!r.usageAccess) col.addView(usageBanner(), Ui.margins(Ui.matchWrap(), 0, 0, 0, 12));

        LinearLayout top = Ui.row(this);

        LinearLayout sc = Ui.card(this);
        sc.setGravity(Gravity.CENTER);
        ScoreView sv = new ScoreView(this);
        sv.set(r.score, ScoreView.labelFor(r.score));
        sc.addView(sv, Ui.lp(Ui.u(180), Ui.u(180)));
        TextView when = Ui.text(this, "التقييم العام", 15, Ui.TEXT3, Ui.W_REGULAR);
        when.setGravity(Gravity.CENTER);
        sc.addView(when, Ui.margins(Ui.matchWrap(), 0, 4, 0, 0));
        top.addView(sc, Ui.lp(Ui.u(250), MATCH));

        LinearLayout grid = Ui.col(this);
        List<Model.Metric> ms = metrics(r);
        for (int rowI = 0; rowI * 4 < ms.size(); rowI++) {
            LinearLayout row = Ui.row(this);
            for (int k = 0; k < 4; k++) {
                int idx = rowI * 4 + k;
                if (idx >= ms.size()) {
                    row.addView(new View(this), Ui.margins(Ui.weight(1f), 6, 0, 6, 0));
                    continue;
                }
                row.addView(metricCard(ms.get(idx)), Ui.margins(Ui.weight(1f), k == 0 ? 0 : 6, 0, k == 3 ? 0 : 6, 0));
            }
            grid.addView(row, Ui.margins(Ui.matchWrap(), 0, rowI == 0 ? 0 : 12, 0, 0));
        }
        top.addView(grid, Ui.margins(Ui.weight(1f), 14, 0, 0, 0));
        col.addView(top, Ui.matchWrap());

        col.addView(Ui.section(this, "أهم الخطوات"), Ui.matchWrap());
        int n = 1;
        for (Model.Rec rec : r.recs) {
            col.addView(recRow(n++, rec), Ui.margins(Ui.matchWrap(), 0, 0, 0, 10));
        }
        return scroll(col);
    }

    private List<Model.Metric> metrics(Model.ScanResult r) {
        List<Model.Metric> m = new ArrayList<>();
        if (r.ramTotal > 0) {
            int pct = (int) Math.round(100.0 * r.ramAvail / r.ramTotal);
            int lv = r.ramLow || pct < 12 ? Model.BAD : pct < 22 ? Model.WARN : Model.OK;
            m.add(new Model.Metric("الذاكرة المتاحة", Ui.bytes(r.ramAvail), pct + "% من " + Ui.bytes(r.ramTotal), lv));
        } else {
            m.add(new Model.Metric("الذاكرة المتاحة", "—", "غير متاحة", Model.INFO));
        }

        if (r.storTotal > 0) {
            double f = (double) r.storFree / r.storTotal;
            int lv = f < 0.08 ? Model.BAD : f < 0.15 ? Model.WARN : Model.OK;
            m.add(new Model.Metric("المساحة الفاضية", Ui.bytes(r.storFree), "من " + Ui.bytes(r.storTotal), lv));
        } else {
            m.add(new Model.Metric("المساحة الفاضية", "—", "غير متاحة", Model.INFO));
        }

        if (!Float.isNaN(r.maxTemp)) {
            int lv = r.maxTemp >= 80 ? Model.BAD : r.maxTemp >= 70 ? Model.WARN : Model.OK;
            String note = lv == Model.OK ? "طبيعية" : lv == Model.WARN ? "مرتفعة" : "عالية جداً";
            m.add(new Model.Metric("أعلى حرارة", Ui.num("%.0f°", r.maxTemp), note, lv));
        } else {
            m.add(new Model.Metric("أعلى حرارة", "—", "الجهاز ما يسمح بقراءتها", Model.INFO));
        }

        if (r.rebootsKnown) {
            m.add(new Model.Metric("طفى وأنت تسوق", r.rebootsDriving == 0 ? "ما صار" : times(r.rebootsDriving),
                    "آخر أسبوع", r.rebootsDriving == 0 ? Model.OK : Model.BAD));
        }

        String cpuNote = r.cores + " أنوية" + (r.cpuMaxHz > 0 ? Ui.num(" • %.1f GHz", r.cpuMaxHz / 1e9) : "");
        if (!r.cpuReadable) {
            m.add(new Model.Metric("المعالج", "—", cpuNote, Model.INFO));
        } else {
            m.add(new Model.Metric("المعالج", r.throttled ? "مقيّد" : "طبيعي", cpuNote, r.throttled ? Model.WARN : Model.OK));
        }

        long days = r.uptimeMs / Scanner.DAY;
        long hours = r.uptimeMs / Scanner.HOUR;
        String up = days > 0 ? days + " يوم" : hours > 0 ? hours + " ساعة" : (r.uptimeMs / Scanner.MIN) + " دقيقة";
        int ulv = r.uptimeMs > 7 * Scanner.DAY ? Model.BAD : r.uptimeMs > 3 * Scanner.DAY ? Model.WARN : Model.OK;
        m.add(new Model.Metric("من آخر إعادة تشغيل", up, ulv == Model.OK ? "ممتاز" : "سوّ إعادة تشغيل", ulv));

        if (r.usageAccess) {
            int heavy = r.appsBad + r.appsWarn;
            String note = r.appsBad > 0 ? r.appsBad + " ينصح بتعطيلها" : heavy > 0 ? "راقبها" : "ما فيه";
            int lv = r.appsBad > 0 ? Model.BAD : heavy > 0 ? Model.WARN : Model.OK;
            m.add(new Model.Metric("تطبيقات تثقله", String.valueOf(heavy), note, lv));
        } else {
            m.add(new Model.Metric("تطبيقات تثقله", "؟", "تحتاج صلاحية الاستخدام", Model.INFO));
        }

        m.add(new Model.Metric("تبدأ مع التشغيل", String.valueOf(r.bootCount), "غير تطبيقات النظام", r.bootCount > 6 ? Model.WARN : Model.OK));
        String setNote = r.settingsIssues == 0 ? "ممتاز" : "شوف صفحة الإعدادات";
        m.add(new Model.Metric("إعدادات تحتاج تعديل", String.valueOf(r.settingsIssues), setNote, r.settingsIssues > 0 ? Model.WARN : Model.OK));
        return m;
    }

    private View metricCard(Model.Metric m) {
        LinearLayout c = Ui.card(this);
        c.setPadding(Ui.u(16), Ui.u(14), Ui.u(16), Ui.u(14));
        LinearLayout head = Ui.row(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(Ui.dot(this, Ui.levelColor(m.level), 10));
        TextView l = Ui.text(this, m.label, 15, Ui.TEXT3, Ui.W_REGULAR);
        l.setSingleLine(true);
        l.setEllipsize(TextUtils.TruncateAt.END);
        head.addView(l, Ui.margins(Ui.weight(1f), 8, 0, 0, 0));
        c.addView(head, Ui.matchWrap());

        TextView v = Ui.text(this, m.value, 26, Ui.TEXT, Ui.W_BOLD);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        c.addView(v, Ui.margins(Ui.matchWrap(), 0, 6, 0, 0));

        int noteColor = m.level == Model.BAD ? Ui.BAD : m.level == Model.WARN ? Ui.WARN : Ui.TEXT3;
        TextView note = Ui.text(this, m.note, 14, noteColor, Ui.W_REGULAR);
        note.setSingleLine(true);
        note.setEllipsize(TextUtils.TruncateAt.END);
        c.addView(note, Ui.margins(Ui.matchWrap(), 0, 2, 0, 0));
        return c;
    }

    private View recRow(int n, final Model.Rec rec) {
        LinearLayout row = Ui.row(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Ui.box(Ui.SURFACE, Ui.BORDER, 18));
        row.setPadding(Ui.u(18), Ui.u(14), Ui.u(18), Ui.u(14));

        TextView num = Ui.text(this, String.valueOf(n), 18, 0xFF111111, Ui.W_BOLD);
        num.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(Ui.levelColor(rec.level));
        num.setBackground(g);
        row.addView(num, Ui.margins(Ui.lp(Ui.u(38), Ui.u(38)), 0, 0, 16, 0));

        LinearLayout t = Ui.col(this);
        t.addView(Ui.text(this, rec.title, 19, Ui.TEXT, Ui.W_BOLD), Ui.matchWrap());
        t.addView(Ui.text(this, rec.detail, 16, Ui.TEXT2, Ui.W_REGULAR), Ui.margins(Ui.matchWrap(), 0, 4, 0, 0));
        row.addView(t, Ui.weight(1f));

        if (rec.go == Model.GO_APPS) {
            String label = rec.actionLabel != null ? rec.actionLabel : "عرض التطبيقات";
            row.addView(Ui.button(this, label, false, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    appFilter = 0;
                    showTab(TAB_APPS);
                }
            }), Ui.margins(Ui.lp(WRAP, Ui.u(50)), 16, 0, 0, 0));
        } else if (rec.go == Model.GO_REBOOTS) {
            row.addView(Ui.button(this, "التفاصيل", false, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    showTab(TAB_REBOOTS);
                }
            }), Ui.margins(Ui.lp(WRAP, Ui.u(50)), 16, 0, 0, 0));
        } else if (rec.action != null) {
            String label = rec.actionLabel != null ? rec.actionLabel : "افتح";
            row.addView(Ui.button(this, label, false, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    open(rec.action);
                }
            }), Ui.margins(Ui.lp(WRAP, Ui.u(50)), 16, 0, 0, 0));
        }
        return row;
    }

    private View usageBanner() {
        LinearLayout row = Ui.row(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Ui.box(0xFF1E160A, Ui.WARN, 18));
        row.setPadding(Ui.u(20), Ui.u(14), Ui.u(20), Ui.u(14));
        LinearLayout t = Ui.col(this);
        t.addView(Ui.text(this, "فعّل «الوصول لبيانات الاستخدام»", 19, Ui.TEXT, Ui.W_BOLD), Ui.matchWrap());
        t.addView(Ui.text(this, "عشان أعرف وش يشتغل بالخلفية ووش ما تستخدمه. اختر «فحص المسجل» من القائمة وفعّله، وبعدها ارجع هنا والفحص يتعاد لحاله.", 16, Ui.TEXT2, Ui.W_REGULAR), Ui.margins(Ui.matchWrap(), 0, 4, 0, 0));
        row.addView(t, Ui.weight(1f));
        row.addView(Ui.button(this, "فتح الإعداد", true, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openUsageAccess();
            }
        }), Ui.margins(Ui.lp(WRAP, Ui.u(50)), 16, 0, 0, 0));
        return row;
    }

    private void addCrashCard(LinearLayout col) {
        if (crash == null) return;
        LinearLayout c = Ui.card(this);
        c.setBackground(Ui.box(0xFF1F0E0A, Ui.BAD, 18));
        c.addView(Ui.text(this, "صار خطأ في المرة اللي قبل", 19, Ui.TEXT, Ui.W_BOLD), Ui.matchWrap());
        c.addView(Ui.text(this, "هذي تفاصيله. صوّرها إذا تبي تبلّغ عنه، وبعدها امسحها.", 16, Ui.TEXT2, Ui.W_REGULAR), Ui.margins(Ui.matchWrap(), 0, 4, 0, 6));
        TextView tr = Ui.text(this, crash, 13, Ui.TEXT2, Ui.W_REGULAR);
        tr.setTextIsSelectable(true);
        tr.setTextDirection(View.TEXT_DIRECTION_LTR);
        tr.setMaxLines(16);
        c.addView(tr, Ui.matchWrap());
        c.addView(Ui.button(this, "مسح", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                crash = null;
                showTab(tab);
            }
        }), Ui.margins(Ui.lp(WRAP, Ui.u(48)), 0, 10, 0, 0));
        col.addView(c, Ui.margins(Ui.matchWrap(), 0, 0, 0, 12));
    }

    private View loadingCard() {
        LinearLayout c = Ui.card(this);
        c.setGravity(Gravity.CENTER);
        c.setPadding(Ui.u(22), Ui.u(40), Ui.u(22), Ui.u(40));
        if (scanning) {
            ProgressBar pb = new ProgressBar(this);
            pb.setIndeterminateTintList(ColorStateList.valueOf(Ui.ACCENT));
            c.addView(pb, Ui.lp(Ui.u(56), Ui.u(56)));
        }
        TextView t = Ui.text(this, scanning ? "جاري الفحص… ياخذ ثواني" : "اضغط «افحص الآن»", 20, Ui.TEXT, Ui.W_MEDIUM);
        t.setGravity(Gravity.CENTER);
        c.addView(t, Ui.margins(Ui.matchWrap(), 0, 14, 0, 0));
        return c;
    }

    private View errorView(Throwable t) {
        LinearLayout c = Ui.card(this);
        c.addView(Ui.text(this, "تعذّر عرض الصفحة", 20, Ui.TEXT, Ui.W_BOLD), Ui.matchWrap());
        TextView d = Ui.text(this, String.valueOf(t), 14, Ui.TEXT2, Ui.W_REGULAR);
        d.setTextDirection(View.TEXT_DIRECTION_LTR);
        d.setTextIsSelectable(true);
        c.addView(d, Ui.margins(Ui.matchWrap(), 0, 8, 0, 0));
        return scroll(c);
    }

    // ---------------------------------------------------------------- apps

    private View appsPage() {
        LinearLayout col = Ui.col(this);
        if (result == null) {
            col.addView(loadingCard(), Ui.matchWrap());
            return col;
        }
        Model.ScanResult r = result;
        if (!r.usageAccess) col.addView(usageBanner(), Ui.margins(Ui.matchWrap(), 0, 0, 0, 10));

        LinearLayout chips = Ui.row(this);
        int[] counts = new int[FILTERS.length];
        for (int i = 0; i < FILTERS.length; i++) counts[i] = filtered(r, i).size();
        for (int i = 0; i < FILTERS.length; i++) {
            final int idx = i;
            boolean sel = i == appFilter;
            TextView chip = Ui.text(this, FILTERS[i] + " (" + counts[i] + ")", 16, sel ? 0xFF111111 : Ui.TEXT2, Ui.W_MEDIUM);
            chip.setGravity(Gravity.CENTER);
            chip.setSingleLine(true);
            chip.setPadding(Ui.u(18), 0, Ui.u(18), 0);
            chip.setBackground(sel ? Ui.box(Ui.ACCENT, 0, 22) : Ui.pressable(Ui.SURFACE, Ui.BORDER, 22));
            chip.setClickable(true);
            chip.setFocusable(true);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    appFilter = idx;
                    showTab(TAB_APPS);
                }
            });
            chips.addView(chip, Ui.margins(Ui.lp(WRAP, Ui.u(46)), 0, 0, 10, 0));
        }
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(chips);
        col.addView(hs, Ui.margins(Ui.matchWrap(), 0, 0, 0, 12));

        List<Model.AppItem> items = filtered(r, appFilter);
        if (items.isEmpty()) {
            TextView empty = Ui.text(this, emptyText(r, appFilter), 18, Ui.TEXT2, Ui.W_REGULAR);
            empty.setPadding(0, Ui.u(24), 0, 0);
            col.addView(empty, Ui.matchWrap());
            return col;
        }
        ListView lv = new ListView(this);
        lv.setDivider(null);
        lv.setDividerHeight(0);
        lv.setSelector(new ColorDrawable(Color.TRANSPARENT));
        lv.setCacheColorHint(Color.TRANSPARENT);
        lv.setAdapter(new AppsAdapter(this, items, new AppsAdapter.OnOpen() {
            @Override
            public void open(Model.AppItem item) {
                openApp(item);
            }
        }));
        col.addView(lv, new LinearLayout.LayoutParams(MATCH, 0, 1f));
        return col;
    }

    private List<Model.AppItem> filtered(Model.ScanResult r, int f) {
        List<Model.AppItem> out = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (Model.AppItem it : r.apps) {
            boolean normal = !it.critical && !it.favorite && it.enabled;
            switch (f) {
                case 0:
                    if (normal && (it.level == Model.BAD || it.level == Model.WARN)) out.add(it);
                    break;
                case 1:
                    if (normal && it.boot) out.add(it);
                    break;
                case 2:
                    if (it.enabled && it.bgServiceMs24h > 5 * Scanner.MIN) out.add(it);
                    break;
                case 3:
                    if (r.usageAccess && normal && it.launchable
                            && (it.lastUsed <= 0 || now - it.lastUsed > 30L * Scanner.DAY)) out.add(it);
                    break;
                default:
                    out.add(it);
                    break;
            }
        }
        if (f == 2) {
            Collections.sort(out, new Comparator<Model.AppItem>() {
                @Override
                public int compare(Model.AppItem a, Model.AppItem b) {
                    return Long.compare(b.bgServiceMs24h, a.bgServiceMs24h);
                }
            });
        }
        return out;
    }

    private String emptyText(Model.ScanResult r, int f) {
        boolean needs = !r.usageAccess && f != 1 && f != 4;
        if (needs) return "فعّل «الوصول لبيانات الاستخدام» عشان تظهر النتائج هنا.";
        switch (f) {
            case 0: return "ممتاز — ما فيه تطبيقات تحتاج انتباه.";
            case 1: return "ما فيه تطبيقات (غير النظام) تبدأ مع التشغيل.";
            case 2: return "ما فيه تطبيقات اشتغلت بالخلفية آخر ٢٤ ساعة.";
            case 3: return "كل تطبيقاتك مستخدمة آخر ٣٠ يوم.";
            default: return "ما فيه تطبيقات.";
        }
    }

    private void openApp(final Model.AppItem it) {
        if (!it.critical) {
            open(Scanner.appDetails(it.pkg));
            return;
        }
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("تطبيق من النظام أو السيارة")
                .setMessage("«" + it.label + "» جزء من النظام أو من تطبيقات السيارة. تعطيله ممكن يوقف شي مهم مثل البلوتوث أو الكاميرا. تبي تفتح صفحته للاطلاع بس؟")
                .setPositiveButton("فتح الصفحة", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        open(Scanner.appDetails(it.pkg));
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    // ---------------------------------------------------------------- settings

    private View settingsPage() {
        LinearLayout col = Ui.col(this);
        if (result == null) {
            col.addView(loadingCard(), Ui.matchWrap());
            return scroll(col);
        }
        Model.ScanResult r = result;
        for (Model.Check ch : r.checks) col.addView(checkRow(ch), Ui.margins(Ui.matchWrap(), 0, 0, 0, 10));

        col.addView(Ui.section(this, "تفاصيل الجهاز"), Ui.matchWrap());
        LinearLayout info = Ui.card(this);
        infoLine(info, "الجهاز", r.deviceLine);
        infoLine(info, "النظام", r.androidLine);
        infoLine(info, "الإصدار", r.buildLine);
        infoLine(info, "الحرارة", r.temps.isEmpty() ? "غير متاحة" : Scanner.join(r.temps));
        String cpu = r.cores + " أنوية";
        if (r.cpuMaxHz > 0) cpu += Ui.num(" • أقصى سرعة %.2f GHz", r.cpuMaxHz / 1e9);
        if (r.load1 >= 0) cpu += Ui.num(" • الحمل %.2f / %.2f / %.2f", r.load1, r.load5, r.load15);
        infoLine(info, "المعالج", cpu);
        int sys = 0;
        int user = 0;
        int off = 0;
        for (Model.AppItem it : r.apps) {
            if (!it.enabled) off++;
            else if (it.system) sys++;
            else user++;
        }
        infoLine(info, "التطبيقات", "النظام " + sys + " • تطبيقاتك " + user + " • معطّلة " + off);
        col.addView(info, Ui.margins(Ui.matchWrap(), 0, 0, 0, 10));
        return scroll(col);
    }

    private void infoLine(LinearLayout parent, String label, String value) {
        LinearLayout row = Ui.row(this);
        TextView l = Ui.text(this, label, 16, Ui.TEXT3, Ui.W_REGULAR);
        row.addView(l, Ui.lp(Ui.u(130), WRAP));
        TextView v = Ui.text(this, value == null ? "" : value, 16, Ui.TEXT, Ui.W_REGULAR);
        v.setTextIsSelectable(true);
        row.addView(v, Ui.weight(1f));
        parent.addView(row, Ui.margins(Ui.matchWrap(), 0, 4, 0, 4));
    }

    private View checkRow(final Model.Check ch) {
        LinearLayout row = Ui.row(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Ui.box(Ui.SURFACE, Ui.BORDER, 18));
        row.setPadding(Ui.u(18), Ui.u(14), Ui.u(18), Ui.u(14));
        View dot = Ui.dot(this, Ui.levelColor(ch.level), 14);
        row.addView(dot, Ui.margins(Ui.lp(Ui.u(14), Ui.u(14)), 0, 0, 16, 0));
        LinearLayout t = Ui.col(this);
        t.addView(Ui.text(this, ch.title, 19, Ui.TEXT, Ui.W_BOLD), Ui.matchWrap());
        t.addView(Ui.text(this, ch.detail, 16, Ui.TEXT2, Ui.W_REGULAR), Ui.margins(Ui.matchWrap(), 0, 4, 0, 0));
        row.addView(t, Ui.weight(1f));
        if (ch.action != null) {
            String label = ch.actionLabel != null ? ch.actionLabel : "افتح";
            row.addView(Ui.button(this, label, false, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    open(ch.action);
                }
            }), Ui.margins(Ui.lp(WRAP, Ui.u(50)), 16, 0, 0, 0));
        }
        return row;
    }

    // ---------------------------------------------------------------- times the unit went off by itself

    private static String times(int n) {
        return n == 1 ? "مرة وحدة" : n == 2 ? "مرتين" : n + (n <= 10 ? " مرات" : " مرة");
    }

    private View rebootsPage() {
        LinearLayout col = Ui.col(this);
        if (result == null) {
            col.addView(loadingCard(), Ui.matchWrap());
            return scroll(col);
        }
        Model.ScanResult r = result;
        LinearLayout head = Ui.card(this);
        String title = !r.rebootsKnown ? "ما قدرت أقرا السجل"
                : r.reboots.isEmpty() ? "ما انطفى من نفسه من يوم بدأ التسجيل"
                : r.rebootsDriving > 0 ? "انطفى وأنت تسوق " + times(r.rebootsDriving) + " آخر أسبوع"
                : "ما انطفى وأنت تسوق آخر أسبوع";
        head.addView(Ui.text(this, title, 22, r.rebootsDriving > 0 ? Ui.BAD : Ui.TEXT, Ui.W_BOLD), Ui.matchWrap());
        String about = !r.rebootsKnown
                ? "السجل يكتبه تطبيق الكاميرات (الإصدار 2 وفوق). ثبّته وافتحه مرة، وارجع اضغط «افحص الآن»."
                : "تطبيق الكاميرات يكتب كل كم ثانية إن المسجل شغال، ومعها السرعة والحرارة. إذا اشتغل المسجل من جديد، آخر سطر يقول متى طفى ووش كانت حالته.";
        TextView at = Ui.text(this, about, 16, Ui.TEXT2, Ui.W_REGULAR);
        at.setLineSpacing(0f, 1.15f);
        head.addView(at, Ui.margins(Ui.matchWrap(), 0, 6, 0, 0));
        col.addView(head, Ui.matchWrap());

        if (r.rebootsDriving > 0) {
            col.addView(Ui.section(this, "وش تشيّك"), Ui.matchWrap());
            String[][] steps = {
                    {"الكهرب", "السلك الأصفر (البطارية) والأسود (الأرضي) في فيشة المسجل: لازم يكونون ثابتين. إذا طفى أول ما تدعس مطب، أو طوّل دقايق قبل يرجع، فالاحتمال هنا كبير."},
                    {"الحرارة", "شوف خانة الحرارة تحت. إذا كانت فوق 80° قبل كل مرة، فالتهوية خلف المسجل ضعيفة أو مروحته واقفة."},
                    {"نظام المسجل", "إذا التوصيل سليم والحرارة طبيعية، كلّم البائع يعطيك تحديث للنظام، وأعطه أوقات الانطفاء من هنا."}};
            int n = 1;
            for (String[] s : steps) col.addView(recRow(n++, new Model.Rec(s[0], s[1], Model.WARN, 0, null, null, Model.GO_NONE)), Ui.margins(Ui.matchWrap(), 0, 0, 0, 10));
        }
        if (!r.reboots.isEmpty()) {
            col.addView(Ui.section(this, "المرات (الأحدث فوق)"), Ui.matchWrap());
            LinearLayout card = Ui.card(this);
            for (Health.Reboot x : r.reboots) {
                LinearLayout line = Ui.row(this);
                line.setGravity(Gravity.CENTER_VERTICAL);
                line.addView(Ui.dot(this, x.driving() ? Ui.BAD : Ui.TEXT3, 10));
                line.addView(Ui.text(this, x.text(), 17, Ui.TEXT, Ui.W_REGULAR), Ui.margins(Ui.weight(1f), 12, 0, 0, 0));
                card.addView(line, Ui.margins(Ui.matchWrap(), 0, 5, 0, 5));
            }
            col.addView(card, Ui.matchWrap());
        }
        return scroll(col);
    }

    // ---------------------------------------------------------------- tests

    private View testsPage() {
        LinearLayout col = Ui.col(this);
        LinearLayout row = Ui.row(this);
        row.addView(testCard("اختبار السلاسة",
                "يرسم حركة لمدة ٦ ثواني ويحسب كم إطار انعرض في وقته. سكّر التطبيقات الثانية قبل تبدأ.",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        runSmoothTest();
                    }
                }), Ui.margins(Ui.weight(1f), 0, 0, 8, 0));
        row.addView(testCard("سرعة التخزين",
                "يكتب ملف حجمه ٦٤ ميجا ويقيس سرعة الكتابة، وبعدها يحذفه.",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        runStorageTest();
                    }
                }), Ui.margins(Ui.weight(1f), 8, 0, 0, 0));
        col.addView(row, Ui.matchWrap());

        if (lastTestLine != null) {
            LinearLayout res = Ui.card(this);
            res.setBackground(Ui.box(0xFF15120B, Ui.ACCENT, 18));
            res.addView(Ui.text(this, lastTestLine, 19, Ui.TEXT, Ui.W_BOLD), Ui.matchWrap());
            col.addView(res, Ui.margins(Ui.matchWrap(), 0, 12, 0, 0));
        }

        col.addView(Ui.section(this, "السجل: قارن قبل وبعد"), Ui.matchWrap());
        List<Prefs.Entry> hist = Prefs.history(this);
        if (hist.isEmpty()) {
            col.addView(Ui.text(this, "ما فيه اختبارات للحين. سوّ اختبار الحين، وبعد الفورمات سوّه مرة ثانية وقارن.", 16, Ui.TEXT2, Ui.W_REGULAR), Ui.matchWrap());
        } else {
            LinearLayout card = Ui.card(this);
            for (Prefs.Entry e : hist) {
                StringBuilder sb = new StringBuilder();
                if (e.score >= 0) sb.append(Ui.num("السلاسة %d من 100 • %.0f إطار/ث • تقطيع %.0f%%", e.score, e.fps, e.jank));
                if (e.writeMBs >= 0) {
                    if (sb.length() > 0) sb.append(" • ");
                    sb.append(Ui.num("الكتابة %.0f MB/s", e.writeMBs));
                }
                LinearLayout line = Ui.row(this);
                line.addView(Ui.text(this, Ui.clock(e.time), 16, Ui.TEXT3, Ui.W_REGULAR), Ui.lp(Ui.u(190), WRAP));
                line.addView(Ui.text(this, sb.toString(), 16, Ui.TEXT, Ui.W_REGULAR), Ui.weight(1f));
                card.addView(line, Ui.margins(Ui.matchWrap(), 0, 4, 0, 4));
            }
            col.addView(card, Ui.matchWrap());
        }
        return scroll(col);
    }

    private View testCard(String title, String desc, View.OnClickListener start) {
        LinearLayout c = Ui.card(this);
        c.addView(Ui.text(this, title, 20, Ui.TEXT, Ui.W_BOLD), Ui.matchWrap());
        c.addView(Ui.text(this, desc, 16, Ui.TEXT2, Ui.W_REGULAR), Ui.margins(Ui.matchWrap(), 0, 6, 0, 12));
        c.addView(Ui.button(this, "ابدأ الاختبار", true, start), Ui.lp(WRAP, Ui.u(50)));
        return c;
    }

    private void runSmoothTest() {
        if (scanning) {
            toast("انتظر لين يخلص الفحص");
            return;
        }
        if (testRunning) return;
        testRunning = true;
        content.removeAllViews();
        FrameLayout f = new FrameLayout(this);
        SmoothTestView tv = new SmoothTestView(this);
        f.addView(tv, new FrameLayout.LayoutParams(MATCH, MATCH));
        final TextView overlay = Ui.text(this, "جاري الاختبار…", 20, Ui.TEXT, Ui.W_BOLD);
        overlay.setGravity(Gravity.CENTER);
        overlay.setBackground(Ui.box(0xDD000000, Ui.BORDER, 20));
        overlay.setPadding(Ui.u(24), Ui.u(10), Ui.u(24), Ui.u(10));
        FrameLayout.LayoutParams op = new FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        op.topMargin = Ui.u(10);
        f.addView(overlay, op);
        content.addView(f, new FrameLayout.LayoutParams(MATCH, MATCH));
        tv.start(new SmoothTestView.Listener() {
            @Override
            public void onTick(int secondsLeft) {
                overlay.setText("جاري الاختبار… " + secondsLeft);
            }

            @Override
            public void onDone(SmoothTestView.Result res) {
                testRunning = false;
                Prefs.addHistory(MainActivity.this, System.currentTimeMillis(), res.score, res.fps, res.jankPct, res.worstMs, -1f);
                String verdict = res.score >= 90 ? "ممتازة" : res.score >= 75 ? "جيدة" : res.score >= 55 ? "فيها تقطيع" : "ثقيلة";
                lastTestLine = Ui.num("السلاسة %d من 100 (%s) • %.0f إطار/ث من %.0f • تقطيع %.0f%% • أسوأ تعليقة %.0f ms",
                        res.score, verdict, res.fps, res.refresh, res.jankPct, res.worstMs);
                if (!isFinishing() && !isDestroyed()) showTab(TAB_TESTS);
            }
        });
    }

    private void runStorageTest() {
        if (scanning) {
            toast("انتظر لين يخلص الفحص");
            return;
        }
        if (testRunning) return;
        testRunning = true;
        lastTestLine = "جاري اختبار التخزين…";
        showTab(TAB_TESTS);
        final File dir = getCacheDir();
        worker.execute(new Runnable() {
            @Override
            public void run() {
                float mbs = -1f;
                String err = null;
                try {
                    mbs = writeSpeed(dir);
                } catch (Throwable t) {
                    err = String.valueOf(t);
                }
                final float fm = mbs;
                final String fe = err;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        testRunning = false;
                        if (fm > 0) {
                            Prefs.addHistory(MainActivity.this, System.currentTimeMillis(), -1, -1f, -1f, -1f, fm);
                            String verdict = fm < 15 ? "بطيئة، وممكن تكون سبب من أسباب الثقل" : fm < 40 ? "مقبولة" : "ممتازة";
                            lastTestLine = Ui.num("سرعة الكتابة %.0f MB/s", fm) + " — " + verdict;
                        } else {
                            lastTestLine = "تعذّر اختبار التخزين: " + fe;
                        }
                        if (!isFinishing() && !isDestroyed()) showTab(TAB_TESTS);
                    }
                });
            }
        });
    }

    private static float writeSpeed(File dir) throws IOException {
        File f = new File(dir, "speedtest.tmp");
        byte[] buf = new byte[1 << 20];
        new Random(7).nextBytes(buf);
        long t0 = System.nanoTime();
        FileOutputStream out = new FileOutputStream(f);
        try {
            for (int i = 0; i < 64; i++) out.write(buf);
            out.getFD().sync();
        } finally {
            out.close();
        }
        long t1 = System.nanoTime();
        //noinspection ResultOfMethodCallIgnored
        f.delete();
        return 64f / Math.max(0.001f, (t1 - t0) / 1e9f);
    }

    // ---------------------------------------------------------------- report

    private View reportPage() {
        LinearLayout col = Ui.col(this);
        final String text = ReportBuilder.build(this, result);
        LinearLayout actions = Ui.row(this);
        actions.addView(Ui.button(this, "مشاركة", true, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                share(text);
            }
        }), Ui.margins(Ui.lp(WRAP, Ui.u(50)), 0, 0, 10, 0));
        actions.addView(Ui.button(this, "حفظ في التنزيلات", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                save(text);
            }
        }), Ui.margins(Ui.lp(WRAP, Ui.u(50)), 0, 0, 10, 0));
        actions.addView(Ui.button(this, "نسخ", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                copy(text);
            }
        }), Ui.lp(WRAP, Ui.u(50)));
        col.addView(actions, Ui.margins(Ui.matchWrap(), 0, 0, 0, 12));

        LinearLayout card = Ui.card(this);
        TextView tv = Ui.text(this, text, 16, Ui.TEXT2, Ui.W_REGULAR);
        tv.setTextIsSelectable(true);
        tv.setLineSpacing(0f, 1.15f);
        card.addView(tv, Ui.matchWrap());
        col.addView(card, Ui.matchWrap());
        return scroll(col);
    }

    private void share(String text) {
        try {
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("text/plain");
            send.putExtra(Intent.EXTRA_SUBJECT, "تقرير فحص المسجل");
            send.putExtra(Intent.EXTRA_TEXT, text);
            startActivity(Intent.createChooser(send, "مشاركة التقرير"));
        } catch (Throwable t) {
            toast("ما فيه تطبيق للمشاركة. جرّب «حفظ» أو صوّر الشاشة.");
        }
    }

    private void save(String text) {
        String name = "carcheck-" + new SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(new Date()) + ".txt";
        try {
            byte[] data = text.getBytes(StandardCharsets.UTF_8);
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                cv.put(MediaStore.MediaColumns.MIME_TYPE, "text/plain");
                cv.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                if (uri == null) throw new IOException("insert failed");
                OutputStream os = getContentResolver().openOutputStream(uri);
                if (os == null) throw new IOException("no stream");
                try {
                    os.write(data);
                } finally {
                    os.close();
                }
                toast("انحفظ في التنزيلات باسم " + name);
            } else {
                File dir = getExternalFilesDir(null);
                if (dir == null) throw new IOException("no storage");
                File f = new File(dir, name);
                FileOutputStream os = new FileOutputStream(f);
                try {
                    os.write(data);
                } finally {
                    os.close();
                }
                toast("انحفظ في " + f.getAbsolutePath());
            }
        } catch (Throwable t) {
            toast("تعذّر الحفظ: " + t.getMessage());
        }
    }

    private void copy(String text) {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("تقرير فحص المسجل", text));
            toast("انتسخ التقرير");
        } catch (Throwable t) {
            toast("تعذّر النسخ");
        }
    }

    // ---------------------------------------------------------------- scan

    private void startScan() {
        if (scanning) return;
        if (testRunning) {
            toast("انتظر لين يخلص الاختبار");
            return;
        }
        scanning = true;
        scanBtn.setEnabled(false);
        scanBtn.setText("جاري الفحص…");
        subtitle.setText("جاري الفحص…");
        if (result == null) showTab(tab);
        final Context app = getApplicationContext();
        try {
            worker.execute(new Runnable() {
                @Override
                public void run() {
                    Model.ScanResult r = null;
                    Throwable err = null;
                    try {
                        r = Scanner.scan(app, new Scanner.Progress() {
                            @Override
                            public void update(final String step, final int pct) {
                                main.post(new Runnable() {
                                    @Override
                                    public void run() {
                                        if (!scanning) return;
                                        subtitle.setText(step + " • " + pct + "%");
                                        scanBtn.setText("جاري الفحص " + pct + "%");
                                    }
                                });
                            }
                        });
                    } catch (Throwable t) {
                        err = t;
                    }
                    final Model.ScanResult fr = r;
                    final Throwable fe = err;
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            onScanDone(fr, fe);
                        }
                    });
                }
            });
        } catch (Throwable t) {
            onScanDone(null, t);
        }
    }

    private void onScanDone(Model.ScanResult r, Throwable err) {
        scanning = false;
        if (isFinishing() || isDestroyed()) return;
        scanBtn.setEnabled(true);
        scanBtn.setText("افحص الآن");
        if (r != null) {
            result = r;
            subtitle.setText("آخر فحص " + Ui.clock(r.time) + " • التقييم " + r.score);
        } else {
            subtitle.setText("تعذّر الفحص");
            toast("تعذّر الفحص: " + err);
        }
        if (!testRunning) showTab(tab);
    }

    // ---------------------------------------------------------------- helpers

    private void openUsageAccess() {
        Intent direct = new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS);
        direct.setData(Uri.fromParts("package", getPackageName(), null));
        try {
            startActivity(direct);
            return;
        } catch (Throwable ignored) {
            // fall back to the list
        }
        open(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
    }

    private void open(Intent i) {
        if (i == null) return;
        try {
            startActivity(i);
        } catch (ActivityNotFoundException e) {
            try {
                startActivity(new Intent(Settings.ACTION_SETTINGS));
                toast("ما لقيت الصفحة مباشرة، ففتحت الإعدادات.");
            } catch (Throwable t2) {
                toast("تعذّر فتح الإعدادات");
            }
        } catch (Throwable t) {
            toast("تعذّر الفتح: " + t.getMessage());
        }
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
    }
}
