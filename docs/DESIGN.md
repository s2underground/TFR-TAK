# TFR-TAK design notes

## Layers

Since core refactor step 5b (see `CORE-REFACTOR.md`):

- `core/` plain Java, no Android or ATAK: coordinates, altitudes,
  schedules, WGS84 geodesics, outline building, the FAA list and XML
  parsers (`core/`), national airspace status (`core/nas`), airspace layers
  (`core/airspace`), the daily GPS file (`core/gps`). Unit-tested against
  real FAA files. Its own JSON reader (`core/json`) reads and writes as
  Android's org.json does.
- `core/engine/` `TfrEngine`, `NasMonitor`, `AirspaceStore`, `GpsMonitor`:
  all state on one thread (`Scheduler`), publishing immutable snapshots.
  Their network sources are interfaces (`FaaClient`, `NasMonitor.Source`,
  `AirspaceStore.Source`, `GpsMonitor.Source`). Tested with a virtual-time
  scheduler and fakes serving the fixtures.
- `core/present/` `Rows`, `NasRows`, `NoticeRows`, `NearRows`, `GpsRows`,
  `MapPlan`, `NoticePlan`, `OverlayPlan`, `Format`: snapshot to pane text
  and map plans (tested, and locked by the golden snapshots).
- `core/watch/` what the user wants to be told about: `Zone`, `Zones`
  (the list as saved in the settings) and `Topic` (a switch per source).
- `core/overlay/` the overlay model, the only thing a map host renders:
  `OverlayShape` (TFR areas, airspace outlines, GPS squares; same
  vocabulary as Blast-TAK's core), `OverlayLabel` (TFR labels drawn by the
  host), `Style`, and `Overlays`: the plans as shapes and labels, the map
  group names, and what a tap on a shape opens.
- `core/screen/` the screen model, the only thing a pane host renders:
  items in Blast-TAK's vocabulary (`Screen`, `Item`, `Text`, `Button`,
  `Tone`, plus the pane's own rows, cards and tiles) with an `Act` for each
  tap, and `Pages`, which builds the header, the national-alert bar and
  every page from the snapshots, the switches and a `PaneQuery` (position,
  collapsed sections), and decides when a page needs rebuilding.
- `core/port/` what the core asks of its host: `Clock` (time and the
  zone shown), `Settings`, `PositionSource`, `Notifier`, `UiThread`,
  `MapControl` (view, pan, fit), `MapLayers` (the five map groups: TFRs,
  notices, alert zones, airspace, GPS),
  `PaneHost` (the pane), `Log`.
