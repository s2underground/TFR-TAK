package com.atakmap.android.tfr.plugin.jvm;

import com.atakmap.android.tfr.plugin.core.engine.NoticeMonitor;
import com.atakmap.android.tfr.plugin.core.notice.NoticeList;
import com.atakmap.android.tfr.plugin.core.notice.PdfText;

import java.io.IOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Reads the FAA's overseas security notices from www.faa.gov: the
 * "Prohibitions, Restrictions and Notices" page and the PDFs it links (no
 * key). The page's own links decide the PDFs' paths, so each must be a PDF in
 * the FAA's publications folder ({@link NoticeList#isPath}) and is encoded
 * here; the host is fixed and redirects are not followed ({@link SafeGet}).
 */
public final class NoticeClient implements NoticeMonitor.Source {

    public static final String HOST = "www.faa.gov";
    private static final String PLAIN = "/-_.,()'";

    private final String userAgent;

    public NoticeClient(String pluginVersion) {
        this("TFR-TAK/" + pluginVersion + " (ATAK plugin)", null);
    }

    /** For tests: the whole user agent. */
    NoticeClient(String userAgent, Void test) {
        this.userAgent = userAgent;
    }

    @Override
    public byte[] page() throws IOException {
        return SafeGet.get(new URL("https://" + HOST + NoticeList.PAGE), "text/html",
                NoticeList.MAX_BYTES, HttpFaaClient.READ_TIMEOUT_MS, userAgent, HOST);
    }

    @Override
    public byte[] pdf(String path) throws IOException {
        return SafeGet.get(url(path), "application/pdf", PdfText.MAX_BYTES,
                HttpFaaClient.READ_TIMEOUT_MS, userAgent, HOST);
    }

    static URL url(String path) throws IOException {
        if (!NoticeList.isPath(path))
            throw new IOException("blocked: not an FAA notice");
        StringBuilder b = new StringBuilder("https://" + HOST);
        for (byte c : path.getBytes(StandardCharsets.UTF_8)) {
            if (c >= '0' && c <= '9' || c >= 'A' && c <= 'Z' || c >= 'a' && c <= 'z'
                    || PLAIN.indexOf(c) >= 0)
                b.append((char) c);
            else
                b.append(String.format(java.util.Locale.US, "%%%02X", c & 255));
        }
        return new URL(b.toString());
    }
}
