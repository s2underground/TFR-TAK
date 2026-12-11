package com.s2underground.tfrtak.takx;

import com.atakmap.android.tfr.plugin.core.app.TfrSession;
import com.atakmap.android.tfr.plugin.core.port.Clock;
import com.atakmap.android.tfr.plugin.core.port.Log;
import com.atakmap.android.tfr.plugin.core.port.PositionSource;
import com.atakmap.android.tfr.plugin.core.port.Settings;
import com.atakmap.android.tfr.plugin.host.EngineSet;
import com.atakmap.android.tfr.plugin.swing.EdtThread;

import gov.takx.api.globe.IGlobeDelegate;
import gov.takx.api.notification.INotificationService;
import gov.takx.api.ui.IUISpaceManager;

import java.net.URL;
import java.util.function.Supplier;

import javax.swing.Timer;

/**
 * TFR-TAK on TAK-X without the plugin class: the core's session on the
 * TAK-X globe ({@link TakxMap}), the docked pane ({@link TakxPaneHost}),
 * TAK-X notifications and position, as TfrPlugin wires it on ATAK. The
 * plugin class and the tests build on this. Build, start and stop it on
 * the event dispatch thread.
 */
final class TakxHost {

    /** How often the view is checked for moves (the core then waits 300 ms). */
    static final int VIEW_CHECK_MS = 250;

    final TakxMap map;
    final TakxPaneHost panes;
    final TakxNotifier notifier;
    final EdtThread ui = new EdtThread();
    final TfrSession session;
    private final EngineSet engines;
    private final Timer viewTimer;

    TakxHost(EngineSet engines, Settings settings, PositionSource position, Clock clock,
            Log log, Supplier<IGlobeDelegate> globe, IUISpaceManager space,
            INotificationService notifications, URL icon) {
        this.engines = engines;
        map = new TakxMap(globe);
        panes = new TakxPaneHost(space, clock, log, icon);
        notifier = new TakxNotifier(notifications, panes::toast);
        session = new TfrSession(engines.engines, new TfrSession.Ports(settings, position,
                notifier, clock, ui, map, map, panes, log));
        map.tapped = session::mapTapped;
        map.moved = session::mapMoved;
        panes.reopened = session::showPane;
        viewTimer = new Timer(VIEW_CHECK_MS, e -> map.checkView());
    }

    /** Starts the session and opens the pane, as TAK-X's own panels open. */
    void start() {
        map.attach();
        session.start();
        viewTimer.start();
        session.showPane();
    }

    /** As TfrPlugin.onStop: the session, then the threads, the globe and the panel. */
    void stop() {
        viewTimer.stop();
        session.stop();
        engines.shutdown();
        ui.cancelAll();
        map.detach();
        panes.dispose();
    }
}
