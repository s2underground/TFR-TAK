package com.atakmap.android.tfr.plugin.host;

import com.atakmap.android.tfr.plugin.core.airspace.AirLayer;
import com.atakmap.android.tfr.plugin.core.app.TfrSession;
import com.atakmap.android.tfr.plugin.core.engine.AirspaceStore;
import com.atakmap.android.tfr.plugin.core.engine.FaaClient;
import com.atakmap.android.tfr.plugin.core.engine.GpsMonitor;
import com.atakmap.android.tfr.plugin.core.engine.NasMonitor;
import com.atakmap.android.tfr.plugin.core.engine.NoticeEngine;
import com.atakmap.android.tfr.plugin.core.engine.NoticeEngines;
import com.atakmap.android.tfr.plugin.core.engine.Scheduler;
import com.atakmap.android.tfr.plugin.core.engine.TfrEngine;
import com.atakmap.android.tfr.plugin.core.region.Atlas;
import com.atakmap.android.tfr.plugin.jvm.ArcGisClient;
import com.atakmap.android.tfr.plugin.jvm.DailyClient;
import com.atakmap.android.tfr.plugin.jvm.ExecutorScheduler;
import com.atakmap.android.tfr.plugin.jvm.HttpFaaClient;
import com.atakmap.android.tfr.plugin.jvm.NasClient;
import com.atakmap.android.tfr.plugin.jvm.NoticeNet;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * The engines a host hands to {@link TfrSession}, each on its own
 * background thread, as the ATAK plugin builds them (TfrPlugin.onStart):
 * live, on the plugin's plain-Java network clients, or on the recorded
 * test data ({@link DemoSources}). The cache folder has the same layout as
 * the plugin's tools/tfrtak.
 */
public final class EngineSet {

    public final TfrSession.Engines engines;
    private final List<Scheduler> schedulers;

    private EngineSet(TfrSession.Engines engines, List<Scheduler> schedulers) {
        this.engines = engines;
        this.schedulers = schedulers;
    }

    /** Live data from the FAA, gps-quality-daily and the notices' publishers. */
    public static EngineSet live(File cache, String version) {
        final NasClient nc = new NasClient(version);
        final ArcGisClient ac = new ArcGisClient(version);
        final DailyClient dc = new DailyClient(version);
        return build(cache, null, new HttpFaaClient(version), new NasMonitor.Source() {
            @Override
            public byte[] airportEvents() throws IOException {
                return nc.airportEvents();
            }

            @Override
            public byte[] advisoryList(int date) throws IOException {
                return nc.advisoryList(date);
            }

            @Override
            public byte[] advisoryText(int date, int number) throws IOException {
                return nc.advisoryText(date, number);
            }
        }, new AirspaceStore.Source() {
            @Override
            public byte[] page(AirLayer.Source s, int offset) throws IOException {
                return ac.page(s, offset);
            }

            @Override
            public byte[] box(AirLayer.Source s, double south, double west, double north,
                    double east, int offset) throws IOException {
                return ac.box(s, south, west, north, east, offset);
            }
        }, new GpsMonitor.Source() {
            @Override
            public byte[] latest() throws IOException {
                return dc.latest();
            }
        }, new NoticeNet(version));
    }

    /** The recorded test data, on the demo's time. */
    public static EngineSet demo(File cache, DemoSources d, DemoTime time) {
        return build(cache, time, d.faa(), d.nas(), d.airspace(), d.gps(), d.notices());
    }

    private static EngineSet build(File cache, DemoTime demo, FaaClient faa,
            NasMonitor.Source nasSrc, AirspaceStore.Source airSrc, GpsMonitor.Source gpsSrc,
            NoticeEngines.Sources noticeSrc) {
        for (String d : new String[] { "nas", "airspace", "gps", "notices" })
            new File(cache, d).mkdirs();
        List<Scheduler> all = new ArrayList<>();
        Scheduler tfrSched = sched(all, demo);
        Scheduler nasSched = sched(all, demo);
        Scheduler airSched = sched(all, demo);
        Scheduler gpsSched = sched(all, demo);
        TfrEngine tfr = new TfrEngine(tfrSched, faa, cache);
        NasMonitor nas = new NasMonitor(nasSched, nasSrc, new File(cache, "nas"));
        AirspaceStore air = new AirspaceStore(airSched, airSrc, new File(cache, "airspace"));
        GpsMonitor gps = new GpsMonitor(gpsSched, gpsSrc, new File(cache, "gps"));
        // The region outlines are in the jar, from the plugin's assets.
        Atlas atlas = new Atlas(() -> EngineSet.class.getResourceAsStream("/regions.bin"));
        List<NoticeEngine> notices = NoticeEngines.all(noticeSrc, () -> sched(all, demo), atlas,
                new File(cache, "notices"));
        return new EngineSet(new TfrSession.Engines(tfr, nas, air, gps, notices), all);
    }

    private static Scheduler sched(List<Scheduler> all, DemoTime demo) {
        Scheduler s = new ExecutorScheduler();
        if (demo != null)
            s = demo.scheduler(s);
        all.add(s);
        return s;
    }

    /** After {@link TfrSession#stop()}: ends the background threads. */
    public void shutdown() {
        for (Scheduler s : schedulers)
            s.shutdown();
    }
}
