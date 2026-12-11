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
import android.widget.ScrollView;
import android.widget.TextView;

import com.atakmap.android.tfr.plugin.atak.MapLayer;
import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.airspace.AirFeature;
import com.atakmap.android.tfr.plugin.core.airspace.AirLayer;
import com.atakmap.android.tfr.plugin.core.engine.AirspaceSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.GpsMonitor;
import com.atakmap.android.tfr.plugin.core.engine.GpsSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.NasSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.Snapshot;
import com.atakmap.android.tfr.plugin.core.engine.Tuning;
import com.atakmap.android.tfr.plugin.core.gps.DailyGrid;
import com.atakmap.android.tfr.plugin.core.nas.AirportEvent;
import com.atakmap.android.tfr.plugin.core.nas.National;
import com.atakmap.android.tfr.plugin.core.present.Format;
import com.atakmap.android.tfr.plugin.core.present.GpsRows;
import com.atakmap.android.tfr.plugin.core.present.NasRows;
import com.atakmap.android.tfr.plugin.core.present.Rows;
import com.atakmap.coremap.log.Log;

import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * The TFR-TAK pane (1.2): a home page (alert strip of four count tiles, big
 * buttons for Airspace, TFRs, GPS and NOTAMs, and the map switches) and one
 * page per data type, with an on-screen back button, a national-alert bar,
 * and detail pages. Look = the S2 plugins' charcoal "instrument panel"
 * ({@link Theme}). Built in code; renders what {@link Rows}, {@link NasRows}
 * and {@link GpsRows} compute. Every entry point is guarded: a display error
 * is shown, never thrown into ATAK. Main thread only.
 */
public final class TfrPane {

    private static final String TAG = "TfrPane";

    public interface Actions {
        void refresh();

        void setSecurityOnly(boolean on);

        void setShowEnded(boolean on);

        /** Show or remove every TFR shape on the map. */
        void setMapVisible(boolean on);

        /** Show or hide the TFR labels (shapes stay). */
        void setLabelsVisible(boolean on);

        boolean isCollapsed(Rows.Box box);

        void setCollapsed(Rows.Box box, boolean collapsed);

        /** Zoom the map to a TFR; false if it has nothing drawn. */
        boolean goTo(String id);

        /** Pan the map to a point. */
        void panTo(double lat, double lon);

        /** Zoom the map to a box. */
        void zoomTo(double south, double west, double north, double east);

        /** Current self position, or null if unknown. */
        LatLon self();

        /** Where the GPS page looks: self, else the map centre; may be null. */
        LatLon where();

        /** A page was opened. */
        void onPage(int page);

        /** Show or remove the worldwide GPS-quality squares. */
        void setGpsLayer(boolean on);

        /** Switch an airspace layer on or off. */
        void setAirLayer(AirLayer layer, boolean on);

        /** Download the airspace layers that are on again now. */
        void refreshAirspace();
    }

    public static final int PAGE_HOME = 0, PAGE_AIRSPACE = 1, PAGE_TFRS = 2,
            PAGE_GPS = 3, PAGE_NOTAMS = 4, PAGE_LAYERS = 5;
    private static final String[] TITLES = { MapLayer.GROUP_NAME, "AIRSPACE",
            "TFRS", "GPS", "NOTAMS", "MAP LAYERS" };
    /** "Near" on the home page: active TFRs within 50 NM. */
    static final int NEAR_NM = 50;

    private final Context ctx;
    private final Actions actions;
    private final ScrollView scroll;
    private final LinearLayout content;
    private final TextView headerStatus, pageTitle, backButton;
    private final LinearLayout nationalBar, header;

    private Snapshot snap;
    private NasSnapshot nas;
    private GpsSnapshot gps;
    private AirspaceSnapshot air;
    private int page = PAGE_HOME;
    private boolean onMap, labels, securityOnly, showEnded, gpsLayer;
    /** Detail page: a TFR id, an airport event or an airspace uid; else none. */
    private String detailTfr;
    private AirportEvent detailAirport;
    private double detailAirportDist = Double.NaN;
    private String detailAir;
    private String lastSig;

    public TfrPane(Context pluginContext, Actions actions, boolean onMap,
            boolean labels, boolean secOnly, boolean ended, boolean gpsLayer) {
        this.ctx = pluginContext;
        this.actions = actions;
        this.onMap = onMap;
        this.labels = labels;
        this.securityOnly = secOnly;
        this.showEnded = ended;
        this.gpsLayer = gpsLayer;

        scroll = new ScrollView(ctx);
        scroll.setBackgroundColor(Theme.BG);
        scroll.setFillViewport(true);
        LinearLayout root = vbox();
        int pad = dp(12);
        root.setPadding(pad, dp(8), pad, pad);
        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        // ---- header: back, page title, data age, refresh
        header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        backButton = squareButton("‹");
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
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(44),
                dp(44));
        blp.setMargins(0, 0, dp(10), 0);
        header.addView(backButton, blp);
        pageTitle = text(TITLES[PAGE_HOME], 18, Theme.TEXT, true);
        pageTitle.setLetterSpacing(0.15f);
        header.addView(pageTitle);
        headerStatus = mono("", 11, Theme.DIM);
        headerStatus.setPadding(dp(10), 0, 0, 0);
        header.addView(headerStatus, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView refresh = squareButton("↻");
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
        nationalBar = vbox();
        nationalBar.setPadding(0, dp(8), 0, 0);
        root.addView(nationalBar);

        content = vbox();
        content.setPadding(0, dp(4), 0, 0);
        root.addView(content);
    }

    public View getView() {
        return scroll;
    }

    public void update(Snapshot s) {
        snap = s;
        render(false);
    }

    public void updateNas(NasSnapshot s) {
        nas = s;
        render(false);
    }

    public void updateGps(GpsSnapshot s) {
        gps = s;
        render(false);
    }

    public void updateAirspace(AirspaceSnapshot s) {
        air = s;
        render(false);
    }

    public int page() {
        return page;
    }

    public void showPage(int p) {
        page = p >= PAGE_HOME && p <= PAGE_LAYERS ? p : PAGE_HOME;
        detailTfr = null;
        detailAirport = null;
        detailAir = null;
        actions.onPage(page);
        render(true);
        scroll.scrollTo(0, 0);
    }

    public void showDetail(String id) {
        showPage(PAGE_TFRS);
        detailTfr = id;
        render(true);
    }

