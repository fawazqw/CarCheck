package com.carunit.shared;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Hands out the report. "self" is this app's part, for our other app only (signature
 * permission); "out/<name>" is a finished report, for the app it is shared with (a one-off
 * grant on that file); "reboots" is the list of times the unit went off by itself, for our apps.
 */
public class ReportProvider extends ContentProvider {

    @Override
    public boolean onCreate() {
        return true;
    }

    private static boolean goodName(String n) {
        return n != null && n.matches("[A-Za-z0-9._-]{1,80}") && !n.startsWith(".");
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (mode == null || !mode.startsWith("r") || mode.contains("w")) throw new FileNotFoundException("read only");
        Context c = getContext();
        if (c == null) throw new FileNotFoundException("no context");
        List<String> seg = uri.getPathSegments();
        File f;
        if (seg.size() == 1 && "self".equals(seg.get(0))) {
            f = new File(c.getCacheDir(), "report-self.txt");
            try {
                FileOutputStream out = new FileOutputStream(f, false);
                try {
                    out.write(Report.section(c).getBytes(StandardCharsets.UTF_8));
                } finally {
                    out.close();
                }
            } catch (Throwable t) {
                throw new FileNotFoundException("couldn't write: " + t);
            }
        } else if (seg.size() == 1 && "reboots".equals(seg.get(0))) {
            f = Health.file(c);
        } else if (seg.size() == 2 && "out".equals(seg.get(0)) && goodName(seg.get(1))) {
            f = new File(Export.outDir(c), seg.get(1));
        } else {
            throw new FileNotFoundException(uri.toString());
        }
        if (!f.exists()) throw new FileNotFoundException(uri.toString());
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sort) {
        List<String> seg = uri.getPathSegments();
        Context c = getContext();
        if (c == null || seg.size() != 2 || !"out".equals(seg.get(0)) || !goodName(seg.get(1))) return null;
        File f = new File(Export.outDir(c), seg.get(1));
        String[] cols = projection != null ? projection : new String[] {OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        MatrixCursor mc = new MatrixCursor(cols, 1);
        Object[] row = new Object[cols.length];
        for (int i = 0; i < cols.length; i++) {
            if (OpenableColumns.DISPLAY_NAME.equals(cols[i])) row[i] = f.getName();
            else if (OpenableColumns.SIZE.equals(cols[i])) row[i] = f.length();
        }
        mc.addRow(row);
        return mc;
    }

    @Override
    public String getType(Uri uri) {
        return "text/plain";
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
