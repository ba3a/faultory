# faultory

Desktop-only factory-quality scaffold built with Kotlin, LibGDX, and `kotlinx.serialization` for JSON saves.

Source published for portfolio review. Not open source: all rights reserved — see [LICENSE](LICENSE).

## Modules

- `core`: game bootstrap, screens, content loaders, shop model, simulation systems, and save pipeline
- `desktop`: LWJGL3 desktop launcher
- `editor`: standalone LibGDX asset editor — validation, atlas baking, backup/restore, i18n, reflection-driven inspector
- `assets`: JSON-authored prototype content

## Current shape

- `FaultoryGame` bootstraps the runtime and creates a starter save slot.
- `BootScreen` drives a LibGDX `AssetManager` to load prototype content asynchronously, rendering a progress bar until assets are resident, then switches into the factory map (with the main menu over it) or the shop-floor screen.
- `ShopFloor` is a thin facade over six focused simulation systems (`ConveyorSystem`, `ProductionSystem`, `QaSystem`, `WorkerObjectiveSystem`, `WorkerMovementSystem`, `SecuritySystem`) that live in `core.shop.systems`. Shared mutable state is held by `ShopFloorState`.
- Save files are encoded as JSON and written outside the repo:
  - Windows: `%APPDATA%\Faultory\saves`
  - Fallback: `~/.faultory/saves`

## Run

```
.\gradlew.bat :desktop:run --console plain   # run the game
.\gradlew.bat :editor:run --console plain    # run the asset editor
.\gradlew.bat build --console plain          # full build
.\gradlew.bat test --console plain           # run tests
 
```
`./gradlew :desktop:run`
`./gradlew build`
`./gradlew :editor:run`

## Code navigation tools

Optional local tools for coding agents. The build and tests do not need them.

**CodeGraph** indexes the Kotlin sources into `.codegraph/` (gitignored) and serves them over MCP
(`.mcp.json`; settings in `codegraph.json`). Install it and build the index once per clone, then
restart Claude Code. CI installs it through the `agents/` submodule.

```bash
powershell -Command "irm https://raw.githubusercontent.com/colbymchenry/codegraph/main/install.ps1 | iex"   # Windows
curl -fsSL https://raw.githubusercontent.com/colbymchenry/codegraph/main/install.sh | sh                    # Linux / macOS
codegraph init
```

Run `codegraph sync` after large edits made outside an MCP session.

## Sprite art with roto

Character art is rotoscoped pixel art. roto is a separate tool that turns phone
footage into a palette draft, hands it over as a layered `.ase` for polishing in LibreSprite or
Aseprite, and publishes the finished frames into `raw-art/`. Faultory only supplies configuration
and one hook:

- `roto.json` - facings, actions, canvas size, output and manifest path templates, and the
  `afterPublish` command
- `palette/faultory.gpl` and `palette/ramps.json` - the project palette and its dark-to-light ramps
- `./gradlew :editor:syncSkin --args=<skinId>` - run by roto after a publish; updates
  `assets/skins/<skinId>.json` from the published `clip.json` manifests and bakes the atlas

roto decodes video through **`ffmpeg` and `ffprobe`, which must be on `PATH`**. Check with
`ffmpeg -version`. On Windows, `winget install Gyan.FFmpeg` installs both.

`raw-art/` is gitignored; the published frames never enter the repository.

## Menus

The game starts at the main menu, over the live factory map. `Esc` or the **Menu** button opens the
main menu on the map and the pause menu on the shop floor. Everything on the floor stands still under
the pause menu.

| Menu | Rows |
|---|---|
| Main | play, settings, how to play, credits, quit |
| Pause | resume, restart shift, settings, how to play, back to the factory map, quit |
| Settings | language, full screen, vertical sync, pause when the window is inactive, hints, sound, controls, replay tutorial; reset progress (main menu only) |
| Sound | overall, music, belts and machines, workers, interface |
| Controls | the key of each action, and restore the defaults |

| Input | Action |
|---|---|
| pointer, or `Up` / `Down` / `W` / `S` | select a row |
| click, `Enter` or `Space` | press it, or step a setting |
| `Left` / `Right` / `A` / `D` | step a setting |
| `Esc` | back, then out of the menu |
| `F11` | switch full screen, anywhere on the map or floor |

