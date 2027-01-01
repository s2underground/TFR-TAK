package com.atakmap.android.tfr.plugin.desktop;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.atakmap.android.tfr.plugin.core.app.Prefs;
import com.atakmap.android.tfr.plugin.core.overlay.OverlayLabel;
import com.atakmap.android.tfr.plugin.core.notice.Feed;
import com.atakmap.android.tfr.plugin.core.overlay.OverlayShape;
import com.atakmap.android.tfr.plugin.core.overlay.Overlays;
import com.atakmap.android.tfr.plugin.core.port.Log;
import com.atakmap.android.tfr.plugin.core.port.Settings;
import com.atakmap.android.tfr.plugin.core.screen.Pages;
import com.atakmap.android.tfr.plugin.core.watch.Zones;
import com.atakmap.android.tfr.plugin.host.DemoSources;
import com.atakmap.android.tfr.plugin.host.EngineSet;
import com.atakmap.android.tfr.plugin.host.FixedPosition;
import com.atakmap.android.tfr.plugin.host.DemoTime;

import java.awt.Component;
import java.awt.Container;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import javax.swing.text.JTextComponent;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * The desktop host end to end on the recorded test data: the real engines
 * on background threads, the core's session on the event dispatch thread,
 * the map panel, the docked Swing pane and the banners, without a window.
 */
public class DesktopWorkflowTest {

    private static final long WAIT_MS = 30_000;

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private Desktop d;
    private DemoTime time;
    private final MemSettings settings = new MemSettings();
    private final List<String> errors = new ArrayList<>();

    @Before
    public void start() throws Exception {
        File fixtures = new File(DesktopWorkflowTest.class
                .getResource("/fixtures/" + DemoSources.TFR_SET + "/list.json").toURI())
                .getParentFile().getParentFile().getParentFile();
        time = new DemoTime(DemoSources.START_MS, TimeZone.getTimeZone("UTC"));
        final EngineSet engines = EngineSet.demo(tmp.newFolder("cache"),
                new DemoSources(fixtures), time);
        final Log log = new Log() {
            @Override
            public void e(String message, Throwable t) {
                synchronized (errors) {
                    errors.add(message + ": " + t);
                }
            }
        };
        d = onEdt(() -> {
            Desktop x = new Desktop(engines, settings,
                    new FixedPosition(TfrDesktop.DEMO_AT), time.clock(), log,
                    TfrDesktop.DEMO_AT.lat, TfrDesktop.DEMO_AT.lon, 9);
            x.map.setSize(1000, 700);
            x.start();
            return x;
        });
    }

    @After
    public void stop() throws Exception {
        if (d != null)
            onEdt(() -> {
                d.stop();
                return null;
            });
    }

    @Test
    public void tfrsReachTheMapAndThePane() throws Exception {
        waitForAllTfrs();
        int[] counts = onEdt(() -> new int[] { d.map.tfrShapes().size(),
                d.map.tfrLabels().size(), d.map.gpsShapes().size() });
        // the plugin's session golden draws 31 shapes and 25 labels for this list
        assertEquals(31, counts[0]);
        assertEquals(25, counts[1]);
        assertEquals("GPS squares are off until switched on", 0, counts[2]);

        // the pane opens on Home with the national status
        onEdt(() -> d.session.showPane());
        assertTrue(onEdt(() -> d.panes.showing()));
        waitFor("the national ground stop in the pane",
                () -> texts(d.panes.pane().component()).contains("NATIONAL GROUND STOP"));
        assertEquals(Pages.PAGE_HOME, (int) onEdt(() -> d.panes.pane().page()));
        assertNoErrors();
    }

