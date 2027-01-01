package com.atakmap.android.tfr.plugin.core.port;

import com.atakmap.android.tfr.plugin.core.app.TfrApp;
import com.atakmap.android.tfr.plugin.core.engine.AirspaceSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.GpsSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.NasSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.NoticeSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.Snapshot;

/**
 * Where the TFR-TAK pane is shown (ATAK: ui/TfrPane in a side pane). The
 * host builds the pane around a {@link TfrApp} and draws its frames; the
 * session feeds it snapshots and opens pages.
 */
public interface PaneHost {

    /** Whether a pane can be shown now (ATAK: the UI service and map are there). */
    boolean canShow();

    /**
     * Builds the pane, once per session, with the switches as they are. Taps
     * in it call host.
     */
    Pane create(TfrApp.Host host, boolean onMap, boolean labels, boolean securityOnly,
            boolean showEnded, boolean gpsLayer);

    /**
     * Asks the user for a line of text (a zone's name), with {@code text} filled
     * in. The answer comes later, on the UI thread: null if they called it off.
     */
    void ask(String question, String text, Answer a);

    /** What the user typed. */
    interface Answer {
        void text(String typed);
    }

    /** One built pane. */
    interface Pane {
        void update(Snapshot s);

        void updateNas(NasSnapshot s);

        void updateGps(GpsSnapshot s);

        void updateAirspace(AirspaceSnapshot s);

        void updateNotices(NoticeSnapshot s);

        void showPage(int page);

        void showDetail(String tfrId);

        void showAirDetail(String featureUid);

        /** A notice's page ("OVERSEAS:A0062/26"). */
        void showNotice(String key);

        /** An alert zone's page. */
        void showZone(String id);

        /** On screen now. */
        boolean isVisible();

        /** Puts it on screen; v hears when it is shown, hidden or closed, from any thread. */
        void show(Visibility v);

        /** Takes it off screen if it is on. */
        void close();
    }

    /** Pane visibility changes. */
    interface Visibility {
        void changed(boolean visible);
    }
}
