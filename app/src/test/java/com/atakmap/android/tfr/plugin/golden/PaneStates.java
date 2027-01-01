package com.atakmap.android.tfr.plugin.golden;

import com.atakmap.android.tfr.plugin.core.Fixtures;
import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.airspace.AirFeature;
import com.atakmap.android.tfr.plugin.core.airspace.AirLayer;
import com.atakmap.android.tfr.plugin.core.app.TfrApp;
import com.atakmap.android.tfr.plugin.core.engine.AirspaceSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.GpsSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.NasSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.NoticeEngine;
import com.atakmap.android.tfr.plugin.core.engine.NoticeEngines;
import com.atakmap.android.tfr.plugin.core.engine.NoticeSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.Scheduler;
import com.atakmap.android.tfr.plugin.core.engine.PaneFixtures;
import com.atakmap.android.tfr.plugin.core.engine.Snapshot;
import com.atakmap.android.tfr.plugin.core.engine.TfrEngine;
import com.atakmap.android.tfr.plugin.core.gps.DailyGrid;
import com.atakmap.android.tfr.plugin.core.nas.AirportEvent;
import com.atakmap.android.tfr.plugin.core.nas.National;
import com.atakmap.android.tfr.plugin.core.notice.Feed;
import com.atakmap.android.tfr.plugin.core.notice.NoticeFixtures;
import com.atakmap.android.tfr.plugin.core.present.Format;
import com.atakmap.android.tfr.plugin.core.present.NasRows;
import com.atakmap.android.tfr.plugin.core.present.Rows;
import com.atakmap.android.tfr.plugin.core.screen.Pages;
import com.atakmap.android.tfr.plugin.core.watch.Topic;
import com.atakmap.android.tfr.plugin.core.watch.Zone;
import com.atakmap.android.tfr.plugin.core.watch.Zones;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

/**
 * The pane states both pane goldens use (PaneSnapshotTest: Android views;
 * PaneModelTest: the core's frames): inputs, the plugin side as the pane
 * sees it, and the 40 states with how to reach each.
 */
final class PaneStates {

    static final long MIN = 60_000L, HOUR = 3_600_000L, DAY = 24 * HOUR;
    static final LatLon DC = GoldenSnapshotTest.DC, LA = GoldenSnapshotTest.LA;
    static final LatLon GUANTANAMO = new LatLon(19.9065, -75.2071);
    static final LatLon LONDON = new LatLon(51.507, -0.128);
    static final LatLon KALININGRAD = new LatLon(54.71, 20.51);

    private PaneStates() {
    }

    // ------------------------------------------------------------- inputs

    /** The inputs every state picks from. */
    static final class Inputs {
        Snapshot tfr, tfrStale, tfrNone;
        NasSnapshot nas, nasFailing, nasSaved, nasNever, nasNoAdvisories;
        GpsSnapshot gps, gpsOld, gpsFailing;
        AirspaceSnapshot air;
        /** The FAA's overseas notices alone, Dec 30 02:35Z. */
        NoticeSnapshot[] notices;
        /** Every source, Dec 31 01:00Z; then with UK never read, others old or failing. */
        NoticeSnapshot[] all, troubled;
        String airUid;
    }

