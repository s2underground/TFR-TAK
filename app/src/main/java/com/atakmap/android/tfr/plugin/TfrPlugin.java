package com.atakmap.android.tfr.plugin;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;

import com.atak.plugins.impl.PluginContextProvider;
import com.atakmap.android.maps.Base64MapDataRef;
import com.atakmap.android.maps.MapEvent;
import com.atakmap.android.maps.MapEventDispatcher;
import com.atakmap.android.maps.MapItem;
import com.atakmap.android.maps.MapView;
import com.atakmap.android.maps.Marker;
import com.atakmap.android.preference.AtakPreferences;
import com.atakmap.android.tfr.plugin.atak.MapLayer;
import com.atakmap.android.tfr.plugin.atak.ShapeGroup;
import com.atakmap.android.tfr.plugin.core.Boundary;
import com.atakmap.android.tfr.plugin.core.Geo;
import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.Schedule;
import com.atakmap.android.tfr.plugin.core.Tfr;
import com.atakmap.android.tfr.plugin.core.TfrArea;
import com.atakmap.android.tfr.plugin.core.airspace.AirLayer;
import com.atakmap.android.tfr.plugin.core.engine.AirspaceSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.AirspaceStore;
import com.atakmap.android.tfr.plugin.core.engine.GpsMonitor;
import com.atakmap.android.tfr.plugin.core.engine.GpsSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.NasMonitor;
import com.atakmap.android.tfr.plugin.core.engine.NasSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.Snapshot;
import com.atakmap.android.tfr.plugin.core.engine.TfrEngine;
import com.atakmap.android.tfr.plugin.core.nas.AirportEvent;
import com.atakmap.android.tfr.plugin.core.nas.National;
import com.atakmap.android.tfr.plugin.core.overlay.OverlayShape;
import com.atakmap.android.tfr.plugin.core.overlay.Overlays;
import com.atakmap.android.tfr.plugin.core.present.Format;
import com.atakmap.android.tfr.plugin.core.present.Rows;
import com.atakmap.android.tfr.plugin.jvm.ArcGisClient;
import com.atakmap.android.tfr.plugin.jvm.DailyClient;
import com.atakmap.android.tfr.plugin.jvm.ExecutorScheduler;
import com.atakmap.android.tfr.plugin.jvm.HttpFaaClient;
import com.atakmap.android.tfr.plugin.jvm.NasClient;
import com.atakmap.android.tfr.plugin.ui.TfrPane;
import com.atakmap.android.util.ATAKUtilities;
import com.atakmap.android.util.NotificationUtil;
import com.atakmap.coremap.filesystem.FileSystemUtils;
import com.atakmap.coremap.log.Log;
import com.atakmap.coremap.maps.coords.GeoBounds;
import com.atakmap.coremap.maps.coords.GeoPoint;
import com.atakmap.map.AtakMapView;

import gov.tak.api.plugin.IPlugin;
import gov.tak.api.plugin.IServiceController;
import gov.tak.api.ui.IHostUIService;
import gov.tak.api.ui.Pane;
import gov.tak.api.ui.PaneBuilder;
import gov.tak.api.ui.ToolbarItem;
import gov.tak.api.ui.ToolbarItemAdapter;
import gov.tak.platform.marshal.MarshalManager;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TimeZone;

/**
 * TFR-TAK: FAA Temporary Flight Restrictions on the ATAK map, read directly
 * from tfr.faa.gov, plus national airspace status, permanent airspace layers
 * (FAA ADDS) and yesterday's worldwide GPS quality (s2underground
 * gps-quality-daily). No server of our own in the loop and nothing about the
 * user is sent; the last data received is cached on the device.
 */
public final class TfrPlugin implements IPlugin {

    private static final String TAG = "TfrPlugin";
    static final String PREF_SECURITY_ONLY = "tfrtak.securityOnly";
    static final String PREF_SHOW_ENDED = "tfrtak.showEnded";
    static final String PREF_MAP_VISIBLE = "tfrtak.mapVisible";
    static final String PREF_LABELS_VISIBLE = "tfrtak.labelsVisible";
    static final String PREF_COLLAPSED = "tfrtak.collapsed.";
    static final String PREF_ALERT_NM = "tfrtak.alertNm";
    static final String PREF_GPS_LAYER = "tfrtak.gpsLayer";
    /** + layer name: an airspace layer is on. */
    static final String PREF_AIR = "tfrtak.air.";
    static final int DEFAULT_ALERT_NM = 50;
    private static final int NOTIFY_BASE = 0x7F70;