**Controls** moves the camera, pause and full screen to other keys: choose an action, then press its new
key. A key that another action has trades places. `Esc`, `Enter`, the arrows, `Control` and `F9` keep
their meaning. The tables here name the default keys as a US keyboard prints them. A key is a place on the
keyboard, so on AZERTY the camera starts on `Z` `Q` `S` `D`; the menu and help show what the player's
own layout prints.

Settings are stored in `preferences.json` beside the saves. **Reset progress** deletes the level saves
and clears the tutorial, map and encounter progress; settings stay. A capture run skips the main menu,
keeps its fixed window and does not pause on lost focus. A chrome preset that hides the menu makes
`Esc` on the floor return to the map.

## Factory map

The game opens on a view of the whole factory. Each level is a building, and each supply link is a
belt that carries what the supplier's last run delivered. Trucks follow good products, staff at the
gates follow hired workers, and replacing people with automatic producers brings protesters.

| Input | Action |
|---|---|
| click a building | open its card |
| double-click, or **Play** / **Continue** on the card | start the level, or continue its unfinished shift |
| click a protester | read its text |
| drag empty ground, wheel, `W` `A` `S` `D` | pan and zoom |
| arrow keys | select the nearest building in that direction |
| `Enter` | open the card; press again to play |
| `Space` / `Esc` | open or close / close the card, then open the menu |

The map is content, in `assets/content/factory-map.json`. Edit it in the asset editor under
**Factory map**: a canvas with drawing tools, a preview of the live scene, validation and undo.

A shop blueprint opens on the shop canvas. It shows the ground and walls as the game does, and has
tools for belts, terrain, tile and wall pins, the floor and the camera areas. Right click removes,
and **Delete** removes the selected belt point or belt. One drag is one undo step.

**New level** (in **Scenes** or the **Edit** menu) adds the level, its shop blueprint and its map
building. Duplicating a level copies its shop, without the supply links. A blueprint that no level
names is under **Unused blueprints**.

## Texts and languages

| File | Content |
|---|---|
| `assets/i18n/locales.json` | the languages in the order the language setting cycles them, each with `tag` and `displayName`, and the `fallback` tag |
| `assets/i18n/ui/<tag>.json` | interface texts, one flat key-to-text object per language; the keys are `UiMessageKey` |
| `assets/i18n/<category>/<id>.<tag>.json` | names, descriptions and tutorial hint lines of catalog entries |

Tutorial hints are content, in `assets/content/hints.json`. Edit them in the asset editor under
**Tutorial**.

To add a language, use **Add language** in the asset editor (in the **Interface texts** group or the
**Edit** menu), enter its tag and display name, fill in the texts and save. The game offers it after
a restart. A missing text shows the fallback language, then the key. The game does not start without
`locales.json` and the fallback file.

## Colours and font

`assets/content/ui-theme.json` holds every interface colour (`#RRGGBB` or `#RRGGBBAA`), the font
file and its two sizes, and how long the interface's movements take (`motion`, in seconds; 0 leaves one
out): the fade between screens, the rolling cash, and the count and stars of the results. The game reads it at start. A missing or broken file gives the default look,
and a bad value gives that value's default; the log names each. The font is generated with every
character of the texts in all languages.

Edit it in the asset editor under **Interface theme**: pick or type colours, import a `.ttf` or
`.otf` file, and check the sample panel. The editor warns about characters that the font lacks. An
import writes the font file at once; undo restores only the theme field.

## Sound

Output is stereo. `assets/content/sounds.json` says what sounds and when; the files are in `assets/audio/`.
Edit it in the asset editor under **Sounds**, which also reports a missing file or an unknown name.

| Layer | Holds |
|---|---|
| Music | the track; quieter under a menu and during a pause |
| Belts and machines | belt, machine, scanner and room loops, stamps, drops, checks |
| Workers | footsteps, effort, falls, shouts |
| Interface | menu, purchase, sale, assignment, end of shift |

- The `volume` of an entry is the balance inside a layer. The player scales whole layers.
- **Loops** share one voice for all their sources, and ease in and out (`fadeInSeconds`, `fadeOutSeconds`).
  `crowd` is the number of sources that reaches about 70% of the volume.
