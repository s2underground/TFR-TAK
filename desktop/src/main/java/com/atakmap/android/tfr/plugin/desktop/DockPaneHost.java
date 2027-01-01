package com.atakmap.android.tfr.plugin.desktop;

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
import com.atakmap.android.tfr.plugin.swing.TextPrompt;

import java.awt.BorderLayout;
import java.awt.Dimension;

import javax.swing.JComponent;
import javax.swing.JPanel;

/**
 * The pane docked on the right of the desktop window, where ATAK shows its
 * side pane: {@link SwingPane} in a panel that is shown and hidden. The UI
 * thread only.
 */
final class DockPaneHost implements PaneHost {

    private final Clock clock;
    private final Log log;
    /** The dock: empty and hidden until the pane is first shown. */
    final JPanel dock = new JPanel(new BorderLayout());
    private SwingPane pane;
    private PaneHost.Visibility listener;
    TextPrompt prompt = TextPrompt.DIALOG;

    DockPaneHost(Clock clock, Log log) {
        this.clock = clock;
        this.log = log;
        dock.setVisible(false);
        dock.setPreferredSize(new Dimension(SwingPane.WIDTH + 16, 700));
    }

    @Override
    public boolean canShow() {
        return true;
    }

    @Override
    public PaneHost.Pane create(TfrApp.Host host, boolean onMap, boolean labels,
            boolean securityOnly, boolean showEnded, boolean gpsLayer) {
        pane = new SwingPane(host, clock, log, onMap, labels, securityOnly, showEnded,
                gpsLayer);
        dock.removeAll();
        dock.add(pane.component(), BorderLayout.CENTER);
        return new Docked(pane);
    }

    @Override
    public void ask(String question, String text, PaneHost.Answer a) {
        a.text(prompt.ask(dock, question, text));
    }

    /** The pane built last, or null. */
    SwingPane pane() {
        return pane;
    }

    boolean showing() {
        return dock.isVisible();
    }

    /** The window's close button for the pane, or the toolbar's toggle. */
    void hide() {
        if (!dock.isVisible())
            return;
        dock.setVisible(false);
        relayout();
        PaneHost.Visibility v = listener;
        listener = null;
        if (v != null)
            v.changed(false);
    }

    private void relayout() {
        if (dock.getParent() != null) {
            dock.getParent().revalidate();
            dock.getParent().repaint();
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
            return dock.isVisible();
        }

        @Override
        public void show(PaneHost.Visibility v) {
            listener = v;
            if (!dock.isVisible()) {
                dock.setVisible(true);
                relayout();
            }
            v.changed(true);
        }

        @Override
        public void close() {
            hide();
        }
    }
}
