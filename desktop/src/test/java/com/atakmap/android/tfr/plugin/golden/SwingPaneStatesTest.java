package com.atakmap.android.tfr.plugin.golden;

import com.atakmap.android.tfr.plugin.core.engine.NoticeSnapshot;
import com.atakmap.android.tfr.plugin.core.notice.Feed;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.atakmap.android.tfr.plugin.core.Fixtures;
import com.atakmap.android.tfr.plugin.core.port.Clock;
import com.atakmap.android.tfr.plugin.core.port.Log;
import com.atakmap.android.tfr.plugin.core.screen.Act;
import com.atakmap.android.tfr.plugin.core.screen.Pages;
import com.atakmap.android.tfr.plugin.golden.PaneStates.State;
import com.atakmap.android.tfr.plugin.swing.SwingPane;
import com.atakmap.android.tfr.plugin.swing.SwingRenderer;

import org.junit.BeforeClass;
import org.junit.Test;

import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.imageio.ImageIO;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import javax.swing.text.JTextComponent;

/**
 * The Swing pane against the ATAK pane: for each of the 40 states of the
 * plugin's pane golden (golden/pane.txt, recorded from 1.2's Android views),
 * the Swing pane must show the same texts in the same order, each in the
 * same size, colour and type. With -Pshots=folder it also saves a picture
 * of each state.
 */
public class SwingPaneStatesTest {

    /** The host clock, as the model golden's (only seen before any data). */
    static final long CLOCK = Fixtures.utc("2026-11-13T12:00");

    static List<State> states;

    @BeforeClass
    public static void inputs() throws Exception {
        File dir = Files.createTempDirectory("tfr-swing").toFile();
        states = PaneStates.states(PaneStates.inputs(dir));
    }

    /** A pane on the plugin's test host, driven like the goldens drive it. */
    static final class Drv implements PaneStates.Driver {
        final SwingPane p;
        final List<String> logged = new ArrayList<>();

        Drv(State s, PaneStates.Rec r) {
            final TimeZone zone = TimeZone.getTimeZone(s.zone);
            r.self = s.self;
            r.where = s.where;
            r.collapsed.addAll(s.collapsed);
            r.feedsOff.addAll(s.feedsOff);
            p = new SwingPane(r, new Clock() {
                @Override
                public long now() {
                    return CLOCK;
                }

                @Override
                public TimeZone zone() {
                    return zone;
                }
            }, new Log() {
                @Override
                public void e(String message, Throwable t) {
                    logged.add(message + ": " + t);
                }
            }, s.onMap, s.labels, s.secOnly, s.ended, s.gpsLayer);
            p.component().setSize(SwingPane.WIDTH, 800);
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
            p.showPage(Pages.PAGE_HOME);
            r.failSelf = s.failSelf;
            if (s.nav != null)
                s.nav.go(this);
            r.log.clear();
        }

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
        public void back() {
            p.back();
        }

        @Override
        public void tapFeed(Feed f) {
            List<Act> acts = new ArrayList<>();
            taps(p.component(), acts);
            for (Act a : acts)
                if (a.kind == Act.Kind.FEED && a.feed() == f) {
                    p.tap(a);
                    return;
                }
            fail("no row for " + f);
        }

        @Override
        public void tapAirport(int i) {
            List<Act> acts = new ArrayList<>();
            taps(p.component(), acts);
            int n = 0;
            for (Act a : acts)
                if (a.kind == Act.Kind.AIRPORT && n++ == i) {
                    p.tap(a);
                    return;
                }
            fail("no airport row " + i);
        }
    }

    static void taps(Component c, List<Act> out) {
        if (c instanceof JComponent) {
            Object a = ((JComponent) c).getClientProperty(SwingRenderer.TAP);
            if (a instanceof Act)
                out.add((Act) a);
        }
        if (c instanceof Container)
            for (Component k : ((Container) c).getComponents())
                taps(k, out);
    }

    /** Swing is single-threaded: everything a test does to a pane runs on its event thread. */
    interface Edt {
        void run() throws Exception;
    }

    static void onEdt(final Edt r) throws Exception {
        final Exception[] err = new Exception[1];
        SwingUtilities.invokeAndWait(new Runnable() {
            @Override
            public void run() {
                try {
                    r.run();
                } catch (Exception e) {
                    err[0] = e;
                }
            }
        });
        if (err[0] != null)
            throw err[0];
    }

    @Test
    public void sameTextsColoursAndTypeAsTheAtakPane() throws Exception {
        onEdt(new Edt() {
            @Override
            public void run() throws Exception {
                compareAll();
            }
        });
    }

    private void compareAll() throws Exception {
        List<List<String>> atak = atakTexts();
        assertEquals("states in pane.txt", states.size(), atak.size());
        String shots = System.getProperty("tfrtak.shots");
        List<String> bad = new ArrayList<>();
        for (int i = 0; i < states.size(); i++) {
            State s = states.get(i);
            Drv d = new Drv(s, new PaneStates.Rec());
            List<String> swing = new ArrayList<>();
            texts(d.p.component(), swing, s.tfr == null && s.nas == null);
            if (!swing.equals(atak.get(i)))
                bad.add((i + 1) + ". " + s.name + "\n" + firstDifference(atak.get(i), swing));
            if (shots != null)
                shot(d.p, new File(shots, String.format(Locale.ROOT, "%02d-%s.png", i + 1,
                        s.name.replaceAll("[^A-Za-z0-9]+", "-").replaceAll("^-|-$", ""))));
        }
        if (!bad.isEmpty())
            fail(bad.size() + " of " + states.size() + " states differ from the ATAK pane:\n"
                    + String.join("\n", bad));
    }

