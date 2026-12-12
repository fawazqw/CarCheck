package com.carunit.home;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;

/**
 * Shares the current dimming level with the cameras app (same signing key only), so its
 * bubble and speed sign darken with the rest of the screen at night.
 */
public class DimStateProvider extends ContentProvider {
    static final Uri URI = Uri.parse("content://com.carunit.home.dim/state");
    private static volatile float current;

    /** How much the screen is dimmed now (0 none, up to about 0.9). */
    static float current() {
        return DimHost.instance == null ? 0f : current;
    }

    static void set(Context c, float dim) {
        if (Math.abs(dim - current) < 0.001f) return;
        current = dim;
        try {
            c.getContentResolver().notifyChange(URI, null);
        } catch (Throwable ignored) {
            // nobody listening
        }
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sort) {
        MatrixCursor c = new MatrixCursor(new String[]{"dim"});
        c.addRow(new Object[]{DimHost.instance == null ? 0.0 : (double) current});
        return c;
    }

    @Override
    public String getType(Uri uri) {
        return "vnd.android.cursor.item/vnd.carunit.dim";
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] args) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] args) {
        return 0;
    }
}
