package com.atakmap.android.tfr.plugin.golden;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.TextView;

import com.atakmap.android.tfr.plugin.R;
import com.atakmap.android.tfr.plugin.atak.AtakLog;
import com.atakmap.android.tfr.plugin.atak.AtakSettings;
import com.atakmap.android.tfr.plugin.atak.MainThread;
import com.atakmap.android.tfr.plugin.core.Fixtures;
import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.airspace.AirLayer;
import com.atakmap.android.tfr.plugin.core.app.TfrApp;
import com.atakmap.android.tfr.plugin.core.app.TfrSession;
import com.atakmap.android.tfr.plugin.core.engine.AirspaceSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.AirspaceStore;
import com.atakmap.android.tfr.plugin.core.engine.GpsMonitor;
import com.atakmap.android.tfr.plugin.core.engine.GpsSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.NasMonitor;
import com.atakmap.android.tfr.plugin.core.engine.NasSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.NoticeSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.Snapshot;
import com.atakmap.android.tfr.plugin.core.engine.TfrEngine;
import com.atakmap.android.tfr.plugin.core.overlay.Overlays;
import com.atakmap.android.tfr.plugin.core.port.PaneHost;
import com.atakmap.android.tfr.plugin.core.screen.Pages;
import com.atakmap.android.tfr.plugin.ui.AtakPaneHost;
import com.atakmap.android.tfr.plugin.ui.TfrPane;
import com.atakmap.coremap.log.Log;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowLog;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Before a device check: the real pane, opened the way the plugin opens it,
 * on Robolectric's Android. TfrPlugin's wiring with everything that runs
 * without ATAK kept real: the core's session, the real TfrPane built on a
 * plugin context with the plugin's theme, Android's main thread
 * (atak/MainThread), saved switches in SharedPreferences (atak/AtakSettings)
 * and errors to ATAK's log (atak/AtakLog). Only the map, the position, the
 * notifications and the clock are fakes (SessionGoldenTest's host), and the
 * engines serve the golden fixtures in virtual time. ATAK's side pane is an
 * activity window here, so every step lays the pane out for real.
 * <p>
 * Opens the pane from the toolbar (before and after data arrives) and from
 * map taps, shows every page and detail page, taps every tappable view on
 * them through the real session, and restarts offline. After each step the
 * pane is laid out and drawn; the test fails on a display error shown in the
 * pane, an error logged, or a pane that is shown but not laid out.
 * Screenshots of what the window shows go to build/pane-start/ (not
 * compared). The goldens check what the pane says; this checks that the
 * Android side runs at all (an Anemos restore could not open its panel on a
 * device although every golden passed).
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34, qualifiers = "w400dp-h800dp-xhdpi")
public class PaneStartTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    static final long SEC = 1000L, MIN = 60 * SEC;
    /**
     * Tap at most this many views of one kind per page: every switch of the
     * map layers page, the first rows of a long list.
     */
    static final int TAPS_PER_KIND = 12;
    static final int MAX_DRAW_PX = 8000;
    static final int[] PAGES = { Pages.PAGE_HOME, Pages.PAGE_AIRSPACE, Pages.PAGE_TFRS,
            Pages.PAGE_GPS, Pages.PAGE_NOTAMS, Pages.PAGE_LAYERS, Pages.PAGE_NEAR,
            Pages.PAGE_ZONES };
    /** A view over the Baltic, where the Nov 12 GPS file has degraded squares. */
    static final double[] BALTIC = { 53.5, 18.0, 56.0, 23.0 };

    private Locale locale0;
    private Context pluginContext;
    private FrameLayout window;
    private SharedPreferences prefs;
    private File shots;
    private String test;
    private int steps, taps;

    // The world of one plugin run.
    private VirtualScheduler v;
    private SessionGoldenTest.Host h;
    private SessionGoldenTest.Sources src;
    private Panes panes;
    private MainThread main;

    @Before
    public void setUp() {
        locale0 = Locale.getDefault();
        Locale.setDefault(Locale.US);
        ShadowLog.clear();
        Log.LOGGED.clear();
        // TfrPlugin: the plugin's context, with the theme it sets.
        pluginContext = new ContextThemeWrapper(RuntimeEnvironment.getApplication(),
                R.style.ATAKPluginTheme);
        // ATAK's side pane: a window the pane's view goes into while shown.
        Activity a = Robolectric.buildActivity(Activity.class).setup().get();
        window = new FrameLayout(a);
        a.setContentView(window);
        prefs = RuntimeEnvironment.getApplication().getSharedPreferences("tfrtak",
                Context.MODE_PRIVATE);
        shots = new File("build/pane-start");
        shots.mkdirs();
    }

    @After
    public void tearDown() {
        if (main != null)
            main.cancelAll();
        Locale.setDefault(locale0);
    }

    // ------------------------------------------------------------- the runs

    @Test
    public void opensFromTheToolbarAndShowsEveryPage() throws Exception {
        name("toolbar");
        TfrSession s = start(Fixtures.utc("2026-11-02T12:30"), tmp.newFolder(), false);
        h.self = SessionGoldenTest.ON_6_4857;

        assertTrue(s.showPane());
        check("toolbar at once, before any data");
        assertTrue(panes.visible);
        pass(60 * SEC);
        check("the first data arrives with the pane open");

        for (int p : PAGES) {
            panes.pane.showPage(p);
            check(Pages.title(p));
            pass(MIN);
            check(Pages.title(p) + ", a minute later (kept current)");
        }

        String tfr = Overlays.tapOwner(h.lastTfrs.shapes.get(0).id);
        panes.pane.showDetail(tfr);
        check("TFR detail " + tfr);
        tap(back(), "back from the detail to the TFR list");
        assertEquals(Pages.PAGE_TFRS, panes.pane.page());
        tap(back(), "back to Home");
        assertEquals(Pages.PAGE_HOME, panes.pane.page());
        assertFalse(panes.pane.back());

        panes.userCloses();
        check("the user closes the pane");
        src.faa.set = GoldenSnapshotTest.SETS[1];
        pass(10 * MIN);
        check("Nov 3 list arrives with the pane closed");
        assertTrue(s.showPane());
        check("toolbar again: the same pane, fed the latest");
        assertEquals("built once", 1, panes.built);

        s.stop();
        check("stop closes the pane");
        assertFalse(panes.visible);
        assertFalse(panes.view.isAttachedToWindow());
        assertTrue("steps " + steps, steps >= 18);
    }

    @Test
    public void everyTapOnEveryPage() throws Exception {
        name("taps");
        final TfrSession s = start(Fixtures.utc("2026-11-02T12:30"), tmp.newFolder(), false);
        h.self = SessionGoldenTest.ON_6_4857;
        pass(60 * SEC);
        assertTrue(s.showPane());
        check("open");
        // Before the taps: one of them takes the TFRs off the map.
        final String tfr = Overlays.tapOwner(h.lastTfrs.shapes.get(0).id);

        for (final int p : PAGES)
            tapAll(Pages.title(p), new Runnable() {
                @Override
                public void run() {
                    panes.pane.showPage(p);
                }
            });

        tapAll("TFR detail", new Runnable() {
            @Override
            public void run() {
                panes.pane.showDetail(tfr);
            }
        });

        s.setAirLayer(AirLayer.RESTRICTED, true);
        pass(10 * SEC);
        assertNotNull("restricted areas drawn", h.lastAir);
        final String air = Overlays.tapOwner(h.lastAir.get(0).id);
        tapAll("airspace detail", new Runnable() {
            @Override
            public void run() {
                panes.pane.showAirDetail(air);
            }
        });
        assertTrue("taps " + taps, taps >= 60);
    }

    @Test
    public void mapTapsOpenThePane() throws Exception {
        name("map");
        TfrSession s = start(Fixtures.utc("2026-11-02T12:30"), tmp.newFolder(), false);
        pass(60 * SEC);
        s.setGpsLayer(true);
        s.setAirLayer(AirLayer.RESTRICTED, true);
        pass(10 * SEC);
        String air = h.lastAir.get(0).id;
        h.view = BALTIC.clone();
        s.mapMoved();
        pass(10 * SEC);
        String tfr = h.lastTfrs.shapes.get(0).id;
        String gps = h.lastGps.get(0).id;
        assertEquals("no pane before a tap", 0, panes.built);

        s.mapTapped(tfr);
        check("map tap on a TFR (pane never opened)");
        assertTrue(panes.visible);
        tap(back(), "back");
        s.mapTapped(air);
        check("map tap on an airspace area");
        s.mapTapped(gps);
        check("map tap on a GPS square");
        assertEquals(Pages.PAGE_GPS, panes.pane.page());
        s.mapTapped("some-other-item");
        check("map tap on something else");

        panes.userCloses();
        check("closed");
        s.mapTapped(tfr);
        check("map tap reopens the pane");
        assertTrue(panes.visible);
        assertEquals(1, panes.built);
    }

    /**
     * Nov 13 evening: a nationwide ground stop and airport closures on the
     * pane, then a restart offline with the saved copies and switches.
     */
    @Test
    public void nationalAlertsThenOfflineRestart() throws Exception {
        name("nas");
        File dir = tmp.newFolder();
        TfrSession s = start(Fixtures.utc("2026-11-13T22:50"), dir, false);
        h.self = SessionGoldenTest.NEAR_YUL;
        pass(60 * SEC);
        assertTrue(s.showPane());
        check("open, 18 NM from YUL");

        src.nas.list = "adv_list_2300Z.html";
        src.nas.airports = "airport-events_2249Z.json";
        pass(Fixtures.utc("2026-11-13T23:00") - v.now + NasMonitor.POLL_MS);
        check("nationwide ground stop, YUL ground stop");
        tapAll(Pages.title(Pages.PAGE_NOTAMS), new Runnable() {
            @Override
            public void run() {
                panes.pane.showPage(Pages.PAGE_NOTAMS);
            }
        });
        tapAll(Pages.title(Pages.PAGE_HOME), new Runnable() {
            @Override
            public void run() {
                panes.pane.showPage(Pages.PAGE_HOME);
            }
        });
        s.setSecurityOnly(true);
        s.setLabelsVisible(false);
        s.stop();
        check("stop");
        main.cancelAll();

        long t = v.now + 10 * MIN;
        TfrSession s2 = start(t, dir, true);
        h.self = SessionGoldenTest.NEAR_YUL;
        pass(60 * SEC);
        assertTrue(s2.showPane());
        check("restart offline: the saved copies");
        assertTrue("saved switch reached the pane",
                prefs.getAll().containsValue(Boolean.TRUE));
        for (int p : PAGES) {
            panes.pane.showPage(p);
            check("offline " + Pages.title(p));
        }
        s2.stop();
    }

    /** An alert zone with the real dialog: called off, OK, and renamed from the keyboard. */
    @Test
    public void anAlertZoneIsNamedInADialog() throws Exception {
        name("zone");
        TfrSession s = start(Fixtures.utc("2026-11-02T12:30"), tmp.newFolder(), false);
        pass(60 * SEC);
        assertTrue(s.showPane());
        panes.pane.showPage(Pages.PAGE_ZONES);
        check("no zones yet");

        tap(titled("+  Add a zone at the map's center"), "add a zone");
        AlertDialog d = ShadowAlertDialog.getLatestAlertDialog();
        assertEquals("Zone 1", nameField(d).getText().toString());
        d.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();
        check("called off");
        assertTrue(s.zones().isEmpty());

        tap(titled("+  Add a zone at the map's center"), "add a zone again");
        d = ShadowAlertDialog.getLatestAlertDialog();
        d.cancel(); // the back key, or a tap beside it
        check("called off with the back key");
        assertTrue(s.zones().isEmpty());

        tap(titled("+  Add a zone at the map's center"), "add a zone once more");
        d = ShadowAlertDialog.getLatestAlertDialog();
        nameField(d).setText("Flood \u2013 Asheville");
        d.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        check("its page");
        assertEquals(1, s.zones().size());
        assertEquals("Flood \u2013 Asheville", s.zones().get(0).name);
        assertNotNull(titled("Move to map center"));

        tap(titled("Rename"), "rename");
        d = ShadowAlertDialog.getLatestAlertDialog();
        nameField(d).setText("Helene");
        nameField(d).onEditorAction(EditorInfo.IME_ACTION_DONE);
        check("renamed");
        assertFalse(d.isShowing());
        assertEquals("Helene", s.zones().get(0).name);
        tap(titled("200 NM"), "larger");
        assertEquals(200, s.zones().get(0).nm);

        // kept on the device
        s.stop();
        main.cancelAll();
        TfrSession s2 = start(v.now + MIN, tmp.newFolder(), false);
        assertEquals(s.zones().toString(), s2.zones().toString());
        pass(60 * SEC);
        assertTrue(s2.showPane());
        panes.pane.showZone(s2.zones().get(0).id);
        check("after a restart");
        tap(titled("Delete"), "delete?");
        assertEquals(1, s2.zones().size());
        tap(titled("Keep it"), "keep it");
        tap(titled("Delete"), "delete again");
        tap(titled("Delete this zone"), "deleted");
        assertTrue(s2.zones().isEmpty());
        s2.stop();
    }

    private static EditText nameField(View in) {
        if (in instanceof EditText)
            return (EditText) in;
        if (in instanceof ViewGroup)
            for (int i = 0; i < ((ViewGroup) in).getChildCount(); i++) {
                EditText e = nameField(((ViewGroup) in).getChildAt(i));
                if (e != null)
                    return e;
            }
        return null;
    }

    private static EditText nameField(AlertDialog d) {
        assertTrue(d != null && d.isShowing());
        return nameField(d.getWindow().getDecorView());
    }

    /** The button that says this. */
    private View titled(String text) {
        for (View view : clickables())
            if (view instanceof TextView && text.contentEquals(((TextView) view).getText()))
                return view;
        throw new AssertionError("no button " + text);
    }

    /** A phone held upright: the narrowest pane the plugin is likely to get. */
    @Test
    @Config(qualifiers = "w320dp-h640dp-mdpi")
    public void smallPhone() throws Exception {
        name("phone");
        TfrSession s = start(Fixtures.utc("2026-11-02T12:30"), tmp.newFolder(), false);
        h.self = SessionGoldenTest.ON_6_4857;
        pass(60 * SEC);
        assertTrue(s.showPane());
        for (int p : PAGES) {
            panes.pane.showPage(p);
            check("phone " + Pages.title(p));
        }
        panes.pane.showDetail(Overlays.tapOwner(h.lastTfrs.shapes.get(0).id));
        check("phone TFR detail");
        s.stop();
    }

    /** Names the run's screenshots, dropping those of an earlier run. */
    private void name(String t) {
        test = t;
        File[] old = shots.listFiles();
        if (old != null)
            for (File f : old)
                if (f.getName().startsWith(t + "-"))
                    f.delete();
    }

    // ------------------------------------------------------------- the plugin

    /**
     * TfrPlugin.onStart's wiring: the engines on the fixtures (offline: every
     * source down) in one shared virtual time, the session with the real
     * Android-side ports where they run without ATAK.
     */
    private TfrSession start(long t0, File dir, boolean offline) {
        v = new VirtualScheduler(t0);
        src = new SessionGoldenTest.Sources(v);
        if (offline) {
            src.faa.down = true;
            src.nas.down = true;
            src.air.down = true;
            src.gps.down = true;
        }
        h = new SessionGoldenTest.Host(v);
        panes = new Panes();
        main = new MainThread();
        for (String d : new String[] { "tfr", "nas", "airspace", "gps" })
            new File(dir, d).mkdirs();
        TfrSession s = new TfrSession(new TfrSession.Engines(
                new TfrEngine(SessionGoldenTest.own(v), src.faa, new File(dir, "tfr")),
                new NasMonitor(SessionGoldenTest.own(v), src.nas, new File(dir, "nas")),
                new AirspaceStore(SessionGoldenTest.own(v), src.air, new File(dir, "airspace")),
                new GpsMonitor(SessionGoldenTest.own(v), src.gps, new File(dir, "gps"))),
                new TfrSession.Ports(new AtakSettings(prefs), h, h, h, main, h, h, panes,
                        new AtakLog("TfrPlugin")));
        s.start();
        return s;
    }

    /**
     * AtakPaneHost without ATAK's pane service (PaneBuilder needs ATAK's
     * fragments): the same TfrPane, shown in the activity's window.
     */
    final class Panes implements PaneHost {
        TfrPane pane;
        View view;
        boolean visible;
        int built;
        PaneHost.Visibility listener;

        @Override
        public boolean canShow() {
            return true;
        }

        @Override
        public PaneHost.Pane create(TfrApp.Host host, boolean onMap, boolean labels,
                boolean securityOnly, boolean showEnded, boolean gpsLayer) {
            built++;
            final TfrPane c = new TfrPane(pluginContext, host, h, onMap, labels, securityOnly,
                    showEnded, gpsLayer);
            pane = c;
            view = c.getView();
            return new PaneHost.Pane() {
                @Override
                public void update(Snapshot s) {
                    c.update(s);
                }

                @Override
                public void updateNas(NasSnapshot s) {
                    c.updateNas(s);
                }

                @Override
                public void updateGps(GpsSnapshot s) {
                    c.updateGps(s);
                }

                @Override
                public void updateAirspace(AirspaceSnapshot s) {
                    c.updateAirspace(s);
                }

                @Override
                public void updateNotices(NoticeSnapshot s) {
                    c.updateNotices(s);
                }

                @Override
                public void showPage(int page) {
                    c.showPage(page);
                }

                @Override
                public void showDetail(String tfrId) {
                    c.showDetail(tfrId);
                }

                @Override
                public void showAirDetail(String featureUid) {
                    c.showAirDetail(featureUid);
                }

                @Override
                public void showNotice(String id) {
                    c.showNotice(id);
                }

                @Override
                public void showZone(String id) {
                    c.showZone(id);
                }

                @Override
                public boolean isVisible() {
                    return visible;
                }

                @Override
                public void show(PaneHost.Visibility v) {
                    listener = v;
                    if (c.getView().getParent() == null)
                        window.addView(c.getView(), new FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT));
                    visible = true;
                }

                @Override
                public void close() {
                    window.removeView(c.getView());
                    visible = false;
                }
            };
        }

        /** The real one: a dialog in ATAK's activity. */
        @Override
        public void ask(String question, String text, Answer a) {
            new AtakPaneHost(pluginContext, window.getContext(), null, h).ask(question, text, a);
        }

        /** The user closes the side pane (ATAK reports it on the main thread). */
        void userCloses() {
            window.removeView(view);
            visible = false;
            listener.changed(false);
        }
    }

    // ------------------------------------------------------------- driving

    /**
     * Lets ms of virtual time pass: the engines' work, then what they posted
     * to the main thread, a second (or five) at a time.
     */
    private void pass(long ms) {
        long step = ms > 2 * MIN ? 5 * SEC : SEC;
        for (long t = 0; t < ms; t += step) {
            v.advance(Math.min(step, ms - t));
            idle();
        }
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));
    }

    private void tap(View view, String what) {
        assertTrue(what + ": tappable", view.hasOnClickListeners());
        view.performClick();
        pass(10 * SEC);
        check(what);
    }

    /**
     * Taps every tappable view of a page (at most {@link #TAPS_PER_KIND} of
     * one kind), going back to the page before each tap. The taps act on
     * the real session, so switches stay as tapped.
     */
    private void tapAll(String page, Runnable open) {
        open.run();
        check(page);
        int n = clickables().size();
        for (int i = 0; i < n; i++) {
            open.run();
            idle();
            List<View> now = clickables();
            if (i >= now.size())
                break;
            View t = now.get(i);
            if (!t.isEnabled() || sameKindBefore(now, i) >= TAPS_PER_KIND)
                continue;
            String what = page + ": tap " + ViewDump.name(t);
            t.performClick();
            taps++;
            pass(10 * SEC);
            check(what);
        }
    }

    private List<View> clickables() {
        List<View> out = new ArrayList<>();
        collect(panes.view, out);
        return out;
    }

    private static void collect(View view, List<View> out) {
        if (view.getVisibility() != View.VISIBLE)
            return;
        if (view.hasOnClickListeners())
            out.add(view);
        if (view instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) view;
            for (int i = 0; i < g.getChildCount(); i++)
                collect(g.getChildAt(i), out);
        }
    }

    private static int sameKindBefore(List<View> views, int i) {
        String k = PaneSnapshotTest.kind(views.get(i));
        int n = 0;
        for (int j = 0; j < i; j++)
            if (PaneSnapshotTest.kind(views.get(j)).equals(k))
                n++;
        return n;
    }

    private View back() {
        for (View view : clickables())
            if ("Back".contentEquals(String.valueOf(view.getContentDescription())))
                return view;
        throw new AssertionError("no back button");
    }

    // ------------------------------------------------------------- checking

    /**
     * Runs what is posted, then: a shown pane must be in the window and laid
     * out, and draws (what the window shows and every row); no display error
     * in the pane and nothing logged as an error.
     */
    private void check(String what) {
        idle();
        steps++;
        List<String> bad = new ArrayList<>();
        if (panes.view != null && panes.visible) {
            View view = panes.view;
            if (!view.isAttachedToWindow())
                bad.add("the pane is shown but not in the window");
            else if (view.getWidth() <= 0 || view.getHeight() <= 0)
                bad.add("the pane is not laid out: " + view.getWidth() + "x"
                        + view.getHeight());
            else
                draw(view, what);
        }
        if (panes.view != null)
            errorsShown(panes.view, bad);
        for (String l : Log.LOGGED)
            if (l.startsWith("E "))
                bad.add(l);
        for (ShadowLog.LogItem l : ShadowLog.getLogs())
            if (l.type >= android.util.Log.ERROR)
                bad.add(l.tag + ": " + l.msg + (l.throwable == null ? ""
                        : " " + android.util.Log.getStackTraceString(l.throwable)));
        h.lines.clear();
        if (!bad.isEmpty())
            fail(what + ":\n" + String.join("\n", bad));
    }

    /** Draws what the window shows (saved) and the pane's whole height. */
    private void draw(View view, String what) {
        Bitmap screen = Bitmap.createBitmap(view.getWidth(), view.getHeight(),
                Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(screen));
        View all = ((ViewGroup) view).getChildAt(0);
        int height = Math.min(all.getHeight(), MAX_DRAW_PX);
        if (all.getWidth() > 0 && height > 0)
            all.draw(new Canvas(Bitmap.createBitmap(all.getWidth(), height,
                    Bitmap.Config.ARGB_8888)));
        File f = new File(shots, String.format(Locale.US, "%s-%03d-%s.png", test, steps,
                what.replaceAll("[^A-Za-z0-9]+", "-").replaceAll("^-|-$", "")));
        try (FileOutputStream o = new FileOutputStream(f)) {
            screen.compress(Bitmap.CompressFormat.PNG, 100, o);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void errorsShown(View view, List<String> out) {
        if (view.getVisibility() != View.VISIBLE)
            return;
        if (view instanceof TextView) {
            String t = String.valueOf(((TextView) view).getText());
            if (t.startsWith("Display error"))
                out.add(t);
        }
        if (view instanceof ViewGroup)
            for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++)
                errorsShown(((ViewGroup) view).getChildAt(i), out);
    }
}
