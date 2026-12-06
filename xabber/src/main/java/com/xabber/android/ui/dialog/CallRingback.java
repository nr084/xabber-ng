package com.xabber.android.ui.dialog;

import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Handler;

final class CallRingback implements AutoCloseable {
    private final Handler handler;
    private final Runnable repeat = this::play;
    private ToneGenerator tone;

    CallRingback(Handler handler) {
        this.handler = handler;
    }

    void start() {
        if (tone != null) return;
        try {
            tone = new ToneGenerator(AudioManager.STREAM_VOICE_CALL, 45);
            play();
        } catch (RuntimeException unavailable) {
            close();
        }
    }

    private void play() {
        if (tone == null) return;
        tone.startTone(ToneGenerator.TONE_SUP_RINGTONE, 1800);
        handler.postDelayed(repeat, 4000);
    }

    @Override public void close() {
        handler.removeCallbacks(repeat);
        if (tone == null) return;
        tone.stopTone();
        tone.release();
        tone = null;
    }
}
