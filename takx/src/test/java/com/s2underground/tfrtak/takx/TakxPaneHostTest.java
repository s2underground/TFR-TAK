package com.s2underground.tfrtak.takx;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.atakmap.android.tfr.plugin.core.app.TfrApp;
import com.atakmap.android.tfr.plugin.core.port.Clock;
import com.atakmap.android.tfr.plugin.core.port.PaneHost;
import com.atakmap.android.tfr.plugin.swing.SwingPane;
import com.s2underground.tfrtak.takx.Fakes.Fake;

import gov.takx.api.ui.ComponentPosition;
import gov.takx.api.ui.IUISpaceManager;
import gov.takx.platform.ui.ComponentDescriptor;

import java.awt.BorderLayout;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;

import javax.swing.SwingUtilities;

import org.junit.Test;

/** The pane docked in TAK-X's UI space: added once, shown, hidden, reopened. */
public class TakxPaneHostTest {

    private static final Clock CLOCK = new Clock() {
        @Override
        public long now() {
            return 1_763_074_200_000L;
        }

        @Override
        public TimeZone zone() {
            return TimeZone.getTimeZone("UTC");
        }
    };

    private final Fake space = new Fake();
    private final URL icon = TakxPaneHostTest.class.getResource("/tfrtak.png");
    private final List<Boolean> heard = new ArrayList<>();
    private int reopened;

    private TakxPaneHost host() {
        TakxPaneHost h = new TakxPaneHost(Fakes.of(IUISpaceManager.class, space), CLOCK,
                (m, t) -> { }, icon);
        h.reopened = () -> reopened++;
        return h;
    }

    private static PaneHost.Pane create(TakxPaneHost h) {
        return h.create(Fakes.of(TfrApp.Host.class, new Fake()), true, true, false, false,
                false);
    }

    @Test
    public void thePaneIsAddedOnceOnTheRight() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            TakxPaneHost h = host();
            assertTrue(h.canShow());
            create(h);
            SwingPane first = h.pane();
            assertSame(first.component(), layout(h).getLayoutComponent(BorderLayout.CENTER));

            List<Fakes.Call> added = space.calls("addComponent");
            assertEquals(1, added.size());
            ComponentDescriptor d = (ComponentDescriptor) added.get(0).args[0];
            assertEquals("TFR-TAK", d.getName());
            assertEquals(ComponentPosition.RIGHT, d.getComponentPosition());
            assertEquals(icon, d.getIconUrl());
            assertSame(h.panel, added.get(0).args[1]);

            // a new pane (the session starting again) replaces the old in the same panel
            create(h);
            assertEquals(1, space.calls("addComponent").size());
            assertNotSame(first, h.pane());
            assertSame(h.pane().component(), layout(h).getLayoutComponent(
                    BorderLayout.CENTER));
            assertEquals("pane and status line", 2, h.panel.getComponentCount());

            h.dispose();
            assertSame(h.panel, space.calls("removeComponent").get(0).args[0]);
        });
    }

    @Test
    public void showAndCloseGoThroughTakx() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            TakxPaneHost h = host();
            PaneHost.Pane p = create(h);
            assertFalse(p.isVisible());
            p.show(heard::add);
            assertSame(h.panel, space.calls("showComponent").get(0).args[0]);
            assertTrue(p.isVisible());
            assertTrue(h.showing());
            assertEquals(List.of(true), heard);

            p.close();
            assertSame(h.panel, space.calls("hideComponent").get(0).args[0]);
            assertFalse(p.isVisible());
            assertEquals(List.of(true, false), heard);
            p.close();
            assertEquals("already hidden", 1, space.calls("hideComponent").size());
            assertEquals(0, reopened);
        });
    }

    @Test
    public void takxsOwnButtonsReachTheSession() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            TakxPaneHost h = host();
            PaneHost.Pane p = create(h);
            p.show(heard::add);
            // TAK-X's close button on the panel
            h.shownChanged(false);
            assertFalse(p.isVisible());
            // TAK-X's toolbar button opens it again: the session fills it
            h.shownChanged(true);
            h.shownChanged(true);
            assertTrue(p.isVisible());
            assertEquals(List.of(true, false, true), heard);
            assertEquals(1, reopened);
        });
    }

    @Test
    public void theStatusLineSaysWhatFailed() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            TakxPaneHost h = host();
            assertFalse(h.status.isVisible());
            h.toast("Couldn't reach tfr.faa.gov");
            assertTrue(h.status.isVisible());
            assertEquals("Couldn't reach tfr.faa.gov", h.status.getText());
            h.toast("");
            assertFalse(h.status.isVisible());
        });
    }

    @Test
    public void withoutAUiSpaceNothingShows() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            TakxPaneHost h = new TakxPaneHost(null, CLOCK, (m, t) -> { }, null);
            assertFalse(h.canShow());
            h.dispose();
        });
    }

    private static BorderLayout layout(TakxPaneHost h) {
        return (BorderLayout) h.panel.getLayout();
    }
}
