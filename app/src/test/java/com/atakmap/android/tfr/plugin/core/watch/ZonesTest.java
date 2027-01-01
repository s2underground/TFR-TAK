package com.atakmap.android.tfr.plugin.core.watch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.notice.Feed;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** The alert zones as saved, their names, sizes and ids. */
public class ZonesTest {

    private static Zone zone(String id, String name) {
        return new Zone(id, name, new LatLon(19.9065, -75.2071), 50, true);
    }

    @Test
    public void whatIsSavedComesBack() {
        List<Zone> l = new ArrayList<>();
        l.add(new Zone("z1", "Guant\u00e1namo \"Bay\" \\ \uD83D\uDEE9", new LatLon(19.9065,
                -75.2071), 200, false));
        l.add(new Zone("z9999999", "Zone 1", new LatLon(-89.5, 179.99), 10, true));
        assertEquals(l.toString(), Zones.read(Zones.write(l)).toString());
        assertEquals("[]", Zones.write(new ArrayList<Zone>()));
        assertTrue(Zones.read("[]").isEmpty());
        for (int i = 0; i < 2; i++) {
            Zone a = l.get(i), b = Zones.read(Zones.write(l)).get(i);
            assertEquals(a.at.lat, b.at.lat, 0);
            assertEquals(a.at.lon, b.at.lon, 0);
            assertEquals(a.alerts, b.alerts);
            assertEquals(a.nm, b.nm);
        }
    }

    @Test
    public void junkIsLeftOut() {
        String good = "{\"id\":\"z2\",\"name\":\"B\",\"lat\":1,\"lon\":2,\"nm\":25}";
        for (String s : new String[] { null, "", "x", "{}", "[", "[" + good, "null",
                "[null,1,\"z\",[]]", "[{\"id\":\"z1\"}]", "[{\"id\":\"z1\",\"lat\":95,\"lon\":0}]",
                "[{\"id\":\"1\",\"lat\":5,\"lon\":0}]", "[{\"id\":\"z0\",\"lat\":5,\"lon\":0}]",
                "[{\"id\":\"z12345678\",\"lat\":5,\"lon\":0}]" })
            assertTrue(s, Zones.read(s).isEmpty());
        // bad ones beside a good one, and the same id twice
        List<Zone> l = Zones.read("[7," + good + ",{\"id\":\"z3\"}," + good + ",{\"id\":\"z4\","
                + "\"lat\":\"3\",\"lon\":4,\"nm\":\"x\",\"name\":\" \\n \"}]");
        assertEquals(2, l.size());
        assertEquals("B", l.get(0).name);
        assertEquals(25, l.get(0).nm);
        assertTrue("alerts unless it says not", l.get(0).alerts);
        assertEquals("Zone 1", l.get(1).name);
        assertEquals(Zones.DEFAULT_NM, l.get(1).nm);

        StringBuilder b = new StringBuilder("[");
        for (int i = 1; i <= 500; i++)
            b.append(i == 1 ? "" : ",").append("{\"id\":\"z").append(i)
                    .append("\",\"lat\":1,\"lon\":1}");
        assertEquals(Zones.MAX, Zones.read(b + "]").size());
    }

    @Test
    public void sizes() {
        assertEquals(50, Zones.size(50));
        assertEquals(200, Zones.size(100_000));
        assertEquals(10, Zones.size(1));
        assertEquals(50, Zones.size(0));
        assertEquals(50, Zones.size(-5));
        assertEquals(100, Zones.size(120));
        assertEquals(200, Zones.size(Integer.MAX_VALUE));
        Zones.sizes()[0] = 7;
        assertEquals(10, Zones.sizes()[0]);
    }

    @Test
    public void names() {
        assertEquals("Guantanamo Bay", Zones.name("  Guantanamo \n\t Bay "));
        assertEquals("", Zones.name(null));
        assertEquals("", Zones.name(" \u00a0\u200b\n"));
        assertEquals("a b", Zones.name("a\u202eb")); // no reversed text
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 5000; i++)
            b.append('x');
        assertEquals(Zones.MAX_NAME, Zones.name(b.toString()).length());
        b.setLength(Zones.MAX_NAME - 1);
        String cut = Zones.name(b + "\uD83D\uDEE9 and more");
        assertEquals("no half characters", b.toString(), cut);
    }

    @Test
    public void nextOnes() {
        List<Zone> l = new ArrayList<>();
        assertEquals("z1", Zones.nextId(l));
        assertEquals("Zone 1", Zones.nextName(l));
        l.add(zone("z4", "Zone 1"));
        l.add(zone("z2", "Zone 3"));
        assertEquals("z5", Zones.nextId(l)); // never one a notification may still name
        assertEquals("Zone 2", Zones.nextName(l));
        l.add(zone("z9999999", "x"));
        assertEquals("z1", Zones.nextId(l));
        assertEquals("z4", Zones.find(l, "z4").id);
        assertNull(Zones.find(l, "z1"));
        assertNull(Zones.find(l, null));
    }

    @Test
    public void everySourceHasItsTopic() {
        for (Feed f : Feed.values()) {
            assertEquals(f, Topic.of(f).feed);
            assertEquals(f.title, Topic.of(f).title);
        }
        assertEquals(Feed.values().length + 3, Topic.values().length);
        assertFalse(Topic.WEATHER.onAtFirst);
        assertNull(Topic.of("x"));
        assertEquals(Topic.TFR, Topic.of("TFR"));
    }
}
