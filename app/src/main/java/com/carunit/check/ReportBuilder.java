package com.carunit.check;

import android.content.Context;

import java.util.List;

/** Plain-text report that can be shared, saved or photographed. */
final class ReportBuilder {
    private ReportBuilder() {}

    static String build(Context c, Model.ScanResult r) {
        StringBuilder sb = new StringBuilder();
        sb.append("تقرير فحص المسجل\n");
        if (r == null) {
            sb.append("ما فيه فحص بعد. اضغط «افحص الآن».\n");
            return sb.toString();
        }
        long now = System.currentTimeMillis();
        sb.append("الوقت: ").append(Ui.clock(r.time)).append('\n');
        sb.append("الجهاز: ").append(r.deviceLine).append('\n');
        sb.append("النظام: ").append(r.androidLine).append(" — ").append(r.buildLine).append('\n');
        sb.append("التقييم: ").append(r.score).append("/100 (").append(ScoreView.labelFor(r.score)).append(")\n");
        if (!r.usageAccess) sb.append("تنبيه: «الوصول لبيانات الاستخدام» مو مفعّل، فمعلومات الخلفية ناقصة.\n");

        sb.append("\n[صحة الجهاز]\n");
        if (r.ramTotal > 0) {
            sb.append("الذاكرة: ").append(Ui.bytes(r.ramAvail)).append(" متاحة من ").append(Ui.bytes(r.ramTotal))
                    .append(Ui.num(" (%d%%)", Math.round(100.0 * r.ramAvail / r.ramTotal))).append('\n');
        }
        if (r.storTotal > 0) {
            sb.append("المساحة: ").append(Ui.bytes(r.storFree)).append(" فاضية من ").append(Ui.bytes(r.storTotal)).append('\n');
        }
        sb.append("الحرارة: ").append(Float.isNaN(r.maxTemp) ? "غير متاحة" : Ui.num("%.0f°", r.maxTemp)).append('\n');
        if (!r.temps.isEmpty()) sb.append("  ").append(Scanner.join(r.temps)).append('\n');
        sb.append("المعالج: ").append(r.cores).append(" أنوية");
        if (r.cpuMaxHz > 0) sb.append(Ui.num(" • أقصى %.2f GHz", r.cpuMaxHz / 1e9));
        sb.append(" • مقيّد: ").append(r.cpuReadable ? (r.throttled ? "نعم" : "لا") : "غير معروف");
        if (r.load1 >= 0) sb.append(Ui.num(" • الحمل %.2f / %.2f / %.2f", r.load1, r.load5, r.load15));
        sb.append('\n');
        sb.append("آخر تشغيل كامل: قبل ").append(Ui.dur(r.uptimeMs)).append('\n');

        if (!r.reboots.isEmpty()) {
            sb.append("\n[الانطفاء المفاجئ للمسجل]\n");
            for (int k = 0; k < Math.min(20, r.reboots.size()); k++) sb.append(r.reboots.get(k).text()).append('\n');
        }

        sb.append("\n[أهم الخطوات]\n");
        int i = 1;
        for (Model.Rec rec : r.recs) {
            sb.append(i++).append(") ").append(rec.title).append(": ").append(rec.detail).append('\n');
        }

        sb.append("\n[التطبيقات اللي تحتاج انتباه]\n");
        int listed = 0;
        for (Model.AppItem it : r.apps) {
            if (it.critical || it.favorite || !it.enabled) continue;
            if (it.level != Model.BAD && it.level != Model.WARN) continue;
            sb.append(it.level == Model.BAD ? "🔴 " : "🟡 ").append(it.label).append(" (").append(it.pkg).append(")\n");
            if (it.badges.length() > 0) sb.append("   ").append(it.badges).append('\n');
            listed++;
        }
        if (listed == 0) sb.append(r.usageAccess ? "ما فيه تطبيقات مزعجة.\n" : "فعّل «الوصول لبيانات الاستخدام» عشان تظهر.\n");

        sb.append("\n[تبدأ مع التشغيل]\n");
        int boot = 0;
        for (Model.AppItem it : r.apps) {
            if (!it.boot || it.critical || !it.enabled) continue;
            if (boot > 0) sb.append("، ");
            sb.append(it.label);
            boot++;
        }
        sb.append(boot == 0 ? "ما فيه" : "").append('\n');

        sb.append("\n[الإعدادات]\n");
        for (Model.Check ch : r.checks) {
            String mark = ch.level == Model.BAD ? "🔴 " : ch.level == Model.WARN ? "🟡 " : ch.level == Model.OK ? "🟢 " : "• ";
            sb.append(mark).append(ch.title).append(": ").append(ch.detail).append('\n');
        }

        List<Prefs.Entry> hist = Prefs.history(c);
        if (!hist.isEmpty()) {
            sb.append("\n[الاختبارات]\n");
            for (Prefs.Entry e : hist) {
                sb.append(Ui.clock(e.time)).append(" — ");
                if (e.score >= 0) sb.append(Ui.num("السلاسة %d (%.0f إطار/ث، تقطيع %.0f%%)", e.score, e.fps, e.jank));
                if (e.writeMBs >= 0) sb.append(Ui.num(" • التخزين %.0f MB/s", e.writeMBs));
                sb.append('\n');
            }
        }

        int sys = 0;
        int user = 0;
        int disabled = 0;
        for (Model.AppItem it : r.apps) {
            if (!it.enabled) disabled++;
            else if (it.system) sys++;
            else user++;
        }
        sb.append("\n[إحصائيات]\n");
        sb.append("تطبيقات النظام: ").append(sys).append(" • تطبيقاتك: ").append(user).append(" • معطّلة: ").append(disabled).append('\n');
        if (!r.notes.isEmpty()) sb.append("ملاحظات تقنية: ").append(Scanner.join(r.notes)).append('\n');
        sb.append("\nأُنشئ ").append(Ui.clock(now)).append(" بواسطة «فحص المسجل».\n");
        return sb.toString();
    }
}
