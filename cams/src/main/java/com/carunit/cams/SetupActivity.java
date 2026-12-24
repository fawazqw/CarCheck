package com.carunit.cams;

import com.carunit.shared.Events;
import com.carunit.shared.Export;
import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** The steps that make the app work: showing over other apps, location, the sites file. */
public class SetupActivity extends Activity {
    private static final int REQ_LOC = 21;
    private static final int REQ_BG = 22;
    private LinearLayout steps;

    @Override
    protected void onCreate(Bundle state) {
        Screen.dark(this);
        super.onCreate(state);
        LinearLayout col = U.col(this);
        col.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        col.setPadding(U.u(30), U.u(16), U.u(30), U.u(24));
        col.addView(Screen.header(this, "خطوات التشغيل", "الكاميرات"), U.matchWrap());
        steps = U.col(this);
        col.addView(steps, U.m(U.matchWrap(), 0, 14, 0, 0));
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(U.BG);
        sv.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(sv);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
        // Opened with "export" (the test on the emulator does this): make the report right away.
        if (getIntent().getBooleanExtra("export", false)) {
            getIntent().removeExtra("export");
            Export.start(this);
        }
        Tracker.start(this, true);
        gpsHandler.removeCallbacks(gpsTick);
        gpsHandler.post(gpsTick);
    }

    @Override
    protected void onPause() {
        gpsHandler.removeCallbacks(gpsTick);
        super.onPause();
    }

    private final android.os.Handler gpsHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private TextView gpsLine;

    /** A live line on what the receiver does: shows when the position stopped coming or got stuck. */
    private final Runnable gpsTick = new Runnable() {
        @Override
        public void run() {
            if (gpsLine != null) gpsLine.setText(gpsText());
            gpsHandler.postDelayed(this, 1000L);
        }
    };

    private static String ago(long ms) {
        long s = ms / 1000;
        if (s < 60) return s + " ث";
        if (s < 3600) return (s / 60) + " د";
        return (s / 3600) + " س";
    }