- **One-shots** always ring out. `files`, `pitchSpread` and `volumeSpread` keep repeats from
  sounding alike. A machine that stops fades its loop under a spin-down sound.
- **Event sounds** play where the event happened (`eventSounds`, by counter name and an optional breakdown `suffix`).
- **Action cues** follow the animation on screen. `moments` are shares of a clip's cycle: a step at `0.56`
  sounds as the drawn foot lands. A unit drawn as a shape uses `cycleSeconds`.

A new file must be mono (LibGDX pans only mono), start on its attack, and be listed in
[THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md). Use CC0 only: the repository and its footage are public.
Exported capture frames have no sound.

## Effects

`assets/content/effects.json` says what the shop floor shows when something happens. Edit it in the asset
editor under **Effects**, which also reports an unknown name or a bad colour.

- `eventEffects` maps an event (by counter name, and optionally one breakdown such as `quality.good`) to
  an effect. An event can start several.
- An effect has any of these parts: `flash` (a disc that grows and fades), `burst` (bits that fly apart),
  `bounce` (the unit hops) and `cashText` (the event's price floats up).
- **To give an effect real art, name a `skin` and fill its animation grid.** Its `idle` clip, drawn facing
  south, plays at its own size, centred on the place, for `seconds`. It replaces `flash` and `burst`;
  `bounce` and `cashText` stay. Missing art gives the shapes.

## Interface art

The theme's `art` block maps each slot to an optional skin. An empty slot keeps its drawn shape; the
shipped theme names no art. A skin that is missing on disk also gives the shape, and is logged once.

| Slot | Draws | Art |
|---|---|---|
| `panel` | HUD and bank bands, modals, menus, map cards and labels, item card, hint line | nine-patch |
| `button` | HUD, menu, completion, auto-assign and map buttons | nine-patch |
| `card` | bank cards, upgrade options | nine-patch |
| `menuRow` | context menu options | nine-patch |
| `meter` | the track of the HUD's three bars; the quality threshold stays drawn | stretched |
| `meterFill` | their filled part, always tinted with the bar's colour: draw it in white and grey | stretched |
| `star` | the stars of the map, the HUD and the results; an empty one uses `disabled` | stretched |
| `coin` | the sign beside the HUD's cash | stretched |
| `lock` | a locked building | stretched |
| `mapMarker` | the recommended building's marker | stretched |
| `hintPointer` | a hint's arrow; draw it pointing down | stretched |

A slot skin has the actions `idle`, `hover` and `disabled`, drawn facing south; the last two borrow
`idle`. In **Interface theme**, name a skin, fill its animation grid, and set the nine-patch insets in
pixels; the preview shows the result at several sizes. Art replaces the fill and the border of a
part. A frame in the state's colour still marks hover, selection and similar states. Positions, sizes
and hit areas do not change.

## Shift controls

A level opens in **prep**: the floor runs and you can build, but the shift clock and belt supply
stand still. The first production starts the shift, or start it yourself. Pause stops the simulation
and the clock; building, assigning, rotating, upgrading, selling, repairing and the camera still work.

| Input | Action |
|---|---|
| **Start shift** button (prep only) | start the shift clock |
| `Space` / **Pause** button | pause / resume |
| Left-drag a hired worker onto a machine or a tile beside a belt | operate the machine / do QA there; valid targets are outlined |
| Right-click a worker > assign | pick a target with a click instead, or take the nearest QA post |
| **Auto-assign** button in the bank | send each idle worker to a free machine, if only one machine type is within reach |
| Right-click a unit > **Sell $N** | sell a hired worker or a machine: full refund in prep, then the shop's refund share (`floorTuning.shiftRefundShare`, half by default) |
| Right-click a broken machine > **Repair $N** | pay a share of its price (`floorTuning.repairPriceShare`, 30% by default); it works again after `floorTuning.repairSeconds`. A broken machine sells for $0 |
| Right-click a worker > **Robot costume $N** / **Take off costume** | agents ignore the worker, who works slower; once the costume is unlocked, every level sells it |
| `Esc` | cancel a worker drag, close an item card or the upgrade window, or open the pause menu |
| Rest the pointer on a bank card for 0.6 s | show its item card: price, stats, upgrades; it closes when the pointer leaves |
| Right-click a bank card | keep its item card open until `Esc` or a click elsewhere (that click only closes it) |
| **x** on a hint | never show that hint again |
| `Control`-click (macOS) | the same as right-click |

A bank card says **New** until you first buy that unit.

**Settings** has the hint switch and **Replay tutorial**.

## Shop-floor camera

The floor sits under a pan-and-zoom camera; the HUD, bank panel, menus and modals stay fixed on top.

| Input | Action |
|---|---|
| mouse wheel | zoom in / out in steps — ½×, 1×, 2×, 3× — toward the cursor |
| left-drag on empty floor, a spawned cleaner or a belt | grab the floor and pan; let go mid-motion to fling it |
| `W` `A` `S` `D` / arrow keys | pan |

Each shop's blueprint frames its camera with two tile rectangles: `camera.rest`, where the view
comes to rest, and `camera.limit`, the furthest it may ever show. Drag past the rest edge and the
view follows on a rubber band, resisting more the further it goes; let go, or fling it over the edge,
and a spring returns it. Keys stop at the rest edge. The shipped shops rest on their floor, so at 1×
the floor exactly fills the play area and the view cannot settle anywhere else; ½× shows the shop's
surroundings. The editor rejects a limit too small to hold the ½× view at rest.

A left press that already means something — a machine (rotate-drag), a hired worker (assign-drag), a bank card, a context-menu option, a
pending assignment target, any tile while a bank item is selected — keeps its meaning and never pans.

## Capture mode

A flag-gated filming rig for promo footage: chrome that can be switched off and back on, a seeded
and directable simulation, and offline frame export. Off unless `-Dfaultory.capture` names a tier;
`./gradlew.bat :desktop:run` forwards every `-Dfaultory.*` property through to the game. Of the
three tiers below, only `DEVELOPER` is implemented today — `RECORDING` and `DIRECTED` are declared
for a later iteration and behave exactly like `OFF` in the meantime.

| Tier | What it grants | Touches your real saves? |
|---|---|---|
| `OFF` (default) | nothing — the shipping game | — |
| `RECORDING` *(not yet implemented)* | a background screencast; gameplay, randomness and UI all behave normally | no |
| `DIRECTED` *(not yet implemented)* | seed the random, cue outcomes, hide chrome, as a player | no |
| `DEVELOPER` | everything below | no |

```bash
.\gradlew.bat :desktop:run --console plain -Dfaultory.capture=DEVELOPER -Dfaultory.capture.level=wheel-works -Dfaultory.capture.seed=42
```

| Property | Meaning | Default |
|---|---|---|
| `faultory.capture` | tier name, or `true` as shorthand for `DEVELOPER` | `OFF` |
| `faultory.capture.level` | level id to open straight into, skipping the factory map | none |
| `faultory.capture.seed` | simulation seed | `0` |
| `faultory.capture.date` | today's date for the factory map and calendar conditions, `MM-dd` | `06-15` |
| `faultory.capture.preset` | starting chrome preset — `NORMAL`, `CLEAN`, `TECHNICAL` | `NORMAL` |
| `faultory.capture.timeline` | absolute path to an authored shot script (JSON) | none |
| `faultory.capture.export` | start frame export immediately on launch | `false` |
| `faultory.capture.outDir` | frame output directory | `<capture root>/frames` |
| `faultory.capture.fps` | fixed timestep / export frame rate | `60` |
| `faultory.capture.borderless` | undecorated, fixed-size window | `true` once any tier is active |
| `faultory.capture.saveRoot` | override for where a tainted run's saves live | `%APPDATA%\Faultory-capture` |

A `DEVELOPER` run never touches `%APPDATA%\Faultory\saves` — it reads and writes under the capture
root instead, starting from an empty profile. If a level needs upstream progress (an unlocked
level, a belt fed by a completed run), copy the relevant save files from `%APPDATA%\Faultory\saves`
into the capture root's `saves\` folder before recording; there is no built-in bridge between the
two, on purpose.

**Hotkeys**, active only under `DEVELOPER`:

| Key | Action |
|---|---|
| `F1` | cycle chrome preset — `NORMAL` → `CLEAN` → `TECHNICAL` |
| `F2` / `F3` / `F4` | toggle the debug overlay / grid lines / HUD + bank panel |
| `F10` | start / stop frame export |
| `1`–`8` | cue the *next* roll of that chance to fire (sabotage, defect, QA detect, QA false-positive, worker slip, cleaner spawn, paper check, belt carry) |
| `Shift`+`1`–`8` | cue the next roll of that chance *not* to fire |
| `Ctrl`+`1`–`8` | standing force — every roll of that kind fires until cleared |
| `Ctrl`+`0` | clear every queued cue and standing force |

`F9` (force shape rendering) and `Esc` keep their normal meaning.

After exporting (`F10` or `-Dfaultory.capture.export=true`), PNGs land in the out directory as
`frame_000000.png`, `frame_000001.png`, … Encode them with:

```bash
ffmpeg -framerate 60 -i frame_%06d.png -c:v libx264 -crf 16 -pix_fmt yuv420p promo.mp4
```

The window is native 1600×900 so LibGDX's `FitViewport` scales it exactly 1:1 — no resampling of
the Nearest-filtered pixel art. Upscale in your video editor rather than asking the window for a
larger size. A shift never ends mid-take if its blueprint's `shiftLengthSeconds` is set well beyond
how long you intend to film.

**Camera moves.** The status line reads out the current framing as `camera x=… y=… zoom=…`: the
world point at the centre of the play area and the zoom step. Frame a shot by hand, copy
those numbers into a timeline `camera` cue, and the move replays frame-exactly on every take
(`seconds` is the ease duration; omit it or use `0` to cut). A cue's `zoom` must be one of the
ladder's steps (`0.5`, `1`, `2`, `3`) — anything else fails the timeline at load — and a cue never
overscrolls: its target is pulled inside the rest extent. A hand-driven move is not repeatable —
script it once it looks right.

```json
{"cues": [
  {"atSeconds": 2.0, "action": {"type": "camera", "x": 640.0, "y": 420.0, "zoom": 2, "seconds": 3.0}},
  {"atSeconds": 9.0, "action": {"type": "camera", "x": 800.0, "y": 480.0, "zoom": 0.5, "seconds": 2.0}}
]}
```

## Balance MCP Server

`balance` is a headless MCP server for tuning game content. An AI agent patches catalog and level numbers in named scenarios, runs batches of simulated shifts on paired seeds, and reads aggregated results (pass rate, stars, cash, deliveries, 95% confidence intervals). It never writes to `assets/`. `scenario_export` returns the winning changes as path/old/new records for you to apply.

Launch it (working directory is the repo root, content is read from `assets/`):

```
./gradlew :balance:run --console plain
```

MCP client config:

```json
{
  "mcpServers": {
    "balance": {
      "command": "./gradlew.bat",
      "args": ["-q", "--console", "plain", ":balance:run"]
    }
  }
}
```

Use `./gradlew` on Linux and macOS. Scenarios and plans persist in `.balance/`.

Connect the client, then request the **`balance-loop`** prompt. It carries the recommended tuning protocol: describe, baseline, sweep, judge by relative change on paired seeds, check side effects, widen seeds, export.

Defaults: 10 seeds per cell (`seedCount`, starting at `baseSeed` 1), 1.0 s player decision interval (`decisionIntervalSeconds`), and a limit of 5,000 shifts per `run` (scenarios x levels x seeds). Widen `seeds` before you trust a small difference.

Minimal example, a `sweep` of one worker's hire cost with the `naive` bot (output abridged):

```json
{ "path": "catalog/workers/anywork-1/hireCost", "values": [40, 120],
  "levels": ["wheel-works"], "seedCount": 5,
  "player": { "kind": "bot", "bot": "naive" } }
```

```json
{ "runId": "run-1", "base": "baseline", "path": "catalog/workers/anywork-1/hireCost", "op": "set", "seeds": 5,
  "rows": [ { "value": 40, "results": [ {
    "level": "wheel-works", "player": "bot:naive", "seeds": 5,
    "passRate": { "value": 1.0, "ci95": [0.566, 1.0] },
    "stars": { "mean": 3.0, "hist": [0, 0, 0, 5] },
    "cash": { "mean": 68.8, "p10": 6.0, "p50": 62.0, "p90": 84.0 } } ] },
    { "value": 120, "results": [ "..." ] } ] }
```
