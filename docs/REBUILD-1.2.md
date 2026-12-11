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