    private String gpsText() {
        if (!Tracker.running) return "GPS: خدمة الموقع واقفة";
        long now = android.os.SystemClock.elapsedRealtime();
        StringBuilder b = new StringBuilder("GPS: آخر قراءة قبل ").append(ago(now - Gps.lastCallback));
        if (Gps.lastSpeed >= 0) b.append(" · سرعة المستقبل ").append(Math.round(Gps.lastSpeed));
        b.append(" · آخر حركة قبل ").append(Gps.lastMove == 0 ? "—" : ago(now - Gps.lastMove));
        b.append("\nالتطبيق: سرعته ").append(Math.round(Core.get(this).live().kmh))
                .append(" · المعالجة ").append(Core.lastStepMs).append(" مللي ثانية")
                .append(" · عمر القراءة ").append(Core.lastFixAgeMs < 0 ? "—" : ago(Core.lastFixAgeMs));
        if (Core.dropped > 0) b.append(" · قراءات متجاوزة ").append(Core.dropped);
        Core core = Core.get(this);
        Engine.Live l = core.live();
        int points = 0;
        if (l.roadKey != null) for (Site s : core.store.onRoad(l.roadKey)) if (s.road > 0) points++;
        int waiting = core.store.waitingCount();
        b.append("\nالطريق: ").append(l.road == null || l.road.isEmpty() ? (l.roadKey == null ? "ما تعرّف عليه" : "بدون اسم") : l.road)
                .append(" · الحد ").append(l.limit > 0 ? String.valueOf(l.limit) : "—")
                .append(" · نقاط سرعة على الطريق ").append(points)
                .append(" · الخريطة ").append(core.roadsReady() ? (core.roads() != null ? "جاهزة" : "ما فتحت") : "تجهز");
        if (waiting > 0) b.append(" · مواقع تنتظر الربط ").append(waiting);
        OverlayHost h = OverlayHost.instance;
        b.append("\nالنوافذ: ").append(h == null ? "ما اشتغلت" : h.viaAccessibility ? "من إمكانية الوصول" : "فوق التطبيقات");
        if (Gps.restarts > 0) {
            b.append("\nأعدت تشغيل GPS ").append(Gps.restarts).append(" مرة، آخرها قبل ")
                    .append(ago(now - Gps.lastRestart)).append(" (").append(Gps.lastWhy).append(")");
        }
        return b.toString();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (!Import.onResult(this, req, res, data)) super.onActivityResult(req, res, data);
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] results) {
        Import.onPermission(this, req);
        if (req == REQ_BG && !has(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                && !shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_BACKGROUND_LOCATION)) {
            // The system no longer asks: the choice is in the app's settings.
            Screen.toast(this, "من «الأذونات» ← «الموقع» اختر «السماح طوال الوقت»");
            open(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()));
        }
        refresh();
        Tracker.start(this);
    }

    private void refresh() {
        steps.removeAllViews();
        String why = Prefs.overlayError(this);
        boolean draw = OverlayHost.canDraw(this);
        OverlayHost host = OverlayHost.instance;
        boolean shown = host != null && why == null;
        steps.addView(step("الظهور فوق التطبيقات",
                "اسمح لـ«الكاميرات» بالظهور فوق التطبيقات. منها تطلع الفقاعة ولوحة السرعة فوق قوقل ماب وأي تطبيق، وتبقى مسموحة بعد ما تطفي السيارة وتشغلها."
                        + (why != null ? "\nآخر مرة ما قدرت تعرض النافذة: " + why : ""),
                draw && (host == null || !host.viaAccessibility) && why == null, "سماح", new Runnable() {
                    @Override
                    public void run() {
                        if (!openOverlaySettings()) {
                            Screen.toast(SetupActivity.this, "مسجلك ما يفتح هالإعداد، فعّل «خدمة التنبيهات» تحت بدالها");
                        }
                    }
                }, false), lp());
        boolean a11y = serviceOn();
        steps.addView(step(draw ? "خدمة التنبيهات (اختياري)" : "خدمة التنبيهات",
                draw ? "ما تحتاجها ما دام «الظهور فوق التطبيقات» مسموح. إذا فعّلتها من «إمكانية الوصول» يعرف التطبيق اسم التطبيق اللي قدامك بس."
                        : "إذا مسجلك ما يسمح بـ«الظهور فوق التطبيقات»: فعّل «الكاميرات: التنبيهات» من «إمكانية الوصول». بعض المسجلات تطفيها لما تطفي السيارة، فارجع هنا وفعّلها."
                        + (a11y && !CamService.connected ? "\nالخدمة مفعّلة بس مو شغالة، اطفها وشغلها من جديد." : ""),
                a11y && CamService.connected, "تفعيل", new Runnable() {
                    @Override
                    public void run() {
                        open(Settings.ACTION_ACCESSIBILITY_SETTINGS, null);
                    }
                }, draw), lp());
        if (!shown && !draw && !a11y) {
            TextView warn = U.text(this, "الخدمة مطفية: التنبيهات ما تطلع فوق التطبيقات. اضغط «سماح» فوق.", 15, U.BAD, U.W_MEDIUM);
            warn.setSingleLine(false);
            steps.addView(warn, U.m(U.matchWrap(), 4, 0, 4, 10));
        }
        boolean fine = has(Manifest.permission.ACCESS_FINE_LOCATION);
        steps.addView(step("الموقع", "عشان يعرف وين أنت ومن أي اتجاه جاي. الموقع ما يطلع من الجهاز.",
                fine, "سماح", new Runnable() {
                    @Override
                    public void run() {
                        requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_LOC);
                    }
                }, false), lp());
        if (Build.VERSION.SDK_INT >= 29) {
            steps.addView(step("الموقع طوال الوقت", "اختر «السماح طوال الوقت»، عشان التنبيه يشتغل وأنت في قوقل ماب أو أي تطبيق ثاني.",
                    has(Manifest.permission.ACCESS_BACKGROUND_LOCATION), "سماح", new Runnable() {
                        @Override
                        public void run() {
                            if (!has(Manifest.permission.ACCESS_FINE_LOCATION)) {
                                Screen.toast(SetupActivity.this, "اسمح بالموقع أول");
                                return;
                            }
                            requestPermissions(new String[]{Manifest.permission.ACCESS_BACKGROUND_LOCATION}, REQ_BG);
                        }
                    }, false), lp());
        }
        gpsLine = U.text(this, gpsText(), 14, U.TEXT2, U.W_REGULAR);
        gpsLine.setSingleLine(false);
        steps.addView(gpsLine, U.m(U.matchWrap(), 6, 0, 6, 12));
        int n = Core.get(this).store.count();
        steps.addView(step("ملف المواقع", n > 0 ? "فيه " + n + " موقع. تقدر ترفع الملف من جديد متى ما تحدّث." : "ارفع ملف الإكسل حق المواقع (xlsx أو csv).",
                n > 0, n > 0 ? "تحديث" : "استيراد", new Runnable() {
                    @Override
                    public void run() {
                        Import.pick(SetupActivity.this);
                    }
                }, false), lp());
        Core core = Core.get(this);
        boolean roads = core.roads() != null;
        steps.addView(step("خريطة منطقة حائل", roads ? "محمّلة وتشتغل بدون نت. منها يعرف التطبيق الطريق اللي أنت عليه."
                : core.roadsReady() ? "ما لقيت بيانات الطرق في هذي النسخة. التنبيهات تشتغل، بس لوحة السرعة تحتاجها." : "تتجهز...",
                roads, null, null, false), lp());
        steps.addView(step("قراءة الملفات (اختياري)", "يحتاجها التطبيق بس إذا المسجل ما فيه برنامج ملفات، عشان يدوّر على الإكسل في التنزيلات والفلاش.",
                has(Manifest.permission.READ_EXTERNAL_STORAGE), "سماح", new Runnable() {
                    @Override
                    public void run() {
                        requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE}, Import.REQ_FILES + 1);
                    }
                }, true), lp());
        logSteps();
        diary(steps);
    }

    static final String GRANT = "pm grant com.carunit.cams android.permission.READ_LOGS";

    /** The unit's own log: why it went off, why the receiver gives nothing. Given by a command, once. */
    private void logSteps() {
        boolean ok = SysLog.allowed(this);
        steps.addView(step("سجل النظام (للتشخيص)", ok ? "شغال. يحفظ أسطر الطاقة وGPS والتوقفات بس، وتطلع في التقرير لما تصدّره."
                        : "عشان نعرف ليش المسجل يطفى أو GPS يعلّق. ما ينعطى بزر: ينكتب له أمر مرة وحدة (ADB)، ويبقى بعد التحديثات. الأمر:\n" + GRANT,
                ok, "انسخ الأمر", new Runnable() {
                    @Override
                    public void run() {
                        android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                        if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("adb", GRANT));
                        Screen.toast(SetupActivity.this, "انسخت الأمر");
                    }
                }, true), lp());
        if (!ok) {
            steps.addView(step("وين أكتب الأمر؟", "يفتح لك وضع المهندس مباشرة. ادخل Debug & Log ثم ADB shell، الصق الأمر واضغط Start. لا تضغط شي ثاني فيه.",
                    false, "افتحه", new Runnable() {
                        @Override
                        public void run() {
                            doors();
                        }
                    }, true), lp());
            return;
        }
        steps.addView(step("سجل أعطال النظام (للتشخيص)", "فعّل «الوصول لبيانات الاستخدام» لـ«الكاميرات»، عشان يقرا سبب آخر تعطل مسجّله النظام نفسه.",
                SysLog.usage(this), "تفعيل", new Runnable() {
                    @Override
                    public void run() {
                        open(Settings.ACTION_USAGE_ACCESS_SETTINGS, null);
                    }
                }, true), lp());
    }

    /** The app's diary, newest first: what happened before this screen was opened. */
    private void diary(LinearLayout steps) {
        LinearLayout head = U.row(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout texts = U.col(this);
        texts.addView(U.text(this, "سجل الأحداث (الأحدث فوق)", 16, U.TEXT, U.W_MEDIUM), U.wrap());
        TextView hint = U.text(this, "«تصدير» يجمع سجل الكاميرات وسجل الواجهة وحالة المسجل في ملف واحد ترسله للتشخيص.", 13, U.TEXT2, U.W_REGULAR);
        hint.setSingleLine(false);
        texts.addView(hint, U.m(U.wrap(), 0, 4, 0, 0));
        head.addView(texts, U.weight(1f));
        head.addView(U.button(this, "تصدير", true, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Export.start(SetupActivity.this);
            }
        }), U.m(U.wrap(), 14, 0, 0, 0));
        steps.addView(head, U.m(U.matchWrap(), 6, 14, 6, 8));
        java.util.List<String> lines = Events.last(this, 80);
        StringBuilder b = new StringBuilder();
        for (int i = lines.size() - 1; i >= 0; i--) b.append(lines.get(i)).append('\n');
        TextView t = U.text(this, b.length() == 0 ? "ما فيه أحداث بعد" : b.toString().trim(), 13, U.TEXT2, U.W_REGULAR);
        t.setSingleLine(false);
        t.setTextDirection(View.TEXT_DIRECTION_RTL);
        steps.addView(t, U.m(U.matchWrap(), 6, 0, 6, 16));
    }

    private LinearLayout.LayoutParams lp() {
        return U.m(U.matchWrap(), 0, 0, 0, 10);
    }

    private boolean has(String perm) {
        return checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean serviceOn() {
        try {
            String list = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            return list != null && list.contains(getPackageName() + "/");
        } catch (Throwable t) {
            return false;
        }
    }

    private boolean openOverlaySettings() {
        try {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
            return true;
        } catch (Throwable t) {
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION));
                return true;
            } catch (Throwable t2) {
                return false;
            }
        }
    }

    /** The unit's engineer mode; when it offers more than one screen, he chooses. */
    private void doors() {
        final java.util.List<Doors.Door> all = Doors.find(this, false);
        Events.add(this, "شاشات المسجل الداخلية: " + Doors.report(this));
        if (all.isEmpty()) {
            Screen.toast(this, "المسجل ما يسمح بفتحه من هنا. صدّر السجل وأرسله.");
            return;
        }
        if (all.size() == 1) {
            enter(all.get(0));
            return;
        }
        String[] names = new String[all.size()];
        for (int i = 0; i < names.length; i++) names[i] = all.get(i).label;
        new android.app.AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert).setTitle("اختر الأول، وإذا ما نفع جرّب اللي بعده")
                .setItems(names, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int which) {
                        enter(all.get(which));
                    }
                }).setNegativeButton("إلغاء", null).show();
    }

    private void enter(Doors.Door d) {
        try {
            startActivity(new Intent().setComponent(d.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Throwable t) {
            Events.add(this, "ما انفتحت " + d.name.flattenToShortString() + ": " + t);
            Screen.toast(this, "ما انفتحت هذي، جرّب غيرها");
        }
    }

    private void open(String action, Uri data) {
        try {
            Intent i = new Intent(action);
            if (data != null) i.setData(data);
            startActivity(i);
        } catch (Throwable t) {
            Screen.toast(this, "ما قدرت أفتح الإعداد");
        }
    }

    private View step(String title, String detail, boolean done, String action, final Runnable onAction, boolean optional) {
        LinearLayout row = U.row(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(U.box(0xFF0D0D0D, 0xFF1F1F1F, 18));
        row.setPadding(U.u(18), U.u(14), U.u(18), U.u(14));
        View dot = new View(this);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(done ? U.GOOD : optional ? 0xFF5A5A5A : U.ACCENT);
        dot.setBackground(g);
        row.addView(dot, U.lp(U.u(12), U.u(12)));
        LinearLayout texts = U.col(this);
        texts.addView(U.text(this, title, 18, U.TEXT, U.W_MEDIUM), U.wrap());
        TextView d = U.text(this, detail, 14, U.TEXT2, U.W_REGULAR);
        d.setLineSpacing(0, 1.25f);
        texts.addView(d, U.m(U.wrap(), 0, 5, 0, 0));
        row.addView(texts, U.m(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f), 14, 0, 14, 0));
        if (action != null && onAction != null) {
            TextView b = U.button(this, action, !done && !optional, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    onAction.run();
                }
            });
            row.addView(b, U.wrap());
        }
        return row;
    }
}
