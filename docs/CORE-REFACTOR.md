# TFR-TAK core refactor

Goal: an app core in plain Java that does everything TFR-TAK works out, with
ATAK as a thin layer on top, so the same core can later run in a desktop
host and in TAK-X. Follows Blast-TAK's reference (branch `core-refactor`,
`docs/CORE.md`).

This is a rebuild. The first pass (Nov 16, 2026) was lost with the old chat
sandbox before it was pushed; it is being redone from scratch on branch
`rebuild-1.2`, after the 1.2 rebuild (see `REBUILD-1.2.md`), using the
decompiled 1.2-r3 test build and the old notes as the blueprint. The
refactor is done on top of 1.2, and 1.2 is released once it is converted,
so users update once.

## Steps

| Step | What | State |
|---|---|---|
| 0 | Inventory | done (below) |
| 1 | Golden snapshots of 1.2's behaviour (tests only) | done |
| 2 | Wall off the core: moves (2a), core/json, core/Num, boundary test (2b) | done |
| 3 | Overlay model (core/overlay); ATAK layers draw only the model | done |
| 4 | Screen model for the pane: golden of 1.2's own pane (prep), model + renderer (4a), controller (4b) | done (prep, 4a, 4b) |
| 5 | Ports: clock, settings, position, notifications, alerts in the core, GPS save time (5a); map, UI thread, pane, log, the plugin's session in the core (5b) | done (5a, 5b) |
| 6 | Hosts away from ATAK: desktop test harness (6a), TAK-X plugin (6b) | done (6a, 6b) |

Every step after 1 must leave the golden files unchanged, unless a change is
intended and its diff is reviewed.

## Step 0: inventory (1.2, e6208fb)

- Plain Java already (about 7,700 lines): `core/` (parsers, geometry,
  schedules; `core/nas`, `core/airspace`, `core/gps`), `engine/` (TFR
  engine, NAS, airspace and GPS monitors on a `Scheduler`, immutable
  snapshots), `net/` (java.net clients), and the pure presenters
  `ui/Format`, `Rows`, `NasRows`, `GpsRows`, `MapPlan`, `OverlayPlan`.
- Android/ATAK (about 2,800 lines): `ui/TfrPane` (1,485), `atak/MapLayer`,
  `LabelLayer`, `ShapeGroup` (655), `TfrPlugin` (854).
- The core still uses `org.json` (Android's copy on the device, json-java
  in tests: TfrEngine, TfrListParser, AirFeature, AirportEvent, DailyGrid)
  and Java 8 helpers that Android only has from 7.0 on, relying on the
  build's backports (`Math.floorDiv`/`floorMod` in Schedule and DailyGrid,
  `Double.hashCode` in LatLon); step 2 replaces both.
- Local files the core writes (formats to keep): engine `state.json` and
  `details/`, NAS cache `state.txt` + raw pages, airspace layer pages +
  `ok.txt` and grid tiles, GPS `latest.json.gz`.
- TFR-TAK sends nothing over the network to other TAK users (no CoT).

## Step 1: golden snapshots

Test-only. `app/src/test/java/.../golden/`:

- `GoldenSnapshotTest`: builds seven text files from real inputs and
  compares them with `app/src/test/resources/golden/`:
  - `tfr-parse.txt`: the FAA list and every detail XML of the Nov 2 and
    Nov 3 captures, plus damaged input.
  - `tfr-present.txt`: the engine's first load of each set, then the items
    at +0 h, +3 h and +26 h: status and warning lines, each TFR's state and
    next change, list rows and sections (UTC and New York, no position / DC
    / LA, three filters), detail pages, the map plan (shapes, labels, label
    levels) and `Format` outputs.
  - `nas.txt`: airport events, advisory lists and texts, national events at
    seven times with and without texts, status lines, airport rows.
  - `nas-session.txt`: the NAS monitor in virtual time (requests, snapshots,
    cache files, date rollover, offline restart from the saved copy).
  - `airspace.txt`: every airspace layer from SYNTHETIC pages (the real
    captures were lost), damaged pages, overlay views and what is drawn.
  - `gps.txt`: the real Nov 12 daily file: flagged squares, areas and pane
    text at twelve places, overlay views, damaged files.
  - `sessions.txt`: TFR engine, airspace store and GPS monitor sessions.
  - The same seven texts must come out identically with the default locale
    set to German and the default zone to Asia/Tokyo.
