package com.carunit.cams;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.ToneGenerator;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import java.io.File;

/**
 * Short beeps through the car speakers, lowering the music for a moment. A camera type's first
 * alert can instead play a ringtone or a sound file of the user's (at most 8 seconds), or nothing.
 */
final class Beeper {
    static final long MAX_CLIP = 8000L;

    private final Context ctx;
    private final AudioManager am;
    private MediaPlayer player;
    private final Handler main = new Handler(Looper.getMainLooper());
    private ToneGenerator tone;
    private AudioFocusRequest focus;

    Beeper(Context c) {
        ctx = c;
        am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
    }

    /** The file a recorded or picked sound of a camera type is kept in. */
    static File soundFile(Context c, int type) {
        File d = new File(c.getFilesDir(), "sounds");
        if (!d.exists()) d.mkdirs();
        return new File(d, "type" + type);
    }

    void play(int kind, int type) {
        if (kind == Engine.SOUND_START && type >= 0) {
            int k = Prefs.soundKind(ctx, type);
            if (k == Prefs.SOUND_NONE) return;
            if (k == Prefs.SOUND_TONE || k == Prefs.SOUND_FILE) {
                Uri uri = null;
                if (k == Prefs.SOUND_FILE) {
                    File f = soundFile(ctx, type);
                    if (f.exists()) uri = Uri.fromFile(f);
                } else {
                    String u = Prefs.soundUri(ctx, type);
                    if (u != null) uri = Uri.parse(u);
                }
                if (uri != null && clip(uri)) return;
            }
        }
        beep(kind);
    }

    /** Plays a sound up to MAX_CLIP long; false when it cannot be played (then the beep is used). */
    private boolean clip(final Uri uri) {
        final boolean[] ok = {false};
        final Object lock = new Object();
        Runnable r = new Runnable() {
            @Override
            public void run() {
                try {
                    stopClip();
                    MediaPlayer mp = new MediaPlayer();
                    mp.setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build());
                    mp.setDataSource(ctx, uri);
                    mp.prepare();
                    mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                        @Override
                        public void onCompletion(MediaPlayer m) {
                            stopClip();
                        }
                    });
                    duck();
                    mp.start();
                    player = mp;
                    long len = mp.getDuration() > 0 ? Math.min(mp.getDuration(), MAX_CLIP) : MAX_CLIP;
                    main.removeCallbacksAndMessages(null);
                    main.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            stopClip();
                        }
                    }, len + 50);
                    ok[0] = true;
                } catch (Throwable t) {
                    stopClip();
                    ok[0] = false;
                }
                synchronized (lock) {
                    lock.notifyAll();
                }
            }
        };
        if (Looper.myLooper() == Looper.getMainLooper()) {
            r.run();
            return ok[0];
        }
        synchronized (lock) {
            main.post(r);
            try {
                lock.wait(3000);
            } catch (InterruptedException ignored) {
                // fall back to the beep
            }
        }
        return ok[0];
    }

    private void stopClip() {
        MediaPlayer mp = player;
        player = null;
        if (mp != null) {
            try {
                mp.stop();
            } catch (Throwable ignored) {
                // already stopped
            }
            try {
                mp.release();
            } catch (Throwable ignored) {
                // gone
            }
            release();
        }
    }

    private void beep(int kind) {
        int t;
        int ms;
        switch (kind) {
            case Engine.SOUND_START:
                t = ToneGenerator.TONE_PROP_BEEP2;
                ms = 450;
                break;
            case Engine.SOUND_NEAR:
                t = ToneGenerator.TONE_PROP_BEEP;
                ms = 250;
                break;
            case Engine.SOUND_URGENT:
                t = ToneGenerator.TONE_PROP_NACK;
                ms = 400;
                break;
            default:
                t = ToneGenerator.TONE_PROP_ACK;
                ms = 350;
                break;
        }
        try {
            if (tone == null) tone = new ToneGenerator(AudioManager.STREAM_MUSIC, 95);
            duck();
            tone.startTone(t, ms);
            main.removeCallbacksAndMessages(null);
            main.postDelayed(new Runnable() {
                @Override
                public void run() {
                    release();
                }
            }, ms + 400L);
        } catch (Throwable ignored) {
            tone = null;
        }
    }

    private void duck() {
        try {
            if (am == null) return;
            if (focus == null) {
                focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                        .setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build())
                        .build();
            }
            am.requestAudioFocus(focus);
        } catch (Throwable ignored) {
            // beep anyway
        }
    }

    private void release() {
        try {
            if (am != null && focus != null) am.abandonAudioFocusRequest(focus);
        } catch (Throwable ignored) {
            // nothing held
        }
    }
}
