package com.carunit.cams;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** Shared bits for the app's screens: dark window, header with a back button, small dialogs. */
final class Screen {
    private Screen() {}

    static void dark(Activity a) {
        a.setTheme(android.R.style.Theme_Material_NoActionBar);
        U.init(a);
        Window w = a.getWindow();
        w.setStatusBarColor(U.BG);
        w.setNavigationBarColor(U.BG);
        w.getDecorView().setBackgroundColor(U.BG);
    }

    static LinearLayout header(final Activity a, String title, String sub) {
        LinearLayout head = U.row(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout back = iconButton(a, Ico.BACK, "رجوع", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                a.finish();
            }
        });
        head.addView(back, U.lp(U.u(43), U.u(43)));
        TextView t = U.text(a, title, 27, U.TEXT, U.W_BOLD);
        head.addView(t, U.m(U.wrap(), 12, 0, 0, 0));
        if (sub != null) head.addView(U.text(a, sub, 15, U.TEXT3, U.W_REGULAR), U.m(U.wrap(), 12, 0, 0, 0));
        return head;
    }

    static FrameLayout iconButton(Context c, int icon, String label, View.OnClickListener l) {
        FrameLayout b = new FrameLayout(c);
        b.setBackground(U.press(0xFF0E0E0E, 0xFF222222, 13));
        b.setContentDescription(label);
        b.setClickable(true);
        b.setOnClickListener(l);
        b.addView(new Ico(c, icon, U.ICON), new FrameLayout.LayoutParams(U.u(20), U.u(20), Gravity.CENTER));
        return b;
    }

    /** A button with an icon and a label; primary ones use the accent colour. */
    static LinearLayout button(Context c, int icon, String label, boolean primary, View.OnClickListener l) {
        LinearLayout b = U.row(c);
        b.setGravity(Gravity.CENTER);
        b.setBackground(primary ? U.press(U.ACCENT, 0, 15) : U.press(0xFF121212, 0xFF2A2A2A, 15));
        b.setPadding(U.u(14), 0, U.u(14), 0);
        b.setClickable(true);
        b.setFocusable(true);
        b.setContentDescription(label);
        b.setOnClickListener(l);
        if (icon >= 0) {
            b.addView(new Ico(c, icon, primary ? 0xFF0A0A0A : U.ACCENT), U.lp(U.u(20), U.u(20)));
        }
        TextView t = U.text(c, label, 16, primary ? 0xFF0A0A0A : U.TEXT, primary ? U.W_BOLD : U.W_REGULAR);
        t.setSingleLine(true);
        b.addView(t, U.m(U.wrap(), icon >= 0 ? 8 : 0, 0, 0, 0));
        return b;
    }

    static void toast(Context c, String s) {
        Toast.makeText(c, s, Toast.LENGTH_LONG).show();
    }

    static void message(Activity a, String title, String body) {
        try {
            new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle(title)
                    .setMessage(body)
                    .setPositiveButton("تمام", null)
                    .show();
        } catch (Throwable t) {
            toast(a, body);
        }
    }

    static void confirm(Activity a, String title, String body, String yes, final Runnable onYes) {
        try {
            new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle(title)
                    .setMessage(body)
                    .setPositiveButton(yes, new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface d, int w) {
                            onYes.run();
                        }
                    })
                    .setNegativeButton("إلغاء", null)
                    .show();
        } catch (Throwable t) {
            onYes.run();
        }
    }

    static String ago(long t) {
        if (t <= 0) return "";
        long d = (System.currentTimeMillis() - t) / Engine.DAY;
        if (d <= 0) return "اليوم";
        if (d == 1) return "أمس";
        if (d == 2) return "قبل يومين";
        if (d <= 10) return "قبل " + d + " أيام";
        return "قبل " + d + " يوم";
    }
}
