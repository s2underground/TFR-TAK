package com.atakmap.android.tfr.plugin.core.app;

import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.TfrArea;
import com.atakmap.android.tfr.plugin.core.airspace.AirLayer;
import com.atakmap.android.tfr.plugin.core.engine.AirspaceSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.AirspaceStore;
import com.atakmap.android.tfr.plugin.core.engine.GpsMonitor;
import com.atakmap.android.tfr.plugin.core.engine.GpsSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.NasMonitor;
import com.atakmap.android.tfr.plugin.core.engine.NasSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.NoticeEngine;
import com.atakmap.android.tfr.plugin.core.engine.NoticeSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.Snapshot;
import com.atakmap.android.tfr.plugin.core.engine.TfrEngine;
import com.atakmap.android.tfr.plugin.core.engine.Tuning;
import com.atakmap.android.tfr.plugin.core.notice.Feed;
import com.atakmap.android.tfr.plugin.core.overlay.OverlayShape;
import com.atakmap.android.tfr.plugin.core.overlay.Overlays;
import com.atakmap.android.tfr.plugin.core.port.Clock;
import com.atakmap.android.tfr.plugin.core.port.Log;
import com.atakmap.android.tfr.plugin.core.port.MapControl;
import com.atakmap.android.tfr.plugin.core.port.MapLayers;
import com.atakmap.android.tfr.plugin.core.port.Notifier;
import com.atakmap.android.tfr.plugin.core.port.PaneHost;
import com.atakmap.android.tfr.plugin.core.port.PositionSource;
import com.atakmap.android.tfr.plugin.core.port.Settings;
import com.atakmap.android.tfr.plugin.core.port.UiThread;
import com.atakmap.android.tfr.plugin.core.present.Format;
import com.atakmap.android.tfr.plugin.core.present.Rows;
import com.atakmap.android.tfr.plugin.core.screen.Pages;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One run of TFR-TAK, from the plugin's start to its stop (1.2's TfrPlugin,
 * moved into the core in refactor step 5b): runs the engines, keeps
 * their latest snapshots and the switches, draws the map groups, feeds the
 * pane, answers map taps and moves, posts the alerts, and does what the
 * pane's taps ask ({@link TfrApp.Host}). Everything the host does is behind
 * a port, so ATAK, the desktop and TAK-X run the same session.
 *
 * <p>Call everything on the UI thread except {@link #mapMoved}, which may
 * come from any thread.
 */
public final class TfrSession implements TfrApp.Host {

    /** The engines, built by the host with its schedulers, network clients and folders. */
    public static final class Engines {
        final TfrEngine tfr;
        final NasMonitor nas;
        final AirspaceStore air;
        final GpsMonitor gps;
        /** The sources of airspace notices; none in a host without them. */
        final List<NoticeEngine> notices;

        public Engines(TfrEngine tfr, NasMonitor nas, AirspaceStore air, GpsMonitor gps) {
            this(tfr, nas, air, gps, Collections.<NoticeEngine>emptyList());
        }

        public Engines(TfrEngine tfr, NasMonitor nas, AirspaceStore air, GpsMonitor gps,
                List<? extends NoticeEngine> notices) {
            this.tfr = nonNull(tfr);
            this.nas = nonNull(nas);
            this.air = nonNull(air);
            this.gps = nonNull(gps);
            this.notices = new ArrayList<NoticeEngine>(notices);
        }
    }

    /** What the session asks of its host. */
    public static final class Ports {
        final Settings settings;
        final PositionSource position;
        final Notifier notifier;
        final Clock clock;
        final UiThread ui;
        final MapControl map;
        final MapLayers layers;
        final PaneHost panes;
        final Log log;

        public Ports(Settings settings, PositionSource position, Notifier notifier, Clock clock,
                UiThread ui, MapControl map, MapLayers layers, PaneHost panes, Log log) {
            this.settings = nonNull(settings);
            this.position = nonNull(position);
            this.notifier = nonNull(notifier);
            this.clock = nonNull(clock);
            this.ui = nonNull(ui);
            this.map = nonNull(map);
            this.layers = nonNull(layers);
            this.panes = nonNull(panes);
            this.log = nonNull(log);
        }
    }

    /** First look at the view after start (1.2). */
    static final long FIRST_VIEW_MS = 2000;
    /** Map moves come in bursts: look at the view once it has settled this long. */
    static final long VIEW_SETTLE_MS = 300;

    private final Engines e;
    private final Settings settings;
    private final PositionSource position;
    private final Clock clock;
    private final UiThread ui;
    private final MapControl map;
    private final MapLayers layers;
    private final PaneHost panes;
    private final Log log;
    private final Alerts alerts;

    private boolean running;
    private Snapshot latest;
    private NasSnapshot latestNas;
    private AirspaceSnapshot latestAir;
    private GpsSnapshot latestGps;
    private final Map<Feed, NoticeSnapshot> latestNotices = new EnumMap<>(Feed.class);
    /** Each source's areas, as of {@link #noticesMs}. */
    private final Map<Feed, Overlays.NoticeShapes> noticeShapes = new EnumMap<>(Feed.class);
    private long noticesMs;
    private boolean securityOnly, showEnded, mapVisible, labelsVisible, gpsLayer;
    private final Set<Feed> feedsOn = EnumSet.noneOf(Feed.class);
    private final Set<AirLayer> airOn = EnumSet.noneOf(AirLayer.class);
    private PaneHost.Pane pane;
    /** Pane on screen (from its visibility callbacks). */
    private boolean paneOpen;
    /** A view check is already queued (map moves come in bursts). */
    private boolean viewQueued;

    private final Runnable viewCheck = new Runnable() {
        @Override
        public void run() {
            viewQueued = false;
            onViewChanged();
        }
    };

    public TfrSession(Engines engines, Ports p) {
        this.e = nonNull(engines);
        this.settings = p.settings;
        this.position = p.position;
        this.clock = p.clock;
        this.ui = p.ui;
        this.map = p.map;
        this.layers = p.layers;
        this.panes = p.panes;
        this.log = p.log;
        this.alerts = new Alerts(p.position, p.settings, p.notifier);
    }

    // ---- lifecycle ------------------------------------------------------

    /** Reads the saved switches, starts the engines, and looks at the view in 2 s. */
    public void start() {
        securityOnly = settings.getBoolean(Prefs.SECURITY_ONLY, false);
        showEnded = settings.getBoolean(Prefs.SHOW_ENDED, false);
        mapVisible = settings.getBoolean(Prefs.MAP_VISIBLE, true);
        labelsVisible = settings.getBoolean(Prefs.LABELS_VISIBLE, true);
        gpsLayer = settings.getBoolean(Prefs.GPS_LAYER, false);
        // All on at first: a hazard that is not shown can't be missed by its user.
        for (Feed f : Feed.values())
            if (settings.getBoolean(Prefs.notices(f), true))
                feedsOn.add(f);
        for (AirLayer l : AirLayer.values())
            if (settings.getBoolean(Prefs.AIR + l.name(), l.defaultOn))
                airOn.add(l);
        layers.labelsVisible(labelsVisible);
        running = true;

        e.tfr.setListener(new TfrEngine.Listener() {
            @Override
            public void onSnapshot(final Snapshot s) {
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        onSnapshotMain(s);
                    }
                });
            }
        });
        e.tfr.start();

        // National airspace status (1.1): NAS Status + Command Center.
        e.nas.setListener(new NasMonitor.Listener() {
            @Override
            public void onNas(final NasSnapshot s) {
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        onNasMain(s);
                    }
                });
            }
        });
        e.nas.start();

        // Airspace layers (1.2): FAA ADDS, saved for offline use.
        e.air.setListener(new AirspaceStore.Listener() {
            @Override
            public void onAirspace(final AirspaceSnapshot s) {
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        onAirMain(s);
                    }
                });
            }
        });
        e.air.setEnabled(airOn);

        // GPS quality (1.2): one daily file, the same for every device.
        e.gps.setListener(new GpsMonitor.Listener() {
            @Override
            public void onGps(final GpsSnapshot s) {
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        onGpsMain(s);
                    }
                });
            }
        });
        e.gps.start();

        // Airspace notices other than TFRs, each source on its own schedule.
        for (NoticeEngine n : e.notices) {
            n.setListener(new NoticeEngine.Listener() {
                @Override
                public void onNotices(final NoticeSnapshot s) {
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            onNoticesMain(s);
                        }
                    });
                }
            });
            n.start();
        }
        ui.postDelayed(viewCheck, FIRST_VIEW_MS);
    }

    /**
     * Stops the engines and closes the pane. The host then shuts its
     * schedulers, drops what it still has queued on the UI thread and
     * removes its map groups.
     */
    public void stop() {
        running = false;
        e.tfr.setListener(null);
        e.tfr.stop();
        e.nas.setListener(null);
        e.nas.stop();
        e.gps.setListener(null);
        e.gps.stop();
        for (NoticeEngine n : e.notices) {
            n.setListener(null);
            n.stop();
        }
        e.air.setListener(null);
        e.air.stop();
        if (pane != null && pane.isVisible())
            pane.close();
        paneOpen = false;
        pane = null;
    }

    // ---- engines --------------------------------------------------------

    private void onSnapshotMain(Snapshot s) {
        if (!running)
            return;
        latest = s;
        redraw();
        // The list's ticks also move the notices on: some start, some end.
        if (clock.now() - noticesMs >= Tuning.TICK_MS)
            replanNotices();
        // The list work (distances etc.) only while the pane is on screen;
        // showPane() hands it the latest snapshot when it opens.
        if (pane != null && pane.isVisible())
            pane.update(s);
        if (!s.newIds.isEmpty())
            alerts.newTfrs(s, securityOnly, new Format(clock.zone()));
    }

    private void onNasMain(NasSnapshot s) {
        if (!running)
            return;
        latestNas = s;
        if (pane != null && pane.isVisible())
            pane.updateNas(s);
        if (s.fromCache)
            return; // the saved copy at start-up never alerts
        try {
            alerts.nas(s, new Format(clock.zone()));
        } catch (RuntimeException ex) {
            log.e("airspace alert failed", ex);
        }
    }

    private void onAirMain(AirspaceSnapshot s) {
        if (!running)
            return;
        latestAir = s;
        redrawAir();
        if (pane != null && paneOpen)
            pane.updateAirspace(s);
    }

    private void onGpsMain(GpsSnapshot s) {
        if (!running)
            return;
        latestGps = s;
        redrawGps();
        if (pane != null && paneOpen)
            pane.updateGps(s);
    }

    private void onNoticesMain(NoticeSnapshot s) {
        if (!running)
            return;
        latestNotices.put(s.feed, s);
        noticeShapes.put(s.feed, Overlays.noticeShapes(s, clock.now()));
        redrawNotices();
        if (pane != null && paneOpen)
            pane.updateNotices(s);
    }

    // ---- map ------------------------------------------------------------

    /** The map moved (any thread): look at the view once it settles. */
    public void mapMoved() {
        ui.post(new Runnable() {
            @Override
            public void run() {
                if (!viewQueued && running) {
                    viewQueued = true;
                    ui.postDelayed(viewCheck, VIEW_SETTLE_MS);
                }
            }
        });
    }

    /** A map item was tapped: opens the pane on what the plugin's shape shows. */
    public void mapTapped(String uid) {
        if (uid == null || !running)
            return;
        switch (Overlays.tapKind(uid)) {
            case AIRSPACE:
                if (showPane())
                    pane.showAirDetail(Overlays.tapOwner(uid));
                break;
            case GPS:
                if (showPane())
                    pane.showPage(Pages.PAGE_GPS);
                break;
            case NOTICE:
                if (showPane())
                    pane.showNotice(Overlays.tapOwner(uid));
                break;
            case TFR:
                if (showPane())
                    pane.showDetail(Overlays.tapOwner(uid));
                break;
            default:
                break;
        }
    }

    /** The map stopped moving: hand the view to the drone grid and redraw. */
    private void onViewChanged() {
        if (!running)
            return;
        double[] b = viewBounds();
        if (b != null && airOn.contains(AirLayer.UAS_GRID))
            e.air.setView(b[0], b[1], b[2], b[3]);
        redrawAir();
        redrawGps();
        redrawNotices();
    }

    /** {south, west, north, east} of the view; whole width across 180°. */
    private double[] viewBounds() {
        double[] b = map.bounds();
        if (b == null || Double.isNaN(b[0]) || Double.isNaN(b[2]))
            return null;
        double w = b[1], east = b[3];
        if (w > east) {
            w = -180;
            east = 180;
        }
        return new double[] { b[0], w, b[2], east };
    }

    /** Draw the latest TFRs, if switched on. */
    private void redraw() {
        if (!running)
            return;
        try {
            layers.tfrs(Overlays.tfrs(mapVisible ? latest : null, securityOnly));
        } catch (RuntimeException ex) {
            log.e("map update failed", ex);
        }
    }

    /** Which notices are in force has to be looked at again. */
    private void replanNotices() {
        noticesMs = clock.now();
        for (NoticeSnapshot s : latestNotices.values())
            noticeShapes.put(s.feed, Overlays.noticeShapes(s, noticesMs));
        redrawNotices();
    }

    /** Draw the notices in the view, of the sources switched on. */
    private void redrawNotices() {
        if (!running || e.notices.isEmpty())
            return;
        try {
            List<Overlays.NoticeShapes> on = new ArrayList<>();
            for (Map.Entry<Feed, Overlays.NoticeShapes> n : noticeShapes.entrySet())
                if (feedsOn.contains(n.getKey()))
                    on.add(n.getValue());
            layers.notices(Overlays.notices(on, viewBounds(), map.resolution()));
        } catch (RuntimeException ex) {
            log.e("notice draw failed", ex);
        }
    }

    private void redrawAir() {
        if (!running)
            return;
        try {
            double[] b = viewBounds();
            if (latestAir != null && b != null)
                layers.airspace(Overlays.airspace(latestAir.features, b[0], b[1], b[2], b[3],
                        map.resolution()));
            else
                layers.airspace(new ArrayList<OverlayShape>());
        } catch (RuntimeException ex) {
            log.e("airspace draw failed", ex);
        }
    }

    private void redrawGps() {
        if (!running)
            return;
        try {
            double[] b = viewBounds();
            if (gpsLayer && latestGps != null && b != null)
                layers.gps(Overlays.gps(latestGps.grid, b[0], b[1], b[2], b[3],
                        map.resolution()));
            else
                layers.gps(new ArrayList<OverlayShape>());
        } catch (RuntimeException ex) {
            log.e("GPS draw failed", ex);
        }
    }

    // ---- pane -----------------------------------------------------------

    /** Opens the pane (the toolbar button, or a map tap); false if it can't be shown. */
    public boolean showPane() {
        if (!running || !panes.canShow())
            return false;
        if (pane == null)
            pane = panes.create(this, mapVisible, labelsVisible, securityOnly, showEnded,
                    gpsLayer);
        if (latest != null)
            pane.update(latest);
        if (latestNas != null)
            pane.updateNas(latestNas);
        if (latestGps != null)
            pane.updateGps(latestGps);
        if (latestAir != null)
            pane.updateAirspace(latestAir);
        for (NoticeSnapshot s : latestNotices.values())
            pane.updateNotices(s);
        if (!pane.isVisible()) {
            pane.showPage(Pages.PAGE_HOME);
            pane.show(new PaneHost.Visibility() {
                @Override
                public void changed(final boolean visible) {
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            paneOpen = visible;
                        }
                    });
                }
            });
        }
        paneOpen = true;
        e.tfr.republish();
        return true;
    }

    // ---- what the pane's taps ask (TfrApp.Host) --------------------------

    @Override
    public void refresh() {
        if (!running)
            return;
        e.tfr.refreshNow();
        e.nas.refreshNow();
        e.gps.refreshNow();
        for (NoticeEngine n : e.notices)
            n.refreshNow();
    }

    @Override
    public void panTo(double lat, double lon) {
        map.panTo(lat, lon);
    }

    @Override
    public void zoomTo(double south, double west, double north, double east) {
        map.fit(Arrays.asList(new LatLon(south, west), new LatLon(north, east)));
    }

    @Override
    public void onPage(int page) {
        // Nothing to remember: the pane always opens on Home.
    }

    /** Where the GPS page looks: you, else the map centre. */
    @Override
    public LatLon where() {
        LatLon s = position.self();
        if (s != null)
            return s;
        return map.center();
    }

    @Override
    public void setGpsLayer(boolean on) {
        gpsLayer = on;
        settings.putBoolean(Prefs.GPS_LAYER, on);
        redrawGps();
    }

    @Override
    public boolean feedOn(Feed f) {
        return feedsOn.contains(f);
    }

    /** Off the map; its list is still kept up to date, for when it is switched on. */
    @Override
    public void setFeedOn(Feed f, boolean on) {
        if (on)
            feedsOn.add(f);
        else
            feedsOn.remove(f);
        settings.putBoolean(Prefs.notices(f), on);
        redrawNotices();
    }

    @Override
    public void setAirLayer(AirLayer l, boolean on) {
        if (on)
            airOn.add(l);
        else
            airOn.remove(l);
        settings.putBoolean(Prefs.AIR + l.name(), on);
        if (running) {
            e.air.setEnabled(airOn);
            onViewChanged();
        }
    }

    @Override
    public void refreshAirspace() {
        if (running)
            e.air.refreshNow();
    }

    @Override
    public void setSecurityOnly(boolean on) {
        securityOnly = on;
        settings.putBoolean(Prefs.SECURITY_ONLY, on);
        redraw();
    }

    @Override
    public void setMapVisible(boolean on) {
        mapVisible = on;
        settings.putBoolean(Prefs.MAP_VISIBLE, on);
        redraw();
    }

    @Override
    public void setLabelsVisible(boolean on) {
        labelsVisible = on;
        settings.putBoolean(Prefs.LABELS_VISIBLE, on);
        if (running)
            layers.labelsVisible(on);
        redraw();
        redrawNotices();
    }

    @Override
    public boolean isCollapsed(Rows.Box box) {
        return settings.getBoolean(Prefs.COLLAPSED + box.name(), box.collapsedByDefault);
    }

    @Override
    public void setCollapsed(Rows.Box box, boolean collapsed) {
        settings.putBoolean(Prefs.COLLAPSED + box.name(), collapsed);
    }

    @Override
    public void setShowEnded(boolean on) {
        showEnded = on;
        settings.putBoolean(Prefs.SHOW_ENDED, on);
    }

    /** Zooms the map to a TFR's outlines; false if there are none. */
    @Override
    public boolean goTo(String id) {
        Snapshot s = latest;
        if (s == null)
            return false;
        Snapshot.Item it = s.find(id);
        if (it == null || it.tfr == null)
            return false;
        List<LatLon> pts = new ArrayList<>();
        for (TfrArea a : it.tfr.areas)
            pts.addAll(a.outline);
        if (pts.isEmpty())
            return false;
        return map.fit(pts);
    }

    @Override
    public LatLon self() {
        return position.self();
    }

    private static <T> T nonNull(T t) {
        if (t == null)
            throw new NullPointerException();
        return t;
    }
}
