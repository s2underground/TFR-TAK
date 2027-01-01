package com.atakmap.android.tfr.plugin.golden;

import com.atakmap.android.tfr.plugin.core.engine.NoticeSnapshot;
import com.atakmap.android.tfr.plugin.core.notice.Feed;
import static org.junit.Assert.assertEquals;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.atakmap.android.tfr.plugin.core.present.Rows;
import com.atakmap.android.tfr.plugin.golden.PaneStates.State;
import com.atakmap.android.tfr.plugin.jvm.SystemClock;
import com.atakmap.android.tfr.plugin.ui.TfrPane;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * Refactor step 4: golden of the pane itself. Builds the real pane with
 * Android's own views on the JVM (Robolectric) in about thirty states (every
 * page, the detail pages, empty, failing and stale data, filters, a
 * collapsed section, switches off, another time zone, a display error) and
 * records:
 * <ul>
 * <li>pane.txt: every view with every property the pane sets
 * ({@link ViewDump}), and for each tappable view what tapping it does: the
 * calls the pane makes to the plugin, the page it shows next and a
 * fingerprint of every view after the tap;</li>
 * <li>build/pane-shots/: a screenshot of each state (not compared: fonts
 * can differ between machines).</li>
 * </ul>
 * Taken from 1.2's own pane before the screen model, so the model and its
 * Android renderer can prove they build the same views and taps.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34, qualifiers = "w400dp-h800dp-xhdpi")
public class PaneSnapshotTest {

    static final int WIDTH_PX = 800, MAX_SHOT_PX = 8000;
    /** Tap at most this many views of one kind (rows of a list) per state. */
    static final int TAPS_PER_KIND = 4;

    private TimeZone zone0;
    private Locale locale0;

    @Before
    public void setUp() {
        zone0 = TimeZone.getDefault();
        locale0 = Locale.getDefault();
        Locale.setDefault(Locale.US);
    }

    @After
    public void tearDown() {
        TimeZone.setDefault(zone0);
        Locale.setDefault(locale0);
    }

    // ------------------------------------------------------------- building

    /** Builds the pane the way TfrPlugin does, then navigates. */
    static TfrPane build(State s, PaneStates.Rec r) {
        TimeZone.setDefault(TimeZone.getTimeZone(s.zone));
        r.take(s);
        TfrPane p = new TfrPane(RuntimeEnvironment.getApplication(), r, new SystemClock(),
                s.onMap, s.labels, s.secOnly, s.ended, s.gpsLayer);
        if (s.tfr != null)
            p.update(s.tfr);
        if (s.nas != null)
            p.updateNas(s.nas);
        if (s.gps != null)
            p.updateGps(s.gps);
        if (s.air != null)
            p.updateAirspace(s.air);
        for (NoticeSnapshot n : s.notices)
            p.updateNotices(n);
        p.showPage(TfrPane.PAGE_HOME);
        r.failSelf = s.failSelf;
        if (s.nav != null)
            s.nav.go(driver(p));
        r.log.clear();
        return p;
    }

    static PaneStates.Driver driver(final TfrPane p) {
        return new PaneStates.Driver() {
            @Override
            public void showPage(int page) {
                p.showPage(page);
            }

            @Override
            public void showDetail(String id) {
                p.showDetail(id);
            }

            @Override
            public void showAirDetail(String uid) {
                p.showAirDetail(uid);
            }

            @Override
            public void showNotice(String id) {
                p.showNotice(id);
            }

            @Override
            public void showZone(String id) {
                p.showZone(id);
            }

            @Override
            public void back() {
                p.back();
            }

            @Override
            public void tapFeed(Feed f) {
                clickRow(p, f.ordinal()); // the sources come first on the page
            }

            @Override
            public void tapAirport(int i) {
                clickRow(p, i);
            }
        };
    }

    /** Taps the i-th row of the content (an airport row). */
    static void clickRow(TfrPane p, int i) {
        ViewGroup content = content(p);
        int seen = 0;
        for (int k = 0; k < content.getChildCount(); k++) {
            View v = content.getChildAt(k);
            if (v instanceof ViewGroup && v.hasOnClickListeners()) {
                if (seen++ == i) {
                    v.performClick();
                    return;
                }
            }
        }
        throw new AssertionError("no row " + i);
    }

    static ViewGroup root(TfrPane p) {
        return (ViewGroup) ((ViewGroup) p.getView()).getChildAt(0);
    }

    static ViewGroup content(TfrPane p) {
        return (ViewGroup) root(p).getChildAt(2);
    }

    // ------------------------------------------------------------- the golden

