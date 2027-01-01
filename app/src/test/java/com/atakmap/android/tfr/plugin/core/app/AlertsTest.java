package com.atakmap.android.tfr.plugin.core.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.atakmap.android.tfr.plugin.core.Fixtures;
import com.atakmap.android.tfr.plugin.core.Geo;
import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.Schedule;
import com.atakmap.android.tfr.plugin.core.TfrListParser;
import com.atakmap.android.tfr.plugin.core.engine.NasSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.NoticeSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.PaneFixtures;
import com.atakmap.android.tfr.plugin.core.engine.Snapshot;
import com.atakmap.android.tfr.plugin.core.nas.AirportEvent;
import com.atakmap.android.tfr.plugin.core.notice.Feed;
import com.atakmap.android.tfr.plugin.core.notice.Notice;
import com.atakmap.android.tfr.plugin.core.notice.NoticeMaker;
import com.atakmap.android.tfr.plugin.core.port.Notifier;
import com.atakmap.android.tfr.plugin.core.port.PositionSource;
import com.atakmap.android.tfr.plugin.core.present.Format;
import com.atakmap.android.tfr.plugin.core.watch.Topic;
import com.atakmap.android.tfr.plugin.core.watch.Zone;

import org.junit.Before;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.TreeSet;

/** What is alerted to, whom it is near, how it is said, and what stays quiet. */
public class AlertsTest implements PositionSource, Notifier, Alerts.Watch {

    private static final long MIN = 60_000L, HOUR = 60 * MIN;
    private static final LatLon HERE = new LatLon(38.9, -77.0);
    private static final LatLon GITMO = new LatLon(19.9, -75.2);
    /** 30 NM north of a place. */
    private static LatLon north(LatLon p, double nm) {
        return new LatLon(p.lat + nm / 60, p.lon);
    }

    private final Format f = new Format(TimeZone.getTimeZone("UTC"));
    private final Alerts a = new Alerts(this, this, this);
    private final Map<Feed, NoticeSnapshot> notices = new EnumMap<>(Feed.class);
    private final List<String> said = new ArrayList<>();
    private final Set<Integer> ids = new TreeSet<>();
    private final Set<Topic> on = EnumSet.allOf(Topic.class);
    private final List<Zone> zones = new ArrayList<>();
    private LatLon self = HERE;
    private double nearNm = 50;
    private boolean securityOnly;
    private long now = Fixtures.utc("2027-01-01T12:00");

    @Override
    public LatLon self() {
        return self;
    }

    @Override
    public void post(int id, boolean red, String title, String message) {
        ids.add(id - Alerts.NOTIFY_BASE);
        said.add((red ? "RED " : "") + title + " | " + message);
    }

    @Override
    public double nearM() {
        return nearNm * Geo.METERS_PER_NM;
    }

    @Override
    public List<Zone> zones() {
        return zones;
    }

    @Override
    public boolean on(Topic t) {
        return on.contains(t);
    }

    @Override
    public boolean securityOnly() {
        return securityOnly;
    }

    @Before
    public void firstLook() {
        for (Feed x : Feed.values())
            look(x, true, notice(x, "OLD", HERE));
        assertSaid(); // what was there at the first look is not new
    }

    private Notice notice(Feed x, String id, LatLon at) {
        return NoticeMaker.circle(x, id, x == Feed.OVERSEAS ? Notice.Kind.PROHIBITION
                : Notice.Kind.WARNING, "Place " + id, at, 10, now - HOUR, now + 24 * HOUR);
    }

    /** A source answers. */
    private void look(Feed x, boolean first, Notice... all) {
        give(PaneFixtures.notices(x, now, false, first, all));
    }

    private void give(NoticeSnapshot s) {
        notices.put(s.feed, s);
        a.notices(s);
        a.look(null, notices, now, f);
    }

    private void assertSaid(String... want) {
        assertEquals(Arrays.asList(want), said);
        said.clear();
    }

