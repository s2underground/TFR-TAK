package com.atakmap.android.tfr.plugin.core.region;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The regions a notice may name instead of giving coordinates: flight
 * information regions (by ICAO code), countries with their territorial sea,
 * and seas. Read from the bundled {@code regions.bin}, made by
 * {@code tools/regions/build_regions.py} from FAA, VATSIM and Natural Earth
 * data. Approximate by nature (about half a mile, and the FIR lines are only as
 * good as their source): for showing where, never for deciding on which side
 * of a line something is.
 */
public final class Regions {

    /** Name of the bundled file. */
    public static final String FILE = "regions.bin";

    /** Where the bundled file comes from: an ATAK asset, or a desktop jar's resource. */
    public interface Opener {
        InputStream open() throws IOException;
    }

    public enum Kind {
        FIR('F'),
        /** A country's land and 12 NM of sea. */
        COUNTRY('T'),
        /** Reaches over the coast a little: take the land off. */
        SEA('S'),
        /** All land, one region. */
        LAND('L');

        final char code;

        Kind(char code) {
            this.code = code;
        }
    }

    /** One region. */
    public static final class Region {
        public final Kind kind;
        /** "OAKX", "CUBA", "RED SEA" */
        public final String key;
        /** What notices call it, upper case; may be empty. */
        public final List<String> names;
        /** Outer rings and holes, {lon, lat, lon, lat, ...}; not closed. Do not change. */
        final float[][] rings;

        Region(Kind kind, String key, List<String> names, float[][] rings) {
            this.kind = kind;
            this.key = key;
            this.names = Collections.unmodifiableList(names);
            this.rings = rings;
        }

        /** The name for people: "KABUL", "CUBA", or the code if it has none. */
        public String name() {
            return names.isEmpty() ? key : names.get(0);
        }
    }

    private static final String MAGIC = "TFRREG1\n";
    private static final float UNIT = 200f;

    /** No regions: every notice without coordinates is listed only. */
    public static final Regions NONE = new Regions(Collections.<Region>emptyList());

    private final Map<String, Region> firs = new HashMap<>();
    private final List<Region> all;
    private final Region land;

    private Regions(List<Region> all) {
        this.all = all;
        Region l = null;
        for (Region r : all) {
            if (r.kind == Kind.FIR)
                firs.put(r.key, r);
            else if (r.kind == Kind.LAND)
                l = r;
        }
        land = l;
    }

    public static Regions read(InputStream in) throws IOException {
        DataInputStream d = new DataInputStream(new BufferedInputStream(in, 1 << 16));
        byte[] magic = new byte[MAGIC.length()];
        d.readFully(magic);
        if (!MAGIC.equals(new String(magic, "US-ASCII")))
            throw new IOException("not a region file");
        int n = d.readInt();
        if (n < 0 || n > 5000)
            throw new IOException("bad region file");
        List<Region> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            Kind kind = kind(d.readUnsignedByte());
            String key = d.readUTF();
            List<String> names = new ArrayList<>();
            for (int k = d.readUnsignedByte(); k > 0; k--)
                names.add(d.readUTF());
            float[][] rings = new float[d.readUnsignedShort()][];
            for (int k = 0; k < rings.length; k++)
                rings[k] = ring(d);
            out.add(new Region(kind, key, names, rings));
        }
        return new Regions(out);
    }

    private static Kind kind(int c) throws IOException {
        for (Kind k : Kind.values())
            if (k.code == c)
                return k;
        throw new IOException("bad region file");
    }

    private static float[] ring(DataInputStream d) throws IOException {
        int n = varint(d);
        if (n < 3 || n > 1_000_000)
            throw new IOException("bad region file");
        float[] r = new float[2 * n];
        int x = 0, y = 0;
        for (int i = 0; i < n; i++) {
            x += zigzag(varint(d));
            y += zigzag(varint(d));
            r[2 * i] = x / UNIT;
            r[2 * i + 1] = y / UNIT;
        }
        return r;
    }

    private static int zigzag(int v) {
        return (v & 1) == 0 ? v >>> 1 : -(v >>> 1) - 1;
    }

    private static int varint(DataInputStream d) throws IOException {
        int v = 0;
        for (int shift = 0; shift < 32; shift += 7) {
            int b = d.read();
            if (b < 0)
                throw new EOFException();
            v |= (b & 127) << shift;
            if (b < 128)
                return v;
        }
        throw new IOException("bad region file");
    }

    public boolean isEmpty() {
        return all.isEmpty();
    }

    /** By ICAO code; null if unknown. */
    public Region fir(String code) {
        return firs.get(code);
    }

    /** All land; null if there are no regions. */
    public Region land() {
        return land;
    }

    public List<Region> all() {
        return Collections.unmodifiableList(all);
    }
}
