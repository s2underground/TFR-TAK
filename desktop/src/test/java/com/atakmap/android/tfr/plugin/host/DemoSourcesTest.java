package com.atakmap.android.tfr.plugin.host;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.atakmap.android.tfr.plugin.core.airspace.AirLayer;
import com.atakmap.android.tfr.plugin.core.engine.FaaClient;
import com.atakmap.android.tfr.plugin.core.engine.NasMonitor;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import org.junit.Test;

/** The recorded test data served as the FAA's answers. */
public class DemoSourcesTest {

    static File root() throws Exception {
        return new File(DemoSourcesTest.class
                .getResource("/fixtures/" + DemoSources.TFR_SET + "/list.json").toURI())
                .getParentFile().getParentFile().getParentFile();
    }

    @Test
    public void servesTheNov3TfrsAnd404sTheRest() throws Exception {
        DemoSources d = new DemoSources(root());
        FaaClient faa = d.faa();
        assertArrayEquals(Files.readAllBytes(new File(root(),
                "fixtures/2026-11-03/list.json").toPath()), faa.fetchList());
        assertTrue(new String(faa.fetchDetail("4/9383"), StandardCharsets.UTF_8)
                .contains("9383"));
        try {
            faa.fetchDetail("6/0001");
            fail();
        } catch (FaaClient.HttpStatusException e) {
            assertEquals(404, e.status);
        }
    }

    @Test
    public void replaysTheEveningOfNov13() throws Exception {
        NasMonitor.Source nas = new DemoSources(root()).nas();
        String first = new String(nas.advisoryList(DemoSources.NAS_DATE),
                StandardCharsets.ISO_8859_1);
        String later = new String(nas.advisoryList(DemoSources.NAS_DATE),
                StandardCharsets.ISO_8859_1);
        assertTrue(!first.equals(later));
        assertEquals(later, new String(nas.advisoryList(DemoSources.NAS_DATE),
                StandardCharsets.ISO_8859_1));
        // other days were not recorded: the server's empty answer
        assertTrue(new String(nas.advisoryList(20261112), StandardCharsets.ISO_8859_1)
                .contains("Database Results"));
        assertTrue(nas.airportEvents().length > 0);
        assertTrue(nas.advisoryText(DemoSources.NAS_DATE, 111).length > 0);
        assertTrue(nas.advisoryText(DemoSources.NAS_DATE, 9999).length > 0);
    }

    @Test
    public void airspaceFailsPlainly() throws Exception {
        try {
            new DemoSources(root()).airspace().page(AirLayer.values()[0].sources.get(0), 0);
            fail();
        } catch (IOException e) {
            assertEquals("no recorded FAA airspace pages yet", e.getMessage());
        }
    }

    @Test(expected = FileNotFoundException.class)
    public void aFolderWithoutTheDataIsRefused() throws Exception {
        new DemoSources(new File(root(), "fixtures"));
    }
}
