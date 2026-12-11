package com.atakmap.android.tfr.plugin.core.app;

import com.atakmap.android.tfr.plugin.core.Boundary;
import com.atakmap.android.tfr.plugin.core.Geo;
import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.Schedule;
import com.atakmap.android.tfr.plugin.core.Tfr;
import com.atakmap.android.tfr.plugin.core.TfrArea;
import com.atakmap.android.tfr.plugin.core.engine.NasSnapshot;
import com.atakmap.android.tfr.plugin.core.engine.Snapshot;
import com.atakmap.android.tfr.plugin.core.nas.AirportEvent;
import com.atakmap.android.tfr.plugin.core.nas.National;
import com.atakmap.android.tfr.plugin.core.port.Notifier;
import com.atakmap.android.tfr.plugin.core.port.PositionSource;
import com.atakmap.android.tfr.plugin.core.port.Settings;
import com.atakmap.android.tfr.plugin.core.present.Format;

import java.util.HashSet;
import java.util.Set;

/**
 * TFR-TAK's notifications (1.2's, moved out of the ATAK plugin): newly
 * posted TFRs within the alert distance of you, national Command Center
 * events first seen now, and airport ground stops and closures near you.
 * The position and the alert distance are asked when 1.2 asked them.
 */
public final class Alerts {

    /** Notification ids: base + 0-999 new TFRs, + 500 national, + 600-899 airports. */
    public static final int NOTIFY_BASE = 0x7F70;

    private final PositionSource position;
    private final Settings settings;
    private final Notifier out;
    private final Set<String> alertedAirports = new HashSet<>();
    private boolean nasFirst = true;

    public Alerts(PositionSource position, Settings settings, Notifier out) {
        this.position = position;
        this.settings = settings;
        this.out = out;
    }

    /** Newly posted TFRs ({@link Snapshot#newIds}) within the alert distance of you. */
    public void newTfrs(Snapshot s, boolean securityOnly, Format f) {
        LatLon self = position.self();
        if (self == null)
            return;
        int nm = settings.getInt(Prefs.ALERT_NM, Prefs.DEFAULT_ALERT_NM);
        if (nm <= 0)
            return;
        for (String id : s.newIds) {
            Snapshot.Item it = s.find(id);
            if (it == null || it.tfr == null)
                continue;
            Tfr t = it.tfr;
            if (securityOnly && !t.category.isSecurity())
                continue;
            if (t.stateAt(s.nowMs) == Schedule.State.EXPIRED)
                continue;
            double best = Double.NaN;
            for (TfrArea a : t.areas)
                if (a.hasOutline()) {
                    double d = Boundary.distanceTo(a.outline, self);
                    if (Double.isNaN(best) || d < best)
                        best = d;
                }
            if (Double.isNaN(best) || best > nm * Geo.METERS_PER_NM)
                continue;
            Schedule.State st = t.stateAt(s.nowMs);
            String when = st == Schedule.State.ACTIVE ? "active now"
                    : "starts " + f.when(t.nextChange(s.nowMs));
            String title = "New TFR: " + t.category.label + ", "
                    + Format.distance(best)
                    + (best <= 0 ? " your position" : " from you");
            String msg = t.place() + " · FDC " + t.id + " · " + when;
            out.post(NOTIFY_BASE + Math.abs(id.hashCode() % 1000), true, title, msg);
        }
    }

    /**
     * National Command Center events first seen now (not on the first
     * load), and airport ground stops / closures within the alert distance
     * that weren't there before. Not for the saved copy read at start-up.
     */
    public void nas(NasSnapshot s, Format f) {
        for (National.Event e : s.newNational) {
            String title = (e.kind.severe ? "NATIONAL: " : "National: ")
                    + e.advisory.title;
            String msg = "FAA Command Center advisory " + e.advisory.number
                    + (e.text != null && e.text.eventEndMs > 0
                            ? " · planned to " + f.zulu(e.text.eventEndMs)
                            : "");
            out.post(NOTIFY_BASE + 500 + e.kind.ordinal(), e.kind.severe, title, msg);
        }
        int nm = settings.getInt(Prefs.ALERT_NM, Prefs.DEFAULT_ALERT_NM);
        LatLon self = position.self();
        if (s.airportsOkMs <= 0)
            return; // no airport data yet: nothing to compare against
        boolean first = nasFirst;
        nasFirst = false;
        Set<String> now = new HashSet<>();
        for (AirportEvent e : s.airports) {
            if (e.type != AirportEvent.Type.GROUND_STOP
                    && !(e.type == AirportEvent.Type.CLOSED && !e.partial))
                continue;
            now.add(e.key());
            if (first || alertedAirports.contains(e.key()) || self == null
                    || nm <= 0 || Double.isNaN(e.lat))
                continue;
            double d = Geo.distance(self, new LatLon(e.lat, e.lon));
            if (d > nm * Geo.METERS_PER_NM)
                continue;
            out.post(NOTIFY_BASE + 600 + Math.abs(e.key().hashCode() % 300), true,
                    e.type.label + ": " + e.airport + ", "
                            + Format.distance(d) + " from you",
                    e.what + (e.reason.isEmpty() ? "" : " · " + e.reason));
        }
        alertedAirports.retainAll(now);
        alertedAirports.addAll(now);
    }
}
