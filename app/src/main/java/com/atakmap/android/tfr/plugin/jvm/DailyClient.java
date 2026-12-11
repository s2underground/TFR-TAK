package com.atakmap.android.tfr.plugin.jvm;

import com.atakmap.android.tfr.plugin.core.gps.DailyGrid;

import java.io.IOException;
import java.net.URL;

/**
 * Downloads the shared daily GPS-quality file from the public
 * s2underground/gps-quality-daily repository. A fixed address: the request
 * carries nothing about the user or their position.
 */
public final class DailyClient {

    public static final String HOST = "raw.githubusercontent.com";
    public static final String URL = "https://" + HOST
            + "/s2underground/gps-quality-daily/main/data/latest.json.gz";

    private final String userAgent;

    public DailyClient(String pluginVersion) {
        this.userAgent = "TFR-TAK/" + pluginVersion
                + " (ATAK plugin; s2underground@protonmail.com)";
    }

    public byte[] latest() throws IOException {
        return SafeGet.get(new URL(URL), DailyGrid.MAX_GZ, 30000, userAgent, HOST);
    }
}