    /** Details of an airspace area tapped on the map. */
    public void showAirDetail(String uid) {
        showPage(PAGE_LAYERS);
        detailAir = uid;
        render(true);
    }

    /** Back from a detail page, else to Home; false if already home. */
    public boolean back() {
        if (detailTfr != null || detailAirport != null || detailAir != null) {
            detailTfr = null;
            detailAirport = null;
            detailAir = null;
            render(true);
            return true;
        }
        if (page == PAGE_HOME)
            return false;
        showPage(PAGE_HOME);
        return true;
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
        Format f = new Format(TimeZone.getDefault());
        backButton.setVisibility(page == PAGE_HOME ? View.GONE : View.VISIBLE);
        pageTitle.setText(TITLES[page]);
        headerStatus.setText(headerLine(f));
        headerStatus.setTextColor(
                (snap != null && Rows.statusIsWarning(snap))
                        || (nas != null && nas.stale()) ? Theme.CAUTION
                                : Theme.DIM);
        renderNationalBar(f);

        // Rebuild the page only when what it shows changed.
        String sig = signature();
        if (!force && sig.equals(lastSig))
            return;
        lastSig = sig;
        content.removeAllViews();
        if (detailTfr != null)
            tfrDetail(f);
        else if (detailAirport != null)
            airportDetail(f);
        else if (detailAir != null)
            airDetail(f);
        else if (page == PAGE_HOME)
            homePage(f);
        else if (page == PAGE_AIRSPACE)
            airspacePage(f);
        else if (page == PAGE_TFRS)
            tfrPage(f);
        else if (page == PAGE_GPS)
            gpsPage(f);
        else if (page == PAGE_LAYERS)
            layersPage(f);
        else
            notamPage();
        content.addView(footer());
    }

    private String headerLine(Format f) {
        StringBuilder b = new StringBuilder();
        long now = snap != null ? snap.nowMs
                : nas != null ? nas.nowMs : System.currentTimeMillis();
        b.append(f.zulu(now));
        if ((page == PAGE_HOME || page == PAGE_TFRS) && snap != null
                && snap.lastListOkMs > 0)
            b.append(page == PAGE_HOME ? " · FAA " : " · ")
                    .append(Format.ago(snap.nowMs, snap.lastListOkMs));
        if ((snap != null && Rows.statusIsWarning(snap))
                || (nas != null && nas.stale()))
            b.append(" · STALE");
        return b.toString();
    }

    private void renderNationalBar(Format f) {
        nationalBar.removeAllViews();
        if (nas == null || page == PAGE_AIRSPACE && detailAirport == null)
            return; // the Airspace page shows the full cards
        for (National.Event e : nas.national) {
            if (e.cancelled)
                continue;
            int c = e.kind.severe ? Theme.STOP : Theme.CAUTION;
            LinearLayout bar = vbox();
            bar.setPadding(dp(12), dp(10), dp(12), dp(10));
            bar.setBackground(Theme.alert(c, dp(4), dp(1)));
            LinearLayout top = new LinearLayout(ctx);
            top.setGravity(Gravity.CENTER_VERTICAL);
            top.addView(chip("NATIONAL", c));
            TextView t = text(NasRows.title(e), 15, Theme.TEXT, true);
            t.setPadding(dp(8), 0, 0, 0);
            top.addView(t, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            bar.addView(top);
            TextView sub = mono("ADVZY " + e.advisory.number + " · "
                    + (e.text != null && e.text.eventStartMs > 0
                            ? "SINCE " + f.zulu(e.text.eventStartMs)
                            : "SENT " + f.zulu(e.advisory.sentMs))
                    + (nas.fromCache ? " · SAVED COPY" : "") + "  ›", 11,
                    Theme.DIM2);
            sub.setPadding(0, dp(4), 0, 0);
            bar.addView(sub);
            bar.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    guard("national", new Runnable() {
                        @Override
                        public void run() {
                            showPage(PAGE_AIRSPACE);
                        }
                    });
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, 0, dp(4));
            nationalBar.addView(bar, lp);
        }
    }

    private String signature() {
        StringBuilder b = new StringBuilder();
        b.append(page).append(detailTfr).append(detailAir)
                .append(detailAirport == null ? "" : detailAirport.key())
                .append(onMap).append(labels).append(securityOnly)
                .append(showEnded).append(gpsLayer).append('|');
        if (detailTfr != null || detailAirport != null || detailAir != null)
            return b.append(snap == null ? 0 : snap.nowMs / Tuning.TICK_MS)
                    .append(nas == null ? 0 : nas.nowMs)
                    .append(air == null ? 0 : air.nowMs).toString();
        if (page == PAGE_HOME) {
            b.append(homeTiles()).append(gpsSig()).append(airOnCount())
                    .append(nas == null ? 0 : nas.airportsOkMs)
                    .append(snap == null ? 0 : snap.nowMs / Tuning.TICK_MS);
        } else if (page == PAGE_AIRSPACE && nas != null) {
            b.append(nas.airportsOkMs).append(nas.advisoriesOkMs)
                    .append(nas.airportsError).append(nas.advisoriesError)
                    .append(nas.fromCache);
            for (National.Event e : nas.national)
                b.append(e.advisory.key()).append(e.text != null)
                        .append(e.cancelled);
            b.append(nas.airports.size()).append(actions.self() == null);
        } else if (page == PAGE_TFRS && snap != null) {
            Rows.Filter filter = new Rows.Filter(securityOnly, showEnded);
            for (Rows.Section sec : Rows.sections(Rows.build(snap, filter,
                    actions.self(), new Format(TimeZone.getDefault())))) {
                b.append(sec.box).append(actions.isCollapsed(sec.box)).append(':');
                for (Rows.Row r : sec.rows)
                    b.append(r.id).append(r.status).append(r.distance)
                            .append(r.notes.size()).append('|');
            }
            b.append(Rows.warningLine(snap));
        } else if (page == PAGE_GPS) {
            b.append(gpsSig()).append(gps == null ? 0 : gps.nowMs / Tuning.TICK_MS);
        } else if (page == PAGE_LAYERS && air != null) {
            for (AirspaceSnapshot.Status st : air.status.values())
                b.append(st.on).append(st.count).append(st.okMs)
                        .append(st.error).append(st.note).append('|');
        }
        return b.toString();
    }