    static Inputs inputs(File dir) throws Exception {
        final Inputs in = new Inputs();
        VirtualScheduler s = new VirtualScheduler(Fixtures.utc("2026-11-03T14:00"));
        TfrEngine e = new TfrEngine(s, new GoldenSnapshotTest.SetFaa("2026-11-03", s),
                mkdir(new File(dir, "tfr")));
        GoldenSnapshotTest.Snaps snaps = new GoldenSnapshotTest.Snaps();
        e.setListener(snaps);
        e.start();
        s.advance(60_000L);
        e.stop();
        in.tfr = snaps.last();
        in.tfrStale = GoldenSnapshotTest.at(in.tfr, 26 * HOUR);
        in.tfrNone = new Snapshot(Collections.<Snapshot.Item>emptyList(), in.tfr.nowMs,
                in.tfr.nowMs - MIN, in.tfr.nowMs - MIN, null, false,
                Collections.<String>emptyList());

        List<AirportEvent> airports = AirportEvent.parse(
                Fixtures.read(GoldenSnapshotTest.NAS + "airport-events.json"));
        long now = Fixtures.utc("2026-11-13T21:30");
        List<National.Event> nat = National.active(GoldenSnapshotTest.list("adv_list.html"),
                GoldenSnapshotTest.texts(), now);
        List<National.Event> none = Collections.emptyList();
        in.nas = new NasSnapshot(now, airports, now - MIN, null, nat, now - MIN, null, none);
        in.nasFailing = new NasSnapshot(now + 2 * HOUR, airports, now - MIN, "HTTP 503", nat,
                now - MIN, "timeout", none);
        in.nasSaved = new NasSnapshot(now, airports, now - MIN, null, nat, now - MIN, null,
                none, true);
        in.nasNever = new NasSnapshot(now, Collections.<AirportEvent>emptyList(), 0,
                "HTTP 503", none, 0, "no answer", none);
        in.nasNoAdvisories = new NasSnapshot(now, airports, now - MIN, null, none, 0, null,
                none);

        DailyGrid g = DailyGrid.parse(GoldenSnapshotTest.GPS_REAL);
        long gnow = Fixtures.utc("2026-11-13T15:00");
        in.gps = new GpsSnapshot(gnow, g, gnow - 30 * MIN, null);
        in.gpsOld = new GpsSnapshot(gnow + 3 * DAY, g, gnow, "HTTP 503");
        in.gpsFailing = new GpsSnapshot(gnow, null, 0, "HTTP 404");

        Map<AirLayer, List<AirFeature>> features = new EnumMap<>(AirLayer.class);
        for (Map.Entry<String, byte[]> p : GoldenSnapshotTest.airPages().entrySet()) {
            String base = p.getKey();
            AirLayer l = AirLayer.valueOf(base.substring(0, base.indexOf('-')));
            if (l != AirLayer.PROHIBITED && l != AirLayer.SPECIAL_RULES)
                continue;
            if (!features.containsKey(l))
                features.put(l, new ArrayList<AirFeature>());
            features.get(l).addAll(AirFeature.parse(p.getValue(), l, base).features);
        }
        long anow = Fixtures.utc("2026-11-13T16:00");
        Map<AirLayer, AirspaceSnapshot.Status> st = new EnumMap<>(AirLayer.class);
        st.put(AirLayer.PROHIBITED, PaneFixtures.status(true,
                features.get(AirLayer.PROHIBITED).size(), anow - 2 * DAY, null, ""));
        st.put(AirLayer.SPECIAL_RULES, PaneFixtures.status(true, 1, anow - HOUR, null, ""));
        st.put(AirLayer.DEFENSE, PaneFixtures.status(true, 0, 0, "HTTP 500 from the FAA", ""));
        st.put(AirLayer.RESTRICTED, PaneFixtures.status(true, -1, 0, null, ""));
        st.put(AirLayer.MOA_W_A, PaneFixtures.status(false, 0, 0, null, ""));
        st.put(AirLayer.UAS_GRID, PaneFixtures.status(true, 12, anow - DAY, null,
                "zoom in to see"));
        st.put(AirLayer.UAS_NATSEC, PaneFixtures.status(true, -1, 0, null, ""));
        in.air = new AirspaceSnapshot(anow, st, features);
        in.airUid = features.get(AirLayer.PROHIBITED).get(0).uid;

        NoticeFixtures.All src = new NoticeFixtures.All();
        in.notices = new NoticeSnapshot[] {
                run(src, "2026-12-30T02:35", 0).get(Feed.OVERSEAS) };
        in.all = array(run(src, "2026-12-31T01:00", 0));
        src.down.add(Feed.UK);
        in.troubled = array(run(src, "2026-12-31T01:00", 4 * HOUR));
        return in;
    }

    private static NoticeSnapshot[] array(Map<Feed, NoticeSnapshot> m) {
        return m.values().toArray(new NoticeSnapshot[0]);
    }

