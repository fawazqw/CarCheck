package com.carunit.cams;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.media.MediaRecorder;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Choosing a camera type's first-alert sound: the default beep, a ringtone of the unit, a sound
 * file, a recording of the user's voice, or no sound.
 */
final class SoundPick {
    static final int REQ_TONE = 7301;
    static final int REQ_FILE = 7302;
    static final int REQ_MIC = 7303;

    private static int pendingType = -1;

    private SoundPick() {}

    static String describe(Context c, int type) {
        switch (Prefs.soundKind(c, type)) {
            case Prefs.SOUND_TONE:
                return "نغمة: " + Prefs.soundName(c, type);
            case Prefs.SOUND_FILE: {
                String n = Prefs.soundName(c, type);
                return n.isEmpty() ? "ملف صوتي" : n;
            }
            case Prefs.SOUND_NONE:
                return "بدون صوت";
            default:
                return "الافتراضي";
        }
    }

    static void choose(final Activity a, final int type, final Runnable changed) {
        String[] items = {"الافتراضي", "نغمة من المسجل", "ملف صوتي", "سجّل بصوتك", "بدون صوت"};
        try {
            new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle("صوت أول تنبيه: " + Site.typeName(type))
                    .setItems(items, new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface d, int which) {
                            pendingType = type;
                            switch (which) {
                                case 0:
                                    Prefs.setSound(a, type, Prefs.SOUND_DEFAULT, null, "");
                                    changed.run();
                                    break;
                                case 1:
                                    pickTone(a, type);
                                    break;
                                case 2:
                                    pickFile(a, changed);
                                    break;
                                case 3:
                                    if (a.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                        record(a, type, changed);
                                    } else {
                                        a.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
                                    }
                                    break;
                                default:
                                    Prefs.setSound(a, type, Prefs.SOUND_NONE, null, "");
                                    changed.run();
                                    break;
                            }
                        }
                    })
                    .setNegativeButton("إلغاء", null)
                    .show();
        } catch (Throwable t) {
            Screen.toast(a, "ما قدرت أفتح الاختيارات");
        }
    }

    private static void pickTone(Activity a, int type) {
        Intent i = new Intent(RingtoneManager.ACTION_RINGTONE_PICKER);
        i.putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALL);
        i.putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "صوت أول تنبيه");
        i.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false);
        i.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, false);
        String cur = Prefs.soundKind(a, type) == Prefs.SOUND_TONE ? Prefs.soundUri(a, type) : null;
        if (cur != null) i.putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(cur));
        try {
            a.startActivityForResult(i, REQ_TONE);
        } catch (Throwable t) {
            Screen.toast(a, "مسجلك ما فيه قائمة نغمات، اختر «ملف صوتي»");
        }
    }

    static final int REQ_FILES = 7304;
    private static final String[] AUDIO = {".mp3", ".m4a", ".wav", ".ogg", ".aac", ".amr", ".flac", ".3gp", ".opus"};

    private static void pickFile(Activity a, Runnable changed) {
        android.content.pm.PackageManager pm = a.getPackageManager();
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("audio/*");
            if (i.resolveActivity(pm) != null) {
                a.startActivityForResult(i, REQ_FILE);
                return;
            }
            Intent g = new Intent(Intent.ACTION_GET_CONTENT);
            g.addCategory(Intent.CATEGORY_OPENABLE);
            g.setType("audio/*");
            if (g.resolveActivity(pm) != null) {
                a.startActivityForResult(Intent.createChooser(g, "اختر الصوت"), REQ_FILE);
                return;
            }
        } catch (Throwable ignored) {
            // use our own list
        }
        ownList(a, changed);
    }

    /** Units without a file picker: our own list of the sound files in the storage and on USB drives. */
    private static void ownList(final Activity a, final Runnable changed) {
        final int type = pendingType;
        Import.listFiles(a, "اختر الصوت", AUDIO,
                "حط الملف الصوتي (mp3 أو m4a أو wav) في مجلد التنزيلات أو على فلاش USB، وجرب مرة ثانية.", REQ_FILES,
                new Import.FilePicked() {
                    @Override
                    public void on(File f) {
                        if (type < 0) return;
                        try {
                            copy(a, Uri.fromFile(f), Beeper.soundFile(a, type));
                            String n = f.getName();
                            int dot = n.lastIndexOf('.');
                            Prefs.setSound(a, type, Prefs.SOUND_FILE, null, dot > 0 ? n.substring(0, dot) : n);
                        } catch (Throwable t) {
                            Screen.toast(a, "ما قدرت أقرأ الملف");
                            return;
                        }
                        changed.run();
                        Core.get(a).previewSound(type);
                    }
                });
    }

    static boolean onResult(Activity a, int req, int res, Intent data, Runnable changed) {
        if (req != REQ_TONE && req != REQ_FILE) return false;
        int type = pendingType;
        if (res != Activity.RESULT_OK || data == null || type < 0) return true;
        if (req == REQ_TONE) {
            Uri uri = data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
            if (uri == null) return true;
            String name = "نغمة";
            try {
                Ringtone r = RingtoneManager.getRingtone(a, uri);
                if (r != null) name = r.getTitle(a);
            } catch (Throwable ignored) {
                // keep the generic name
            }
            Prefs.setSound(a, type, Prefs.SOUND_TONE, uri.toString(), name);
        } else {
            Uri uri = data.getData();
            if (uri == null) return true;
            try {
                copy(a, uri, Beeper.soundFile(a, type));
                Prefs.setSound(a, type, Prefs.SOUND_FILE, null, displayName(a, uri));
            } catch (Throwable t) {
                Screen.toast(a, "ما قدرت أقرأ الملف");
                return true;
            }
        }
        changed.run();
        Core.get(a).previewSound(type);
        return true;
    }

    static boolean onPermission(Activity a, int req, int[] results, Runnable changed) {
        if (req == REQ_FILES) {
            if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) ownList(a, changed);
            else Screen.toast(a, "يحتاج إذن الملفات عشان يشوف الأصوات");
            return true;
        }
        if (req != REQ_MIC) return false;
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED && pendingType >= 0) {
            record(a, pendingType, changed);
        } else {
            Screen.toast(a, "يحتاج إذن المايك عشان يسجّل");
        }
        return true;
    }

    private static void copy(Context c, Uri from, File to) throws Exception {
        File tmp = new File(to.getParentFile(), to.getName() + ".tmp");
        InputStream in = c.getContentResolver().openInputStream(from);
        if (in == null) throw new IllegalStateException("no stream");
        OutputStream out = new FileOutputStream(tmp);
        try {
            byte[] b = new byte[65536];
            int n;
            long total = 0;
            while ((n = in.read(b)) > 0) {
                out.write(b, 0, n);
                total += n;
                if (total > 30L * 1024 * 1024) throw new IllegalStateException("too big");
            }
        } finally {
            in.close();
            out.close();
        }
        if (to.exists() && !to.delete()) throw new IllegalStateException("old file");
        if (!tmp.renameTo(to)) throw new IllegalStateException("rename");
    }

    private static String displayName(Context c, Uri uri) {
        Cursor cur = null;
        try {
            cur = c.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
            if (cur != null && cur.moveToFirst()) {
                String n = cur.getString(0);
                if (n != null) {
                    int dot = n.lastIndexOf('.');
                    return dot > 0 ? n.substring(0, dot) : n;
                }
            }
        } catch (Throwable ignored) {
            // no name
        } finally {
            if (cur != null) cur.close();
        }
        return "ملف صوتي";
    }

    // ---------------------------------------------------------------- recording

    private static void record(final Activity a, final int type, final Runnable changed) {
        final File tmp = new File(Beeper.soundFile(a, type).getParentFile(), "rec.m4a");
        final MediaRecorder[] rec = {null};
        final boolean[] have = {false};
        final Handler h = new Handler(Looper.getMainLooper());

        LinearLayout box = U.col(a);
        box.setPadding(U.u(20), U.u(14), U.u(20), U.u(6));
        final TextView status = U.text(a, "اضغط «سجّل» وقل جملتك، مثل «انتبه ساهر قدام». أقصى شي 8 ثواني.", 16, U.TEXT, U.W_REGULAR);
        status.setSingleLine(false);
        status.setGravity(Gravity.START);
        box.addView(status, U.matchWrap());

        final AlertDialog d;
        try {
            d = new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle("سجّل بصوتك: " + Site.typeName(type))
                    .setView(box)
                    .setPositiveButton("احفظ", null)
                    .setNeutralButton("سجّل", null)
                    .setNegativeButton("إلغاء", null)
                    .create();
            d.show();
        } catch (Throwable t) {
            Screen.toast(a, "ما قدرت أفتح التسجيل");
            return;
        }
        final Button save = d.getButton(AlertDialog.BUTTON_POSITIVE);
        final Button go = d.getButton(AlertDialog.BUTTON_NEUTRAL);
        save.setEnabled(false);

        final Runnable stop = new Runnable() {
            @Override
            public void run() {
                MediaRecorder r = rec[0];
                rec[0] = null;
                if (r == null) return;
                try {
                    r.stop();
                    have[0] = tmp.exists() && tmp.length() > 0;
                } catch (Throwable t) {
                    have[0] = false;
                }
                try {
                    r.release();
                } catch (Throwable ignored) {
                    // gone
                }
                go.setText("سجّل من جديد");
                save.setEnabled(have[0]);
                status.setText(have[0] ? "تم. اضغط «احفظ»، أو سجّل من جديد." : "ما انحفظ شي، جرّب مرة ثانية.");
            }
        };

        go.setOnClickListener(new android.view.View.OnClickListener() {
            @Override
            public void onClick(android.view.View v) {
                if (rec[0] != null) {
                    h.removeCallbacks(stop);
                    stop.run();
                    return;
                }
                try {
                    if (tmp.exists()) tmp.delete();
                    MediaRecorder r = new MediaRecorder();
                    r.setAudioSource(MediaRecorder.AudioSource.MIC);
                    r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
                    r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
                    r.setAudioSamplingRate(44100);
                    r.setAudioEncodingBitRate(96000);
                    r.setOutputFile(tmp.getAbsolutePath());
                    r.prepare();
                    r.start();
                    rec[0] = r;
                    save.setEnabled(false);
                    go.setText("وقّف");
                    status.setText("يسجّل الحين... تكلم");
                    h.postDelayed(stop, Beeper.MAX_CLIP);
                } catch (Throwable t) {
                    rec[0] = null;
                    status.setText("ما قدرت أسجّل. يمكن المسجل ما فيه مايك، أو مستخدم من تطبيق ثاني.");
                }
            }
        });
        save.setOnClickListener(new android.view.View.OnClickListener() {
            @Override
            public void onClick(android.view.View v) {
                File to = Beeper.soundFile(a, type);
                if (to.exists()) to.delete();
                if (have[0] && tmp.renameTo(to)) {
                    Prefs.setSound(a, type, Prefs.SOUND_FILE, null, "تسجيلك");
                    changed.run();
                    d.dismiss();
                    Core.get(a).previewSound(type);
                } else {
                    status.setText("ما قدرت أحفظ التسجيل");
                }
            }
        });
        d.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface di) {
                h.removeCallbacks(stop);
                MediaRecorder r = rec[0];
                rec[0] = null;
                if (r != null) {
                    try {
                        r.stop();
                    } catch (Throwable ignored) {
                        // nothing recorded
                    }
                    r.release();
                }
            }
        });
    }
}