    private String gpsSig() {
        if (gps == null)
            return "-";
        DailyGrid.Area a = GpsRows.area(gps, actions.where());
        return gps.okMs + "/" + gps.error + "/"
                + (gps.grid == null ? "" : gps.grid.date) + "/"
                + (a == null ? "" : a.level + "," + a.medium + "," + a.high
                        + "," + a.squares);
    }

    // ---- Home page ------------------------------------------------------------

    /** Active TFRs within 50 NM of self; -1 if no TFR list or no position. */
    private int nearTfrs() {
        LatLon self = actions.self();
        if (snap == null || self == null)
            return -1;
        int near = 0;
        for (Rows.Row r : Rows.build(snap, new Rows.Filter(false, false), self,
                new Format(TimeZone.getDefault())))
            if (r.statusColor == Rows.ACTIVE_COLOR && r.distanceM >= 0
                    && r.distanceM <= NEAR_NM * 1852.0)
                near++;
        return near;
    }

    private int count(AirportEvent.Type t) {
        int n = 0;
        if (nas != null)
            for (AirportEvent e : nas.airports)
                if (e.type == t)
                    n++;
        return n;
    }

    private String homeTiles() {
        return nearTfrs() + "/" + count(AirportEvent.Type.GROUND_STOP) + "/"
                + count(AirportEvent.Type.DELAY_PROGRAM) + "/"
                + (nas != null && nas.severeNational());
    }

    private int airOnCount() {
        int n = 0;
        for (AirLayer l : AirLayer.values())
            if (airOn(l))
                n++;
        return n;
    }

    private boolean airOn(AirLayer l) {
        AirspaceSnapshot.Status st = air == null ? null : air.status.get(l);
        return st != null && st.on;
    }

    private void homePage(Format f) {
        // Alert strip
        LinearLayout tiles = new LinearLayout(ctx);
        tiles.setPadding(0, dp(6), 0, 0);
        int near = nearTfrs();
        tiles.addView(tile("TFR NEAR", near < 0 ? "—" : String.valueOf(near),
                near >= 0 ? "IN " + NEAR_NM + " NM"
                        : snap == null ? "…" : snap.items.size() + " US",
                near > 0 ? Theme.STOP : Theme.TEXT), weight());
        boolean nat = nas != null && nas.severeNational();
        int gs = count(AirportEvent.Type.GROUND_STOP);
        tiles.addView(tile("GND STOP",
                nas == null ? "…" : nat ? "ALL" : String.valueOf(gs),
                nat ? "NATIONWIDE" : "AIRPORTS",
                nat || gs > 0 ? Theme.STOP : Theme.TEXT), weight());
        int gdp = count(AirportEvent.Type.DELAY_PROGRAM);
        tiles.addView(tile("DELAY PGM", nas == null ? "…" : String.valueOf(gdp),
                "AIRPORTS", gdp > 0 ? Theme.CAUTION : Theme.TEXT), weight());
        DailyGrid.Area area = GpsRows.area(gps, actions.where());
        DailyGrid.Level lv = GpsRows.level(area);
        tiles.addView(tile("GPS", area == null ? "—"
                : lv == DailyGrid.Level.GOOD ? "OK"
                : lv == DailyGrid.Level.UNKNOWN ? "?" : lv.word.substring(0, 3),
                area == null ? "…" : "YESTERDAY", gpsColor(lv)), lastWeight());
        content.addView(tiles);

        // Big buttons
        content.addView(section("TOOLS"));
        String airStatus = nas == null ? "CHECKING…"
                : (nat ? "NAT GS · " : gs > 0 ? gs + " GS · " : "") + gdp
                        + " GDP · "
                        + (count(AirportEvent.Type.DEPARTURE_DELAY)
                                + count(AirportEvent.Type.ARRIVAL_DELAY))
                        + " DLY";
        String airTag = nas == null ? "…" : nat || gs > 0 ? "STOP"
                : !nas.national.isEmpty() || gdp > 0 ? "CAU" : "OK";
        int airColor = airTag.equals("STOP") ? Theme.STOP
                : airTag.equals("CAU") ? Theme.CAUTION
                : airTag.equals("OK") ? Theme.GO : Theme.DIM;
        String tfrStatus = snap == null ? "LOADING…"
                : (near >= 0 ? near + " NEAR · " : "") + snap.items.size() + " US";
        String gpsStatus = area != null
                ? GpsRows.headline(area).toUpperCase(Locale.US)
                : gps != null && gps.error != null ? "NO DATA" : "LOADING…";
        LinearLayout r1 = new LinearLayout(ctx);
        r1.addView(bigButton("Airspace", airStatus, airTag, airColor,
                PAGE_AIRSPACE), weight());
        r1.addView(bigButton("TFRs", tfrStatus,
                near > 0 ? "NEAR" : snap == null ? "…" : "OK",
                near > 0 ? Theme.STOP : Theme.GO, PAGE_TFRS), lastWeight());
        content.addView(r1);
        LinearLayout r2 = new LinearLayout(ctx);
        r2.setPadding(0, dp(6), 0, 0);
        r2.addView(bigButton("GPS", gpsStatus, area != null ? lv.word : "—",
                gpsColor(lv), PAGE_GPS), weight());
        r2.addView(bigButton("NOTAMs", "COMING WITH FAA KEY", "SOON", Theme.DIM,
                PAGE_NOTAMS), lastWeight());
        content.addView(r2);

        // Map switches
        content.addView(section("ON THE MAP"));
        content.addView(toggleRow("TFR shapes", onMap, true, new Runnable() {
            @Override
            public void run() {
                onMap = !onMap;
                actions.setMapVisible(onMap);
                render(true);
            }
        }));
        content.addView(toggleRow("Labels", labels, onMap, new Runnable() {
            @Override
            public void run() {
                labels = !labels;
                actions.setLabelsVisible(labels);
                render(true);
            }
        }));
        content.addView(gpsToggle());
        content.addView(linkRow("Airspace layers", airOnCount() + " ON  ›",
                new Runnable() {
                    @Override
                    public void run() {
                        showPage(PAGE_LAYERS);
                    }
                }));
    }

    private static int gpsColor(DailyGrid.Level l) {
        switch (l) {
            case BAD:
                return Theme.STOP;
            case DEGRADED:
                return Theme.CAUTION;
            case GOOD:
                return Theme.GO;
            default:
                return Theme.DIM;
        }
    }

