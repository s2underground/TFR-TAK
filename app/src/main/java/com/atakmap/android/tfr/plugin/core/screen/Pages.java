package com.atakmap.android.tfr.plugin.core.screen;

import com.atakmap.android.tfr.plugin.core.Geo;
import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.airspace.AirFeature;
import com.atakmap.android.tfr.plugin.core.Schedule;
import com.atakmap.android.tfr.plugin.core.airspace.AirLayer;
import com.atakmap.android.tfr.plugin.core.engine.AirspaceSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.GpsMonitor;
import com.atakmap.android.tfr.plugin.core.engine.GpsSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.NasSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.NoticeSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.Snapshot;
import com.atakmap.android.tfr.plugin.core.engine.Tuning;
import com.atakmap.android.tfr.plugin.core.gps.DailyGrid;
import com.atakmap.android.tfr.plugin.core.nas.AirportEvent;
import com.atakmap.android.tfr.plugin.core.nas.National;
import com.atakmap.android.tfr.plugin.core.notice.Feed;
import com.atakmap.android.tfr.plugin.core.notice.Notice;
import com.atakmap.android.tfr.plugin.core.overlay.Overlays;
import com.atakmap.android.tfr.plugin.core.present.Format;
import com.atakmap.android.tfr.plugin.core.present.GpsRows;
import com.atakmap.android.tfr.plugin.core.present.NasRows;
import com.atakmap.android.tfr.plugin.core.present.NearRows;
import com.atakmap.android.tfr.plugin.core.present.NoticeRows;
import com.atakmap.android.tfr.plugin.core.present.Rows;
import com.atakmap.android.tfr.plugin.core.watch.Topic;
import com.atakmap.android.tfr.plugin.core.watch.Zone;
import com.atakmap.android.tfr.plugin.core.watch.Zones;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The pane's pages as screens (1.2's content, moved out of the Android
 * pane): a home page (alert strip of four count tiles, big buttons for
 * Airspace, TFRs, GPS and NOTAMs, the map switches) and one page per data
 * type, with the header, the national-alert bar and the detail pages. Built
 * from a {@link State}, a {@link PaneQuery} asked when a page needs it, and a
 * {@link Format} in the host's time zone; never reads the clock.
 */
public final class Pages {

    public static final int PAGE_HOME = 0, PAGE_AIRSPACE = 1, PAGE_TFRS = 2,
            PAGE_GPS = 3, PAGE_NOTAMS = 4, PAGE_LAYERS = 5, PAGE_NEAR = 6, PAGE_ZONES = 7;
    static final String[] TITLES = { Overlays.GROUP_TFR, "AIRSPACE", "TFRS", "GPS",
            "NOTAMS", "MAP LAYERS", "NEAR YOU", "ALERT ZONES" };

    /** Everything the pages show, apart from what the host is asked. */
    public static final class State {
        public Snapshot snap;
        public NasSnapshot nas;
        public GpsSnapshot gps;
        public AirspaceSnapshot air;
        public final Map<Feed, NoticeSnapshot> notices = new EnumMap<>(Feed.class);
        public int page = PAGE_HOME;
        public boolean onMap, labels, securityOnly, showEnded, gpsLayer;
        /** On the NOTAMs page: the source whose list is open; null for the overview. */
        public Feed feed;
        /** On the alert zones page: the zone that is open, by id; null for the list of them. */
        public String zone;
        /** On a zone's page: "Delete" was tapped once. */
        public boolean deleting;
        /** Detail page: a TFR id, an airport event, an airspace uid or a notice key; else none. */
        public String detailTfr;
        public AirportEvent detailAirport;
        public double detailAirportDist = Double.NaN;
        public String detailAir;
        public String detailNotice;

        public boolean inDetail() {
            return detailTfr != null || detailAirport != null || detailAir != null
                    || detailNotice != null;
        }
    }

    private final State st;
    private final PaneQuery q;
    private final Format f;

    public Pages(State st, PaneQuery q, Format f) {
        this.st = st;
        this.q = q;
        this.f = f;
    }

    public static String title(int page) {
        return TITLES[page];
    }

    // ---- header and national bar --------------------------------------------

    /** The header; clockMs is used only when no data has a time yet. */
    public Header header(long clockMs) {
        Snapshot snap = st.snap;
        NasSnapshot nas = st.nas;
        StringBuilder b = new StringBuilder();
        long now = snap != null ? snap.nowMs : nas != null ? nas.nowMs : clockMs;
        b.append(f.zulu(now));
        if ((st.page == PAGE_HOME || st.page == PAGE_TFRS) && snap != null
                && snap.lastListOkMs > 0)
            b.append(st.page == PAGE_HOME ? " · FAA " : " · ")
                    .append(Format.ago(snap.nowMs, snap.lastListOkMs));
        boolean stale = (snap != null && Rows.statusIsWarning(snap))
                || (nas != null && nas.stale());
        if (stale)
            b.append(" · STALE");
        return new Header(st.page != PAGE_HOME, st.feed == null ? TITLES[st.page]
                : st.feed.tab.toUpperCase(Locale.US), b.toString(),
                stale ? Tone.CAUTION : Tone.DIM);
    }

    /** National events in force; none on the Airspace page, which shows the cards. */
    public List<NationalBar> nationalBar() {
        List<NationalBar> out = new ArrayList<>();
        NasSnapshot nas = st.nas;
        if (nas == null || st.page == PAGE_AIRSPACE && st.detailAirport == null)
            return out;
        for (National.Event e : nas.national) {
            if (e.cancelled)
                continue;
            String sub = "ADVZY " + e.advisory.number + " · "
                    + (e.text != null && e.text.eventStartMs > 0
                            ? "SINCE " + f.zulu(e.text.eventStartMs)
                            : "SENT " + f.zulu(e.advisory.sentMs))
                    + (nas.fromCache ? " · SAVED COPY" : "") + "  ›";
            out.add(new NationalBar(NasRows.title(e), e.kind.severe ? Tone.STOP : Tone.CAUTION,
                    sub, Act.page(PAGE_AIRSPACE)));
        }
        return out;
    }

    // ---- when to rebuild ------------------------------------------------------

