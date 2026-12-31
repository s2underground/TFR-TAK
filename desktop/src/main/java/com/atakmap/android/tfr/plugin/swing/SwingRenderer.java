package com.atakmap.android.tfr.plugin.swing;

import static com.atakmap.android.tfr.plugin.swing.SwingTheme.BORDER;
import static com.atakmap.android.tfr.plugin.swing.SwingTheme.CAUTION;
import static com.atakmap.android.tfr.plugin.swing.SwingTheme.DIM;
import static com.atakmap.android.tfr.plugin.swing.SwingTheme.DIM2;
import static com.atakmap.android.tfr.plugin.swing.SwingTheme.PANEL;
import static com.atakmap.android.tfr.plugin.swing.SwingTheme.TEXT;

import com.atakmap.android.tfr.plugin.core.screen.Act;
import com.atakmap.android.tfr.plugin.core.screen.AirportRow;
import com.atakmap.android.tfr.plugin.core.screen.BigButtons;
import com.atakmap.android.tfr.plugin.core.screen.Button;
import com.atakmap.android.tfr.plugin.core.screen.Buttons;
import com.atakmap.android.tfr.plugin.core.screen.Choices;
import com.atakmap.android.tfr.plugin.core.screen.Font;
import com.atakmap.android.tfr.plugin.core.screen.HourBars;
import com.atakmap.android.tfr.plugin.core.screen.Item;
import com.atakmap.android.tfr.plugin.core.screen.LayerRow;
import com.atakmap.android.tfr.plugin.core.screen.Legend;
import com.atakmap.android.tfr.plugin.core.screen.Link;
import com.atakmap.android.tfr.plugin.core.screen.NationalBar;
import com.atakmap.android.tfr.plugin.core.screen.NationalCard;
import com.atakmap.android.tfr.plugin.core.screen.NotamCard;
import com.atakmap.android.tfr.plugin.core.screen.Panel;
import com.atakmap.android.tfr.plugin.core.screen.Screen;
import com.atakmap.android.tfr.plugin.core.screen.SquareRow;
import com.atakmap.android.tfr.plugin.core.screen.Stoplight;
import com.atakmap.android.tfr.plugin.core.screen.Text;
import com.atakmap.android.tfr.plugin.core.screen.TfrRow;
import com.atakmap.android.tfr.plugin.core.screen.Ticks;
import com.atakmap.android.tfr.plugin.core.screen.Tiles;
import com.atakmap.android.tfr.plugin.core.screen.Toggle;
import com.atakmap.android.tfr.plugin.core.screen.Tone;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.SwingConstants;

/**
 * Draws the core's screens with Swing components in the ATAK pane's look:
 * the desktop twin of the plugin's ui/PaneRenderer, item for item (same
 * words, colours, sizes and order; Swing layout instead of Android's). TAK-X
 * panels are Swing, so a TAK-X TFR-TAK reuses it. Knows nothing about TFRs.
 * Swing's event thread only.
 */
public final class SwingRenderer {

    /** Receives taps: what was tapped (for the error message) and the action. */
    public interface Taps {
        void tap(String what, Act act);
    }

    /** Client property naming what a component's tap does (tests read it). */
    public static final String TAP = "tfrtak.tap";

    private final Taps taps;

    public SwingRenderer(Taps taps) {
        this.taps = taps;
    }

    // ---- frame --------------------------------------------------------------