    private View tile(String label, String value, String sub, int color) {
        LinearLayout t = vbox();
        t.setBackground(Theme.panel(Theme.BORDER, dp(4), dp(1), 0));
        t.setPadding(dp(8), dp(8), dp(8), dp(8));
        TextView l = text(label, 10, Theme.DIM, true);
        l.setLetterSpacing(0.1f);
        t.addView(l);
        t.addView(mono(value, 20, color));
        TextView s = mono(sub, 10, Theme.DIM);
        s.setSingleLine(true);
        t.addView(s);
        return t;
    }

    /** Big home-page button: colour bar, name, status chip, one status line. */
    private View bigButton(String name, String status, String tag, int color,
            final int target) {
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
        top.addView(text(name, 17, Theme.TEXT, true),
                new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(chip(tag, color));
        in.addView(top);
        TextView s = mono(status, 11, Theme.DIM2);
        s.setSingleLine(true);
        s.setEllipsize(TextUtils.TruncateAt.END);
        s.setPadding(0, dp(28), 0, 0);
        in.addView(s);
        b.addView(in);
        b.setClickable(true);
        b.setContentDescription(name + ": " + status);
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                guard("open", new Runnable() {
                    @Override
                    public void run() {
                        showPage(target);
                    }
                });
            }
        });
        return b;
    }

    private LinearLayout.LayoutParams lastWeight() {
        return new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f);
    }

    private View linkRow(String label, String right, final Runnable click) {
        LinearLayout row = new LinearLayout(ctx);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Theme.panel(Theme.BORDER, dp(4), dp(1), 0));
        row.setPadding(dp(12), dp(4), dp(12), dp(4));
        row.setMinimumHeight(dp(48));
        row.addView(text(label, 14, Theme.TEXT, true),
                new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(mono(right, 12, Theme.DIM2));
        row.setClickable(true);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                guard("link", click);
            }
        });
        return spaced(row, 4);
    }

    private View gpsToggle() {
        return toggleRow("GPS interference (worldwide)", gpsLayer, true,
                new Runnable() {
                    @Override
                    public void run() {
                        gpsLayer = !gpsLayer;
                        actions.setGpsLayer(gpsLayer);
                        render(true);
                    }
                });
    }

    // ---- Airspace page -----------------------------------------------------

    private void airspacePage(Format f) {
        content.addView(dimLine(NasRows.status(nas, f)));
        if (nas != null && nas.advisoriesError != null)
            content.addView(warn(nas.advisoriesError));
        if (nas != null && nas.airportsError != null)
            content.addView(warn(nas.airportsError));

        content.addView(section("NATIONAL · FAA COMMAND CENTER"));
        if (nas == null || nas.advisoriesOkMs <= 0 && nas.national.isEmpty())
            content.addView(dimLine(nas == null ? "Checking…"
                    : "Command Center advisories not received yet."));
        else if (nas.national.isEmpty())
            content.addView(dimLine(
                    "No national ground stop or other nation-wide event in force."));
        else
            for (National.Event e : nas.national)
                content.addView(nationalCard(e, f));

        List<NasRows.AirportRow> rows = NasRows.airports(nas,
                actions.self());
        content.addView(section("AIRPORTS · " + (actions.self() != null
                ? "NEAREST FIRST" : "MOST SERIOUS FIRST") + " · "
                + rows.size()));
        if (nas != null && nas.airportsOkMs > 0 && rows.isEmpty())
            content.addView(dimLine(
                    "No ground stops, delay programs, closures or delays reported."));
        int shown = 0;
        for (NasRows.AirportRow r : rows) {
            if (shown++ >= 150)
                break;
            content.addView(airportRow(r));
        }
    }

    private View nationalCard(National.Event e, Format f) {
        int c = e.cancelled ? Theme.GO : e.kind.severe ? Theme.STOP
                : Theme.CAUTION;
        LinearLayout card = vbox();
        card.setBackground(Theme.alert(c, dp(4), dp(1)));
        card.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout top = new LinearLayout(ctx);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(chip(NasRows.state(e, f), c));
        TextView t = text(NasRows.title(e), 16, Theme.TEXT, true);
        t.setPadding(dp(8), 0, 0, 0);
        top.addView(t, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(top);
        TextView w = mono(NasRows.window(e, f), 13, Theme.TEXT);
        w.setPadding(0, dp(6), 0, dp(6));
        card.addView(w);
        TextView body = mono(NasRows.body(e), 12, Theme.TEXT);
        body.setTextIsSelectable(true);
        body.setBackground(Theme.fill(0xFF0C0E10, dp(4)));
        body.setPadding(dp(8), dp(8), dp(8), dp(8));
        card.addView(body);
        TextView src = mono(NasRows.source(e, f), 11, Theme.DIM2);
        src.setPadding(0, dp(6), 0, 0);
        card.addView(src);
        return spaced(card, 6);
    }

    private View airportRow(final NasRows.AirportRow r) {
        final AirportEvent e = r.event;
        int c = e.type == AirportEvent.Type.GROUND_STOP
                || e.type == AirportEvent.Type.CLOSED && !e.partial
                        ? Theme.STOP
                        : Theme.CAUTION;
        LinearLayout row = new LinearLayout(ctx);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Theme.panel(Theme.BORDER, dp(4), dp(1), 0));
        row.setPadding(dp(10), dp(8), dp(10), dp(8));
        row.setMinimumHeight(dp(48));
        TextView id = mono(e.airport, 15, Theme.TEXT);
        id.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        id.setMinWidth(dp(48));
        row.addView(id);
        View ch = chip(e.type.tag, c);
        row.addView(ch);
        LinearLayout mid = vbox();
        mid.setPadding(dp(10), 0, dp(6), 0);
        mid.addView(text(e.what, 13, Theme.TEXT, true));
        String reason = NasRows.reason(e);
        if (!reason.isEmpty())
            mid.addView(mono(reason, 11, Theme.DIM2));
        row.addView(mid, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(mono(NasRows.distance(r.distanceM), 12, Theme.TEXT));
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                guard("airport", new Runnable() {
                    @Override
                    public void run() {
                        detailAirport = e;
                        detailAirportDist = r.distanceM;
                        detailTfr = null;
                        render(true);
                        scroll.scrollTo(0, 0);
                    }
                });
            }
        });
        return spaced(row, 4);
    }

    private void airportDetail(Format f) {
        final AirportEvent e = detailAirport;
        LinearLayout bar = new LinearLayout(ctx);
        bar.addView(button("‹  Airspace", false, new Runnable() {
            @Override
            public void run() {
                back();
            }
        }));
        if (!Double.isNaN(e.lat))
            bar.addView(button("Show on map", false, new Runnable() {
                @Override
                public void run() {
                    actions.panTo(e.lat, e.lon);
                }
            }));
        content.addView(bar);
        TextView t = text(NasRows.detail(e, detailAirportDist, f), 14,
                Theme.TEXT, false);
        t.setTextIsSelectable(true);
        t.setPadding(0, dp(10), 0, 0);
        content.addView(t);
    }

    // ---- TFRs page ------------------------------------------------------------

    private void tfrPage(Format f) {
        if (snap == null) {
            content.addView(dimLine("Starting…"));
            return;
        }
        TextView st = mono(Rows.statusLine(snap, f), 12,
                Rows.statusIsWarning(snap) ? Theme.CAUTION : Theme.DIM);
        st.setPadding(0, dp(6), 0, dp(2));
        content.addView(st);
        String w = Rows.warningLine(snap);
        if (w != null)
            content.addView(warn(w));

        // Filters
        LinearLayout chips = new LinearLayout(ctx);
        chips.setPadding(0, dp(6), 0, dp(2));
        chips.addView(choice("ALL TYPES", !securityOnly, new Runnable() {
            @Override
            public void run() {
                securityOnly = false;
                actions.setSecurityOnly(false);
                render(true);
            }
        }), weight());
        chips.addView(choice("SECURITY & VIP", securityOnly, new Runnable() {
            @Override
            public void run() {
                securityOnly = true;
                actions.setSecurityOnly(true);
                render(true);
            }
        }), weight());
        chips.addView(choice("+ ENDED", showEnded, new Runnable() {
            @Override
            public void run() {
                showEnded = !showEnded;
                actions.setShowEnded(showEnded);
                render(true);
            }
        }), weight());
        content.addView(chips);

        Rows.Filter filter = new Rows.Filter(securityOnly, showEnded);
        List<Rows.Row> rows = Rows.build(snap, filter, actions.self(), f);
        if (snap.items.isEmpty() && snap.lastListOkMs > 0) {
            content.addView(dimLine("The FAA lists no TFRs."));
            return;
        }
        for (Rows.Section sec : Rows.sections(rows))
            sectionView(sec);
    }

    private void sectionView(final Rows.Section sec) {
        final boolean collapsed = actions.isCollapsed(sec.box);
        TextView head = text((collapsed ? "▸  " : "▾  ")
                + sec.box.title.toUpperCase(java.util.Locale.US) + " · "
                + sec.rows.size(), 12, Theme.DIM, true);
        head.setLetterSpacing(0.12f);
        head.setPadding(0, dp(12), 0, dp(6));
        head.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                guard("section", new Runnable() {
                    @Override
                    public void run() {
                        actions.setCollapsed(sec.box, !collapsed);
                        render(true);
                    }
                });
            }
        });
        content.addView(head);
        if (collapsed)
            return;
        if (sec.rows.isEmpty())
            content.addView(dimLine(sec.box == Rows.Box.ACTIVE
                    ? "No TFR with a map graphic is active now."
                    : "None published."));
        for (Rows.Row r : sec.rows)
            content.addView(tfrRow(r));
    }

    private View tfrRow(final Rows.Row r) {
        LinearLayout row = new LinearLayout(ctx);
        row.setGravity(Gravity.CENTER_VERTICAL);
        boolean active = r.statusColor == Rows.ACTIVE_COLOR;
        row.setBackground(Theme.leftEdge(r.category.color, active,
                dp(4), dp(4)));
        row.setPadding(dp(12), dp(8), dp(10), dp(8));
        LinearLayout col = vbox();
        col.addView(text(r.title, 14, Theme.TEXT, true));
        col.addView(mono(r.status, 12, r.statusColor == Rows.ACTIVE_COLOR
                ? Theme.STOP
                : r.statusColor == Rows.PENDING_COLOR ? Theme.CAUTION
                        : Theme.DIM2));
        col.addView(text(r.subtitle, 12, Theme.DIM2, false));
        for (String n : r.notes)
            col.addView(text(n, 12, Theme.CAUTION, false));
        row.addView(col, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout right = vbox();
        right.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        if (!r.distance.isEmpty())
            right.addView(mono(r.distance, 13, Theme.TEXT));
        if (r.hasOutline) {
            TextView map = button("MAP", false, new Runnable() {
                @Override
                public void run() {
                    actions.goTo(r.id);
                }
            });
            map.setContentDescription("Show " + r.title + " on the map");
            map.setMinWidth(dp(72));
            right.addView(map);
        }
        row.addView(right);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                guard("tfr", new Runnable() {
                    @Override
                    public void run() {
                        showDetail(r.id);
                    }
                });
            }
        });
        return spaced(row, 4);
    }

    private void tfrDetail(Format f) {
        LinearLayout bar = new LinearLayout(ctx);
        bar.addView(button("‹  TFRs", false, new Runnable() {
            @Override
            public void run() {
                back();
            }
        }));
        Snapshot.Item it = snap == null ? null : snap.find(detailTfr);
        final String id = detailTfr;
        if (it != null && it.tfr != null && it.tfr.hasOutline())
            bar.addView(button("Show on map", false, new Runnable() {
                @Override
                public void run() {
                    actions.goTo(id);
                }
            }));
        content.addView(bar);
        TextView t = text(it == null ? "FDC " + detailTfr
                + " is no longer in the FAA list."
                : Rows.detail(it, snap.nowMs, f), 14, Theme.TEXT, false);
        t.setTextIsSelectable(true);
        t.setPadding(0, dp(10), 0, 0);
        content.addView(t);
    }

    // ---- GPS page --------------------------------------------------------------

    private void gpsPage(Format f) {
        LatLon at = actions.where();
        DailyGrid.Area area = GpsRows.area(gps, at);
        DailyGrid.Level lv = GpsRows.level(area);
        int c = gpsColor(lv);
        content.addView(section("GPS NEAR YOU · " + GpsMonitor.RADIUS_NM
                + " NM · YESTERDAY, FROM AIRCRAFT"));

        // Stoplight card
        LinearLayout card = new LinearLayout(ctx);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(area != null ? Theme.alert(c, dp(4), dp(1))
                : Theme.panel(Theme.BORDER, dp(4), dp(1), 0));
        card.setPadding(dp(12), dp(12), dp(12), dp(12));
        LinearLayout light = vbox();
        light.setGravity(Gravity.CENTER_HORIZONTAL);
        light.setMinimumWidth(dp(84));
        DailyGrid.Level[] order = { DailyGrid.Level.BAD,
                DailyGrid.Level.DEGRADED, DailyGrid.Level.GOOD };
        for (DailyGrid.Level o : order) {
            View dot = new View(ctx);
            GradientDrawable d = new GradientDrawable();
            d.setShape(GradientDrawable.OVAL);
            d.setColor(o == lv ? gpsColor(o) : Theme.UNLIT);
            d.setStroke(dp(1), o == lv ? gpsColor(o) : Theme.BORDER);
            dot.setBackground(d);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(18),
                    dp(18));
            lp.setMargins(0, 0, 0, dp(4));
            light.addView(dot, lp);
        }
        TextView w = text(area == null ? "…" : lv.word, 14, c, true);
        w.setLetterSpacing(0.12f);
        light.addView(w);
        card.addView(light);
        LinearLayout body = vbox();
        body.setPadding(dp(12), 0, 0, 0);
        if (area != null) {
            body.addView(text(GpsRows.headline(area), 16, Theme.TEXT, true));
            TextView sen = text(GpsRows.sentence(area), 13, Theme.TEXT, false);
            sen.setPadding(0, dp(4), 0, dp(4));
            body.addView(sen);
        } else {
            body.addView(text(at == null
                    ? "No position yet (yours or the map's)."
                    : "Waiting for the daily file…", 14, Theme.TEXT, true));
        }
        body.addView(mono(GpsRows.status(gps), 11,
                gps != null && (gps.error != null || gps.old()) ? Theme.CAUTION
                        : Theme.DIM2));
        card.addView(body, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        content.addView(spaced(card, 4));

        // Hours
        content.addView(section("HOURS WITH DEGRADED GPS NEARBY · UTC"));
        LinearLayout bars = new LinearLayout(ctx);
        bars.setGravity(Gravity.BOTTOM);
        bars.setBackground(Theme.panel(Theme.BORDER, dp(4), dp(1), 0));
        bars.setPadding(dp(8), dp(6), dp(8), dp(6));
        for (boolean on : GpsRows.hours(area)) {
            View bar = new View(ctx);
            bar.setBackgroundColor(on ? c : Theme.BORDER);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                    dp(on ? 24 : 2), 1f);
            lp.setMargins(dp(1), 0, dp(1), 0);
            bars.addView(bar, lp);
        }
        bars.setMinimumHeight(dp(36));
        content.addView(spaced(bars, 2));
        LinearLayout ticks = new LinearLayout(ctx);
        ticks.setPadding(dp(8), 0, dp(8), 0);
        for (String tk : new String[] { "00Z", "06Z", "12Z", "18Z", "24Z" })
            ticks.addView(mono(tk, 10, Theme.DIM), new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        content.addView(ticks);

        // Map layer
        content.addView(section("ON THE MAP"));
        content.addView(gpsToggle());
        LinearLayout legend = new LinearLayout(ctx);
        legend.setGravity(Gravity.CENTER_VERTICAL);
        legend.setPadding(dp(2), dp(2), 0, dp(4));
        addLegend(legend, Theme.CAUTION, "2–10%");
        addLegend(legend, Theme.STOP, "over 10% of aircraft degraded");
        content.addView(legend);
        content.addView(dimLine("Squares of 0.5 degrees (about 30 NM) anywhere "
                + "in the world where aircraft reported degraded GPS yesterday. "
                + "Tap one for its numbers."));

        // Flagged squares nearby
        if (area != null && !area.flagged.isEmpty()) {
            content.addView(section("DEGRADED SQUARES WITHIN "
                    + GpsMonitor.RADIUS_NM + " NM · " + area.flagged.size()));
            int shown = 0;
            for (final DailyGrid.Near n : area.flagged) {
                if (shown++ >= 30)
                    break;
                LinearLayout row = new LinearLayout(ctx);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setBackground(Theme.panel(Theme.BORDER, dp(4), dp(1), 0));
                row.setPadding(dp(10), dp(6), dp(10), dp(6));
                row.setMinimumHeight(dp(44));
                row.addView(chip(n.square.level == DailyGrid.Level.BAD ? "HIGH"
                        : "MED", gpsColor(n.square.level)));
                TextView t = mono(GpsRows.row(n, at), 12, Theme.TEXT);
                t.setPadding(dp(10), 0, 0, 0);
                row.addView(t, new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                row.setClickable(true);
                row.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        guard("square", new Runnable() {
                            @Override
                            public void run() {
                                LatLon ce = n.square.center();
                                actions.panTo(ce.lat, ce.lon);
                            }
                        });
                    }
                });
                content.addView(spaced(row, 4));
            }
        }

        content.addView(section("PLANNED GPS TESTS · FAA NOTAMS"));
        TextView planned = text("Military GPS interference tests (area, "
                + "altitude, times) will appear here once FAA NOTAMs are added.",
                13, Theme.DIM2, false);
        planned.setBackground(Theme.panel(Theme.BORDER, dp(4), dp(1), 0));
        planned.setPadding(dp(12), dp(10), dp(12), dp(10));
        content.addView(spaced(planned, 4));

        content.addView(section("HOW THIS WORKS"));
        // Wording as in the 1.2 user manual (it matches the published
        // file's method; the last 1.2 test build still had older text).
        content.addView(dimLine("Aircraft broadcast how accurate their GPS "
                + "position is (ADS-B). Every day, S2Underground's "
                + "gps-quality-daily reads the previous day of the whole sky "
                + "from adsb.lol and marks the squares where aircraft in the "
                + "air reported position accuracy and integrity below the "
                + "ADS-B Out minimums for 30 s or more, confirmed by another "
                + "aircraft within the hour. Parked aircraft, radar "
                + "rebroadcasts, uncertified receivers and receivers faulty "
                + "all day are left out. Percent = (bad - 1) / aircraft, as on "
                + "GPSJam: 2-10% medium, over 10% high. Measured at altitude: "
                + "on the ground the effect is usually smaller; it can't tell "
                + "jamming from spoofing or a test."));
        content.addView(dimLine("Every device downloads the same file once a "
                + "day (about 100 KB): nothing about you or your map is sent. "
                + "Kept on the device for offline use. "
                + (gps != null && gps.grid != null
                        && !gps.grid.attribution.isEmpty()
                                ? gps.grid.attribution
                                : "Contains data from adsb.lol (ODbL 1.0).")));
    }

    private void addLegend(LinearLayout l, int color, String label) {
        View sw = new View(ctx);
        sw.setBackgroundColor(color);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(12),
                dp(12));
        lp.setMargins(0, 0, dp(5), 0);
        l.addView(sw, lp);
        TextView t = text(label, 11, Theme.DIM2, false);
        t.setPadding(0, 0, dp(12), 0);
        l.addView(t);
    }

    // ---- Map layers page ---------------------------------------------------------

    private void layersPage(Format f) {
        content.addView(dimLine("Permanent and long-term airspace from the FAA, "
                + "drawn for the area on screen. Each layer is downloaded when "
                + "first switched on and saved on this device for offline use. "
                + "Tap an area on the map for its details."));
        AirLayer.Group g = null;
        for (final AirLayer l : AirLayer.values()) {
            if (l.group != g) {
                g = l.group;
                content.addView(section(g.title));
            }
            final boolean on = airOn(l);
            LinearLayout row = new LinearLayout(ctx);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(Theme.panel(Theme.BORDER, dp(4), dp(1), 0));
            row.setPadding(dp(10), dp(6), dp(6), dp(6));
            row.setMinimumHeight(dp(52));
            View sw = new View(ctx);
            GradientDrawable d = new GradientDrawable();
            d.setColor(l.fill);
            d.setStroke(dp(2), l.stroke);
            d.setCornerRadius(dp(2));
            sw.setBackground(d);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(dp(14),
                    dp(14));
            slp.setMargins(0, 0, dp(10), 0);
            row.addView(sw, slp);
            LinearLayout col = vbox();
            col.addView(text(l.title, 14, Theme.TEXT, true));
            String sub = layerSub(l, f);
            boolean bad = sub.startsWith("!");
            col.addView(mono(bad ? sub.substring(1) : sub, 11,
                    bad ? Theme.CAUTION : Theme.DIM2));
            row.addView(col, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView b = button(on ? "ON" : "OFF", on, new Runnable() {
                @Override
                public void run() {
                    actions.setAirLayer(l, !on);
                }
            });
            b.setMinWidth(dp(72));
            row.addView(b);
            content.addView(spaced(row, 4));
        }
        LinearLayout bar = new LinearLayout(ctx);
        bar.setPadding(0, dp(8), 0, 0);
        bar.addView(button("Update now", false, new Runnable() {
            @Override
            public void run() {
                actions.refreshAirspace();
            }
        }));
        content.addView(bar);
        content.addView(dimLine("Source: FAA aeronautical data (ADDS), the data "
                + "behind the FAA's charts. Saved copies are refreshed weekly "
                + "while switched on. Restricted areas and MOAs are only active "
                + "at published times or by NOTAM: tap one for its schedule. "
                + "Drone ceilings: download by area, zoomed in, kept 28 days."));
    }

    /** A layer's status line; a leading "!" marks an error. */
    private String layerSub(AirLayer l, Format f) {
        AirspaceSnapshot.Status st = air == null ? null : air.status.get(l);
        if (st == null || !st.on)
            return l.tiled() ? "BY AREA · ZOOMED IN" : "OFF";
        if (st.error != null)
            return "!" + st.error.toUpperCase(Locale.US);
        if (l.tiled()) {
            if (!st.note.isEmpty())
                return st.note.toUpperCase(Locale.US);
            return st.count < 0 ? "LOADING…" : st.count + " GRID SQUARES IN VIEW";
        }
        if (st.count < 0)
            return "DOWNLOADING…";
        return st.count + (st.count == 1 ? " AREA" : " AREAS") + " · SAVED "
                + f.zuluWithDate(st.okMs).toUpperCase(Locale.US);
    }

    private void airDetail(Format f) {
        final AirFeature a = air == null ? null : air.find(detailAir);
        LinearLayout bar = new LinearLayout(ctx);
        bar.addView(button("‹  Map layers", false, new Runnable() {
            @Override
            public void run() {
                back();
            }
        }));
        if (a != null)
            bar.addView(button("Show on map", false, new Runnable() {
                @Override
                public void run() {
                    actions.zoomTo(a.south, a.west, a.north, a.east);
                }
            }));
        content.addView(bar);
        if (a == null) {
            content.addView(dimLine("This area is no longer loaded (its layer "
                    + "was switched off or the map moved)."));
            return;
        }
        TextView name = text(a.name, 17, Theme.TEXT, true);
        name.setPadding(0, dp(10), 0, dp(2));
        content.addView(name);
        content.addView(text(a.kind, 14, Theme.DIM2, false));
        if (!a.vertical.isEmpty()) {
            TextView v = mono(a.vertical, 14, Theme.TEXT);
            v.setPadding(0, dp(8), 0, dp(4));
            content.addView(v);
        }
        StringBuilder b = new StringBuilder();
        for (String d : a.details)
            b.append(d).append('\n');
        AirspaceSnapshot.Status st = air.status.get(a.layer);
        b.append("\nSource: FAA aeronautical data");
        if (st != null && st.okMs > 0)
            b.append(", saved ").append(f.zuluWithDate(st.okMs));
        b.append(". Check current NOTAMs before flying: activation, times and "
                + "temporary changes are published there.");
        TextView t = text(b.toString(), 14, Theme.TEXT, false);
        t.setTextIsSelectable(true);
        t.setPadding(0, dp(6), 0, 0);
        content.addView(t);
    }

    // ---- NOTAMs page ----------------------------------------------------------

    private void notamPage() {
        content.addView(section("NOTAMS · WITH YOUR OWN FAA KEY"));
        LinearLayout card = vbox();
        card.setBackground(Theme.panel(Theme.BORDER, dp(4), dp(1), 0));
        card.setPadding(dp(12), dp(12), dp(12), dp(12));
        card.addView(text("Critical NOTAMs near you and nation-wide (GPS "
                + "interference tests, ATC and navaid outages, airport "
                + "closures, airspace) are planned for a coming version.", 14,
                Theme.TEXT, false));
        TextView how = text("They come from the FAA's NOTAM service, which "
                + "needs a free key of your own: email NOTAMS@faa.gov to "
                + "request a client ID and secret. You will be able to enter "
                + "them here; they will stay on this device.", 13, Theme.DIM2,
                false);
        how.setPadding(0, dp(8), 0, 0);
        card.addView(how);
        content.addView(card);
        content.addView(dimLine("Until then, TFRs, national and airport status, "
                + "GPS quality and the airspace layers need no key."));
    }

    // ---- view helpers ----------------------------------------------------------

    private View footer() {
        TextView t = text("For awareness only. Not for navigation or flight "
                + "planning. The NOTAM and advisory text is the authority. "
                + "Verify at tfr.faa.gov, nasstatus.faa.gov or with Flight "
                + "Service (1-800-WX-BRIEF) before any flight, including "
                + "drones.", 11, Theme.DIM, false);
        t.setPadding(0, dp(16), 0, dp(4));
        return t;
    }

    private View section(String s) {
        TextView t = text(s, 11, Theme.DIM, true);
        t.setLetterSpacing(0.15f);
        t.setPadding(0, dp(14), 0, dp(6));
        return t;
    }

    private TextView dimLine(String s) {
        TextView t = text(s, 13, Theme.DIM2, false);
        t.setPadding(0, dp(4), 0, dp(4));
        return t;
    }

    private TextView warn(String s) {
        TextView t = text(s, 13, Theme.CAUTION, false);
        t.setPadding(0, dp(2), 0, dp(2));
        return t;
    }

    private View toggleRow(String label, boolean on, boolean enabled,
            final Runnable click) {
        LinearLayout row = new LinearLayout(ctx);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Theme.panel(Theme.BORDER, dp(4), dp(1), 0));
        row.setPadding(dp(12), dp(4), dp(6), dp(4));
        row.setMinimumHeight(dp(48));
        TextView l = text(label, 14, enabled ? Theme.TEXT : Theme.DIM, true);
        row.addView(l, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView b = button(on ? "ON" : "OFF", on, click);
        b.setEnabled(enabled);
        b.setAlpha(enabled ? 1f : 0.4f);
        b.setMinWidth(dp(72));
        row.addView(b);
        return spaced(row, 4);
    }

    private TextView choice(String label, boolean selected,
            final Runnable click) {
        TextView b = button(label, selected, click);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        return b;
    }

    private LinearLayout.LayoutParams weight() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(0, 0, dp(4), 0);
        return lp;
    }

    /** Button in the house style: outlined, or inverted when selected. */
    private TextView button(String label, boolean selected,
            final Runnable click) {
        TextView b = text(label, 13, selected ? Theme.BG : Theme.TEXT, true);
        b.setGravity(Gravity.CENTER);
        b.setLetterSpacing(0.06f);
        b.setMinHeight(dp(44));
        b.setPadding(dp(12), 0, dp(12), 0);
        b.setBackground(selected ? Theme.fill(Theme.TEXT, dp(4))
                : Theme.panel(Theme.BORDER, dp(4), dp(1), 0));
        b.setClickable(true);
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                guard("button", click);
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(2), dp(6), dp(2));
        b.setLayoutParams(lp);
        return b;
    }

    private TextView squareButton(String glyph) {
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

    private View spaced(View v, int bottomDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dp(bottomDp));
        v.setLayoutParams(lp);
        return v;
    }

    private void guard(String what, Runnable r) {
        try {
            r.run();
        } catch (RuntimeException e) {
            Log.e(TAG, "display error while " + what, e);
            try {
                content.removeAllViews();
                content.addView(warn("Display error while " + what + ": "
                        + e.getClass().getSimpleName()
                        + ". Please report it."));
                lastSig = null;
            } catch (RuntimeException ignored) {
                // nothing more we can do safely
            }
        }
    }

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v,
                ctx.getResources().getDisplayMetrics()));
    }

    private LinearLayout vbox() {
        LinearLayout l = new LinearLayout(ctx);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(ctx);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold)
            t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private TextView mono(String s, float sp, int color) {
        TextView t = text(s, sp, color, false);
        t.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        return t;
    }

    /** House palette (WX-TAK "C", charcoal instrument panel). */
    static final class Theme {
        static final int BG = 0xFF111316;
        static final int PANEL = 0xFF16191D;
        static final int BORDER = 0xFF2B3138;
        static final int TEXT = 0xFFE6E9ED;
        static final int DIM = 0xFF8D96A1;
        static final int DIM2 = 0xFFC3CAD2;
        static final int GO = 0xFF5FB37A;
        static final int CAUTION = 0xFFD9A441;
        static final int STOP = 0xFFD9615A;
        /** Unlit stoplight lamp. */
        static final int UNLIT = 0xFF22262B;

        static GradientDrawable fill(int color, int radius) {
            GradientDrawable d = new GradientDrawable();
            d.setColor(color);
            d.setCornerRadius(radius);
            return d;
        }

        /** Panel with a 1 px border; a coloured border when topPx > 0. */
        static GradientDrawable panel(int border, int radius, int stroke,
                int topPx) {
            GradientDrawable d = new GradientDrawable();
            d.setColor(PANEL);
            d.setCornerRadius(radius);
            d.setStroke(topPx > 0 ? Math.max(stroke, topPx / 2) : stroke,
                    topPx > 0 ? border : BORDER);
            return d;
        }

        /** Alert panel: tinted background, coloured border. */
        static GradientDrawable alert(int color, int radius, int stroke) {
            GradientDrawable d = new GradientDrawable();
            int r = (color >> 16) & 0xFF, g = (color >> 8) & 0xFF,
                    b = color & 0xFF;
            d.setColor(0xFF000000 | ((0x11 + r / 8) << 16)
                    | ((0x13 + g / 10) << 8) | (0x16 + b / 12));
            d.setCornerRadius(radius);
            d.setStroke(Math.max(stroke, 2), color);
            return d;
        }

        /** TFR row: panel, solid (active) or dashed category border. */
        static GradientDrawable leftEdge(int color, boolean solid, int radius,
                int width) {
            GradientDrawable d = new GradientDrawable();
            d.setColor(PANEL);
            d.setCornerRadius(radius);
            if (solid)
                d.setStroke(width / 2, color);
            else
                d.setStroke(width / 2, color, width * 2, width);
            return d;
        }
    }
}
