
#import "@preview/polylux:0.4.0": *
#import "formatting.typ": *

#show: userguide.with(
   plugin-name: "TFR-TAK",
   plugin-version: "1.2",
   platform: "ATAK",
   platform-version: "5.6.0",
)


#tak-slide[
  = Overview
#toolbox.side-by-side(columns: (.75fr, 9fr))[
#image("plugin_icon.png", width: 70%)
][
TFR-TAK puts the FAA's *Temporary Flight Restrictions* (TFRs) on the ATAK map by itself, straight from the FAA's public TFR site, *tfr.faa.gov*, and shows *national airspace status*: nationwide ground stops and other FAA Command Center events, and airport ground stops, delay programs and closures. Since 1.2 it also shows *GPS interference* reported by aircraft, worldwide, the FAA's *permanent airspace* (prohibited and restricted areas, the DC SFRA, drone ceilings and more) as map layers, and *airspace notices that are not TFRs*, from six public sources: overseas security notices (such as a closure of Cuban airspace), conflict zones, rocket and firing areas, GPS jamming tests, UK NOTAMs and weather warnings. It can alert you to new ones near you and in *alert zones* you put anywhere on the map. It is meant for people on the ground (incident and disaster response, drone operators, prepared citizens) who want to know when an airspace closure goes into effect near them. Pilots should keep using their aviation apps.

*For awareness only. Not for navigation or flight planning.* The NOTAM text is the authority; the map is a depiction of it.
]
]

#tak-slide[
  = Getting started
- The device needs internet the first time. TFR-TAK loads every active TFR (usually 50 to 60 nationwide) within about a minute, then checks for changes every 10 minutes.
- Tap the *TFR-TAK* toolbar button. The home page shows counts (TFRs near you, ground stops, delay programs, GPS) and six big buttons: *Near you*, *Alert zones*, *Airspace*, *TFRs*, *GPS* and *NOTAMs*. Each opens its page; *‹* returns home. The refresh button (top right) checks right away.
- A national event (such as a nationwide ground stop) shows as a red or amber bar at the top; tap it for the details.
- On the map (home page): *TFR shapes* (ON/OFF) removes every TFR shape from the map, for screenshots or when TFRs don't matter. The list, the updates and the nearby alerts keep running.
- *Labels* (ON/OFF) hides the TFR labels and keeps the shapes, for clean screenshots.
- TFR-TAK also appears in ATAK's *Overlay Manager*, where the TFRs, the notices, the alert zones and the other layers can each be hidden.
- *Security & VIP only* hides every other kind of TFR, on the map and in the list.
- Tap a TFR on the map, or a row in the list, for its details and the full NOTAM text. The *MAP* button on each row (or *Show on map*) zooms to it.
]

#tak-slide[
  = Reading the map
- *Red:* security (14 CFR 99.7 Special Security Instructions) and VIP (14 CFR 91.141). *Orange:* hazard / disaster areas (91.137, 91.138). *Yellow:* air shows and major sporting events (91.145). *Blue:* space operations (91.143). *Purple:* drone restrictions over public gatherings (49 USC 44812). *Grey:* other.
- *Solid outline, stronger fill:* in effect now.
- *Dashed outline, faint fill:* published but not in effect yet, or between its scheduled windows (some TFRs are active only part of each day, or on certain days).
- *Dotted:* no longer in the FAA list, possibly cancelled. It is removed if it is still missing at the next update.
- Labels (type, altitudes, state) appear once you zoom in far enough for the area to be about as wide as its label. In 3D view they show through the TFR's raised shape. Areas of one TFR that lie inside one another share one label.
- In 3D view each area is raised from the ground to its ceiling. Ceilings in feet MSL and flight levels are drawn as height above ground, so the drawn top is never lower than the real one. Floors above the surface are not drawn; the label and details give them.
- A TFR disappears from the map at its published end time, even without a connection.
]

#tak-slide[
  = The pane
