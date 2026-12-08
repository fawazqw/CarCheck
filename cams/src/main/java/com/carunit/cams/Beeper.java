package com.carunit.cams;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Handler;
import android.os.Looper;

/** Short beeps through the car speakers, lowering the music for a moment. */
final class Beeper {
    private final AudioManager am;
    private final Handler main = new Handler(Looper.getMainLooper());
    private ToneGenerator tone;
    private AudioFocusRequest focus;

    Beeper(Context c) {
        am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
    }

    void play(int kind) {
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
