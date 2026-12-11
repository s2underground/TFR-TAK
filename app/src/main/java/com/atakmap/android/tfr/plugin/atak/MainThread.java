package com.atakmap.android.tfr.plugin.atak;

import android.os.Handler;
import android.os.Looper;

import com.atakmap.android.tfr.plugin.core.port.UiThread;

/** Android's main thread behind the core's UiThread port. */
public final class MainThread implements UiThread {

    private final Handler main = new Handler(Looper.getMainLooper());

    @Override
    public void post(Runnable r) {
        main.post(r);
    }

    @Override
    public void postDelayed(Runnable r, long delayMs) {
        main.postDelayed(r, delayMs);
    }

    /** Drops everything still queued (the plugin's stop). */
    public void cancelAll() {
        main.removeCallbacksAndMessages(null);
    }
}