- *Top line:* when the FAA data was last received. *STALE* (amber) means no successful update for over 30 minutes: new TFRs may be missing. Problems reaching the FAA site are shown here too; the plugin keeps showing the last data received and keeps retrying.
- *Active now:* TFRs in effect, nearest to you first, with their end time.
- *Upcoming:* published TFRs not in effect yet, or between windows, soonest first, with when they start.
- *Text-only (no map graphic):* TFRs the FAA publishes without a shape, mostly long-standing nationwide security notices. Collapsed by default. Read their NOTAM text.
- *Ended:* only with *Show ended*.
- Tap a box header to open or close it; TFR-TAK remembers.
- Times are shown in Zulu with your device's local time in brackets.

= Details

Each TFR's details show the regulation, place, controlling ARTCC, effective and end times, and for every area its floor and ceiling exactly as published (SFC, ft AGL, ft MSL or flight level), whether it is active now and when that changes, and where its outline came from. Then the *full NOTAM text*, which can be selected and copied.
]

#tak-slide[
  = Near you

Everything from every source within your distance, in one list: what is *in force now*, nearest first, what is *still to come*, and airports with a ground stop, closure or delay. *inside* means you are in it.
- Choose the distance at the top: 10, 25, 50, 100 or 200 NM. It is also the distance for alerts and for *TFR NEAR* on the home page.
- Tap a row for its details; *‹* brings you back to this list. *MAP* zooms to it.
- The bottom of the list says what may be missing from it: a source that is out of date or switched off, and how many TFRs and notices have no area that can be drawn.

= Alert zones

A circle you put anywhere on the map, such as a disaster area or a place you will travel to. You get the same alerts for it as for your own position, and its page lists what is there now.
- Move the map over the place, open *Alert zones*, tap *Add a zone at the map's center* and give it a name. You can have up to 20.
- On a zone's page: its size (10 to 200 NM), *Rename*, *Move to map center*, *Delete*, and *Alerts for this zone* (ON/OFF). Tap a zone's outline on the map to open its page.
- *Zones on the map* hides the circles; the alerts keep working. Zones stay on your device and are never sent anywhere.
]

#tak-slide[
  = Alerts

An ATAK notification tells you when something new is published within your distance (50 NM at first) or in one of your zones, with what it is, how far away or in which zone, and when it starts.
- *Near you* has the switch for alerts around your own position (*Alert me to new ones near me*). *Alert zones* has a switch for each kind of alert: new TFRs, national ground stops and events, airport ground stops and full closures, and each of the six notice sources. All are ON except weather warnings, which are published again every hour or so.
- You are alerted once to each. What was already there when TFR-TAK first read a source, or when you add a zone or move, is not alerted: see *Near you* or the zone's page for it.
- Alerts come only while ATAK is running with TFR-TAK loaded. TFRs and notices published in the meantime are alerted at the next start.
- National events (such as a nationwide ground stop) alert wherever you are.
- Alerts for TFRs follow the *Security & VIP only* filter. A notice source switched OFF does not alert.
- If the details of something new can't be downloaded at first, its alert comes as soon as they are.
]

#tak-slide[
  = Airspace page
- *National · FAA Command Center:* nation-wide events in force, from the FAA Command Center's advisories (fly.faa.gov): ground stops of all airports, nationwide airborne holding, diversion recovery and similar. Each card shows since when, the planned end ("may be extended"), the full advisory text and its number. Red: traffic stopped. Amber: other.
- *Airports:* ground stops (GS), delay programs (GDP), closures (CLSD) and departure/arrival delays reported to the FAA's NAS Status (nasstatus.faa.gov), nearest first. Most closures are partial (for example, closed to non-scheduled transient aircraft without prior permission): those are amber; see the NOTAM in the details. Tap a row for details and *Show on map*.
- The FAA advisories server often answers empty: TFR-TAK retries and never takes an empty answer as "no event". If no answer arrives, the page says so.
- Updated every 5 minutes. Data older than 30 minutes is marked STALE. The last answer is kept on the device and shown (marked *SAVED COPY*) after a restart without signal.
]

#tak-slide[
  = NOTAMs page: airspace notices