    /** Changes when what the page shows changes. */
    public String signature() {
        Snapshot snap = st.snap;
        NasSnapshot nas = st.nas;
        GpsSnapshot gps = st.gps;
        AirspaceSnapshot air = st.air;
        StringBuilder b = new StringBuilder();
        b.append(st.page).append(st.detailTfr).append(st.detailAir)
                .append(st.detailAirport == null ? "" : st.detailAirport.key())
                .append(st.onMap).append(st.labels).append(st.securityOnly)
                .append(st.showEnded).append(st.gpsLayer).append(st.detailNotice).append(st.feed)
                .append(st.zone).append(st.deleting).append('|');
        if (st.page == PAGE_HOME || st.page == PAGE_NOTAMS || st.page == PAGE_GPS
                || st.page == PAGE_NEAR || st.page == PAGE_ZONES)
            b.append(noticeSig());
        if (st.page == PAGE_HOME || st.page == PAGE_NEAR || st.page == PAGE_ZONES)
            b.append(placeSig());
        if (st.inDetail())
            return b.append(snap == null ? 0 : snap.nowMs / Tuning.TICK_MS)
                    .append(nas == null ? 0 : nas.nowMs)
                    .append(air == null ? 0 : air.nowMs).toString();
        if (st.page == PAGE_HOME) {
            b.append(homeTiles()).append(gpsSig()).append(airOnCount())
                    .append(nas == null ? 0 : nas.airportsOkMs)
                    .append(snap == null ? 0 : snap.nowMs / Tuning.TICK_MS);
        } else if (st.page == PAGE_AIRSPACE && nas != null) {
            b.append(nas.airportsOkMs).append(nas.advisoriesOkMs)
                    .append(nas.airportsError).append(nas.advisoriesError)
                    .append(nas.fromCache);
            for (National.Event e : nas.national)
                b.append(e.advisory.key()).append(e.text != null)
                        .append(e.cancelled);
            b.append(nas.airports.size()).append(q.self() == null);
        } else if (st.page == PAGE_TFRS && snap != null) {
            Rows.Filter filter = new Rows.Filter(st.securityOnly, st.showEnded);
            for (Rows.Section sec : Rows.sections(Rows.build(snap, filter, q.self(), f))) {
                b.append(sec.box).append(q.isCollapsed(sec.box)).append(':');
                for (Rows.Row r : sec.rows)
                    b.append(r.id).append(r.status).append(r.distance)
                            .append(r.notes.size()).append('|');
            }
            b.append(Rows.warningLine(snap));
        } else if (st.page == PAGE_GPS) {
            b.append(gpsSig()).append(gps == null ? 0 : gps.nowMs / Tuning.TICK_MS);
        } else if (st.page == PAGE_LAYERS && air != null) {
            for (AirspaceSnapshot.Status s : air.status.values())
                b.append(s.on).append(s.count).append(s.okMs)
                        .append(s.error).append(s.note).append('|');
        }
        return b.toString();
    }

    /** Changes with the notices, the minute, and the position (for distances). */
    private String noticeSig() {
        StringBuilder b = new StringBuilder();
        for (Feed f : Feed.values()) {
            NoticeSnapshot s = st.notices.get(f);
            b.append(q.feedOn(f) ? '+' : '-');
            if (s == null)
                continue;
            b.append(s.okMs).append(s.error).append(s.fromCache);
            int h = s.items.size();
            for (NoticeSnapshot.Item it : s.items)
                h = h * 31 + (it.notice.id.hashCode() * 31 + it.notice.text.hashCode()) * 31
                        + (it.error == null ? 0 : it.error.hashCode())
                        + (it.possiblyWithdrawn ? 1 : 0);
            b.append('/').append(h).append(' ');
        }
        b.append(now() / Tuning.TICK_MS).append(q.self());
        return b.append('|').toString();
    }

    /** Changes with the places looked at and what is around them (the notices aside). */
    private String placeSig() {
        StringBuilder b = new StringBuilder();
        b.append(q.nearNm()).append(q.nearAlerts()).append(q.zones()).append(q.zonesOnMap());
        for (Topic t : Topic.values())
            b.append(q.alertsTo(t) ? '+' : '-');
        if (st.snap != null) {
            int h = st.snap.items.size();
            for (Snapshot.Item it : st.snap.items)
                h = h * 31 + it.id().hashCode() + (it.tfr == null ? 0 : it.tfr.text.hashCode())
                        + (it.possiblyCancelled ? 1 : 0);
            b.append(h).append(Rows.statusIsWarning(st.snap));
        }
        if (st.nas != null)
            b.append('/').append(st.nas.airportsOkMs);
        return b.append(gpsSig()).append('|').toString();
    }

    /** The newest time any data has: how the notices' states are judged. */
    private long now() {
        long t = st.snap == null ? 0 : st.snap.nowMs;
        for (NoticeSnapshot s : st.notices.values())
            t = Math.max(t, s.nowMs);
        return t;
    }

    /** The sources that are switched on and have been read. */
    private List<NoticeSnapshot> feedsOn() {
        List<NoticeSnapshot> out = new ArrayList<>();
        for (NoticeSnapshot s : st.notices.values())
            if (q.feedOn(s.feed))
                out.add(s);
        return out;
    }

    private String gpsSig() {
        GpsSnapshot gps = st.gps;
        if (gps == null)
            return "-";
        DailyGrid.Area a = GpsRows.area(gps, q.where());
        return gps.okMs + "/" + gps.error + "/"
                + (gps.grid == null ? "" : gps.grid.date) + "/"
                + (a == null ? "" : a.level + "," + a.medium + "," + a.high
                        + "," + a.squares);
    }

    // ---- the page --------------------------------------------------------------

    /** The page (or detail page) the state is on, then the disclaimer. */
    public Screen content() {
        Screen s = new Screen();
        if (st.detailTfr != null)
            tfrDetail(s);
        else if (st.detailAirport != null)
            airportDetail(s);
        else if (st.detailAir != null)
            airDetail(s);
        else if (st.detailNotice != null)
            noticeDetail(s);
        else if (st.page == PAGE_HOME)
            homePage(s);
        else if (st.page == PAGE_AIRSPACE)
            airspacePage(s);
        else if (st.page == PAGE_TFRS)
            tfrPage(s);
        else if (st.page == PAGE_GPS)
            gpsPage(s);
        else if (st.page == PAGE_LAYERS)
            layersPage(s);
        else if (st.page == PAGE_NEAR)
            nearPage(s);
        else if (st.page == PAGE_ZONES)
            zonesPage(s);
        else
            notamPage(s);
        s.add(footer());
        return s;
    }

    public static Text footer() {
        return Text.of("For awareness only. Not for navigation or flight "
                + "planning. The NOTAM and advisory text is the authority. "
                + "Verify at tfr.faa.gov, nasstatus.faa.gov or with Flight "
                + "Service (1-800-WX-BRIEF) before any flight, including "
                + "drones.", 11, Tone.DIM, Font.SANS).padded(16, 4);
    }

    /** The line shown in place of a page that failed to build. */
    public static Text displayError(String what, RuntimeException e) {
        return Text.warn("Display error while " + what + ": "
                + e.getClass().getSimpleName() + ". Please report it.");
    }

    // ---- Home page -------------------------------------------------------------

