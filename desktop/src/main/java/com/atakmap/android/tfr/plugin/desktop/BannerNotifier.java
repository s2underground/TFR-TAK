package com.atakmap.android.tfr.plugin.desktop;

import com.atakmap.android.tfr.plugin.core.port.Notifier;
import com.atakmap.android.tfr.plugin.swing.SwingTheme;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

/**
 * The plugin's notifications (new TFRs near you, national ground stops) as
 * banners across the top of the map, where ATAK shows them in Android's
 * notification shade: one per notification id, a newer one replacing it.
 * Clicking a banner opens the pane; its × dismisses it.
 */
final class BannerNotifier implements Notifier {

    /** One posted notification, for tests and the window title. */
    static final class Posted {
        final int id;
        final boolean red;
        final String title, message;

        Posted(int id, boolean red, String title, String message) {
            this.id = id;
            this.red = red;
            this.title = title;
            this.message = message;
        }

        @Override
        public String toString() {
            return (red ? "RED " : "YELLOW ") + title + " | " + message;
        }
    }

    final JPanel banners = new JPanel();
    private final Map<Integer, Posted> shown = new LinkedHashMap<>();
    private final Runnable open;

    BannerNotifier(Runnable open) {
        this.open = open;
        banners.setLayout(new BoxLayout(banners, BoxLayout.Y_AXIS));
        banners.setBackground(SwingTheme.BG);
        banners.setVisible(false);
    }

    @Override
    public void post(final int id, final boolean red, final String title, final String message) {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(() -> post(id, red, title, message));
            return;
        }
        shown.remove(id);
        shown.put(id, new Posted(id, red, title, message));
        rebuild();
    }

    /** What is on screen now, oldest first. */
    java.util.List<Posted> shown() {
        return new java.util.ArrayList<>(shown.values());
    }

    void dismiss(int id) {
        if (shown.remove(id) != null)
            rebuild();
    }

    private void rebuild() {
        banners.removeAll();
        for (final Posted p : shown.values()) {
            Color c = p.red ? SwingTheme.STOP : SwingTheme.CAUTION;
            JPanel b = new JPanel(new BorderLayout(10, 0));
            b.setBackground(SwingTheme.alertFill(c));
            b.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(0, 4, 1, 0, c),
                    BorderFactory.createEmptyBorder(6, 10, 6, 10)));
            JLabel t = new JLabel("<html><b>" + esc(p.title) + "</b>&nbsp;&nbsp;"
                    + esc(p.message) + "</html>");
            t.setForeground(SwingTheme.TEXT);
            t.setFont(SwingTheme.sans(13, false));
            b.add(t, BorderLayout.CENTER);
            JLabel x = new JLabel("×");
            x.setForeground(SwingTheme.DIM);
            x.setFont(SwingTheme.sans(18, true));
            x.setToolTipText("Dismiss");
            x.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            x.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    dismiss(p.id);
                }
            });
            b.add(x, BorderLayout.EAST);
            b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            b.setToolTipText("Open TFR-TAK");
            b.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    open.run();
                }
            });
            banners.add(b);
        }
        banners.setVisible(!shown.isEmpty());
        banners.revalidate();
        banners.repaint();
    }

    private static String esc(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;")
                .replace(">", "&gt;");
    }
}