    @Test
    public void pane() throws Exception {
        PaneStates.Inputs in = PaneStates.inputs(Files.createTempDirectory("pane").toFile());
        List<State> states = PaneStates.states(in);
        StringBuilder b = new StringBuilder();
        b.append("# TFR-TAK 1.2 golden: the pane's views and taps (Robolectric, ")
                .append("400 dp wide at 2 px per dp; sizes in px)\n");
        b.append("# TFRs: Nov 3 list at 14:01Z; NAS: Nov 13 at 21:30Z; GPS: Nov 12 file;")
                .append(" airspace: SYNTHETIC pages\n");
        File shots = new File("build/pane-shots");
        shots.mkdirs();
        int n = 0;
        for (State s : states) {
            n++;
            b.append("\n##### ").append(n).append(". ").append(s.name).append('\n');
            PaneStates.Rec r = new PaneStates.Rec();
            TfrPane p = build(s, r);
            String dump = ViewDump.of(p.getView());
            if (s.tfr == null && s.nas == null)
                dump = maskClock(dump);
            b.append(dump);
            shot(p.getView(), new File(shots, String.format(Locale.US, "%02d-%s.png", n,
                    s.name.replaceAll("[^A-Za-z0-9]+", "-").replaceAll("-$", ""))));
            taps(b, s);
        }
        Golden.check("pane.txt", b.toString());
    }

    /** The same views in another default locale (the pane must not depend on it). */
    @Test
    public void sameUnderGermanLocale() throws Exception {
        PaneStates.Inputs in = PaneStates.inputs(Files.createTempDirectory("pane").toFile());
        for (State s : PaneStates.states(in)) {
            Locale.setDefault(Locale.US);
            String us = ViewDump.of(build(s, new PaneStates.Rec()).getView());
            Locale.setDefault(Locale.GERMANY);
            String de = ViewDump.of(build(s, new PaneStates.Rec()).getView());
            if (s.tfr == null && s.nas == null) {
                us = maskClock(us);
                de = maskClock(de);
            }
            assertEquals(s.name, us, de);
        }
    }

    /** With no TFR or NAS data the header shows the device clock. */
    static String maskClock(String dump) {
        return dump.replaceFirst("T \"\\d{4}Z\"", "T \"<clock>\"");
    }

    /**
     * Taps every tappable view (at most {@link #TAPS_PER_KIND} of one kind),
     * each on a freshly built pane: what the pane asked the plugin to do and
     * where it went.
     */
    static void taps(StringBuilder b, State s) {
        PaneStates.Rec r0 = new PaneStates.Rec();
        List<View> clickables = new ArrayList<>();
        collect(build(s, r0).getView(), clickables);
        Map<String, Integer> kinds = new HashMap<>();
        for (int i = 0; i < clickables.size(); i++) {
            View v0 = clickables.get(i);
            String kind = kind(v0);
            Integer k = kinds.get(kind);
            kinds.put(kind, k == null ? 1 : k + 1);
            if (k != null && k >= TAPS_PER_KIND)
                continue;
            b.append("tap ").append(ViewDump.name(v0));
            if (!v0.isEnabled()) {
                b.append(": disabled\n");
                continue;
            }
            PaneStates.Rec r = new PaneStates.Rec();
            TfrPane p = build(s, r);
            List<View> now = new ArrayList<>();
            collect(p.getView(), now);
            now.get(i).performClick();
            b.append(": ").append(r.log.isEmpty() ? "-" : String.join("; ", r.log))
                    .append(" => ").append(where(p)).append('\n');
        }
    }

    static void collect(View v, List<View> out) {
        if (v.hasOnClickListeners())
            out.add(v);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++)
                collect(g.getChildAt(i), out);
        }
    }

    /** Rows of one list share a kind: same ancestors and same own shape. */
    static String kind(View v) {
        StringBuilder b = new StringBuilder();
        b.append(v.getClass().getSimpleName()).append(v instanceof ViewGroup
                ? ((ViewGroup) v).getChildCount() : -1);
        for (View p = (View) v.getParent(); p != null && p.getParent() instanceof View;
                p = (View) p.getParent())
            b.append('<').append(p.getClass().getSimpleName());
        return b.toString();
    }

    /** Page title, then the first text of the page, after a tap. */
    static String where(TfrPane p) {
        ViewGroup header = (ViewGroup) root(p).getChildAt(0);
        String title = ((TextView) header.getChildAt(1)).getText().toString();
        String first = content(p).getChildCount() == 0 ? ""
                : ViewDump.firstText(content(p).getChildAt(0));
        if (first != null && first.length() > 70)
            first = first.substring(0, 70) + "…";
        return "page " + p.page() + " " + title + " | " + ViewDump.quote(String.valueOf(first))
                + " | views " + digest(maskClock(ViewDump.of(p.getView())));
    }

    /** Short fingerprint of a whole view dump: any change in what is shown changes it. */
    static String digest(String s) {
        try {
            byte[] d = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(s.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < 4; i++)
                b.append(String.format(Locale.US, "%02x", d[i] & 0xFF));
            return b.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Full-height screenshot of the pane, 400 dp wide. */
    static void shot(View v, File f) throws IOException {
        View inner = ((ViewGroup) v).getChildAt(0);
        v.measure(View.MeasureSpec.makeMeasureSpec(WIDTH_PX, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int h = Math.min(Math.max(inner.getMeasuredHeight(), 100), MAX_SHOT_PX);
        v.measure(View.MeasureSpec.makeMeasureSpec(WIDTH_PX, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, WIDTH_PX, h);
        Bitmap bm = Bitmap.createBitmap(WIDTH_PX, h, Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(bm));
        try (FileOutputStream o = new FileOutputStream(f)) {
            bm.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }
}
