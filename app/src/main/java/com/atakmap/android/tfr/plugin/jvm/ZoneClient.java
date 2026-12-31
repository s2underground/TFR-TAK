package com.atakmap.android.tfr.plugin.jvm;

import com.atakmap.android.tfr.plugin.core.engine.NoticeMonitor;
import com.atakmap.android.tfr.plugin.core.notice.PdfText;
import com.atakmap.android.tfr.plugin.core.notice.ZoneBulletins;

import java.io.IOException;
import java.net.URL;

/** Reads EASA's conflict zone bulletins from www.easa.europa.eu: the list and each PDF (no key). */
public final class ZoneClient implements NoticeMonitor.Source {

    public static final String HOST = "www.easa.europa.eu";

    private final String userAgent;

    public ZoneClient(String pluginVersion) {
        this("TFR-TAK/" + pluginVersion + " (ATAK plugin)", null);
    }

    /** For tests: the whole user agent. */
    ZoneClient(String userAgent, Void test) {
        this.userAgent = userAgent;
    }

    @Override
    public byte[] page() throws IOException {
        return SafeGet.get(new URL("https://" + HOST + ZoneBulletins.LIST), "application/json",
                ZoneBulletins.MAX_BYTES, HttpFaaClient.READ_TIMEOUT_MS, userAgent, HOST);
    }

    @Override
    public byte[] pdf(String path) throws IOException {
        if (!ZoneBulletins.isPath(path))
            throw new IOException("blocked: not an EASA bulletin");
        return SafeGet.get(new URL("https://" + HOST + path), "application/pdf",
                PdfText.MAX_BYTES, HttpFaaClient.READ_TIMEOUT_MS, userAgent, HOST);
    }
}
