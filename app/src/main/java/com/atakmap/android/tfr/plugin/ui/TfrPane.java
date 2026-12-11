package com.atakmap.android.tfr.plugin.ui;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.atakmap.android.tfr.plugin.core.airspace.AirLayer;
import com.atakmap.android.tfr.plugin.core.engine.AirspaceSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.GpsSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.NasSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.Snapshot;
import com.atakmap.android.tfr.plugin.core.present.Format;
import com.atakmap.android.tfr.plugin.core.present.Rows;
import com.atakmap.android.tfr.plugin.core.screen.Act;
import com.atakmap.android.tfr.plugin.core.screen.PaneQuery;
import com.atakmap.android.tfr.plugin.core.screen.Pages;
import com.atakmap.coremap.log.Log;

import java.util.TimeZone;

/**
 * The TFR-TAK pane (1.2): a home page (alert strip of four count tiles, big
 * buttons for Airspace, TFRs, GPS and NOTAMs, and the map switches) and one
 * page per data type, with an on-screen back button, a national-alert bar,
 * and detail pages. What each page shows comes from the core
 * ({@link Pages}); {@link PaneRenderer} draws it. Every entry point is
 * guarded: a display error is shown, never thrown into ATAK. Main thread
 * only.
 */
public final class TfrPane {

    private static final String TAG = "TfrPane";

    /** What the pane asks of the plugin; the questions are in {@link PaneQuery}. */
    public interface Actions extends PaneQuery {
        void refresh();

        void setSecurityOnly(boolean on);

        void setShowEnded(boolean on);

        /** Show or remove every TFR shape on the map. */
        void setMapVisible(boolean on);

        /** Show or hide the TFR labels (shapes stay). */
        void setLabelsVisible(boolean on);

        void setCollapsed(Rows.Box box, boolean collapsed);

        /** Zoom the map to a TFR; false if it has nothing drawn. */
        boolean goTo(String id);

        /** Pan the map to a point. */
        void panTo(double lat, double lon);

        /** Zoom the map to a box. */
        void zoomTo(double south, double west, double north, double east);

        /** A page was opened. */
        void onPage(int page);

        /** Show or remove the worldwide GPS-quality squares. */
        void setGpsLayer(boolean on);

        /** Switch an airspace layer on or off. */
        void setAirLayer(AirLayer layer, boolean on);

        /** Download the airspace layers that are on again now. */
        void refreshAirspace();
    }

    public static final int PAGE_HOME = Pages.PAGE_HOME, PAGE_AIRSPACE = Pages.PAGE_AIRSPACE,
            PAGE_TFRS = Pages.PAGE_TFRS, PAGE_GPS = Pages.PAGE_GPS,
            PAGE_NOTAMS = Pages.PAGE_NOTAMS, PAGE_LAYERS = Pages.PAGE_LAYERS;

    private final Actions actions;
    private final PaneRenderer r;
    private final ScrollView scroll;
    private final LinearLayout content;
    private final TextView headerStatus, pageTitle, backButton;
    private final LinearLayout nationalBar, header;

    private final Pages.State st = new Pages.State();
    private String lastSig;