    /** Every source's engine at a time; then all but GPS and Europe down for a while. */
    private static Map<Feed, NoticeSnapshot> run(NoticeFixtures.All src, String at, long down) {
        final Map<Feed, NoticeSnapshot> out = new EnumMap<>(Feed.class);
        final VirtualScheduler s = new VirtualScheduler(Fixtures.utc(at));
        List<NoticeEngine> engines = NoticeEngines.all(src, new NoticeEngines.Schedulers() {
            @Override
            public Scheduler next() {
                return s;
            }
        }, NoticeFixtures.atlas(), null);
        for (NoticeEngine e : engines) {
            e.setListener(new NoticeEngine.Listener() {
                @Override
                public void onNotices(NoticeSnapshot n) {
                    out.put(n.feed, n);
                }
            });
            e.start();
        }
        s.advance(MIN);
        if (down > 0) {
            src.down.addAll(EnumSet.of(Feed.OVERSEAS, Feed.RANGES, Feed.WEATHER));
            s.advance(down);
        }
        for (NoticeEngine e : engines)
            e.stop();
        return out;
    }

    static File mkdir(File f) {
        if (!f.isDirectory() && !f.mkdirs())
            throw new IllegalStateException("cannot create " + f);
        return f;
    }

    // ------------------------------------------------------------- the plugin side

    /** The plugin as the pane sees it: answers questions, logs what it is asked to do. */
    static final class Rec implements TfrApp.Host {
        final List<String> log = new ArrayList<>();
        final Set<Rows.Box> collapsed = EnumSet.noneOf(Rows.Box.class);
        LatLon self, where;
        boolean failSelf;
        final Set<Feed> feedsOff = EnumSet.noneOf(Feed.class);
        int nearNm = 50;
        boolean nearAlerts = true, zonesOnMap = true;
        final Set<Topic> alertsOff = EnumSet.of(Topic.WEATHER);
        final List<Zone> zones = new ArrayList<>();

        /** Takes over what a state sets. */
        void take(State s) {
            self = s.self;
            where = s.where;
            collapsed.addAll(s.collapsed);
            feedsOff.addAll(s.feedsOff);
            nearNm = s.nearNm;
            zones.addAll(s.zones);
        }

        @Override
        public int nearNm() {
            return nearNm;
        }

        @Override
        public boolean nearAlerts() {
            return nearAlerts;
        }

        @Override
        public boolean alertsTo(Topic t) {
            return !alertsOff.contains(t);
        }

        @Override
        public List<Zone> zones() {
            return zones;
        }

        @Override
        public boolean zonesOnMap() {
            return zonesOnMap;
        }

        @Override
        public void setNearNm(int nm) {
            log.add("setNearNm " + nm);
            nearNm = nm;
        }

        @Override
        public void setNearAlerts(boolean on) {
            log.add("setNearAlerts " + on);
            nearAlerts = on;
        }

        @Override
        public void setAlertsTo(Topic t, boolean on) {
            log.add("setAlertsTo " + t + " " + on);
            if (on)
                alertsOff.remove(t);
            else
                alertsOff.add(t);
        }

        @Override
        public void setZonesOnMap(boolean on) {
            log.add("setZonesOnMap " + on);
            zonesOnMap = on;
        }

        @Override
        public void newZone() {
            log.add("newZone");
        }

        @Override
        public void renameZone(String id) {
            log.add("renameZone " + id);
        }

        @Override
        public void moveZone(String id) {
            log.add("moveZone " + id);
        }

        @Override
        public void setZoneNm(String id, int nm) {
            log.add("setZoneNm " + id + " " + nm);
            zones.set(zones.indexOf(Zones.find(zones, id)), Zones.find(zones, id).sized(nm));
        }

        @Override
        public void setZoneAlerts(String id, boolean on) {
            log.add("setZoneAlerts " + id + " " + on);
            zones.set(zones.indexOf(Zones.find(zones, id)),
                    Zones.find(zones, id).alerting(on));
        }

        @Override
        public void deleteZone(String id) {
            log.add("deleteZone " + id);
            zones.remove(Zones.find(zones, id));
        }

        @Override
        public void refresh() {
            log.add("refresh");
        }

        @Override
        public void setSecurityOnly(boolean on) {
            log.add("setSecurityOnly " + on);
        }

        @Override
        public void setShowEnded(boolean on) {
            log.add("setShowEnded " + on);
        }

        @Override
        public void setMapVisible(boolean on) {
            log.add("setMapVisible " + on);
        }

        @Override
        public void setLabelsVisible(boolean on) {
            log.add("setLabelsVisible " + on);
        }

