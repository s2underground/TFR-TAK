package com.atakmap.android.tfr.plugin.golden;

import com.atakmap.android.tfr.plugin.core.engine.NoticeSnapshot;
import com.atakmap.android.tfr.plugin.core.notice.Feed;
import com.atakmap.android.tfr.plugin.core.Fixtures;
import com.atakmap.android.tfr.plugin.core.app.Frame;
import com.atakmap.android.tfr.plugin.core.app.Outcome;
import com.atakmap.android.tfr.plugin.core.app.TfrApp;
import com.atakmap.android.tfr.plugin.core.screen.Act;
import com.atakmap.android.tfr.plugin.core.screen.AirportRow;
import com.atakmap.android.tfr.plugin.core.screen.BigButtons;
import com.atakmap.android.tfr.plugin.core.screen.Button;
import com.atakmap.android.tfr.plugin.core.screen.Buttons;
import com.atakmap.android.tfr.plugin.core.screen.Choices;
import com.atakmap.android.tfr.plugin.core.screen.Header;
import com.atakmap.android.tfr.plugin.core.screen.Item;
import com.atakmap.android.tfr.plugin.core.screen.LayerRow;
import com.atakmap.android.tfr.plugin.core.screen.Link;
import com.atakmap.android.tfr.plugin.core.screen.NationalBar;
import com.atakmap.android.tfr.plugin.core.screen.Pages;
import com.atakmap.android.tfr.plugin.core.screen.Screen;
import com.atakmap.android.tfr.plugin.core.screen.SquareRow;
import com.atakmap.android.tfr.plugin.core.screen.Text;
import com.atakmap.android.tfr.plugin.core.screen.TfrRow;
import com.atakmap.android.tfr.plugin.core.screen.Toggle;
import com.atakmap.android.tfr.plugin.golden.PaneStates.State;

import org.junit.Test;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

/**
 * Refactor step 4b: golden of the pane's controller ({@link TfrApp}) without
 * Android, in the same 40 states as {@link PaneSnapshotTest}: the header,
 * the national bar and every item of the page as the core describes them,
 * and what each tap does. A desktop or TAK-X host drawing these frames
 * shows what the ATAK pane shows. {@link ModelPane} is the smallest host:
 * the ATAK pane's rules (redraw, display errors) without views.
 */
public class PaneModelTest {

    /** The host clock, used only before any data has a time. */
    static final long CLOCK = Fixtures.utc("2026-11-13T12:00");
    static final int TAPS_PER_KIND = 4;

    /** A host without a toolkit: keeps what a pane would show. */
    static final class ModelPane implements PaneStates.Driver {
        final TfrApp app;
        final TimeZone zone;
        Header header;
        List<NationalBar> national = Collections.emptyList();
        Screen shown;
        /** The display error shown in place of the page, or null. */
        String error;

        ModelPane(State s, PaneStates.Rec r) {
            zone = TimeZone.getTimeZone(s.zone);
            r.self = s.self;
            r.where = s.where;
            r.collapsed.addAll(s.collapsed);
            r.feedsOff.addAll(s.feedsOff);
            app = new TfrApp(r, s.onMap, s.labels, s.secOnly, s.ended, s.gpsLayer);
            if (s.tfr != null) {
                app.update(s.tfr);
                render(false);
            }
            if (s.nas != null) {
                app.updateNas(s.nas);
                render(false);
            }
            if (s.gps != null) {
                app.updateGps(s.gps);
                render(false);
            }
            if (s.air != null) {
                app.updateAirspace(s.air);
                render(false);
            }
            for (NoticeSnapshot n : s.notices) {
                app.updateNotices(n);
                render(false);
            }
            showPage(Pages.PAGE_HOME);
            r.failSelf = s.failSelf;
            if (s.nav != null)
                s.nav.go(this);
            r.log.clear();
        }

        void render(final boolean force) {
            guard("render", new Runnable() {
                @Override
                public void run() {
                    Frame f = app.frame(force, zone, CLOCK);
                    header = f.header;
                    national = f.national;
                    if (f.failure != null)
                        throw f.failure;
                    if (f.content != null) {
                        shown = f.content;
                        error = null;
                    }
                }
            });
        }

        void apply(Outcome o) {
            if (o.redraw)
                render(true);
        }

        void tap(String what, final Act a) {
            guard(what, new Runnable() {
                @Override
                public void run() {
                    apply(app.tap(a));
                }
            });
        }

        void guard(String what, Runnable run) {
            try {
                run.run();
            } catch (RuntimeException e) {
                error = Pages.displayError(what, e).text;
                shown = null;
                app.invalidate();
            }
        }

        @Override
        public void showPage(int page) {
            apply(app.showPage(page));
        }

        @Override
        public void showDetail(String id) {
            apply(app.showDetail(id));
        }

        @Override
        public void showAirDetail(String uid) {
            apply(app.showAirDetail(uid));
        }

        @Override
        public void showNotice(String id) {
            apply(app.showNotice(id));
        }

        @Override
        public void back() {
            apply(app.back());
        }

        @Override
        public void tapFeed(Feed f) {
            for (Item it : shown.items())
                if (it instanceof LayerRow && ((LayerRow) it).act != null
                        && ((LayerRow) it).act.feed() == f) {
                    tap("layer", ((LayerRow) it).act);
                    return;
                }
            throw new AssertionError("no row for " + f);
        }

