package com.atakmap.android.tfr.plugin.jvm;

import com.atakmap.android.tfr.plugin.core.engine.FaaClient;
import com.atakmap.android.tfr.plugin.core.engine.FeedMonitor;
import com.atakmap.android.tfr.plugin.core.notice.Feed;
import com.atakmap.android.tfr.plugin.core.notice.GpsTests;
import com.atakmap.android.tfr.plugin.core.notice.PdfText;
import com.atakmap.android.tfr.plugin.core.notice.SeaWarnings;
import com.atakmap.android.tfr.plugin.core.notice.UkNotams;
import com.atakmap.android.tfr.plugin.core.notice.WeatherWarnings;

import java.io.IOException;
import java.net.URL;

/**
 * Fetches the notice sources that come as whole files, none with a key. The
 * addresses are fixed; nothing about the user or their map is in them.
 */
public final class FeedClient implements FeedMonitor.Source {

    static final int READ_TIMEOUT_MS = 60_000;

    private final Feed feed;
    private final String userAgent;

    public FeedClient(Feed feed, String pluginVersion) {
        this(feed, "TFR-TAK/" + pluginVersion + " (ATAK plugin)", null);
    }

    /** For tests: the whole user agent. */
    FeedClient(Feed feed, String userAgent, Void test) {
        this.feed = feed;
        this.userAgent = userAgent;
    }

    @Override
    public byte[] part(int part) throws IOException {
        URL u = url(feed, part);
        switch (feed) {
            case RANGES:
                return SafeGet.get(u, "text/plain", SeaWarnings.MAX_BYTES, READ_TIMEOUT_MS,
                        userAgent, u.getHost());
            case UK:
                return SafeGet.get(u, "application/xml", UkNotams.MAX_BYTES, READ_TIMEOUT_MS,
                        userAgent, u.getHost());
            case WEATHER:
                try {
                    return SafeGet.get(u, "application/json", WeatherWarnings.MAX_BYTES,
                            READ_TIMEOUT_MS, userAgent, u.getHost());
                } catch (FaaClient.HttpStatusException e) {
                    if (e.status == 204) // "no content": none in force
                        return WeatherWarnings.none();
                    throw e;
                }
            default:
                return SafeGet.get(u, "application/pdf", PdfText.MAX_BYTES, READ_TIMEOUT_MS,
                        userAgent, u.getHost());
        }
    }

    static URL url(Feed feed, int part) throws IOException {
        switch (feed) {
            case RANGES:
                // The NGA's own service has been down since Dec 18, 2026; these daily
                // files stay up with it and hold the same warnings.
                return new URL("https://msi.nga.mil/apology_objects/DailyMem"
                        + SeaWarnings.PARTS[part] + ".txt");
            case UK:
                return new URL("https://pibs.nats.co.uk/operational/pibs/PIB.xml");
            case WEATHER:
                return new URL("https://aviationweather.gov/api/data/"
                        + WeatherWarnings.PARTS[part] + "?format=geojson");
            case GPS_TESTS:
                return new URL("https://navcen.uscg.gov" + GpsTests.PATH);
            default:
                throw new IOException("no file for " + feed);
        }
    }
}
