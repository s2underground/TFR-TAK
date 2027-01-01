package com.atakmap.android.tfr.plugin.swing;

import com.atakmap.android.tfr.plugin.core.app.Frame;
import com.atakmap.android.tfr.plugin.core.app.Outcome;
import com.atakmap.android.tfr.plugin.core.app.TfrApp;
import com.atakmap.android.tfr.plugin.core.engine.AirspaceSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.GpsSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.NasSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.NoticeSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.Snapshot;
import com.atakmap.android.tfr.plugin.core.port.Clock;
import com.atakmap.android.tfr.plugin.core.port.Log;
import com.atakmap.android.tfr.plugin.core.screen.Act;
import com.atakmap.android.tfr.plugin.core.screen.Pages;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;

/**
 * The TFR-TAK pane in Swing: the desktop twin of the plugin's ui/TfrPane.
 * The core's {@link TfrApp} decides what is shown and what a tap does;
 * {@link SwingRenderer} draws its frames. Header (back, page title, data
 * age, refresh), national alert bar, page. Every entry point is guarded:
 * a display error is logged and shown in place of the page, never thrown
 * at the host. Swing's event thread only.
 */
public final class SwingPane {

    /** The pane's width in the ATAK layout (a 400 dp side pane). */
    public static final int WIDTH = 400;

    private final TfrApp app;
    private final Clock clock;
    private final Log log;
    private final SwingRenderer r;
    private final JScrollPane scroll;
    private final JPanel content, nationalBar;
    private final JLabel pageTitle, headerStatus;
    private final JComponent backButton;