- `core/app/` `TfrSession`, one run of the plugin: engines, latest
  snapshots, switches, map drawing, map moves and taps, feeding the pane,
  alerts, and what the pane's taps ask. `Alerts` (what is new near you
  or in an alert zone, as notifications), `Prefs`
  (1.2's setting keys), and `TfrApp`, the pane's controller: open page,
  switches,
  filters, detail pages, what each tap does (through its `Host`: map,
  engines, settings), and `Frame`s (header, national bar, the page when it
  changed) with an `Outcome` (redraw, scroll to top) after each change.
- `jvm/` plain-Java host code, shared by ATAK and any later desktop or
  TAK-X host: `SystemClock`, `ExecutorScheduler` and the HTTPS clients (`HttpFaaClient`,
  `NasClient`, `ArcGisClient`, `DailyClient`, `ZoneClient`, `FeedClient`,
  through `SafeGet`: fixed hosts, allowlist checked before connecting and
  on the response URL, redirects refused, size caps, 5 minutes at most for
  one answer, HTTP 200 required, identifying User-Agent).
- `ui/` `TfrPane` (the Android host of `TfrApp`: feeds it snapshots,
  draws its frames, shows display errors), `PaneRenderer` (draws the
  screen model with Android views, `Theme`) and `AtakPaneHost` (the pane
  in an ATAK side pane, behind `PaneHost`).
- `atak/` `MapLayer`, `LabelLayer`, `ShapeGroup`: render the overlay model
  as ATAK `Polyline`s and labels in their groups, registered with Overlay
  Manager; only changed shapes are touched. They use nothing of the
  plugin's but `core/overlay`, `core/port` and `LatLon`
  (`AtakLayerBoundaryTest`). Behind the other ports: `AtakSettings`
  (shared preferences), `AtakNotifier` (notification tray), `AtakMap`,
  `AtakLayers`, `AtakPosition` (self marker), `AtakLog`, `MainThread`.
- `TfrPlugin`: builds the ports and the engines (HTTPS clients,
  schedulers, cache folders), hands them to `TfrSession`, and forwards
  the toolbar button, map clicks and map moves.
- `desktop/` (since step 6a, a separate build, not in the plugin): the
  same core and `jvm/` clients in a Swing window, as a test harness:
  `swing/` (the pane in Swing, for TAK-X too), `host/` (engines, recorded
  data, Java preferences) and `desktop/` (offline grid map, docked pane,
  banners). See `desktop/README.md`.
- `takx/` (since step 6b, a separate build, not in the plugin): TFR-TAK
  as a TAK-X 5.8 app plugin: the same core, `jvm/` clients, `swing/`
  pane and `host/` engines, with the TAK-X globe, docked panel,
  notifications and position behind the core's ports. See
  `takx/README.md`.

## FAA data format (learned from the 54 TFRs active Nov 2, 2026)

List: `GET https://tfr.faa.gov/tfrapi/exportTfrList` → JSON array of
`{notam_id, type, facility, state, description, creation_date}`.
Types seen: SECURITY, VIP, HAZARDS, AIR SHOWS/SPORTS, UAS PUBLIC GATHERING,
SPECIAL.

Detail: `GET https://tfr.faa.gov/download/detail_6_4199.xml`, root
`XNOTAM-Update/Group/Add/Not`:

- `NotUid`: `dateIndexYear` + `noSeqNo` = the NOTAM id (checked against
  the id requested), `dateIssued`, `txtLocalName`.
- `dateEffective` / `dateExpire`: **UTC**, whatever `codeTimeZone` says
  (6/4199: XML 14:15, text "2611021415 UTC (0915 LOCAL)"). Either may be
  missing: no start = already in effect (6/5945), no end = until further
  notice.
- `txtDescrUSNS`: the NOTAM text (plain). `txtDescrModern` is HTML.
- `TfrNot/codeType`: the regulation (99.7, 91.141, 91.137(a)(1),
  91.145, 44812, SPECIAL). Category is derived from it.
- `TFRAreaGroup`: per area `aseTFRArea` (name, `codeDistVer*` HEI = AGL,
  ALT = MSL; `uomDistVer*` FT or FL; `ScheduleGroup`s; `dayCode`s),
  `Aac` linking the area (child) to its shape (parent, `BOM`/`BASE`),
  `aseShapes` (the definition) and `abdMergedArea` (the FAA's computed
  outline). Linked by `codeId`, so nesting doesn't matter.
- Schedules: a `ScheduleGroup` with `isTimeSeparate=TRUE` is a daily
  window: active each day from the time of `startTime` to the time of
  `endTime` (their dates are meaningless; e.g. 6/4313 endTime
  2026-08-29T06:00 for DLY 1200-0600), crossing midnight when end <
  start, within `dateEffective`..`dateExpire`. `dayCode` "Daily" or day
  names (UTC days; 6/2481 Area E "TUE, THU, SAT 1100-1300").
- Shape vertices (`Avx/codeType`): GRC point (geodesic edge to the next),
  CIR full circle (center `geoLat/geoLong`, `valRadiusArc` NM), CWA/CCA
  arc around `geoLatArc/geoLongArc`, clockwise/counter-clockwise from the
  previous point to the next point. Confirmed: all 50 outlines built this
  way match `abdMergedArea` within 0.5% of their size.
- `abdMergedArea` circles are 36-point polygons with vertices on the
  circle, so their edges cut up to ~0.6% inside. We build our own
  (chord error ≤ 5 m) and use the FAA's only as a cross-check / fallback.
- 15 of 65 areas (nationwide SSIs, DC SFRA text, the US/Mexico border
  UAS TFR) have no geometry at all; no shapefile exists for them either
  (`/download/<id>.shp.zip` 404). Listed as text-only.

## Hardening rules

| Situation | Behaviour |
|---|---|
| List unreachable / HTTP error | Keep everything; "Can't reach tfr.faa.gov"; retry 1, 2, 5 min |
| List not a JSON array (HTML error page, truncated) | Same: never treated as "no TFRs" |
| List empty while ≥3 TFRs are held | Never accepted (nationwide SSIs are always listed): previous picture kept, problem shown, STALE after 30 min |
| List drops below half of ≥10 | Held until the drop has persisted 30 min (checked every 5 min) |
| TFR missing from one accepted list | Shown dotted, "possibly cancelled"; removed if missing again |
| Detail unreachable mid-poll | Stop, retry soon; keep last copies |
| Detail HTTP 404 / unreadable | Keep the last good copy, flagged; new TFR listed with list data only; retried every 2 min (5 times) |
| New TFR whose detail fails | Its alert waits (persisted) until the detail is read, up to 24 h |
| Detail for a different NOTAM / DOCTYPE / malformed | Refused |
| Schedule part unreadable | NOTAM's overall period added; area active from first start to last end, flagged |
| Day-of-week windows | Count on the UTC day or the local day (NOTAM zone); unknown zone + days = uncertain |
| Multi-area TFR active | "Active until" = when the last active area (chained) ends |
| Outline definition unusable or disagrees with FAA graphic | FAA graphic shown, flagged |
| No outline at all | Listed as text-only, never guessed |
| Restart without signal | Last FAA files re-parsed from the device cache; states computed from published times |
| Cache file unreadable | Moved aside as `.corrupt-<time>`, start fresh; newest 5 kept |
| Orphan cache files | Swept at start (details of removed TFRs, `.bak`, `.tmp`) |
| Anything unexpected while polling (out of memory, a bug) | That file counts as failed; every poll chain books its next turn whatever happened |
| Device clock set back | Times "in the future" count as long ago: refreshes and re-reads go on |
| Write cut off (power, kill) | The `.bak` copy is read |
| One saved notice unreadable | Left out; the rest of the saved list stays |
| Plugin stopped mid-poll | No further requests, writes or snapshots |
| Regulation code unknown | Category from the list's type word |
| Data older than 30 min | STALE warning |

Polling: list every 10 min; details for new or changed rows immediately,
others re-read hourly (≤15 per poll), 250 ms apart.

## Map items

`Polyline` per area, uid `tfrtak-<n>_<nnnn>-<area#>`; closed, filled,
stroke 3; height = ceiling in feet (MSL and FL taken as height above
ground: only ever overstates the drawn height);
`ignoreMenu` (tap opens our detail view); `archive=false`,
`nevercot=true` (never saved by ATAK or sent to others).

## Labels (1.0.1)

Drawn by `atak/LabelLayer` straight through ATAK's map label manager
(`GLMapView.getLabelManager()`, the one ATAK's own labels use), not as
the polylines' `centerPointLabel`:

- **X-ray.** In a tilted 3D view ATAK depth-tests labels
  (`GLLabelManager::draw`) and extruded polygons write depth
  (`GLBatchGeometryRenderer4::drawSprites`), so a ground label inside a
  TFR's box is hidden by its walls and roof. `HINT_XRAY` draws the hidden
  part at 40% opacity, as for markers behind terrain. Flat view: no change.
- **One label per group of nested areas.** Areas of one TFR whose centers
  fall inside each other (the DC 30 NM ring and Area B) share one label at
  the largest area's bounding-box center; one line if altitudes and state
  match, else a line per area.
- **Zoom (1.0.2).** Shown while the area's bounding-box diagonal spans
  `LABEL_MIN_DP` (160 dp x screen density) on screen: the plugin projects
  the two corners (`MapView.forward`) on every map move (debounced 150 ms)
  and calls `setVisible`. ATAK's per-label level of detail is left open
  (0..MAX): on a test device it was not applied (1.0.1).
- Shown while any of its shapes is shown (map switch, Overlay Manager)
  and the pane's "Show labels" switch (pref `tfrtak.labelsVisible`) is on;
  not hit-testable, so a tap reaches the shape. Removed on stop.
- Fallback if the label manager can't be reached: the polylines'
  `centerPointLabel` with the same level (`minLabelRenderResolution` and
  `minRenderScale` = coarse limit, `maxLabelRenderResolution` = 0).


## National airspace status (1.1)

Sources (public, no key), polled every 5 min on their own thread
(`core/engine/NasMonitor`, retry 2 min on failure):

- `https://nasstatus.faa.gov/api/airport-events` (JSON; the data behind
  the NAS Status page): per airport `groundStop`, `groundDelay`,
  `airportClosure`, `freeForm` (closure NOTAMs), `departureDelay`,
  `arrivalDelay`, with `latitude`/`longitude`. → `core/nas/AirportEvent`.
- `https://www.fly.faa.gov/adv/adv_list?…&date=YYYY-MM-DD` (HTML table:
  number, control element, date, title, send time) for today and
  yesterday (UTC), and `adv_otherdis?adv_date=MMDDYYYY&advn=N` for the
  text of national advisories. → `core/nas/Advisory`.
- **National events are only in the advisories.** On Nov 13, 2026 the
  nationwide ground stop (ADVZY 111, reissued as 120) never appeared as a
  ground stop in the airport feed.
- **The advisories server answers "no advisories" / "NO Advisory." to
  most requests at random** (about 4 in 5 on Nov 13). A list is retried
  up to 8 times (1.2 s apart) and a text up to 6; an empty answer is
  "unknown", never "none"; a day's list only grows.
- National = control element DCC or ALL, and a title saying national /
  nationwide / nation wide / all airports / ATC zero. Kinds: ground stop,
  ATC zero (red); airborne holding, diversion recovery, other (amber).
  Per kind the newest advisory decides; a cancellation (CNX/CANCEL) ends
  it (shown as cancelled for 2 h); otherwise in force until the EVENT
  TIME end, or 12 h after sending if the text isn't in yet; ignored after
  30 h. (`core/nas/National`.)
- Closures with exceptions (TO …, EXC, PPR) are "partial": amber, not
  alerted.
- Alerts: a national event first seen after the first load; an airport
  ground stop or full closure within the alert distance (50 NM) first
  seen after the first load.
- Not cached on the device (yet): after a restart without signal the
  Airspace tab says no answer has been received.

## Pane (1.1)

Tabs Airspace · TFRs · NOTAMs (option B of the 1.1 mock-ups), the S2
plugins' charcoal palette (WX-TAK "C"): background #111316, panels
#16191D with #2B3138 borders, text #E6E9ED, stop #D9615A, caution
#D9A441, go #5FB37A; selected = inverted. A national-alert bar on the
TFRs and NOTAMs tabs. Every click and render is guarded (a display error
is shown in the pane, never thrown into ATAK). The open tab is remembered
(`tfrtak.tab`).

## Airspace layers (1.2)

`core/airspace/AirLayer` lists the layers, their FAA ADDS ArcGIS services
(`services6.arcgis.com/ssFJjBXIUyZDrSYZ`), query, fields, colours and line
style. `AirFeature` parses one GeoJSON page (outer rings only, but all rings
of the air defense zones and flight regions, whose second ring is the part
across 180 degrees; stadium
points become 3 NM circles; limits shown as published: SFC, FL, ft
AGL/MSL, -9998 = unlimited). `core/engine/AirspaceStore` downloads whole layers
in pages of 2,000 when switched on, all-or-nothing, saves the raw pages
plus `ok.txt` (written last) under `tools/tfrtak/airspace/<layer>/`, and
refreshes weekly (checked every 6 h, 30 min back-off after a failure). The
drone grid is too big to fetch whole: it is fetched per view in 0.25° tiles
(at most 12, only when the view is under 0.6° tall), kept 28 days on the
device and 48 in memory; a tile is saved only if it fit in one page.
`ui/OverlayPlan` plans the outlines in and around the view (skip under
4 px, at most 700) and `atak/ShapeGroup` draws them in the
"FAA airspace (TFR-TAK)" group. Requests go through `jvm/SafeGet`: https
only, port 443, no redirects, host allowlist, size caps.

## GPS quality (1.2)

`core/gps/DailyGrid` reads the s2underground gps-quality-daily file
(`s2-gps-quality/1`, 0.5° squares: aircraft, bad, hour mask). Percent =
100 × (bad − 1) / aircraft (GPSJam's method): under 2 % good, 2–10 %
degraded, over 10 % bad. Stoplight for 150 NM: red if a high square is
within 50 NM; amber if a medium one is within 50 NM or a high one within
150 NM; green if any square with data is within 50 NM; otherwise no data.
`core/engine/GpsMonitor` downloads the file when the copy held is older than
yesterday (UTC), checks hourly, never replaces a newer file with an older
one, and keeps the last file in `tools/tfrtak/gps/`. The worldwide layer
draws high squares first, at most 1,500 ("GPS quality (TFR-TAK)" group).

## Offline airspace status (1.2)

`NasMonitor` saves every good raw answer in `tools/tfrtak/nas/`
(airports.json, list-<date>.html, text-<date>-<n>.html, state.txt with
the fetch times), keeps only today's and yesterday's, and at start-up
publishes the saved copy marked `fromCache` ("SAVED COPY"). A saved copy
never raises an alert, and the events in it don't count as seen, so the
first live answer decides what is new. A copy dated more than an hour in
the future is ignored.

## Pane (1.2)

Home page (option A): alert strip of four tiles (TFR NEAR = active TFRs
within 50 NM, GND STOP, DELAY PGM, GPS), big buttons (Airspace, TFRs, GPS,
NOTAMs) with a status line and chip, then the map switches. Each page has
an on-screen ‹ back button; the pane always opens on Home.

## Overseas security notices (1.2, Dec 30, 2026)

Why: on Dec 29, 2026 the FAA closed part of Cuban airspace around
Guantanamo to U.S. operators (KICZ A0062/26) and the plugin showed
nothing. Such bans are international NOTAMs issued as KICZ, not TFRs:
tfr.faa.gov had no trace of it (its list of 60 TFRs, Dec 30, 02:35Z).

- Source (public, no key): the FAA's "Prohibitions, Restrictions and
  Notices" page, `https://www.faa.gov/air_traffic/publications/us_restrictions`
  (no trailing slash: that is a redirect, which `SafeGet` refuses). It is a
  hand-kept HTML page: a heading per country and a link to a PDF per
  notice. Not usable: the NOTAM Search site refuses automated clients
  (HTTP 403) and the FAA's NOTAM API needs a key.
- `core/notice/NoticeList` reads the page (one pass over its tags), and
  accepts only PDFs in `/air_traffic/publications/`. No notices at all is
  an error: the page must have changed.
- `core/notice/PdfText` gets the text out of a PDF: enough of the format
  for the FAA's files (compressed objects and streams, font maps), with
  size, depth and page limits; anything else is "could not be read".
  Same words as pdftotext on all 24 files of Dec 30.
- `core/notice/NoticeParser` reads the number (it must match the link),
  kind, times, altitudes and outlines. An outline is drawn only if the text
  closes it ("TO POINT OF ORIGIN", or the first corner again), it doesn't
  cross itself or the date line, and it isn't an exclusion. Sides at one
  latitude follow the parallel, others the shortest line. Times that can't
  be read count as in force, with a warning; a notice is never hidden
  because of its wording.
- `core/engine/NoticeMonitor`: the page every 15 min (5 min after a
  failure); a PDF when new or relinked, again after 6 h (7 days for
  notices longer than 30 days) in case it was replaced in place; gone from
  the page for two looks = dropped. Offline copy: `tools/tfrtak/notices/
  notices.json` (texts, parsed again at start).
- Drawn by `core/present/NoticePlan`: see the next section.
- The page is updated by hand, so it can lag the NOTAM system.

## Airspace notices from six sources (1.2, Dec 31, 2026)

S2's scope: every airspace notice there is usable data for, each source
updating by itself and with its own switch, "the end user won't know, what
they won't know". So two rules: a source that is off, old, incomplete or
silent is said to be, and what is not covered is listed on the page.

`core/notice/Feed` lists the sources with their intervals; `NoticeEngines`
builds one engine for each, so a host can't forget one.

| Feed | Data | Reader | Looks every | OLD after |
|---|---|---|---|---|
| OVERSEAS | FAA page + a PDF per notice | `NoticeList`, `NoticeParser` | 15 min | 1 h |
| EUROPE | EASA CZIB list (JSON) + a PDF per bulletin | `ZoneBulletins` | 1 h | 6 h |
| RANGES | NGA daily memorandums, 5 text files | `SeaWarnings` | 1 h | 6 h |
| GPS_TESTS | Coast Guard schedule, 1 PDF | `GpsTests` | 3 h | 24 h |
| UK | NATS bulletin, 1 XML file (2 MB) | `UkNotams` | 1 h | 6 h |
| WEATHER | aviationweather.gov, 4 GeoJSON files | `WeatherWarnings` | 15 min | 1 h |

- `NoticeMonitor` + `Desks` handle a list with a document per notice
  (OVERSEAS, EUROPE); `FeedMonitor` + `Readers` whole files. A file that
  fails keeps its last copy and is named; retry after 5 min. Each part is
  saved with the time it was read, and shown from there after a restart.
- `NoticeRows.health`: WAITING, OK, NO DATA (never read), INCOMPLETE (a
  part never read), OLD (table above) and NOT UPDATED (it answers, but the
  publisher's own date is too old: NGA 60 h, UK 12 h). Anything but OK is
  on the source's row, and on the home page if the source is on.
- NGA: its JSON service has answered 503 since Dec 18, 2026. The daily
  memorandums (`/apology_objects/DailyMem*.txt`) stay up with it and hold
  the same warnings. Only warnings about rockets, debris, missiles, gunnery
  and the like are taken; cables, buoys and drilling rigs aren't.
- UK: only NOTAMs with Q codes for airspace, warnings and GPS. An outline
  in the text is used if it is complete; else the NOTAM's own circle, or
  the regions it names.
- GPS tests: the schedule has misprints (longitude 197 for 97). A centre
  that is not near the place it names is corrected if one digit too many or
  two swapped digits explain it, and the notice says so.
- NGA times: a warning with a period **and** daily hours, or with several
  sorts of daily hours, is in force from its first day with the hours it
  gives and "and other times: see the text". A radius counts for every
  position of a list.
- Weather: each G-AIRMET outline is for one time; it counts from 1.5 hours
  before (the middle between two) until the next one, 3 hours later. "No content" (HTTP 204) means none in force; an empty answer
  is an error.

Areas from words (`core/region/`): 22 of the FAA's 24 notices name regions
("the Tehran FIR (OIIX)", "Haiti south of 191000N ... and within 17NM of
...", "within 160NM of the boundaries with the Dnipro FIR").

- `regions.bin` (built by tools/regions/build_regions.py) holds outlines of
  flight information regions, countries with 12 NM of sea, seas and land;
  sources and licence in `regions.txt` beside it.
- `AreaReader` finds the regions and limits a text names. Whole regions use
  the bundled outlines; limits (north of, between, within, overwater) are
  worked out on a grid (`Mask`) and traced. `Fit` says how sure it is:
  COORDINATES, REGION, LIMITS, PART ("it covers only part of that") or
  NONE; the notice's page puts that in words. If coordinates are given but
  don't make an outline, the whole region is drawn, never half an area.
- Checked by hand: every FAA notice of Dec 30 has places it must and must
  not cover in `AreaReaderTest`; the EASA ones in `FeedReadTest`. (That
  found a notice for five regions drawn over one: "in the Kuwait flight
  information region ..." had been read as the country.)
- Texts are cut at 10,000 letters for this, so no input can hang it.

Map: own group "Airspace notices (TFR-TAK)". `NoticePlan` draws what is in
view, largest first (skip under 4 px, at most 700), redrawn as the map
moves and every minute; areas wider than 600 km are flat (a wall around a
country hides the map). Solid = in force, dashed = to come, dotted =
possibly withdrawn. Labels that would lie on each other become one with a
line for each notice, three at most and a count.

Not used, and why:

- Canada: NAV CANADA's terms forbid automated use of its NOTAM site.
- FAA NOTAM API, SUA schedules: need a key. NOTAM Search refuses automated
  clients. So U.S. NOTAMs other than TFRs (D NOTAMs) are not in the plugin.
- Australia: needs a login. Other countries were not searched one by one;
  no other open, machine-readable list turned up.

A new notice is marked NEW on the home page for a week, and alerted to
(next section).

Regular expressions: Android uses ICU, not the JVM's engine. All 90
patterns gave the same 930,798 matches in ICU 74 and on the JVM over 413
recorded and live files and texts (Jan 1, 2027).

## Near you, alert zones and alerts (1.2, Jan 1, 2027)

S2 asked for a "near you" category and for alert zones of the user's own.

**Near you** (`core/present/NearRows`): TFRs, notices of the sources that
are on, and airports within the alert distance (10, 25, 50, 100 or 200 NM,
`Prefs.ALERT_NM`, 50 at first) of a place, measured to the nearest edge,
0 inside. In force first, nearest first; then what is still to come. The
same list serves an alert zone (around its center) and the counts on the
home page. What can't be measured (no area) is counted and said, as are
sources that are old or off: the list must not look complete if it isn't.

**Alert zones** (`core/watch/Zone`, `Zones`): a name, a center, a size from
the same five, and a switch. At most 20, saved as JSON in the settings
(`tfrtak.zones`); an unreadable entry is left out, not the list. Made at
the map's center, as the pane covers the place a finger would tap. Drawn
unfilled in the group "Alert zones (TFR-TAK)"; only the line takes a tap.
They never leave the device: every source is read whole for everybody.

**Alerts** (`core/app/Alerts`):

- New = not there when the source was last read. `NoticeSnapshot.Item.first`
  marks what came with a source's first ever load (also after a file of a
  source had never been read), and a saved copy never alerts. TFRs: as
  since 1.0 (`Snapshot.newIds`). So what came out while ATAK was closed is
  alerted at the next start, and a fresh install is silent.
- Each new thing is told once for the user and once for the zones at most,
  with every zone it touches in one notification. It waits up to 6 hours to
  be read (a TFR without its detail file) or for a position.
- More than 3 new notices of one source at once are one notification.
- A notice that is over, has no area, or whose source or topic is off isn't
  alerted. National events alert wherever the user is.
- Gone for under 7 days and back = not new (lists flicker).
- Settings: `tfrtak.nearAlerts`, `tfrtak.alertTo.<topic>`, `tfrtak.zones`,
  `tfrtak.zonesVisible`. Weather is off at first: a storm gets a new number
  every hour or so.
- Not alerted, by choice: moving into range of something in force already,
  and a new version of an EASA bulletin (it keeps its number). Near you
  shows both.
