package com.atakmap.android.tfr.plugin.core.present;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.atakmap.android.tfr.plugin.core.LatLon;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Which notice outlines are drawn, and labels that would lie on each other. */
public class NoticePlanTest {

    private static MapPlan.Shape box(String key, double lat, double lon, double half) {
        return new MapPlan.Shape(NoticePlan.UID_PREFIX + key + "~1", key, "", Arrays.asList(
                new LatLon(lat - half, lon - half), new LatLon(lat + half, lon - half),
                new LatLon(lat + half, lon + half), new LatLon(lat - half, lon + half)),
                0xFFFF0000, 0, MapPlan.Line.SOLID, Double.NaN, "Ban \u00b7 " + key, "SFC\u2013UNL",
                "ACTIVE", key);
    }

    private static List<String> ids(List<MapPlan.Shape> l) {
        List<String> out = new ArrayList<>();
        for (MapPlan.Shape s : l)
            out.add(s.tfrId);
        return out;
    }

    @Test
    public void drawsWhatIsInViewLargestFirst() {
        List<MapPlan.Shape> all = Arrays.asList(box("UK:small", 10, 10, 0.5),
                box("UK:large", 10, 11, 3), box("UK:far", 50, 100, 3),
                box("UK:edge", 10, 26, 2), box("UK:tiny", 10, 10, 0.001));
        assertEquals("[UK:large, UK:edge, UK:small]",
                ids(NoticePlan.inView(all, 0, 0, 20, 20, 1000)).toString());
        // a view over the whole world: only what can be seen at that size
        assertEquals("[UK:far, UK:large]", ids(NoticePlan.inView(Arrays.asList(all.get(0),
                all.get(1), all.get(2)), -85, -180, 85, 180, 50_000)).toString().replace(
                        "UK:large, UK:far", "UK:far, UK:large"));
    }

    @Test
    public void drawsNoMoreThanTheMapCanTake() {
        List<MapPlan.Shape> all = new ArrayList<>();
        for (int i = 0; i < 2000; i++)
            all.add(box("UK:" + i, i % 60, i % 90, 1 + i / 2000.0));
        List<MapPlan.Shape> l = NoticePlan.inView(all, -85, -180, 85, 180, 0);
        assertEquals(NoticePlan.MAX_SHAPES, l.size());
        assertTrue(l.get(0).extentM >= l.get(699).extentM);
    }

    /** The FAA's ban and EASA's bulletin for one country: one label, both named. */
    @Test
    public void labelsOnTheSameSpotBecomeOne() {
        List<MapPlan.Shape> l = Arrays.asList(box("OVERSEAS:a", 30, 50, 5),
                box("EUROPE:b", 30.1, 50.1, 4.9), box("WEATHER:c", 30, 90, 4));
        List<MapPlan.Label> labels = NoticePlan.labels(l, 5000);
        assertEquals(2, labels.size());
        assertEquals("Ban \u00b7 OVERSEAS:a \u00b7 SFC\u2013UNL \u00b7 ACTIVE\n"
                + "Ban \u00b7 EUROPE:b \u00b7 SFC\u2013UNL \u00b7 ACTIVE", labels.get(0).text);
        assertEquals(2, labels.get(0).shapeUids.size());
        // closer in, they no longer lie on each other
        assertEquals(3, NoticePlan.labels(l, 40).size());

        List<MapPlan.Shape> many = new ArrayList<>();
        for (int i = 0; i < 9; i++)
            many.add(box("WEATHER:" + i, 30 + i / 100.0, 50, 5));
        labels = NoticePlan.labels(many, 5000);
        assertEquals(1, labels.size());
        assertTrue(labels.get(0).text, labels.get(0).text.endsWith("\n+ 6 more here"));
        assertEquals(9, labels.get(0).shapeUids.size());
    }

    @Test
    public void aTapFindsItsNotice() {
        assertEquals("OVERSEAS:A0062/26", NoticePlan.keyOf("tfrtak-ntc-OVERSEAS:A0062/26~1"));
        assertEquals("WEATHER:0 KKCI SIGMET 1 #2",
                NoticePlan.keyOf("tfrtak-ntc-WEATHER:0 KKCI SIGMET 1 #2~12"));
        for (String s : new String[] { null, "", "tfrtak-ntc-", "tfrtak-ntc-~1",
                "tfrtak-ntc-NOPE:1~1", "tfrtak-ntc-OVERSEAS:x", "OVERSEAS:A0062/26~1" })
            assertNull(s, NoticePlan.keyOf(s));
    }
}
