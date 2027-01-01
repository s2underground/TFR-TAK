package com.s2underground.tfrtak.takx;

import com.atakmap.android.tfr.plugin.core.app.TfrApp;
import com.atakmap.android.tfr.plugin.core.engine.AirspaceSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.GpsSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.NasSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.NoticeSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.Snapshot;
import com.atakmap.android.tfr.plugin.core.port.Clock;
import com.atakmap.android.tfr.plugin.core.port.Log;
import com.atakmap.android.tfr.plugin.core.port.PaneHost;
import com.atakmap.android.tfr.plugin.swing.SwingPane;
import com.atakmap.android.tfr.plugin.swing.SwingTheme;
import com.atakmap.android.tfr.plugin.swing.TextPrompt;

import gov.takx.api.ui.ComponentPosition;
import gov.takx.api.ui.IUISpaceManager;
import gov.takx.platform.ui.ComponentDescriptor;
import gov.takx.platform.ui.ComponentDescriptorBuilder;

import java.awt.BorderLayout;
import java.awt.event.HierarchyEvent;
import java.net.URL;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * The pane docked on the right of TAK-X, where TAK-X's own panels go:
 * {@link SwingPane} in a panel TAK-X shows, hides and gives a toolbar
 * button. A line under the pane says what TFR-TAK couldn't do. The UI
 * thread only.
 */
final class TakxPaneHost implements PaneHost {

    static final String TITLE = "TFR-TAK";

    private final IUISpaceManager ui;
    private final Clock clock;
    private final Log log;
    private final URL icon;
    final JPanel panel = new Panel();
    final JLabel status = new JLabel(" ");
    private SwingPane pane;
    private boolean added, showing;
    private PaneHost.Visibility listener;
    TextPrompt prompt = TextPrompt.DIALOG;
    /** The user opened the panel from TAK-X (its toolbar button). */
    Runnable reopened = () -> { };

    /** ui null: TAK-X gave no UI space, so no pane can be shown. */
    TakxPaneHost(IUISpaceManager ui, Clock clock, Log log, URL icon) {
        this.ui = ui;
        this.clock = clock;
        this.log = log;
        this.icon = icon;
        panel.setBackground(SwingTheme.BG);
        status.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
        status.setOpaque(true);
        status.setBackground(SwingTheme.PANEL);
        status.setForeground(SwingTheme.DIM2);
        status.setFont(SwingTheme.sans(12, false));
        status.setVisible(false);
        panel.add(status, BorderLayout.SOUTH);
        panel.addHierarchyListener(e -> {
            if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0)
                shownChanged(panel.isShowing());
        });
    }

    @Override
    public boolean canShow() {
        return ui != null;
    }

    @Override
    public PaneHost.Pane create(TfrApp.Host host, boolean onMap, boolean labels,
            boolean securityOnly, boolean showEnded, boolean gpsLayer) {
        if (pane != null)
            panel.remove(pane.component());
        pane = new SwingPane(host, clock, log, onMap, labels, securityOnly, showEnded,
                gpsLayer);
        panel.add(pane.component(), BorderLayout.CENTER);
        if (!added) {
            ComponentDescriptorBuilder b = new ComponentDescriptorBuilder(panel, TITLE)
                    .setTooltipText("FAA TFRs, national airspace status, airspace layers"
                            + " and GPS quality")
                    .setComponentPosition(ComponentPosition.RIGHT);
            if (icon != null)
                b.setIcon(icon);
            ComponentDescriptor d = b.build();
            ui.addComponent(d, panel);
            added = true;
        }
        return new Docked(pane);
    }

    @Override
    public void ask(String question, String text, PaneHost.Answer a) {
        a.text(prompt.ask(panel, question, text));
    }

    SwingPane pane() {
        return pane;
    }

    /** Whether the panel is open in TAK-X, as far as TFR-TAK knows. */
    boolean showing() {
        return showing;
    }

    /** TAK-X showed or hid the panel (its own close button, its toolbar button, ours). */
    void shownChanged(boolean now) {
        if (now == showing)
            return;
        showing = now;
        PaneHost.Visibility v = listener;
        if (v != null)
            v.changed(now);
        if (now)
            reopened.run();
    }

    /** A line under the pane, for what TFR-TAK couldn't do. */
    void toast(String s) {
        status.setText(s);
        status.setVisible(s != null && !s.isEmpty());
        panel.revalidate();
    }

    /** Takes the panel out of TAK-X (plugin stopping). */
    void dispose() {
        if (added && ui != null)
            ui.removeComponent(panel);
        added = false;
        listener = null;
    }

    /**
     * The docked panel. A class of its own: TAK-X names a panel by its
     * class and title.
     */
    static final class Panel extends JPanel {
        Panel() {
            super(new BorderLayout());
        }
    }

    private final class Docked implements PaneHost.Pane {
        private final SwingPane p;

        Docked(SwingPane p) {
            this.p = p;
        }

        @Override
        public void update(Snapshot s) {
            p.update(s);
        }

        @Override
        public void updateNas(NasSnapshot s) {
            p.updateNas(s);
        }

        @Override
        public void updateGps(GpsSnapshot s) {
            p.updateGps(s);
        }

        @Override
        public void updateAirspace(AirspaceSnapshot s) {
            p.updateAirspace(s);
        }

        @Override
        public void updateNotices(NoticeSnapshot s) {
            p.updateNotices(s);
        }

        @Override
        public void showPage(int page) {
            p.showPage(page);
        }

        @Override
        public void showDetail(String tfrId) {
            p.showDetail(tfrId);
        }

        @Override
        public void showAirDetail(String featureUid) {
            p.showAirDetail(featureUid);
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
        public boolean isVisible() {
            return showing;
        }

        @Override
        public void show(PaneHost.Visibility v) {
            listener = v;
            ui.showComponent(panel);
            // TAK-X shows it now or a moment later; the session counts it open now
            showing = true;
            v.changed(true);
        }

        @Override
        public void close() {
            if (showing)
                ui.hideComponent(panel);
            shownChanged(false);
        }
    }
}
