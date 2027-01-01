TFR-TAK


_________________________________________________________________
PURPOSE AND CAPABILITIES

TFR-TAK is an ATAK plugin that puts the FAA's Temporary Flight
Restrictions on the map by itself, straight from the FAA's public TFR
site (tfr.faa.gov), and shows national airspace status: nationwide ground
stops and other Command Center events, and airport ground stops, delay
programs and closures (nasstatus.faa.gov, www.fly.faa.gov). Since 1.2 it
also shows GPS interference reported by aircraft, worldwide (S2Underground
gps-quality-daily), the FAA's permanent airspace as map layers (FAA
ADDS), and airspace notices that are not TFRs and are never in the TFR
list, from six sources: the FAA's overseas security notices (bans and
warnings for U.S. operators, such as Cuba), European conflict zone
bulletins, rocket, missile and firing areas at sea, planned GPS jamming
tests, the UK's airspace NOTAMs and aviation weather warnings. No server
of our own is involved and nothing about the user is sent. It is meant for
people on the ground (incident and disaster response, drone operators,
prepared citizens) who want to know when an airspace closure goes into
effect near them; pilots should keep using their aviation apps.

- Polls the FAA list of active TFRs every 10 minutes (manual Refresh in
  the pane) and reads each TFR's detail file
- Draws every TFR area that has a graphic as a native ATAK shape,
  extruded from the ground to its ceiling in 3D view
- Color by type: red = security (14 CFR 99.7) and VIP (91.141); orange =
  hazard/disaster (91.137/91.138); yellow = air shows and sports
  (91.145); blue = space operations (91.143); purple = UAS restrictions
  over public gatherings (49 USC 44812)
- Solid outline = in effect now; dashed = published but not active yet,
  or between scheduled windows; dotted = dropped from the FAA list
  (possibly cancelled)
- Home page (1.2): counts of TFRs near you, ground stops, delay programs
  and GPS quality; big buttons for Near you, Alert zones, Airspace, TFRs,
  GPS and NOTAMs; the map switches (TFR shapes, labels, GPS interference,
  airspace layers)
- Near you (1.2): everything from every source within 10, 25, 50, 100 or
  200 NM of you in one list: in force now (nearest first), still to come,
  and airports with a ground stop, closure or delay. Says which source is
  out of date or switched off, and how much has no area to measure to
- Alert zones (1.2): up to 20 circles (10 to 200 NM) anywhere on the map,
  such as a disaster area. Each has its own list and gets the same alerts
  as your own position. They stay on the device
- TFRs page: data age and any feed problem at the top; boxes for Active now (nearest first), Upcoming (soonest start
  first) and Text-only (collapsed); "Security & VIP only" filter; full
  NOTAM text, every area's altitudes and schedule, and "Show on map"