        @Override
        public boolean isCollapsed(Rows.Box box) {
            return collapsed.contains(box);
        }

        @Override
        public void setCollapsed(Rows.Box box, boolean c) {
            log.add("setCollapsed " + box + " " + c);
            if (c)
                collapsed.add(box);
            else
                collapsed.remove(box);
        }

        @Override
        public boolean goTo(String id) {
            log.add("goTo " + id);
            return true;
        }

        @Override
        public void panTo(double lat, double lon) {
            log.add("panTo " + Golden.num(lat, 5) + "," + Golden.num(lon, 5));
        }

        @Override
        public void zoomTo(double s, double w, double n, double e) {
            log.add("zoomTo " + Golden.num(s, 5) + "," + Golden.num(w, 5) + ","
                    + Golden.num(n, 5) + "," + Golden.num(e, 5));
        }

        @Override
        public LatLon self() {
            if (failSelf)
                throw new IllegalStateException("position source failed");
            return self;
        }

        @Override
        public LatLon where() {
            return where;
        }

        @Override
        public void onPage(int page) {
            log.add("onPage " + page);
        }

        @Override
        public void setGpsLayer(boolean on) {
            log.add("setGpsLayer " + on);
        }

        @Override
        public boolean feedOn(Feed f) {
            return !feedsOff.contains(f);
        }

        @Override
        public void setFeedOn(Feed f, boolean on) {
            log.add("setFeedOn " + f + " " + on);
            if (on)
                feedsOff.remove(f);
            else
                feedsOff.add(f);
        }

        @Override
        public void setAirLayer(AirLayer layer, boolean on) {
            log.add("setAirLayer " + layer + " " + on);
        }

        @Override
        public void refreshAirspace() {
            log.add("refreshAirspace");
        }
    }

    // ------------------------------------------------------------- states

    /** How a state is reached: what a test does on the pane (or the controller). */
    interface Driver {
        void showPage(int page);

        void showDetail(String id);

        void showAirDetail(String uid);

        void showNotice(String key);

        void showZone(String id);

        /** Taps a source's row on the NOTAMs page. */
        void tapFeed(Feed f);

        void back();

        /** Taps the i-th airport row of the page. */
        void tapAirport(int i);
    }

    interface Nav {
        void go(Driver d);
    }

    /** One pane state: switches, position, data, zone, and how to get there. */
    static final class State {
        final String name;
        boolean onMap = true, labels = true, secOnly, ended, gpsLayer, failSelf;
        LatLon self, where;
        Snapshot tfr;
        NasSnapshot nas;
        GpsSnapshot gps;
        AirspaceSnapshot air;
        NoticeSnapshot[] notices = {};
        Set<Feed> feedsOff = EnumSet.noneOf(Feed.class);
        String zone = "UTC";
        int nearNm = 50;
        List<Zone> zones = new ArrayList<>();
        Set<Rows.Box> collapsed = EnumSet.noneOf(Rows.Box.class);
        Nav nav;

        State(String name) {
            this.name = name;
        }

        State at(LatLon p) {
            self = p;
            where = p;
            return this;
        }

        State data(Snapshot t, NasSnapshot n, GpsSnapshot g, AirspaceSnapshot a) {
            tfr = t;
            nas = n;
            gps = g;
            air = a;
            return this;
        }

        State notices(NoticeSnapshot... n) {
            notices = n;
            return this;
        }

        State off(Feed f, Feed... more) {
            feedsOff = EnumSet.of(f, more);
            return this;
        }

        State within(int nm) {
            nearNm = nm;
            return this;
        }

        State zones(Zone... z) {
            zones.addAll(Arrays.asList(z));
            return this;
        }

        State feed(final Feed f) {
            nav = new Nav() {
                @Override
                public void go(Driver p) {
                    p.showPage(Pages.PAGE_NOTAMS);
                    p.tapFeed(f);
                }
            };
            return this;
        }

        State page(final int page) {
            nav = new Nav() {
                @Override
                public void go(Driver p) {
                    if (page != Pages.PAGE_HOME)
                        p.showPage(page);
                }
            };
            return this;
        }

        State nav(Nav n) {
            nav = n;
            return this;
        }
    }

