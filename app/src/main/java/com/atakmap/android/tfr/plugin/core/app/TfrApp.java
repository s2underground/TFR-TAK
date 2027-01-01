package com.atakmap.android.tfr.plugin.core.app;

import com.atakmap.android.tfr.plugin.core.airspace.AirLayer;
import com.atakmap.android.tfr.plugin.core.engine.AirspaceSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.GpsSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.NasSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.NoticeSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.Snapshot;
import com.atakmap.android.tfr.plugin.core.notice.Feed;
import com.atakmap.android.tfr.plugin.core.present.Format;
import com.atakmap.android.tfr.plugin.core.present.Rows;
import com.atakmap.android.tfr.plugin.core.screen.Act;
import com.atakmap.android.tfr.plugin.core.screen.Header;
import com.atakmap.android.tfr.plugin.core.screen.NationalBar;
import com.atakmap.android.tfr.plugin.core.screen.Pages;
import com.atakmap.android.tfr.plugin.core.screen.PaneQuery;
import com.atakmap.android.tfr.plugin.core.screen.Screen;
import com.atakmap.android.tfr.plugin.core.watch.Topic;

import java.util.List;
import java.util.TimeZone;

/**
 * The pane's controller (1.2's pane behaviour, without a toolkit): which
 * page is open, the switches and filters, the detail pages, what each tap
 * does, and when a page needs rebuilding. A host (the ATAK pane; later a
 * desktop or TAK-X window) feeds it snapshots, draws its {@link Frame}s,
 * hands taps back as {@link Act}s and carries out the {@link Outcome}.
 * One thread (the host's UI thread).
 */
public final class TfrApp {

    /** The plugin side: what a tap may ask of the map, the engines and the settings. */
    public interface Host extends PaneQuery {
        void refresh();

        void setSecurityOnly(boolean on);

        void setShowEnded(boolean on);

        /** Show or remove every TFR shape on the map. */
        void setMapVisible(boolean on);

        /** Show or hide the TFR labels (shapes stay). */
        void setLabelsVisible(boolean on);

        void setCollapsed(Rows.Box box, boolean collapsed);

        /** Zoom the map to a TFR; false if it has nothing drawn. */
        boolean goTo(String id);

        /** Pan the map to a point. */
        void panTo(double lat, double lon);

        /** Zoom the map to a box. */
        void zoomTo(double south, double west, double north, double east);

        /** A page was opened. */
        void onPage(int page);

        /** Show or remove the worldwide GPS-quality squares. */
        void setGpsLayer(boolean on);

        /** Switch a source of notices on or off. */
        void setFeedOn(Feed f, boolean on);

        /** Switch an airspace layer on or off. */
        void setAirLayer(AirLayer layer, boolean on);

        /** Download the airspace layers that are on again now. */
        void refreshAirspace();

        /** How far out "near you" goes. */
        void setNearNm(int nm);

        void setNearAlerts(boolean on);

        void setAlertsTo(Topic t, boolean on);

        void setZonesOnMap(boolean on);

        /** Make an alert zone at the map's centre: asks its name, then opens its page. */
        void newZone();

        /** Asks a zone's new name, then opens its page again. */
        void renameZone(String id);

        /** Put a zone at the map's centre. */
        void moveZone(String id);

        void setZoneNm(String id, int nm);

        void setZoneAlerts(String id, boolean on);

        void deleteZone(String id);
    }

    private final Host host;
    private final Pages.State st = new Pages.State();
    private String lastSig;

    public TfrApp(Host host, boolean onMap, boolean labels, boolean securityOnly,
            boolean showEnded, boolean gpsLayer) {
        this.host = host;
        st.onMap = onMap;
        st.labels = labels;
        st.securityOnly = securityOnly;
        st.showEnded = showEnded;
        st.gpsLayer = gpsLayer;
    }

    // ---- data -----------------------------------------------------------------

    public void update(Snapshot s) {
        st.snap = s;
    }

