package com.s2underground.tfrtak.takx;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.app.Prefs;
import com.atakmap.android.tfr.plugin.core.overlay.OverlayLabel;
import com.atakmap.android.tfr.plugin.core.overlay.Overlays;
import com.atakmap.android.tfr.plugin.core.notice.Feed;
import com.atakmap.android.tfr.plugin.core.port.Log;
import com.atakmap.android.tfr.plugin.core.port.Settings;
import com.atakmap.android.tfr.plugin.core.screen.Pages;
import com.atakmap.android.tfr.plugin.host.DemoSources;
import com.atakmap.android.tfr.plugin.host.DemoTime;
import com.atakmap.android.tfr.plugin.host.EngineSet;
import com.atakmap.android.tfr.plugin.host.FixedPosition;
import com.s2underground.tfrtak.takx.Fakes.Fake;

import gov.nasa.worldwind.event.SelectEvent;
import gov.nasa.worldwind.geom.Sector;
import gov.nasa.worldwind.render.Renderable;
import gov.nasa.worldwind.render.SurfacePolygon;
import gov.takx.api.notification.INotificationService;
import gov.takx.api.notification.Notification;
import gov.takx.api.ui.IUISpaceManager;

import java.awt.Component;
import java.awt.Container;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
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
 * TFR-TAK on TAK-X end to end on the recorded test data: the real engines
 * on background threads, the core's session on the event dispatch thread,
 * TAK-X's globe, UI space and notifications as stand-ins (TAK-X's own
 * interfaces), the view checked by the plugin's timer.
 */
public class TakxWorkflowTest {

    private static final long WAIT_MS = 30_000;
    /** Washington National, inside the DC rings (the desktop demo's spot). */
    private static final LatLon DCA = new LatLon(38.8512, -77.0402);

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private final FakeGlobe g = new FakeGlobe();
    private final Fake space = new Fake();
    private final Fake notifications = new Fake();
    private final MemSettings settings = new MemSettings();
    private final List<String> errors = new ArrayList<>();
    private DemoTime time;
    private TakxHost host;

    @Before
    public void start() throws Exception {
        File fixtures = new File(TakxWorkflowTest.class
                .getResource("/fixtures/" + DemoSources.TFR_SET + "/list.json").toURI())
                .getParentFile().getParentFile().getParentFile();
        time = new DemoTime(DemoSources.START_MS, TimeZone.getTimeZone("UTC"));
        final EngineSet engines = EngineSet.demo(tmp.newFolder("cache"),
                new DemoSources(fixtures), time);
        final Log log = (message, t) -> {
            synchronized (errors) {
                errors.add(message + ": " + t);
            }
        };
        host = onEdt(() -> {
            TakxHost h = new TakxHost(engines, settings, new FixedPosition(DCA), time.clock(),
                    log, () -> g.delegate, Fakes.of(IUISpaceManager.class, space),
                    Fakes.of(INotificationService.class, notifications),
                    TakxWorkflowTest.class.getResource("/tfrtak.png"));
            h.start();
            return h;
        });
    }

    @After
    public void stop() throws Exception {
        if (host != null)
            onEdt(() -> {
                host.stop();
                return null;
            });
    }

    @Test
    public void tfrsReachTheGlobeAndThePaneOpens() throws Exception {
        // the layers go on the globe at start, out of TAK-X's layer list
        assertEquals(Arrays.asList(Overlays.GROUP_GPS, Overlays.GROUP_AIRSPACE,
                Overlays.GROUP_NOTICES, Overlays.GROUP_TFR, Overlays.GROUP_ZONES,
                "TFR labels (TFR-TAK)"), onEdt(() -> g.layerNames()));
        // the pane is docked once and opened, like TAK-X's own panels
        assertEquals(1, (int) onEdt(() -> space.calls("addComponent").size()));
        assertSame(host.panes.panel, onEdt(() -> space.calls("showComponent").get(0).args[0]));
        assertTrue(onEdt(() -> host.panes.showing()));

        waitForAllTfrs();
        int[] counts = onEdt(() -> new int[] { host.map.tfr.size(),
                host.map.tfrLabels().size(), host.map.gps.size() });
        // the plugin's session golden draws 31 shapes and 25 labels for this list
        assertEquals(31, counts[0]);
        assertEquals(25, counts[1]);
        assertEquals("GPS squares are off until switched on", 0, counts[2]);

        waitFor("the national ground stop in the pane",
                () -> texts(host.panes.pane().component()).contains("NATIONAL GROUND STOP"));
        assertEquals(Pages.PAGE_HOME, (int) onEdt(() -> host.panes.pane().page()));
        assertTrue("TAK-X said nothing yet", notifications.calls("show").isEmpty());
        assertNoErrors();
    }

