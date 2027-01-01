package com.atakmap.android.tfr.plugin;

import android.content.Context;
import android.graphics.drawable.Drawable;

import com.atak.plugins.impl.PluginContextProvider;
import com.atakmap.android.maps.Base64MapDataRef;
import com.atakmap.android.maps.MapEvent;
import com.atakmap.android.maps.MapEventDispatcher;
import com.atakmap.android.maps.MapItem;
import com.atakmap.android.maps.MapView;
import com.atakmap.android.preference.AtakPreferences;
import com.atakmap.android.tfr.plugin.atak.AtakLayers;
import com.atakmap.android.tfr.plugin.atak.AtakLog;
import com.atakmap.android.tfr.plugin.atak.AtakMap;
import com.atakmap.android.tfr.plugin.atak.AtakNotifier;
import com.atakmap.android.tfr.plugin.atak.AtakPosition;
import com.atakmap.android.tfr.plugin.atak.AtakSettings;
import com.atakmap.android.tfr.plugin.atak.MainThread;
import com.atakmap.android.tfr.plugin.atak.MapLayer;
import com.atakmap.android.tfr.plugin.atak.ShapeGroup;
import com.atakmap.android.tfr.plugin.core.airspace.AirLayer;
import com.atakmap.android.tfr.plugin.core.app.TfrSession;
import com.atakmap.android.tfr.plugin.core.engine.AirspaceStore;
import com.atakmap.android.tfr.plugin.core.engine.GpsMonitor;
import com.atakmap.android.tfr.plugin.core.engine.NasMonitor;
import com.atakmap.android.tfr.plugin.core.engine.NoticeEngine;
import com.atakmap.android.tfr.plugin.core.engine.NoticeEngines;
import com.atakmap.android.tfr.plugin.core.engine.Scheduler;
import com.atakmap.android.tfr.plugin.core.engine.TfrEngine;
import com.atakmap.android.tfr.plugin.core.overlay.Overlays;
import com.atakmap.android.tfr.plugin.core.region.Atlas;
import com.atakmap.android.tfr.plugin.core.region.Regions;
import com.atakmap.android.tfr.plugin.core.port.Clock;
import com.atakmap.android.tfr.plugin.jvm.ArcGisClient;
import com.atakmap.android.tfr.plugin.jvm.DailyClient;
import com.atakmap.android.tfr.plugin.jvm.ExecutorScheduler;
import com.atakmap.android.tfr.plugin.jvm.HttpFaaClient;
import com.atakmap.android.tfr.plugin.jvm.NasClient;
import com.atakmap.android.tfr.plugin.jvm.NoticeNet;
import com.atakmap.android.tfr.plugin.jvm.SystemClock;
import com.atakmap.android.tfr.plugin.ui.AtakPaneHost;
import com.atakmap.coremap.filesystem.FileSystemUtils;
import com.atakmap.coremap.log.Log;
import com.atakmap.map.AtakMapView;

import gov.tak.api.plugin.IPlugin;
import gov.tak.api.plugin.IServiceController;
import gov.tak.api.ui.IHostUIService;
import gov.tak.api.ui.ToolbarItem;
import gov.tak.api.ui.ToolbarItemAdapter;
import gov.tak.platform.marshal.MarshalManager;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * TFR-TAK: FAA Temporary Flight Restrictions on the ATAK map, read directly
 * from tfr.faa.gov, plus airspace notices from six other publishers (overseas
 * bans, conflict zones, rocket and firing areas, GPS tests, UK NOTAMs, weather
 * warnings), national airspace status, permanent airspace layers (FAA ADDS) and
 * yesterday's worldwide GPS quality (s2underground gps-quality-daily). No server of our own in the loop and nothing about the
 * user is sent; the last data received is cached on the device.
 *
 * <p>Since core refactor step 5b this class only builds the ATAK side of
 * the core's ports and the engines, and hands them to {@link TfrSession},
 * which does everything 1.2's plugin class did.
 */
public final class TfrPlugin implements IPlugin {

    private static final String TAG = "TfrPlugin";
    private Context pluginContext;
    private final IHostUIService uiService;
    private final ToolbarItem toolbarItem;
    private final Clock clock = new SystemClock();

    private MapView mapView;
    private volatile TfrSession session;
    private MainThread main;
    private AtakLayers layers;
    private ExecutorScheduler nasSched, airSched, gpsSched;
    /** One for each source of airspace notices, so a slow one holds up no other. */
    private final List<Scheduler> noticeScheds = new ArrayList<>();
    private MapEventDispatcher.MapEventDispatchListener clickListener;