    @Test
    public void aNewNoticeNearYouAlertsOnce() {
        Notice n = notice(Feed.OVERSEAS, "A1", north(HERE, 30));
        look(Feed.OVERSEAS, false, n);
        assertSaid("RED New notice: Prohibition, 20 NM from you"
                + " | Place A1 · REF A1 · active now");
        look(Feed.OVERSEAS, false, n);
        now += HOUR;
        look(Feed.OVERSEAS, false, n);
        // gone for a look and back: not new
        look(Feed.OVERSEAS, false);
        look(Feed.OVERSEAS, false, n);
        assertSaid();
        // back after more than a week: new
        look(Feed.OVERSEAS, false);
        now += 8 * 24 * HOUR;
        look(Feed.OVERSEAS, false);
        look(Feed.OVERSEAS, false, notice(Feed.OVERSEAS, "A1", HERE));
        assertSaid("RED New notice: Prohibition, you are inside it"
                + " | Place A1 · REF A1 · active now");
    }

    @Test
    public void whatIsFarOverOrHasNoAreaStaysQuiet() {
        look(Feed.OVERSEAS, false, notice(Feed.OVERSEAS, "FAR", north(HERE, 61)),
                NoticeMaker.circle(Feed.OVERSEAS, "OVER", Notice.Kind.PROHIBITION, "x", HERE,
                        10, now - 2 * HOUR, now - HOUR),
                NoticeMaker.placeless(Feed.OVERSEAS, "WHERE", "x", now));
        assertSaid();
        nearNm = 100; // what was too far does not come back
        now += MIN;
        a.look(null, notices, now, f);
        assertSaid();
    }

    @Test
    public void oneStillToComeSaysWhen() {
        look(Feed.RANGES, false, NoticeMaker.circle(Feed.RANGES, "R1", Notice.Kind.ROCKET, "",
                HERE, 10, now + 3 * HOUR, now + 5 * HOUR));
        assertSaid("RED New notice: Rocket or space debris, you are inside it"
                + " | REF R1 · starts " + f.when(now + 3 * HOUR));
    }

    /** S2, Jan 1, 2027: the Guantanamo closure, for someone who isn't there. */
    @Test
    public void aZoneAlertsWhereverYouAre() {
        zones.add(new Zone("z1", "Guantanamo", GITMO, 50, true));
        look(Feed.OVERSEAS, false, notice(Feed.OVERSEAS, "A62", GITMO));
        assertSaid("RED New notice: Prohibition, in zone Guantanamo"
                + " | Place A62 · REF A62 · active now");

        // no position at all, and alerts near you off: the zones still do
        self = null;
        look(Feed.OVERSEAS, false, notice(Feed.OVERSEAS, "A63", GITMO));
        assertSaid("RED New notice: Prohibition, in zone Guantanamo"
                + " | Place A63 · REF A63 · active now");
        self = HERE;
        nearNm = 0;
        look(Feed.OVERSEAS, false, notice(Feed.OVERSEAS, "A64", GITMO),
                notice(Feed.OVERSEAS, "A65", HERE));
        assertSaid("RED New notice: Prohibition, in zone Guantanamo"
                + " | Place A64 · REF A64 · active now");

        // a zone with its alerts off
        zones.set(0, zones.get(0).alerting(false));
        look(Feed.OVERSEAS, false, notice(Feed.OVERSEAS, "A66", GITMO));
        assertSaid();
    }

    @Test
    public void nearYouAndInZonesIsOneNotification() {
        for (int i = 1; i <= 2; i++)
            zones.add(new Zone("z" + i, "Z" + i, north(HERE, 20 * i), 25, true));
        zones.add(new Zone("z3", "Elsewhere", GITMO, 200, true));
        look(Feed.UK, false, notice(Feed.UK, "N1", HERE));
        assertSaid("New notice: Airspace warning, you are inside it"
                + " | Place N1 · REF N1 · active now · also in zone Z1");
        look(Feed.UK, false, notice(Feed.UK, "N2", north(HERE, 20)));
        assertSaid("New notice: Airspace warning, 9.9 NM from you"
                + " | Place N2 · REF N2 · active now · also in zones Z1, Z2");
        for (int i = 4; i <= 6; i++)
            zones.add(new Zone("z" + i, "Z" + i, HERE, 200, true));
        look(Feed.UK, false, notice(Feed.UK, "N3", north(HERE, 20)));
        assertTrue(said.toString(), said.get(0).endsWith(" · also in 5 of your zones"));
    }

