# TFR-TAK Desktop (test harness)

**Not a product and not released.** This runs TFR-TAK's core on a plain
desktop computer, with no ATAK, to prove the core works on its own (step 6
of the core refactor, `../docs/CORE-REFACTOR.md`) and to test the Swing
pane that a TAK-X TFR-TAK will reuse.

It is a separate build: the ATAK plugin build (`../settings.gradle`)
doesn't include this folder, and `git archive` leaves it out
(`../.gitattributes`), so the plugin's TAK.gov source zip is unchanged.

## What is in it

- TFR-TAK's core and its plain-Java network clients, compiled straight
  from `../app/src/main/java/.../core` and `.../jvm`, unchanged: the same
  session (`core/app/TfrSession`), engines, alerts and FAA clients as the
  ATAK plugin.
- `src/.../swing/`: the pane in Swing (`SwingPane`, `SwingRenderer`,
  `SwingTheme`), drawing the core's screen model in the ATAK pane's dark
  style, and `EdtThread`, the core's UI thread on Swing. The TAK-X build
  will use them too (TAK-X panels are Swing).
- `src/.../host/`: pieces any non-ATAK host can use: `EngineSet` (the four
  engines as TfrPlugin builds them, live or on the recorded data),
  `DemoSources` and `DemoTime` (the recorded data and its time),
  `JavaPrefsSettings` (settings under the plugin's own keys),
  `FixedPosition`, `StderrLog`.
- `src/.../desktop/`: the window: an offline map (`MapPanel`, a
  latitude/longitude grid with no imagery, drawing the core's overlay
  model), the pane docked on the right (`DockPaneHost`), notifications as
  banners over the map (`BannerNotifier`), and `Desktop`, which wires them
  to the session as TfrPlugin does on ATAK.

## Run it

With a JDK 17 or later:

    cd desktop
    gradle run -Pdemo        # the recorded test data, offline
    gradle run               # live FAA data and gps-quality-daily
    gradle test              # the harness's tests

Or `gradle installDist` and run `build/install/tfr-tak-desktop/bin/tfr-tak-desktop`
with the same options: `--demo FOLDER` (the plugin's
`app/src/test/resources`), `--data FOLDER` (where live downloads are kept;
default `~/.tfr-tak/desktop`, the same layout as the plugin's
`tools/tfrtak`), `--at LAT,LON` (your position).

The demo shows the Nov 3, 2026 TFR list and the national airspace status
of Nov 13, 2026 at 22:50Z, with the GPS file of Nov 12, and your position
at Washington National. **Demo → Skip ahead 10 minutes and refresh**
brings the 23:00Z status: the nationwide ground stop arrives as a banner,
as it did as a notification on ATAK. The recorded advisory lists are for
Nov 13 only, so after 00:00Z (about 70 minutes in) the advisories go
quiet. The FAA airspace layers were never recorded, so they show an error
in the demo; they work live.

Click **TFR-TAK** in the toolbar (or Ctrl+T) to open or hide the pane, as
the ATAK toolbar button does. A computer has no GPS: set your position
with a right-click on the map or the **Position** menu (kept for next
time). Drag to pan, wheel or +/- to zoom, double-click to zoom in, click
a shape for its details in the pane.

## Differences from ATAK (harness choices)

- The map is a plain grid with no imagery, so it works with no network.
  The three groups are drawn as ATAK draws them (colours, line kinds,
  fill), flat: extruded TFR boxes are outlines, as in ATAK's top-down
  view. GPS squares are at the bottom, airspace above, TFRs on top; a
  click picks the innermost shape (the inner DC ring over the outer).
- TFR labels show once the TFR's box spans 160 pixels on screen, the rule
  the ATAK label layer applies in dp.
- Notifications are banners across the top of the map (click one to open
  the pane, × to dismiss it) instead of Android's notification shade.
- Settings are Java preferences (the registry on Windows); the demo keeps
  its own, apart from live use.

## Tests

- `golden/SwingPaneStatesTest`: the Swing pane on the same 35 states as
  the ATAK pane's Robolectric golden (`../app/src/test/resources/golden/pane.txt`):
  every visible text, in order, with its size, colour and font kind must
  match, and no state may show a display error. `-Pshots=FOLDER` also
  saves a picture of each state (compare with the ATAK pane's in the
  project files, `tfr-tak/pane-1.2/`).
- `desktop/DesktopWorkflowTest`: the whole host on the recorded data, with
  the real engines on their threads: the 31 TFR shapes and 25 labels the
  session golden draws, the pane's Home page, a click on the DC rings
  opening FDC 4/9383's details, the toolbar button, switches saved under
  the plugin's keys, GPS squares over the Baltic, zoom-to, and the
  nationwide ground stop banner after skipping ahead.
- `desktop/MapPanelTest`: view bounds (across 180° too), fit, pan, taps,
  the label rule, drawing without a screen.
- `host/DemoSourcesTest`, `host/JavaPrefsSettingsTest`.