    private double nearM() {
        return q.nearNm() * Geo.METERS_PER_NM;
    }

    /** Active TFRs near you; -1 if no TFR list or no position. */
    private int nearTfrs() {
        LatLon self = q.self();
        if (st.snap == null || self == null)
            return -1;
        int near = 0;
        for (Rows.Row r : Rows.build(st.snap, new Rows.Filter(false, false), self, f))
            if (r.statusColor == Rows.ACTIVE_COLOR && r.distanceM >= 0
                    && r.distanceM <= nearM())
                near++;
        return near;
    }

    private int count(AirportEvent.Type t) {
        int n = 0;
        if (st.nas != null)
            for (AirportEvent e : st.nas.airports)
                if (e.type == t)
                    n++;
        return n;
    }

    private String homeTiles() {
        return nearTfrs() + "/" + count(AirportEvent.Type.GROUND_STOP) + "/"
                + count(AirportEvent.Type.DELAY_PROGRAM) + "/"
                + (st.nas != null && st.nas.severeNational());
    }

    private int airOnCount() {
        int n = 0;
        for (AirLayer l : AirLayer.values())
            if (airOn(l))
                n++;
        return n;
    }

    private boolean airOn(AirLayer l) {
        AirspaceSnapshot.Status s = st.air == null ? null : st.air.status.get(l);
        return s != null && s.on;
    }

    private void homePage(Screen s) {
        Snapshot snap = st.snap;
        NasSnapshot nas = st.nas;
        GpsSnapshot gps = st.gps;
        // Alert strip
        int near = nearTfrs();
        Tiles.Tile t1 = new Tiles.Tile("TFR NEAR", near < 0 ? "—" : String.valueOf(near),
                near >= 0 ? "IN " + q.nearNm() + " NM"
                        : snap == null ? "…" : snap.items.size() + " US",
                near > 0 ? Tone.STOP : Tone.TEXT);
        boolean nat = nas != null && nas.severeNational();
        int gs = count(AirportEvent.Type.GROUND_STOP);
        Tiles.Tile t2 = new Tiles.Tile("GND STOP",
                nas == null ? "…" : nat ? "ALL" : String.valueOf(gs),
                nat ? "NATIONWIDE" : "AIRPORTS",
                nat || gs > 0 ? Tone.STOP : Tone.TEXT);
        int gdp = count(AirportEvent.Type.DELAY_PROGRAM);
        Tiles.Tile t3 = new Tiles.Tile("DELAY PGM", nas == null ? "…" : String.valueOf(gdp),
                "AIRPORTS", gdp > 0 ? Tone.CAUTION : Tone.TEXT);
        DailyGrid.Area area = GpsRows.area(gps, q.where());
        DailyGrid.Level lv = GpsRows.level(area);
        Tiles.Tile t4 = new Tiles.Tile("GPS", area == null ? "—"
                : lv == DailyGrid.Level.GOOD ? "OK"
                : lv == DailyGrid.Level.UNKNOWN ? "?" : lv.word.substring(0, 3),
                area == null ? "…" : "YESTERDAY", gpsTone(lv));
        s.add(new Tiles(t1, t2, t3, t4));

        // Big buttons
        s.add(Text.section("TOOLS"));
        s.add(new BigButtons(0, nearButton(), zonesButton()));
        String airStatus = nas == null ? "CHECKING…"
                : (nat ? "NAT GS · " : gs > 0 ? gs + " GS · " : "") + gdp
                        + " GDP · "
                        + (count(AirportEvent.Type.DEPARTURE_DELAY)
                                + count(AirportEvent.Type.ARRIVAL_DELAY))
                        + " DLY";
        String airTag = nas == null ? "…" : nat || gs > 0 ? "STOP"
                : !nas.national.isEmpty() || gdp > 0 ? "CAU" : "OK";
        Tone airTone = airTag.equals("STOP") ? Tone.STOP
                : airTag.equals("CAU") ? Tone.CAUTION
                : airTag.equals("OK") ? Tone.GO : Tone.DIM;
        String tfrStatus = snap == null ? "LOADING…"
                : (near >= 0 ? near + " NEAR · " : "") + snap.items.size() + " US";
        String gpsStatus = area != null
                ? GpsRows.headline(area).toUpperCase(Locale.US)
                : gps != null && gps.error != null ? "NO DATA" : "LOADING…";
        s.add(new BigButtons(6,
                new BigButtons.Big("Airspace", airStatus, airTag, airTone,
                        Act.page(PAGE_AIRSPACE)),
                new BigButtons.Big("TFRs", tfrStatus,
                        near > 0 ? "NEAR" : snap == null ? "…" : "OK",
                        near > 0 ? Tone.STOP : Tone.GO, Act.page(PAGE_TFRS))));
        s.add(new BigButtons(6,
                new BigButtons.Big("GPS", gpsStatus, area != null ? lv.word : "—",
                        gpsTone(lv), Act.page(PAGE_GPS)),
                noticesButton()));

        // Map switches
        s.add(Text.section("ON THE MAP"));
        s.add(new Toggle("TFR shapes", st.onMap, true, Act.of(Act.Kind.TOGGLE_MAP)));
        s.add(new Toggle("Labels", st.labels, st.onMap || feedCount() > 0,
                Act.of(Act.Kind.TOGGLE_LABELS)));
        s.add(gpsToggle());
        s.add(new Link("Airspace notices", feedCount() + " OF " + Feed.values().length
                + " ON  ›", Act.page(PAGE_NOTAMS)));
        String bad = badFeeds();
        if (!bad.isEmpty())
            s.add(Text.warn("Out of date or missing: " + bad + "."));
        s.add(new Link("Airspace layers", airOnCount() + " ON  ›", Act.page(PAGE_LAYERS)));
    }

    private int feedCount() {
        int n = 0;
        for (Feed f : Feed.values())
            if (q.feedOn(f))
                n++;
        return n;
    }

    /** The sources that are on but old, incomplete or not answering, by name. */
    private String badFeeds() {
        StringBuilder b = new StringBuilder();
        for (NoticeSnapshot s : feedsOn())
            if (NoticeRows.health(s, now()).bad())
                b.append(b.length() == 0 ? "" : ", ").append(s.feed.title);
        return b.toString();
    }

    private NearRows.Count around(LatLon at, int nm) {
        return NearRows.count(at, nm * Geo.METERS_PER_NM, st.snap, feedsOn(), st.nas, now());
    }

    /** "3 NOW · 1 LATER": an airport's stop or delay is now. */
    private static String counted(NearRows.Count c) {
        return c.now + c.airports + " NOW" + (c.later > 0 ? " · " + c.later + " LATER" : "");
    }

    private static Tone tone(NearRows.Count c) {
        return c.severe || c.stopped ? Tone.STOP : c.now + c.airports > 0 ? Tone.CAUTION
                : Tone.GO;
    }