    public SwingPane(TfrApp.Host host, Clock clock, Log log, boolean onMap, boolean labels,
            boolean securityOnly, boolean showEnded, boolean gpsLayer) {
        this.clock = clock;
        this.log = log;
        app = new TfrApp(host, onMap, labels, securityOnly, showEnded, gpsLayer);
        r = new SwingRenderer(new SwingRenderer.Taps() {
            @Override
            public void tap(String what, final Act a) {
                guard(what, new Runnable() {
                    @Override
                    public void run() {
                        apply(app.tap(a));
                    }
                });
            }
        });

        Root root = new Root();
        root.setLayout(new BoxLayout(root, BoxLayout.Y_AXIS));
        root.setBackground(SwingTheme.BG);
        root.setOpaque(true);
        root.setBorder(BorderFactory.createEmptyBorder(8, 12, 12, 12));

        // ---- header: back, page title, data age, refresh
        JPanel header = new JPanel(new BorderLayout(10, 0));
        header.setOpaque(false);
        header.setAlignmentX(Component.LEFT_ALIGNMENT);
        backButton = r.squareButton("‹", "Back");
        backButton.addMouseListener(click("back", new Runnable() {
            @Override
            public void run() {
                back();
            }
        }));
        header.add(backButton, BorderLayout.WEST);
        JPanel mid = new JPanel(new BorderLayout(10, 0));
        mid.setOpaque(false);
        pageTitle = new JLabel(Pages.title(Pages.PAGE_HOME));
        pageTitle.setFont(SwingTheme.spaced(SwingTheme.sans(18, true), 0.15f));
        pageTitle.setForeground(SwingTheme.TEXT);
        mid.add(pageTitle, BorderLayout.WEST);
        headerStatus = new JLabel("");
        headerStatus.setFont(SwingTheme.mono(11));
        headerStatus.setForeground(SwingTheme.DIM);
        headerStatus.setHorizontalAlignment(SwingConstants.LEFT);
        mid.add(headerStatus, BorderLayout.CENTER);
        header.add(mid, BorderLayout.CENTER);
        JComponent refresh = r.squareButton("↻", "Refresh");
        refresh.addMouseListener(click("refresh", new Runnable() {
            @Override
            public void run() {
                apply(app.tap(Act.of(Act.Kind.REFRESH)));
            }
        }));
        header.add(refresh, BorderLayout.EAST);
        header.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        root.add(header);

        // ---- national alert bar (every page but Airspace)
        nationalBar = column();
        nationalBar.setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));
        root.add(nationalBar);

        content = column();
        content.setBorder(BorderFactory.createEmptyBorder(4, 0, 0, 0));
        root.add(content);

        scroll = new JScrollPane(root, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(SwingTheme.BG);
        scroll.getVerticalScrollBar().setUnitIncrement(24);
        scroll.setPreferredSize(new Dimension(WIDTH, 700));
    }

    /** The component to put on screen. */
    public JComponent component() {
        return scroll;
    }

    public void update(Snapshot s) {
        app.update(s);
        render(false);
    }

    public void updateNas(NasSnapshot s) {
        app.updateNas(s);
        render(false);
    }

    public void updateGps(GpsSnapshot s) {
        app.updateGps(s);
        render(false);
    }

    public void updateAirspace(AirspaceSnapshot s) {
        app.updateAirspace(s);
        render(false);
    }

    public void updateNotices(NoticeSnapshot s) {
        app.updateNotices(s);
        render(false);
    }

    public int page() {
        return app.page();
    }

    public void showPage(int p) {
        apply(app.showPage(p));
    }

    public void showDetail(String id) {
        apply(app.showDetail(id));
    }

    /** Details of an airspace area tapped on the map. */
    public void showAirDetail(String uid) {
        apply(app.showAirDetail(uid));
    }

    /** An airspace notice tapped on the map. */
    public void showNotice(String id) {
        apply(app.showNotice(id));
    }

    /** An alert zone: clicked on the map, or just made. */
    public void showZone(String id) {
        apply(app.showZone(id));
    }

    /** Back from a detail page, else to Home; false if already home. */
    public boolean back() {
        Outcome o = app.back();
        apply(o);
        return o.handled;
    }

    /** Runs a tap the way a click would (tests, keyboard). */
    public void tap(Act a) {
        apply(app.tap(a));
    }

    private void apply(Outcome o) {
        if (o.redraw)
            render(true);
        if (o.top)
            scroll.getViewport().setViewPosition(new java.awt.Point(0, 0));
    }

    // ---- rendering ----------------------------------------------------------

    private void render(final boolean force) {
        guard("render", new Runnable() {
            @Override
            public void run() {
                renderImpl(force);
            }
        });
    }

    private void renderImpl(boolean force) {
        Frame f = app.frame(force, clock.zone(), clock.now());
        backButton.setVisible(f.header.back);
        pageTitle.setText(f.header.title);
        headerStatus.setText(f.header.status);
        headerStatus.setForeground(SwingTheme.of(f.header.statusTone));
        r.nationalBar(nationalBar, f.national);
        if (f.failure != null)
            throw f.failure;
        // Null when what the page shows has not changed.
        if (f.content != null)
            r.content(content, f.content);
    }

    private void guard(String what, Runnable run) {
        try {
            run.run();
        } catch (RuntimeException e) {
            log.e("display error while " + what, e);
            try {
                content.removeAll();
                content.add(r.text(Pages.displayError(what, e)));
                content.revalidate();
                content.repaint();
                app.invalidate();
            } catch (RuntimeException ignored) {
                // nothing more we can do safely
            }
        }
    }

    private MouseAdapter click(final String what, final Runnable run) {
        return new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getButton() == MouseEvent.BUTTON1)
                    guard(what, run);
            }
        };
    }

    private static JPanel column() {
        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setOpaque(false);
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        return p;
    }

    /** Header, alert bar and page; as wide as the scroll pane, as tall as it needs. */
    private static final class Root extends JPanel implements Scrollable {
        private static final long serialVersionUID = 1L;

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle r, int o, int d) {
            return 24;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle r, int o, int d) {
            return Math.max(24, r.height - 48);
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }
}
