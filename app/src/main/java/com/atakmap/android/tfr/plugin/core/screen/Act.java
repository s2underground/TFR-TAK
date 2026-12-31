package com.atakmap.android.tfr.plugin.core.screen;

import com.atakmap.android.tfr.plugin.core.airspace.AirLayer;
import com.atakmap.android.tfr.plugin.core.nas.AirportEvent;
import com.atakmap.android.tfr.plugin.core.notice.Feed;
import com.atakmap.android.tfr.plugin.core.present.Rows;

import java.util.Locale;

/** What a tap does. The host hands it back to the core unchanged. */
public final class Act {

    public enum Kind {
        /** Back from a detail page, else to Home. */
        BACK,
        /** Download everything again now. */
        REFRESH,
        /** Open a page ({@link #page}). */
        PAGE,
        TOGGLE_MAP,
        TOGGLE_LABELS,
        TOGGLE_GPS,
        /** Switch a notice source ({@link #feed()}) on ({@link #on}) or off. */
        FEED_ON_MAP,
        /** Open a notice source's list ({@link #feed()}). */
        FEED,
        /** Open a notice ({@link #id}: its key). */
        NOTICE,
        FILTER_ALL,
        FILTER_SECURITY,
        FILTER_ENDED,
        /** Collapse ({@link #on}) or open a TFR list section ({@link #box}). */
        SECTION,
        /** Open a TFR's detail page ({@link #id}). */
        DETAIL,
        /** Zoom the map to a TFR ({@link #id}). */
        GO_TO,
        /** Open an airport's detail page. */
        AIRPORT,
        /** Pan the map to {@link #lat}, {@link #lon}. */
        PAN,
        /** Zoom the map to a box (south, west, north, east). */
        ZOOM,
        /** Switch an airspace layer on ({@link #on}) or off. */
        LAYER,
        /** Download the airspace layers that are on again now. */
        UPDATE_AIRSPACE
    }

    public final Kind kind;
    public final int page;
    public final String id;
    public final Rows.Box box;
    public final AirLayer layer;
    public final boolean on;
    public final AirportEvent airport;
    /** AIRPORT: metres from you, NaN if unknown. */
    public final double distanceM;
    public final double lat, lon;
    public final double south, west, north, east;

    private Act(Kind kind, int page, String id, Rows.Box box, AirLayer layer, boolean on,
            AirportEvent airport, double distanceM, double lat, double lon, double south,
            double west, double north, double east) {
        this.kind = kind;
        this.page = page;
        this.id = id;
        this.box = box;
        this.layer = layer;
        this.on = on;
        this.airport = airport;
        this.distanceM = distanceM;
        this.lat = lat;
        this.lon = lon;
        this.south = south;
        this.west = west;
        this.north = north;
        this.east = east;
    }

    private static Act make(Kind k) {
        return new Act(k, -1, null, null, null, false, null, Double.NaN, Double.NaN,
                Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN);
    }

    public static Act of(Kind k) {
        return make(k);
    }

    public static Act page(int p) {
        return new Act(Kind.PAGE, p, null, null, null, false, null, Double.NaN, Double.NaN,
                Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN);
    }

    public static Act detail(String id) {
        return withId(Kind.DETAIL, id);
    }

    public static Act goTo(String id) {
        return withId(Kind.GO_TO, id);
    }

    /** A notice's page, by {@code Notice.key()}. */
    public static Act notice(String key) {
        return withId(Kind.NOTICE, key);
    }

    /** A notice source's list. */
    public static Act feed(Feed f) {
        return withId(Kind.FEED, f.name());
    }

    public static Act feedOnMap(Feed f, boolean on) {
        return new Act(Kind.FEED_ON_MAP, -1, f.name(), null, null, on, null, Double.NaN,
                Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN);
    }

    /** The source of a FEED or FEED_ON_MAP. */
    public Feed feed() {
        return Feed.of(id);
    }

    private static Act withId(Kind k, String id) {
        return new Act(k, -1, id, null, null, false, null, Double.NaN, Double.NaN, Double.NaN,
                Double.NaN, Double.NaN, Double.NaN, Double.NaN);
    }

    public static Act section(Rows.Box box, boolean collapse) {
        return new Act(Kind.SECTION, -1, null, box, null, collapse, null, Double.NaN,
                Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN);
    }

    public static Act layer(AirLayer l, boolean on) {
        return new Act(Kind.LAYER, -1, null, null, l, on, null, Double.NaN, Double.NaN,
                Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN);
    }

    public static Act airport(AirportEvent e, double distanceM) {
        return new Act(Kind.AIRPORT, -1, null, null, null, false, e, distanceM, Double.NaN,
                Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN);
    }

    public static Act pan(double lat, double lon) {
        return new Act(Kind.PAN, -1, null, null, null, false, null, Double.NaN, lat, lon,
                Double.NaN, Double.NaN, Double.NaN, Double.NaN);
    }

    public static Act zoom(double south, double west, double north, double east) {
        return new Act(Kind.ZOOM, -1, null, null, null, false, null, Double.NaN, Double.NaN,
                Double.NaN, south, west, north, east);
    }

    @Override
    public String toString() {
        switch (kind) {
            case PAGE:
                return "PAGE " + page;
            case DETAIL:
            case GO_TO:
            case NOTICE:
            case FEED:
                return kind + " " + id;
            case FEED_ON_MAP:
                return "FEED_ON_MAP " + id + (on ? " on" : " off");
            case SECTION:
                return "SECTION " + box + (on ? " collapse" : " open");
            case LAYER:
                return "LAYER " + layer + (on ? " on" : " off");
            case AIRPORT:
                return "AIRPORT " + airport.key();
            case PAN:
                return String.format(Locale.US, "PAN %.5f,%.5f", lat, lon);
            case ZOOM:
                return String.format(Locale.US, "ZOOM %.5f,%.5f,%.5f,%.5f", south, west,
                        north, east);
            default:
                return kind.name();
        }
    }
}
