package com.carunit.cams;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The unit's own service screens (engineer mode, its command box, the maker's settings), which are
 * hard to find in its menus. Only those that the unit lets another app open, and only by name:
 * nothing is changed in them from here.
 */
final class Doors {
    static final class Door {
        final ComponentName name;
        final String label;
        final int rank;

        Door(ComponentName name, String label, int rank) {
            this.name = name;
            this.label = label;
            this.rank = rank;
        }
    }

    private Doors() {}

    /** 0 the command box, 1 its menu, 2 engineer mode, 3 the maker's settings, -1 none of them. */
    static int rank(String pkg, String activity) {
        String p = pkg.toLowerCase(Locale.US);
        String a = activity.toLowerCase(Locale.US);
        String last = a.substring(a.lastIndexOf('.') + 1);
        if (p.contains("engineermode")) {
            if (last.contains("adbshell")) return 0;
            if (last.contains("debuglog")) return 1;
            return last.equals("engineermode") || last.equals("engineermodeactivity") ? 2 : -1;
        }
        boolean maker = p.startsWith("com.tw.") || p.contains("topway");
        return maker && (p.contains("setting") || p.contains("factory")) && !last.contains("reset") && !last.contains("update") ? 3 : -1;
    }

    /** Best first; closed ones too when all is true (for the report). */
    static List<Door> find(Context c, boolean all) {
        List<Door> out = new ArrayList<>();
        String[] labels = {"ADB shell", "Debug & Log", "Engineer mode", "إعدادات الشركة"};
        try {
            List<PackageInfo> list = c.getPackageManager().getInstalledPackages(PackageManager.GET_ACTIVITIES);
            for (int r = 0; r < labels.length; r++) {
                for (PackageInfo p : list) {
                    if (p.activities == null) continue;
                    for (ActivityInfo a : p.activities) {
                        if (rank(p.packageName, a.name) != r || out.size() >= 12) continue;
                        boolean open = a.exported && a.enabled && (a.permission == null
                                || c.checkSelfPermission(a.permission) == PackageManager.PERMISSION_GRANTED);
                        if (!open && !all) continue;
                        out.add(new Door(new ComponentName(p.packageName, a.name),
                                labels[r] + (r == 3 ? " · " + a.name.substring(a.name.lastIndexOf('.') + 1) : "") + (open ? "" : " (closed)"), r));
                    }
                }
            }
        } catch (Throwable ignored) {
            // an empty list says it
        }
        return out;
    }

    static String report(Context c) {
        StringBuilder b = new StringBuilder();
        for (Door d : find(c, true)) b.append(b.length() == 0 ? "" : ", ").append(d.label).append(' ').append(d.name.flattenToShortString());
        return b.length() == 0 ? "none found" : b.toString();
    }
}