    /** The position comes late: near you is told then, and the zones not again. */
    @Test
    public void itWaitsForAPosition() {
        zones.add(new Zone("z1", "Home", HERE, 25, true));
        self = null;
        look(Feed.OVERSEAS, false, notice(Feed.OVERSEAS, "P1", HERE),
                notice(Feed.OVERSEAS, "P2", north(HERE, 50)));
        assertSaid("RED New notice: Prohibition, in zone Home"
                + " | Place P1 · REF P1 · active now");
        now += HOUR;
        self = HERE;
        a.look(null, notices, now, f);
        assertSaid("RED New notice: Prohibition, you are inside it"
                + " | Place P1 · REF P1 · active now",
                "RED New notice: Prohibition, 40 NM from you"
                + " | Place P2 · REF P2 · active now");
        a.look(null, notices, now, f);
        assertSaid();

        // but not for ever
        self = null;
        zones.clear();
        look(Feed.OVERSEAS, false, notice(Feed.OVERSEAS, "P3", HERE));
        now += Alerts.GIVE_UP_MS + MIN;
        a.look(null, notices, now, f);
        self = HERE;
        a.look(null, notices, now, f);
        assertSaid();
    }

    /** A notice is listed first and read a little later, when its PDF has come. */
    @Test
    public void itWaitsUntilItIsRead() {
        look(Feed.OVERSEAS, false, NoticeMaker.unread(Feed.OVERSEAS, "U1", "Cuba"));
        assertSaid();
        now += 5 * MIN;
        look(Feed.OVERSEAS, false, notice(Feed.OVERSEAS, "U1", HERE));
        assertSaid("RED New notice: Prohibition, you are inside it"
                + " | Place U1 · REF U1 · active now");
    }

    @Test
    public void theSavedCopyAndAFileReadForTheFirstTimeStayQuiet() {
        give(PaneFixtures.notices(Feed.RANGES, now, true, false,
                notice(Feed.RANGES, "S1", HERE)));
        look(Feed.RANGES, true, notice(Feed.RANGES, "S2", HERE));
        assertSaid();
        // but what the saved copy did not have is new: it came while the app was closed
        look(Feed.RANGES, false, notice(Feed.RANGES, "S1", HERE),
                notice(Feed.RANGES, "S2", HERE), notice(Feed.RANGES, "S3", HERE));
        assertSaid("New notice: Airspace warning, you are inside it"
                + " | Place S3 · REF S3 · active now");
    }

    /** A source that is off, or not alerted to, drops what is new; it isn't saved up. */
    @Test
    public void eachSwitchSilencesItsOwn() {
        for (Topic t : Topic.values()) {
            if (t.feed == null)
                continue;
            on.remove(t);
            look(t.feed, false, notice(t.feed, "X1", HERE));
            assertSaid();
            on.add(t);
            look(t.feed, false, notice(t.feed, "X1", HERE));
            assertSaid();
            look(t.feed, false, notice(t.feed, "X2", HERE));
            assertEquals(t.name(), 1, said.size());
            said.clear();
        }
    }

    @Test
    public void manyAtOnceAreOne() {
        Notice[] n = new Notice[5];
        for (int i = 0; i < n.length; i++)
            n[i] = notice(Feed.UK, "M" + i, i == 1 ? GITMO : north(HERE, 10 * i));
        look(Feed.UK, false, n);
        assertSaid("4 new: " + Feed.UK.title + " | Place M0, you are inside it; Place M2, 9.9 NM "
                + "from you; Place M3, 20 NM from you; and 1 more. Open TFR-TAK to see them.");
        look(Feed.UK, false, notice(Feed.UK, "M5", HERE), notice(Feed.UK, "M6", HERE),
                notice(Feed.UK, "M7", HERE));
        assertEquals(3, said.size());
    }