    private BigButtons.Big nearButton() {
        LatLon self = q.self();
        if (self == null || st.snap == null && st.notices.isEmpty())
            return new BigButtons.Big("Near you", self == null ? "NO POSITION YET" : "LOADING…",
                    self == null ? "—" : "…", Tone.DIM, Act.page(PAGE_NEAR));
        NearRows.Count c = around(self, q.nearNm());
        return new BigButtons.Big("Near you", counted(c) + " · " + q.nearNm() + " NM",
                c.now + c.airports > 0 ? "NEAR" : "OK", tone(c), Act.page(PAGE_NEAR));
    }

    private BigButtons.Big zonesButton() {
        List<Zone> zones = q.zones();
        if (zones.isEmpty())
            return new BigButtons.Big("Alert zones", "WATCH ANOTHER PLACE", "NONE", Tone.DIM,
                    Act.page(PAGE_ZONES));
        NearRows.Count all = new NearRows.Count();
        for (Zone z : zones) {
            NearRows.Count c = around(z.at, z.nm);
            all.now += c.now;
            all.later += c.later;
            all.airports += c.airports;
            all.severe |= c.severe;
            all.stopped |= c.stopped;
        }
        return new BigButtons.Big("Alert zones", zones.size() + (zones.size() == 1 ? " ZONE · "
                : " ZONES · ") + counted(all), all.now + all.airports > 0 ? "NOW" : "OK",
                tone(all), Act.page(PAGE_ZONES));
    }

    private BigButtons.Big noticesButton() {
        List<NoticeSnapshot> on = feedsOn();
        int bad = 0, force = 0;
        boolean fresh = false;
        for (NoticeSnapshot n : on) {
            if (NoticeRows.health(n, now()).bad())
                bad++;
            for (NoticeSnapshot.Item it : n.items)
                if (it.notice.stateAt(now()) == Schedule.State.ACTIVE)
                    force++;
            // only the bans: the other sources have something new every day
            fresh |= n.feed == Feed.OVERSEAS && NoticeRows.anyNew(n, now());
        }
        int near = 0;
        boolean severe = false;
        for (NoticeRows.Row r : NoticeRows.near(on, q.self(), nearM(), now(), f))
            if (r.state == Schedule.State.ACTIVE) {
                near++;
                severe |= r.notice.kind.severe;
            }
        String tag = on.isEmpty() ? feedCount() == 0 ? "OFF" : "…" : near > 0 ? "NEAR"
                : bad > 0 ? "OLD" : fresh ? "NEW" : "OK";
        return new BigButtons.Big("NOTAMs", on.isEmpty()
                ? feedCount() == 0 ? "ALL SOURCES OFF" : "LOADING…"
                : (q.self() == null ? "" : near + " NEAR · ") + (bad > 0
                        ? bad + (bad == 1 ? " SOURCE OLD" : " SOURCES OLD") : force + " IN FORCE"),
                tag, near > 0 && severe ? Tone.STOP
                        : near > 0 || bad > 0 || fresh ? Tone.CAUTION
                        : on.isEmpty() ? Tone.DIM : Tone.GO,
                Act.page(PAGE_NOTAMS));
    }

    static Tone gpsTone(DailyGrid.Level l) {
        switch (l) {
            case BAD:
                return Tone.STOP;
            case DEGRADED:
                return Tone.CAUTION;
            case GOOD:
                return Tone.GO;
            default:
                return Tone.DIM;
        }
    }

    private Toggle gpsToggle() {
        return new Toggle("GPS interference (worldwide)", st.gpsLayer, true,
                Act.of(Act.Kind.TOGGLE_GPS));
    }

    // ---- Near you, and the alert zones -------------------------------------------------

    private static Choices sizes(int nm, String zone) {
        int[] all = Zones.sizes();
        Button[] b = new Button[all.length];
        for (int i = 0; i < b.length; i++)
            b[i] = Button.of(all[i] + " NM", all[i] == nm, zone == null ? Act.nearNm(all[i])
                    : Act.zoneNm(zone, all[i])).described("Within " + all[i]
                            + " nautical miles");
        return new Choices(b);
    }

    private void nearPage(Screen s) {
        LatLon self = q.self();
        s.add(sizes(q.nearNm(), null));
        if (self == null)
            s.add(Text.dim("No position yet: this page fills in once it is known."));
        else
            around(s, self, q.nearNm());
        s.add(Text.section("ALERTS"));
        s.add(new Toggle("Alert me to new ones near me", q.nearAlerts(), true,
                Act.nearAlerts(!q.nearAlerts())));
        int zones = q.zones().size();
        s.add(new Link("Alert zones, and what to alert to", zones == 0 ? "›"
                : zones + (zones == 1 ? " ZONE  ›" : " ZONES  ›"), Act.page(PAGE_ZONES)));
        DailyGrid.Area area = GpsRows.area(st.gps, q.where());
        s.add(new Link("GPS quality near you", (area == null ? "NO DATA"
                : GpsRows.level(area).word) + "  ›", Act.page(PAGE_GPS)));
    }

    /** What is around a place, from every source, and what may be missing from it. */
    private void around(Screen s, LatLon at, int nm) {
        List<NoticeSnapshot> on = feedsOn();
        NearRows.Near n = NearRows.list(at, nm * Geo.METERS_PER_NM, st.snap, on, st.nas, now(),
                f);
        s.add(Text.section("IN FORCE NOW · WITHIN " + nm + " NM · " + n.now.size()));
        if (n.now.isEmpty())
            s.add(Text.dim(st.snap == null && on.isEmpty() ? "Reading the sources…"
                    : "None published that these sources have."));
        entries(s, n.now);
        if (!n.later.isEmpty()) {
            s.add(Text.section("STILL TO COME · " + n.later.size()));
            entries(s, n.later);
        }
        if (!n.airports.isEmpty()) {
            s.add(Text.section("AIRPORTS · " + n.airports.size()));
            for (NasRows.AirportRow r : n.airports)
                s.add(airportRow(r));
        }
        String bad = badFeeds();
        if (st.snap == null || Rows.statusIsWarning(st.snap))
            bad = "TFRs" + (bad.isEmpty() ? "" : ", " + bad);
        if (!bad.isEmpty())
            s.add(Text.warn("Out of date or missing: " + bad + "."));
        StringBuilder off = new StringBuilder();
        for (Feed x : Feed.values())
            if (!q.feedOn(x))
                off.append(off.length() == 0 ? "" : ", ").append(x.title);
        if (off.length() > 0)
            s.add(Text.warn("Switched off, so not in this list: " + off + "."));
        int lost = NearRows.unplaced(st.snap, on, now());
        if (lost > 0)
            s.add(Text.dim((lost == 1 ? "1 TFR or notice gives"
                    : lost + " TFRs and notices give") + " no area that can be drawn, so how "
                    + "far away " + (lost == 1 ? "it is" : "they are") + " isn't known. Find "
                    + (lost == 1 ? "it" : "them") + " under TFRs and NOTAMs."));
    }