    @Test
    public void clickingATfrOnTheMapOpensItsDetails() throws Exception {
        waitForAllTfrs();
        // your position (Washington National) is inside the DC rings
        String id = onEdt(() -> d.map.shapeAt((int) Math.round(d.map.x(TfrDesktop.DEMO_AT.lon)),
                (int) Math.round(d.map.y(TfrDesktop.DEMO_AT.lat))));
        assertNotNull("a TFR under your position", id);
        assertEquals(Overlays.Tap.TFR, Overlays.tapKind(id));
        // the pane is closed: a click opens it on the TFR's details
        assertFalse(onEdt(() -> d.panes.showing()));
        onEdt(() -> {
            d.map.tapped.accept(id);
            return null;
        });
        assertTrue(onEdt(() -> d.panes.showing()));
        assertEquals(Pages.PAGE_TFRS, (int) onEdt(() -> d.panes.pane().page()));
        String detail = onEdt(() -> texts(d.panes.pane().component()));
        assertTrue(detail, detail.contains("FDC " + Overlays.tapOwner(id)));

        // the toolbar button hides it; the session hears it closed
        onEdt(() -> {
            d.togglePane();
            return null;
        });
        assertFalse(onEdt(() -> d.panes.showing()));
        onEdt(() -> {
            d.togglePane();
            return null;
        });
        assertTrue(onEdt(() -> d.panes.showing()));
        assertNoErrors();
    }

    @Test
    public void switchesReachTheMapAndAreSaved() throws Exception {
        waitForAllTfrs();
        onEdt(() -> {
            d.session.setLabelsVisible(false);
            return null;
        });
        assertFalse(onEdt(() -> d.map.labelsOn()));
        assertEquals(Boolean.FALSE, settings.values.get(Prefs.LABELS_VISIBLE));

        onEdt(() -> {
            d.session.setGpsLayer(true);
            return null;
        });
        assertEquals(Boolean.TRUE, settings.values.get(Prefs.GPS_LAYER));
        // the Nov 12 file flags nothing around DC: look at the Baltic
        onEdt(() -> {
            d.map.goTo(55.0, 20.5, 6);
            return null;
        });
        waitFor("GPS squares over the Baltic", () -> !d.map.gpsShapes().isEmpty());

        onEdt(() -> {
            d.session.setMapVisible(false);
            return null;
        });
        assertTrue(onEdt(() -> d.map.tfrShapes().isEmpty()));
        assertEquals(Boolean.FALSE, settings.values.get(Prefs.MAP_VISIBLE));
        assertNoErrors();
    }

    /** Each source: drawn where its notices are, a click opens one, its own switch takes it off. */
    @Test
    public void everyNoticeSourceReachesTheMapAndHasItsSwitch() throws Exception {
        double[][] at = { { 20, -75 }, { 48, 31 }, { 33, -121 }, { 31, -98 }, { 52, -1 },
                { 43, -116 } };
        assertEquals(Feed.values().length, at.length);
        for (Feed f : Feed.values()) {
            double[] p = at[f.ordinal()];
            onEdt(() -> {
                d.map.goTo(p[0], p[1], 5);
                return null;
            });
            waitFor(f + " on the map", () -> drawn(f) != null);
            OverlayShape s = onEdt(() -> drawn(f));
            assertEquals(Overlays.Tap.NOTICE, Overlays.tapKind(s.id));
            onEdt(() -> {
                d.map.tapped.accept(s.id);
                return null;
            });
            assertEquals(Pages.PAGE_NOTAMS, (int) onEdt(() -> d.panes.pane().page()));
            String detail = onEdt(() -> texts(d.panes.pane().component()));
            String ref = Overlays.tapOwner(s.id);
            assertTrue(ref + "\n" + detail, detail.contains("Show on map"));

            onEdt(() -> {
                d.session.setFeedOn(f, false);
                return null;
            });
            assertNull(f.name(), onEdt(() -> drawn(f)));
            assertEquals(Boolean.FALSE, settings.values.get(Prefs.notices(f)));
        }
        assertTrue(onEdt(() -> d.map.noticeShapes().isEmpty()));
        assertTrue(onEdt(() -> d.map.noticeLabels().isEmpty()));
        assertNoErrors();
    }

