package com.atakmap.android.tfr.plugin.desktop;

import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.app.TfrSession;
import com.atakmap.android.tfr.plugin.core.port.Clock;
import com.atakmap.android.tfr.plugin.core.port.Log;
import com.atakmap.android.tfr.plugin.core.port.Settings;
import com.atakmap.android.tfr.plugin.host.EngineSet;
import com.atakmap.android.tfr.plugin.host.FixedPosition;
import com.atakmap.android.tfr.plugin.swing.EdtThread;

/**
 * The desktop host without its window: the core's session on the map
 * panel, the docked pane and the banners, as TfrPlugin wires it on ATAK.
 * The window ({@link TfrDesktop}) and the tests build on this. Build,
 * start and stop it on the event dispatch thread.
 */
final class Desktop {

    final Clock clock;
    final FixedPosition position;
    final MapPanel map;
    final DockPaneHost panes;
    final BannerNotifier notifier;
    final EdtThread ui = new EdtThread();
    final TfrSession session;
    private final EngineSet engines;

    Desktop(EngineSet engines, Settings settings, FixedPosition position, Clock clock, Log log,
            double lat, double lon, double zoom) {
        this.engines = engines;
        this.clock = clock;
        this.position = position;
        map = new MapPanel(position, lat, lon, zoom);
        panes = new DockPaneHost(clock, log);
        final TfrSession[] s = new TfrSession[1];
        notifier = new BannerNotifier(() -> {
            if (s[0] != null)
                s[0].showPane();
        });
        session = new TfrSession(engines.engines, new TfrSession.Ports(settings, position,
                notifier, clock, ui, map.control(), map, panes, log));
        s[0] = session;
        map.tapped = session::mapTapped;
        map.moved = session::mapMoved;
    }

    void start() {
        session.start();
    }

    /** As TfrPlugin.onStop: the session, then the threads and what is queued. */
    void stop() {
        session.stop();
        engines.shutdown();
        ui.cancelAll();
    }

    /** The toolbar button: opens the pane, or hides it if it is open. */
    void togglePane() {
        if (panes.showing())
            panes.hide();
        else
            session.showPane();
    }

    void setPosition(LatLon at) {
        position.set(at);
        map.repaint();
    }
}