    private void entries(Screen s, List<NearRows.Entry> l) {
        int shown = 0;
        for (NearRows.Entry e : l) {
            if (shown++ == MAX_ROWS) {
                s.add(more(l.size() - MAX_ROWS));
                break;
            }
            s.add(e.tfr != null ? tfrRow(e.tfr) : noticeRow(e.notice));
        }
    }

    private void zonesPage(Screen s) {
        if (st.zone != null) {
            zonePage(s);
            return;
        }
        List<Zone> zones = q.zones();
        s.add(Text.dim("Get the same alerts for a place you are not at, such as a disaster area. "
                + "Move the map over it, then add a zone: you can name, move and resize it."));
        if (zones.size() < Zones.MAX)
            s.add(new Buttons(4, Button.of("+  Add a zone at the map's center", false,
                    Act.of(Act.Kind.ZONE_NEW))));
        else
            s.add(Text.warn("There is room for " + Zones.MAX + " zones: delete one to add "
                    + "another."));
        if (!zones.isEmpty()) {
            s.add(Text.section("YOUR ZONES · " + zones.size()));
            for (Zone z : zones) {
                int c = Overlays.zoneColor(z);
                NearRows.Count n = around(z.at, z.nm);
                s.add(new LayerRow(0x40000000 | c & 0xFFFFFF, c, z.name, z.nm + " NM · "
                        + counted(n), n.now + n.airports > 0 ? Tone.CAUTION : Tone.DIM2,
                        Button.of(z.alerts ? "ON" : "OFF", z.alerts,
                                Act.zoneAlerts(z.id, !z.alerts)).described("Alerts for " + z.name
                                        + (z.alerts ? ", on" : ", off")).minWidth(72),
                        Act.zone(Act.Kind.ZONE, z.id)));
            }
            s.add(new Toggle("Zones on the map", q.zonesOnMap(), true,
                    Act.zonesOnMap(!q.zonesOnMap())));
        }
        s.add(Text.section("ALERT ME TO · NEAR YOU AND IN YOUR ZONES"));
        for (Topic t : Topic.values()) {
            boolean off = t.feed != null && !q.feedOn(t.feed);
            s.add(new Toggle(t.title + (off ? " (source is off)" : ""), q.alertsTo(t), !off,
                    Act.alertTo(t, !q.alertsTo(t))));
        }
        s.add(Text.dim("You are alerted once to each new one while TFR-TAK is running. TFRs and "
                + "notices published while it was not alert at its next start. What is there "
                + "already when you add a zone is on its page. National events alert wherever you are. Weather "
                + "warnings are off at first, as most are published again every hour."));
    }

    private void zonePage(Screen s) {
        Zone z = Zones.find(q.zones(), st.zone);
        Button back = Button.of("‹  Alert zones", false, Act.of(Act.Kind.BACK));
        if (z == null) {
            s.add(new Buttons(0, back));
            s.add(Text.dim("This zone was deleted."));
            return;
        }
        double[] b = Overlays.zoneBox(z);
        s.add(new Buttons(0, back, Button.of("Show on map", false,
                Act.zoom(b[0], b[1], b[2], b[3]))));
        s.add(Text.of(z.name, 17, Tone.TEXT, Font.BOLD).padded(10, 2));
        s.add(Text.of(Format.place(z.at), 13, Tone.DIM2, Font.MONO).padded(0, 4));
        s.add(sizes(z.nm, z.id));
        s.add(st.deleting ? new Buttons(4,
                Button.of("Delete this zone", true, Act.zoneDelete(z.id, true)),
                Button.of("Keep it", false, Act.zone(Act.Kind.ZONE_KEEP, z.id)))
                : new Buttons(4,
                        Button.of("Rename", false, Act.zone(Act.Kind.ZONE_RENAME, z.id)),
                        Button.of("Move to map center", false,
                                Act.zone(Act.Kind.ZONE_MOVE, z.id)),
                        Button.of("Delete", false, Act.zoneDelete(z.id, false))));
        s.add(new Toggle("Alerts for this zone", z.alerts, true,
                Act.zoneAlerts(z.id, !z.alerts)));
        around(s, z.at, z.nm);
    }

    /** What a detail page goes back to. */
    private String backTo(String usual) {
        if (st.page == PAGE_NEAR)
            return "Near you";
        if (st.page != PAGE_ZONES)
            return usual;
        Zone z = st.zone == null ? null : Zones.find(q.zones(), st.zone);
        return z == null ? "Alert zones" : z.name;
    }

    // ---- Airspace page -----------------------------------------------------------

    private void airspacePage(Screen s) {
        NasSnapshot nas = st.nas;
        s.add(Text.dim(NasRows.status(nas, f)));
        if (nas != null && nas.advisoriesError != null)
            s.add(Text.warn(nas.advisoriesError));
        if (nas != null && nas.airportsError != null)
            s.add(Text.warn(nas.airportsError));

        s.add(Text.section("NATIONAL · FAA COMMAND CENTER"));
        if (nas == null || nas.advisoriesOkMs <= 0 && nas.national.isEmpty())
            s.add(Text.dim(nas == null ? "Checking…"
                    : "Command Center advisories not received yet."));
        else if (nas.national.isEmpty())
            s.add(Text.dim(
                    "No national ground stop or other nation-wide event in force."));
        else
            for (National.Event e : nas.national)
                s.add(nationalCard(e));

        LatLon self = q.self();
        List<NasRows.AirportRow> rows = NasRows.airports(nas, self);
        s.add(Text.section("AIRPORTS · " + (self != null
                ? "NEAREST FIRST" : "MOST SERIOUS FIRST") + " · "
                + rows.size()));
        if (nas != null && nas.airportsOkMs > 0 && rows.isEmpty())
            s.add(Text.dim(
                    "No ground stops, delay programs, closures or delays reported."));
        int shown = 0;
        for (NasRows.AirportRow r : rows) {
            if (shown++ >= 150)
                break;
            s.add(airportRow(r));
        }
    }

    private NationalCard nationalCard(National.Event e) {
        Tone c = e.cancelled ? Tone.GO : e.kind.severe ? Tone.STOP : Tone.CAUTION;
        return new NationalCard(NasRows.state(e, f), c, NasRows.title(e),
                NasRows.window(e, f), NasRows.body(e), NasRows.source(e, f));
    }

