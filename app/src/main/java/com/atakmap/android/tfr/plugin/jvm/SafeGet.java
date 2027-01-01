package com.atakmap.android.tfr.plugin.jvm;

import com.atakmap.android.tfr.plugin.core.engine.FaaClient;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;

/**
 * The hardened HTTPS GET shared by the 1.2 clients (FAA airspace layers and
 * the daily GPS file): HTTPS on port 443 to an allowed host only, checked
 * before connecting and again on the response; no redirects; size caps;
 * truncation detected.
 */
final class SafeGet {

    private SafeGet() {
    }

    static final int CONNECT_TIMEOUT_MS = 15000;
    /**
     * The longest one answer may take to arrive. The read timeout only limits
     * each wait, and a few bytes now and then would hold an engine for ever.
     */
    static final long MAX_MS = 5 * 60_000L;

    static boolean allowed(URL u, String... hosts) {
        if (u == null || !"https".equals(u.getProtocol()))
            return false;
        if ((u.getPort() != -1 && u.getPort() != 443) || u.getUserInfo() != null)
            return false;
        String h = u.getHost() == null ? "" : u.getHost().toLowerCase(Locale.US);
        for (String a : hosts) {
            if (a.equals(h))
                return true;
        }
        return false;
    }

    /** The whole answer: within the size and the time, and nothing missing. */
    static byte[] body(HttpURLConnection c, int maxBytes, long maxMs) throws IOException {
        long start = System.nanoTime();
        long len = c.getContentLength(); // -1 if unknown or > 2 GB
        if (len > maxBytes)
            throw new IOException("response too large");
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream(len > 0 ? (int) len : 65536);
            byte[] buf = new byte[16384];
            int n;
            long total = 0;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > maxBytes)
                    throw new IOException("response too large");
                if (System.nanoTime() - start > maxMs * 1_000_000L)
                    throw new IOException("response too slow");
                out.write(buf, 0, n);
            }
            if (len > 0 && total != len)
                throw new IOException("response truncated");
            return out.toByteArray();
        }
    }

    static byte[] get(URL url, int maxBytes, int readTimeoutMs, String userAgent,
            String... hosts) throws IOException {
        return get(url, "application/json, application/octet-stream", maxBytes, readTimeoutMs,
                userAgent, hosts);
    }

    static byte[] get(URL url, String accept, int maxBytes, int readTimeoutMs, String userAgent,
            String... hosts) throws IOException {
        if (!allowed(url, hosts))
            throw new IOException("blocked: not an allowed address");
        HttpURLConnection c = (HttpURLConnection) url.openConnection();
        try {
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(CONNECT_TIMEOUT_MS);
            c.setReadTimeout(readTimeoutMs);
            c.setUseCaches(false);
            c.setRequestProperty("User-Agent", userAgent);
            c.setRequestProperty("Accept", accept);
            int code = c.getResponseCode();
            if (!allowed(c.getURL(), hosts))
                throw new IOException("blocked: response from another host");
            if (code != 200)
                throw new FaaClient.HttpStatusException(code);
            return body(c, maxBytes, MAX_MS);
        } finally {
            c.disconnect();
        }
    }
}