    /** An alert zone: named in the dialog, drawn, clicked, renamed, moved, sized and deleted. */
    @Test
    public void anAlertZoneIsMadeChangedAndDeleted() throws Exception {
        waitForAllTfrs();
        List<String> asked = new ArrayList<>();
        String[] typed = { null };
        onEdt(() -> {
            d.panes.prompt = (over, question, text) -> {
                asked.add(question + " [" + text + "]");
                return typed[0];
            };
            d.map.goTo(19.9065, -75.2071, 7);
            d.session.newZone(); // called off
            return null;
        });
        assertTrue(onEdt(() -> d.map.zoneShapes().isEmpty()));
        assertNull(settings.values.get(Prefs.ZONES));

        typed[0] = "  Guantanamo ";
        onEdt(() -> {
            d.session.newZone();
            return null;
        });
        assertEquals("[Name this alert zone [Zone 1], Name this alert zone [Zone 1]]",
                asked.toString());
        assertEquals(1, (int) onEdt(() -> d.map.zoneShapes().size()));
        assertEquals("Guantanamo", onEdt(() -> d.map.zoneLabels().get(0).text));
        assertTrue(onEdt(() -> d.panes.showing()));
        assertEquals(Pages.PAGE_ZONES, (int) onEdt(() -> d.panes.pane().page()));
        waitFor("the Cuba closure on the zone's page",
                () -> texts(d.panes.pane().component()).contains("KICZ A0062/26"));

        waitFor("the closure on the map", () -> drawn(Feed.OVERSEAS) != null);

        // a click on its line opens its page; one inside it goes to what is under it
        double north = onEdt(() -> d.map.zoneLabels().get(0).lat);
        String line = onEdt(() -> d.map.shapeAt((int) Math.round(d.map.x(-75.2071)),
                (int) Math.round(d.map.y(north))));
        assertEquals(Overlays.Tap.ZONE, Overlays.tapKind(line));
        String in = onEdt(() -> d.map.shapeAt((int) Math.round(d.map.x(-75.2071)),
                (int) Math.round(d.map.y(19.9065))));
        assertEquals(in, Overlays.Tap.NOTICE, Overlays.tapKind(in));
        onEdt(() -> {
            d.panes.pane().showPage(Pages.PAGE_HOME);
            d.map.tapped.accept(line);
            return null;
        });
        String id = Overlays.tapOwner(line);
        assertTrue(onEdt(() -> texts(d.panes.pane().component())).contains("Guantanamo"));

        typed[0] = "GTMO";
        onEdt(() -> {
            d.session.renameZone(id);
            d.session.setZoneNm(id, 100);
            d.map.goTo(25, -80, 7);
            d.session.moveZone(id);
            return null;
        });
        assertEquals("GTMO", onEdt(() -> d.map.zoneLabels().get(0).text));
        assertEquals(25 + 100 / 60.0, onEdt(() -> d.map.zoneLabels().get(0).lat), 0.02);
        assertEquals(onEdt(() -> Zones.write(d.session.zones())),
                settings.values.get(Prefs.ZONES));
        onEdt(() -> {
            d.session.deleteZone(id);
            return null;
        });
        assertTrue(onEdt(() -> d.map.zoneShapes().isEmpty()));
        assertTrue(onEdt(() -> d.map.zoneLabels().isEmpty()));
        assertNoErrors();
    }

    private OverlayShape drawn(Feed f) {
        for (OverlayShape s : d.map.noticeShapes())
            if (s.id.contains("-" + f.name() + ":"))
                return s;
        return null;
    }

    @Test
    public void theNationwideGroundStopIsPostedAsABanner() throws Exception {
        onEdt(() -> d.session.showPane());
        waitFor("the national ground stop in the pane",
                () -> texts(d.panes.pane().component()).contains("NATIONAL GROUND STOP"));
        // nothing at start: the first look only sets what is already known
        assertTrue(onEdt(() -> d.notifier.shown()).isEmpty());
        // ten minutes on, Refresh: the 23:00Z list brings the nationwide ground stop
        onEdt(() -> {
            time.skip(10 * 60_000L);
            d.session.refresh();
            return null;
        });
        waitFor("the banner", () -> !d.notifier.shown().isEmpty());
        List<BannerNotifier.Posted> shown = onEdt(() -> d.notifier.shown());
        assertEquals(shown.toString(), 1, shown.size());
        assertEquals("RED NATIONAL: NATIONWIDE GROUND STOP"
                + " | FAA Command Center advisory 120 · planned to 0400Z",
                shown.get(0).toString());
        assertTrue(onEdt(() -> d.notifier.banners.isVisible()));
        onEdt(() -> {
            d.notifier.dismiss(shown.get(0).id);
            return null;
        });
        assertFalse(onEdt(() -> d.notifier.banners.isVisible()));
        assertNoErrors();
    }