- `Dump`: writes any value from its public fields (sorted, fixed number
  format, hash sets sorted, never an identity hash).
- `MapSpec`: what `atak/MapLayer`, `LabelLayer` and `ShapeGroup` put on the
  map, transcribed by hand because those classes need ATAK to run. Change
  it together with the ATAK layer.
- `VirtualScheduler`: virtual time for the engine sessions.

Not covered (needs ATAK or a device): the pane's layout (`TfrPane`), the
plugin's wiring (`TfrPlugin`), and real ATAK rendering. Step 4 adds a
golden of the pane itself (below).

To regenerate after an intended change:

```
gradle -PatakVersion=5.5.0 :app:testCivDebugUnitTest -Ptfrtak.golden.update=true
```

then review the diff of `app/src/test/resources/golden/` before committing.

Found while writing the goldens (left as in 1.2; see step 2b for where each went):

- The GPS monitor dates its saved copy by the file's modification time, so
  a restart reads the device clock through the file system. The session
  test sets that time explicitly.
- `GpsRows.headline` and `sentence` assume an area; the pane only calls them
  when there is one.

## Step 2a: moves only

No logic changed; the goldens are unchanged.

- `engine/*` → `core/engine/` (the FAA client interface `FaaClient` with
  them; `ExecutorScheduler` excepted).
- The pure presenters `ui/Format`, `Rows`, `NasRows`, `GpsRows`, `MapPlan`,
  `OverlayPlan` → `core/present/`.
- `ExecutorScheduler` and the HTTPS clients (`HttpFaaClient`, `NasClient`,
  `ArcGisClient`, `DailyClient`, `SafeGet`) → `jvm/`: plain Java a desktop
  or TAK-X host can reuse, but not part of the core (they open network
  connections and threads).
- `ui/` keeps only the Android pane; `atak/` and `TfrPlugin` are unchanged
  apart from imports. Tests moved with their classes.

## Step 2b: core/json, core/Num, boundary test

The core no longer uses anything outside plain Java. Goldens unchanged.

- `core/json` (`JSONObject`, `JSONArray`, `JSONException`, `Reader`,
  `Values`): Android's org.json behaviour for the parts the core uses, so
  the core reads and writes JSON the same on a device, a desktop and in
  tests. That includes the lenient parts (comments, single quotes, `=` and
  `;` separators, bare words, octal and hex numbers, a missing array value
  is null, text after the value is ignored, a byte order mark is skipped),
  the opt coercions (optString of a JSON null is "null", "12.7" reads as
  int 12) and the writer (no spaces, `/` written as `\/`, whole doubles
  without ".0", negative zero as "-0", toString null when a number cannot
  be written). It follows current Android where Android has changed:
  members keep insertion order, and a malformed unicode escape is a
  JSONException. Two additions: nesting deeper than 512 is an error (Android
  would run out of stack) and null input is a JSONException (Android:
  NullPointerException). TfrEngine, TfrListParser, AirFeature,
  AirportEvent and DailyGrid use it.
- Tests now read JSON with Google's JVM build of Android's own org.json
  (`com.vaadin.external.google:android-json:0.0.20131108.vaadin1`) instead
  of json-java (`org.json:json:20240303`), which differs from Android in
  places (decimals as BigDecimal, optString of null, duplicate names).
  `core/json/AndroidJsonParityTest` checks `core/json` against it: about
  120 awkward inputs, every JSON fixture (both TFR lists, the NAS event
  files, the real Nov 12 GPS file, the synthetic airspace pages), every opt
  method with and without a fallback, and writing. That build is from
  2013; the two changes Android made since (above) were checked against
  the current AOSP source (`libcore/json`), and the test treats them as
  current Android does.
- `core/Num`: `floorDiv`, `floorMod` and `hash`, in place of
  `Math.floorDiv`/`floorMod` (Schedule, DailyGrid.near) and
  `Double.hashCode` (LatLon), which Android only has from 7. 1.2 was
  already safe on older devices because the Android build backports them
  (the 1.2 APK carries `ExternalSyntheticBackport` classes for LatLon,
  Schedule and DailyGrid); `Num` keeps the core from depending on that.