    /** No notification may take the place of one of another sort. */
    @Test
    public void idsOfEachSortAreApart() throws Exception {
        for (int i = 0; i < 400; i++)
            look(Feed.UK, false, notice(Feed.UK, "I" + i, HERE));
        for (int i : ids)
            assertTrue("" + i, i >= 1000 && i < 10_000);
        assertTrue("" + ids.size(), ids.size() > 380);
        ids.clear();
        tfr("6/4199", Fixtures.utc("2026-11-02T15:00"));
        for (int i : ids)
            assertTrue("" + i, i >= 0 && i < 500);
    }

    // ---- TFRs ---------------------------------------------------------------------

    private void tfr(String id, long at) throws Exception {
        List<Snapshot.Item> items = new ArrayList<>();
        for (TfrListParser.Entry e : TfrListParser.parse(Fixtures.list()).entries)
            if (e.id.equals(id))
                items.add(new Snapshot.Item(e, Fixtures.tfr(id), null, false, 0));
        Snapshot s = new Snapshot(items, at, at, at, null, false, Collections.singletonList(id));
        now = at;
        a.tfrs(s);
        a.look(s, notices, now, f);
    }

    @Test
    public void aNewTfrInAZone() throws Exception {
        LatLon vip = Fixtures.tfr("6/4199").areas.get(0).outline.get(0);
        long at = Fixtures.utc("2026-11-02T15:00");
        zones.add(new Zone("z1", "Visit", vip, 10, true));
        tfr("6/4199", at);
        assertEquals(said.toString(), 1, said.size());
        assertTrue(said.get(0), said.get(0).startsWith("RED New TFR: VIP, in zone Visit | "));
        said.clear();
        on.remove(Topic.TFR);
        tfr("6/4199", at);
        on.add(Topic.TFR);
        securityOnly = true; // a VIP TFR is one of those: see Category
        boolean security = Fixtures.tfr("6/4199").category.isSecurity();
        tfr("6/4199", at);
        assertEquals(security ? 1 : 0, said.size());
    }

    // ---- airports -----------------------------------------------------------------

    private static AirportEvent stop(String airport, LatLon at) throws Exception {
        return AirportEvent.parse(("[{\"airportId\":\"" + airport + "\",\"latitude\":\"" + at.lat
                + "\",\"longitude\":\"" + at.lon + "\",\"groundStop\":{\"impactingCondition\":"
                + "\"wind\",\"startTime\":\"2027-01-01T11:00:00Z\"}}]")
                .getBytes(StandardCharsets.UTF_8)).get(0);
    }

    @Test
    public void anAirportStopInAZone() throws Exception {
        LatLon lax = new LatLon(33.94, -118.4);
        zones.add(new Zone("z1", "LA", north(lax, 20), 25, true));
        NasSnapshot none = PaneFixtures.airports(now, new ArrayList<AirportEvent>());
        NasSnapshot two = PaneFixtures.airports(now, Arrays.asList(stop("LAX", lax),
                stop("SEA", new LatLon(47.4, -122.3))));
        a.nas(none, f);
        a.nas(two, f);
        a.nas(two, f);
        assertSaid("RED Ground stop: LAX, in zone LA"
                + " | Flights to LAX held at departure · wind");
        // near you as well
        self = lax;
        a.nas(none, f);
        a.nas(two, f);
        assertSaid("RED Ground stop: LAX, at your position"
                + " | Flights to LAX held at departure · wind · also in zone LA");
        on.remove(Topic.AIRPORT);
        a.nas(none, f);
        a.nas(two, f);
        on.add(Topic.AIRPORT); // it was there before the switch went on
        a.nas(two, f);
        assertSaid();
    }

    /** No end, no beginning, times of day: nothing falls over. */
    @Test
    public void oddTimes() {
        look(Feed.EUROPE, false, NoticeMaker.circle(Feed.EUROPE, "E1", Notice.Kind.CONFLICT,
                "Somewhere", HERE, 10, 0, Schedule.FOREVER));
        assertSaid("New notice: Conflict zone, you are inside it"
                + " | Somewhere · REF E1 · active now");
    }
}
