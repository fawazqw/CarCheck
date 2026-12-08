package com.carunit.cams;

import android.app.Activity;
import android.app.Dialog;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/** Add or edit one site by hand. */
final class SiteDialog {
    private SiteDialog() {}

    /**
     * Opens the form. For a new site pass the place (and the car's heading, or -1); for an edit
     * pass the existing site.
     */
    static void show(final Activity a, final Site existing, double lat, double lng, final int heading) {
        final Site s = existing != null ? existing.copy() : new Site();
        if (existing == null) {
            s.lat = lat;
            s.lng = lng;
            s.manual = true;
            s.type = Site.SPEED;
            s.status = Site.CONFIRMED;
            s.confirmedAt = System.currentTimeMillis();
        }
        final Dialog d = new Dialog(a, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = U.col(a);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setBackground(U.box(0xFF0E0E0E, 0xFF262626, 22));
        root.setPadding(U.u(22), U.u(18), U.u(22), U.u(16));
        root.addView(U.text(a, existing == null ? "إضافة موقع" : "تعديل موقع " + existing.id, 21, U.TEXT, U.W_MEDIUM), U.wrap());

        LinearLayout cols = U.row(a);
        LinearLayout c1 = U.col(a);
        LinearLayout c2 = U.col(a);
        cols.addView(c1, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams c2p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        c2p.setMarginStart(U.u(22));
        cols.addView(c2, c2p);
        root.addView(cols, U.m(U.matchWrap(), 0, 12, 0, 0));

        final EditText id = field(a, s.id, "مثل 1043", InputType.TYPE_CLASS_TEXT);
        c1.addView(label(a, "رقم الموقع"), U.wrap());
        c1.addView(id, inputLp());

        final int[] type = {s.type};
        final int[] status = {s.status};
        final LinearLayout statusRow = Widgets.segmented(a, new String[]{"محتمل", "مؤكد"}, s.status == Site.CONFIRMED ? 1 : 0,
                new Widgets.IntChange() {
                    @Override
                    public void on(int v) {
                        status[0] = v == 1 ? Site.CONFIRMED : Site.POTENTIAL;
                    }
                });
        final TextView statusLabel = label(a, "الحالة");
        c1.addView(label(a, "النوع"), U.wrap());
        c1.addView(Widgets.segmented(a, new String[]{"سرعة", "حزام وجوال", "إشارة"}, s.type, new Widgets.IntChange() {
            @Override
            public void on(int v) {
                type[0] = v;
                int vis = v == Site.SPEED ? View.VISIBLE : View.GONE;
                statusRow.setVisibility(vis);
                statusLabel.setVisibility(vis);
            }
        }), segLp());
        c1.addView(statusLabel, U.wrap());
        c1.addView(statusRow, segLp());
        int vis = s.type == Site.SPEED ? View.VISIBLE : View.GONE;
        statusRow.setVisibility(vis);
        statusLabel.setVisibility(vis);

        final EditText road = field(a, s.road > 0 ? String.valueOf(s.road) : "", "مثل 120", InputType.TYPE_CLASS_NUMBER);
        final EditText detect = field(a, s.detect > 0 ? String.valueOf(s.detect) : "", "تلقائي", InputType.TYPE_CLASS_NUMBER);
        LinearLayout speeds = U.row(a);
        LinearLayout r1 = U.col(a);
        r1.addView(label(a, "سرعة الطريق"), U.wrap());
        r1.addView(road, inputLp());
        LinearLayout r2 = U.col(a);
        r2.addView(label(a, "سرعة الرصد"), U.wrap());
        r2.addView(detect, inputLp());
        speeds.addView(r1, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams r2p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        r2p.setMarginStart(U.u(12));
        speeds.addView(r2, r2p);
        c2.addView(speeds, U.matchWrap());

        final EditText coord = field(a, String.format(Locale.US, "%.6f, %.6f", s.lat, s.lng), "خط العرض، خط الطول", InputType.TYPE_CLASS_TEXT);
        c2.addView(label(a, "الإحداثية"), U.wrap());
        c2.addView(coord, inputLp());

        final int[] dir = {s.bearing};
        final boolean canDir = heading >= 0 || s.bearing >= 0;
        if (canDir) {
            c2.addView(label(a, "يرصد"), U.wrap());
            c2.addView(Widgets.segmented(a, new String[]{"الاتجاهين", "اتجاهي بس"}, s.bearing >= 0 || existing == null ? 1 : 0,
                    new Widgets.IntChange() {
                        @Override
                        public void on(int v) {
                            dir[0] = v == 1 ? (heading >= 0 ? heading : s.bearing) : -1;
                        }
                    }), segLp());
            if (existing == null) dir[0] = heading;
        }

        LinearLayout btns = U.row(a);
        btns.setGravity(Gravity.CENTER_VERTICAL);
        btns.addView(Screen.button(a, Ico.CHECK, "حفظ", true, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                double[] ll = Text.coord(coord.getText().toString());
                if (ll == null) {
                    Screen.toast(a, "الإحداثية مو واضحة. اكتبها مثل: 27.5236, 41.6966");
                    return;
                }
                SiteStore store = Core.get(a).store;
                String newId = Text.cleanId(id.getText().toString());
                if (newId.isEmpty()) newId = "يدوي " + (store.count() + 1);
                if ((existing == null || !newId.equals(existing.id)) && store.find(newId) != null) {
                    Screen.toast(a, "الرقم " + newId + " موجود. اختر رقم ثاني.");
                    return;
                }
                boolean moved = Math.abs(ll[0] - s.lat) > 1e-7 || Math.abs(ll[1] - s.lng) > 1e-7;
                s.id = newId;
                s.lat = ll[0];
                s.lng = ll[1];
                if (moved) {
                    s.roadKey = null;
                    s.autoBearing = -1;
                }
                s.type = type[0];
                int newStatus = s.type == Site.SPEED ? status[0] : Site.CONFIRMED;
                if (newStatus == Site.CONFIRMED && s.status != Site.CONFIRMED) s.confirmedAt = System.currentTimeMillis();
                s.status = newStatus;
                int rv = Text.parseInt(road.getText().toString());
                s.road = rv >= 10 && rv <= 160 ? rv : 0;
                int dv = Text.parseInt(detect.getText().toString());
                s.detect = dv >= 10 && dv <= 220 ? dv : 0;
                if (canDir) s.bearing = dir[0];
                store.rename(existing == null ? null : existing.id, s);
                d.dismiss();
            }
        }), new LinearLayout.LayoutParams(0, U.u(46), 1f));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, U.u(46), 1f);
        cp.setMarginStart(U.u(10));
        btns.addView(Screen.button(a, -1, "إلغاء", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                d.dismiss();
            }
        }), cp);
        if (existing != null) {
            LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(0, U.u(46), 1f);
            dp.setMarginStart(U.u(10));
            btns.addView(Screen.button(a, Ico.TRASH, "حذف", false, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Screen.confirm(a, "حذف الموقع", "تحذف موقع " + existing.id + "؟", "حذف", new Runnable() {
                        @Override
                        public void run() {
                            Core.get(a).store.delete(existing.id);
                            d.dismiss();
                        }
                    });
                }
            }), dp);
        }
        root.addView(btns, U.m(U.matchWrap(), 0, 16, 0, 0));

        d.setContentView(root, new ViewGroup.LayoutParams(U.u(760), ViewGroup.LayoutParams.WRAP_CONTENT));
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawableResource(android.R.color.transparent);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN);
        }
        d.show();
    }

    private static TextView label(Activity a, String s) {
        TextView t = U.text(a, s, 14, U.TEXT2, U.W_REGULAR);
        t.setPadding(0, U.u(10), 0, U.u(5));
        return t;
    }

    private static EditText field(Activity a, String value, String hint, int type) {
        EditText e = new EditText(a);
        e.setText(value);
        e.setHint(hint);
        e.setHintTextColor(0xFF6A6A6A);
        e.setTextColor(U.TEXT);
        e.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, U.u(16));
        e.setInputType(type);
        e.setSingleLine(true);
        e.setBackground(U.box(0xFF0A0A0A, 0xFF2A2A2A, 12));
        e.setPadding(U.u(12), 0, U.u(12), 0);
        e.setTextDirection(View.TEXT_DIRECTION_ANY_RTL);
        return e;
    }

    private static LinearLayout.LayoutParams inputLp() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, U.u(43));
    }

    private static LinearLayout.LayoutParams segLp() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }
}