    /** No state's display throws (the failing-position state shows its own error). */
    @Test
    public void noDisplayErrors() throws Exception {
        onEdt(new Edt() {
            @Override
            public void run() {
                for (State s : states) {
                    Drv d = new Drv(s, new PaneStates.Rec());
                    for (String l : d.logged)
                        assertTrue(s.name + ": " + l, s.failSelf);
                }
            }
        });
    }

    // ---- the two sides --------------------------------------------------------

    static final Pattern T = Pattern.compile(
            "^( *)T (\"(?:[^\"\\\\]++|\\\\.)*+\") size=(\\d+) color=#([0-9A-F]{8}) font=(\\S+)");
    static final Pattern ANY = Pattern.compile("^( *)\\S");

    /** Per state, the visible texts of pane.txt: "text | size | #RRGGBB | font". */
    static List<List<String>> atakTexts() throws Exception {
        List<String> lines = Files.readAllLines(new File(Golden.resources(), "golden/pane.txt")
                .toPath(), StandardCharsets.UTF_8);
        List<List<String>> out = new ArrayList<>();
        List<String> cur = null;
        int goneIndent = -1;
        for (String l : lines) {
            if (l.startsWith("##### ")) {
                cur = new ArrayList<>();
                out.add(cur);
                goneIndent = -1;
                continue;
            }
            if (cur == null || l.startsWith("tap ") || l.startsWith("#") || l.isEmpty())
                continue;
            Matcher a = ANY.matcher(l);
            if (!a.find())
                continue;
            int indent = a.group(1).length();
            if (goneIndent >= 0) {
                if (indent > goneIndent)
                    continue;
                goneIndent = -1;
            }
            if (l.contains(" GONE") || l.contains(" INVISIBLE")) {
                goneIndent = indent;
                continue;
            }
            Matcher m = T.matcher(l);
            if (m.find())
                cur.add(unquote(m.group(2)) + " | " + Integer.parseInt(m.group(3)) / 2 + " | #"
                        + m.group(4).substring(2) + " | " + m.group(5));
        }
        return out;
    }

    static String unquote(String q) {
        StringBuilder b = new StringBuilder();
        for (int i = 1; i < q.length() - 1; i++) {
            char c = q.charAt(i);
            if (c == '\\') {
                char n = q.charAt(++i);
                b.append(n == 'n' ? '\n' : n);
            } else
                b.append(c);
        }
        return b.toString();
    }

    static final Pattern CLOCK_TEXT = Pattern.compile("\\d{4}Z");

    /** The Swing pane's visible texts, in the same form and order. */
    static void texts(Component c, List<String> out, boolean maskClock) {
        if (!c.isVisible())
            return;
        String text = null;
        if (c instanceof JLabel)
            text = ((JLabel) c).getText();
        else if (c instanceof JTextComponent)
            text = ((JTextComponent) c).getText();
        if (text != null) {
            if (maskClock && CLOCK_TEXT.matcher(text).matches())
                text = "<clock>";
            Font f = c.getFont();
            Color k = c.getForeground();
            out.add(text + " | " + Math.round(f.getSize2D()) + " | #"
                    + String.format(Locale.ROOT, "%06X", k.getRGB() & 0xFFFFFF) + " | "
                    + family(f));
        }
        if (c instanceof Container)
            for (Component k : ((Container) c).getComponents())
                texts(k, out, maskClock);
    }

    static String family(Font f) {
        boolean mono = Font.MONOSPACED.equals(f.getFamily()) || Font.MONOSPACED.equals(f.getName());
        if (mono)
            return f.isBold() ? "mono-bold" : "mono";
        return f.isBold() ? "sans-bold" : "sans";
    }

    static String firstDifference(List<String> a, List<String> s) {
        int n = Math.min(a.size(), s.size());
        for (int i = 0; i < n; i++)
            if (!a.get(i).equals(s.get(i)))
                return "  at text " + (i + 1) + ":\n    atak:  " + a.get(i) + "\n    swing: "
                        + s.get(i);
        return "  atak has " + a.size() + " texts, swing " + s.size()
                + (a.size() > n ? "; next atak: " + a.get(n) : "; next swing: " + s.get(n));
    }

    /** The pane at its full height, as a picture. */
    static void shot(SwingPane p, File f) throws Exception {
        JComponent root = (JComponent) ((javax.swing.JScrollPane) p.component()).getViewport()
                .getView();
        // Wrapped text knows its height only once it has its width, and the
        // revalidation that follows would wait for the event queue: lay out
        // until the height settles.
        int h = 4000;
        for (int i = 0; i < 6; i++) {
            root.setSize(SwingPane.WIDTH, h);
            layoutAll(root);
            int next = Math.max(200, Math.min(4000, root.getPreferredSize().height));
            if (next == h)
                break;
            h = next;
        }
        root.setSize(SwingPane.WIDTH, h);
        layoutAll(root);
        BufferedImage img = new BufferedImage(SwingPane.WIDTH * 2, h * 2,
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.scale(2, 2);
        root.printAll(g);
        g.dispose();
        f.getParentFile().mkdirs();
        ImageIO.write(img, "png", f);
    }

    /**
     * Forgets every cached size, then lays the tree out again from the top
     * (validate() does nothing for a pane that is not on screen).
     */
    static void layoutAll(Component c) {
        invalidateAll(c);
        doLayoutAll(c);
    }

    private static void doLayoutAll(Component c) {
        c.doLayout();
        if (c instanceof Container)
            for (Component k : ((Container) c).getComponents())
                doLayoutAll(k);
    }

    private static void invalidateAll(Component c) {
        c.invalidate();
        if (c instanceof Container)
            for (Component k : ((Container) c).getComponents())
                invalidateAll(k);
    }
}
