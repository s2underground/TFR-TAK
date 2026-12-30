package com.atakmap.android.tfr.plugin.core.screen;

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
import com.atakmap.android.tfr.plugin.core.notice.Notice;
import com.atakmap.android.tfr.plugin.core.overlay.Overlays;
import com.atakmap.android.tfr.plugin.core.present.Format;
import com.atakmap.android.tfr.plugin.core.present.GpsRows;
import com.atakmap.android.tfr.plugin.core.present.NasRows;
import com.atakmap.android.tfr.plugin.core.present.NoticeRows;
import com.atakmap.android.tfr.plugin.core.present.Rows;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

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
            PAGE_GPS = 3, PAGE_NOTAMS = 4, PAGE_LAYERS = 5;
    static final String[] TITLES = { Overlays.GROUP_TFR, "AIRSPACE", "TFRS", "GPS",
            "NOTAMS", "MAP LAYERS" };
    /** "Near" on the home page: active TFRs within 50 NM. */
    public static final int NEAR_NM = 50;

    /** Everything the pages show, apart from what the host is asked. */
    public static final class State {
        public Snapshot snap;
        public NasSnapshot nas;
        public GpsSnapshot gps;
        public AirspaceSnapshot air;
        public NoticeSnapshot notices;
        public int page = PAGE_HOME;
        public boolean onMap, labels, securityOnly, showEnded, gpsLayer;
        /** Detail page: a TFR id, an airport event, an airspace uid or a notice id; else none. */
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
        return new Header(st.page != PAGE_HOME, TITLES[st.page], b.toString(),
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
                .append(st.showEnded).append(st.gpsLayer).append(st.detailNotice).append('|');
        if (st.page == PAGE_HOME || st.page == PAGE_NOTAMS)
            b.append(noticeSig());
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
        NoticeSnapshot s = st.notices;
        StringBuilder b = new StringBuilder().append(q.noticesOnMap());
        if (s == null)
            return b.toString();
        b.append(s.okMs).append(s.error).append(s.fromCache).append(now() / Tuning.TICK_MS);
        for (NoticeSnapshot.Item it : s.items)
            b.append(it.notice.id).append(it.notice.text.hashCode()).append(it.error)
                    .append(it.possiblyWithdrawn);
        if (st.page == PAGE_NOTAMS)
            b.append(q.self());
        return b.append('|').toString();
    }

    /** The newest time any data has: how the notices' states are judged. */
    private long now() {
        long t = st.notices == null ? 0 : st.notices.nowMs;
        return st.snap == null ? t : Math.max(t, st.snap.nowMs);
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

    /** Active TFRs within 50 NM of self; -1 if no TFR list or no position. */
    private int nearTfrs() {
        LatLon self = q.self();
        if (st.snap == null || self == null)
            return -1;
        int near = 0;
        for (Rows.Row r : Rows.build(st.snap, new Rows.Filter(false, false), self, f))
            if (r.statusColor == Rows.ACTIVE_COLOR && r.distanceM >= 0
                    && r.distanceM <= NEAR_NM * 1852.0)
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
                near >= 0 ? "IN " + NEAR_NM + " NM"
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
        s.add(new BigButtons(0,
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
        s.add(new Toggle("Labels", st.labels, st.onMap || q.noticesOnMap(),
                Act.of(Act.Kind.TOGGLE_LABELS)));
        s.add(gpsToggle());
        s.add(noticesToggle());
        s.add(new Link("Airspace layers", airOnCount() + " ON  ›", Act.page(PAGE_LAYERS)));
    }

    private BigButtons.Big noticesButton() {
        NoticeSnapshot n = st.notices;
        boolean none = n == null || n.items.isEmpty();
        boolean fresh = !none && NoticeRows.anyNew(n, now());
        return new BigButtons.Big("NOTAMs", !none ? NoticeRows.summary(n, now())
                : n != null && n.error != null ? "NO DATA" : "LOADING…",
                none ? "…" : fresh ? "NEW" : "OK",
                none ? Tone.DIM : fresh ? Tone.CAUTION : Tone.GO, Act.page(PAGE_NOTAMS));
    }

    private Toggle noticesToggle() {
        return new Toggle("Overseas security notices", q.noticesOnMap(), true,
                Act.of(Act.Kind.TOGGLE_NOTICES));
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
        Button back = Button.of("‹  Airspace", false, Act.of(Act.Kind.BACK));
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
        Button back = Button.of("‹  TFRs", false, Act.of(Act.Kind.BACK));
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

        s.add(Text.section("PLANNED GPS TESTS · FAA NOTAMS"));
        s.add(new Panel("Military GPS interference tests (area, "
                + "altitude, times) will appear here once FAA NOTAMs are added."));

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

    private void notamPage(Screen s) {
        NoticeSnapshot n = st.notices;
        s.add(Text.section("OVERSEAS · FAA SECURITY NOTICES"));
        s.add(Text.dim(NoticeRows.status(n, now())));
        if (n != null && n.error != null)
            s.add(Text.warn(n.error));
        else if (n != null && n.okMs > 0 && n.stale(now()))
            s.add(Text.warn("Not updated for over an hour."));
        s.add(noticesToggle());
        if (n != null && !n.items.isEmpty()) {
            noticeRows(s, "PROHIBITED", n, false);
            noticeRows(s, "ADVISORIES", n, true);
        }
        s.add(Text.dim("Bans and warnings for U.S. operators and U.S.-registered aircraft in "
                + "other countries' airspace. They are international NOTAMs, not TFRs, so the "
                + "TFR list never has them. Only an area given as coordinates can be drawn."));

        s.add(Text.section("NOTAMS · WITH YOUR OWN FAA KEY"));
        s.add(new NotamCard("Critical NOTAMs near you and nation-wide (GPS "
                + "interference tests, ATC and navaid outages, airport "
                + "closures, airspace) are planned for a coming version.",
                "They come from the FAA's NOTAM service, which "
                + "needs a free key of your own: email NOTAMS@faa.gov to "
                + "request a client ID and secret. You will be able to enter "
                + "them here; they will stay on this device."));
        s.add(Text.dim("Until then, TFRs, national and airport status, "
                + "GPS quality, the airspace layers and the overseas notices need no key."));
    }

    private void noticeRows(Screen s, String title, NoticeSnapshot n, boolean advisories) {
        List<NoticeRows.Row> rows = NoticeRows.rows(n, advisories, q.self(), now(), f);
        s.add(Text.section(title + " · " + rows.size()));
        if (rows.isEmpty())
            s.add(Text.dim("None in force."));
        for (NoticeRows.Row r : rows) {
            boolean active = r.state == Schedule.State.ACTIVE;
            s.add(new TfrRow(r.title, r.status, !active || r.notice.kind == Notice.Kind.ADVISORY
                    ? Tone.CAUTION : Tone.STOP, r.subtitle, r.notes, r.distance,
                    r.notice.kind.color, active, noticeMap(r.notice, "MAP"),
                    Act.notice(r.notice.id)));
        }
    }

    /** A button that zooms to the notice's areas; null if it has none. */
    private static Button noticeMap(Notice n, String text) {
        if (!n.hasOutline())
            return null;
        double south = 90, west = 180, north = -90, east = -180;
        for (List<LatLon> a : n.areas)
            for (LatLon p : a) {
                south = Math.min(south, p.lat);
                north = Math.max(north, p.lat);
                west = Math.min(west, p.lon);
                east = Math.max(east, p.lon);
            }
        Button b = Button.of(text, false, Act.zoom(south, west, north, east));
        return text.equals("MAP") ? b.described("Show " + n.country + " on the map").minWidth(72)
                : b;
    }

    private void noticeDetail(Screen s) {
        NoticeSnapshot.Item it = st.notices == null ? null : st.notices.find(st.detailNotice);
        Button back = Button.of("‹  NOTAMs", false, Act.of(Act.Kind.BACK));
        Button map = it == null ? null : noticeMap(it.notice, "Show on map");
        s.add(map == null ? new Buttons(0, back) : new Buttons(0, back, map));
        s.add(Text.detail(it == null ? "KICZ " + st.detailNotice
                + " is no longer on the FAA's page." : NoticeRows.detail(it, now(), f)));
    }
}
