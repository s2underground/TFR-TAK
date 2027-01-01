package com.atakmap.android.tfr.plugin.ui;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.atakmap.android.tfr.plugin.core.app.Frame;
import com.atakmap.android.tfr.plugin.core.app.Outcome;
import com.atakmap.android.tfr.plugin.core.app.TfrApp;
import com.atakmap.android.tfr.plugin.core.engine.AirspaceSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.GpsSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.NasSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.NoticeSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.Snapshot;
import com.atakmap.android.tfr.plugin.core.port.Clock;
import com.atakmap.android.tfr.plugin.core.screen.Act;
import com.atakmap.android.tfr.plugin.core.screen.Pages;
import com.atakmap.coremap.log.Log;

/**
 * The TFR-TAK pane (1.2): a home page (alert strip of four count tiles, big
 * buttons for Airspace, TFRs, GPS and NOTAMs, and the map switches) and one
 * page per data type, with an on-screen back button, a national-alert bar,
 * and detail pages. The core's {@link TfrApp} decides what is shown and
 * what a tap does; {@link PaneRenderer} draws its frames with Android views.
 * Every entry point is guarded: a display error is shown, never thrown into
 * ATAK. Main thread only.
 */
public final class TfrPane {

    private static final String TAG = "TfrPane";

    public static final int PAGE_HOME = Pages.PAGE_HOME, PAGE_AIRSPACE = Pages.PAGE_AIRSPACE,
            PAGE_TFRS = Pages.PAGE_TFRS, PAGE_GPS = Pages.PAGE_GPS,
            PAGE_NOTAMS = Pages.PAGE_NOTAMS, PAGE_LAYERS = Pages.PAGE_LAYERS;

    private final TfrApp app;
    private final Clock clock;
    private final PaneRenderer r;
    private final ScrollView scroll;
    private final LinearLayout content;
    private final TextView headerStatus, pageTitle, backButton;
    private final LinearLayout nationalBar, header;

    /** actions: what the pane's taps ask of the plugin (since step 5b, the core's TfrSession). */
    public TfrPane(Context pluginContext, TfrApp.Host actions, Clock clock, boolean onMap,
            boolean labels, boolean secOnly, boolean ended, boolean gpsLayer) {
        Context ctx = pluginContext;
        this.clock = clock;
        app = new TfrApp(actions, onMap, labels, secOnly, ended, gpsLayer);
        r = new PaneRenderer(ctx, new PaneRenderer.Taps() {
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

        scroll = new ScrollView(ctx);
        scroll.setBackgroundColor(Theme.BG);
        scroll.setFillViewport(true);
        LinearLayout root = r.vbox();
        int pad = r.dp(12);
        root.setPadding(pad, r.dp(8), pad, pad);
        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        // ---- header: back, page title, data age, refresh
        header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        backButton = r.squareButton("‹");
        backButton.setContentDescription("Back");
        backButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                guard("back", new Runnable() {
                    @Override
                    public void run() {
                        back();
                    }
                });
            }
        });
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(r.dp(44),
                r.dp(44));
        blp.setMargins(0, 0, r.dp(10), 0);
        header.addView(backButton, blp);
        pageTitle = r.text(Pages.title(PAGE_HOME), 18, Theme.TEXT, true);
        pageTitle.setLetterSpacing(0.15f);
        header.addView(pageTitle);
        headerStatus = r.mono("", 11, Theme.DIM);
        headerStatus.setPadding(r.dp(10), 0, 0, 0);
        header.addView(headerStatus, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView refresh = r.squareButton("↻");
        refresh.setContentDescription("Refresh");
        refresh.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                guard("refresh", new Runnable() {
                    @Override
                    public void run() {
                        apply(app.tap(Act.of(Act.Kind.REFRESH)));
                    }
                });
            }
        });
        header.addView(refresh);
        root.addView(header);

        // ---- national alert bar (every page but Airspace)
        nationalBar = r.vbox();
        nationalBar.setPadding(0, r.dp(8), 0, 0);
        root.addView(nationalBar);

        content = r.vbox();
        content.setPadding(0, r.dp(4), 0, 0);
        root.addView(content);
    }

    public View getView() {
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
    public void showNotice(String key) {
        apply(app.showNotice(key));
    }

    /** An alert zone: tapped on the map, or just made. */
    public void showZone(String id) {
        apply(app.showZone(id));
    }

    /** Back from a detail page, else to Home; false if already home. */
    public boolean back() {
        Outcome o = app.back();
        apply(o);
        return o.handled;
    }

    private void apply(Outcome o) {
        if (o.redraw)
            render(true);
        if (o.top)
            scroll.scrollTo(0, 0);
    }

    // ---- rendering -------------------------------------------------------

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
        r.header(f.header, backButton, pageTitle, headerStatus);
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
            Log.e(TAG, "display error while " + what, e);
            try {
                content.removeAllViews();
                content.addView(r.text(Pages.displayError(what, e)));
                app.invalidate();
            } catch (RuntimeException ignored) {
                // nothing more we can do safely
            }
        }
    }
}
