package com.atakmap.android.tfr.plugin.golden;

import com.atakmap.android.tfr.plugin.core.screen.AirportRow;
import com.atakmap.android.tfr.plugin.core.screen.BigButtons;
import com.atakmap.android.tfr.plugin.core.screen.Button;
import com.atakmap.android.tfr.plugin.core.screen.Buttons;
import com.atakmap.android.tfr.plugin.core.screen.Choices;
import com.atakmap.android.tfr.plugin.core.screen.Header;
import com.atakmap.android.tfr.plugin.core.screen.HourBars;
import com.atakmap.android.tfr.plugin.core.screen.Item;
import com.atakmap.android.tfr.plugin.core.screen.LayerRow;
import com.atakmap.android.tfr.plugin.core.screen.Legend;
import com.atakmap.android.tfr.plugin.core.screen.Link;
import com.atakmap.android.tfr.plugin.core.screen.NationalBar;
import com.atakmap.android.tfr.plugin.core.screen.NationalCard;
import com.atakmap.android.tfr.plugin.core.screen.NotamCard;
import com.atakmap.android.tfr.plugin.core.screen.Panel;
import com.atakmap.android.tfr.plugin.core.screen.SquareRow;
import com.atakmap.android.tfr.plugin.core.screen.Stoplight;
import com.atakmap.android.tfr.plugin.core.screen.Text;
import com.atakmap.android.tfr.plugin.core.screen.TfrRow;
import com.atakmap.android.tfr.plugin.core.screen.Ticks;
import com.atakmap.android.tfr.plugin.core.screen.Tiles;
import com.atakmap.android.tfr.plugin.core.screen.Toggle;
import com.atakmap.android.tfr.plugin.core.screen.Tone;

import java.util.Locale;

/** Writes the core's screen items as text, one line per item (or part). */
final class ModelDump {

    private ModelDump() {
    }

    static String q(String s) {
        return s == null ? "null" : ViewDump.quote(s);
    }

    static String header(Header h) {
        return "header " + (h.back ? "back " : "") + q(h.title) + " " + q(h.status) + " "
                + h.statusTone;
    }

    static String national(NationalBar n) {
        return "national " + q(n.title) + " " + n.tone + " " + q(n.sub) + " -> " + n.act;
    }

    static String button(Button b) {
        return "button " + q(b.label) + (b.selected ? " selected" : "")
                + (b.enabled ? "" : " disabled")
                + (b.minWidthDp != 0 ? " min=" + b.minWidthDp : "")
                + (b.description != null ? " desc=" + q(b.description) : "") + " -> " + b.act;
    }

