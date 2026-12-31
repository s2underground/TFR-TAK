#!/usr/bin/env python3
"""Builds app/src/main/assets/regions.bin: the outlines TFR-TAK draws when a
notice names a region ("the Havana FIR", "the territory and airspace of Libya",
"the Persian Gulf") instead of giving coordinates.

    pip install shapely numpy
    python3 -I tools/regions/build_regions.py <folder of downloads> app/src/main/assets/regions.bin

Downloads (put each in the folder under the name on the left):
  faa_bnd.geojson   FAA Boundary_Airspace, public domain (U.S. government):
                    https://services6.arcgis.com/ssFJjBXIUyZDrSYZ/arcgis/rest/services/Boundary_Airspace/FeatureServer/0/query?where=1%3D1&outFields=IDENT,NAME,TYPE_CODE,ICAO_ID&f=geojson
  boundaries.geojson, vatspy.dat
                    VATSIM's vatspy-data-project, CC BY-SA 4.0:
                    https://github.com/vatsimnetwork/vatspy-data-project (Boundaries.geojson, VATSpy.dat)
  countries.geojson, seas.geojson
                    Natural Earth 1:10m, public domain:
                    https://github.com/nvkelso/natural-earth-vector (geojson/ne_10m_admin_0_countries_usa.geojson,
                    geojson/ne_10m_geography_marine_polys.geojson)

Because VATSIM's boundaries are share-alike, regions.bin is CC BY-SA 4.0 (see
app/src/main/assets/regions.txt). VATSIM made them for flight simulation: the
plugin calls these outlines approximate, and the FAA's own are used where they exist.

The file, big-endian (java.io.DataInputStream): "TFRREG1\\n", int count, then
per region: byte kind (F flight information region, T a country's land and 12 NM
of sea, S sea, L all land), UTF key, byte n + n UTF names (upper case), short n
rings, each (outer anticlockwise, hole clockwise): varint points, then zigzag varint lon and lat steps in 1/200 degree.
"""
import json
import math
import re
import struct
import sys
import unicodedata

import numpy as np
from shapely import make_valid, transform
from shapely.geometry import MultiPolygon, Polygon, box, shape
from shapely.geometry.polygon import orient
from shapely.ops import unary_union
from shapely.strtree import STRtree

UNIT = 200  # steps per degree: 0.005 deg, about 550 m
WORLD = box(-180, -90, 180, 90)
NM_DEG = 1 / 60.0

# FAA features by their own code, and the ICAO code notices use.
FAA_FIR = {"ZAN": "PAZA", "ZWY": "KZWY"}
FAA_SKIP = {"ZAP", "WIIF"}  # two regions under one code; not one region
# Upper regions and the like that are just other regions together.
UNIONS = {
    "UKBU": ("KYIV UIR", ["UKBV", "UKLV", "UKDV", "UKFV", "UKOV"]),
}
FIR_NAMES = {  # names notices use that VATSIM's list doesn't
    "MUFH": ["HAVANA", "HABANA"], "OIIX": ["TEHRAN"], "OAKX": ["KABUL"], "ORBB": ["BAGHDAD"],
    "OSTT": ["DAMASCUS"], "OYSC": ["SANAA", "SANA'A"], "ZKKP": ["PYONGYANG"], "HLLL": ["TRIPOLI"],
    "HCSM": ["MOGADISHU"], "UKBV": ["KYIV", "KIEV"], "UKLV": ["LVIV", "L'VIV"], "UKDV": ["DNIPRO"],
    "UKFV": ["SIMFEROPOL"], "UKOV": ["ODESA", "ODESSA"], "UMMV": ["MINSK"], "UUWV": ["MOSCOW"],
    "URRV": ["ROSTOV"], "UWWW": ["SAMARA"], "OMAE": ["EMIRATES"], "OBBB": ["BAHRAIN"],
    "OKAC": ["KUWAIT"], "OEJD": ["JEDDAH"], "OOMM": ["MUSCAT"], "HSSS": ["KHARTOUM"],
    "OLBB": ["BEIRUT"], "LLLL": ["TEL AVIV"], "OJAC": ["AMMAN"], "SVZM": ["MAIQUETIA"],
    "MTEG": ["PORT-AU-PRINCE", "PORT AU PRINCE"], "MMFR": ["MEXICO"], "MMFO": ["MAZATLAN OCEANIC"],
    "MPZL": ["PANAMA"], "SKED": ["BOGOTA"], "SEFG": ["GUAYAQUIL"], "MHCC": ["CENTRAL AMERICAN", "CENAMER"],
    "HHAA": ["ASMARA"], "HAAA": ["ADDIS ABABA"], "OPLR": ["LAHORE"], "OPKR": ["KARACHI"],
    "DRRR": ["NIAMEY"], "GOOO": ["DAKAR"], "HECC": ["CAIRO"], "LCCC": ["NICOSIA"],
}