    @Test
    public void clickingATfrOnTheGlobeOpensItsDetails() throws Exception {
        waitForAllTfrs();
        // TAK-X's close button on the panel
        onEdt(() -> {
            host.panes.shownChanged(false);
            return null;
        });
        assertFalse(onEdt(() -> host.panes.showing()));

        // the shape drawn on top at Washington National, as WorldWind picks it
        Renderable top = onEdt(() -> {
            Renderable hit = null;
            for (Renderable r : host.map.tfr.layer.getRenderables())
                if (r instanceof SurfacePolygon && inside((SurfacePolygon) r, DCA))
                    hit = r; // later ones are drawn over earlier ones
            return hit;
        });
        assertNotNull("a TFR over Washington National", top);
        String id = TakxMap.idOf(top);
        assertEquals(Overlays.Tap.TFR, Overlays.tapKind(id));
        assertEquals("the inner DC ring, as on the desktop map", "4/9383",
                Overlays.tapOwner(id));
        int shows = onEdt(() -> space.calls("showComponent").size());

        SelectEvent click = onEdt(() -> g.fire(SelectEvent.LEFT_CLICK, top));
        assertTrue(click.isConsumed());
        assertTrue(onEdt(() -> host.panes.showing()));
        assertEquals(shows + 1, (int) onEdt(() -> space.calls("showComponent").size()));
        assertEquals(Pages.PAGE_TFRS, (int) onEdt(() -> host.panes.pane().page()));
        String detail = onEdt(() -> texts(host.panes.pane().component()));
        assertTrue(detail, detail.contains("FDC " + Overlays.tapOwner(id)));
        assertNoErrors();
    }

    /** Notices reach the globe, a click opens one, and its source's switch takes it off. */
    @Test
    public void clickingANoticeOnTheGlobeOpensItsText() throws Exception {
        g.visible = Sector.fromDegrees(17.0, 23.0, -80.0, -70.0);
        g.eyeLat = 20;
        g.eyeLon = -75;
        g.eyeAlt = 1_500_000;
        waitFor("the Cuba closure on the globe", () -> notice("OVERSEAS:A0062/26") != null);
        Renderable r = onEdt(() -> notice("OVERSEAS:A0062/26"));
        assertTrue(inside((SurfacePolygon) r, new LatLon(19.906, -75.207)));
        onEdt(() -> g.fire(SelectEvent.LEFT_CLICK, r));
        assertEquals(Pages.PAGE_NOTAMS, (int) onEdt(() -> host.panes.pane().page()));
        String detail = onEdt(() -> texts(host.panes.pane().component()));
        assertTrue(detail, detail.contains("KICZ A0062/26"));
        onEdt(() -> {
            host.session.setFeedOn(Feed.OVERSEAS, false);
            return null;
        });
        assertNull(onEdt(() -> notice("OVERSEAS:A0062/26")));
        assertNoErrors();
    }

    /** An alert zone: named in the dialog, a line on the globe, clicked, and deleted. */
    @Test
    public void anAlertZoneIsMadeOnTheGlobe() throws Exception {
        waitForAllTfrs();
        g.visible = Sector.fromDegrees(17.0, 23.0, -80.0, -70.0);
        g.eyeLat = 19.9065;
        g.eyeLon = -75.2071;
        g.eyeAlt = 1_500_000;
        int labels = onEdt(() -> {
            host.panes.prompt = (over, question, text) -> null; // called off
            host.session.newZone();
            return host.map.labelsShown();
        });
        assertEquals(0, (int) onEdt(() -> host.map.zones.size()));
        onEdt(() -> {
            host.panes.prompt = (over, question, text) -> "Guantanamo";
            host.session.newZone();
            return null;
        });
        assertEquals(1, (int) onEdt(() -> host.map.zones.size()));
        assertEquals(labels + 1, (int) onEdt(() -> host.map.labelsShown()));
        assertEquals(Pages.PAGE_ZONES, (int) onEdt(() -> host.panes.pane().page()));
        waitFor("the Cuba closure on the zone's page",
                () -> texts(host.panes.pane().component()).contains("KICZ A0062/26"));

        Renderable r = onEdt(() -> host.map.zones.layer.getRenderables().iterator().next());
        assertEquals(Overlays.Tap.ZONE, Overlays.tapKind(TakxMap.idOf(r)));
        onEdt(() -> {
            host.panes.pane().showPage(Pages.PAGE_HOME);
            g.fire(SelectEvent.LEFT_CLICK, r);
            return null;
        });
        assertEquals(Pages.PAGE_ZONES, (int) onEdt(() -> host.panes.pane().page()));
        onEdt(() -> {
            host.session.deleteZone(Overlays.tapOwner(TakxMap.idOf(r)));
            return null;
        });
        assertEquals(0, (int) onEdt(() -> host.map.zones.size()));
        assertEquals(labels, (int) onEdt(() -> host.map.labelsShown()));
        assertNoErrors();
    }

