package com.atakmap.android.tfr.plugin.net;

import com.atakmap.android.tfr.plugin.core.airspace.AirFeature;
import com.atakmap.android.tfr.plugin.core.airspace.AirLayer;

import java.io.IOException;
import java.net.URL;
import java.util.Locale;

/**
 * Reads the FAA's permanent airspace layers from its public ArcGIS feature
 * services (services6.arcgis.com, no key), as GeoJSON pages. Every query is
 * built from the fixed sources in {@link AirLayer}; the only variable parts
 * are a page offset and, for the tiled drone grid, a bounding box of numbers.
 */
public final class ArcGisClient {

    public static final String HOST = "services6.arcgis.com";
    static final String BASE = "https://" + HOST
            + "/ssFJjBXIUyZDrSYZ/ArcGIS/rest/services/";
    /** Features per page (the services' maximum). */
    public static final int PAGE = 2000;
    static final int MAX_OFFSET = 100000;
    static final int MAX_BOX_BYTES = 8 * 1024 * 1024;

    private final String userAgent;

    public ArcGisClient(String pluginVersion) {
        this.userAgent = "TFR-TAK/" + pluginVersion
                + " (ATAK plugin; s2underground@protonmail.com)";
    }

    static URL pageUrl(AirLayer.Source s, int offset) throws IOException {
        if (s.where == null || offset < 0 || offset > MAX_OFFSET)
            throw new IOException("bad query");
        return new URL(BASE + s.service + "/FeatureServer/0/query?where=" + s.where
                + common(s) + "&resultOffset=" + offset + "&resultRecordCount=" + PAGE);
    }

    static URL boxUrl(AirLayer.Source s, double south, double west, double north,
            double east, int offset) throws IOException {
        if (!(south >= -90 && north <= 90 && south < north && west >= -180
                && east <= 180 && west < east) || offset < 0 || offset > MAX_OFFSET)
            throw new IOException("bad box");
        return new URL(BASE + s.service + "/FeatureServer/0/query?"
                + String.format(Locale.US, "geometry=%.4f,%.4f,%.4f,%.4f",
                        west, south, east, north)
                + "&geometryType=esriGeometryEnvelope&inSR=4326"
                + "&spatialRel=esriSpatialRelIntersects&where=1%3D1" + common(s)
                + "&resultOffset=" + offset + "&resultRecordCount=" + PAGE);
    }

    private static String common(AirLayer.Source s) {
        return "&outFields=" + s.fields
                + (s.offsetDeg > 0
                        ? String.format(Locale.US, "&maxAllowableOffset=%.4f", s.offsetDeg)
                        : "")
                + "&geometryPrecision=5&outSR=4326&f=geojson";
    }

    /** One page of a whole layer. */
    public byte[] page(AirLayer.Source s, int offset) throws IOException {
        return SafeGet.get(pageUrl(s, offset), AirFeature.MAX_BYTES, 90000, userAgent,
                HOST);
    }

    /** One page of a tiled layer within a box. */
    public byte[] box(AirLayer.Source s, double south, double west, double north,
            double east, int offset) throws IOException {
        return SafeGet.get(boxUrl(s, south, west, north, east, offset), MAX_BOX_BYTES,
                60000, userAgent, HOST);
    }
}