    /** Replaces the national alert bars. */
    public void nationalBar(JPanel into, List<NationalBar> bars) {
        into.removeAll();
        for (NationalBar n : bars) {
            Color c = SwingTheme.of(n.tone);
            Card bar = Card.alert(c);
            bar.setLayout(new BoxLayout(bar, BoxLayout.Y_AXIS));
            bar.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
            JPanel top = row();
            top.add(chip("NATIONAL", c), BorderLayout.WEST);
            JComponent t = wrap(n.title, SwingTheme.sans(15, true), TEXT);
            t.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 0));
            top.add(t, BorderLayout.CENTER);
            bar.add(top);
            JComponent sub = wrap(n.sub, SwingTheme.mono(11), DIM2);
            sub.setBorder(BorderFactory.createEmptyBorder(4, 0, 0, 0));
            bar.add(sub);
            onTap(bar, "national", n.act);
            into.add(spaced(bar, 4));
        }
        into.revalidate();
        into.repaint();
    }

    /** Replaces the components of a page with a screen's. */
    public void content(JPanel into, Screen s) {
        into.removeAll();
        for (Item i : s.items())
            into.add(view(i));
        into.revalidate();
        into.repaint();
    }

    // ---- items --------------------------------------------------------------

    public JComponent view(Item i) {
        JComponent c = viewOf(i);
        c.setAlignmentX(Component.LEFT_ALIGNMENT);
        return c;
    }

    private JComponent viewOf(Item i) {
        if (i instanceof Text)
            return text((Text) i);
        if (i instanceof Tiles)
            return tiles((Tiles) i);
        if (i instanceof BigButtons)
            return bigButtons((BigButtons) i);
        if (i instanceof Toggle)
            return toggle((Toggle) i);
        if (i instanceof Link)
            return link((Link) i);
        if (i instanceof NationalCard)
            return nationalCard((NationalCard) i);
        if (i instanceof AirportRow)
            return airportRow((AirportRow) i);
        if (i instanceof Buttons)
            return buttons((Buttons) i);
        if (i instanceof Choices)
            return choices((Choices) i);
        if (i instanceof TfrRow)
            return tfrRow((TfrRow) i);
        if (i instanceof Stoplight)
            return stoplight((Stoplight) i);
        if (i instanceof HourBars)
            return hourBars((HourBars) i);
        if (i instanceof Ticks)
            return ticks((Ticks) i);
        if (i instanceof Legend)
            return legend((Legend) i);
        if (i instanceof SquareRow)
            return squareRow((SquareRow) i);
        if (i instanceof Panel)
            return panel((Panel) i);
        if (i instanceof LayerRow)
            return layerRow((LayerRow) i);
        if (i instanceof NotamCard)
            return notamCard((NotamCard) i);
        throw new IllegalArgumentException("no view for " + i.getClass().getSimpleName());
    }

    public JComponent text(Text x) {
        java.awt.Font f = x.font == Font.MONO ? SwingTheme.mono(x.size)
                : SwingTheme.sans(x.size, x.font == Font.BOLD);
        JTextArea t = wrap(x.text, SwingTheme.spaced(f, x.letterSpacing), SwingTheme.of(x.tone));
        if (x.selectable)
            selectable(t);
        t.setBorder(BorderFactory.createEmptyBorder(x.padTopDp, 0, x.padBottomDp, 0));
        if (x.act != null)
            onTap(t, "section", x.act);
        return t;
    }

    private JComponent tiles(Tiles x) {
        JPanel row = new JPanel(new GridLayout(1, x.tiles.size(), 4, 0));
        row.setOpaque(false);
        row.setBorder(BorderFactory.createEmptyBorder(6, 0, 0, 0));
        for (Tiles.Tile tile : x.tiles) {
            Card t = Card.panel();
            t.setLayout(new BoxLayout(t, BoxLayout.Y_AXIS));
            t.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
            t.add(left(label(tile.label, SwingTheme.spaced(SwingTheme.sans(10, true), 0.1f), DIM)));
            t.add(left(label(tile.value, SwingTheme.mono(20), SwingTheme.of(tile.tone))));
            t.add(left(label(tile.sub, SwingTheme.mono(10), DIM)));
            row.add(t);
        }
        return row;
    }

    private JComponent bigButtons(BigButtons x) {
        JPanel row = new JPanel(new GridLayout(1, x.buttons.size(), 4, 0));
        row.setOpaque(false);
        row.setBorder(BorderFactory.createEmptyBorder(x.padTopDp, 0, 0, 0));
        for (BigButtons.Big b : x.buttons)
            row.add(bigButton(b));
        return row;
    }

    /** Big home-page button: colour bar, name, status chip, one status line. */
    private JComponent bigButton(BigButtons.Big x) {
        final Color color = SwingTheme.of(x.tone);
        Card b = Card.panel();
        b.setLayout(new BorderLayout());
        b.setMinimumSize(new Dimension(0, 104));
        JComponent bar = new JComponent() {
            private static final long serialVersionUID = 1L;

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = smooth(g);
                g2.setColor(color);
                g2.fillRoundRect(1, 1, getWidth() - 2, getHeight(), 4, 4);
            }
        };
        bar.setPreferredSize(new Dimension(10, 3));
        b.add(bar, BorderLayout.NORTH);
        JPanel in = vbox();
        in.setBorder(BorderFactory.createEmptyBorder(8, 10, 10, 10));
        JPanel top = row();
        top.add(label(x.name, SwingTheme.sans(17, true), TEXT), BorderLayout.CENTER);
        top.add(chip(x.tag, color), BorderLayout.EAST);
        in.add(top);
        JLabel s = label(x.status, SwingTheme.mono(11), DIM2);
        s.setBorder(BorderFactory.createEmptyBorder(28, 0, 0, 0));
        in.add(left(s));
        b.add(in, BorderLayout.CENTER);
        b.setToolTipText(x.name + ": " + x.status);
        b.getAccessibleContext().setAccessibleName(x.name + ": " + x.status);
        onTap(b, "open", x.act);
        return atLeast(b, 104);
    }

    private JComponent toggle(Toggle x) {
        Card row = Card.panel();
        row.setLayout(new BorderLayout(6, 0));
        row.setBorder(BorderFactory.createEmptyBorder(4, 12, 4, 6));
        row.add(label(x.label, SwingTheme.sans(14, true), x.enabled ? TEXT : DIM),
                BorderLayout.CENTER);
        JComponent b = button(Button.of(x.on ? "ON" : "OFF", x.on, x.act).enabled(x.enabled)
                .minWidth(72));
        row.add(b, BorderLayout.EAST);
        row.setMinimumSize(new Dimension(0, 48));
        return spaced(atLeast(row, 48), 4);
    }

    private JComponent link(Link x) {
        Card row = Card.panel();
        row.setLayout(new BorderLayout(6, 0));
        row.setBorder(BorderFactory.createEmptyBorder(4, 12, 4, 12));
        row.add(label(x.label, SwingTheme.sans(14, true), TEXT), BorderLayout.CENTER);
        row.add(label(x.right, SwingTheme.mono(12), DIM2), BorderLayout.EAST);
        onTap(row, "link", x.act);
        return spaced(atLeast(row, 48), 4);
    }

    private JComponent nationalCard(NationalCard x) {
        Color c = SwingTheme.of(x.tone);
        Card card = Card.alert(c);
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        JPanel top = row();
        top.add(chip(x.chip, c), BorderLayout.WEST);
        JComponent t = wrap(x.title, SwingTheme.sans(16, true), TEXT);
        t.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 0));
        top.add(t, BorderLayout.CENTER);
        card.add(top);
        JComponent w = wrap(x.window, SwingTheme.mono(13), TEXT);
        w.setBorder(BorderFactory.createEmptyBorder(6, 0, 6, 0));
        card.add(w);
        Card well = new Card(SwingTheme.WELL, null, 0, false);
        well.setLayout(new BorderLayout());
        well.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        JTextArea body = wrap(x.body, SwingTheme.mono(12), TEXT);
        selectable(body);
        well.add(body, BorderLayout.CENTER);
        well.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.add(well);
        JComponent src = wrap(x.source, SwingTheme.mono(11), DIM2);
        src.setBorder(BorderFactory.createEmptyBorder(6, 0, 0, 0));
        card.add(src);
        return spaced(card, 6);
    }

    private JComponent airportRow(AirportRow x) {
        Color c = SwingTheme.of(x.tone);
        Card row = Card.panel();
        row.setLayout(new BorderLayout(0, 0));
        row.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        JPanel west = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        west.setOpaque(false);
        JLabel id = label(x.airport, SwingTheme.mono(15), TEXT);
        id.setPreferredSize(new Dimension(Math.max(48, id.getPreferredSize().width),
                id.getPreferredSize().height));
        west.add(id);
        west.add(chip(x.tag, c));
        row.add(west, BorderLayout.WEST);
        JPanel mid = vbox();
        mid.setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 6));
        mid.add(wrap(x.what, SwingTheme.sans(13, true), TEXT));
        if (!x.reason.isEmpty())
            mid.add(wrap(x.reason, SwingTheme.mono(11), DIM2));
        row.add(mid, BorderLayout.CENTER);
        row.add(label(x.distance, SwingTheme.mono(12), TEXT), BorderLayout.EAST);
        onTap(row, "airport", x.act);
        return spaced(atLeast(row, 48), 4);
    }

    private JComponent buttons(Buttons x) {
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        bar.setOpaque(false);
        bar.setBorder(BorderFactory.createEmptyBorder(x.padTopDp, 0, 0, 0));
        for (Button b : x.buttons)
            bar.add(button(b));
        return bar;
    }

    private JComponent choices(Choices x) {
        JPanel chips = new JPanel(new GridLayout(1, x.choices.size(), 4, 0));
        chips.setOpaque(false);
        chips.setBorder(BorderFactory.createEmptyBorder(6, 0, 2, 0));
        for (Button b : x.choices)
            chips.add(button(b, 11));
        return chips;
    }

    private JComponent tfrRow(TfrRow x) {
        Card row = new Card(PANEL, SwingTheme.argb(x.edgeArgb), 2, !x.solid);
        row.setLayout(new BorderLayout(6, 0));
        row.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 10));
        JPanel col = vbox();
        col.add(wrap(x.title, SwingTheme.sans(14, true), TEXT));
        col.add(wrap(x.status, SwingTheme.mono(12), SwingTheme.of(x.statusTone)));
        col.add(wrap(x.subtitle, SwingTheme.sans(12, false), DIM2));
        for (String n : x.notes)
            col.add(wrap(n, SwingTheme.sans(12, false), CAUTION));
        row.add(col, BorderLayout.CENTER);
        JPanel right = vbox();
        if (!x.distance.isEmpty()) {
            JLabel d = label(x.distance, SwingTheme.mono(13), TEXT);
            d.setAlignmentX(Component.RIGHT_ALIGNMENT);
            right.add(d);
        }
        if (x.map != null) {
            JComponent m = button(x.map);
            m.setAlignmentX(Component.RIGHT_ALIGNMENT);
            right.add(m);
        }
        row.add(right, BorderLayout.EAST);
        onTap(row, "tfr", x.act);
        return spaced(row, 4);
    }

    private JComponent stoplight(Stoplight x) {
        Color c = SwingTheme.of(x.tone);
        Card card = x.alert ? Card.alert(c) : Card.panel();
        card.setLayout(new BorderLayout(12, 0));
        card.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        JPanel light = vbox();
        for (final Tone lamp : x.lamps) {
            JComponent dot = new JComponent() {
                private static final long serialVersionUID = 1L;

                @Override
                protected void paintComponent(Graphics g) {
                    Graphics2D g2 = smooth(g);
                    int x0 = (getWidth() - 18) / 2;
                    g2.setColor(lamp != null ? SwingTheme.of(lamp) : SwingTheme.UNLIT);
                    g2.fillOval(x0, 0, 18, 18);
                    g2.setColor(lamp != null ? SwingTheme.of(lamp) : BORDER);
                    g2.drawOval(x0, 0, 17, 17);
                }
            };
            dot.setPreferredSize(new Dimension(84, 22));
            dot.setMaximumSize(new Dimension(84, 22));
            dot.setAlignmentX(Component.CENTER_ALIGNMENT);
            light.add(dot);
        }
        JLabel w = label(x.word, SwingTheme.spaced(SwingTheme.sans(14, true), 0.12f), c);
        w.setAlignmentX(Component.CENTER_ALIGNMENT);
        w.setHorizontalAlignment(SwingConstants.CENTER);
        light.add(w);
        card.add(light, BorderLayout.WEST);
        JPanel body = vbox();
        if (x.headline != null) {
            body.add(wrap(x.headline, SwingTheme.sans(16, true), TEXT));
            JComponent sen = wrap(x.sentence, SwingTheme.sans(13, false), TEXT);
            sen.setBorder(BorderFactory.createEmptyBorder(4, 0, 4, 0));
            body.add(sen);
        } else {
            body.add(wrap(x.waiting, SwingTheme.sans(14, true), TEXT));
        }
        body.add(wrap(x.status, SwingTheme.mono(11), SwingTheme.of(x.statusTone)));
        card.add(body, BorderLayout.CENTER);
        return spaced(card, 4);
    }

    private JComponent hourBars(final HourBars x) {
        final Color c = SwingTheme.of(x.tone);
        Card bars = Card.panel();
        bars.setLayout(new BorderLayout());
        bars.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        JComponent plot = new JComponent() {
            private static final long serialVersionUID = 1L;

            @Override
            protected void paintComponent(Graphics g) {
                int n = x.count();
                if (n == 0)
                    return;
                double w = getWidth() / (double) n;
                for (int h = 0; h < n; h++) {
                    boolean on = x.on(h);
                    int bh = on ? 24 : 2;
                    g.setColor(on ? c : BORDER);
                    int x0 = (int) Math.round(h * w) + 1;
                    int x1 = (int) Math.round((h + 1) * w) - 1;
                    g.fillRect(x0, getHeight() - bh, Math.max(1, x1 - x0), bh);
                }
            }
        };
        plot.setPreferredSize(new Dimension(100, 24));
        bars.add(plot, BorderLayout.CENTER);
        return spaced(atLeast(bars, 36), 2);
    }

    private JComponent ticks(Ticks x) {
        JPanel ticks = new JPanel(new GridLayout(1, x.labels.size()));
        ticks.setOpaque(false);
        ticks.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 8));
        for (String tk : x.labels)
            ticks.add(label(tk, SwingTheme.mono(10), DIM));
        return ticks;
    }

    private JComponent legend(Legend x) {
        JPanel legend = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        legend.setOpaque(false);
        legend.setBorder(BorderFactory.createEmptyBorder(2, 2, 4, 0));
        for (Legend.Entry e : x.entries()) {
            final Color sw = SwingTheme.of(e.tone);
            JComponent box = new JComponent() {
                private static final long serialVersionUID = 1L;

                @Override
                protected void paintComponent(Graphics g) {
                    g.setColor(sw);
                    g.fillRect(0, (getHeight() - 12) / 2, 12, 12);
                }
            };
            box.setPreferredSize(new Dimension(17, 14));
            legend.add(box);
            JLabel t = label(e.label, SwingTheme.sans(11, false), DIM2);
            t.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 12));
            legend.add(t);
        }
        return legend;
    }

    private JComponent squareRow(SquareRow x) {
        Card row = Card.panel();
        row.setLayout(new BorderLayout(10, 0));
        row.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));
        JPanel w = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        w.setOpaque(false);
        w.add(chip(x.chip, SwingTheme.of(x.tone)));
        row.add(w, BorderLayout.WEST);
        row.add(wrap(x.text, SwingTheme.mono(12), TEXT), BorderLayout.CENTER);
        onTap(row, "square", x.act);
        return spaced(atLeast(row, 44), 4);
    }

    private JComponent panel(Panel x) {
        Card p = Card.panel();
        p.setLayout(new BorderLayout());
        p.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        p.add(wrap(x.text, SwingTheme.sans(13, false), DIM2), BorderLayout.CENTER);
        return spaced(p, 4);
    }

    private JComponent layerRow(LayerRow x) {
        final Color fill = SwingTheme.argb(x.fillArgb), stroke = SwingTheme.argb(x.strokeArgb);
        Card row = Card.panel();
        row.setLayout(new BorderLayout(10, 0));
        row.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 6));
        JComponent sw = new JComponent() {
            private static final long serialVersionUID = 1L;

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = smooth(g);
                int y = (getHeight() - 14) / 2;
                g2.setColor(fill);
                g2.fillRoundRect(0, y, 14, 14, 4, 4);
                g2.setColor(stroke);
                g2.setStroke(new BasicStroke(2f));
                g2.drawRoundRect(1, y + 1, 12, 12, 4, 4);
            }
        };
        sw.setPreferredSize(new Dimension(14, 14));
        row.add(sw, BorderLayout.WEST);
        JPanel col = vbox();
        col.add(wrap(x.title, SwingTheme.sans(14, true), TEXT));
        col.add(wrap(x.sub, SwingTheme.mono(11), SwingTheme.of(x.subTone)));
        row.add(col, BorderLayout.CENTER);
        JPanel east = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        east.setOpaque(false);
        east.add(button(x.button));
        row.add(east, BorderLayout.EAST);
        if (x.act != null)
            onTap(row, "layer", x.act);
        return spaced(atLeast(row, 52), 4);
    }

    private JComponent notamCard(NotamCard x) {
        Card card = Card.panel();
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        card.add(wrap(x.text, SwingTheme.sans(14, false), TEXT));
        JComponent how = wrap(x.how, SwingTheme.sans(13, false), DIM2);
        how.setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));
        card.add(how);
        return card;
    }

    // ---- helpers ------------------------------------------------------------

    /** Button in the house style: outlined, or inverted when selected. */
    public JComponent button(Button x) {
        return button(x, 13);
    }

    private JComponent button(Button x, float size) {
        Card b = x.selected ? new Card(TEXT, null, 0, false) : Card.panel();
        b.setLayout(new BorderLayout());
        JLabel l = label(x.label, SwingTheme.spaced(SwingTheme.sans(size, true), 0.06f),
                x.selected ? SwingTheme.BG : TEXT);
        l.setHorizontalAlignment(SwingConstants.CENTER);
        l.setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 12));
        b.add(l, BorderLayout.CENTER);
        Dimension d = l.getPreferredSize();
        b.setPreferredSize(new Dimension(Math.max(d.width, x.minWidthDp), Math.max(44, d.height)));
        b.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 0));
        if (x.description != null) {
            b.setToolTipText(x.description);
            b.getAccessibleContext().setAccessibleName(x.description);
        }
        if (!x.enabled) {
            b.setEnabled(false);
            l.setForeground(dimmed(l.getForeground()));
            b.dim();
        }
        onTap(b, "button", x.act);
        JPanel slot = new JPanel(new BorderLayout());
        slot.setOpaque(false);
        slot.setBorder(BorderFactory.createEmptyBorder(2, 0, 2, 6));
        slot.add(b, BorderLayout.CENTER);
        return slot;
    }

    /** The header's square glyph buttons (back, refresh). */
    public JComponent squareButton(String glyph, String description) {
        Card b = Card.panel();
        b.setLayout(new BorderLayout());
        JLabel l = label(glyph, SwingTheme.sans(20, true), TEXT);
        l.setHorizontalAlignment(SwingConstants.CENTER);
        b.add(l, BorderLayout.CENTER);
        Dimension d = new Dimension(44, 44);
        b.setPreferredSize(d);
        b.setMinimumSize(d);
        b.setMaximumSize(d);
        b.setToolTipText(description);
        b.getAccessibleContext().setAccessibleName(description);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return b;
    }

    private JComponent chip(String text, final Color color) {
        Card c = new Card(color, null, 0, false);
        c.setLayout(new BorderLayout());
        c.setRadius(2);
        JLabel l = label(text, SwingTheme.sans(10, true), SwingTheme.BG);
        l.setBorder(BorderFactory.createEmptyBorder(2, 5, 2, 5));
        c.add(l, BorderLayout.CENTER);
        JPanel slot = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        slot.setOpaque(false);
        slot.add(c);
        return slot;
    }

    private static Color dimmed(Color c) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), 102);
    }

    /** Wrapping, non-editable text sized to the pane's width. */
    public static JTextArea wrap(String s, java.awt.Font f, Color color) {
        JTextArea t = new JTextArea(s);
        t.setFont(f);
        t.setForeground(color);
        t.setOpaque(false);
        t.setEditable(false);
        t.setLineWrap(true);
        t.setWrapStyleWord(true);
        t.setFocusable(false);
        t.setCaret(new StillCaret());
        t.setHighlighter(null);
        t.setBorder(BorderFactory.createEmptyBorder());
        t.setAlignmentX(Component.LEFT_ALIGNMENT);
        return t;
    }

    /**
     * A caret that never scrolls the pane: Swing's own brings each text's
     * caret into view as it is laid out, which scrolled the pane down to
     * the footer's first line whenever the page grew.
     */
    private static final class StillCaret extends javax.swing.text.DefaultCaret {
        private static final long serialVersionUID = 1L;

        StillCaret() {
            setUpdatePolicy(NEVER_UPDATE);
        }

        @Override
        protected void adjustVisibility(java.awt.Rectangle r) {
            // the pane scrolls only when the reader scrolls it
        }
    }

    private static void selectable(JTextArea t) {
        t.setFocusable(true);
        t.setHighlighter(new javax.swing.text.DefaultHighlighter());
        t.setSelectionColor(BORDER);
        t.setSelectedTextColor(TEXT);
        t.setCaretColor(TEXT);
    }

    private static JLabel label(String s, java.awt.Font f, Color color) {
        JLabel l = new JLabel(s);
        l.setFont(f);
        l.setForeground(color);
        return l;
    }

    private static JComponent left(JComponent c) {
        c.setAlignmentX(Component.LEFT_ALIGNMENT);
        return c;
    }

    private static JPanel vbox() {
        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setOpaque(false);
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        return p;
    }

    private static JPanel row() {
        JPanel p = new JPanel(new BorderLayout());
        p.setOpaque(false);
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        return p;
    }

    /** Bottom margin below a block, as the Android views' layout margin. */
    private static JComponent spaced(JComponent c, int bottom) {
        JPanel p = new JPanel(new BorderLayout());
        p.setOpaque(false);
        p.setBorder(BorderFactory.createEmptyBorder(0, 0, bottom, 0));
        p.add(c, BorderLayout.CENTER);
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        if (c.getClientProperty(TAP) != null)
            p.putClientProperty("tfrtak.inner", c);
        return p;
    }

    private static JComponent atLeast(final JComponent c, final int height) {
        c.setMinimumSize(new Dimension(0, height));
        JPanel p = new JPanel(new BorderLayout()) {
            private static final long serialVersionUID = 1L;

            @Override
            public Dimension getPreferredSize() {
                Dimension d = super.getPreferredSize();
                return new Dimension(d.width, Math.max(d.height, height));
            }
        };
        p.setOpaque(false);
        p.add(c, BorderLayout.CENTER);
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        if (c.getClientProperty(TAP) != null)
            p.putClientProperty("tfrtak.inner", c);
        return p;
    }

    /**
     * Makes c and everything inside it (except parts with their own tap,
     * such as a row's map button) hand act to the listener.
     */
    private void onTap(final JComponent c, final String what, final Act act) {
        c.putClientProperty(TAP, act);
        c.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        final MouseAdapter m = new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getButton() == MouseEvent.BUTTON1 && c.isEnabled())
                    taps.tap(what, act);
            }
        };
        install(c, m, true);
    }

    private static void install(Component c, MouseAdapter m, boolean root) {
        if (!root && c instanceof JComponent && ((JComponent) c).getClientProperty(TAP) != null)
            return;
        c.addMouseListener(m);
        if (c instanceof java.awt.Container)
            for (Component k : ((java.awt.Container) c).getComponents())
                install(k, m, false);
    }

    static Graphics2D smooth(Graphics g) {
        Graphics2D g2 = (Graphics2D) g;
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        return g2;
    }

    /** A rounded panel: fill, border (solid or dashed), 4 px corners. */
    static final class Card extends JPanel {
        private static final long serialVersionUID = 1L;
        private final Color fill, stroke;
        private final float strokeW;
        private final boolean dashed;
        private int radius = 4;
        private boolean dim;

        Card(Color fill, Color stroke, float strokeW, boolean dashed) {
            this.fill = fill;
            this.stroke = stroke;
            this.strokeW = strokeW;
            this.dashed = dashed;
            setOpaque(false);
            setAlignmentX(Component.LEFT_ALIGNMENT);
        }

        static Card panel() {
            return new Card(PANEL, BORDER, 1, false);
        }

        static Card alert(Color c) {
            return new Card(SwingTheme.alertFill(c), c, 2, false);
        }

        void setRadius(int r) {
            radius = r;
        }

        void dim() {
            dim = true;
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) smooth(g).create();
            if (dim)
                g2.setComposite(java.awt.AlphaComposite.getInstance(
                        java.awt.AlphaComposite.SRC_OVER, 0.4f));
            int w = getWidth(), h = getHeight();
            int r = radius * 2;
            if (fill != null) {
                g2.setColor(fill);
                g2.fillRoundRect(0, 0, w, h, r, r);
            }
            if (stroke != null && strokeW > 0) {
                Stroke s = dashed ? SwingTheme.dashed(strokeW) : new BasicStroke(strokeW);
                g2.setStroke(s);
                g2.setColor(stroke);
                float o = strokeW / 2f;
                g2.draw(new java.awt.geom.RoundRectangle2D.Float(o, o, w - strokeW, h - strokeW,
                        r, r));
            }
            g2.dispose();
        }
    }
}
