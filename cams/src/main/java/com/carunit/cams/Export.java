package com.carunit.cams;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.Locale;

/**
 * "Export the diary": one text file with both apps' parts (the launcher's and the cameras'),
 * saved in Downloads/CarUnit and offered to any app that sends files. The same file is in both
 * apps; only the package differs.
 */
final class Export {
    private static final String FOLDER = "CarUnit";

    private Export() {}

    static File outDir(Context c) {
        File d = new File(c.getCacheDir(), "out");
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return d;
    }

    static void start(final Activity a) {
        final Context app = a.getApplicationContext();
        Toast.makeText(a, "أجهّز التقرير…", Toast.LENGTH_SHORT).show();
        Events.add(app, "تصدير التقرير");
        new Thread(new Runnable() {
            @Override
            public void run() {
                final String name = "carunit-report-" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date()) + ".txt";
                String text;
                try {
                    text = build(app);
                } catch (Throwable t) {
                    text = "report failed: " + t;
                }
                byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
                tidy(app);
                boolean written = false;
                try {
                    FileOutputStream out = new FileOutputStream(new File(outDir(app), name), false);
                    try {
                        out.write(bytes);
                        written = true;
                    } finally {
                        out.close();
                    }
                } catch (Throwable t) {
                    Events.add(app, "ما قدرت أكتب التقرير: " + t);
                }
                final String saved = saveToDownloads(app, name, bytes);
                final long kb = (bytes.length + 1023) / 1024;
                final boolean ok = written;
                new Handler(Looper.getMainLooper()).post(new Runnable() {
                    @Override
                    public void run() {
                        if (a.isFinishing() || a.isDestroyed()) return;
                        show(a, name, kb, saved, ok);
                    }
                });
            }
        }, "report").start();
    }

    static String build(Context c) {
        StringBuilder b = new StringBuilder(400_000);
        b.append("CarUnit report\n");
        b.append("made ").append(Report.stamp(System.currentTimeMillis())).append(" from ").append(c.getPackageName()).append('\n');
        String self = Report.section(c);
        for (String pkg : new String[] {Report.HOME, Report.CAMS}) {
            b.append(pkg.equals(c.getPackageName()) ? self : fetch(c, pkg));
        }
        b.append("\n(end of report)\n");
        return b.toString();
    }

    /** The other app's part, through its report provider. */
    private static String fetch(Context c, String pkg) {
        String head = "\n################################################################\n## " + pkg
                + "\n################################################################\n";
        try {
            c.getPackageManager().getPackageInfo(pkg, 0);
        } catch (Throwable t) {
            return head + "(not installed)\n";
        }
        try {
            InputStream in = c.getContentResolver().openInputStream(Uri.parse("content://" + pkg + ".report/self"));
            if (in == null) return head + "(no answer)\n";
            try {
                ByteArrayOutputStream all = new ByteArrayOutputStream();
                byte[] buf = new byte[32768];
                int n;
                while ((n = in.read(buf)) > 0) all.write(buf, 0, n);
                return new String(all.toByteArray(), StandardCharsets.UTF_8);
            } finally {
                in.close();
            }
        } catch (Throwable t) {
            return head + "(couldn't read its part: " + t + " — an older version without the report?)\n";
        }
    }

    /** Keeps the last three reports in the app's own folder. */
    private static void tidy(Context c) {
        File[] old = outDir(c).listFiles();
        if (old == null || old.length < 3) return;
        Arrays.sort(old);
        for (int i = 0; i < old.length - 2; i++) {
            //noinspection ResultOfMethodCallIgnored
            old[i].delete();
        }
    }

    /** Downloads/CarUnit, where a file manager or a USB cable can reach it. */
    private static String saveToDownloads(Context c, String name, byte[] bytes) {
        if (Build.VERSION.SDK_INT < 29) return null;
        try {
            ContentResolver cr = c.getContentResolver();
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            v.put(MediaStore.MediaColumns.MIME_TYPE, "text/plain");
            v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER);
            v.put(MediaStore.MediaColumns.IS_PENDING, 1);
            Uri u = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            if (u == null) return null;
            OutputStream out = cr.openOutputStream(u);
            if (out == null) return null;
            try {
                out.write(bytes);
            } finally {
                out.close();
            }
            v.clear();
            v.put(MediaStore.MediaColumns.IS_PENDING, 0);
            cr.update(u, v, null, null);
            return Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER;
        } catch (Throwable t) {
            Events.add(c, "ما قدرت أحفظ التقرير في التنزيلات: " + t);
            return null;
        }
    }

    private static void show(final Activity a, final String name, long kb, String saved, boolean ok) {
        if (!ok && saved == null) {
            Toast.makeText(a, "ما قدرت أجهّز التقرير", Toast.LENGTH_LONG).show();
            return;
        }
        String where = saved != null
                ? "انحفظ في «التنزيلات» داخل مجلد " + FOLDER + " باسم:\n" + name
                : "ما قدرت أحفظه في «التنزيلات»، بس تقدر ترسله من «مشاركة».";
        String msg = where + "\n\nحجمه " + kb + " كيلوبايت، وفيه سجل الواجهة وسجل الكاميرات وحالة المسجل."
                + "\n\nاضغط «مشاركة» وأرسله بأي تطبيق (واتساب، تيليجرام، الإيميل)، أو انقله من التنزيلات.";
        AlertDialog.Builder d = new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("التقرير جاهز")
                .setMessage(msg)
                .setNegativeButton("تم", null);
        if (ok) {
            d.setPositiveButton("مشاركة", new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface di, int which) {
                    share(a, name);
                }
            });
        }
        d.show();
    }

    private static void share(Activity a, String name) {
        Uri u = Uri.parse("content://" + a.getPackageName() + ".report/out/" + name);
        Intent s = new Intent(Intent.ACTION_SEND);
        s.setType("text/plain");
        s.putExtra(Intent.EXTRA_STREAM, u);
        s.putExtra(Intent.EXTRA_SUBJECT, name);
        s.putExtra(Intent.EXTRA_TITLE, name);
        s.setClipData(ClipData.newRawUri(name, u));
        s.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if (a.getPackageManager().queryIntentActivities(s, 0).isEmpty()) {
            Toast.makeText(a, "ما فيه بالمسجل تطبيق يرسل ملفات. الملف في التنزيلات ← " + FOLDER, Toast.LENGTH_LONG).show();
            Events.add(a, "التقرير: ما فيه تطبيق مشاركة");
            return;
        }
        try {
            Intent chooser = Intent.createChooser(s, "أرسل التقرير");
            chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            a.startActivity(chooser);
        } catch (Throwable t) {
            Toast.makeText(a, "ما قدرت أفتح المشاركة. الملف في التنزيلات ← " + FOLDER, Toast.LENGTH_LONG).show();
        }
    }
}
