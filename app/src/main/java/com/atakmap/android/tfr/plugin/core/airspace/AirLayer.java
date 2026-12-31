package com.atakmap.android.tfr.plugin.core.airspace;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The permanent FAA airspace layers the user can switch on and off (1.2).
 *
 * <p>Every layer comes from the FAA's public ArcGIS feature services on
 * services6.arcgis.com (no key). A layer is either downloaded whole, in pages
 * (most of them), or, for the drone facility grid, per map view in tiles,
 * because the grid has hundreds of thousands of cells nationwide.
 *
 * <p>Query fragments are fixed here and checked against a strict character set,
 * so nothing a user or the network sends can change what is asked for.
 */
public enum AirLayer {

    PROHIBITED("Prohibited areas", Group.CLOSURES, true,
            0xFFD9615A, 0x40D9615A, Line.SOLID,
            src("Prohibited_Areas", "1%3D1", SUA_FIELDS(), 0.0005)),
    SPECIAL_RULES("DC SFRA and special rules areas", Group.CLOSURES, true,
            0xFFD9615A, 0x1AD9615A, Line.DASHED,
            src("Boundary_Airspace",
                    "LOCAL_TYPE+IN+(%27SFRA%27,%27SPEC_AT_RULES%27)",
                    BOUNDARY_FIELDS(), 0.0005)),
    DEFENSE("National defense and security areas", Group.CLOSURES, true,
            0xFFE0533F, 0x14E0533F, Line.DOTTED,
            src("National_Defense_Airspace_TFR_Areas", "1%3D1",
                    "NAME,TYPE_CODE,LOCAL_TYPE,WKHR_RMK,CITY,STATE", 0.0005),
            src("Boundary_Airspace", "LOCAL_TYPE%3D%27NAT_SEC_AREA%27",
                    BOUNDARY_FIELDS(), 0.0005)),
    RESTRICTED("Restricted areas", Group.CLOSURES, false,
            0xFFE08A3C, 0x26E08A3C, Line.SOLID,
            src("Special_Use_Airspace", "TYPE_CODE+IN+(%27R%27,%27D%27)",
                    SUA_FIELDS(), 0.001)),
    MOA_W_A("MOAs, warning and alert areas", Group.CLOSURES, false,
            0xFF9C6BD9, 0x109C6BD9, Line.DASHED,
            src("Special_Use_Airspace",
                    "TYPE_CODE+IN+(%27MOA%27,%27W%27,%27A%27)",
                    SUA_FIELDS(), 0.002)),
    /** Fetched per map view (tiles), not whole: see {@link #tiled()}. */
    UAS_GRID("Drone ceilings near airports", Group.DRONES, false,
            0xFF4F8FD9, 0x224F8FD9, Line.SOLID,
            src("FAA_UAS_FacilityMap_Data", null,
                    "CEILING,APT1_FAAID,APT1_NAME,APT1_LAANC,AIRSPACE_1", 0)),
    UAS_NATSEC("National security drone restrictions", Group.DRONES, false,
            0xFFD9615A, 0x40D9615A, Line.SOLID,
            src("Part_Time_National_Security_UAS_Flight_Restrictions", "1%3D1",
                    "Base,Facility,Reason,State,Floor,Ceiling,ALERTYPE,ADVISENOTE",
                    0)),
    STADIUMS("Stadiums (game-day restriction)", Group.DRONES, false,
            0xFFD9C441, 0x00D9C441, Line.DASHED,
            src("Stadiums", "1%3D1", "NAME,CITY,STATE,STATUS_CODE", 0)),
    CLASS_BCD("Class B, C and D", Group.AIRSPACE, false,
            0xFF4F8FD9, 0, Line.SOLID,
            src("Class_Airspace",
                    "LOCAL_TYPE+IN+(%27CLASS_B%27,%27CLASS_C%27,%27CLASS_D%27)",
                    "NAME,IDENT,CLASS,LOCAL_TYPE,UPPER_DESC,UPPER_VAL,UPPER_UOM,"
                            + "UPPER_CODE,LOWER_DESC,LOWER_VAL,LOWER_UOM,LOWER_CODE,"
                            + "WKHR_RMK",
                    0.001)),
    /** Of the U.S. and its neighbours, as the FAA publishes them. */
    ADIZ("Air defense zones (ADIZ)", Group.AIRSPACE, true,
            0xFFC25BB8, 0, Line.DOTTED,
            src("Boundary_Airspace", "TYPE_CODE%3D%27ADIZ%27",
                    "NAME,IDENT,TYPE_CODE,COUNTRY,REMARKS", 0.005)),
    FIR("Flight regions (FIRs), U.S. and Pacific", Group.AIRSPACE, false,
            0xFF6FA8A0, 0, Line.DASHED,
            src("Boundary_Airspace", "TYPE_CODE%3D%27FIR%27",
                    "NAME,IDENT,TYPE_CODE,COUNTRY,REMARKS", 0.01)),
    ARTCC("ATC centers (ARTCCs)", Group.AIRSPACE, false,
            0xFF8D96A1, 0, Line.DASHED,
            src("Boundary_Airspace", "LOCAL_TYPE%3D%27ARTCC_L%27",
                    BOUNDARY_FIELDS(), 0.01));