    private static AirportRow airportRow(NasRows.AirportRow r) {
        AirportEvent e = r.event;
        Tone c = e.type == AirportEvent.Type.GROUND_STOP
                || e.type == AirportEvent.Type.CLOSED && !e.partial
                        ? Tone.STOP
                        : Tone.CAUTION;
        return new AirportRow(e.airport, e.type.tag, c, e.what, NasRows.reason(e),
                NasRows.distance(r.distanceM), Act.airport(e, r.distanceM));
    }

    private void airportDetail(Screen s) {
        AirportEvent e = st.detailAirport;
        Button back = Button.of("‹  " + backTo("Airspace"), false, Act.of(Act.Kind.BACK));
        s.add(Double.isNaN(e.lat) ? new Buttons(0, back)
                : new Buttons(0, back, Button.of("Show on map", false, Act.pan(e.lat, e.lon))));
        s.add(Text.detail(NasRows.detail(e, st.detailAirportDist, f)));
    }

    // ---- TFRs page -----------------------------------------------------------------

    private void tfrPage(Screen s) {
        Snapshot snap = st.snap;
        if (snap == null) {
            s.add(Text.dim("Starting…"));
            return;
        }
        s.add(Text.of(Rows.statusLine(snap, f), 12,
                Rows.statusIsWarning(snap) ? Tone.CAUTION : Tone.DIM, Font.MONO).padded(6, 2));
        String w = Rows.warningLine(snap);
        if (w != null)
            s.add(Text.warn(w));

        // Filters
        s.add(new Choices(
                Button.of("ALL TYPES", !st.securityOnly, Act.of(Act.Kind.FILTER_ALL)),
                Button.of("SECURITY & VIP", st.securityOnly, Act.of(Act.Kind.FILTER_SECURITY)),
                Button.of("+ ENDED", st.showEnded, Act.of(Act.Kind.FILTER_ENDED))));

        Rows.Filter filter = new Rows.Filter(st.securityOnly, st.showEnded);
        List<Rows.Row> rows = Rows.build(snap, filter, q.self(), f);
        if (snap.items.isEmpty() && snap.lastListOkMs > 0) {
            s.add(Text.dim("The FAA lists no TFRs."));
            return;
        }
        for (Rows.Section sec : Rows.sections(rows))
            section(s, sec);
    }

    private void section(Screen s, Rows.Section sec) {
        boolean collapsed = q.isCollapsed(sec.box);
        s.add(Text.of((collapsed ? "▸  " : "▾  ")
                + sec.box.title.toUpperCase(Locale.US) + " · "
                + sec.rows.size(), 12, Tone.DIM, Font.BOLD).spaced(0.12f).padded(12, 6)
                .onTap(Act.section(sec.box, !collapsed)));
        if (collapsed)
            return;
        if (sec.rows.isEmpty())
            s.add(Text.dim(sec.box == Rows.Box.ACTIVE
                    ? "No TFR with a map graphic is active now."
                    : "None published."));
        for (Rows.Row r : sec.rows)
            s.add(tfrRow(r));
    }

    private static TfrRow tfrRow(Rows.Row r) {
        boolean active = r.statusColor == Rows.ACTIVE_COLOR;
        Tone status = active ? Tone.STOP
                : r.statusColor == Rows.PENDING_COLOR ? Tone.CAUTION : Tone.DIM2;
        Button map = !r.hasOutline ? null
                : Button.of("MAP", false, Act.goTo(r.id))
                        .described("Show " + r.title + " on the map").minWidth(72);
        return new TfrRow(r.title, r.status, status, r.subtitle, r.notes, r.distance,
                r.category.color, active, map, Act.detail(r.id));
    }

    private void tfrDetail(Screen s) {
        Snapshot snap = st.snap;
        Button back = Button.of("‹  " + backTo("TFRs"), false, Act.of(Act.Kind.BACK));
        Snapshot.Item it = snap == null ? null : snap.find(st.detailTfr);
        s.add(it != null && it.tfr != null && it.tfr.hasOutline()
                ? new Buttons(0, back,
                        Button.of("Show on map", false, Act.goTo(st.detailTfr)))
                : new Buttons(0, back));
        s.add(Text.detail(it == null ? "FDC " + st.detailTfr
                + " is no longer in the FAA list."
                : Rows.detail(it, snap.nowMs, f)));
    }

    // ---- GPS page -----------------------------------------------------------------

    private void gpsPage(Screen s) {
        GpsSnapshot gps = st.gps;
        LatLon at = q.where();
        DailyGrid.Area area = GpsRows.area(gps, at);
        DailyGrid.Level lv = GpsRows.level(area);
        Tone c = gpsTone(lv);
        s.add(Text.section("GPS NEAR YOU · " + GpsMonitor.RADIUS_NM
                + " NM · YESTERDAY, FROM AIRCRAFT"));

        // Stoplight card
        DailyGrid.Level[] order = { DailyGrid.Level.BAD,
                DailyGrid.Level.DEGRADED, DailyGrid.Level.GOOD };
        Tone[] lamps = new Tone[order.length];
        for (int i = 0; i < order.length; i++)
            lamps[i] = order[i] == lv ? gpsTone(order[i]) : null;
        String waiting = area != null ? null
                : at == null ? "No position yet (yours or the map's)."
                        : "Waiting for the daily file…";
        s.add(new Stoplight(lamps, area == null ? "…" : lv.word, c, area != null,
                area == null ? null : GpsRows.headline(area),
                area == null ? null : GpsRows.sentence(area), waiting,
                GpsRows.status(gps),
                gps != null && (gps.error != null || gps.old()) ? Tone.CAUTION : Tone.DIM2));

        // Hours
        s.add(Text.section("HOURS WITH DEGRADED GPS NEARBY · UTC"));
        s.add(new HourBars(GpsRows.hours(area), c));
        s.add(new Ticks("00Z", "06Z", "12Z", "18Z", "24Z"));

        // Map layer
        s.add(Text.section("ON THE MAP"));
        s.add(gpsToggle());
        s.add(new Legend().add(Tone.CAUTION, "2–10%")
                .add(Tone.STOP, "over 10% of aircraft degraded"));
        s.add(Text.dim("Squares of 0.5 degrees (about 30 NM) anywhere "
                + "in the world where aircraft reported degraded GPS yesterday. "
                + "Tap one for its numbers."));

        // Flagged squares nearby
        if (area != null && !area.flagged.isEmpty()) {
            s.add(Text.section("DEGRADED SQUARES WITHIN "
                    + GpsMonitor.RADIUS_NM + " NM · " + area.flagged.size()));
            int shown = 0;
            for (DailyGrid.Near n : area.flagged) {
                if (shown++ >= 30)
                    break;
                LatLon ce = n.square.center();
                s.add(new SquareRow(n.square.level == DailyGrid.Level.BAD ? "HIGH" : "MED",
                        gpsTone(n.square.level), GpsRows.row(n, at), Act.pan(ce.lat, ce.lon)));
            }
        }

        s.add(Text.section("PLANNED GPS JAMMING TESTS · U.S. MILITARY"));
        s.add(feedRow(Feed.GPS_TESTS));
        NoticeSnapshot tests = st.notices.get(Feed.GPS_TESTS);
        if (tests != null) {
            feedTrouble(s, tests);
            noticeRows(s, tests, null, "None published.");
        }

        s.add(Text.section("HOW THIS WORKS"));
        // Wording as in the 1.2 user manual (it matches the published
        // file's method; the last 1.2 test build still had older text).
        s.add(Text.dim("Aircraft broadcast how accurate their GPS "
                + "position is (ADS-B). Every day, S2Underground's "
                + "gps-quality-daily reads the previous day of the whole sky "
                + "from adsb.lol and marks the squares where aircraft in the "
                + "air reported position accuracy and integrity below the "
                + "ADS-B Out minimums for 30 s or more, confirmed by another "
                + "aircraft within the hour. Parked aircraft, radar "
                + "rebroadcasts, uncertified receivers and receivers faulty "
                + "all day are left out. Percent = (bad - 1) / aircraft, as on "
                + "GPSJam: 2-10% medium, over 10% high. Measured at altitude: "
                + "on the ground the effect is usually smaller; it can't tell "
                + "jamming from spoofing or a test."));
        s.add(Text.dim("Every device downloads the same file once a "
                + "day (about 100 KB): nothing about you or your map is sent. "
                + "Kept on the device for offline use. "
                + (gps != null && gps.grid != null
                        && !gps.grid.attribution.isEmpty()
                                ? gps.grid.attribution
                                : "Contains data from adsb.lol (ODbL 1.0).")));
    }

