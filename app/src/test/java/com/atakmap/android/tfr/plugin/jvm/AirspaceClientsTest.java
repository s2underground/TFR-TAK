package com.atakmap.android.tfr.plugin.jvm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.atakmap.android.tfr.plugin.core.airspace.AirLayer;

import org.junit.Test;

import java.io.IOException;
import java.net.URL;

/** Request building and the host allowlist for the 1.2 downloads (offline). */
public class AirspaceClientsTest {

    @Test
    public void allowlistIsStrict() throws Exception {
        String h = ArcGisClient.HOST;
        assertTrue(SafeGet.allowed(new URL("https://services6.arcgis.com/x"), h));
        assertTrue(SafeGet.allowed(new URL("https://SERVICES6.ARCGIS.COM:443/x"), h));
        assertFalse(SafeGet.allowed(new URL("http://services6.arcgis.com/x"), h));
        assertFalse(SafeGet.allowed(new URL("https://services6.arcgis.com:8443/x"), h));
        assertFalse(SafeGet.allowed(new URL("https://user@services6.arcgis.com/x"), h));
        assertFalse(SafeGet.allowed(new URL("https://services6.arcgis.com.evil.example/x"), h));
        assertFalse(SafeGet.allowed(new URL("https://evil.example/services6.arcgis.com"), h));
        assertFalse(SafeGet.allowed(null, h));
    }

    @Test
    public void pageUrlsStayOnTheFaaService() throws Exception {
        for (AirLayer l : AirLayer.values()) {
            for (AirLayer.Source s : l.sources) {
                URL u = s.where == null
                        ? ArcGisClient.boxUrl(s, 38.0, -77.25, 38.25, -77.0, 0)
                        : ArcGisClient.pageUrl(s, 2000);
                assertTrue(u.toString(), SafeGet.allowed(u, ArcGisClient.HOST));
                assertTrue(u.getPath(), u.getPath().startsWith(
                        "/ssFJjBXIUyZDrSYZ/ArcGIS/rest/services/" + s.service
                                + "/FeatureServer/0/query"));
                assertTrue(u.getQuery().contains("f=geojson"));
                assertTrue(u.getQuery().contains("outSR=4326"));
            }
        }
        URL u = ArcGisClient.boxUrl(AirLayer.UAS_GRID.sources.get(0), 38.0, -77.25, 38.25, -77.0, 4000);
        assertTrue(u.getQuery().contains("geometry=-77.2500,38.0000,-77.0000,38.2500"));
        assertTrue(u.getQuery().contains("resultOffset=4000"));
    }

    @Test
    public void badQueriesAreRefusedBeforeAnyRequest() {
        AirLayer.Source whole = AirLayer.PROHIBITED.sources.get(0);
        AirLayer.Source tiled = AirLayer.UAS_GRID.sources.get(0);
        refuse(() -> ArcGisClient.pageUrl(tiled, 0));
        refuse(() -> ArcGisClient.pageUrl(whole, -1));
        refuse(() -> ArcGisClient.pageUrl(whole, ArcGisClient.MAX_OFFSET + 1));
        refuse(() -> ArcGisClient.boxUrl(tiled, 39, -77, 38, -76, 0));
        refuse(() -> ArcGisClient.boxUrl(tiled, -91, -77, 38, -76, 0));
        refuse(() -> ArcGisClient.boxUrl(tiled, 38, -181, 39, -76, 0));
        refuse(() -> ArcGisClient.boxUrl(tiled, Double.NaN, -77, 38, -76, 0));
    }

    @Test
    public void dailyFileComesFromTheS2Repo() throws Exception {
        URL u = new URL(DailyClient.URL);
        assertTrue(SafeGet.allowed(u, DailyClient.HOST));
        assertEquals("/s2underground/gps-quality-daily/main/data/latest.json.gz", u.getPath());
    }

    interface Call {
        URL run() throws IOException;
    }

    private static void refuse(Call c) {
        try {
            c.run();
            fail("accepted");
        } catch (IOException expected) {
            // ok
        }
    }
}
