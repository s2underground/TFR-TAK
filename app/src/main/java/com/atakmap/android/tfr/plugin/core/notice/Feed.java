package com.atakmap.android.tfr.plugin.core.notice;

/**
 * Where airspace notices other than TFRs come from. Each is read on its own
 * schedule, has its own switch on the map, and says for itself when it is off,
 * old or not answering. None needs a key.
 */
public enum Feed {

    /** Bans and warnings for U.S. operators in other countries' airspace (KICZ NOTAMs). */
    OVERSEAS("Overseas security notices", "Overseas", "FAA", Notice.Kind.PROHIBITION, 15, 60, 0,
            "www.faa.gov/air_traffic/publications/us_restrictions",
            "Bans and warnings for U.S. operators and U.S.-registered aircraft in other "
                    + "countries' airspace. International NOTAMs, not TFRs: the TFR list never "
                    + "has them."),
    /** EASA Conflict Zone Information Bulletins. */
    EUROPE("European conflict zone bulletins", "Conflict", "EASA", Notice.Kind.CONFLICT, 60, 360, 0,
            "www.easa.europa.eu/en/domains/air-operations/czibs",
            "Airspace the European Union Aviation Safety Agency advises airlines to avoid or "
                    + "take care in. (c) European Union Aviation Safety Agency."),
    /** NGA navigational warnings: rocket launches, missile and gunnery areas, falling debris. */
    RANGES("Rocket, missile and firing areas", "Rockets", "NGA", Notice.Kind.ROCKET, 60, 360, 60,
            "msi.nga.mil",
            "Rocket launches, falling space debris, missile and gunnery areas over the world's "
                    + "seas, from the National Geospatial-Intelligence Agency's warnings to "
                    + "ships. Updated daily by the NGA. A matching NOTAM usually exists; this "
                    + "is not it."),
    /** Military GPS interference tests. */
    GPS_TESTS("GPS jamming tests", "GPS tests", "U.S. Coast Guard", Notice.Kind.GPS_TEST, 180,
            1440, 0, "navcen.uscg.gov",
            "Planned U.S. military tests that can make GPS unreliable. The circle is the "
                    + "largest distance given, at the altitude shown."),
    /** The United Kingdom's NOTAMs: restrictions and warnings. */
    UK("UK airspace NOTAMs", "UK", "NATS", Notice.Kind.RESTRICTION, 60, 360, 12,
            "pibs.nats.co.uk",
            "Restricted, danger and warning areas in the United Kingdom's airspace for the "
                    + "next 7 days. Aerodrome, obstacle and radio notices are left out."),
    /** SIGMETs worldwide; U.S. convective SIGMETs, AIRMETs and center advisories. */
    WEATHER("Aviation weather warnings", "Weather", "NOAA", Notice.Kind.SIGMET, 15, 60, 0,
            "aviationweather.gov",
            "SIGMETs worldwide (thunderstorms, turbulence, icing, volcanic ash, cyclones) and "
                    + "U.S. AIRMETs and center weather advisories.");

    /** "Rocket, missile and firing areas" */
    public final String title;
    /** One word for a small button. */
    public final String tab;
    /** Who publishes it. */
    public final String publisher;
    /** Its colour in lists is this kind's. */
    public final Notice.Kind kind;
    public final long pollMs;
    /** Not read for this long: say so. */
    public final long staleMs;
    /** The publisher has not updated it for this long: say so; 0 = it doesn't tell. */
    public final long dormantMs;
    public final String source;
    /** What it is, for the page. */
    public final String about;

    Feed(String title, String tab, String publisher, Notice.Kind kind, int pollMin, int staleMin,
            int dormantHours, String source, String about) {
        this.title = title;
        this.tab = tab;
        this.publisher = publisher;
        this.kind = kind;
        this.pollMs = pollMin * 60_000L;
        this.staleMs = staleMin * 60_000L;
        this.dormantMs = dormantHours * 3600_000L;
        this.source = source;
        this.about = about;
    }

    /** By name; null if there is none. */
    public static Feed of(String name) {
        for (Feed f : values())
            if (f.name().equals(name))
                return f;
        return null;
    }
}