    // ---- Map layers page -------------------------------------------------------------

    private void layersPage(Screen s) {
        s.add(Text.dim("Permanent and long-term airspace from the FAA, "
                + "drawn for the area on screen. Each layer is downloaded when "
                + "first switched on and saved on this device for offline use. "
                + "Tap an area on the map for its details."));
        AirLayer.Group g = null;
        for (AirLayer l : AirLayer.values()) {
            if (l.group != g) {
                g = l.group;
                s.add(Text.section(g.title));
            }
            boolean on = airOn(l);
            String sub = layerSub(l);
            boolean bad = sub.startsWith("!");
            s.add(new LayerRow(l.fill, l.stroke, l.title, bad ? sub.substring(1) : sub,
                    bad ? Tone.CAUTION : Tone.DIM2,
                    Button.of(on ? "ON" : "OFF", on, Act.layer(l, !on)).minWidth(72)));
        }
        s.add(new Buttons(8, Button.of("Update now", false,
                Act.of(Act.Kind.UPDATE_AIRSPACE))));
        s.add(Text.dim("Source: FAA aeronautical data (ADDS), the data "
                + "behind the FAA's charts. Saved copies are refreshed weekly "
                + "while switched on. Restricted areas and MOAs are only active "
                + "at published times or by NOTAM: tap one for its schedule. "
                + "Drone ceilings: download by area, zoomed in, kept 28 days."));
    }

    /** A layer's status line; a leading "!" marks an error. */
    private String layerSub(AirLayer l) {
        AirspaceSnapshot.Status s = st.air == null ? null : st.air.status.get(l);
        if (s == null || !s.on)
            return l.tiled() ? "BY AREA · ZOOMED IN" : "OFF";
        if (s.error != null)
            return "!" + s.error.toUpperCase(Locale.US);
        if (l.tiled()) {
            if (!s.note.isEmpty())
                return s.note.toUpperCase(Locale.US);
            return s.count < 0 ? "LOADING…" : s.count + " GRID SQUARES IN VIEW";
        }
        if (s.count < 0)
            return "DOWNLOADING…";
        return s.count + (s.count == 1 ? " AREA" : " AREAS") + " · SAVED "
                + f.zuluWithDate(s.okMs).toUpperCase(Locale.US);
    }

    private void airDetail(Screen s) {
        AirspaceSnapshot air = st.air;
        AirFeature a = air == null ? null : air.find(st.detailAir);
        Button back = Button.of("‹  Map layers", false, Act.of(Act.Kind.BACK));
        s.add(a == null ? new Buttons(0, back)
                : new Buttons(0, back, Button.of("Show on map", false,
                        Act.zoom(a.south, a.west, a.north, a.east))));
        if (a == null) {
            s.add(Text.dim("This area is no longer loaded (its layer "
                    + "was switched off or the map moved)."));
            return;
        }
        s.add(Text.of(a.name, 17, Tone.TEXT, Font.BOLD).padded(10, 2));
        s.add(Text.of(a.kind, 14, Tone.DIM2, Font.SANS));
        if (!a.vertical.isEmpty())
            s.add(Text.of(a.vertical, 14, Tone.TEXT, Font.MONO).padded(8, 4));
        StringBuilder b = new StringBuilder();
        for (String d : a.details)
            b.append(d).append('\n');
        AirspaceSnapshot.Status st2 = air.status.get(a.layer);
        b.append("\nSource: FAA aeronautical data");
        if (st2 != null && st2.okMs > 0)
            b.append(", saved ").append(f.zuluWithDate(st2.okMs));
        b.append(". Check current NOTAMs before flying: activation, times and "
                + "temporary changes are published there.");
        s.add(Text.of(b.toString(), 14, Tone.TEXT, Font.SANS).padded(6, 0).selectable());
    }

    // ---- NOTAMs page -------------------------------------------------------------------

    /** Most notices in a list, nearest or newest first. */
    static final int MAX_ROWS = 60;
    /** The overview shows the nearest notices this far out, and at most this many. */
    static final int NEARBY_NM = 500, MAX_NEARBY = 10;

