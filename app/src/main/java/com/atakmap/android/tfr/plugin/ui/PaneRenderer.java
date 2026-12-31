package com.atakmap.android.tfr.plugin.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.atakmap.android.tfr.plugin.core.screen.Act;
import com.atakmap.android.tfr.plugin.core.screen.AirportRow;
import com.atakmap.android.tfr.plugin.core.screen.BigButtons;
import com.atakmap.android.tfr.plugin.core.screen.Button;
import com.atakmap.android.tfr.plugin.core.screen.Buttons;
import com.atakmap.android.tfr.plugin.core.screen.Choices;
import com.atakmap.android.tfr.plugin.core.screen.Font;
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
import com.atakmap.android.tfr.plugin.core.screen.Screen;
import com.atakmap.android.tfr.plugin.core.screen.SquareRow;
import com.atakmap.android.tfr.plugin.core.screen.Stoplight;
import com.atakmap.android.tfr.plugin.core.screen.Text;
import com.atakmap.android.tfr.plugin.core.screen.TfrRow;
import com.atakmap.android.tfr.plugin.core.screen.Ticks;
import com.atakmap.android.tfr.plugin.core.screen.Tiles;
import com.atakmap.android.tfr.plugin.core.screen.Toggle;
import com.atakmap.android.tfr.plugin.core.screen.Tone;

import java.util.List;

/**
 * Draws the core's screens with Android views in the S2 instrument-panel
 * look ({@link Theme}): the same views, sizes and spacing as 1.2's pane.
 * Knows nothing about TFRs: every word and colour comes from the screen.
 * A tap is handed back as the item's {@link Act}, named for the display
 * error message after the kind of view tapped. Main thread only.
 */
final class PaneRenderer {

    /** Receives taps: what was tapped (for the error message) and the action. */
    interface Taps {
        void tap(String what, Act act);
    }

    private final Context ctx;
    private final Taps taps;

    PaneRenderer(Context ctx, Taps taps) {
        this.ctx = ctx;
        this.taps = taps;
    }

    // ---- frame ------------------------------------------------------------

    void header(Header h, TextView back, TextView title, TextView status) {
        back.setVisibility(h.back ? View.VISIBLE : View.GONE);
        title.setText(h.title);
        status.setText(h.status);
        status.setTextColor(Theme.of(h.statusTone));
    }

    void nationalBar(LinearLayout into, List<NationalBar> bars) {
        into.removeAllViews();
        for (final NationalBar n : bars) {
            int c = Theme.of(n.tone);
            LinearLayout bar = vbox();
            bar.setPadding(dp(12), dp(10), dp(12), dp(10));
            bar.setBackground(Theme.alert(c, dp(4), dp(1)));
            LinearLayout top = new LinearLayout(ctx);
            top.setGravity(Gravity.CENTER_VERTICAL);
            top.addView(chip("NATIONAL", c));
            TextView t = text(n.title, 15, Theme.TEXT, true);
            t.setPadding(dp(8), 0, 0, 0);
            top.addView(t, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            bar.addView(top);
            TextView sub = mono(n.sub, 11, Theme.DIM2);
            sub.setPadding(0, dp(4), 0, 0);
            bar.addView(sub);
            onTap(bar, "national", n.act);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, 0, dp(4));
            into.addView(bar, lp);
        }
    }

    /** Replaces the views of a page with a screen's. */
    void content(LinearLayout into, Screen s) {
        into.removeAllViews();
        for (Item i : s.items())
            into.addView(view(i));
    }

    // ---- items ------------------------------------------------------------