    private Context pluginContext;
    private final IHostUIService uiService;
    private final ToolbarItem toolbarItem;
    private Pane pane;
    private TfrPane controller;

    private MapView mapView;
    private MapLayer layer;
    private TfrEngine engine;
    private NasMonitor nasMonitor;
    private ExecutorScheduler nasSched;
    private NasSnapshot latestNas;
    /** Airport ground stops / closures already alerted (key). */
    private final Set<String> alertedAirports = new HashSet<>();
    private boolean nasFirst = true;
    private SharedPreferences prefs;
    private MapEventDispatcher.MapEventDispatchListener clickListener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Snapshot latest;
    private boolean securityOnly, showEnded, mapVisible, labelsVisible;
    /** Pane on screen (from its lifecycle callbacks). */
    private boolean paneOpen;

    // 1.2: airspace layers and GPS quality
    private AirspaceStore airStore;
    private ExecutorScheduler airSched;
    private ShapeGroup airGroup;
    private AirspaceSnapshot latestAir;
    private final Set<AirLayer> airOn = EnumSet.noneOf(AirLayer.class);
    private GpsMonitor gpsMonitor;
    private ExecutorScheduler gpsSched;
    private ShapeGroup gpsGroup;
    private GpsSnapshot latestGps;
    private boolean gpsLayer;
    /** A view check is already queued (map moves come in bursts). */
    private boolean viewQueued;

    private final Runnable viewCheck = new Runnable() {
        @Override
        public void run() {
            viewQueued = false;
            onViewChanged();
        }
    };

    /** Called on the GL thread: hop to main, then settle for 300 ms. */
    private final AtakMapView.OnMapMovedListener mapMoved = new AtakMapView.OnMapMovedListener() {
        @Override
        public void onMapMoved(AtakMapView view, boolean animate) {
            main.post(new Runnable() {
                @Override
                public void run() {
                    if (!viewQueued && mapView != null) {
                        viewQueued = true;
                        main.postDelayed(viewCheck, 300);
                    }
                }
            });
        }
    };

    public TfrPlugin(IServiceController serviceController) {
        final PluginContextProvider ctxProvider = serviceController
                .getService(PluginContextProvider.class);
        if (ctxProvider != null) {
            pluginContext = ctxProvider.getPluginContext();
            pluginContext.setTheme(R.style.ATAKPluginTheme);
        }
        uiService = serviceController.getService(IHostUIService.class);
        toolbarItem = new ToolbarItem.Builder(
                pluginContext.getString(R.string.app_name),
                MarshalManager.marshal(icon(), Drawable.class,
                        gov.tak.api.commons.graphics.Bitmap.class))
                .setListener(new ToolbarItemAdapter() {
                    @Override
                    public void onClick(ToolbarItem item) {
                        showPane();
                    }
                }).setIdentifier(pluginContext.getPackageName())
                .build();
    }

    private Drawable icon() {
        return pluginContext.getResources().getDrawable(R.drawable.ic_launcher,
                pluginContext.getTheme());
    }

