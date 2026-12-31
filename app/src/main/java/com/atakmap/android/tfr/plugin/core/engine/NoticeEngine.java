package com.atakmap.android.tfr.plugin.core.engine;

import com.atakmap.android.tfr.plugin.core.notice.Feed;

/** Keeps one source of airspace notices up to date, on its own thread. */
public interface NoticeEngine {

    interface Listener {
        /** From the engine's thread. */
        void onNotices(NoticeSnapshot s);
    }

    Feed feed();

    void setListener(Listener l);

    /** Shows the saved copy, then reads the source and keeps reading it. */
    void start();

    /** Reads it now; ignored within 30 s of the last look. */
    void refreshNow();

    void stop();
}