    View view(Item i) {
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

    TextView text(Text x) {
        TextView t = x.font == Font.MONO ? mono(x.text, x.size, Theme.of(x.tone))
                : text(x.text, x.size, Theme.of(x.tone), x.font == Font.BOLD);
        if (x.letterSpacing != 0f)
            t.setLetterSpacing(x.letterSpacing);
        if (x.selectable)
            t.setTextIsSelectable(true);
        t.setPadding(0, dp(x.padTopDp), 0, dp(x.padBottomDp));
        if (x.act != null)
            onTap(t, "section", x.act);
        return t;
    }

    private View tiles(Tiles x) {
        LinearLayout row = new LinearLayout(ctx);
        row.setPadding(0, dp(6), 0, 0);
        for (int k = 0; k < x.tiles.size(); k++) {
            Tiles.Tile tile = x.tiles.get(k);
            LinearLayout t = vbox();
            t.setBackground(Theme.panel(Theme.BORDER, dp(4), dp(1), 0));
            t.setPadding(dp(8), dp(8), dp(8), dp(8));
            TextView l = text(tile.label, 10, Theme.DIM, true);
            l.setLetterSpacing(0.1f);
            t.addView(l);
            t.addView(mono(tile.value, 20, Theme.of(tile.tone)));
            TextView s = mono(tile.sub, 10, Theme.DIM);
            s.setSingleLine(true);
            t.addView(s);
            row.addView(t, k < x.tiles.size() - 1 ? weight() : lastWeight());
        }
        return row;
    }

    private View bigButtons(BigButtons x) {
        LinearLayout row = new LinearLayout(ctx);
        if (x.padTopDp != 0)
            row.setPadding(0, dp(x.padTopDp), 0, 0);
        for (int k = 0; k < x.buttons.size(); k++)
            row.addView(bigButton(x.buttons.get(k)),
                    k < x.buttons.size() - 1 ? weight() : lastWeight());
        return row;
    }

    /** Big home-page button: colour bar, name, status chip, one status line. */
    private View bigButton(BigButtons.Big x) {
        int color = Theme.of(x.tone);
        LinearLayout b = vbox();
        b.setBackground(Theme.panel(Theme.BORDER, dp(4), dp(1), 0));
        b.setMinimumHeight(dp(104));
        View bar = new View(ctx);
        bar.setBackground(Theme.fill(color, dp(2)));
        b.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(3)));
        LinearLayout in = vbox();
        in.setPadding(dp(10), dp(8), dp(10), dp(10));
        LinearLayout top = new LinearLayout(ctx);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(text(x.name, 17, Theme.TEXT, true),
                new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(chip(x.tag, color));
        in.addView(top);
        TextView s = mono(x.status, 11, Theme.DIM2);
        s.setSingleLine(true);
        s.setEllipsize(TextUtils.TruncateAt.END);
        s.setPadding(0, dp(28), 0, 0);
        in.addView(s);
        b.addView(in);
        b.setClickable(true);
        b.setContentDescription(x.name + ": " + x.status);
        onTap(b, "open", x.act);
        return b;
    }

    private View toggle(Toggle x) {
        LinearLayout row = new LinearLayout(ctx);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Theme.panel(Theme.BORDER, dp(4), dp(1), 0));
        row.setPadding(dp(12), dp(4), dp(6), dp(4));
        row.setMinimumHeight(dp(48));
        TextView l = text(x.label, 14, x.enabled ? Theme.TEXT : Theme.DIM, true);
        row.addView(l, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView b = button(Button.of(x.on ? "ON" : "OFF", x.on, x.act));
        b.setEnabled(x.enabled);
        b.setAlpha(x.enabled ? 1f : 0.4f);
        b.setMinWidth(dp(72));
        row.addView(b);
        return spaced(row, 4);
    }

    private View link(Link x) {
        LinearLayout row = new LinearLayout(ctx);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Theme.panel(Theme.BORDER, dp(4), dp(1), 0));
        row.setPadding(dp(12), dp(4), dp(12), dp(4));
        row.setMinimumHeight(dp(48));
        row.addView(text(x.label, 14, Theme.TEXT, true),
                new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(mono(x.right, 12, Theme.DIM2));
        row.setClickable(true);
        onTap(row, "link", x.act);
        return spaced(row, 4);
    }