- Tap a TFR on the map to open its details
- NOTAMs page (1.2): six sources of airspace notices, each updating by
  itself, with its own switch (all on by default), list, full texts and
  map areas:
    - Overseas security notices (FAA): every 15 minutes
    - European conflict zone bulletins (EASA): hourly
    - Rocket, missile and firing areas (NGA warnings to ships): hourly
    - GPS jamming tests (U.S. Coast Guard schedule): every 3 hours
    - UK airspace NOTAMs (NATS, next 7 days): hourly
    - Aviation weather warnings (NOAA: SIGMETs worldwide; U.S. AIRMETs
      and center advisories): every 15 minutes
  The page also lists what is nearest to you, and says what is NOT in
  the plugin. An area given in words ("the Tehran flight information
  region") is drawn from bundled outlines and marked approximate; one
  that covers only part of a region says so; a notice whose area can't
  be read is listed with its text and a note. A source that is off, old,
  incomplete or not answering says so there and on the home page. Saved
  for offline use
- GPS page (1.2): stoplight for 150 NM around you from yesterday's
  aircraft reports, hours with degraded GPS, nearby degraded squares, and
  a worldwide map layer of degraded squares
- Map layers (1.2): prohibited areas, DC SFRA and special rules areas,
  national defense and security areas, air defense zones (on by default);
  restricted areas, MOAs, drone ceilings near airports, national security
  drone restrictions, stadiums, Class B/C/D, flight information regions
  and ATC centers (off). Saved on the
  device, refreshed weekly; tap an area for its limits and schedule
- Airspace page: national Command Center events (e.g. the Nov 13, 2026
  nationwide ground stop) with the advisory text, and airport events
  (ground stops, delay programs, closures, delays), nearest first; a
  national-alert bar on every page
- Notification when a TFR or an airspace notice is newly published within
  your distance (50 NM at first) or in an alert zone, when an airport
  there gets a ground stop or a full closure, and, wherever you are, when
  a national Command Center event is issued. A switch for each source;
  weather warnings are off at first. What was there already isn't alerted
- TFRs without a graphic in the FAA data (nationwide security notices,
  some long-term restrictions) are listed as text-only, never guessed

The NOTAM text is the authority; the map is a depiction. For awareness
only, not for navigation or flight planning.

_________________________________________________________________
HOW IT STAYS CORRECT

- Times: every time in the FAA files is UTC (checked against the NOTAM
  text). Shown in Zulu and device local time. Active / starts / between
  windows / ended is computed from the published schedule, including
  daily windows that cross midnight and day-of-week schedules, so it
  stays right without a connection.
- Shapes: each outline is built from the published definition (points,
  circles, clockwise and counter-clockwise arcs on WGS84) and checked
  against the FAA's own pre-computed graphic. If they disagree, the FAA
  graphic is shown and the detail view says so.
- Altitudes are shown exactly as published (AGL, MSL, flight level),
  never converted.
- A doubtful schedule is shown as active for its whole period; an
  unreadable outline is listed as text-only with a note. Nothing is
  silently dropped.
- Feed glitches can't wipe the map: an unreadable answer changes
  nothing; a suddenly empty or halved list is held until later polls
  confirm it; a TFR missing from one poll is flagged "possibly
  cancelled" and only removed if still missing at the next.
- The last FAA files received are cached on the device
  (atak/tools/tfrtak/), so the picture survives a restart without
  signal. Data older than 30 minutes is flagged STALE. Since 1.2 the
  airspace status is cached too (shown as SAVED COPY until the first
  live answer, and never alerted on), and so are the GPS file and the
  map layers.

See docs/DESIGN.md for details and the FAA file format notes.

_________________________________________________________________
STATUS

1.2 (rebuilt Dec 2026, not released yet): home page with an alert strip
and big buttons, on-screen back button, bigger MAP buttons; GPS page and
worldwide GPS interference layer; FAA airspace map layers; six sources of
airspace notices besides TFRs; a "Near you" page; alert zones, and alerts
for every source; offline copy of the airspace status. Audited Jan 1,
2027 (docs/AUDIT.md). The original 1.2 source was lost with a chat
sandbox; this is a clean rebuild from the 1.2 test build. See
docs/REBUILD-1.2.md.
1.1 (Nov 13, 2026): national airspace status (Airspace tab: nationwide
ground stops and other Command Center events, airport ground stops, delay
programs, closures and delays); new look (tabs, the S2 plugins' charcoal
style); label zoom fix (below). NOTAMs with your own FAA key are planned.
1.0.2 (not released, in 1.1): a small TFR's label could stay on when zoomed far
out (ATAK did not apply the label's zoom limit on the test device). The
plugin now decides itself: a label shows while its TFR spans about 160 dp
on screen, checked as the map moves (also right in tilted views).
1.0.1 (Nov 2026): labels fixed. 1.0 showed TFR labels only when zoomed
far out and never up close. Labels now appear once a TFR is about 160 dp
across on screen and stay at every closer zoom, including the "Show on
map" zoom; they show through the TFR's own 3D box in tilted views; areas
nested inside each other (the Washington DC rings) share one label. New
"Show labels" switch hides the labels (shapes stay) for screenshots.
1.0 (Nov 2026): first public release. Same code as 0.5.
0.5 (Nov 2026): new icon (airplane over a red TFR ground ring).
0.4 (Nov 2026): labels now show at normal zoom (ATAK hides polyline
labels above 10 m/pixel by default; now scaled to each TFR's size);
"TFR-TAK" listed in Overlay Manager.
0.3 (Nov 2026): pre-release audit (docs/AUDIT.md). Multi-area TFRs
show the right end time; an unreadable schedule part can no longer make a
TFR look ended; an empty FAA list can never wipe the map; alerts survive
a failed detail download; clean stop; cache cleanup; XML parsing
hardened; user manual. 75 unit tests on two days of real FAA data.
0.2 (Nov 2026): "Show TFRs on map" switch (removes every TFR shape;
the list, updates and nearby alerts keep running); the pane is split into
boxes: Active now, Upcoming (soonest first), Text-only (collapsed) and
Ended (with "Show ended", collapsed); box open/closed states remembered.
0.1 (Nov 2026): first test build.

_________________________________________________________________
POINT OF CONTACTS

S2Underground - s2underground@protonmail.com

_________________________________________________________________
PORTS REQUIRED

Outbound HTTPS (443) to tfr.faa.gov, nasstatus.faa.gov,
www.fly.faa.gov, www.faa.gov (overseas notices), www.easa.europa.eu
(European conflict zones), msi.nga.mil (rocket, missile and firing
areas), navcen.uscg.gov (GPS jamming tests), pibs.nats.co.uk (UK NOTAMs),
aviationweather.gov (weather warnings), services6.arcgis.com (FAA ADDS
airspace layers) and raw.githubusercontent.com (the daily GPS file) only.
All together about 10 MB a day when the plugin runs all day.

_________________________________________________________________
EQUIPMENT REQUIRED

None.

_________________________________________________________________
EQUIPMENT SUPPORTED

ATAK-CIV 5.5 and later.

_________________________________________________________________
COMPILATION

Template-based (ATAK plugin template, Gradle 8.14.3, AGP 8.13.0).
Release builds target ATAK 5.6.0. For the 5.5.1 developer build:

    ./gradlew assembleCivDebug -PatakVersion=5.5.0

Unit tests use real FAA files captured Nov 2 and Nov 13, 2026 and the
real gps-quality-daily file for Nov 12, 2026
(app/src/test/resources/fixtures/). The airspace-layer tests use small
hand-made pages in the FAA format until real pages are captured. A live end-to-end test against
tfr.faa.gov runs only on request:

    ./gradlew testCivDebugUnitTest -Ptfr.live=true

The live run also reads all six notice sources from their publishers and
prints what it found. Otherwise they are tested on files recorded on Dec
30 and 31, 2026 (fixtures/notices/; the UK NOTAMs there are made up in
the real form).

_________________________________________________________________
DEVELOPER NOTES

Data source: https://tfr.faa.gov/tfrapi/exportTfrList (JSON list) and
https://tfr.faa.gov/download/detail_<n>_<nnnn>.xml (per TFR). These are
the FAA's public website endpoints; if they change, only jvm/ and
core/TfrListParser / core/TfrXmlParser need updating. Overseas notices:
https://www.faa.gov/air_traffic/publications/us_restrictions and the PDFs
it links. The other notice sources' addresses are in jvm/ZoneClient and
jvm/FeedClient, one reader each in core/notice/ (see docs/DESIGN.md).

Third-party data in the plugin: app/src/main/assets/regions.bin (outlines
of flight information regions, countries and seas), built by
tools/regions/build_regions.py from FAA data, the VATSIM VAT-Spy Data
Project (CC BY-SA 4.0) and Natural Earth. Because of the VATSIM data that
one file is under CC BY-SA 4.0; see app/src/main/assets/regions.txt.
European conflict zone bulletins are (c) European Union Aviation Safety
Agency.