    public void updateNas(NasSnapshot s) {
        st.nas = s;
    }

    public void updateGps(GpsSnapshot s) {
        st.gps = s;
    }

    public void updateAirspace(AirspaceSnapshot s) {
        st.air = s;
    }

    public void updateNotices(NoticeSnapshot s) {
        st.notices.put(s.feed, s);
    }

    // ---- pages ----------------------------------------------------------------

    public int page() {
        return st.page;
    }

    public Outcome showPage(int p) {
        st.page = p >= Pages.PAGE_HOME && p <= Pages.PAGE_ZONES ? p : Pages.PAGE_HOME;
        st.detailTfr = null;
        st.detailAirport = null;
        st.detailAir = null;
        st.detailNotice = null;
        st.feed = null;
        st.zone = null;
        st.deleting = false;
        host.onPage(st.page);
        return Outcome.NEW_PAGE;
    }

    /** A TFR's detail page (from the list or a tap on its shape). */
    public Outcome showDetail(String id) {
        showPage(Pages.PAGE_TFRS);
        st.detailTfr = id;
        return Outcome.NEW_PAGE;
    }

    /** Details of an airspace area tapped on the map. */
    public Outcome showAirDetail(String uid) {
        showPage(Pages.PAGE_LAYERS);
        st.detailAir = uid;
        return Outcome.NEW_PAGE;
    }

    /** A notice, from a list or a tap on its area; Back returns to the list it was in. */
    public Outcome showNotice(String key) {
        Feed list = st.page == Pages.PAGE_NOTAMS ? st.feed : null;
        showPage(Pages.PAGE_NOTAMS);
        st.feed = list;
        st.detailNotice = key;
        return Outcome.NEW_PAGE;
    }

    /** All notices of one source. */
    public Outcome showFeed(Feed f) {
        showPage(Pages.PAGE_NOTAMS);
        st.feed = f;
        return Outcome.NEW_PAGE;
    }

    /** An alert zone's page. */
    public Outcome showZone(String id) {
        showPage(Pages.PAGE_ZONES);
        st.zone = id;
        return Outcome.NEW_PAGE;
    }

    /** On a list of what is around a place: what is opened from it goes back to it. */
    private boolean inPlaceList() {
        return st.page == Pages.PAGE_NEAR || st.page == Pages.PAGE_ZONES;
    }

    /** Back from a detail page, else to Home; not handled if already home. */
    public Outcome back() {
        if (st.inDetail()) {
            st.detailTfr = null;
            st.detailAirport = null;
            st.detailAir = null;
            st.detailNotice = null;
            return Outcome.REDRAW;
        }
        if (st.feed != null)
            return showPage(Pages.PAGE_NOTAMS);
        if (st.zone != null)
            return showPage(Pages.PAGE_ZONES);
        if (st.page == Pages.PAGE_HOME)
            return Outcome.NOT_HANDLED;
        return showPage(Pages.PAGE_HOME);
    }

    // ---- taps -----------------------------------------------------------------

