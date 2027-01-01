# TFR-TAK pre-release audit (0.3, Nov 2, 2026)

Two passes, run independently:

1. **Independent code review**: a separate reviewer that had not seen the
   development reasoning read the whole code base, checked every ATAK API
   against the SDK bytecode, probed about 30 live FAA files, and reproduced
   findings with throwaway tests.
2. **Data, security and release pass**: regression against a second day of
   live FAA data, SpotBugs 4.8.6 + FindSecBugs 1.13 (a stand-in for the
   TAK.gov Fortify scan), and the TAK.gov Third Party Pipeline requirements.

Every confirmed finding is fixed in 0.3 and has a regression test
(`core/AuditRegressionTest`, `engine/TfrEngineTest`).

## Findings

| # | Sev | Finding | Fix (0.3) |
|---|---|---|---|
| H1 | High | A multi-area TFR's "ACTIVE until" used the earliest change of any area (e.g. another area's next start). Live 6/2481 (Clear AK, security) said "until Nov 3 1100Z"; it runs to Mar 14 2027. | `Tfr.nextChange`: when active, the end of the last active area, chaining areas that overlap or touch; an active area with no end = no end. |
| H2 | High | A schedule part that couldn't be read was dropped; the "uncertain = active for its whole period" rule then covered only the readable parts, so an area could show EXPIRED while in force. | Uncertain schedules also get the NOTAM's overall effective/expiry period. |
| M3 | Med | A valid but empty FAA list was accepted after 3 answers, then everything was removed on the next poll and the device cache deleted (~24 min). | An empty list is never accepted while ≥3 TFRs are held (nationwide SSIs are always listed): picture kept, problem shown, STALE after 30 min. A drop below half must persist 30 min. |
| M4 | Med | A new TFR whose detail download failed in the poll that first listed it was never alerted; failed details waited a full 10 min. | Persisted "alert pending" until the detail is read (24 h cap); failed details retried every 2 min (5 times). |
| M5 | Med (plausible) | Day-of-week windows were applied to UTC days only; if the FAA means local days, windows near midnight UTC could land on the wrong day. | A window counts on its UTC day **or** its local day (NOTAM `codeTimeZone`); unknown zone with day limits = uncertain. Can only show more days, never fewer. |
| M6 | Med | `stop()` queued its flag and then discarded the queue, so a running poll kept fetching (without the 250 ms gap) and writing the cache. | `stopped` is volatile and set directly; checked between requests, before parsing, saving and publishing. |
| L7 | Low | `.bak` and `.corrupt-*` cache files were never deleted. | Removal deletes `.bak`; start-up sweep removes orphans and `.tmp`, keeps the newest 5 quarantined files. |
| L8 | Low | A TFR with some areas undrawn gave no hint in the list. | Row note "N of M areas have no map graphic. Read the NOTAM text." |
| L9 | Low | A UTF-8 byte-order mark on the list would reject it on every poll (the FAA's XML files carry one). | BOM stripped. |
| L10 | Low | The DOCTYPE pre-check looked at the first 4 kB only; parser defences were set through a helper with an empty catch. | Whole file scanned; UTF-16/32 refused; direct `setFeature` calls incl. `FEATURE_SECURE_PROCESSING`, `setXIncludeAware(false)`, an entity resolver that returns nothing; narrow catches. |
| L11 | Low | Network-supplied NOTAM ids flowed into file names and URLs (validated by regex only). | `NotamId.fileKey` rebuilds the name from the two parsed integers. |
| L12 | Low | The pane's list (≈4,200 vertices of distance work) was rebuilt every minute on the main thread even when hidden. | Rendered only while the pane is visible. |
| L13 | Low | Map shapes were redrawn only if point count / first / middle point changed; an unknown regulation code became grey "Other" (hidden by the security filter). | Signature covers every point; category falls back to the list's type word. |
| D1 | Low | "0 ft MSL" floors (live 6/4857) showed as "0 ft MSL". | Shown as SFC. |
| D2 | Info | Details didn't show the exact regulation cited or the issue time. | Added ("cited: 91.137(a)(1)", "Issued: ..."). |

## Verified sound

- ATAK API use matches the SDK bytecode (Polyline extrusion defaults,
  `centerPointLabel`, `ignoreMenu`, `postNotification`, `scaleToFit`,
  `findMapGroup`/`deepFindUID`); snapshots handed to the main thread;
  listeners removed on stop.
- Arc direction, circles and the outline cross-check: all 103 drawn areas
  across both days match the FAA's graphic; midnight-crossing windows;
  junk dates in `startTime`/`endTime` (live 6/4687 carries another NOTAM's
  dates) are ignored as designed.
- Altitudes shown as published; the network client (fixed host, no
  redirects, size caps, truncation check).

## Data regression

| Set | TFRs | Areas | Drawn & confirmed | Text-only | Warnings |
|---|---|---|---|---|---|
| 2026-11-02 (morning) | 54 | 65 | 50 | 15 | 0 |
| 2026-11-03 UTC (evening) | 55 | 68 | 53 | 15 | 0 |
| Live run at build time | 55 | 68 | 53 | 15 | 0 |

New TFR forms seen in the evening set and now covered by tests: SFC–FL250
daily windows (6/4687, 6/4688), a 0 ft MSL floor (6/4857), two separate
periods (6/4390).

## Static analysis (SpotBugs + FindSecBugs, max effort)

Remaining, accepted, expected from Fortify too:
- **Path manipulation** (`new File(dir, name)`): names are built from
  parsed integers (`detail_%d_%04d.xml`) or come from listing the plugin's
  own cache folder.
- **SSRF** (`HttpFaaClient`): the URL is a fixed `https://tfr.faa.gov` path
  plus two integers; host allowlist checked before connecting and on the
  response; redirects refused. (GhostMaps' Fortify scan reported SSRF on a
  similar client despite an allowlist.)
- **ReDoS** on the time pattern: no nested quantifiers, and input is capped
  at 40 characters before matching.
- Exposure-of-internal-representation and Unicode case-mapping notes:
  false positives (constructor injection; `toUpperCase(Locale.US)` on ASCII
  codes).

## Not covered by automated tests (device checklist)

- Labels visible (flat and tilted 3D, incl. the DC rings); tap opens details without ATAK's
  shape menu; 3D extrusion (FL430 areas ≈ 13 km); "TFR-TAK" in
  Overlay Manager; Show on map zoom; notification; map switch; box states.
- Offline restart: airplane mode, restart ATAK, TFRs return with the
  connection warning.
- Minified release APK, not just debug.

## Device test of 0.3 (Nov 2, 2026, dev tablet, ATAK 5.5.1)

Passed: tap opens details (no radial menu), 3D extrusion, Map / Show on
map zoom, map switch, box collapse, airplane-mode restart.
Failed, fixed in 0.4:
- **Labels not shown.** ATAK draws a polyline's `centerPointLabel` only
  below `maxLabelRenderResolution`, default 10 m/pixel (street level), in
  both `GLPolyline` and `GLPolylineFeature`. Now set per shape to
  extent / 150 px (min 10 m/px).
- **Not in Overlay Manager.** A map group added to the root is not listed;
  it must be registered with `getMapOverlayManager().addOverlay(new
  DefaultMapGroupOverlay(...))` (as ATAK's HelloWorld sample does). Group
  renamed "TFR-TAK"; icon passed as base64:// (URL_SAFE|NO_WRAP, the flags
  `ATAKUtilities.setIcon` decodes with). New shapes inherit the group's
  visibility, so hiding it in Overlay Manager also hides TFRs posted later.

## Field reports after 1.0 (Nov 5, 2026) — fixed in 1.0.1

1. Labels appeared at globe zoom and never when zoomed in. The 0.4 fix
   set only `maxLabelRenderResolution`; ATAK's feature renderer reads it as
   the **fine** limit and takes the coarse limit from
   `minLabelRenderResolution` / `minRenderScale`, so large TFRs got crossed
   limits.
2. First 1.0.1 test build: a small upcoming VIP TFR (6/5767, 5 NM) was
   labelled when zoomed far out, and the permanent Washington DC TFR
   (4/9383: a 30 NM ring with "Area B" inside it, SFC–17,999 ft MSL)
   showed no label at any zoom. Causes, from the ATAK 5.5.1 engine source:
   - ATAK compares labels against whole tile levels, rounding the limit
     down (up to 2x coarser), and counts physical pixels: on the tablet
     the "150 px" rule meant about 40 dp.
   - In a tilted 3D view ATAK depth-tests labels, and extruded shapes write
     depth: a label on the ground inside a TFR's box is hidden by the box.
     The DC rings are tall and nested, so their labels were always inside
     a box.

   Fix: labels drawn by `atak/LabelLayer` through ATAK's label manager
   with the x-ray hint; nested areas of one TFR share one label; the zoom
   limit is the level at which the area spans 160 dp on that screen,
   rounded so it can't come early. Tests:
   `PresentationTest.labelZoomIsExactAndFitsShowOnMap`,
   `nestedDcRingsShareOneLabel`, `ui/MapPlanLabelTest`.

## Field report after 1.0.1 (Nov 13, 2026) — fixed in 1.0.2

A 3 NM Disney World TFR (6/6924) kept its label at 26 NM and 280 NM
scale-bar zooms, while the "Show labels" switch (show/hide) worked. So
the label manager honoured `setVisible` but not the per-label level of
detail on that device. 1.0.2 sets the level of detail wide open and shows
or hides each label itself: on every map move (at most every 150 ms) it
projects the area's bounding-box corners to the screen and shows the label
while the diagonal spans at least 160 dp. This also behaves in tilted
views (far areas look smaller). Hints set explicitly (ATAK defaults +
x-ray): `getHints()` returns 0 for a label still queued.

## 1.1 audit (Nov 13, 2026): national airspace status and new pane

Scope: `core/nas` (Advisory, National, AirportEvent), `net/NasClient`,
`engine/NasMonitor`, `ui/NasRows`, the rebuilt `ui/TfrPane`, plugin
wiring and alerts. Checked against data captured during the Nov 13, 2026
nationwide ground stop (fixtures/nas/2026-11-13) and a live run (the
monitor found ADVZY 120 with its text, 2 Canadian airport ground stops
and 6 closures in 40 s).

| # | Sev | Finding | Fix |
|---|---|---|---|
| N1 | High | The national ground stop is not in the airport feed at all (only "NATIONAL STOP" reasons on delays). | National events read from the Command Center advisories. |
| N2 | High | The advisories server answers "no advisories" / "NO Advisory." to most requests at random (≈4 in 5). Taken at face value, the plugin would show "no national event" during one. | Retries (list 8, text 6); empty = unknown, never none; a day's list only grows; "no answer" shown as a problem and STALE. Tests: `NasMonitorTest`. |
| N3 | Med | A manual refresh started a second poll chain (double polling). | Poll generation: only the newest chain runs; refresh ignored within 30 s. Test. |
| N4 | Med | Most "closures" are partial (non-scheduled transient GA, PPR); red + alerts would cry wolf. | `partial` closures amber, not alerted. Test. |
| N5 | Low | If the first airport fetch failed, the next good one would alert on existing ground stops. | Airport alerts start from the first good fetch. |
| N6 | Low | Advisory maps would grow forever. | Only today's and yesterday's (UTC) kept. |
| N7 | Low | A literal BOM in source (lint error). | Escaped. |

Static analysis (SpotBugs 4.8.6 + FindSecBugs 1.13) on 1.1: SSRF on
`NasClient` (URLs are fixed strings + integers, host allowlist before
connecting and on the response, no redirects; same as `HttpFaaClient`),
plus style notes (inner classes, float compare in a sort). Nothing else
new. Fortify is expected to report the SSRF and the existing XML items.

Not covered by automated tests: the pane on a device (tabs, bar, cards,
toggles), notifications, map pan from an airport.

Known limits (1.1): airspace status is not cached on the device (after a
restart without signal the tab says nothing was received); national
classification is by title keywords from the Command Center's own titles
(new wording could be missed: then it still appears nowhere wrong, just
not as national); event ends are the FAA's planned times.

## 1.2 audit (Jan 1, 2027)

Scope: everything new since 1.1: the six notice sources (`core/notice`,
`core/region`, `NoticeMonitor`, `FeedMonitor`), Near you, alert zones and
alerts (`core/watch`, `NearRows`, `Alerts`), GPS quality, airspace layers,
the offline copies, the network clients and the map drawing. Done by
reading the code; by comparing every position and time with an independent
reader (Python) on that day's live files; with SpotBugs 4.9.3 + FindSecBugs
1.13; and by timing it. Found and fixed (regression tests in
`FeedReadTest`, `FeedMonitorTest`, `NoticeMonitorTest`, `AtomicFilesTest`,
`SafeGetTest`):

| # | Sev | Finding | Fix |
|---|---|---|---|
| A1 | High | A sea warning with a period and daily hours, or daily hours of several sorts (live HYDROPAC 3551/26, 3831/26), was shown as not in force outside the first hours read, though it was. | In force from its first day, with the hours and "other times: see the text". |
| A2 | High | One unexpected error while polling (also out of memory on a big file) ended that source's updates until ATAK was restarted. | The next poll is booked whatever happens; such an error counts as a failed file. |
| A3 | Med | One unreadable saved notice dropped the source's whole offline copy; an unreadable TFR state file stopped the start. | Only that notice is left out; the state file is moved aside. |
| A4 | Med | With the device's clock set back, refreshes and re-reads stopped until the clock had caught up. | A time in the future counts as long ago. |
| A5 | Med | A server that trickles its answer could hold a source's thread for hours (only the gaps between bytes were limited). | 5 minutes at most for one answer, all clients. |
| A6 | Med | One odd row in the GPS test schedule dropped the whole schedule; two tests with one number became one. | Rows are read one by one, an unreadable one is listed with its text; a second one gets "#2". |
| A7 | Med | "Within N miles of" a list of positions drew the circle at the first only. | One at each position. |
| A8 | Med | UK NOTAMs that set up a radio or transponder mandatory zone weren't taken. | Taken, except those that withdraw one. |
| A9 | Low | A U.S. AIRMET for 1500Z was shown as not in force at 1400Z, while nothing else covered that hour. | In force from 1.5 hours before its time. |
| A10 | Low | A weather warning without a drawable area said that it covered the area around all its points. | Said only if an area is drawn. |
| A11 | Low | A write cut off by a power loss lost the saved file, though its `.bak` was there; unreadable copies could pile up. | `.bak` is read; the newest unreadable copy only is kept. |
| A12 | Low | A crafted PDF could take long or much memory within the size limits. | Limits on drawing commands and font map entries. |
| A13 | Low | An error while opening the zone name dialog would have reached ATAK. | Caught and logged. |

Checked on the live files of Jan 1, 2027:

| Source | Read | Compared with |
|---|---|---|
| TFRs | 50 TFRs, 65 areas: 47 match the FAA's outline, 2 use it (said so), 16 text only | the FAA's own outline |
| Overseas (FAA) | 24 notices | text and times of all PDFs against pdftotext: same |
| Europe (EASA) | 17 bulletins | the same |
| Rockets, missiles, firing (NGA) | 29 warnings | every coordinate on an outline, after A1 and A7 |
| GPS tests (Coast Guard) | 2 tests, both with a misprinted longitude | read by eye: both put right, and said so |
| UK NOTAMs (NATS) | 296 of 882 | all ids and times the same; every area within its NOTAM's own circle |
| Weather (NOAA) | 148 warnings | all ids, times and corners the same |

Verified sound: HTTPS only, fixed hosts checked before connecting and on
the answer, no redirects, size caps; nothing about the user, the position or
the zones in any request; no secrets or foreign jars in the repository; no
Android API above 21 (lint); all 90 patterns match the same in Android's
regex engine (ICU) and the JVM's; no pattern with nested repeats. Speed with
all 516 notices (37,713 points) on a desktop JVM: 5 ms a minute, and 0.1 to
2 ms per map move.

Static analysis: 63 notes, none new to fix. Fortify will again report the
fixed-host requests (SSRF) and the XML reader, both explained above.

Tests: 313 (ATAK, 2 of them live and run on request), 22 (desktop harness)
and the TAK-X build pass; lint has no errors.

Accepted:
- A new version of an EASA bulletin keeps its number, so it isn't alerted
  as new. Moving into range of something in force already isn't either.
- Warnings that give only a track line aren't drawn, and say so.

Not covered by automated tests (device checklist): the Near you and Alert
zones pages on a tablet, the name dialog, a tap on a zone's line, a
notification from a notice and from a zone, the signed (minified) APK.

## Known limits (by design, stated in the manual)

- Awareness only, not navigation. Since 1.2 permanent airspace and six
  sources of other notices are in, but not U.S. NOTAMs other than TFRs, nor
  other countries' NOTAMs besides the UK's (said on the NOTAMs page).
- 15 TFRs have no geometry anywhere in FAA data: listed text-only.
- Ceilings in MSL / flight levels are drawn as heights above ground
  (overstates, never understates).
- FDC numbers wrap yearly; a removed TFR's files are deleted, so a reused
  number starts fresh.