    private Renderable notice(String key) {
        for (Renderable r : host.map.notices.layer.getRenderables())
            if (r instanceof SurfacePolygon && String.valueOf(TakxMap.idOf(r)).contains(key))
                return r;
        return null;
    }

    @Test
    public void theNationwideGroundStopIsATakxNotification() throws Exception {
        waitFor("the national ground stop in the pane",
                () -> texts(host.panes.pane().component()).contains("NATIONAL GROUND STOP"));
        // nothing at start: the first look only sets what is already known
        assertTrue(onEdt(() -> notifications.calls("show").isEmpty()));
        // ten minutes on, Refresh: the 23:00Z list brings the nationwide ground stop
        onEdt(() -> {
            time.skip(10 * 60_000L);
            host.session.refresh();
            return null;
        });
        waitFor("the notification", () -> !notifications.calls("show").isEmpty());
        List<Fakes.Call> shown = onEdt(() -> new ArrayList<>(notifications.calls("show")));
        assertEquals(shown.toString(), 1, shown.size());
        Notification n = (Notification) shown.get(0).args[0];
        assertEquals(Notification.Type.Error, n.type());
        assertEquals("NATIONAL: NATIONWIDE GROUND STOP - FAA Command Center advisory 120"
                + " · planned to 0400Z", n.message());
        assertTrue(n.logged());
        assertFalse("not under the pane", onEdt(() -> host.panes.status.isVisible()));
        assertNoErrors();
    }

    @Test
    public void theViewReachesTheCore() throws Exception {
        waitForAllTfrs();
        // a TFR's zoom-to from the pane fits it on the globe
        OverlayLabel far = onEdt(() -> {
            for (OverlayLabel l : host.map.tfrLabels())
                if (l.lat < 35)
                    return l;
            return null;
        });
        assertNotNull(far);
        onEdt(() -> {
            host.session.zoomTo(far.south, far.west, far.north, far.east);
            return null;
        });
        List<Fakes.Call> goTo = onEdt(() -> g.globe.calls("goTo"));
        assertEquals(Sector.fromDegrees(far.south, far.north, far.west, far.east),
                goTo.get(goTo.size() - 1).args[0]);

        // GPS squares on: the Nov 12 file flags nothing around DC, so look at
        // the Baltic; the plugin's timer sees the view move and the core redraws
        onEdt(() -> {
            host.session.setGpsLayer(true);
            return null;
        });
        assertEquals(Boolean.TRUE, settings.values.get(Prefs.GPS_LAYER));
        assertEquals(0, (int) onEdt(() -> host.map.gps.size()));
        g.visible = Sector.fromDegrees(53.0, 57.0, 17.0, 24.0);
        g.eyeLat = 55.0;
        g.eyeLon = 20.5;
        g.eyeAlt = 1_500_000;
        waitFor("GPS squares over the Baltic", () -> host.map.gps.size() > 0);

        onEdt(() -> {
            host.session.setLabelsVisible(false);
            return null;
        });
        assertEquals(0, (int) onEdt(() -> host.map.labelsShown()));
        assertEquals(Boolean.FALSE, settings.values.get(Prefs.LABELS_VISIBLE));
        assertNoErrors();
    }

    @Test
    public void stoppingTakesEverythingOffTakx() throws Exception {
        waitForAllTfrs();
        onEdt(() -> {
            host.stop();
            return null;
        });
        TakxHost stopped = host;
        host = null;
        assertTrue(onEdt(() -> g.layers.isEmpty()));
        assertTrue(onEdt(() -> g.listeners.isEmpty()));
        assertSame(stopped.panes.panel, onEdt(() -> space.calls("removeComponent").get(0)
                .args[0]));
        assertNoErrors();
    }

    // ---- helpers --------------------------------------------------------

    /** Ray casting over the polygon's corners. */
    private static boolean inside(SurfacePolygon p, LatLon at) {
        List<double[]> pts = new ArrayList<>();
        for (gov.nasa.worldwind.geom.LatLon ll : p.getLocations())
            pts.add(new double[] { ll.getLatitude().degrees, ll.getLongitude().degrees });
        boolean in = false;
        for (int i = 0, j = pts.size() - 1; i < pts.size(); j = i++) {
            double[] a = pts.get(i), b = pts.get(j);
            if ((a[0] > at.lat) != (b[0] > at.lat)
                    && at.lon < (b[1] - a[1]) * (at.lat - a[0]) / (b[0] - a[0]) + a[1])
                in = !in;
        }
        return in;
    }

    /** The list comes in parts as details arrive: wait for the whole of it. */
    private void waitForAllTfrs() throws Exception {
        waitFor("all 31 TFR shapes on the globe", () -> host.map.tfr.size() >= 31);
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
