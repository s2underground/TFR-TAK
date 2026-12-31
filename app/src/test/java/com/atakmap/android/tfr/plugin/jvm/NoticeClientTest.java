package com.atakmap.android.tfr.plugin.jvm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeTrue;

import com.atakmap.android.tfr.plugin.core.engine.NoticeMonitor;
import com.atakmap.android.tfr.plugin.core.engine.NoticeSnapshot;

import org.junit.Test;

import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

public class NoticeClientTest {

    private static final String DIR = "/air_traffic/publications/us_restrictions/";

    @Test
    public void urlsStayOnTheFaasPublications() throws Exception {
        assertEquals("https://www.faa.gov" + DIR + "KICZ%20A0062%E2%80%9326%20(Cuba)%20%26%20Haiti%2B.pdf",
                NoticeClient.url(DIR + "KICZ A0062\u201326 (Cuba) & Haiti+.pdf").toString());
        for (String bad : new String[] { null, "", "https://evil.example/x.pdf",
                "//evil.example/air_traffic/publications/x.pdf", "/other/x.pdf",
                DIR + "../../../x.pdf", DIR + "x.html", DIR + "a\\b.pdf", DIR + "x?.pdf", DIR + "x#.pdf",
                DIR + "x\n.pdf" })
            try {
                NoticeClient.url(bad);
                fail(bad);
            } catch (IOException expected) {
                // refused
            }
    }
}
