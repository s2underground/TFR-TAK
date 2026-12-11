# TFR-TAK for TAK-X (test build)

**Not released.** TFR-TAK's core, unchanged, as a TAK-X 5.8 app plugin:
the same TFRs, national airspace status, FAA airspace layers, GPS-quality
squares and alerts as the ATAK plugin, with the same pane docked on the
right of TAK-X and the shapes drawn on the TAK-X globe. Step 6b of the
core refactor (`../docs/CORE-REFACTOR.md`).

It is a separate build, like `../desktop`: the ATAK plugin build doesn't
include this folder, and `git archive` leaves it out
(`../.gitattributes`), so the plugin's TAK.gov source zip is unchanged.

## What is in it

- TFR-TAK's core and plain-Java FAA clients, compiled straight from
  `../app/src/main/java/.../core` and `.../jvm`: the same session
  (`core/app/TfrSession`), engines, alerts and downloads as the ATAK
  plugin.
- The desktop harness's shared pieces, from `../desktop`: the pane in
  Swing (`swing/SwingPane`, which TAK-X panels can hold as they are) and
  `host/` (`EngineSet`, `JavaPrefsSettings`).
- `src/main/java/com/s2underground/tfrtak/takx/`, the TAK-X glue, one
  class per port of the core:
  - `TakxMap`: the map groups (GPS squares, FAA airspace, TFRs, in that
    order) as WorldWind surface shapes in their own layers on the TAK-X
    globe, kept out of TAK-X's layer list as ATAK's groups are kept in
    Overlay Manager; TFR labels; left clicks on a shape; the view.
  - `TakxPaneHost`: the pane docked on the right with a TAK-X toolbar
    button, and a line under it for what TFR-TAK couldn't do.
  - `TakxNotifier`: alerts as TAK-X notifications.
  - `TakxPosition`: your position from TAK-X.
  - `TakxHost` wires them to the session as `TfrPlugin` does on ATAK;
    `TfrTakxPlugin` is the TAK-X plugin class.

## How it behaves on TAK-X

- The pane opens when the plugin starts, like TAK-X's own panels; its
  toolbar button and close button hide and show it.
- TFRs, airspace and GPS squares are drawn flat on the globe with ATAK's
  colours, fills and line kinds (extruded TFR boxes as their outlines, as
  in ATAK's top-down view). The inner DC rings are drawn over the outer
  ones, so a click picks the inner one.
- A left click on a TFR opens its details in the pane, on an airspace
  shape its airspace details, on a GPS square the GPS page.
- TFR labels show once the TFR's box spans 160 pixels on screen, the rule
  ATAK's label layer applies.
- Alerts (new TFRs near you, national ground stops, airport closures near
  you) are TAK-X notifications: red ones as errors, yellow ones as
  warnings, kept in TAK-X's notification list.
- Your position is TAK-X's (a GPS dongle, or a position set in TAK-X);
  without one, TFR-TAK behaves as on ATAK without a fix.
- Downloads are kept in `~/.tfr-tak/takx` for offline use; settings in
  Java preferences (the registry on Windows) under the plugin's keys.

## Install (for testing)

1. Copy `plugin.tfrtak-0.1.0.jar` into the `plugins` folder of your TAK-X
   install (e.g. `C:\Program Files\TAKX-CIV\plugins`). Remove nothing
   else.
2. Start TAK-X, open the Plugins panel, find **TFR-TAK** and install /
   start it. The TFR-TAK panel docks on the right.
3. If it doesn't appear, `takx.log` says why (search it for "TFR-TAK" or
   "tfrtak").

## Build

The build needs a JDK 17 (Gradle finds it as a toolchain) and four jars
from a TAK-X 5.8 install. They are licensed: **never commit them**, and
keep them outside this repository.

    cd takx
    gradle build -PtakxInstallDir="C:/Program Files/TAKX-CIV"
    gradle build -PtakxLibs=/path/to/folder/with/the/four/jars

The four jars: `platform-5.8.0.jar`, `takkernel-shared-9.11.5.jar`,
`takkernel-engine-9.11.5.jar` and `worldwind-2.2.1-TAKX-4.jar`.
`gradle install -PtakxInstallDir=...` copies the jar into the install's
`plugins` folder.

`gradle build` also runs `checkIndex`: it indexes the jar with the class
indexer TAK-X 5.8 uses (Jandex 2.4.3), fails if TAK-X couldn't (TAK-X
silently skips a plugin it can't index), and checks that the index finds
exactly one app plugin class. Because of that indexer, the build
compiles with a JDK 17 compiler and not just `--release 17`, like
QuickSearch's TAK-X build: javac 21 and later write class details that
Jandex 2.4.3 can't store.

## Tests

`gradle test` runs the TAK-X glue against TAK-X's own interfaces and
classes, with stand-ins for TAK-X's services (`src/test/.../Fakes`) and
for its globe (`FakeGlobe`: WorldWind's window, view and draw context
with a flat projection). A few classes TAK-X keeps in other jars of its
install have test-only stand-ins in `src/testStubs` (QuickSearch's), so
its coordinate classes load outside TAK-X; they are never in the plugin
jar.

- `TakxMapTest` (12): layers on the globe once it exists (and cleanly
  again after a failure), the overlay styles as WorldWind attributes,
  unchanged shapes kept, the inner rings on top, the label rule, clicks,
  the view, pan and zoom-to (across 180° too).
- `TakxPaneHostTest` (5): docked once on the right, show and close
  through TAK-X, TAK-X's own buttons reaching the session, the status
  line.
- `TakxServicesTest` (4): notifications and position.
- `TakxWorkflowTest` (5): the whole plugin on the recorded test data
  with the real engines and threads: the four layers, the 31 TFR shapes
  and 25 labels the session golden draws, the pane opening on Home with
  the national ground stop, a click on the DC rings opening their
  details, the nationwide ground stop as a TAK-X error notification after
  skipping ahead, zoom-to, GPS squares over the Baltic after the view
  moves, and stopping taking everything off TAK-X.
