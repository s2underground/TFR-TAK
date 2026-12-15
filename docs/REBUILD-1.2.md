# TFR-TAK 1.2: rebuilt source (Dec 11, 2026)

The 1.2 source written in Nov 2026 lived only in a chat sandbox that is
gone. Only two debug APKs survived: `1.2-test` (rev 005f344d, the last 1.2
state) and `1.2-r3` (core refactor step 3), plus the 1.2 user manual PDF.
This branch is a clean rebuild of 1.2 on top of the released 1.1 source.

## How it was rebuilt

- 1.1 from this repo was built with the same toolchain and decompiled
  with the same jadx (1.5.3) as the 1.2 APK, and the two were diffed, so
  only real 1.2 changes were carried over (decompiler noise ignored).
- Changed in 1.2: `TfrPlugin`, `ui/TfrPane`, `engine/NasMonitor`,
  `engine/NasSnapshot`, `ui/NasRows` (SAVED COPY), version 1.2 (10200).
- New in 1.2: `atak/ShapeGroup`, `core/airspace/{AirLayer,AirFeature}`,
  `core/gps/DailyGrid`, `engine/{AirspaceSnapshot,AirspaceStore,GpsMonitor,
  GpsSnapshot}`, `net/{ArcGisClient,DailyClient,SafeGet}`,
  `ui/{GpsRows,OverlayPlan}`.
- Everything was rewritten as readable source (names, comments,
  constants), not pasted from the decompiler. Two methods jadx could not
  decompile (`NasMonitor.loadCache`, `AirspaceStore.tile`) were rebuilt
  from the bytecode.
- The rebuilt APK was decompiled again and compared with the 1.2 APK file
  by file, then checked method by method at the bytecode level (see
  "Bytecode check" below), which a decompiler diff can't replace.
- Unchanged from 1.1 (checked): resources, strings, TFR parsing, the TFR
  engine, `HttpFaaClient`, `NasClient`.

## Fixes made while rebuilding (differences from the 1.2 test build)

- `GpsMonitor`: a save error was wiped by the success path; now kept.
- GPS sentence: 1.2 printed "at your position , 40%"; fixed.
- GPS page "How this works" text: matched to the 1.2 user manual and the
  published file's method (the test build still had older wording and
  "about 200 KB"; the file is about 90 KB).

An earlier version of this list also named two `DailyGrid` "fixes" (the
square key shift and a NaN square size). Both came from decompiler
errors: jadx dropped a `(long)` cast and inverted a floating-point test.
The bytecode shows 1.2 was already right in both places, and the rebuild
does the same as 1.2 there.

## Bytecode check (Dec 11)

Both APKs were converted with dex2jar 2.4 and every method of the plugin
package was compared as a bag of instructions (`javap -c`, register and
layout differences ignored; tools in the project's `tools/apk-verify/`),
plus the caught exception types per method and the order of calls and
field writes per method. The original was read in a Vineflower 1.11.1
decompile, which keeps casts and control flow.

- Resources, manifest, `res/` and `assets/`: identical except the
  version string.
- Fixed after the check: `NasMonitor.prune` matched kept files as
  `list-<date>.` instead of 1.2's `list-<date>`, and `NasMonitor.loadCache`
  restored the advisory time under a different (in practice equivalent)
  condition. Both now do exactly what 1.2 does.
- Remaining differences, all reviewed: the three fixes above, and
  compiler-level noise with the same behaviour (hoisted expressions, a
  lambda written as an anonymous class, ternaries split across appends,
  constants declared as fields, anonymous class numbering).

## Control-flow and NaN checks (Dec 12)

Two more checks from the Anemos restore, which the bag of instructions
can't make: `cfg_compare.py` (each method's control-flow graph: a lost
`continue`, `break` or `catch`) and `nan_compare.py --bounds`
(floating-point tests whose NaN result flipped, `<` against `<=`). Run on
the c22cacc test APK against the original 1.2 test APK (005f344d).

- `cfg_compare` flagged 20 methods; each was read in Vineflower
  decompiles of both APKs. One real difference: `NasMonitor.loadCache`
  checked the saved airport time before reading `airports.json`, 1.2
  reads the file first. They differ only when the time is 0 and the file
  can't be read (too large or unreadable): 1.2 then drops the whole saved
  copy, the rebuild kept the advisories. Fixed to read first, as 1.2
  does, with a test (`NasMonitorTest.savedCopyWithoutAirportTime`).
