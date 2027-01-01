package com.atakmap.android.tfr.plugin.jvm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Reading an answer: all of it, within the size and the time. */
public class SafeGetTest {

    private static HttpURLConnection answer(final int length, final InputStream body)
            throws IOException {
        return new HttpURLConnection(new URL("https://msi.nga.mil/x")) {
            @Override
            public void connect() {
            }

            @Override
            public void disconnect() {
            }

            @Override
            public boolean usingProxy() {
                return false;
            }

            @Override
            public int getContentLength() {
                return length;
            }

            @Override
            public InputStream getInputStream() {
                return body;
            }
        };
    }

    private static InputStream bytes(int n) {
        return new ByteArrayInputStream(new byte[n]);
    }

    private static void refused(String why, HttpURLConnection c, long maxMs) {
        try {
            SafeGet.body(c, 1000, maxMs);
            fail(why);
        } catch (IOException e) {
            assertEquals(why, e.getMessage());
        }
    }

    @Test
    public void readsAWholeAnswerOnly() throws Exception {
        assertEquals(700, SafeGet.body(answer(700, bytes(700)), 1000, 60_000).length);
        assertEquals(700, SafeGet.body(answer(-1, bytes(700)), 1000, 60_000).length);
        refused("response too large", answer(2000, bytes(2000)), 60_000);
        refused("response too large", answer(-1, bytes(2000)), 60_000);
        refused("response truncated", answer(900, bytes(700)), 60_000);
    }

    /** Found in the 1.2 audit: a byte now and then never runs into the read timeout. */
    @Test(timeout = 10_000)
    public void anAnswerThatTricklesInIsGivenUp() throws Exception {
        refused("response too slow", answer(-1, new InputStream() {
            @Override
            public int read() throws IOException {
                try {
                    Thread.sleep(5);
                } catch (InterruptedException e) {
                    throw new IOException(e);
                }
                return 'x';
            }

            @Override
            public int read(byte[] b, int off, int len) throws IOException {
                b[off] = (byte) read();
                return 1;
            }
        }), 100);
    }
}