    @Test
    public void theViewReachesTheCore() throws Exception {
        double[] b = onEdt(() -> d.map.control().bounds());
        assertNotNull(b);
        assertTrue(b[0] < TfrDesktop.DEMO_AT.lat && TfrDesktop.DEMO_AT.lat < b[2]);
        assertTrue(b[1] < TfrDesktop.DEMO_AT.lon && TfrDesktop.DEMO_AT.lon < b[3]);
        // a TFR's zoom-to from the pane fits it on the map
        waitForAllTfrs();
        OverlayLabel far = onEdt(() -> {
            for (OverlayLabel l : d.map.tfrLabels())
                if (l.lat < 35)
                    return l;
            return null;
        });
        assertNotNull(far);
        onEdt(() -> {
            d.session.zoomTo(far.south, far.west, far.north, far.east);
            return null;
        });
        double[] v = onEdt(() -> d.map.control().bounds());
        assertTrue(v[0] <= far.south && far.north <= v[2]);
        assertTrue(v[1] <= far.west && far.east <= v[3]);
        assertTrue("its label shows once it fills the view",
                onEdt(() -> d.map.labelShown(far)));
        assertNoErrors();
    }

    // ---- helpers --------------------------------------------------------

    /** The list comes in parts as details arrive: wait for the whole of it. */
    private void waitForAllTfrs() throws Exception {
        waitFor("all 31 TFR shapes on the map", () -> d.map.tfrShapes().size() >= 31);
    }

    private void assertNoErrors() {
        synchronized (errors) {
            assertTrue(errors.toString(), errors.isEmpty());
        }
    }

    static <T> T onEdt(final Callable<T> c) throws Exception {
        final AtomicReference<T> out = new AtomicReference<>();
        final AtomicReference<Exception> err = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                out.set(c.call());
            } catch (Exception e) {
                err.set(e);
            }
        });
        if (err.get() != null)
            throw err.get();
        return out.get();
    }

    static void waitFor(String what, Callable<Boolean> c) throws Exception {
        long end = System.currentTimeMillis() + WAIT_MS;
        while (System.currentTimeMillis() < end) {
            if (Boolean.TRUE.equals(onEdt(c)))
                return;
            Thread.sleep(100);
        }
        fail("waited " + WAIT_MS / 1000 + " s for " + what);
    }

    /** Every visible text in a component tree, one per line. */
    static String texts(Component c) {
        StringBuilder b = new StringBuilder();
        collect(c, b);
        return b.toString();
    }

    private static void collect(Component c, StringBuilder b) {
        if (!c.isVisible())
            return;
        if (c instanceof JLabel)
            b.append(((JLabel) c).getText()).append('\n');
        else if (c instanceof JTextComponent)
            b.append(((JTextComponent) c).getText()).append('\n');
        if (c instanceof Container)
            for (Component k : ((Container) c).getComponents())
                collect(k, b);
    }

    /** Settings kept in memory, so the test leaves the user's alone. */
    static final class MemSettings implements Settings {
        final Map<String, Object> values = new HashMap<>();

        @Override
        public synchronized String getString(String key, String def) {
            Object v = values.get(key);
            return v instanceof String ? (String) v : def;
        }

        @Override
        public synchronized void putString(String key, String value) {
            values.put(key, value);
        }

        @Override
        public synchronized boolean getBoolean(String key, boolean def) {
            Object v = values.get(key);
            return v instanceof Boolean ? (Boolean) v : def;
        }

        @Override
        public synchronized void putBoolean(String key, boolean value) {
            values.put(key, value);
        }

        @Override
        public synchronized int getInt(String key, int def) {
            Object v = values.get(key);
            return v instanceof Integer ? (Integer) v : def;
        }

        @Override
        public synchronized void putInt(String key, int value) {
            values.put(key, value);
        }
    }
}