- The rest, same behaviour: the documented fixes (`GpsMonitor.check`,
  the GPS sentence, the GPS page text); try blocks that cover more
  statements that can't throw what they catch (`AirFeature.parse`,
  `DailyGrid.parse`, `AirspaceStore.tile` and `download`); loop-invariant
  values computed once (`DailyGrid.near`, `OverlayPlan.airspace`);
  strings built another way with the same result (`GpsRows.headline`,
  `OverlayPlan.Draw.signature`, `TfrPane.layersPage`); `DailyGrid.hours`
  appending ", " after the "all day" check instead of before (it can
  only return "all day" for the first range, when nothing was appended);
  inlined constants (`gpsRadius()` = 150, `TITLES[0]` = "TFR-TAK"); a
  one-line `publish()` wrapper called directly as `publish(false)`; a
  lambda written as an anonymous class; two anonymous classes numbered
  the other way round (`AirspaceStore$2`/`$3`, identical bytecode).
- `nan_compare`: one hit, the GPS sentence fix (NaN distance gives the
  same branch in both); the two `--bounds` hits are the renumbered
  `AirspaceStore$2`/`$3`.

## Constructor order and pane start test (Dec 15)

One more lesson from the Anemos restore: a view built in a field
initialiser (which runs before the constructor has set the context)
crashed its panel in every restored build, and the bag, cfg and NaN checks
all missed it.

- `order_compare2.py` on the c22cacc test APK against the original 1.2
  test APK: 9 hits, none in a constructor (`AirFeature.parse`,
  `DailyGrid.near`, `AirspaceStore.download`, `AirspaceStore$2.run` and
  `$3.run`, `GpsMonitor.check`, `OverlayPlan$Draw.signature`,
  `TfrPane.gpsPage`, `TfrPane.layersPage`). They are the methods read for
  the control-flow check above, for the same reasons.
- All 51 constructors of the original compared one by one (calls and
  field writes, in order): 50 identical; `AirspaceStore`'s builds `$3`
  where 1.2's built `$2`, the renumbering above.
- No view is built in a field initialiser anywhere on the Android side
  (`ui/`, `atak/`, `TfrPlugin`) of the branch head.
- New `golden/PaneStartTest` (Robolectric): the real pane, opened the way
  the plugin opens it. TfrPlugin's wiring, with everything that runs
  without ATAK kept real (the core's session, `TfrPane` on a context with
  the plugin's theme, `atak/MainThread`, `atak/AtakSettings`,
  `atak/AtakLog`); ATAK's side pane is an activity window, so each step is
  laid out for real. It opens the pane from the toolbar (before and after
  data arrives) and from map taps, shows every page and detail page, taps
  every tappable view on them through the real session, takes the
  nationwide ground stop of Nov 13, restarts offline, and tries a phone
  screen. After each step it draws the pane and fails on a display error
  in the pane, an error logged, or a pane shown but not laid out.
  Screenshots of each step: `app/build/pane-start/`.
- Checked that it fails where it should: with a `TextView` built in a
  `TfrPane` field initialiser before the context (the Anemos bug), with a
  page that throws while drawing, and with a pane that is never laid out,
  all five of its runs fail.
- `unitTests.includeAndroidResources = true` (app/build.gradle) so the
  pane is built with the plugin's own theme (`ATAKPluginTheme`).

## Tests

57 new unit tests (154 in all, 1 live test skipped by default):
`DailyGridTest` (real gps-quality-daily file for 2026-11-12: our percent
and bands give exactly the producer's 129 high and 314 medium squares),
`AirFeatureTest`, `AirspaceStoreTest`, `GpsMonitorTest`, NAS cache tests
in `NasMonitorTest`, `OverlayPlanTest`, `GpsRowsTest`,
`AirspaceClientsTest`.

The airspace-layer tests use SYNTHETIC hand-made pages in the FAA field
format: the real pages captured for 1.2 were lost, and the FAA hosts could
not be reached from the rebuild machine. Real pages should be captured
and added as fixtures.

## Still to check on a device

- Home page layout, tiles and big buttons; back button; MAP buttons.
- Airspace layers download and draw (needs services6.arcgis.com); tap an
  area for its details; drone grid when zoomed in to about 30 NM.
- GPS page with a position; worldwide layer; tap a square.
- Restart in airplane mode: SAVED COPY on the Airspace page, no alert.