    private View nationalCard(NationalCard x) {
        int c = Theme.of(x.tone);
        LinearLayout card = vbox();
        card.setBackground(Theme.alert(c, dp(4), dp(1)));
        card.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout top = new LinearLayout(ctx);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(chip(x.chip, c));
        TextView t = text(x.title, 16, Theme.TEXT, true);
        t.setPadding(dp(8), 0, 0, 0);
        top.addView(t, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(top);
        TextView w = mono(x.window, 13, Theme.TEXT);
        w.setPadding(0, dp(6), 0, dp(6));
        card.addView(w);
        TextView body = mono(x.body, 12, Theme.TEXT);
        body.setTextIsSelectable(true);
        body.setBackground(Theme.fill(0xFF0C0E10, dp(4)));
        body.setPadding(dp(8), dp(8), dp(8), dp(8));
        card.addView(body);
        TextView src = mono(x.source, 11, Theme.DIM2);
        src.setPadding(0, dp(6), 0, 0);
        card.addView(src);
        return spaced(card, 6);
    }

    private View airportRow(AirportRow x) {
        int c = Theme.of(x.tone);
        LinearLayout row = new LinearLayout(ctx);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Theme.panel(Theme.BORDER, dp(4), dp(1), 0));
        row.setPadding(dp(10), dp(8), dp(10), dp(8));
        row.setMinimumHeight(dp(48));
        TextView id = mono(x.airport, 15, Theme.TEXT);
        id.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        id.setMinWidth(dp(48));
        row.addView(id);
        row.addView(chip(x.tag, c));
        LinearLayout mid = vbox();
        mid.setPadding(dp(10), 0, dp(6), 0);
        mid.addView(text(x.what, 13, Theme.TEXT, true));
        if (!x.reason.isEmpty())
            mid.addView(mono(x.reason, 11, Theme.DIM2));
        row.addView(mid, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(mono(x.distance, 12, Theme.TEXT));
        onTap(row, "airport", x.act);
        return spaced(row, 4);
    }

    private View buttons(Buttons x) {
        LinearLayout bar = new LinearLayout(ctx);
        if (x.padTopDp != 0)
            bar.setPadding(0, dp(x.padTopDp), 0, 0);
        for (Button b : x.buttons)
            bar.addView(button(b));
        return bar;
    }

    private View choices(Choices x) {
        LinearLayout chips = new LinearLayout(ctx);
        chips.setPadding(0, dp(6), 0, dp(2));
        for (Button b : x.choices) {
            TextView t = button(b);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            chips.addView(t, weight());
        }
        return chips;
    }

    private View tfrRow(TfrRow x) {
        LinearLayout row = new LinearLayout(ctx);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Theme.leftEdge(x.edgeArgb, x.solid, dp(4), dp(4)));
        row.setPadding(dp(12), dp(8), dp(10), dp(8));
        LinearLayout col = vbox();
        col.addView(text(x.title, 14, Theme.TEXT, true));
        col.addView(mono(x.status, 12, Theme.of(x.statusTone)));
        col.addView(text(x.subtitle, 12, Theme.DIM2, false));
        for (String n : x.notes)
            col.addView(text(n, 12, Theme.CAUTION, false));
        row.addView(col, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout right = vbox();
        right.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        if (!x.distance.isEmpty())
            right.addView(mono(x.distance, 13, Theme.TEXT));
        if (x.map != null)
            right.addView(button(x.map));
        row.addView(right);
        onTap(row, "tfr", x.act);
        return spaced(row, 4);
    }

    private View stoplight(Stoplight x) {
        int c = Theme.of(x.tone);
        LinearLayout card = new LinearLayout(ctx);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(x.alert ? Theme.alert(c, dp(4), dp(1))
                : Theme.panel(Theme.BORDER, dp(4), dp(1), 0));
        card.setPadding(dp(12), dp(12), dp(12), dp(12));
        LinearLayout light = vbox();
        light.setGravity(Gravity.CENTER_HORIZONTAL);
        light.setMinimumWidth(dp(84));
        for (Tone lamp : x.lamps) {
            View dot = new View(ctx);
            GradientDrawable d = new GradientDrawable();
            d.setShape(GradientDrawable.OVAL);
            d.setColor(lamp != null ? Theme.of(lamp) : Theme.UNLIT);
            d.setStroke(dp(1), lamp != null ? Theme.of(lamp) : Theme.BORDER);
            dot.setBackground(d);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(18),
                    dp(18));
            lp.setMargins(0, 0, 0, dp(4));
            light.addView(dot, lp);
        }
        TextView w = text(x.word, 14, c, true);
        w.setLetterSpacing(0.12f);
        light.addView(w);
        card.addView(light);
        LinearLayout body = vbox();
        body.setPadding(dp(12), 0, 0, 0);
        if (x.headline != null) {
            body.addView(text(x.headline, 16, Theme.TEXT, true));
            TextView sen = text(x.sentence, 13, Theme.TEXT, false);
            sen.setPadding(0, dp(4), 0, dp(4));
            body.addView(sen);
        } else {
            body.addView(text(x.waiting, 14, Theme.TEXT, true));
        }
        body.addView(mono(x.status, 11, Theme.of(x.statusTone)));
        card.addView(body, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return spaced(card, 4);
    }

    private View hourBars(HourBars x) {
        int c = Theme.of(x.tone);
        LinearLayout bars = new LinearLayout(ctx);
        bars.setGravity(Gravity.BOTTOM);
        bars.setBackground(Theme.panel(Theme.BORDER, dp(4), dp(1), 0));
        bars.setPadding(dp(8), dp(6), dp(8), dp(6));
        for (int h = 0; h < x.count(); h++) {
            boolean on = x.on(h);
            View bar = new View(ctx);
            bar.setBackgroundColor(on ? c : Theme.BORDER);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                    dp(on ? 24 : 2), 1f);
            lp.setMargins(dp(1), 0, dp(1), 0);
            bars.addView(bar, lp);
        }
        bars.setMinimumHeight(dp(36));
        return spaced(bars, 2);
    }