    static List<State> states(final Inputs in) {
        List<State> l = new ArrayList<>();
        l.add(new State("starting: nothing loaded yet"));
        l.add(new State("home, all loaded, at DC").at(DC).data(in.tfr, in.nas, in.gps, in.air));
        l.add(new State("home, all loaded, no position").data(in.tfr, in.nas, in.gps, in.air));
        State s = new State("home, at Kaliningrad, TFR shapes off, GPS squares on").at(KALININGRAD)
                .data(in.tfr, in.nas, in.gps, in.air);
        s.onMap = false;
        s.gpsLayer = true;
        l.add(s);
        l.add(new State("home, everything failing or stale").at(DC)
                .data(in.tfrStale, in.nasFailing, in.gpsFailing, null));
        l.add(new State("home, GPS only").at(DC).data(null, null, in.gps, null));
        l.add(new State("airspace, at DC").at(DC).data(in.tfr, in.nas, in.gps, in.air)
                .page(Pages.PAGE_AIRSPACE));
        l.add(new State("airspace, no position, saved copy").data(in.tfr, in.nasSaved, null, null)
                .page(Pages.PAGE_AIRSPACE));
        l.add(new State("airspace, never loaded").at(DC).data(null, in.nasNever, null, null)
                .page(Pages.PAGE_AIRSPACE));
        l.add(new State("airspace, advisories not read yet").at(DC)
                .data(null, in.nasNoAdvisories, null, null).page(Pages.PAGE_AIRSPACE));
        l.add(new State("airspace, NAS not started").at(DC).data(in.tfr, null, null, null)
                .page(Pages.PAGE_AIRSPACE));
        l.add(new State("airport detail, first airport from DC").at(DC)
                .data(in.tfr, in.nas, null, null).nav(new Nav() {
                    @Override
                    public void go(Driver p) {
                        p.showPage(Pages.PAGE_AIRSPACE);
                        p.tapAirport(0);
                    }
                }));
        l.add(new State("airport detail, an airport with no position").data(in.tfr, in.nas,
                null, null).nav(new Nav() {
                    @Override
                    public void go(Driver p) {
                        p.showPage(Pages.PAGE_AIRSPACE);
                        p.tapAirport(rowWithoutPosition(in.nas));
                    }
                }));
        l.add(new State("tfrs, all types, at DC").at(DC).data(in.tfr, in.nas, in.gps, in.air)
                .page(Pages.PAGE_TFRS));
        s = new State("tfrs, security only, no position").data(in.tfr, in.nas, null, null)
                .page(Pages.PAGE_TFRS);
        s.secOnly = true;
        l.add(s);
        s = new State("tfrs, with ended, at LA, active collapsed").at(LA)
                .data(in.tfr, null, null, null).page(Pages.PAGE_TFRS);
        s.ended = true;
        s.collapsed.add(Rows.Box.ACTIVE);
        l.add(s);
        l.add(new State("tfrs, list 26 h old").at(DC).data(in.tfrStale, null, null, null)
                .page(Pages.PAGE_TFRS));
        l.add(new State("tfrs, FAA lists none").at(DC).data(in.tfrNone, null, null, null)
                .page(Pages.PAGE_TFRS));
        l.add(new State("tfrs, not loaded yet").at(DC).data(null, in.nas, null, null)
                .page(Pages.PAGE_TFRS));
        l.add(new State("tfr detail, first TFR from DC").at(DC).data(in.tfr, in.nas, null, null)
                .nav(new Nav() {
                    @Override
                    public void go(Driver p) {
                        p.showDetail(firstTfr(in.tfr, DC));
                    }
                }));
        s = new State("tfr detail, New York time").at(DC).data(in.tfr, null, null, null)
                .nav(new Nav() {
                    @Override
                    public void go(Driver p) {
                        p.showDetail(firstTfr(in.tfr, DC));
                    }
                });
        s.zone = "America/New_York";
        l.add(s);
        l.add(new State("tfr detail, no longer listed").at(DC).data(in.tfr, null, null, null)
                .nav(new Nav() {
                    @Override
                    public void go(Driver p) {
                        p.showDetail("9/9999");
                    }
                }));
        l.add(new State("gps, Kaliningrad").at(KALININGRAD).data(in.tfr, in.nas, in.gps, null)
                .page(Pages.PAGE_GPS));
        l.add(new State("gps, DC").at(DC).data(null, null, in.gps, null).page(Pages.PAGE_GPS));
        l.add(new State("gps, no position").data(null, null, in.gps, null)
                .page(Pages.PAGE_GPS));
        l.add(new State("gps, never downloaded (HTTP 404)").at(DC)
                .data(null, null, in.gpsFailing, null).page(Pages.PAGE_GPS));
        l.add(new State("gps, file 3 days old, download failing").at(KALININGRAD)
                .data(null, null, in.gpsOld, null).page(Pages.PAGE_GPS));
        l.add(new State("gps, not started").at(DC).data(in.tfr, null, null, null)
                .page(Pages.PAGE_GPS));
        l.add(new State("notams").at(DC).data(in.tfr, in.nas, null, null)
                .page(Pages.PAGE_NOTAMS));
        l.add(new State("map layers").at(DC).data(in.tfr, in.nas, null, in.air)
                .page(Pages.PAGE_LAYERS));
        l.add(new State("map layers, not started").at(DC).data(in.tfr, null, null, null)
                .page(Pages.PAGE_LAYERS));
        l.add(new State("airspace area detail").at(DC).data(in.tfr, in.nas, null, in.air)
                .nav(new Nav() {
                    @Override
                    public void go(Driver p) {
                        p.showAirDetail(in.airUid);
                    }
                }));
        l.add(new State("airspace area detail, no longer loaded").at(DC)
                .data(in.tfr, in.nas, null, in.air).nav(new Nav() {
                    @Override
                    public void go(Driver p) {
                        p.showAirDetail("gone");
                    }
                }));
        l.add(new State("back from a detail page").at(DC).data(in.tfr, in.nas, null, null)
                .nav(new Nav() {
                    @Override
                    public void go(Driver p) {
                        p.showDetail(firstTfr(in.tfr, DC));
                        p.back();
                    }
                }));
        s = new State("display error: position source throws").at(DC)
                .data(in.tfr, in.nas, null, null).nav(new Nav() {
                    @Override
                    public void go(Driver p) {
                        p.showPage(Pages.PAGE_TFRS);
                    }
                });
        s.failSelf = true;
        l.add(s);
        l.add(new State("home, overseas notices only").at(GUANTANAMO).notices(in.notices)
                .page(Pages.PAGE_HOME));
        l.add(new State("notams, overseas notices only, at Guantanamo").at(GUANTANAMO)
                .notices(in.notices).page(Pages.PAGE_NOTAMS));
        l.add(new State("overseas list, at Guantanamo").at(GUANTANAMO).notices(in.notices)
                .feed(Feed.OVERSEAS));
        l.add(new State("overseas notice detail: Cuba").at(GUANTANAMO).notices(in.notices)
                .nav(notice("OVERSEAS:" + NoticeFixtures.CUBA)));
        l.add(new State("overseas notice detail: area in words").at(GUANTANAMO)
                .notices(in.notices).nav(notice("OVERSEAS:A0053/26")));
        l.add(new State("overseas notice detail: no longer on the page").at(GUANTANAMO)
                .notices(in.notices).nav(notice("OVERSEAS:A0001/26")));
        l.add(new State("home, every notice source, at DC").at(DC).notices(in.all));
        l.add(new State("home, notice sources old or failing, two off").at(LONDON)
                .notices(in.troubled).off(Feed.WEATHER, Feed.EUROPE));
        l.add(new State("home, every notice source off").at(DC).notices(in.all)
                .off(Feed.OVERSEAS, Feed.values()));
        l.add(new State("notams, every source, at London").at(LONDON).notices(in.all)
                .page(Pages.PAGE_NOTAMS));
        l.add(new State("notams, sources old or failing, two off").at(LONDON)
                .notices(in.troubled).off(Feed.WEATHER, Feed.EUROPE).page(Pages.PAGE_NOTAMS));
        l.add(new State("conflict zones list").at(LONDON).notices(in.all).feed(Feed.EUROPE));
        l.add(new State("rocket and firing areas, no position").notices(in.all)
                .feed(Feed.RANGES));
        l.add(new State("UK list, at London").at(LONDON).notices(in.all).feed(Feed.UK));
        l.add(new State("UK list, never read").at(LONDON).notices(in.troubled).feed(Feed.UK));
        l.add(new State("weather list, old, switched off").at(DC).notices(in.troubled)
                .off(Feed.WEATHER).feed(Feed.WEATHER));
        l.add(new State("gps page with the planned tests").at(LA).data(null, null, in.gps, null)
                .notices(in.all).page(Pages.PAGE_GPS));
        l.add(new State("notice detail from a list, then back").at(LONDON).notices(in.all)
                .nav(new Nav() {
                    @Override
                    public void go(Driver p) {
                        p.showPage(Pages.PAGE_NOTAMS);
                        p.tapFeed(Feed.EUROPE);
                        p.showNotice("EUROPE:20587");
                        p.back();
                    }
                }));
        l.add(new State("conflict zone detail").at(LONDON).notices(in.all)
                .nav(notice("EUROPE:20587")));
        l.add(new State("launch area detail, with its times").at(LA).notices(in.all)
                .nav(notice("RANGES:NAVAREA XII 916/26")));
        l.add(new State("UK detail, source switched off").at(LONDON).notices(in.all)
                .off(Feed.UK).nav(notice("UK:EGGN J9002/26")));

        l.add(new State("home with alert zones, at DC").at(DC).data(in.tfr, in.nas, in.gps, in.air)
                .notices(in.all).zones(ZONE_CUBA, ZONE_LONDON));
        l.add(new State("near you, at DC").at(DC).data(in.tfr, in.nas, in.gps, null)
                .page(Pages.PAGE_NEAR));
        l.add(new State("near you, at London, 200 NM, every source").at(LONDON).within(200)
                .data(null, in.nas, null, null).notices(in.all).page(Pages.PAGE_NEAR));
        l.add(new State("near you, sources old or failing, two off").at(LONDON).within(25)
                .data(in.tfrStale, null, null, null).notices(in.troubled)
                .off(Feed.WEATHER, Feed.EUROPE).page(Pages.PAGE_NEAR));
        l.add(new State("near you, no position").data(in.tfr, in.nas, null, null)
                .notices(in.all).page(Pages.PAGE_NEAR));
        l.add(new State("alert zones, none yet").at(DC).notices(in.all)
                .page(Pages.PAGE_ZONES));
        l.add(new State("alert zones, three, UK off").at(DC).data(in.tfr, in.nas, null, null)
                .notices(in.all).off(Feed.UK).zones(ZONE_CUBA, ZONE_LONDON, ZONE_DC)
                .page(Pages.PAGE_ZONES));
        l.add(new State("alert zone: Guantanamo, from DC").at(DC)
                .data(in.tfr, in.nas, null, null).notices(in.notices).zones(ZONE_CUBA)
                .nav(zone("z1")));
        l.add(new State("alert zone: DC, no position").data(in.tfr, in.nas, null, null)
                .zones(ZONE_DC).nav(zone("z7")));
        l.add(new State("alert zone: deleted meanwhile").at(DC).data(in.tfr, null, null, null)
                .zones(ZONE_DC).nav(zone("z9")));
        return l;
    }

    static final Zone ZONE_CUBA = new Zone("z1", "Guantanamo", GUANTANAMO, 50, true);
    static final Zone ZONE_LONDON = new Zone("z2", "London", LONDON, 200, false);
    static final Zone ZONE_DC = new Zone("z7", "Zone 3", DC, 25, true);

    private static Nav zone(final String id) {
        return new Nav() {
            @Override
            public void go(Driver p) {
                p.showZone(id);
            }
        };
    }

    private static Nav notice(final String key) {
        return new Nav() {
            @Override
            public void go(Driver p) {
                p.showNotice(key);
            }
        };
    }

    /** Index, among the airport rows, of the first airport without a position. */
    static int rowWithoutPosition(NasSnapshot nas) {
        List<NasRows.AirportRow> rows = NasRows.airports(nas, null);
        for (int i = 0; i < rows.size() && i < 150; i++)
            if (Double.isNaN(rows.get(i).event.lat))
                return i;
        return 0;
    }

    static String firstTfr(Snapshot s, LatLon self) {
        List<Rows.Row> rows = Rows.build(s, new Rows.Filter(false, false), self,
                new Format(TimeZone.getTimeZone("UTC")));
        return rows.get(0).id;
    }
}
