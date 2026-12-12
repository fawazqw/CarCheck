package com.carunit.cams;

import android.Manifest;
import android.app.Activity;
import android.app.Dialog;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Choosing the sites file (system picker, or our own list when the unit has none), reading it, and the backup. */
final class Import {
    static final int REQ_PICK = 4101;
    static final int REQ_FILES = 4102;

    private Import() {}

    static void pick(Activity a) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "text/csv",
                "text/comma-separated-values", "text/plain", "application/vnd.ms-excel", "application/octet-stream"});
        PackageManager pm = a.getPackageManager();
        try {
            if (i.resolveActivity(pm) != null) {
                a.startActivityForResult(i, REQ_PICK);
                return;
            }
            Intent g = new Intent(Intent.ACTION_GET_CONTENT);
            g.addCategory(Intent.CATEGORY_OPENABLE);
            g.setType("*/*");
            if (g.resolveActivity(pm) != null) {
                a.startActivityForResult(Intent.createChooser(g, "اختر ملف المواقع"), REQ_PICK);
                return;
            }
        } catch (Throwable ignored) {
            // use our own list
        }
        ownList(a);
    }

    /** Call from onActivityResult. */
    static boolean onResult(Activity a, int req, int res, Intent data) {
        if (req != REQ_PICK) return false;
        if (res == Activity.RESULT_OK && data != null && data.getData() != null) fromUri(a, data.getData());
        return true;
    }

    /** Reads a sites file the system handed over (the file picker, or "open with"). */
    static void fromUri(Activity a, final Uri uri) {
        final ContentResolver cr = a.getContentResolver();
        run(a, new Source() {
            @Override
            public InputStream open() throws Exception {
                return cr.openInputStream(uri);
            }
        });
    }

    /** Call from onRequestPermissionsResult. */
    static void onPermission(Activity a, int req) {
        if (req == REQ_FILES && a.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) {
            ownList(a);
        }
    }

    interface Source {
        InputStream open() throws Exception;
    }

    static void run(final Activity a, final Source src) {
        Screen.toast(a, "أقرأ الملف...");
        final Core core = Core.get(a);
        new Thread(new Runnable() {
            @Override
            public void run() {
                String msg;
                String title = "الاستيراد";
                try {
                    InputStream in = src.open();
                    List<Xlsx.Sheet> sheets;
                    try {
                        sheets = Xlsx.read(in);
                    } finally {
                        in.close();
                    }
                    Importer.Parsed p = Importer.parse(sheets, System.currentTimeMillis());
                    if (p.sites.isEmpty() && p.confirms.isEmpty()) {
                        title = "ما لقيت مواقع";
                        msg = "ما لقيت عمود الإحداثيات ولا قائمة المؤكدة. تأكد إن أول صف فيه أسماء الأعمدة، "
                                + "مثل «رقم الموقع» و«الإحداثية» (أو «خط العرض» و«خط الطول») و«النوع» و«سرعة الطريق» و«سرعة الرصد».";
                    } else {
                        Importer.Summary s = core.store.importParsed(p);
                        StringBuilder b = new StringBuilder();
                        if (!p.sites.isEmpty()) b.append("أضفت ").append(s.added).append(" موقع، وحدّثت ").append(s.updated).append(".");
                        if (!p.confirms.isEmpty()) {
                            if (b.length() > 0) b.append("\n");
                            b.append("أكّدت ").append(s.confirmed).append(" موقع من قائمة المؤكدة.");
                        }
                        if (s.skipped > 0) b.append("\nتجاهلت ").append(s.skipped).append(" صف إحداثيته ناقصة أو غلط.");
                        if (s.unknownConfirms > 0) b.append("\n").append(s.unknownConfirms).append(" رقم في «المؤكدة» مو موجود في المواقع.");
                        if (s.noDirection > 0) b.append("\n").append(s.noDirection).append(" موقع مكتوب «اتجاهين: لا» بدون اتجاه، خليته يراقب الاتجاهين.");
                        msg = b.toString();
                    }
                } catch (Xlsx.OldFormat e) {
                    msg = "الملف بصيغة xls القديمة. افتحه في إكسل واحفظه بصيغة xlsx، وجرّب مرة ثانية.";
                } catch (Throwable t) {
                    msg = "ما قدرت أقرأ الملف. تأكد إنه xlsx أو csv.";
                }
                final String m = msg;
                final String tt = title;
                a.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (!a.isFinishing()) Screen.message(a, tt, m);
                    }
                });
            }
        }, "import").start();
    }

    // ---------------------------------------------------------------- our own file list

    interface FilePicked {
        void on(File f);
    }

    /** For units without a system file picker: lists .xlsx and .csv files in Downloads, Documents and USB drives. */
    static void ownList(final Activity a) {
        listFiles(a, "اختر ملف المواقع", new String[]{".xlsx", ".csv"},
                "حط ملف المواقع (xlsx أو csv) في مجلد التنزيلات أو على فلاش USB، وجرب مرة ثانية.", REQ_FILES,
                new FilePicked() {
                    @Override
                    public void on(final File f) {
                        run(a, new Source() {
                            @Override
                            public InputStream open() throws Exception {
                                return new FileInputStream(f);
                            }
                        });
                    }
                });
    }

    /** Our own list of the files with these endings in the unit's storage and on USB drives, newest first. */
    static void listFiles(final Activity a, String title, final String[] exts, String emptyMsg, int req, final FilePicked picked) {
        if (a.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            a.requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE}, req);
            return;
        }
        final List<File> found = new ArrayList<>();
        List<File> roots = new ArrayList<>();
        File ext = Environment.getExternalStorageDirectory();
        roots.add(new File(ext, "Download"));
        roots.add(new File(ext, "Documents"));
        roots.add(ext);
        File storage = new File("/storage");
        File[] vols = storage.listFiles();
        if (vols != null) for (File v : vols) if (!v.getName().equals("emulated") && !v.getName().equals("self")) roots.add(v);
        File mnt = new File("/mnt/media_rw");
        File[] usb = mnt.listFiles();
        if (usb != null) Collections.addAll(roots, usb);
        for (File r : roots) scan(r, 0, found, exts);
        Collections.sort(found, new Comparator<File>() {
            @Override
            public int compare(File x, File y) {
                return Long.compare(y.lastModified(), x.lastModified());
            }
        });
        if (found.isEmpty()) {
            Screen.message(a, "ما لقيت ملفات", emptyMsg);
            return;
        }
        final Dialog d = new Dialog(a, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout col = U.col(a);
        col.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        col.setPadding(U.u(18), U.u(16), U.u(18), U.u(12));
        col.setBackground(U.box(0xFF0E0E0E, 0xFF262626, 20));
        col.addView(U.text(a, title, 20, U.TEXT, U.W_MEDIUM), U.wrap());
        List<String> names = new ArrayList<>();
        for (File f : found) names.add(f.getName() + "\n" + f.getParent());
        ListView lv = new ListView(a);
        lv.setAdapter(new ArrayAdapter<String>(a, android.R.layout.simple_list_item_1, names) {
            @Override
            public View getView(int pos, View cv, ViewGroup parent) {
                TextView t = (TextView) super.getView(pos, cv, parent);
                t.setTextColor(U.TEXT);
                t.setGravity(Gravity.START);
                return t;
            }
        });
        lv.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int pos, long id) {
                File f = found.get(pos);
                d.dismiss();
                picked.on(f);
            }
        });
        col.addView(lv, U.m(new LinearLayout.LayoutParams(U.u(560), U.u(300)), 0, 10, 0, 0));
        d.setContentView(col);
        d.show();
    }

    private static void scan(File dir, int depth, List<File> out, String[] exts) {
        if (dir == null || depth > 3 || out.size() > 200) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.getName().startsWith(".")) continue;
            if (f.isDirectory()) {
                if (depth < 3 && !f.getName().equals("Android")) scan(f, depth + 1, out, exts);
            } else {
                String n = f.getName().toLowerCase(Locale.ROOT);
                for (String e : exts) {
                    if (n.endsWith(e) && !out.contains(f)) {
                        out.add(f);
                        break;
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- backup

    /** Saves every site to Downloads as a CSV that the import reads back (with confirmations). */
    static void export(final Activity a) {
        final List<Site> sites = Core.get(a).store.all();
        new Thread(new Runnable() {
            @Override
            public void run() {
                String msg;
                try {
                    StringBuilder b = new StringBuilder("﻿");
                    b.append("رقم الموقع,الإحداثية,النوع,سرعة الطريق,سرعة الرصد,الاتجاه,اتجاهين,الحالة,تاريخ التأكيد,ملاحظة\n");
                    java.text.SimpleDateFormat df = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US);
                    for (Site s : sites) {
                        b.append(csv(s.id)).append(',')
                                .append(csv(String.format(Locale.US, "%.6f, %.6f", s.lat, s.lng))).append(',')
                                .append(csv(s.typeName())).append(',')
                                .append(s.road > 0 ? s.road : "").append(',')
                                .append(s.detect > 0 ? s.detect : "").append(',')
                                .append(s.bearing >= 0 ? s.bearing : "").append(',')
                                .append(s.bearing == Site.BOTH ? "نعم" : s.bearing >= 0 ? "لا" : "").append(',')
                                .append(s.type == Site.SPEED ? (s.status == Site.CONFIRMED ? "مؤكد" : "محتمل") : s.type == Site.LIMIT ? "" : "ثابتة").append(',')
                                .append(s.confirmedAt > 0 && s.status == Site.CONFIRMED ? df.format(new java.util.Date(s.confirmedAt)) : "").append(',')
                                .append(csv(s.note)).append('\n');
                    }
                    String name = "مواقع الكاميرات " + new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new java.util.Date()) + ".csv";
                    byte[] bytes = b.toString().getBytes(StandardCharsets.UTF_8);
                    if (Build.VERSION.SDK_INT >= 29) {
                        ContentValues v = new ContentValues();
                        v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                        v.put(MediaStore.MediaColumns.MIME_TYPE, "text/csv");
                        v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                        Uri uri = a.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                        if (uri == null) throw new IllegalStateException("no uri");
                        OutputStream o = a.getContentResolver().openOutputStream(uri);
                        try {
                            o.write(bytes);
                        } finally {
                            o.close();
                        }
                    } else {
                        File dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
                        java.io.FileOutputStream o = new java.io.FileOutputStream(new File(dir, name));
                        try {
                            o.write(bytes);
                        } finally {
                            o.close();
                        }
                    }
                    msg = "حفظت " + sites.size() + " موقع في مجلد التنزيلات باسم «" + name + "». تقدر ترجعها من «استيراد».";
                } catch (Throwable t) {
                    msg = "ما قدرت أحفظ النسخة.";
                }
                final String m = msg;
                a.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (!a.isFinishing()) Screen.message(a, "نسخة احتياطية", m);
                    }
                });
            }
        }, "export").start();
    }

    private static String csv(String s) {
        if (s == null) return "";
        if (s.indexOf(',') >= 0 || s.indexOf('"') >= 0 || s.indexOf('\n') >= 0) return "\"" + s.replace("\"", "\"\"") + "\"";
        return s;
    }
}
