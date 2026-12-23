package com.carunit.check;

import android.content.Intent;

import java.util.ArrayList;
import java.util.List;

/** Plain data holders for one scan. */
final class Model {
    static final int OK = 0;
    static final int WARN = 1;
    static final int BAD = 2;
    static final int INFO = 3;

    /** Internal actions that switch tabs instead of opening another app. */
    static final int GO_NONE = -1;
    static final int GO_APPS = 1;
    static final int GO_REBOOTS = 2;

    private Model() {}

    static final class Metric {
        final String label;
        final String value;
        final String note;
        final int level;

        Metric(String label, String value, String note, int level) {
            this.label = label;
            this.value = value;
            this.note = note;
            this.level = level;
        }
    }

    /** A setting that affects speed, with a shortcut to where it is changed. */
    static final class Check {
        final String title;
        final String detail;
        final int level;
        final Intent action;
        final String actionLabel;

        Check(String title, String detail, int level, Intent action, String actionLabel) {
            this.title = title;
            this.detail = detail;
            this.level = level;
            this.action = action;
            this.actionLabel = actionLabel;
        }
    }

    /** One recommended step, ordered by impact. */
    static final class Rec {
        final String title;
        final String detail;
        final int level;
        final int weight;
        final Intent action;
        final String actionLabel;
        final int go;

        Rec(String title, String detail, int level, int weight, Intent action, String actionLabel, int go) {
            this.title = title;
            this.detail = detail;
            this.level = level;
            this.weight = weight;
            this.action = action;
            this.actionLabel = actionLabel;
            this.go = go;
        }
    }

    static final class AppItem {
        String pkg;
        String label;
        boolean system;
        boolean enabled = true;
        boolean launchable;
        boolean critical;
        boolean favorite;
        boolean boot;
        boolean persistent;
        long lastUsed;
        long fgTime30d;
        long bgServiceMs24h;
        int bgStarts24h;
        boolean usedToday;
        long sizeBytes = -1;
        int score;
        int level = OK;
        String kind;
        String advice = "";
        String badges = "";
    }

    static final class ScanResult {
        long time;
        String deviceLine = "";
        String androidLine = "";
        String buildLine = "";

        long ramTotal;
        long ramAvail;
        boolean ramLow;

        long storTotal;
        long storFree;

        long uptimeMs;

        float maxTemp = Float.NaN;
        final List<String> temps = new ArrayList<>();

        int cores;
        long cpuMaxHz;
        boolean throttled;
        boolean cpuReadable;
        float load1 = -1f;
        float load5 = -1f;
        float load15 = -1f;

        boolean usageAccess;
        String homeApp = "";

        final List<Check> checks = new ArrayList<>();
        final List<AppItem> apps = new ArrayList<>();
        final List<Rec> recs = new ArrayList<>();
        final List<String> notes = new ArrayList<>();

        int score;
        int appsBad;
        int appsWarn;
        int bootCount;
        int bgCount;
        int unusedCount;
        int settingsIssues;

        /** Times the unit went off by itself, newest first; whether the list could be read. */
        final List<com.carunit.shared.Health.Reboot> reboots = new ArrayList<>();
        boolean rebootsKnown;
        /** Of those, while driving in the last seven days. */
        int rebootsDriving;
    }
}