    /** Does what a tapped item asks. */
    public Outcome tap(Act a) {
        switch (a.kind) {
            case BACK:
                return back();
            case REFRESH:
                host.refresh();
                return Outcome.NONE;
            case PAGE:
                return showPage(a.page);
            case TOGGLE_MAP:
                st.onMap = !st.onMap;
                host.setMapVisible(st.onMap);
                return Outcome.REDRAW;
            case TOGGLE_LABELS:
                st.labels = !st.labels;
                host.setLabelsVisible(st.labels);
                return Outcome.REDRAW;
            case TOGGLE_GPS:
                st.gpsLayer = !st.gpsLayer;
                host.setGpsLayer(st.gpsLayer);
                return Outcome.REDRAW;
            case FEED_ON_MAP:
                host.setFeedOn(a.feed(), a.on);
                return Outcome.REDRAW;
            case FEED:
                return showFeed(a.feed());
            case NOTICE:
                if (!inPlaceList())
                    return showNotice(a.id);
                st.detailNotice = a.id;
                return Outcome.NEW_PAGE;
            case FILTER_ALL:
                st.securityOnly = false;
                host.setSecurityOnly(false);
                return Outcome.REDRAW;
            case FILTER_SECURITY:
                st.securityOnly = true;
                host.setSecurityOnly(true);
                return Outcome.REDRAW;
            case FILTER_ENDED:
                st.showEnded = !st.showEnded;
                host.setShowEnded(st.showEnded);
                return Outcome.REDRAW;
            case SECTION:
                host.setCollapsed(a.box, a.on);
                return Outcome.REDRAW;
            case DETAIL:
                if (!inPlaceList())
                    return showDetail(a.id);
                st.detailTfr = a.id;
                return Outcome.NEW_PAGE;
            case GO_TO:
                host.goTo(a.id);
                return Outcome.NONE;
            case AIRPORT:
                st.detailAirport = a.airport;
                st.detailAirportDist = a.distanceM;
                st.detailTfr = null;
                return Outcome.NEW_PAGE;
            case PAN:
                host.panTo(a.lat, a.lon);
                return Outcome.NONE;
            case ZOOM:
                host.zoomTo(a.south, a.west, a.north, a.east);
                return Outcome.NONE;
            case LAYER:
                host.setAirLayer(a.layer, a.on);
                return Outcome.NONE;
            case UPDATE_AIRSPACE:
                host.refreshAirspace();
                return Outcome.NONE;
            case NEAR_NM:
                host.setNearNm(a.nm);
                return Outcome.REDRAW;
            case NEAR_ALERTS:
                host.setNearAlerts(a.on);
                return Outcome.REDRAW;
            case ALERT_TO:
                host.setAlertsTo(a.topic(), a.on);
                return Outcome.REDRAW;
            case ZONES_ON_MAP:
                host.setZonesOnMap(a.on);
                return Outcome.REDRAW;
            case ZONE_NEW:
                host.newZone();
                return Outcome.NONE;
            case ZONE:
                return showZone(a.id);
            case ZONE_RENAME:
                host.renameZone(a.id);
                return Outcome.NONE;
            case ZONE_MOVE:
                host.moveZone(a.id);
                return Outcome.REDRAW;
            case ZONE_NM:
                host.setZoneNm(a.id, a.nm);
                return Outcome.REDRAW;
            case ZONE_ALERTS:
                host.setZoneAlerts(a.id, a.on);
                return Outcome.REDRAW;
            case ZONE_DELETE:
                if (!a.on) {
                    st.deleting = true;
                    return Outcome.REDRAW;
                }
                host.deleteZone(a.id);
                return showPage(Pages.PAGE_ZONES);
            case ZONE_KEEP:
                st.deleting = false;
                return Outcome.REDRAW;
            default:
                throw new IllegalStateException("unhandled " + a);
        }
    }

    // ---- drawing --------------------------------------------------------------

    /**
     * What to show now. The page itself only when force is set or what it
     * shows changed since the last frame. The zone is the host's (times on
     * the pages); clockMs is the host's clock, used only before any data has
     * a time.
     */
    public Frame frame(boolean force, TimeZone zone, long clockMs) {
        Pages pages = new Pages(st, host, new Format(zone));
        Header h = pages.header(clockMs);
        List<NationalBar> n = pages.nationalBar();
        try {
            String sig = pages.signature();
            if (!force && sig.equals(lastSig))
                return new Frame(h, n, null, null);
            lastSig = sig;
            Screen content = pages.content();
            return new Frame(h, n, content, null);
        } catch (RuntimeException e) {
            lastSig = null;
            return new Frame(h, n, null, e);
        }
    }

    /** The page shown is not the last frame's (a display error replaced it). */
    public void invalidate() {
        lastSig = null;
    }
}