Notices that are not TFRs and never appear in the FAA's TFR list. Each source updates by itself, needs no key, and has its own switch; all start ON. OFF takes its notices off the map and out of the lists near you.
#set text(size: 0.92em)
#table(
  columns: (auto, 1fr, auto),
  stroke: 0.5pt + luma(200),
  inset: 5pt,
  [*Source*], [*What it has*], [*Checked*],
  [*Overseas security notices*], [FAA bans and warnings for U.S. operators in other countries' airspace: Cuba, Haiti, Iran, Ukraine and others], [15 min],
  [*European conflict zone bulletins*], [EASA's warnings for airlines about airspace over or near conflicts], [1 hour],
  [*Rocket, missile and firing areas*], [Rocket launches, falling space debris, missile and gunnery areas at sea, worldwide, from the NGA's warnings to ships], [1 hour],
  [*GPS jamming tests*], [Planned U.S. military tests, from the Coast Guard's schedule. The circle is the largest distance given. The hours are not in the schedule], [3 hours],
  [*UK airspace NOTAMs*], [Restricted, danger and warning areas in the United Kingdom for the next 7 days], [1 hour],
  [*Aviation weather warnings*], [SIGMETs worldwide (thunderstorms, turbulence, icing, volcanic ash, cyclones) and U.S. AIRMETs and center advisories], [15 min],
)
- Tap a source for its list, and a notice for its full text. Below the sources are the notices nearest to you, within 500 NM.
- A source that is *OLD*, *INCOMPLETE*, *NOT UPDATED* by its publisher or has *NO DATA* says so in amber, here and on the home page. The last good copy stays on the map and is kept for offline use.
]

#tak-slide[
  = Notices on the map
- *Red:* prohibition or restriction. *Orange:* advisory or airspace warning. *Purple:* conflict zone. *Pink:* rocket, missile and firing areas. *Yellow:* GPS jamming tests. *Blue:* weather. *Brown:* volcanic ash.
- *Solid outline:* in force. *Dashed:* not active yet, or between two of its times. *Dotted:* gone from its publisher's list, possibly withdrawn.
- *IN FORCE ... see the text* means the notice is active at certain hours or days that TFR-TAK can't work out with certainty: it is shown for its whole period, and the text has the times.
- Many notices give an area in words, such as "the Tehran flight information region" or "south of 19 degrees north". TFR-TAK draws those from built-in outlines. They are *approximate*, and the details say so. Where a notice covers only part of a region, the whole region is shown and marked as such.
- A notice whose area can't be read is never hidden: it is in its source's list with a note and its full text.
- Obvious misprints in a schedule's coordinates (such as longitude 197 for 97) are corrected, and the details say what was printed.

== What is not in the plugin
- U.S. NOTAMs other than TFRs (ATC and navaid outages, runway and airport closures): the FAA's NOTAM service needs a key of your own.
- Other countries' NOTAMs, Canada's and Mexico's included, except the United Kingdom's: their lists are not open to apps like this one.

So an empty map does not mean there is nothing. Before you fly abroad, check that country's NOTAMs.
]

#tak-slide[
  = GPS page
- *GPS near you* (150 NM), from yesterday's aircraft reports (UTC day): *Good* (green), *Degraded* (amber) or *Bad* (red). Red: a square within 50 NM where over 10% of aircraft reported degraded GPS (likely jamming or spoofing); amber: 2 to 10% within 50 NM, or over 10% further out; *No data*: too few aircraft flew near you.
- *Hours with degraded GPS nearby* (UTC), the list of degraded squares near you (tap one to pan to it), and *GPS interference (worldwide)* (ON/OFF): amber and red squares of about 30 NM anywhere in the world. Tap one on the map for its numbers.
- Method: aircraft in the air reporting position accuracy and integrity below the ADS-B Out minimums for 30 s or more, confirmed by another aircraft within the hour. Parked aircraft, radar rebroadcasts, uncertified receivers and receivers faulty all day are left out. Percent = (bad − 1) / aircraft, as on GPSJam.
- Measured at altitude: on the ground the effect is usually smaller. It can't tell jamming from spoofing or a test.
- Every device downloads the same daily file (about 100 KB) from S2Underground's gps-quality-daily: nothing about you or your map is sent. It is kept on the device for offline use.

= Map layers

Home page, *Airspace layers*: FAA permanent and long-term airspace, each layer ON/OFF. *Prohibited areas*, *DC SFRA and special rules areas*, *National defense and security areas* and *Air defense zones (ADIZ)* start ON; restricted areas, MOAs, warning and alert areas, drone ceilings near airports (FAA UAS facility map; zoom in to about 30 NM across), national security drone restrictions, stadiums, Class B, C and D, flight regions (FIRs, U.S. and Pacific) and ATC centers start OFF. Tap an area on the map for its floor, ceiling, schedule and agency. Layers are saved on the device for offline use and refreshed weekly.
]