- `core/CoreBoundaryTest`, copied from Blast with TFR's package: no
  Android, ATAK, TAK-X, desktop UI, org.json or plugin platform layer in
  `core/`; no formatting, case change or calendar without a Locale or zone,
  no default locale or zone, no clock reads; no Java library calls newer
  than Android 5.
- 175 tests (13 new), 0 failures, 1 skipped (live FAA test); lint 0 errors,
  the same 3 warnings.

From the step 1 findings: the GPS monitor dating its saved copy by the
file's modification time moves to step 5, where file access goes behind
the store port and the save time can travel with the copy.
`GpsRows.headline` and `sentence` stay as they are: the pane only calls
them with an area.

## Step 3: overlay model

What goes on the map is now described in the core, and the ATAK layer only
renders it. Goldens unchanged.

- `core/overlay`:
  - `Style` and `OverlayShape`: Blast-TAK's shared vocabulary (colours,
    width, line kind; circle, polygon, polyline), with TFR-TAK's extras on
    the shape: owner (what a tap opens), extrusion height, the one-line
    label and extent for hosts that can only label a shape, and a
    signature that changes when anything drawn changes.
  - `OverlayLabel`: a label the host draws on its own (x-ray in ATAK):
    text, anchor, the box whose on-screen size decides it, its shapes, and
    the minimum span (160 dp), which used to be fixed in the ATAK layer.
  - `Overlays`: `tfrs()` (MapPlan shapes and labels), `airspace()` and
    `gps()` (OverlayPlan outlines), the three map group names, the TFR
    line width, and `tapKind`/`tapOwner`, which used to be uid prefix
    checks in `TfrPlugin`.
- `atak/MapLayer`, `LabelLayer`, `ShapeGroup` take the model;
  `TfrPlugin` builds it and routes taps through `Overlays`.
  `AtakLayerBoundaryTest` keeps `atak/` to `core/overlay` and `LatLon`.
- `MapSpec` (the goldens' transcription of the ATAK layer) now reads the
  model too; the planners' own facts (area name, center, extent, tile
  levels) are still printed beside it from `MapPlan`.
- New `OverlaysTest`: the model carries exactly what the planners planned
  (every point, colour, line, height, label, box), on the real fixtures and
  the synthetic airspace pages; taps; signatures; points copied.
- Checked in bytecode against the 1.2 APK: every method of `atak/` and
  `TfrPlugin` makes the same ATAK and Android calls in the same order as
  1.2 (only the data now comes from the model). Shape signatures changed
  form (all points hashed for airspace and GPS too, where 1.2 sampled
  two), which only decides what is redrawn.
- 184 tests, 0 failures, 1 skipped; lint 0 errors, the same 3 warnings.

## Step 4 prep: golden of 1.2's own pane

Test-only, taken from the unchanged 1.2 `TfrPane` before the screen model,
so 4a and 4b can prove they build exactly the same pane.

- `golden/PaneSnapshotTest` runs the real pane with Android's own views on
  the JVM (Robolectric 4.18.1, Android 14, 400 dp wide at 2 px per dp) in
  35 states: every page, the three detail pages, nothing loaded, failing,
  stale and saved-copy data, the FAA listing no TFRs, each TFR filter, a
  collapsed section, map switches off, New York time, an area or TFR that
  has gone, back from a detail page, and a display error.
- `golden/pane.txt` records, for each state, every view with every property
  the pane sets (`ViewDump`: layout and weights, margins, padding, minimum
  sizes, gravity, backgrounds down to corner radius, stroke and dash, text,
  size, colour, typeface, letter spacing, line limits, selectable, enabled,
  alpha, clickable, content description, visibility), then each tappable
  view (up to four rows of one list) tapped on a fresh pane: the calls the
  pane makes to the plugin, the page it opens and a fingerprint of every
  view afterwards. Nothing in it depends on fonts.