    private View ticks(Ticks x) {
        LinearLayout ticks = new LinearLayout(ctx);
        ticks.setPadding(dp(8), 0, dp(8), 0);
        for (String tk : x.labels)
            ticks.addView(mono(tk, 10, Theme.DIM), new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return ticks;
    }

    private View legend(Legend x) {
        LinearLayout legend = new LinearLayout(ctx);
        legend.setGravity(Gravity.CENTER_VERTICAL);
        legend.setPadding(dp(2), dp(2), 0, dp(4));
        for (Legend.Entry e : x.entries()) {
            View sw = new View(ctx);
            sw.setBackgroundColor(Theme.of(e.tone));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(12),
                    dp(12));
            lp.setMargins(0, 0, dp(5), 0);
            legend.addView(sw, lp);
            TextView t = text(e.label, 11, Theme.DIM2, false);
            t.setPadding(0, 0, dp(12), 0);
            legend.addView(t);
        }
        return legend;
    }

    private View squareRow(SquareRow x) {
        LinearLayout row = new LinearLayout(ctx);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Theme.panel(Theme.BORDER, dp(4), dp(1), 0));
        row.setPadding(dp(10), dp(6), dp(10), dp(6));
        row.setMinimumHeight(dp(44));
        row.addView(chip(x.chip, Theme.of(x.tone)));
        TextView t = mono(x.text, 12, Theme.TEXT);
        t.setPadding(dp(10), 0, 0, 0);
        row.addView(t, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.setClickable(true);
        onTap(row, "square", x.act);
        return spaced(row, 4);
    }

    private View panel(Panel x) {
        TextView planned = text(x.text, 13, Theme.DIM2, false);
        planned.setBackground(Theme.panel(Theme.BORDER, dp(4), dp(1), 0));
        planned.setPadding(dp(12), dp(10), dp(12), dp(10));
        return spaced(planned, 4);
    }

