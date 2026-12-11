package com.atakmap.android.tfr.plugin.core.present;

import com.atakmap.android.tfr.plugin.core.Geo;
import com.atakmap.android.tfr.plugin.core.LatLon;
import com.atakmap.android.tfr.plugin.core.engine.GpsMonitor;
import com.atakmap.android.tfr.plugin.core.engine.GpsSnapshot;
import com.atakmap.android.tfr.plugin.core.gps.DailyGrid;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Locale;
import java.util.TimeZone;

/** Pure text for the GPS page: the stoplight, the headline and the rows. */
public final class GpsRows {

    private GpsRows() {
    }

    /** The area around a point, or null when there is no file or position yet. */
    public static DailyGrid.Area area(GpsSnapshot s, LatLon at) {
        if (s == null || s.grid == null || at == null) {
            return null;
        }
        return s.grid.area(at, GpsMonitor.RADIUS_NM);
    }

    public static DailyGrid.Level level(DailyGrid.Area a) {
        return a == null ? DailyGrid.Level.UNKNOWN : a.level;
    }

    /** "Wed 10 Dec" for the file's UTC date. */
    public static String day(DailyGrid g) {
        try {
            SimpleDateFormat in = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            in.setTimeZone(TimeZone.getTimeZone("UTC"));
            SimpleDateFormat out = new SimpleDateFormat("EEE d MMM", Locale.US);
            out.setTimeZone(TimeZone.getTimeZone("UTC"));
            return out.format(in.parse(g.date));
        } catch (ParseException e) {
            return g.date;
        }
    }

    public static String headline(DailyGrid.Area a) {
        int flagged = a.medium + a.high;
        if (flagged == 0) {
            return a.squares == 0 ? "No aircraft data near you"
                    : "No degraded GPS reported near you";
        }
        StringBuilder b = new StringBuilder();
        if (a.high > 0) {
            b.append(a.high).append(" high");
        }
        if (a.high > 0 && a.medium > 0) {
            b.append(", ");
        }
        if (a.medium > 0) {
            b.append(a.medium).append(" medium");
        }
        b.append(flagged == 1 ? " square" : " squares");
        return b.toString();
    }

    public static String sentence(DailyGrid.Area a) {
        if (a.level == DailyGrid.Level.UNKNOWN) {
            return "No aircraft flew close enough to you yesterday to judge "
                    + "(at least 3 per square are needed).";
        }
        if (a.nearest == null) {
            return "Aircraft within " + GpsMonitor.RADIUS_NM
                    + " NM of you reported good GPS all day yesterday.";
        }
        DailyGrid.Square s = a.nearest.square;
        // (1.2 printed "at your position , 40%": fixed.)
        String where = a.nearest.distanceM <= 0 ? "at your position"
                : Format.distance(a.nearest.distanceM) + " away";
        return String.format(Locale.US,
                "Nearest: %s, %.0f%% of %d aircraft degraded, %s. Within %d NM.",
                where, s.percent, s.aircraft, DailyGrid.hours(s.hours),
                GpsMonitor.RADIUS_NM);
    }

    public static String row(DailyGrid.Near n, LatLon at) {
        DailyGrid.Square s = n.square;
        String where = n.distanceM <= 0 ? "here"
                : Format.distance(n.distanceM) + " " + compass(Geo.azimuth(at, s.center()));
        return String.format(Locale.US, "%s · %.0f%% of %d · %s",
                where, s.percent, s.aircraft, DailyGrid.hours(s.hours));
    }

    static String compass(double az) {
        String[] p = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        double a = ((az % 360) + 360) % 360;
        return p[(int) Math.round(a / 45) % 8];
    }

    public static String status(GpsSnapshot s) {
        if (s == null) {
            return "Starting…";
        }
        if (s.grid == null) {
            return s.error != null ? s.error : "Downloading the daily file…";
        }
        String b = "AIRCRAFT · " + day(s.grid).toUpperCase(Locale.US) + " (UTC)"
                + (s.old() ? " · OLD" : "");
        return s.error != null ? b + " · " + s.error : b;
    }

    /** The 24 UTC hours the flagged squares near you were degraded. */
    public static boolean[] hours(DailyGrid.Area a) {
        boolean[] out = new boolean[24];
        if (a != null) {
            for (int h = 0; h < 24; h++) {
                out[h] = (a.hours & (1 << h)) != 0;
            }
        }
        return out;
    }
}