    public TfrPane(Context pluginContext, Actions actions, boolean onMap,
            boolean labels, boolean secOnly, boolean ended, boolean gpsLayer) {
        Context ctx = pluginContext;
        this.actions = actions;
        st.onMap = onMap;
        st.labels = labels;
        st.securityOnly = secOnly;
        st.showEnded = ended;
        st.gpsLayer = gpsLayer;
        r = new PaneRenderer(ctx, new PaneRenderer.Taps() {
            @Override
            public void tap(String what, final Act a) {
                guard(what, new Runnable() {
                    @Override
                    public void run() {
                        act(a);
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
                        TfrPane.this.actions.refresh();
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
        st.snap = s;
        render(false);
    }

    public void updateNas(NasSnapshot s) {
        st.nas = s;
        render(false);
    }

    public void updateGps(GpsSnapshot s) {
        st.gps = s;
        render(false);
    }

    public void updateAirspace(AirspaceSnapshot s) {
        st.air = s;
        render(false);
    }

    public int page() {
        return st.page;
    }

    public void showPage(int p) {
        st.page = p >= PAGE_HOME && p <= PAGE_LAYERS ? p : PAGE_HOME;
        st.detailTfr = null;
        st.detailAirport = null;
        st.detailAir = null;
        actions.onPage(st.page);
        render(true);
        scroll.scrollTo(0, 0);
    }

    public void showDetail(String id) {
        showPage(PAGE_TFRS);
        st.detailTfr = id;
        render(true);
    }

    /** Details of an airspace area tapped on the map. */
    public void showAirDetail(String uid) {
        showPage(PAGE_LAYERS);
        st.detailAir = uid;
        render(true);
    }

    /** Back from a detail page, else to Home; false if already home. */
    public boolean back() {
        if (st.inDetail()) {
            st.detailTfr = null;
            st.detailAirport = null;
            st.detailAir = null;
            render(true);
            return true;
        }
        if (st.page == PAGE_HOME)
            return false;
        showPage(PAGE_HOME);
        return true;
    }

    /** Does what a tapped item asks. */
    private void act(Act a) {
        switch (a.kind) {
            case BACK:
                back();
                break;
            case REFRESH:
                actions.refresh();
                break;
            case PAGE:
                showPage(a.page);
                break;
            case TOGGLE_MAP:
                st.onMap = !st.onMap;
                actions.setMapVisible(st.onMap);
                render(true);
                break;
            case TOGGLE_LABELS:
                st.labels = !st.labels;
                actions.setLabelsVisible(st.labels);
                render(true);
                break;
            case TOGGLE_GPS:
                st.gpsLayer = !st.gpsLayer;
                actions.setGpsLayer(st.gpsLayer);
                render(true);
                break;
            case FILTER_ALL:
                st.securityOnly = false;
                actions.setSecurityOnly(false);
                render(true);
                break;
            case FILTER_SECURITY:
                st.securityOnly = true;
                actions.setSecurityOnly(true);
                render(true);
                break;
            case FILTER_ENDED:
                st.showEnded = !st.showEnded;
                actions.setShowEnded(st.showEnded);
                render(true);
                break;
            case SECTION:
                actions.setCollapsed(a.box, a.on);
                render(true);
                break;
            case DETAIL:
                showDetail(a.id);
                break;
            case GO_TO:
                actions.goTo(a.id);
                break;
            case AIRPORT:
                st.detailAirport = a.airport;
                st.detailAirportDist = a.distanceM;
                st.detailTfr = null;
                render(true);
                scroll.scrollTo(0, 0);
                break;
            case PAN:
                actions.panTo(a.lat, a.lon);
                break;
            case ZOOM:
                actions.zoomTo(a.south, a.west, a.north, a.east);
                break;
            case LAYER:
                actions.setAirLayer(a.layer, a.on);
                break;
            case UPDATE_AIRSPACE:
                actions.refreshAirspace();
                break;
            default:
                throw new IllegalStateException("unhandled " + a);
        }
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
        Pages pages = new Pages(st, actions, new Format(TimeZone.getDefault()));
        r.header(pages.header(System.currentTimeMillis()), backButton, pageTitle,
                headerStatus);
        r.nationalBar(nationalBar, pages.nationalBar());

        // Rebuild the page only when what it shows changed.
        String sig = pages.signature();
        if (!force && sig.equals(lastSig))
            return;
        lastSig = sig;
        r.content(content, pages.content());
    }

    private void guard(String what, Runnable run) {
        try {
            run.run();
        } catch (RuntimeException e) {
            Log.e(TAG, "display error while " + what, e);
            try {
                content.removeAllViews();
                content.addView(r.text(Pages.displayError(what, e)));
                lastSig = null;
            } catch (RuntimeException ignored) {
                // nothing more we can do safely
            }
        }
    }
}