# Natural Earth units that belong to another country's airspace here.
PART_OF = {
    "US Naval Base Guantanamo Bay": "Cuba", "Baykonur Cosmodrome": "Kazakhstan",
    "Dhekelia Sovereign Base Area": "Cyprus", "Akrotiri Sovereign Base Area": "Cyprus",
    "Cyprus No Mans Area": "Cyprus", "Northern Cyprus": "Cyprus", "Somaliland": "Somalia",
    "Brazilian Island": "Brazil", "Abkhazia": "Georgia",
}
NOT_COUNTRIES = {"Antarctica", "Siachen Glacier", "Bir Tawil", "Southern Patagonian Ice Field"}
COUNTRY_NAMES = {
    "North Korea": ["DPRK", "DEMOCRATIC PEOPLE'S REPUBLIC OF KOREA"], "South Korea": ["REPUBLIC OF KOREA", "ROK"],
    "Myanmar": ["BURMA"], "Turkey": ["TURKIYE"], "Russia": ["RUSSIAN FEDERATION"], "Ivory Coast": ["COTE D'IVOIRE"],
    "Democratic Republic of the Congo": ["DEMOCRATIC REPUBLIC OF CONGO", "DRC", "CONGO-KINSHASA"],
    "Republic of the Congo": ["REPUBLIC OF CONGO", "CONGO-BRAZZAVILLE"], "Syria": ["SYRIAN ARAB REPUBLIC"],
    "United Arab Emirates": ["UAE"], "Czechia": ["CZECH REPUBLIC"], "East Timor": ["TIMOR-LESTE"],
    "United States of America": ["UNITED STATES"], "The Bahamas": ["BAHAMAS"], "Iran": ["ISLAMIC REPUBLIC OF IRAN"],
    "United Republic of Tanzania": ["TANZANIA"], "Venezuela": ["BOLIVARIAN REPUBLIC OF VENEZUELA"],
    "Cabo Verde": ["CAPE VERDE"], "eSwatini": ["SWAZILAND", "ESWATINI"], "Palestine": ["WEST BANK AND GAZA"],
    "United Kingdom": ["GREAT BRITAIN"], "Brunei": ["BRUNEI DARUSSALAM"], "Laos": ["LAO PEOPLE'S DEMOCRATIC REPUBLIC"],
}

# Seas a notice may name; smaller waters are added to the one they open into.
SEAS = {
    "Arctic Ocean": [], "INDIAN OCEAN": [], "North Atlantic Ocean": ["ATLANTIC OCEAN"], "SOUTHERN OCEAN": [],
    "South Atlantic Ocean": ["ATLANTIC OCEAN"], "North Pacific Ocean": ["PACIFIC OCEAN", "EASTERN PACIFIC"],
    "South Pacific Ocean": ["PACIFIC OCEAN", "EASTERN PACIFIC"], "Adriatic Sea": [], "Aegean Sea": [], "Andaman Sea": [],
    "Arabian Sea": [], "Arafura Sea": [], "Baffin Bay": [], "Balearic Sea": [], "Baltic Sea": [], "Banda Sea": [],
    "Barents Sea": [], "Bay of Bengal": [], "Bay of Biscay": [], "Beaufort Sea": [], "Bering Sea": [], "Black Sea": [],
    "Caribbean Sea": [], "Caspian Sea": [], "Celebes Sea": [], "Chukchi Sea": [], "Coral Sea": [],
    "East China Sea": [], "East Siberian Sea": [], "English Channel": [],
    "Golfo de California": ["GULF OF CALIFORNIA", "SEA OF CORTEZ"], "Greenland Sea": [], "Gulf of Aden": [],
    "Gulf of Alaska": [], "Gulf of Guinea": [], "Gulf of Mexico": ["GULF OF AMERICA"], "Gulf of Oman": [],
    "Gulf of Thailand": [], "Gulf of Tonkin": [], "Hudson Bay": [], "Ionian Sea": [], "Irish Sea": [], "Java Sea": [],
    "Kara Sea": [], "Labrador Sea": [], "Laccadive Sea": [], "Laptev Sea": [], "Mediterranean Sea": [],
    "Mozambique Channel": [], "North Sea": [], "Norwegian Sea": [], "Persian Gulf": ["ARABIAN GULF"],
    "Philippine Sea": [], "Red Sea": [], "Sea of Azov": [], "Sea of Japan": ["EAST SEA"], "Sea of Okhotsk": [],
    "Solomon Sea": [], "South China Sea": [], "Sulu Sea": [], "Taiwan Strait": [], "Tasman Sea": [], "Timor Sea": [],
    "Tyrrhenian Sea": [], "Yellow Sea": [], "Gulf of Aqaba": [], "Gulf of Suez": [], "Strait of Malacca": [],
}
# Waters that are part of a larger named one as well.
INSIDE = {
    "Mediterranean Sea": ["Adriatic Sea", "Aegean Sea", "Balearic Sea", "Ionian Sea", "Tyrrhenian Sea"],
    "Red Sea": ["Gulf of Aqaba", "Gulf of Suez"], "Black Sea": ["Sea of Azov"],
}


