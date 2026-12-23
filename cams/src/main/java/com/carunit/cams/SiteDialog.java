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
        LinearLayout c3 = U.col(a);
        LinearLayout.LayoutParams c3p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        c3p.setMarginStart(U.u(22));
        cols.addView(c3, c3p);
        final EditText id = field(a, s.id, "مثل 1043", InputType.TYPE_CLASS_TEXT);
        c1.addView(label(a, "رقم الموقع"), U.wrap());
        c1.addView(id, inputLp());

        final int[] type = {s.type};
        final int[] status = {s.status};
        final int[] typeOf = {Site.SPEED, Site.FIXED, Site.BELT, Site.SIGNAL, Site.LIMIT};
        int typeIdx = 0;
        for (int i = 0; i < typeOf.length; i++) if (typeOf[i] == s.type) typeIdx = i;
        final LinearLayout statusRow = Widgets.segmented(a, new String[]{"محتمل", "مؤكد"}, s.status == Site.CONFIRMED ? 1 : 0,
                new Widgets.IntChange() {
                    @Override
                    public void on(int v) {
                        status[0] = v == 1 ? Site.CONFIRMED : Site.POTENTIAL;
                    }
                });
        final TextView statusLabel = label(a, "الحالة");
        final TextView roadLabel = label(a, s.type == Site.LIMIT ? "حد السرعة" : "سرعة الطريق");
        final LinearLayout detectBox = U.col(a);
        LinearLayout typeBox = U.col(a);
        typeBox.addView(label(a, "النوع"), U.wrap());
        typeBox.addView(Widgets.segmented(a, new String[]{"سرعة متنقلة", "سرعة ثابتة", "حزام وجوال", "إشارة", "حد سرعة"}, typeIdx,
                new Widgets.IntChange() {
                    @Override
                    public void on(int v) {
                        type[0] = typeOf[v];
                        showFor(type[0], statusRow, statusLabel, roadLabel, detectBox);
                    }
                }), segLp());
        root.addView(typeBox, U.m(U.matchWrap(), 0, 4, 0, 0));
        c1.addView(statusLabel, U.wrap());
        c1.addView(statusRow, segLp());
        root.addView(cols, U.m(U.matchWrap(), 0, 4, 0, 0));

        final EditText road = field(a, s.road > 0 ? String.valueOf(s.road) : "", "مثل 120", InputType.TYPE_CLASS_NUMBER);
        final EditText detect = field(a, s.detect > 0 ? String.valueOf(s.detect) : "", "تلقائي", InputType.TYPE_CLASS_NUMBER);
        // The detection speed follows the road speed until it is typed by hand.
        final boolean[] detectTyped = {s.detect > 0};
        road.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence t, int st, int c, int af) {}

            @Override
            public void onTextChanged(CharSequence t, int st, int b, int c) {}

            @Override
            public void afterTextChanged(android.text.Editable e) {
                if (detectTyped[0]) return;
                int rv = Text.parseInt(e.toString());
                int det = rv >= 10 && rv <= 160 ? (type[0] == Site.SIGNAL ? Site.SIGNAL_DETECT : Site.detectFor(rv)) : 0;
                detect.setTag("auto");
                detect.setText(det > 0 ? String.valueOf(det) : "");
                detect.setTag(null);
            }
        });
        detect.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence t, int st, int c, int af) {}

            @Override
            public void onTextChanged(CharSequence t, int st, int b, int c) {}

            @Override
            public void afterTextChanged(android.text.Editable e) {
                if (detect.getTag() == null) detectTyped[0] = e.length() > 0;
            }
        });
        if (s.detect <= 0 && s.road > 0) {
            int det = s.detectSpeed();
            if (det > 0) {
                detect.setTag("auto");
                detect.setText(String.valueOf(det));
                detect.setTag(null);
            }
        }
        LinearLayout speeds = U.row(a);
        LinearLayout r1 = U.col(a);
        r1.addView(roadLabel, U.wrap());
        r1.addView(road, inputLp());
        detectBox.addView(label(a, "سرعة الرصد"), U.wrap());
        detectBox.addView(detect, inputLp());
        speeds.addView(r1, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams r2p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        r2p.setMarginStart(U.u(12));
        speeds.addView(detectBox, r2p);
        c2.addView(speeds, U.matchWrap());
        showFor(s.type, statusRow, statusLabel, roadLabel, detectBox);

        final EditText coord = field(a, String.format(Locale.US, "%.6f, %.6f", s.lat, s.lng), "خط العرض، خط الطول", InputType.TYPE_CLASS_TEXT);
        c2.addView(label(a, "الإحداثية"), U.wrap());
        c2.addView(coord, inputLp());

        // Which way it watches: the way I drive (or, unknown, one direction of the road here), the other way, or both.
        int base = -1;
        int sel;
        if (existing != null && s.bearing >= 0) {
            base = s.bearing;
            sel = Prefs.DIR_MINE;
        } else if (existing != null && s.bearing == -1 && s.autoBearing >= 0) {
            base = s.autoBearing;
            sel = Prefs.DIR_MINE;
        } else if (existing != null) {
            sel = Prefs.DIR_BOTH;
        } else {
            sel = Prefs.DIR_MINE;
        }
        if (base < 0) base = heading >= 0 ? heading : roadDirection(a, s.lat, s.lng);
        final int baseDir = base;
        final int[] dir = {base < 0 ? Prefs.DIR_BOTH : sel};
        c3.addView(label(a, "يرصد"), U.wrap());
        final TextView dirNote = U.text(a, "", 13, U.TEXT3, U.W_REGULAR);
        final boolean fromCar = heading >= 0 || existing != null;
        c3.addView(Widgets.segmented(a, new String[]{"اتجاهي", "الاتجاه المعاكس", "الاتجاهين"}, dir[0], new Widgets.IntChange() {
            @Override
            public void on(int v) {
                dir[0] = v;
                dirNote.setText(dirText(v, baseDir, fromCar));
            }
        }), segLp());
        dirNote.setText(dirText(dir[0], baseDir, fromCar));
        dirNote.setSingleLine(false);
        c3.addView(dirNote, U.m(U.matchWrap(), 0, 6, 0, 0));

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
                    s.unplace();
                    s.away = "";
                }
                int oldType = s.type;
                int oldRoad = s.road;
                s.type = type[0];
                int newStatus = s.type == Site.SPEED ? status[0] : Site.CONFIRMED;
                if (newStatus == Site.CONFIRMED && s.status != Site.CONFIRMED) s.confirmedAt = System.currentTimeMillis();
                s.status = newStatus;
                int rv = Text.parseInt(road.getText().toString());
                s.road = rv >= 10 && rv <= 160 ? rv : 0;
                int dv = Text.parseInt(detect.getText().toString());
                s.detect = dv >= 10 && dv <= 220 ? dv : 0;
                int oldBearing = s.bearing;
                if (dir[0] == Prefs.DIR_BOTH || baseDir < 0) s.bearing = dir[0] == Prefs.DIR_BOTH ? Site.BOTH : -1;
                else if (dir[0] == Prefs.DIR_OPPOSITE) s.bearing = (baseDir + 180) % 360;
                else s.bearing = baseDir;
                if (s.bearing != oldBearing || s.type != oldType || s.road != oldRoad) s.unplace();
                if (s.type == Site.BELT || s.type == Site.LIMIT) s.detect = 0;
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
        root.addView(btns, U.m(U.matchWrap(), 0, 14, 0, 0));

        d.setContentView(root, new ViewGroup.LayoutParams(U.u(940), ViewGroup.LayoutParams.WRAP_CONTENT));
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawableResource(android.R.color.transparent);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN);
        }
        d.show();
    }

    /** From the drive screen: a speed limit point here, for the way the car is going. */
    static void quickLimit(final Activity a, final double lat, final double lng, final int heading, int current) {
        final int[] values = {30, 40, 50, 60, 70, 80, 90, 100, 110, 120, 130, 140};
        String[] items = new String[values.length];
        for (int i = 0; i < values.length; i++) items[i] = values[i] + (values[i] == current ? "  (الحالي)" : "");
        try {
            new android.app.AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle("حد هذا الطريق من هنا، باتجاه سيرك")
                    .setItems(items, new android.content.DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(android.content.DialogInterface d, int which) {
                            SiteStore store = Core.get(a).store;
                            Site s = new Site();
                            s.type = Site.LIMIT;
                            s.lat = lat;
                            s.lng = lng;
                            s.road = values[which];
                            s.bearing = heading >= 0 ? heading % 360 : -1;
                            s.manual = true;
                            s.status = Site.CONFIRMED;
                            int n = store.limitCount() + 1;
                            String id = "حد " + n;
                            while (store.find(id) != null) id = "حد " + (++n);
                            s.id = id;
                            store.save(s);
                            Screen.toast(a, "انحفظ: حد " + values[which] + " من هنا");
                        }
                    })
                    .setNegativeButton("إلغاء", null)
                    .show();
        } catch (Throwable t) {
            Screen.toast(a, "ما قدرت أفتح الاختيارات");
        }
    }

    private static void showFor(int type, View statusRow, View statusLabel, TextView roadLabel, View detectBox) {
        int vis = type == Site.SPEED ? View.VISIBLE : View.GONE;
        statusRow.setVisibility(vis);
        statusLabel.setVisibility(vis);
        roadLabel.setText(type == Site.LIMIT ? "حد السرعة" : "سرعة الطريق");
        detectBox.setVisibility(type == Site.BELT || type == Site.LIMIT ? View.INVISIBLE : View.VISIBLE);
    }

    /** One direction of the road at the point (a one-way road's own), or -1 off the roads. */
    static int roadDirection(Activity a, double lat, double lng) {
        Roads r = Core.get(a).roads();
        if (r == null) return -1;
        try {
            java.util.List<Roads.Match> near = r.candidates(lat, lng, 40);
            if (near.isEmpty()) return -1;
            Roads.Match m = near.get(0);
            int t = Roads.travel(m);
            return t >= 0 ? t : (int) Math.round(m.bearing + 360) % 360;
        } catch (RuntimeException e) {
            return -1;
        }
    }

    private static String dirText(int choice, int base, boolean fromCar) {
        if (choice == Prefs.DIR_BOTH) return "يرصد السيارات الرايحة والجاية";
        if (base < 0) return "ما عرفت اتجاه الطريق هنا، بيرصد الاتجاهين";
        int b = choice == Prefs.DIR_OPPOSITE ? (base + 180) % 360 : base;
        String src = fromCar ? "" : " (حسب اتجاه الطريق هنا، تشوفه سهم على الخريطة)";
        return "يرصد اللي رايحين " + Text.compass(b) + src;
    }

    private static TextView label(Activity a, String s) {
        TextView t = U.text(a, s, 14, U.TEXT2, U.W_REGULAR);
        t.setPadding(0, U.u(8), 0, U.u(3));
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
