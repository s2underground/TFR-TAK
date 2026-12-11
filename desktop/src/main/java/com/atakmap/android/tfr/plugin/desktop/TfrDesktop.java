package com.atakmap.android.tfr.plugin.desktop;

import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.port.Clock;
import com.atakmap.android.tfr.plugin.host.DemoSources;
import com.atakmap.android.tfr.plugin.host.EngineSet;
import com.atakmap.android.tfr.plugin.host.FixedPosition;
import com.atakmap.android.tfr.plugin.host.JavaPrefsSettings;
import com.atakmap.android.tfr.plugin.host.DemoTime;
import com.atakmap.android.tfr.plugin.host.StderrLog;
import com.atakmap.android.tfr.plugin.jvm.SystemClock;
import com.atakmap.android.tfr.plugin.swing.SwingTheme;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Toolkit;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Locale;
import java.util.TimeZone;
import java.util.prefs.Preferences;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JToolBar;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;

/**
 * TFR-TAK Desktop: a test harness for TFR-TAK's core away from ATAK. The
 * same session, engines and network clients as the ATAK plugin, with the
 * Swing pane (the one TAK-X will use) docked beside an offline grid map.
 * Not a product: for awareness only, like the plugin.
 *
 * <pre>
 *   java -jar tfr-tak-desktop.jar                     live FAA data
 *   java -jar tfr-tak-desktop.jar --demo &lt;folder&gt;     the recorded test data
 *        (the plugin's app/src/test/resources), shown at Nov 13, 2026 22:50Z
 *   --at LAT,LON   your position (the desktop has no GPS; also right-click
 *                  the map); --data FOLDER   where downloads are kept
 * </pre>
 */
public final class TfrDesktop {

    static final String VERSION = "1.2";
    private static final String KEY_LAT = "desktop.lat", KEY_LON = "desktop.lon";
    /** Demo: Washington National, inside the DC special rules area. */
    static final LatLon DEMO_AT = new LatLon(38.8512, -77.0402);

    private TfrDesktop() {
    }

    /** What the command line asked for. */
    static final class Options {
        File demo;
        File data;
        LatLon at;

        static Options parse(String[] args) {
            Options o = new Options();
            for (int i = 0; i < args.length; i++) {
                String a = args[i];
                if ("--demo".equals(a) && i + 1 < args.length)
                    o.demo = new File(args[++i]);
                else if ("--data".equals(a) && i + 1 < args.length)
                    o.data = new File(args[++i]);
                else if ("--at".equals(a) && i + 1 < args.length)
                    o.at = latLon(args[++i]);
                else
                    throw new IllegalArgumentException("unknown option " + a
                            + "\nusage: [--demo FOLDER] [--data FOLDER] [--at LAT,LON]");
            }
            return o;
        }

        static LatLon latLon(String s) {
            String[] p = s.split(",");
            if (p.length != 2)
                throw new IllegalArgumentException("--at wants LAT,LON, such as 38.85,-77.04");
            LatLon l = new LatLon(Double.parseDouble(p[0].trim()),
                    Double.parseDouble(p[1].trim()));
            if (!l.isValid())
                throw new IllegalArgumentException("not a position: " + s);
            return l;
        }
    }

    public static void main(String[] args) throws Exception {
        final Options o;
        try {
            o = Options.parse(args);
        } catch (IllegalArgumentException e) {
            System.err.println(e.getMessage());
            System.exit(2);
            return;
        }
        System.setProperty("awt.useSystemAAFontSettings", "on");
        SwingUtilities.invokeLater(() -> {
            try {
                open(o);
            } catch (IOException e) {
                JOptionPane.showMessageDialog(null, e.getMessage(), "TFR-TAK Desktop",
                        JOptionPane.ERROR_MESSAGE);
                System.exit(1);
            }
        });
    }