def ascii_upper(s):
    s = unicodedata.normalize("NFKD", s.replace("\u2019", "'")).encode("ascii", "ignore").decode()
    return re.sub(r"\s+", " ", s).strip().upper()


def polygons(g):
    """The polygons of anything shapely returns, without lines and points."""
    if g.is_empty:
        return []
    if g.geom_type == "Polygon":
        return [g]
    return [p for q in getattr(g, "geoms", []) for p in polygons(q)]


def clean(g):
    return MultiPolygon(polygons(make_valid(g).intersection(WORLD)))


def union(gs):
    # A hair of overlap closes the seams between neighbouring pieces.
    return clean(unary_union([g.buffer(0.002, join_style="mitre") for g in gs]).buffer(-0.002, join_style="mitre"))


def buffer_nm(g, nm):
    """Outward by nm: each part widened by its own latitude, enough for a coast."""
    out = []
    for p in polygons(g):
        west, south, east, north = p.bounds
        # tall countries: by bands, so the widening fits the latitude
        s = math.floor(south)
        while s < north:
            n = min(s + 4, north)
            part = p.intersection(box(-180, s - 0.001, 180, n + 0.001))
            k = max(0.05, math.cos(math.radians((s + n) / 2)))
            for q in polygons(part):
                w = transform(q, lambda a: np.column_stack([a[:, 0] * k, a[:, 1]]))
                w = w.simplify(0.003).buffer(nm * NM_DEG, quad_segs=6)
                out.append(transform(w, lambda a: np.column_stack([a[:, 0] / k, a[:, 1]])))
            s += 4
    return clean(unary_union(out))


def simplify(g, tol, min_area):
    parts = [p for p in polygons(g.simplify(tol)) if p.area >= min_area]
    if not parts:  # tiny places keep their largest part, unsimplified
        parts = [max(polygons(g), key=lambda p: p.area).buffer(0.01, join_style="mitre")]
    return MultiPolygon([Polygon(p.exterior, [h for h in p.interiors if Polygon(h).area >= min_area * 4])
                         for p in parts])


def varint(n):
    out = bytearray()
    while n > 127:
        out.append(n & 127 | 128)
        n >>= 7
    out.append(n)
    return bytes(out)


def zigzag(n):
    return varint(n * 2 if n >= 0 else -n * 2 - 1)


def ring_bytes(coords):
    pts = []
    for x, y in list(coords)[:-1]:
        q = (round(x * UNIT), round(y * UNIT))
        if not pts or q != pts[-1]:
            pts.append(q)
    while len(pts) > 1 and pts[0] == pts[-1]:
        pts.pop()
    if len(pts) < 3:
        return None, 0
    b, px, py = [varint(len(pts))], 0, 0
    for x, y in pts:
        b += [zigzag(x - px), zigzag(y - py)]
        px, py = x, y
    return b"".join(b), len(pts)


def utf(s):
    b = s.encode("ascii")
    return struct.pack(">H", len(b)) + b


