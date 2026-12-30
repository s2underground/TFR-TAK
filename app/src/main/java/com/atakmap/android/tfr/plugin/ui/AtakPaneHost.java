package com.atakmap.android.tfr.plugin.ui;

import android.content.Context;

import com.atakmap.android.tfr.plugin.core.app.TfrApp;
import com.atakmap.android.tfr.plugin.core.engine.AirspaceSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.GpsSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.NasSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.NoticeSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.Snapshot;
import com.atakmap.android.tfr.plugin.core.port.Clock;
import com.atakmap.android.tfr.plugin.core.port.PaneHost;

import gov.tak.api.ui.IHostUIService;
import gov.tak.api.ui.PaneBuilder;

/** The pane as an ATAK side pane: {@link TfrPane} in a {@link gov.tak.api.ui.Pane}. */
public final class AtakPaneHost implements PaneHost {

    private final Context pluginContext;
    private final IHostUIService ui;
    private final Clock clock;

    /** ui null: ATAK gave no UI service, so no pane can be shown. */
    public AtakPaneHost(Context pluginContext, IHostUIService ui, Clock clock) {
        this.pluginContext = pluginContext;
        this.ui = ui;
        this.clock = clock;
    }

    @Override
    public boolean canShow() {
        return ui != null;
    }

    @Override
    public PaneHost.Pane create(TfrApp.Host host, boolean onMap, boolean labels,
            boolean securityOnly, boolean showEnded, boolean gpsLayer) {
        TfrPane c = new TfrPane(pluginContext, host, clock, onMap, labels, securityOnly,
                showEnded, gpsLayer);
        gov.tak.api.ui.Pane p = new PaneBuilder(c.getView())
                .setMetaValue(gov.tak.api.ui.Pane.RELATIVE_LOCATION,
                        gov.tak.api.ui.Pane.Location.Default)
                .setMetaValue(gov.tak.api.ui.Pane.PREFERRED_WIDTH_RATIO, 0.45D)
                .setMetaValue(gov.tak.api.ui.Pane.PREFERRED_HEIGHT_RATIO, 0.6D)
                .build();
        return new Side(c, p);
    }

    private final class Side implements PaneHost.Pane {
        private final TfrPane c;
        private final gov.tak.api.ui.Pane pane;

        Side(TfrPane c, gov.tak.api.ui.Pane pane) {
            this.c = c;
            this.pane = pane;
        }

        @Override
        public void update(Snapshot s) {
            c.update(s);
        }

        @Override
        public void updateNas(NasSnapshot s) {
            c.updateNas(s);
        }

        @Override
        public void updateGps(GpsSnapshot s) {
            c.updateGps(s);
        }

        @Override
        public void updateAirspace(AirspaceSnapshot s) {
            c.updateAirspace(s);
        }

        @Override
        public void updateNotices(NoticeSnapshot s) {
            c.updateNotices(s);
        }

        @Override
        public void showPage(int page) {
            c.showPage(page);
        }

        @Override
        public void showDetail(String tfrId) {
            c.showDetail(tfrId);
        }

        @Override
        public void showAirDetail(String featureUid) {
            c.showAirDetail(featureUid);
        }

        @Override
        public void showNotice(String id) {
            c.showNotice(id);
        }

        @Override
        public boolean isVisible() {
            return ui.isPaneVisible(pane);
        }

        @Override
        public void show(final PaneHost.Visibility v) {
            ui.showPane(pane, new IHostUIService.IPaneLifecycleListener() {
                @Override
                public void onPaneVisible(boolean visible) {
                    v.changed(visible);
                }

                @Override
                public void onPaneClose() {
                    v.changed(false);
                }
            });
        }

        @Override
        public void close() {
            if (ui.isPaneVisible(pane))
                ui.closePane(pane);
        }
    }
}