    private static void open(Options o) throws IOException {
        boolean demo = o.demo != null;
        JavaPrefsSettings settings = JavaPrefsSettings.forUser(demo ? "desktop-demo" : "desktop");
        Preferences prefs = settings.node();
        LatLon saved = savedPosition(prefs);
        LatLon at = o.at != null ? o.at : saved != null ? saved : demo ? DEMO_AT : null;
        final FixedPosition position = new FixedPosition(at);

        final File cache;
        final Clock clock;
        final EngineSet engines;
        final DemoTime time;
        if (demo) {
            // a fresh folder each time, so the demo always starts the same
            cache = Files.createTempDirectory("tfr-tak-demo").toFile();
            time = new DemoTime(DemoSources.START_MS, TimeZone.getDefault());
            clock = time.clock();
            engines = EngineSet.demo(cache, new DemoSources(o.demo), time);
        } else {
            time = null;
            cache = o.data != null ? o.data
                    : new File(System.getProperty("user.home"), ".tfr-tak/desktop");
            cache.mkdirs();
            clock = new SystemClock();
            engines = EngineSet.live(cache, VERSION);
        }

        final Desktop d = new Desktop(engines, settings, position, clock,
                new StderrLog("TFR-TAK"),
                at != null ? at.lat : 39.5, at != null ? at.lon : -98.35, at != null ? 9 : 4);

        final JFrame f = new JFrame("TFR-TAK Desktop " + VERSION
                + (demo ? " (recorded test data, Nov 13, 2026)" : "") + " · test harness");
        f.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        JPanel north = new JPanel(new BorderLayout());
        north.add(toolbar(d), BorderLayout.NORTH);
        north.add(d.notifier.banners, BorderLayout.CENTER);
        JPanel centre = new JPanel(new BorderLayout());
        centre.add(north, BorderLayout.NORTH);
        centre.add(d.map, BorderLayout.CENTER);
        f.getContentPane().setLayout(new BorderLayout());
        f.getContentPane().add(centre, BorderLayout.CENTER);
        d.panes.dock.setBorder(BorderFactory.createMatteBorder(0, 1, 0, 0, SwingTheme.BORDER));
        f.getContentPane().add(d.panes.dock, BorderLayout.EAST);
        f.setJMenuBar(menus(f, d, prefs, time));
        d.map.menu = e -> mapMenu(d, prefs, e);

        Dimension screen = Toolkit.getDefaultToolkit().getScreenSize();
        f.setSize(Math.min(1400, screen.width - 80), Math.min(900, screen.height - 80));
        f.setLocationRelativeTo(null);
        f.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent e) {
                d.stop();
                if (demo)
                    deleteTree(cache.toPath());
            }
        });
        f.setVisible(true);
        d.start();
        d.session.showPane();
    }

    private static JToolBar toolbar(final Desktop d) {
        JToolBar t = new JToolBar();
        t.setFloatable(false);
        JButton pane = new JButton("TFR-TAK");
        pane.setToolTipText("Open or hide the TFR-TAK pane (Ctrl+T)");
        pane.addActionListener(e -> d.togglePane());
        t.add(pane);
        t.addSeparator();
        JButton in = new JButton("+");
        in.setToolTipText("Zoom in");
        in.addActionListener(e -> d.map.zoomBy(1));
        t.add(in);
        JButton out = new JButton("−");
        out.setToolTipText("Zoom out");
        out.addActionListener(e -> d.map.zoomBy(-1));
        t.add(out);
        JButton me = new JButton("Me");
        me.setToolTipText("Centre on your position");
        me.addActionListener(e -> centreOnMe(d));
        t.add(me);
        return t;
    }

    private static void centreOnMe(Desktop d) {
        LatLon me = d.position.self();
        if (me != null)
            d.map.goTo(me.lat, me.lon, Math.max(d.map.zoom(), 9));
        else
            JOptionPane.showMessageDialog(d.map, "No position set. Right-click the map and"
                    + " choose \"My position here\".", "TFR-TAK Desktop",
                    JOptionPane.INFORMATION_MESSAGE);
    }

    private static JMenuBar menus(final JFrame f, final Desktop d, final Preferences prefs,
            final DemoTime time) {
        int ctrl = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        JMenuBar bar = new JMenuBar();
        JMenu file = new JMenu("File");
        file.add(item("Quit", KeyStroke.getKeyStroke(KeyEvent.VK_Q, ctrl), f::dispose));
        bar.add(file);
        JMenu view = new JMenu("View");
        view.add(item("TFR-TAK pane", KeyStroke.getKeyStroke(KeyEvent.VK_T, ctrl),
                d::togglePane));
        view.add(item("Your position", null, () -> centreOnMe(d)));
        view.add(item("Whole United States", null, () -> d.map.goTo(39.5, -98.35, 4)));
        view.add(item("Whole world", null, () -> d.map.goTo(20, 0, 1)));
        bar.add(view);
        JMenu pos = new JMenu("Position");
        pos.add(item("Set at the map's centre", null, () -> {
            LatLon c = d.map.center();
            setPosition(d, prefs, c);
        }));
        pos.add(item("Clear (position unknown)", null, () -> setPosition(d, prefs, null)));
        bar.add(pos);
        if (time != null) {
            JMenu dm = new JMenu("Demo");
            dm.add(item("Skip ahead 10 minutes and refresh", null, () -> {
                // the 23:00Z national status (and the FAA's 30 s refresh limit)
                time.skip(10 * 60_000L);
                d.session.refresh();
            }));
            bar.add(dm);
        }
        JMenu help = new JMenu("Help");
        help.add(item("About", null, () -> JOptionPane.showMessageDialog(f,
                "TFR-TAK Desktop " + VERSION + ": a test harness for TFR-TAK's core.\n"
                        + "The ATAK plugin's own session, engines and FAA clients, with the\n"
                        + "Swing pane meant for TAK-X and a plain grid map (no imagery).\n\n"
                        + "For awareness only. Not for navigation or flight planning.\n"
                        + "Verify at tfr.faa.gov, nasstatus.faa.gov or with Flight Service\n"
                        + "(1-800-WX-BRIEF) before any flight, including drones.",
                "About TFR-TAK Desktop", JOptionPane.INFORMATION_MESSAGE)));
        bar.add(help);
        return bar;
    }

    private static void mapMenu(final Desktop d, final Preferences prefs, MouseEvent e) {
        final double[] ll = d.map.latLon(e.getX(), e.getY());
        JPopupMenu m = new JPopupMenu();
        m.add(item(String.format(Locale.US, "My position here (%.4f, %.4f)", ll[0], ll[1]),
                null, () -> setPosition(d, prefs, new LatLon(ll[0], ll[1]))));
        m.add(item("Clear my position", null, () -> setPosition(d, prefs, null)));
        m.show(e.getComponent(), e.getX(), e.getY());
    }

    private static void setPosition(Desktop d, Preferences prefs, LatLon at) {
        d.setPosition(at);
        if (at == null) {
            prefs.remove(KEY_LAT);
            prefs.remove(KEY_LON);
        } else {
            prefs.putDouble(KEY_LAT, at.lat);
            prefs.putDouble(KEY_LON, at.lon);
        }
    }

    static LatLon savedPosition(Preferences prefs) {
        double lat = prefs.getDouble(KEY_LAT, Double.NaN);
        double lon = prefs.getDouble(KEY_LON, Double.NaN);
        LatLon l = new LatLon(lat, lon);
        return l.isValid() ? l : null;
    }

    private static JMenuItem item(String name, KeyStroke key, final Runnable run) {
        JMenuItem i = new JMenuItem(new AbstractAction(name) {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed(ActionEvent e) {
                run.run();
            }
        });
        if (key != null)
            i.setAccelerator(key);
        return i;
    }

    private static void deleteTree(Path root) {
        try {
            Files.walkFileTree(root, new SimpleFileVisitor<Path>() {
                @Override
                public FileVisitResult visitFile(Path p, BasicFileAttributes a)
                        throws IOException {
                    Files.deleteIfExists(p);
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(Path p, IOException e)
                        throws IOException {
                    Files.deleteIfExists(p);
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            // a temporary folder: the system clears it eventually
        }
    }
}