    /** The overview: every source with its switch, then what is nearest to you. */
    private void notamPage(Screen s) {
        if (st.feed != null) {
            feedPage(s);
            return;
        }
        s.add(Text.section("SOURCES · TAP ONE FOR ITS LIST"));
        for (Feed f : Feed.values())
            s.add(feedRow(f));
        s.add(Text.dim("Each source updates by itself. OFF takes its notices off the map and out "
                + "of the list below; its own list stays up to date."));

        LatLon self = q.self();
        List<NoticeRows.Row> near = NoticeRows.near(feedsOn(), self, NEARBY_NM * 1852.0, now(),
                f);
        s.add(Text.section("NEAREST TO YOU · WITHIN " + NEARBY_NM + " NM · " + near.size()));
        if (self == null)
            s.add(Text.dim("No position yet."));
        else if (near.isEmpty())
            s.add(Text.dim(st.notices.isEmpty() ? "Reading the sources…"
                    : "None from the sources that are on."));
        noticeRows(s, near, MAX_NEARBY);
        s.add(Text.dim("Dashed outline: not active yet. Dotted: possibly withdrawn. Country and "
                + "flight region outlines are approximate."));

        s.add(Text.section("WHAT IS NOT HERE"));
        s.add(new NotamCard("Other countries' own NOTAMs (Canada's and Mexico's too), except the "
                + "United Kingdom's: their lists are not open to apps like this one. And U.S. "
                + "NOTAMs such as ATC and navaid outages or airport closures.",
                "The U.S. ones come from the FAA's NOTAM service, which "
                + "needs a free key of your own (email NOTAMS@faa.gov for a client ID and "
                + "secret). Entering one here is planned for a coming version."));
    }

    /** A source: its colour, how it is doing, and its switch. */
    private LayerRow feedRow(Feed feed) {
        boolean on = q.feedOn(feed);
        NoticeSnapshot n = st.notices.get(feed);
        return new LayerRow(0x40000000 | feed.kind.color & 0xFFFFFF, feed.kind.color, feed.title,
                (on ? "" : "OFF · ") + NoticeRows.summary(n, now()),
                NoticeRows.health(n, now()).bad() ? Tone.CAUTION : Tone.DIM2,
                Button.of(on ? "ON" : "OFF", on, Act.feedOnMap(feed, !on))
                        .described(feed.title + (on ? ", on" : ", off")).minWidth(72),
                Act.feed(feed));
    }

    private void feedTrouble(Screen s, NoticeSnapshot n) {
        String t = NoticeRows.trouble(n, now(), f);
        if (t != null)
            s.add(Text.warn(t));
        if (n.error != null)
            s.add(Text.warn(n.error));
    }

    /** One source: its state and everything it has. */
    private void feedPage(Screen s) {
        Feed feed = st.feed;
        NoticeSnapshot n = st.notices.get(feed);
        s.add(new Buttons(0, Button.of("‹  All sources", false, Act.of(Act.Kind.BACK))));
        s.add(feedRow(feed));
        s.add(Text.dim(NoticeRows.status(n, now(), f)));
        if (n != null)
            feedTrouble(s, n);
        if (n != null && !(n.items.isEmpty() && n.okMs <= 0)) {
            if (feed == Feed.OVERSEAS) {
                noticeSection(s, "PROHIBITED", n, Notice.Kind.PROHIBITION);
                noticeSection(s, "ADVISORIES", n, Notice.Kind.ADVISORY);
            } else {
                noticeSection(s, NoticeRows.newestFirst(feed) ? "NEWEST FIRST"
                        : q.self() != null ? "NEAREST FIRST" : "ACTIVE FIRST", n, null);
            }
        }
        s.add(Text.section("ABOUT THIS SOURCE"));
        s.add(Text.dim(feed.about + " Read every " + Format.duration(feed.pollMs) + " from "
                + feed.source + "; nothing about you or your map is sent."));
    }

    private void noticeSection(Screen s, String title, NoticeSnapshot n, Notice.Kind kind) {
        List<NoticeRows.Row> rows = NoticeRows.rows(n, kind, q.self(), now(), f);
        s.add(Text.section(title + " · " + rows.size()));
        if (rows.isEmpty())
            s.add(Text.dim("None in force."));
        noticeRows(s, rows, MAX_ROWS);
    }

    private void noticeRows(Screen s, NoticeSnapshot n, Notice.Kind kind, String none) {
        List<NoticeRows.Row> rows = NoticeRows.rows(n, kind, q.self(), now(), f);
        if (rows.isEmpty() && n.okMs > 0)
            s.add(Text.dim(none));
        noticeRows(s, rows, MAX_ROWS);
    }

    private static void noticeRows(Screen s, List<NoticeRows.Row> rows, int max) {
        int shown = 0;
        for (NoticeRows.Row r : rows) {
            if (shown++ == max) {
                s.add(more(rows.size() - max));
                break;
            }
            s.add(noticeRow(r));
        }
    }

    private static Text more(int n) {
        return Text.dim(n + " more not listed here: all are on the map, tap one there to read "
                + "it.");
    }

    private static TfrRow noticeRow(NoticeRows.Row r) {
        boolean active = r.state == Schedule.State.ACTIVE;
        return new TfrRow(r.title, r.status, active && r.notice.kind.severe ? Tone.STOP
                : Tone.CAUTION, r.subtitle, r.notes, r.distance, r.notice.kind.color, active,
                noticeMap(r.notice, "MAP"), Act.notice(r.notice.key()));
    }

    /** A button that zooms to the notice's areas; null if it has none. */
    private static Button noticeMap(Notice n, String text) {
        if (!n.hasOutline())
            return null;
        double[] b = { n.south, n.west, n.north, n.east };
        if (b[3] - b[1] > 180 && n.areas.size() > 1)
            b = largest(n); // cut in two at 180°: its box is the whole world
        Button z = Button.of(text, false, Act.zoom(b[0], b[1], b[2], b[3]));
        return text.equals("MAP") ? z.described("Show " + (n.place.isEmpty() ? n.ref : n.place)
                + " on the map").minWidth(72) : z;
    }

    private static double[] largest(Notice n) {
        double[] best = null;
        for (List<LatLon> a : n.areas) {
            double[] b = { 90, 180, -90, -180 };
            for (LatLon p : a) {
                b[0] = Math.min(b[0], p.lat);
                b[1] = Math.min(b[1], p.lon);
                b[2] = Math.max(b[2], p.lat);
                b[3] = Math.max(b[3], p.lon);
            }
            if (best == null || (b[3] - b[1]) * (b[2] - b[0])
                    > (best[3] - best[1]) * (best[2] - best[0]))
                best = b;
        }
        return best;
    }

    private void noticeDetail(Screen s) {
        Feed feed = Notice.feedOf(st.detailNotice);
        NoticeSnapshot n = feed == null ? null : st.notices.get(feed);
        NoticeSnapshot.Item it = n == null ? null
                : n.find(st.detailNotice.substring(feed.name().length() + 1));
        Button back = Button.of("‹  " + backTo(st.feed == null ? "NOTAMs" : st.feed.tab), false,
                Act.of(Act.Kind.BACK));
        Button map = it == null ? null : noticeMap(it.notice, "Show on map");
        s.add(map == null ? new Buttons(0, back) : new Buttons(0, back, map));
        if (it != null && !q.feedOn(feed))
            s.add(Text.warn(feed.title + " are switched off: this one is not on the map."));
        s.add(Text.detail(it == null ? "This notice is no longer published."
                : NoticeRows.detail(it, now(), f)));
    }
}