def main(src, out):
    load = lambda n: json.load(open(f"{src}/{n}", encoding="utf-8"))["features"]
    regions = []  # kind, key, names, geometry

    # ---- flight information regions: VATSIM's, then the FAA's own over them
    names = {}
    section = ""
    for line in open(f"{src}/vatspy.dat", encoding="utf-8", errors="replace"):
        line = line.split(";")[0].strip()
        if line.startswith("["):
            section = line
        elif section == "[FIRs]" and line.count("|") >= 3:
            icao, name, _, fir = line.split("|")[:4]
            if icao == fir and re.fullmatch(r"[A-Z]{4}", fir):
                name = re.sub(r"\b(ACC|FIR|Radar|Control|Centre|Center|Information)\b.*", "", name)
                name = ascii_upper(re.split(r"[(/]| - ", name)[0])
                if len(name) >= 4:
                    names.setdefault(fir, name)
    firs = {}
    for f in load("boundaries.geojson"):
        i = f["properties"]["id"]
        if re.fullmatch(r"[A-Z]{4}", i):
            firs.setdefault(i, []).append(clean(shape(f["geometry"])))
    faa = {}
    for f in load("faa_bnd.geojson"):
        p = f["properties"]
        i = p.get("IDENT") or ""
        if p["TYPE_CODE"] != "FIR" or i in FAA_SKIP:
            continue
        i = FAA_FIR.get(i, i)
        faa.setdefault(i, []).append(clean(shape(f["geometry"])))
        n = ascii_upper(p["NAME"])
        names[i] = re.sub(r" (CONTINENTAL )?FIR$", "", n)
    n_vatsim = len(firs)
    firs.update(faa)
    for i, (name, parts) in UNIONS.items():
        firs[i] = [g for p in parts for g in firs[p]]
        names[i] = name
    for i in sorted(firs):
        g = union(firs[i]) if len(firs[i]) > 1 else firs[i][0]
        ns = list(dict.fromkeys(FIR_NAMES.get(i, []) + ([names[i]] if i in names else [])))
        regions.append(("F", i, ns, simplify(g, 0.008, 0.0005)))

    # ---- countries
    land, cnames = {}, {}
    for f in load("countries.geojson"):
        p = f["properties"]
        a = p["ADMIN"]
        if a in NOT_COUNTRIES and a != "Antarctica":
            a = "-"
        a = PART_OF.get(a, a)
        land.setdefault(a, []).append(clean(shape(f["geometry"]).simplify(0.002)))
        if p["ADMIN"] == a:
            ns = [p.get(k) or "" for k in ("NAME_LONG", "NAME_EN", "ADMIN", "FORMAL_EN")]
            cnames[a] = [ascii_upper(n) for n in ns] + COUNTRY_NAMES.get(a, [])
    land = {a: union(gs) for a, gs in land.items()}
    keys = sorted(k for k in land if k in cnames and k not in NOT_COUNTRIES)
    tree = STRtree([land[k] for k in land])
    order = list(land)
    for a in keys:
        t = buffer_nm(land[a], 12)
        near = [land[order[j]] for j in tree.query(t) if order[j] != a]
        t = clean(t.difference(unary_union(near)))
        t = clean(unary_union([t, land[a]]))
        ns = [n for n in dict.fromkeys(cnames[a]) if len(n) >= 3]
        regions.append(("T", ascii_upper(a), ns, simplify(t, 0.015, 0.003)))
    world = union(land.values())
    regions.append(("L", "LAND", [], simplify(world, 0.03, 0.005)))

    # ---- seas: each small water goes to the named sea it touches most
    parts = {}
    small = []
    for f in load("seas.geojson"):
        n = f["properties"].get("name") or ""
        g = clean(shape(f["geometry"]))
        if n in SEAS:
            parts.setdefault(n, []).append(g)
        else:
            small.append(g)
    for _ in range(4):  # a bay in a bay in a sea
        left = []
        near = {n: unary_union(gs).buffer(0.02) for n, gs in parts.items()}
        for g in small:
            best = max(near, key=lambda n: near[n].intersection(g).area)
            if near[best].intersection(g).area > 0:
                parts[best].append(g)
            else:
                left.append(g)
        small = left
    print("waters left out:", len(small))
    for big, ins in INSIDE.items():
        parts[big] = parts[big] + [g for i in ins for g in parts[i]]
    for n in sorted(parts):
        # Over the coast on purpose: land is taken off when it is used.
        g = clean(unary_union(parts[n]).buffer(0.06, quad_segs=2).buffer(0))
        k = ascii_upper(n)
        regions.append(("S", k, [k] + SEAS[n], simplify(g, 0.05, 0.05)))

    total, points = [], {}
    for kind, key, ns, g in regions:
        rings = []
        for p in polygons(g):
            p = orient(p)  # outer rings run anticlockwise, holes clockwise
            for r in [p.exterior] + list(p.interiors):
                b, c = ring_bytes(r.coords)
                if b:
                    rings.append(b)
                    points[kind] = points.get(kind, 0) + c
        assert rings and len(rings) < 32768 and len(ns) < 128, key
        total.append(kind.encode() + utf(key) + bytes([len(ns)]) + b"".join(map(utf, ns))
                     + struct.pack(">H", len(rings)) + b"".join(rings))
    data = b"TFRREG1\n" + struct.pack(">I", len(total)) + b"".join(total)
    with open(out, "wb") as f:
        f.write(data)
    print(f"{len(faa)} FAA regions over {n_vatsim} from VATSIM, {len(keys)} countries, {len(parts)} seas")
    print(f"{len(data):,} bytes, points {points}")


if __name__ == "__main__":
    main(*sys.argv[1:])