    @Override
    public void onStart() {
        mapView = MapView.getMapView();
        prefs = AtakPreferences.getInstance(mapView.getContext()).getSharedPrefs();
        securityOnly = prefs.getBoolean(PREF_SECURITY_ONLY, false);
        showEnded = prefs.getBoolean(PREF_SHOW_ENDED, false);
        mapVisible = prefs.getBoolean(PREF_MAP_VISIBLE, true);
        labelsVisible = prefs.getBoolean(PREF_LABELS_VISIBLE, true);
        gpsLayer = prefs.getBoolean(PREF_GPS_LAYER, false);
        for (AirLayer l : AirLayer.values())
            if (prefs.getBoolean(PREF_AIR + l.name(), l.defaultOn))
                airOn.add(l);
        if (uiService != null)
            uiService.addToolbarItem(toolbarItem);

        layer = new MapLayer(mapView, iconUri());
        layer.setLabelsVisible(labelsVisible);

        clickListener = new MapEventDispatcher.MapEventDispatchListener() {
            @Override
            public void onMapEvent(MapEvent event) {
                MapItem item = event.getItem();
                String uid = item == null ? null : item.getUID();
                if (uid == null)
                    return;
                switch (Overlays.tapKind(uid)) {
                    case AIRSPACE:
                        if (showPane())
                            controller.showAirDetail(Overlays.tapOwner(uid));
                        break;
                    case GPS:
                        if (showPane())
                            controller.showPage(TfrPane.PAGE_GPS);
                        break;
                    case TFR:
                        if (showPane())
                            controller.showDetail(Overlays.tapOwner(uid));
                        break;
                    default:
                        break;
                }
            }
        };
        mapView.getMapEventDispatcher().addMapEventListener(MapEvent.ITEM_CLICK,
                clickListener);

        File cache = FileSystemUtils.getItem("tools/tfrtak");
        engine = new TfrEngine(new ExecutorScheduler(),
                new HttpFaaClient(version()), cache);
        engine.setListener(new TfrEngine.Listener() {
            @Override
            public void onSnapshot(final Snapshot s) {
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        onSnapshotMain(s);
                    }
                });
            }
        });
        engine.start();

        // National airspace status (1.1): NAS Status + Command Center.
        final NasClient nc = new NasClient(version());
        nasSched = new ExecutorScheduler();
        nasMonitor = new NasMonitor(nasSched, new NasMonitor.Source() {
            @Override
            public byte[] airportEvents() throws IOException {
                return nc.airportEvents();
            }

            @Override
            public byte[] advisoryList(int date) throws IOException {
                return nc.advisoryList(date);
            }

            @Override
            public byte[] advisoryText(int date, int number)
                    throws IOException {
                return nc.advisoryText(date, number);
            }
        }, new File(cache, "nas"));
        nasMonitor.setListener(new NasMonitor.Listener() {
            @Override
            public void onNas(final NasSnapshot s) {
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        onNasMain(s);
                    }
                });
            }
        });
        nasMonitor.start();

        // Airspace layers (1.2): FAA ADDS, saved for offline use.
        airGroup = new ShapeGroup(mapView, Overlays.GROUP_AIRSPACE, iconUri());
        gpsGroup = new ShapeGroup(mapView, Overlays.GROUP_GPS, iconUri());
        final ArcGisClient ac = new ArcGisClient(version());
        airSched = new ExecutorScheduler();
        airStore = new AirspaceStore(airSched, new AirspaceStore.Source() {
            @Override
            public byte[] page(AirLayer.Source s, int offset) throws IOException {
                return ac.page(s, offset);
            }

            @Override
            public byte[] box(AirLayer.Source s, double south, double west,
                    double north, double east, int offset) throws IOException {
                return ac.box(s, south, west, north, east, offset);
            }
        }, new File(cache, "airspace"));
        airStore.setListener(new AirspaceStore.Listener() {
            @Override
            public void onAirspace(final AirspaceSnapshot s) {
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        onAirMain(s);
                    }
                });
            }
        });
        airStore.setEnabled(airOn);

        // GPS quality (1.2): one daily file, the same for every device.
        gpsSched = new ExecutorScheduler();
        final DailyClient dc = new DailyClient(version());
        gpsMonitor = new GpsMonitor(gpsSched, new GpsMonitor.Source() {
            @Override
            public byte[] latest() throws IOException {
                return dc.latest();
            }
        }, new File(cache, "gps"));
        gpsMonitor.setListener(new GpsMonitor.Listener() {
            @Override
            public void onGps(final GpsSnapshot s) {
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        onGpsMain(s);
                    }
                });
            }
        });
        gpsMonitor.start();
        mapView.addOnMapMovedListener(mapMoved);
        main.postDelayed(viewCheck, 2000);
    }

    private void onAirMain(AirspaceSnapshot s) {
        if (layer == null)
            return; // stopped
        latestAir = s;
        redrawAir();
        if (controller != null && paneOpen)
            controller.updateAirspace(s);
    }

    private void onGpsMain(GpsSnapshot s) {
        if (layer == null)
            return; // stopped
        latestGps = s;
        redrawGps();
        if (controller != null && paneOpen)
            controller.updateGps(s);
    }

    /** The map stopped moving: hand the view to the drone grid and redraw. */
    private void onViewChanged() {
        if (mapView == null || airStore == null)
            return;
        double[] b = viewBounds();
        if (b != null && airOn.contains(AirLayer.UAS_GRID))
            airStore.setView(b[0], b[1], b[2], b[3]);
        redrawAir();
        redrawGps();
    }

    /** {south, west, north, east} of the view; whole width across 180°. */
    private double[] viewBounds() {
        try {
            GeoBounds b = mapView.getBounds();
            if (b == null || Double.isNaN(b.getSouth())
                    || Double.isNaN(b.getNorth()))
                return null;
            double w = b.getWest(), e = b.getEast();
            if (w > e) {
                w = -180;
                e = 180;
            }
            return new double[] { b.getSouth(), w, b.getNorth(), e };
        } catch (RuntimeException e) {
            return null;
        }
    }

    private void redrawAir() {
        if (airGroup == null)
            return;
        try {
            double[] b = viewBounds();
            if (latestAir != null && b != null)
                airGroup.apply(Overlays.airspace(latestAir.features, b[0],
                        b[1], b[2], b[3], mapView.getMapResolution()));
            else
                airGroup.apply(new ArrayList<OverlayShape>());
        } catch (RuntimeException e) {
            Log.e(TAG, "airspace draw failed", e);
        }
    }

    private void redrawGps() {
        if (gpsGroup == null)
            return;
        try {
            double[] b = viewBounds();
            if (gpsLayer && latestGps != null && b != null)
                gpsGroup.apply(Overlays.gps(latestGps.grid, b[0], b[1], b[2],
                        b[3], mapView.getMapResolution()));
            else
                gpsGroup.apply(new ArrayList<OverlayShape>());
        } catch (RuntimeException e) {
            Log.e(TAG, "GPS draw failed", e);
        }
    }

    /** Where the GPS page looks: self, else the map centre. */
    private LatLon gpsWhere() {
        LatLon s = self();
        if (s != null)
            return s;
        try {
            GeoPoint c = mapView.getCenterPoint().get();
            return c == null ? null : new LatLon(c.getLatitude(), c.getLongitude());
        } catch (RuntimeException e) {
            return null;
        }
    }

    private void onNasMain(NasSnapshot s) {
        if (layer == null)
            return; // stopped
        latestNas = s;
        if (controller != null && pane != null && uiService != null
                && uiService.isPaneVisible(pane))
            controller.updateNas(s);
        if (s.fromCache)
            return; // the saved copy at start-up never alerts
        try {
            alertNas(s);
        } catch (RuntimeException e) {
            Log.e(TAG, "airspace alert failed", e);
        }
    }

    /**
     * Notifies about national Command Center events first seen now (not on
     * the first load), and airport ground stops / closures within the alert
     * distance that weren't there before.
     */
    private void alertNas(NasSnapshot s) {
        for (National.Event e : s.newNational) {
            String title = (e.kind.severe ? "NATIONAL: " : "National: ")
                    + e.advisory.title;
            String msg = "FAA Command Center advisory " + e.advisory.number
                    + (e.text != null && e.text.eventEndMs > 0
                            ? " · planned to " + new Format(TimeZone.getDefault())
                                    .zulu(e.text.eventEndMs)
                            : "");
            notify(NOTIFY_BASE + 500 + e.kind.ordinal(), e.kind.severe, title,
                    msg);
        }
        int nm = prefs.getInt(PREF_ALERT_NM, DEFAULT_ALERT_NM);
        LatLon self = self();
        if (s.airportsOkMs <= 0)
            return; // no airport data yet: nothing to compare against
        boolean first = nasFirst;
        nasFirst = false;
        Set<String> now = new HashSet<>();
        for (AirportEvent e : s.airports) {
            if (e.type != AirportEvent.Type.GROUND_STOP
                    && !(e.type == AirportEvent.Type.CLOSED && !e.partial))
                continue;
            now.add(e.key());
            if (first || alertedAirports.contains(e.key()) || self == null
                    || nm <= 0 || Double.isNaN(e.lat))
                continue;
            double d = Geo.distance(self, new LatLon(e.lat, e.lon));
            if (d > nm * Geo.METERS_PER_NM)
                continue;
            notify(NOTIFY_BASE + 600 + Math.abs(e.key().hashCode() % 300), true,
                    e.type.label + ": " + e.airport + ", "
                            + Format.distance(d) + " from you",
                    e.what + (e.reason.isEmpty() ? "" : " · " + e.reason));
        }
        alertedAirports.retainAll(now);
        alertedAirports.addAll(now);
    }

    private void notify(int id, boolean red, String title, String msg) {
        try {
            NotificationUtil.getInstance().postNotification(id,
                    red ? NotificationUtil.GeneralIcon.STATUS_RED.getID()
                            : NotificationUtil.GeneralIcon.STATUS_YELLOW.getID(),
                    red ? NotificationUtil.RED : NotificationUtil.YELLOW, title,
                    msg, msg);
        } catch (RuntimeException e) {
            Log.e(TAG, "notification failed", e);
        }
    }

    /**
     * The plugin icon as a base64:// URI (URL-safe, no wrap: the flags ATAK
     * decodes with). android.resource:// URIs would be resolved with ATAK's
     * own context and load nothing (lesson from Blast).
     */
    private String iconUri() {
        try {
            android.graphics.Bitmap bmp = android.graphics.BitmapFactory
                    .decodeResource(pluginContext.getResources(),
                            R.drawable.ic_launcher);
            if (bmp == null)
                return null;
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out);
            return Base64MapDataRef.toUri(android.util.Base64.encodeToString(
                    out.toByteArray(),
                    android.util.Base64.URL_SAFE | android.util.Base64.NO_WRAP));
        } catch (RuntimeException e) {
            Log.e(TAG, "icon not loaded", e);
            return null;
        }
    }

    private String version() {
        try {
            String v = pluginContext.getString(R.string.versionName);
            int sp = v.indexOf(' ');
            return sp > 0 ? v.substring(0, sp) : v;
        } catch (RuntimeException e) {
            return "dev";
        }
    }

    @Override
    public void onStop() {
        if (engine != null) {
            engine.setListener(null);
            engine.stop();
            engine = null;
        }
        if (nasMonitor != null) {
            nasMonitor.setListener(null);
            nasMonitor.stop();
            nasMonitor = null;
        }
        if (nasSched != null) {
            nasSched.shutdown();
            nasSched = null;
        }
        if (gpsMonitor != null) {
            gpsMonitor.setListener(null);
            gpsMonitor.stop();
            gpsMonitor = null;
        }
        if (airStore != null) {
            airStore.setListener(null);
            airStore.stop();
            airStore = null;
        }
        if (gpsSched != null) {
            gpsSched.shutdown();
            gpsSched = null;
        }
        if (airSched != null) {
            airSched.shutdown();
            airSched = null;
        }
        if (mapView != null)
            mapView.removeOnMapMovedListener(mapMoved);
        if (uiService != null) {
            if (pane != null && uiService.isPaneVisible(pane))
                uiService.closePane(pane);
            uiService.removeToolbarItem(toolbarItem);
        }
        if (clickListener != null && mapView != null) {
            mapView.getMapEventDispatcher().removeMapEventListener(
                    MapEvent.ITEM_CLICK, clickListener);
            clickListener = null;
        }
        main.removeCallbacksAndMessages(null);
        if (layer != null) {
            layer.dispose();
            layer = null;
        }
        if (airGroup != null) {
            airGroup.dispose();
            airGroup = null;
        }
        if (gpsGroup != null) {
            gpsGroup.dispose();
            gpsGroup = null;
        }
        paneOpen = false;
        controller = null;
        pane = null;
    }

    private void onSnapshotMain(Snapshot s) {
        if (layer == null)
            return; // stopped
        latest = s;
        redraw();
        // The list work (distances etc.) only while the pane is on screen;
        // showPane() hands it the latest snapshot when it opens.
        if (controller != null && pane != null && uiService != null
                && uiService.isPaneVisible(pane))
            controller.update(s);
        if (!s.newIds.isEmpty())
            alertNew(s);
    }

    /** Draw the latest snapshot, or nothing when TFRs are switched off. */
    private void redraw() {
        if (layer == null)
            return;
        try {
            if (mapVisible && latest != null)
                layer.apply(Overlays.tfrs(latest, securityOnly));
            else
                layer.apply(Overlays.tfrs(null, securityOnly));
        } catch (RuntimeException e) {
            Log.e(TAG, "map update failed", e);
        }
    }

    // ---- alerts -------------------------------------------------------

    /** Notify about newly posted TFRs within the alert distance of self. */
    private void alertNew(Snapshot s) {
        LatLon self = self();
        if (self == null)
            return;
        int nm = prefs.getInt(PREF_ALERT_NM, DEFAULT_ALERT_NM);
        if (nm <= 0)
            return;
        Format f = new Format(TimeZone.getDefault());
        for (String id : s.newIds) {
            Snapshot.Item it = s.find(id);
            if (it == null || it.tfr == null)
                continue;
            Tfr t = it.tfr;
            if (securityOnly && !t.category.isSecurity())
                continue;
            if (t.stateAt(s.nowMs) == Schedule.State.EXPIRED)
                continue;
            double best = Double.NaN;
            for (TfrArea a : t.areas)
                if (a.hasOutline()) {
                    double d = Boundary.distanceTo(a.outline, self);
                    if (Double.isNaN(best) || d < best)
                        best = d;
                }
            if (Double.isNaN(best) || best > nm * Geo.METERS_PER_NM)
                continue;
            Schedule.State st = t.stateAt(s.nowMs);
            String when = st == Schedule.State.ACTIVE ? "active now"
                    : "starts " + f.when(t.nextChange(s.nowMs));
            String title = "New TFR: " + t.category.label + ", "
                    + Format.distance(best)
                    + (best <= 0 ? " your position" : " from you");
            String msg = t.place() + " · FDC " + t.id + " · " + when;
            try {
                NotificationUtil.getInstance().postNotification(
                        NOTIFY_BASE + Math.abs(id.hashCode() % 1000),
                        NotificationUtil.GeneralIcon.STATUS_RED.getID(),
                        NotificationUtil.RED, title, msg, msg);
            } catch (RuntimeException e) {
                Log.e(TAG, "notification failed", e);
            }
        }
    }

    // ---- pane and actions -----------------------------------------------

    private LatLon self() {
        if (mapView == null)
            return null;
        Marker m = mapView.getSelfMarker();
        if (m == null)
            return null;
        GeoPoint p = m.getPoint();
        if (p == null || !p.isValid()
                || (p.getLatitude() == 0 && p.getLongitude() == 0))
            return null;
        return new LatLon(p.getLatitude(), p.getLongitude());
    }

    private boolean showPane() {
        if (uiService == null || mapView == null)
            return false;
        if (pane == null) {
            controller = new TfrPane(pluginContext, new TfrPane.Actions() {
                @Override
                public void refresh() {
                    if (engine != null)
                        engine.refreshNow();
                    if (nasMonitor != null)
                        nasMonitor.refreshNow();
                    if (gpsMonitor != null)
                        gpsMonitor.refreshNow();
                }

                @Override
                public void panTo(double lat, double lon) {
                    if (mapView != null)
                        com.atakmap.map.CameraController.Programmatic.panTo(
                                mapView.getRenderer3(), new GeoPoint(lat, lon),
                                true);
                }

                @Override
                public void zoomTo(double s, double w, double n, double e) {
                    if (mapView != null)
                        ATAKUtilities.scaleToFit(mapView, new GeoPoint[] {
                                new GeoPoint(s, w), new GeoPoint(n, e) },
                                mapView.getWidth(), mapView.getHeight());
                }

                @Override
                public void onPage(int page) {
                    // Nothing to remember: the pane always opens on Home.
                }

                @Override
                public LatLon where() {
                    return gpsWhere();
                }

                @Override
                public void setGpsLayer(boolean on) {
                    gpsLayer = on;
                    prefs.edit().putBoolean(PREF_GPS_LAYER, on).apply();
                    redrawGps();
                }

                @Override
                public void setAirLayer(AirLayer l, boolean on) {
                    if (on)
                        airOn.add(l);
                    else
                        airOn.remove(l);
                    prefs.edit().putBoolean(PREF_AIR + l.name(), on).apply();
                    if (airStore != null) {
                        airStore.setEnabled(airOn);
                        onViewChanged();
                    }
                }

                @Override
                public void refreshAirspace() {
                    if (airStore != null)
                        airStore.refreshNow();
                }

                @Override
                public void setSecurityOnly(boolean on) {
                    securityOnly = on;
                    prefs.edit().putBoolean(PREF_SECURITY_ONLY, on).apply();
                    redraw();
                }

                @Override
                public void setMapVisible(boolean on) {
                    mapVisible = on;
                    prefs.edit().putBoolean(PREF_MAP_VISIBLE, on).apply();
                    redraw();
                }

                @Override
                public void setLabelsVisible(boolean on) {
                    labelsVisible = on;
                    prefs.edit().putBoolean(PREF_LABELS_VISIBLE, on).apply();
                    if (layer != null)
                        layer.setLabelsVisible(on);
                    redraw();
                }

                @Override
                public boolean isCollapsed(Rows.Box box) {
                    return prefs.getBoolean(PREF_COLLAPSED + box.name(),
                            box.collapsedByDefault);
                }

                @Override
                public void setCollapsed(Rows.Box box, boolean collapsed) {
                    prefs.edit().putBoolean(PREF_COLLAPSED + box.name(),
                            collapsed).apply();
                }

                @Override
                public void setShowEnded(boolean on) {
                    showEnded = on;
                    prefs.edit().putBoolean(PREF_SHOW_ENDED, on).apply();
                }

                @Override
                public boolean goTo(String id) {
                    return TfrPlugin.this.zoomTo(id);
                }

                @Override
                public LatLon self() {
                    return TfrPlugin.this.self();
                }
            }, mapVisible, labelsVisible, securityOnly, showEnded, gpsLayer);
            pane = new PaneBuilder(controller.getView())
                    .setMetaValue(Pane.RELATIVE_LOCATION, Pane.Location.Default)
                    .setMetaValue(Pane.PREFERRED_WIDTH_RATIO, 0.45D)
                    .setMetaValue(Pane.PREFERRED_HEIGHT_RATIO, 0.6D)
                    .build();
        }
        if (latest != null)
            controller.update(latest);
        if (latestNas != null)
            controller.updateNas(latestNas);
        if (latestGps != null)
            controller.updateGps(latestGps);
        if (latestAir != null)
            controller.updateAirspace(latestAir);
        if (!uiService.isPaneVisible(pane)) {
            controller.showPage(TfrPane.PAGE_HOME);
            uiService.showPane(pane, new IHostUIService.IPaneLifecycleListener() {
                @Override
                public void onPaneVisible(final boolean visible) {
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            paneOpen = visible;
                        }
                    });
                }

                @Override
                public void onPaneClose() {
                    main.post(new Runnable() {
                        @Override
                        public void run() {
                            paneOpen = false;
                        }
                    });
                }
            });
        }
        paneOpen = true;
        if (engine != null)
            engine.republish();
        return true;
    }

    private boolean zoomTo(String id) {
        Snapshot s = latest;
        if (s == null || mapView == null)
            return false;
        Snapshot.Item it = s.find(id);
        if (it == null || it.tfr == null)
            return false;
        List<GeoPoint> pts = new ArrayList<>();
        for (TfrArea a : it.tfr.areas)
            for (LatLon p : a.outline)
                pts.add(new GeoPoint(p.lat, p.lon));
        if (pts.isEmpty())
            return false;
        return ATAKUtilities.scaleToFit(mapView,
                pts.toArray(new GeoPoint[0]), mapView.getWidth(),
                mapView.getHeight());
    }
}