#tak-slide[
  = Without a connection

The last FAA data is kept on the device (`atak/tools/tfrtak/`), so the TFRs, the notices, the airspace status and the map layers come back after a restart without signal. Active / upcoming / ended keep being worked out from the published times. TFRs posted, changed or cancelled while offline can't be known: watch the *STALE* warning.

= How the data is checked
- Every outline is built from the TFR's published definition (points, circles and arcs on WGS84) and checked against the FAA's own graphic. If they disagree, the FAA's graphic is shown and the details say so.
- If any part of a TFR can't be read with certainty, the details say so and TFR-TAK errs on the side of showing the restriction: an unclear schedule is shown as active for its whole period; an unreadable outline is listed as text-only.
- A glitch on the FAA site can't wipe the map: an unreadable or empty answer changes nothing (the warning at the top says so), and a much shorter list is only believed once it has lasted 30 minutes.
]

#tak-slide[
  = Caveats
- For awareness only. Not for navigation or flight planning. Before any flight, including drones, check the current NOTAMs at #link("https://tfr.faa.gov")[tfr.faa.gov] or with Flight Service (1-800-WX-BRIEF).
- Not every restriction is a TFR: permanent airspace is shown only through *Map layers*, and restricted areas and MOAs there are active only at their published times or by NOTAM.
- Some TFRs have no shape in the FAA data and are listed as text only.
- Notices come from public lists that their publishers keep up by hand: one can be late there. The outlines of countries and flight regions are good to about a mile or two and must not be used to decide which side of a line you are on.
- TFRs and notices posted after the last successful update are not shown. TFRs are often issued at short notice during incidents.
- Altitudes are shown as published and never converted; MSL altitudes are above sea level, not above the ground where you are.

= Source

FAA Temporary Flight Restrictions, #link("https://tfr.faa.gov")[tfr.faa.gov]: the list of active TFRs and each TFR's published XML. FAA NAS Status (#link("https://nasstatus.faa.gov")[nasstatus.faa.gov]) and the FAA Command Center advisories database (#link("https://www.fly.faa.gov/adv/advADB")[fly.faa.gov]). Notices: #link("https://www.faa.gov/air_traffic/publications/us_restrictions")[faa.gov] (Prohibitions, Restrictions and Notices), #link("https://www.easa.europa.eu/en/domains/air-operations/czibs")[easa.europa.eu] (conflict zone bulletins, © European Union Aviation Safety Agency), #link("https://msi.nga.mil")[msi.nga.mil] (NGA), #link("https://www.navcen.uscg.gov")[navcen.uscg.gov] (U.S. Coast Guard), #link("https://pibs.nats.co.uk")[pibs.nats.co.uk] (NATS) and #link("https://aviationweather.gov")[aviationweather.gov] (NOAA). Region outlines: FAA, VATSIM VAT-Spy Data Project (CC BY-SA 4.0) and Natural Earth. Map layers: FAA aeronautical data (ADDS). GPS quality: S2Underground #link("https://github.com/s2underground/gps-quality-daily")[gps-quality-daily], built from adsb.lol open data (ODbL 1.0). TFR-TAK is not endorsed by the FAA or any of these publishers. Contact: S2Underground, s2underground\@protonmail.com.
]