- `sameUnderGermanLocale`: the same views with the default locale German.
- Screenshots of every state go to `app/build/pane-shots/` (real Android
  drawing, Robolectric's native graphics). They are for looking at, not
  compared, because fonts can differ between machines.
- With neither TFR nor NAS data the header shows the device clock; the
  golden masks it.
- Test helpers: `com.atakmap.coremap.log.Log` (a stand-in for ATAK's logger,
  which is not on the unit-test classpath; the pane's error path logs) and
  `core/engine/PaneFixtures` (airspace layer states).
- 186 tests, 0 failures, 1 skipped; lint 0 errors, the same 3 warnings.

Building in a cloud session: Maven Central (repo.maven.apache.org and
repo1) answers HTTP 429 for Robolectric's large jars there. A local Gradle
init script (`~/.gradle/init.d/`) reading Central through Google's mirror
(`https://maven-central.storage-download.googleapis.com/maven2/`) and the
Android 14 runtime jar placed in `~/.m2/repository` beforehand get around
it; nothing in the repository depends on that.

## Step 4a: screen model

What the pane shows is now built in the core; the Android pane only draws
it. `pane.txt` and every other golden unchanged.

- `core/screen`:
  - Blast-TAK's vocabulary: `Item`, `Screen`, `Text` (size, tone, face,
    letter spacing, padding, selectable, optional tap), `Button`, `Tone`
    (colour roles; the host picks the colours), `Font`.
  - The pane's own items, one per kind of view 1.2 builds: `Header`,
    `NationalBar`, `Tiles`, `BigButtons`, `Toggle`, `Link`, `NationalCard`,
    `AirportRow`, `Buttons`, `Choices`, `TfrRow`, `Stoplight`, `HourBars`,
    `Ticks`, `Legend`, `SquareRow`, `Panel`, `LayerRow`, `NotamCard`.
  - `Act`: what a tap does (back, refresh, open a page, the switches and
    filters, collapse a section, open a TFR or airport, pan or zoom the
    map, switch an airspace layer, update the layers), carried by the item
    and handed back by the host unchanged.
  - `Pages`: 1.2's page content moved out of `TfrPane`: the header line,
    the national bar, all six pages and three detail pages, the footer,
    the display-error line, and the signature that decides when a page is
    rebuilt. It takes the state, a `Format` in the host's zone and the
    host's clock time (used only before any data has a time), and asks the
    host (`PaneQuery`: position, map-centre position, collapsed sections)
    at the same points 1.2 did, so a failing position source still shows
    the same display error.
- `ui/PaneRenderer` draws each item with the same views, sizes, colours
  and spacing as 1.2 (the helpers moved from `TfrPane`); `ui/Theme` maps
  tones to the palette. `TfrPane` keeps the page state and turns each `Act`
  into what 1.2's click handlers did; `TfrPane.Actions` now extends
  `PaneQuery` (`TfrPlugin` unchanged).
- Proof: `pane.txt` (every view property and every tap of 35 states) is
  unchanged, and of the 35 screenshots, 29 are byte-identical to 1.2's;
  the other 6 (no TFR or NAS data yet) differ only in the clock digits of
  the header (checked pixel by pixel).
- 186 tests, 0 failures, 1 skipped; lint 0 errors, the same 3 warnings.


## Step 4b: the pane's controller in the core

The pane's behaviour now lives in the core; `TfrPane` is an Android host.
`pane.txt` and every other golden unchanged.

- `core/app/TfrApp`: the page state (open page, the five switches and
  filters, the TFR, airport or airspace detail open), `showPage`,
  `showDetail`, `showAirDetail`, `back`, `tap(Act)` doing what 1.2's click
  handlers did, and `frame(force, zone, clock)`: header and national bar
  always, the page only when forced or when what it shows changed (1.2's
  signature), or the failure to show as a display error. Each change
  returns an `Outcome` (redraw, scroll to top; whether back was handled).
  `TfrApp.Host` is what a tap may ask of the plugin (1.2's
  `TfrPane.Actions`, which now just extends it; `TfrPlugin` unchanged).
  Step 5 splits it into ports.
- `ui/TfrPane`: feeds snapshots to `TfrApp`, draws its frames through
  `PaneRenderer`, carries out outcomes, and keeps 1.2's guard: a display
  error is logged and shown in place of the page, never thrown into ATAK.
- New `golden/PaneModelTest` and `pane-model.txt`: the same 35 states
  driven through `TfrApp` alone (no Android): header, national bar and
  every item of the page as the core describes them, and every tap with
  the calls to the plugin and the page it opens. `ModelPane` in that test
  is the smallest host (the ATAK pane's rules without views), the starting
  point for the desktop and TAK-X hosts of step 6. The 35 states are
  shared with the view golden (`PaneStates`).
- Proof: `pane.txt` unchanged; screenshots as after 4a (29 byte-identical,
  6 differ only in the header clock); the taps in `pane.txt` and
  `pane-model.txt` lead to the same calls and pages.
- 187 tests, 0 failures, 1 skipped; lint 0 errors, the same 3 warnings.

## Step 5a: first ports, alerts in the core

Every golden unchanged except two reviewed ones (below).

- `core/port/`: `Clock` (now + the zone times are shown in), `Settings`
  (Blast-TAK's string/boolean port plus integers), `PositionSource`
  (own position), `Notifier` (post a red or yellow notification). The
  core never reads the clock or the device zone itself; the host passes a
  `Clock` (`jvm/SystemClock` for ATAK and later desktop).
- `core/app/Prefs`: 1.2's preference keys and defaults, so an update
  keeps every saved choice.
- `core/app/Alerts`: 1.2's notifications, moved out of `TfrPlugin`
  unchanged: newly posted TFRs within the alert distance, national
  Command Center events first seen now, airport ground stops and full
  closures near you that weren't there before. It asks the position and
  the alert distance at the same points 1.2 did. 1.2's wording is kept,
  quirks included (an airport event at your position reads "inside from
  you").
- `atak/AtakSettings` (ATAK's shared preferences) and `atak/AtakNotifier`
  (the notification tray, failures logged): the ATAK side of the ports.
  `AtakLayerBoundaryTest` now also lets `atak/` name `core/port`.
- `TfrPlugin` builds the ports and hands them on; it no longer posts
  notifications or edits preferences directly. `TfrPane` takes the
  `Clock` for its header.
- GPS save time: `GpsMonitor` writes `ok.txt` (the download time) beside
  `latest.json.gz`, as `AirspaceStore` already did per layer, and reads it
  back on start. A copy saved by 1.2 has no `ok.txt`, so it is still
  dated by its file time; a copy or restore of the folder no longer
  changes it. Two new `GpsMonitorTest` cases.
- New golden `alerts.txt`: the TFR and NAS engine sessions fed through
  `Alerts` the way the plugin feeds them, for 9 places and settings (no
  position, DC, LA at 500 NM, on a new TFR, security only, alerts off,
  at and 18 NM from a new ground stop, 5 NM limit), logging every
  question to the host and every notification.
- `sessions.txt` changed only in the GPS cache listings, which now show
  `ok.txt`; every snapshot, save time included, is the same.
- 190 tests, 0 failures, 1 skipped; lint 0 errors, the same 3 warnings.

## Step 5b: the plugin's session in the core

What 1.2's `TfrPlugin` did now lives in `core/app/TfrSession`; the plugin
class only builds the ATAK side of the ports and the engines. Every
earlier golden unchanged.

- New ports: `UiThread` (post, post delayed), `MapControl` (view bounds,
  resolution, centre, pan, fit points), `MapLayers` (the TFR, airspace and
  GPS groups, TFR labels on/off), `PaneHost` (build the pane once, feed
  it, show it, hear when it closes), `Log`.
- `TfrSession`: reads the saved switches, starts and stops the four
  engines, hops their snapshots to the UI thread, keeps the latest of
  each, draws the map groups, debounces map moves (300 ms; first look 2 s
  after start), turns map taps into pane pages, feeds the pane (TFR and
  NAS while it is on screen, airspace and GPS while it is open, as 1.2
  did), posts the alerts, and implements `TfrApp.Host`: what the pane's
  taps ask (switches saved in 1.2's keys, refresh, go to, zoom, pan,
  where). A stopped session ignores taps and the toolbar.
- ATAK side: `atak/AtakMap`, `atak/AtakLayers` (the three groups, removed
  together at stop), `atak/AtakPosition` (self marker), `atak/AtakLog`,
  `atak/MainThread` (main looper), `ui/AtakPaneHost` (`TfrPane` in an ATAK
  side pane). `TfrPane` takes a `TfrApp.Host`; its `Actions` alias is gone.
- `TfrPlugin`: toolbar button, the ports, the engines with their HTTPS
  clients, schedulers and cache folders, map click and move listeners
  calling the session; on stop the session stops the engines and closes
  the pane, then the plugin shuts the schedulers, removes its listeners
  and toolbar button, drops queued UI work and removes the map groups.
- Proof: every ATAK/Android method the plugin called at 5a is still
  called and nothing new is (call sites compared in the compiled classes
  of b146860 and 5b). Counts fell only where call sites merged into one
  adapter: 7 `Handler.post` into `MainThread`, the two `scaleToFit` (and
  their `getWidth`/`getHeight`) into `AtakMap.fit`, the two
  `getMapResolution` into `AtakMap.resolution`, the session's four
  `Log.e` into `AtakLog`, 1.2's second read of the view's north and south.
- New golden `session.txt` (`golden/SessionGoldenTest`, plain JUnit): two
  runs of the session on fake ports in virtual time with the engines on
  the golden fixtures. Nov 2-3: start, open the pane, a burst of map
  moves, every switch, GPS layer, restricted areas, drone grid, map taps
  on a TFR, an airspace area and a GPS square, go to / zoom / pan, the
  pane closed by the user, a new TFR at your position (notification),
  refresh, a draw failure logged, no UI service, stop, nothing after
  stop. Nov 13 evening: the nationwide ground stop and a YUL ground stop
  18 NM away as notifications, then a restart offline that shows the
  saved copies and alerts nothing. Every call to the host is logged in
  order. `ModelPane` (step 4b) plus this session are what a desktop or
  TAK-X host needs to match.
- 191 tests, 0 failures, 1 skipped; lint 0 errors, the same 3 warnings.

## Step 6a: desktop host (test harness)

The core runs away from ATAK, unchanged: `desktop/` is a separate Gradle
build (left out of the plugin build and, by `.gitattributes`, out of
`git archive`) that compiles `core/` and `jvm/` straight from the
plugin's sources and adds a Swing host. Nothing in `app/` changed but one
line of test code (`golden/Golden` also finds the fixtures from
`../app`, for the desktop build). See `desktop/README.md`.

- `swing/`: `SwingPane` + `SwingRenderer` + `SwingTheme`, the pane drawn
  from `TfrApp`'s frames in Swing, item for item as `ui/PaneRenderer`
  draws it on Android; `EdtThread`, the `UiThread` port on the event
  dispatch thread. TAK-X (step 6b) reuses them.
- `host/`: `EngineSet` (the four engines on their own threads as
  `TfrPlugin` builds them, live on the `jvm/` clients or on the recorded
  data), `DemoSources` (the golden fixtures served as the FAA's answers,
  replaying the Nov 13 evening: the 23:00Z list and the YUL airport file
  from the second look on), `DemoTime` (the clock moved back to the
  recording, able to skip ahead past the engines' 30 s refresh limit; no
  pauses between requests, which only spare the FAA), `JavaPrefsSettings`
  (Java preferences under 1.2's keys), `FixedPosition`, `StderrLog`.
- `desktop/`: `MapPanel` (offline latitude/longitude grid on Web
  Mercator; the three groups from the overlay model, GPS under airspace
  under TFRs; TFR labels by the same 160-pixel box rule as
  `atak/LabelLayer`; click picks the innermost shape; it is the
  `MapLayers` port and its `control()` the `MapControl` port),
  `DockPaneHost` (`PaneHost`: the pane docked on the right, its hide
  reported to the session as ATAK's pane close is), `BannerNotifier`
  (`Notifier`: banners over the map, replaced by id, click to open the
  pane), `Desktop` (the session wired to them as `TfrPlugin` does) and
  `TfrDesktop` (window, menus, `--demo` / `--data` / `--at`, a Demo menu
  to skip ahead).
- Found while doing it: a wrapped Swing text's caret scrolled the pane
  down to the footer whenever a page grew; the pane's texts now use a
  caret that never scrolls (`SwingRenderer.StillCaret`).
- Proof: `golden/SwingPaneStatesTest` runs the 35 states of the ATAK
  pane's Robolectric golden (`golden/pane.txt`, step 4 prep) through
  `SwingPane` and requires the same visible texts in the same order, with
  the same size, colour and font kind (Android px / 2), and no display
  error; pictures of all 35 states were compared by eye with the ATAK
  pane's (project files `tfr-tak/pane-1.2/`): same layout, the Swing
  fonts a little wider. `desktop/DesktopWorkflowTest` runs the whole host
  on the recorded data with the real engines and threads: 31 TFR shapes
  and 25 labels (as `session.txt`), Home with the national bar, a click
  on the DC rings opens FDC 4/9383, the toolbar toggle, switches saved
  under 1.2's keys, GPS squares, zoom-to, and the nationwide ground stop
  posted after skipping ahead, as `session.txt` posts it. Plus
  `MapPanelTest` (8), `DemoSourcesTest` (4), `JavaPrefsSettingsTest`.
- Desktop build: 20 tests, 0 failures. Plugin build unchanged: 191 tests,
  0 failures, 1 skipped; lint 0 errors, the same 3 warnings.

## Step 6b: TAK-X plugin

TFR-TAK on TAK-X 5.8: `takx/` is a separate Gradle build, like
`desktop/` (left out of the plugin build and of `git archive`), that
compiles `core/` and `jvm/` from the plugin's sources and `swing/` and
`host/` from `desktop/`, and adds one TAK-X class per port, in
`com.s2underground.tfrtak.takx` (out of `com.atakmap.*`, TAK-X's own
kernel packages). Nothing in `app/` or `desktop/` changed. The pattern is
QuickSearch-TAK's `takx/`: compile against four jars from a TAK-X install
(licensed: never committed; `.gitignore` refuses jars under `takx/` and
`desktop/`), a JDK 17 compiler, and `checkIndex`, which indexes the jar
as TAK-X does (Jandex 2.4.3) and now also requires exactly one app plugin
class in the index. See `takx/README.md`.

- `TakxMap` (`MapLayers` + `MapControl`): GPS squares, FAA airspace and
  TFRs as WorldWind surface shapes in three layers in that order, plus a
  label layer, added to the TAK-X globe as unlisted overlays once the
  globe exists (and taken off again if adding fails halfway). Overlay
  styles become WorldWind attributes (colour and opacity from the ARGB,
  ATAK weights as pixels, fill only on closed shapes, dashed and dotted
  stipples); unchanged shapes are kept by signature, as `atak/ShapeGroup`
  does. TFRs are drawn largest box first, so the inner DC rings are on top
  and picked first. Labels are annotations shown by the same 160-pixel
  box rule as `atak/LabelLayer`, measured with WorldWind's projection. A
  left click on one of TFR-TAK's shapes hands its map id to
  `TfrSession.mapTapped`. The view (bounds from WorldWind's last visible
  sector, metres per pixel at the centre, centre from TAK-X) and pan /
  zoom-to (centred when the box crosses 180°) go through TAK-X's globe.
  A 250 ms timer watches the eye and tells the session when it moved.
- `TakxPaneHost` (`PaneHost`): `SwingPane` in a panel docked on the right
  with a TAK-X toolbar button (the panel has its own class: TAK-X names a
  panel by class and title); TAK-X's own close and toolbar buttons reach
  the session as ATAK's pane close and toolbar button do. A status line
  under the pane says what failed.
- `TakxNotifier` (`Notifier`): red alerts as TAK-X error notifications,
  yellow ones as warnings, kept in TAK-X's list, one line
  "title - message"; without the service they go to the status line.
- `TakxPosition` (`PositionSource`): TAK-X's current location, none
  before TAK-X has one (it reports 0, 0).
- `TakxHost` wires them to `TfrSession` as `TfrPlugin` does; the plugin
  class `TfrTakxPlugin` builds it on the event dispatch thread with the
  live engines (`EngineSet.live`, downloads in `~/.tfr-tak/takx`) and
  Java preferences under 1.2's keys.
- Proof: `TakxWorkflowTest` runs the whole plugin on the recorded data
  with the real engines and threads, against TAK-X's own interfaces with
  stand-ins for the globe (`FakeGlobe`), the UI space and the
  notification service: the four layers, 31 TFR shapes and 25 labels (as
  `session.txt`), the pane docked once and opened on Home with the
  national bar, a WorldWind click on the DC rings opening FDC 4/9383's
  details, the nationwide ground stop as one TAK-X error notification
  after skipping ahead (as `session.txt` posts it), zoom-to as
  `goTo(Sector)`, GPS squares over the Baltic after the timer sees the
  view move, labels off, and stop taking layers, click listener and panel
  off TAK-X. Plus `TakxMapTest` (12), `TakxPaneHostTest` (5),
  `TakxServicesTest` (4).
- TAK-X build: 26 tests, 0 failures, no compiler warnings, index check
  OK; the jar holds only TFR-TAK's classes and icon (no TAK-X classes).
  Not yet run inside TAK-X itself: S2's test of the jar is the check.