    private View layerRow(LayerRow x) {
        LinearLayout row = new LinearLayout(ctx);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Theme.panel(Theme.BORDER, dp(4), dp(1), 0));
        row.setPadding(dp(10), dp(6), dp(6), dp(6));
        row.setMinimumHeight(dp(52));
        View sw = new View(ctx);
        GradientDrawable d = new GradientDrawable();
        d.setColor(x.fillArgb);
        d.setStroke(dp(2), x.strokeArgb);
        d.setCornerRadius(dp(2));
        sw.setBackground(d);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(dp(14),
                dp(14));
        slp.setMargins(0, 0, dp(10), 0);
        row.addView(sw, slp);
        LinearLayout col = vbox();
        col.addView(text(x.title, 14, Theme.TEXT, true));
        col.addView(mono(x.sub, 11, Theme.of(x.subTone)));
        row.addView(col, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(button(x.button));
        if (x.act != null) {
            row.setClickable(true);
            onTap(row, "layer", x.act);
        }
        return spaced(row, 4);
    }

    private View notamCard(NotamCard x) {
        LinearLayout card = vbox();
        card.setBackground(Theme.panel(Theme.BORDER, dp(4), dp(1), 0));
        card.setPadding(dp(12), dp(12), dp(12), dp(12));
        card.addView(text(x.text, 14, Theme.TEXT, false));
        TextView how = text(x.how, 13, Theme.DIM2, false);
        how.setPadding(0, dp(8), 0, 0);
        card.addView(how);
        return card;
    }

    // ---- view helpers -----------------------------------------------------------

    private LinearLayout.LayoutParams weight() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(0, 0, dp(4), 0);
        return lp;
    }

    private LinearLayout.LayoutParams lastWeight() {
        return new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f);
    }

    /** Button in the house style: outlined, or inverted when selected. */
    TextView button(Button x) {
        TextView b = text(x.label, 13, x.selected ? Theme.BG : Theme.TEXT, true);
        b.setGravity(Gravity.CENTER);
        b.setLetterSpacing(0.06f);
        b.setMinHeight(dp(44));
        b.setPadding(dp(12), 0, dp(12), 0);
        b.setBackground(x.selected ? Theme.fill(Theme.TEXT, dp(4))
                : Theme.panel(Theme.BORDER, dp(4), dp(1), 0));
        b.setClickable(true);
        onTap(b, "button", x.act);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(2), dp(6), dp(2));
        b.setLayoutParams(lp);
        if (x.description != null)
            b.setContentDescription(x.description);
        if (x.minWidthDp != 0)
            b.setMinWidth(dp(x.minWidthDp));
        if (!x.enabled)
            b.setEnabled(false);
        return b;
    }

    TextView squareButton(String glyph) {
        TextView b = text(glyph, 20, Theme.TEXT, true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(Theme.panel(Theme.BORDER, dp(4), dp(1), 0));
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(44)));
        b.setClickable(true);
        return b;
    }

    private TextView chip(String label, int color) {
        TextView c = text(label, 10, Theme.BG, true);
        c.setTypeface(Typeface.DEFAULT_BOLD);
        c.setPadding(dp(5), dp(2), dp(5), dp(2));
        c.setBackground(Theme.fill(color, dp(2)));
        return c;
    }

    private static View spaced(View v, int bottomDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dpOf(v, bottomDp));
        v.setLayoutParams(lp);
        return v;
    }

    private void onTap(View v, final String what, final Act act) {
        v.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                taps.tap(what, act);
            }
        });
    }

    int dp(float v) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v,
                ctx.getResources().getDisplayMetrics()));
    }

    private static int dpOf(View v, float dp) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, dp,
                v.getContext().getResources().getDisplayMetrics()));
    }

    LinearLayout vbox() {
        LinearLayout l = new LinearLayout(ctx);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(ctx);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold)
            t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    TextView mono(String s, float sp, int color) {
        TextView t = text(s, sp, color, false);
        t.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        return t;
    }
}