    static void item(StringBuilder b, Item i) {
        if (i instanceof Text) {
            Text t = (Text) i;
            b.append("text ").append(q(t.text)).append(' ').append(ViewDump.num(t.size))
                    .append(' ').append(t.tone).append(' ').append(t.font);
            if (t.letterSpacing != 0f)
                b.append(" ls=").append(ViewDump.num(t.letterSpacing));
            if (t.padTopDp != 0 || t.padBottomDp != 0)
                b.append(" pad=").append(t.padTopDp).append(',').append(t.padBottomDp);
            if (t.selectable)
                b.append(" selectable");
            if (t.act != null)
                b.append(" -> ").append(t.act);
            b.append('\n');
        } else if (i instanceof Tiles) {
            b.append("tiles\n");
            for (Tiles.Tile t : ((Tiles) i).tiles)
                b.append("  tile ").append(q(t.label)).append(' ').append(q(t.value))
                        .append(' ').append(q(t.sub)).append(' ').append(t.tone).append('\n');
        } else if (i instanceof BigButtons) {
            BigButtons x = (BigButtons) i;
            b.append("big-buttons pad=").append(x.padTopDp).append('\n');
            for (BigButtons.Big g : x.buttons)
                b.append("  big ").append(q(g.name)).append(' ').append(q(g.status))
                        .append(' ').append(q(g.tag)).append(' ').append(g.tone)
                        .append(" -> ").append(g.act).append('\n');
        } else if (i instanceof Toggle) {
            Toggle t = (Toggle) i;
            b.append("toggle ").append(q(t.label)).append(t.on ? " on" : " off")
                    .append(t.enabled ? "" : " disabled").append(" -> ").append(t.act)
                    .append('\n');
        } else if (i instanceof Link) {
            Link l = (Link) i;
            b.append("link ").append(q(l.label)).append(' ').append(q(l.right)).append(" -> ")
                    .append(l.act).append('\n');
        } else if (i instanceof NationalCard) {
            NationalCard c = (NationalCard) i;
            b.append("national-card ").append(q(c.chip)).append(' ').append(c.tone).append(' ')
                    .append(q(c.title)).append("\n  window ").append(q(c.window))
                    .append("\n  body ").append(q(c.body)).append("\n  source ")
                    .append(q(c.source)).append('\n');
        } else if (i instanceof AirportRow) {
            AirportRow r = (AirportRow) i;
            b.append("airport ").append(q(r.airport)).append(' ').append(q(r.tag)).append(' ')
                    .append(r.tone).append(' ').append(q(r.what)).append(' ')
                    .append(q(r.reason)).append(' ').append(q(r.distance)).append(" -> ")
                    .append(r.act).append('\n');
        } else if (i instanceof Buttons) {
            Buttons x = (Buttons) i;
            b.append("buttons pad=").append(x.padTopDp).append('\n');
            for (Button bt : x.buttons)
                b.append("  ").append(button(bt)).append('\n');
        } else if (i instanceof Choices) {
            b.append("choices\n");
            for (Button bt : ((Choices) i).choices)
                b.append("  ").append(button(bt)).append('\n');
        } else if (i instanceof TfrRow) {
            TfrRow r = (TfrRow) i;
            b.append("tfr ").append(q(r.title)).append(' ').append(q(r.status)).append(' ')
                    .append(r.statusTone).append(' ').append(q(r.subtitle)).append(' ')
                    .append(q(r.distance)).append(' ').append(ViewDump.argb(r.edgeArgb))
                    .append(r.solid ? " solid" : " dashed").append(" -> ").append(r.act)
                    .append('\n');
            for (String n : r.notes)
                b.append("  note ").append(q(n)).append('\n');
            if (r.map != null)
                b.append("  ").append(button(r.map)).append('\n');
        } else if (i instanceof Stoplight) {
            Stoplight s = (Stoplight) i;
            b.append("stoplight lamps=");
            for (Tone t : s.lamps)
                b.append(t == null ? "-" : t.name()).append(',');
            b.append(' ').append(q(s.word)).append(' ').append(s.tone)
                    .append(s.alert ? " alert" : " panel").append('\n');
            if (s.headline != null)
                b.append("  headline ").append(q(s.headline)).append("\n  sentence ")
                        .append(q(s.sentence)).append('\n');
            if (s.waiting != null)
                b.append("  waiting ").append(q(s.waiting)).append('\n');
            b.append("  status ").append(q(s.status)).append(' ').append(s.statusTone)
                    .append('\n');
        } else if (i instanceof HourBars) {
            HourBars h = (HourBars) i;
            b.append("hours ").append(h.tone).append(' ');
            for (int k = 0; k < h.count(); k++)
                b.append(h.on(k) ? '#' : '.');
            b.append('\n');
        } else if (i instanceof Ticks) {
            b.append("ticks ").append(((Ticks) i).labels).append('\n');
        } else if (i instanceof Legend) {
            b.append("legend");
            for (Legend.Entry e : ((Legend) i).entries())
                b.append(' ').append(e.tone).append(' ').append(q(e.label));
            b.append('\n');
        } else if (i instanceof SquareRow) {
            SquareRow r = (SquareRow) i;
            b.append("square ").append(q(r.chip)).append(' ').append(r.tone).append(' ')
                    .append(q(r.text)).append(" -> ").append(r.act).append('\n');
        } else if (i instanceof Panel) {
            b.append("panel ").append(q(((Panel) i).text)).append('\n');
        } else if (i instanceof LayerRow) {
            LayerRow r = (LayerRow) i;
            b.append(String.format(Locale.US, "layer fill=%s stroke=%s ",
                    ViewDump.argb(r.fillArgb), ViewDump.argb(r.strokeArgb)))
                    .append(q(r.title)).append(' ').append(q(r.sub)).append(' ')
                    .append(r.subTone).append(r.act == null ? "" : " tap=" + r.act)
                    .append("\n  ").append(button(r.button)).append('\n');
        } else if (i instanceof NotamCard) {
            NotamCard c = (NotamCard) i;
            b.append("notam-card ").append(q(c.text)).append("\n  how ").append(q(c.how))
                    .append('\n');
        } else {
            throw new AssertionError("no dump for " + i.getClass().getSimpleName());
        }
    }

    /** The first words of an item, for the tap list. */
    static String first(Item i) {
        StringBuilder b = new StringBuilder();
        item(b, i);
        String s = b.toString();
        int nl = s.indexOf('\n');
        return nl < 0 ? s : s.substring(0, nl);
    }
}
