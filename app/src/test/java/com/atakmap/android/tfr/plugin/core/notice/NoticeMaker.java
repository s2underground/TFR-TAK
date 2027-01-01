package com.atakmap.android.tfr.plugin.core.notice;

import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.Schedule;

/** Made-up notices for tests: a circle somewhere, in force from a time on. */
public final class NoticeMaker {

    private NoticeMaker() {
    }

    public static Notice circle(Feed f, String id, Notice.Kind kind, String place, LatLon at,
            double nm, long fromMs, long toMs) {
        Notice.Draft d = draft(f, id, place, fromMs, toMs);
        d.kind = kind;
        d.areas.addAll(Outlines.circle(at, nm));
        d.fit = com.atakmap.android.tfr.plugin.core.region.AreaReader.Fit.COORDINATES;
        d.text = "TEXT OF " + id;
        return d.build();
    }

    /** Listed, its text not read yet. */
    public static Notice unread(Feed f, String id, String place) {
        return draft(f, id, place, 0, 0).build();
    }

    /** Read, but it gives no area. */
    public static Notice placeless(Feed f, String id, String place, long fromMs) {
        Notice.Draft d = draft(f, id, place, fromMs, Schedule.FOREVER);
        d.text = "TEXT OF " + id;
        return d.build();
    }

    private static Notice.Draft draft(Feed f, String id, String place, long from, long to) {
        Notice.Draft d = new Notice.Draft(f, id, "REF " + id);
        d.place = place;
        d.fromMs = from;
        d.toMs = to;
        return d;
    }
}