        @Override
        public void tapAirport(int i) {
            int seen = 0;
            for (Item it : shown.items())
                if (it instanceof AirportRow && seen++ == i) {
                    tap("airport", ((AirportRow) it).act);
                    return;
                }
            throw new AssertionError("no airport row " + i);
        }

        String dump() {
            StringBuilder b = new StringBuilder();
            b.append(ModelDump.header(header)).append('\n');
            for (NationalBar n : national)
                b.append(ModelDump.national(n)).append('\n');
            if (error != null)
                b.append("display error ").append(ModelDump.q(error)).append('\n');
            else if (shown != null)
                for (Item i : shown.items())
                    ModelDump.item(b, i);
            return b.toString();
        }
    }

    /** One tappable thing: the view kind (for the error message), its action, a name. */
    static final class Tap {
        final String what, kind, name;
        final Act act;
        final boolean enabled;

        Tap(String what, String kind, String name, Act act, boolean enabled) {
            this.what = what;
            this.kind = kind;
            this.name = name;
            this.act = act;
            this.enabled = enabled;
        }
    }

    /** Every tap the pane offers, in the order the views show them. */
    static List<Tap> taps(ModelPane p) {
        List<Tap> out = new ArrayList<>();
        out.add(new Tap("back", "back", "Back", Act.of(Act.Kind.BACK), true));
        out.add(new Tap("refresh", "refresh", "Refresh", Act.of(Act.Kind.REFRESH), true));
        for (NationalBar n : p.national)
            out.add(new Tap("national", "national", n.title, n.act, true));
        if (p.shown == null)
            return out;
        for (Item i : p.shown.items()) {
            if (i instanceof Text && ((Text) i).act != null)
                out.add(new Tap("section", "section", ((Text) i).text, ((Text) i).act, true));
            else if (i instanceof BigButtons)
                for (BigButtons.Big g : ((BigButtons) i).buttons)
                    out.add(new Tap("open", "big", g.name, g.act, true));
            else if (i instanceof Toggle)
                out.add(new Tap("button", "toggle", ((Toggle) i).label, ((Toggle) i).act,
                        ((Toggle) i).enabled));
            else if (i instanceof Link)
                out.add(new Tap("link", "link", ((Link) i).label, ((Link) i).act, true));
            else if (i instanceof AirportRow)
                out.add(new Tap("airport", "airport", ((AirportRow) i).airport,
                        ((AirportRow) i).act, true));
            else if (i instanceof Buttons)
                for (Button b : ((Buttons) i).buttons)
                    out.add(button("buttons", b));
            else if (i instanceof Choices)
                for (Button b : ((Choices) i).choices)
                    out.add(button("choices", b));
            else if (i instanceof TfrRow) {
                TfrRow r = (TfrRow) i;
                out.add(new Tap("tfr", "tfr", r.title, r.act, true));
                if (r.map != null)
                    out.add(button("tfr map", r.map));
            } else if (i instanceof SquareRow)
                out.add(new Tap("square", "square", ((SquareRow) i).text, ((SquareRow) i).act,
                        true));
            else if (i instanceof LayerRow)
                out.add(button("layer " + ((LayerRow) i).title, ((LayerRow) i).button));
        }
        return out;
    }

    private static Tap button(String kind, Button b) {
        return new Tap("button", kind.startsWith("layer") ? "layer" : kind,
                b.description != null ? b.description
                        : kind.startsWith("layer") ? kind.substring(6) + ": " + b.label
                                : b.label,
                b.act, b.enabled);
    }

    static String where(ModelPane p) {
        String first = p.error != null ? "display error"
                : p.shown == null || p.shown.items().isEmpty() ? ""
                        : ModelDump.first(p.shown.items().get(0));
        if (first.length() > 80)
            first = first.substring(0, 80) + "…";
        return "page " + p.app.page() + " " + p.header.title + " | " + first + " | model "
                + PaneSnapshotTest.digest(p.dump());
    }

    @Test
    public void model() throws Exception {
        PaneStates.Inputs in = PaneStates.inputs(Files.createTempDirectory("model").toFile());
        StringBuilder b = new StringBuilder();
        b.append("# TFR-TAK 1.2 golden: the pane's controller (core frames and taps, ")
                .append("no Android)\n");
        b.append("# same states as pane.txt; host clock ").append(Golden.iso(CLOCK))
                .append(" (shown only before any data)\n");
        int n = 0;
        for (State s : PaneStates.states(in)) {
            n++;
            b.append("\n##### ").append(n).append(". ").append(s.name).append('\n');
            ModelPane p = new ModelPane(s, new PaneStates.Rec());
            b.append(p.dump());
            List<Tap> taps = taps(p);
            Map<String, Integer> kinds = new HashMap<>();
            for (int i = 0; i < taps.size(); i++) {
                Tap t = taps.get(i);
                Integer k = kinds.get(t.kind);
                kinds.put(t.kind, k == null ? 1 : k + 1);
                if (k != null && k >= TAPS_PER_KIND)
                    continue;
                b.append("tap ").append(ModelDump.q(t.name)).append(' ').append(t.act);
                if (!t.enabled) {
                    b.append(": disabled\n");
                    continue;
                }
                PaneStates.Rec r = new PaneStates.Rec();
                ModelPane q = new ModelPane(s, r);
                Tap again = taps(q).get(i);
                q.tap(again.what, again.act);
                b.append(": ").append(r.log.isEmpty() ? "-" : String.join("; ", r.log))
                        .append(" => ").append(where(q)).append('\n');
            }
        }
        Golden.check("pane-model.txt", b.toString());
    }
}