    /** Called on the GL thread; the session hops to main and waits for the map to settle. */
    private final AtakMapView.OnMapMovedListener mapMoved = new AtakMapView.OnMapMovedListener() {
        @Override
        public void onMapMoved(AtakMapView view, boolean animate) {
            TfrSession s = session;
            if (s != null)
                s.mapMoved();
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
                        TfrSession s = session;
                        if (s != null)
                            s.showPane();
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
        if (uiService != null)
            uiService.addToolbarItem(toolbarItem);

        String icon = iconUri();
        layers = new AtakLayers(new MapLayer(mapView, Overlays.GROUP_TFR, icon),
                new MapLayer(mapView, Overlays.GROUP_NOTICES, icon),
                new MapLayer(mapView, Overlays.GROUP_ZONES, icon),
                new ShapeGroup(mapView, Overlays.GROUP_AIRSPACE, icon),
                new ShapeGroup(mapView, Overlays.GROUP_GPS, icon));
        main = new MainThread();

        File cache = FileSystemUtils.getItem("tools/tfrtak");
        TfrEngine engine = new TfrEngine(new ExecutorScheduler(),
                new HttpFaaClient(version()), cache);

        // National airspace status (1.1): NAS Status + Command Center.
        final NasClient nc = new NasClient(version());
        nasSched = new ExecutorScheduler();
        NasMonitor nas = new NasMonitor(nasSched, new NasMonitor.Source() {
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

        // Airspace layers (1.2): FAA ADDS, saved for offline use.
        final ArcGisClient ac = new ArcGisClient(version());
        airSched = new ExecutorScheduler();
        AirspaceStore air = new AirspaceStore(airSched, new AirspaceStore.Source() {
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

        // GPS quality (1.2): one daily file, the same for every device.
        gpsSched = new ExecutorScheduler();
        final DailyClient dc = new DailyClient(version());
        GpsMonitor gps = new GpsMonitor(gpsSched, new GpsMonitor.Source() {
            @Override
            public byte[] latest() throws IOException {
                return dc.latest();
            }
        }, new File(cache, "gps"));

        // Airspace notices other than TFRs, each source from its own publisher.
        Atlas atlas = new Atlas(new Regions.Opener() {
            @Override
            public InputStream open() throws IOException {
                return pluginContext.getAssets().open("regions.bin");
            }
        });
        List<NoticeEngine> notices = NoticeEngines.all(new NoticeNet(version()),
                new NoticeEngines.Schedulers() {
                    @Override
                    public Scheduler next() {
                        Scheduler s = new ExecutorScheduler();
                        noticeScheds.add(s);
                        return s;
                    }
                }, atlas, new File(cache, "notices"));

        session = new TfrSession(new TfrSession.Engines(engine, nas, air, gps, notices),
                new TfrSession.Ports(
                        new AtakSettings(AtakPreferences.getInstance(mapView.getContext())
                                .getSharedPrefs()),
                        new AtakPosition(mapView), new AtakNotifier(), clock, main,
                        new AtakMap(mapView), layers,
                        new AtakPaneHost(pluginContext, mapView == null ? null
                                : mapView.getContext(), mapView == null ? null : uiService,
                                clock),
                        new AtakLog(TAG)));

        clickListener = new MapEventDispatcher.MapEventDispatchListener() {
            @Override
            public void onMapEvent(MapEvent event) {
                MapItem item = event.getItem();
                TfrSession s = session;
                if (item != null && s != null)
                    s.mapTapped(item.getUID());
            }
        };
        mapView.getMapEventDispatcher().addMapEventListener(MapEvent.ITEM_CLICK,
                clickListener);

        session.start();
        mapView.addOnMapMovedListener(mapMoved);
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
        if (session != null) {
            session.stop();
            session = null;
        }
        if (nasSched != null) {
            nasSched.shutdown();
            nasSched = null;
        }
        if (gpsSched != null) {
            gpsSched.shutdown();
            gpsSched = null;
        }
        for (Scheduler s : noticeScheds)
            s.shutdown();
        noticeScheds.clear();
        if (airSched != null) {
            airSched.shutdown();
            airSched = null;
        }
        if (mapView != null)
            mapView.removeOnMapMovedListener(mapMoved);
        if (uiService != null)
            uiService.removeToolbarItem(toolbarItem);
        if (clickListener != null && mapView != null) {
            mapView.getMapEventDispatcher().removeMapEventListener(
                    MapEvent.ITEM_CLICK, clickListener);
            clickListener = null;
        }
        if (main != null) {
            main.cancelAll();
            main = null;
        }
        if (layers != null) {
            layers.dispose();
            layers = null;
        }
    }
}