    /** Outline styles, mapped to the map's own line styles by the planner. */
    public enum Line { SOLID, DASHED, DOTTED }

    /** The headings the layers are listed under on the Map layers page. */
    public enum Group {
        CLOSURES("LONG-TERM CLOSURES"),
        DRONES("DRONES"),
        AIRSPACE("AIRSPACE");

        public final String title;

        Group(String title) {
            this.title = title;
        }
    }

    /** One FAA feature service query: service name, filter, fields, simplification. */
    public static final class Source {
        public final String service;
        /** URL-encoded filter, or null for a layer fetched per map view. */
        public final String where;
        public final String fields;
        /** Server-side simplification in degrees (0 = none). */
        public final double offsetDeg;

        Source(String service, String where, String fields, double offsetDeg) {
            if (!service.matches("[A-Za-z_]+")
                    || (where != null && !where.matches("[A-Za-z0-9_%+(),]+"))
                    || !fields.matches("[A-Za-z0-9_,]+")) {
                throw new IllegalArgumentException("bad source " + service);
            }
            this.service = service;
            this.where = where;
            this.fields = fields;
            this.offsetDeg = offsetDeg;
        }
    }

    public final String title;
    public final Group group;
    public final boolean defaultOn;
    /** ARGB outline colour. */
    public final int stroke;
    /** ARGB fill colour (0 = no fill). */
    public final int fill;
    public final Line line;
    public final List<Source> sources;

    AirLayer(String title, Group group, boolean defaultOn, int stroke, int fill,
            Line line, Source... sources) {
        this.title = title;
        this.group = group;
        this.defaultOn = defaultOn;
        this.stroke = stroke;
        this.fill = fill;
        this.line = line;
        this.sources = Collections.unmodifiableList(Arrays.asList(sources));
    }

    /** True for the layer fetched per map view in tiles instead of whole. */
    public boolean tiled() {
        return sources.get(0).where == null;
    }

    private static Source src(String service, String where, String fields,
            double offset) {
        return new Source(service, where, fields, offset);
    }

    private static String SUA_FIELDS() {
        return "NAME,TYPE_CODE,UPPER_DESC,UPPER_VAL,UPPER_UOM,UPPER_CODE,LOWER_DESC,"
                + "LOWER_VAL,LOWER_UOM,LOWER_CODE,TIMESOFUSE,CITY,STATE,CONT_AGENT,"
                + "REMARKS";
    }

    private static String BOUNDARY_FIELDS() {
        return "NAME,IDENT,TYPE_CODE,LOCAL_TYPE,UPPER_DESC,UPPER_VAL,UPPER_UOM,"
                + "UPPER_CODE,LOWER_DESC,LOWER_VAL,LOWER_UOM,LOWER_CODE,WKHR_RMK,"
                + "REMARKS,CITY,STATE";
    }
}
