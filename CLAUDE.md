# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

Kotlin-first Gradle multi-module LibGDX desktop game. Modules:

- `core` — game runtime, domain models, JSON loaders, save handling, screen flow, simulation systems
- `desktop` — LWJGL3 launcher only (keep thin)
- `editor` — standalone LibGDX asset editor (`./gradlew :editor:run` on Linux, `./gradlew.bat :editor:run` on Windows); owns validation, atlas baking, backup/restore, i18n, and reflection-driven inspector UI. Keep editor logic in `editor`; do not bleed it into `core`.
- `balance` — headless balance tooling that depends on `core` (entry point `com.faultory.balance.BalanceMainKt`, uses the MCP Kotlin SDK)
- `assets` — runtime JSON content loaded by LibGDX at startup (not a Gradle module)
- `buildSrc` — shared Gradle convention plugin (`buildsrc.convention.kotlin-jvm`)

No HTTP stack, REST API, database, ORM, web framework, or DTO/entity/mapper packages.

## Shell

### Linux / Ubuntu (CI runners)

One shell: the runner's standard **Bash**. All Unix tools work (`cat`, `grep`, `find`, `sed`,
`head`, pipes, `&&`, heredocs, `/dev/null`). There is no `.bat` wrapper — use `./gradlew` directly:

```bash
./gradlew test --console plain
```

### Windows 10 (local development)

Two shells are available and they are **not** interchangeable — pick one per command and use that
shell's syntax.

- **Bash tool = Git Bash.** The default for everything. `cat`, `grep`, `find`, `sed`, `head`, pipes,
  `&&`, heredocs and `/dev/null` all work. Use forward slashes.
- **PowerShell tool = Windows PowerShell 5.1.** No `&&`, no `||`, no `head`/`tail`/`which`. Reach for
  it only when a PowerShell cmdlet is genuinely the right tool.

The wrapper is a `.bat`, so its invocation differs per shell. Getting this wrong is the single most
common failure in this repo:

| Shell | Correct | Wrong |
|---|---|---|
| Bash | `./gradlew.bat test --console plain` | `.\gradlew.bat …` — the backslash is swallowed and you get `.gradlew.bat: command not found` |
| PowerShell | `.\gradlew.bat test --console plain` | chaining with `&&` — PowerShell 5.1 has no pipeline chain operators |

Two more rules that follow from the above:

- Do not redirect a `gradlew.bat` run through `2>&1` in PowerShell. PS 5.1 wraps native stderr in
  ErrorRecords and reports failure on an exit-0 build. Redirect in Bash, or don't redirect.
- Backslashes in a Bash heredoc get collapsed by the escaping layer. When writing a file whose
  content contains literal backslashes (JSON with Windows paths, regex), use the Write tool.

## Build & Test Commands

The Gradle wrapper differs by environment:

| Environment | Command prefix |
|---|---|
| Linux / Ubuntu | `./gradlew` |
| Windows — Git Bash | `./gradlew.bat` |
| Windows — PowerShell | `.\gradlew.bat` |

Examples below use the Linux form; substitute the appropriate prefix for your environment.

```bash
./gradlew build --console plain        # full build
./gradlew test --console plain         # run tests
./gradlew :desktop:run --console plain # run the game (working dir set to assets/)
./gradlew :editor:run --console plain  # run the asset editor
./gradlew :core:test --tests "com.faultory.core.shop.ShopFloorQaTest" --console plain
./gradlew detekt --console plain       # static analysis; also runs as part of `check`/`build`
```

A cold Gradle daemon pushes `build` and `:core:test` past the 2-minute default tool timeout — pass
an explicit `timeout` of ~420000 ms rather than retrying.

Run `test` after every change. If you touched build wiring, launcher code, dependencies, or startup flow, also run `build`.

The Gradle daemon is pinned to Java 21 by `gradle/gradle-daemon-jvm.properties`, matching the
`jvmToolchain(21)` the modules compile against. Do not remove it: detekt 1.23.x bundles the Kotlin
1.9 compiler, which dies with `IllegalArgumentException: 25.0.2` on a JDK 25 daemon.

## Code navigation tools

Two tools help an agent read this codebase without grepping blind. Both are optional local tooling:
neither is a Gradle dependency, and the build and tests never need them.

### CodeGraph — structural questions

CodeGraph indexes the Kotlin sources into a local knowledge graph (`.codegraph/`, gitignored) and
serves it over MCP (`.mcp.json`, server `codegraph`). Its project settings are in `codegraph.json`
(excluded paths such as `.claude/worktrees/` and the `agents/` submodule).

- **Use it first** for "where is X defined", "who calls X", "what breaks if I change X" and "how does
  X work" questions: `codegraph_explore` over MCP, or `codegraph query|callers|callees|impact|context`
  on the command line. Treat the returned source as already read; do not re-open the same files.
- **Fall back to `Grep`/`Read`** for exact-string searches (JSON field names, `counterName` values,
  asset paths) and for any file the index may not have caught up with. The index auto-syncs while an
  MCP session runs; run `codegraph sync` after large edits made outside one.
- **Check blast radius before a refactor.** `codegraph impact <Symbol>` before changing a shared
  interface (`*Access`, `SimulationSystem`, `PlacedObjectWrites`) shows every system that depends on it.
- **Setup:** install the standalone binary (no Node needed) and build the index once per clone:

  ```bash
  powershell -Command "irm https://raw.githubusercontent.com/colbymchenry/codegraph/main/install.ps1 | iex"   # Windows
  curl -fsSL https://raw.githubusercontent.com/colbymchenry/codegraph/main/install.sh | sh                    # Linux / macOS
  codegraph init
  codegraph status
  ```

  Restart Claude Code afterwards so the `codegraph` MCP server in `.mcp.json` loads. CI installs
  CodeGraph through the `agents/` submodule instead; do not duplicate that in a workflow here.
- **Never commit `.codegraph/`.** It is in `.gitignore` and is rebuilt per clone.

### Repomix — whole-codebase snapshots

Repomix packs the repository into one AI-friendly file (`repomix-output.xml`, gitignored). It is
configured by `repomix.config.json` (what is included) and `.repomixignore` (what is left out:
worktrees, the `agents/` submodule, binary art).

- **Use it to hand a whole module to another model or a fresh session**, or to review a large
  change in one read. It is the wrong tool for a targeted question — use CodeGraph for those.
- **Pack a slice, not everything:**

  ```bash
  npx repomix@latest --include "core/src/main/kotlin/com/faultory/core/shop/**" --output repomix-output.xml
  npx repomix@latest --compress   # signatures only, far fewer tokens
  ```

- **Keep secrets out.** `security.enableSecurityCheck` stays on; never pass `--no-security-check`,
  and never pack `.sofa/`, `dmtools.env` or `dmtools-local.env` (all gitignored, so skipped by default).
- **Repomix needs Node.js** (`npx`). It is not part of the Gradle build; if Node is missing, say so
  rather than installing it unprompted.
- The packed file is a snapshot: it goes stale on the next edit. Regenerate it, never edit it, and
  never commit it.

## Architecture

Package-by-responsibility under `core/src/main/kotlin/com/faultory/core`:

| Package | Responsibility |
|---|---|
| `core.assets` | Asset path constants (`AssetPaths`) |
| `core.config` | Global runtime constants and shared JSON config (`GameConfig`, `FaultoryJson`) |
| `core.content` | JSON-backed catalog/content models (`@Serializable data class`) and their `AssetManager` loaders (`*AssetLoader`); `PurchaseOfferResolver` (which catalog entries a level currently offers) and `GameContent` / `FileSystemContentSource` (the same catalogs loaded straight off disk, for `core.headless`) |
| `core.shop` | Shop/level layout models (`@Serializable data class`), `ShopBlueprintAssetLoader`, and `ShopFloorFactory` (builds a running `ShopFloor` for a level — the one wiring path `BootScreen` and `core.headless` both call through) |
| `core.shop.systems` | Per-responsibility simulation systems extracted from `ShopFloor`: `ConveyorSystem`, `ProductionSystem`, `QaSystem`, `WorkerObjectiveSystem`, `WorkerMovementSystem`, `SecuritySystem`, and the rest. Each implements `SimulationSystem` and declares a `SimulationPhase`; `SimulationSchedule` orders them by phase and `ShopFloor` (a thin facade) runs the schedule. The execution-order contract — what each phase does and why it sits where it does — is the KDoc on `SimulationPhase`. `PlacementSystem` and `AssignmentSystem` also live here but are **command handlers** called through the facade (placement/rotation/upgrade/purchase, worker assignment) — not scheduled, no `SimulationPhase`. A screen controller and `core.headless` both call the same `PlacementSystem`/`AssignmentSystem` methods, so the rules never drift between a player's clicks and a headless driver's commands. `ShopFloorState` holds the whole mutable world; **a system never receives it directly** — it takes exactly one narrow `*Access` interface from `ShopFloorAccess.kt` (`ConveyorAccess`, `QaAccess`, …, each composed of capability interfaces like `PlacedObjectWrites` / `OccupancyReads`), and `ShopFloorState` is the sole implementation of all of them. Cross-system helpers are their own collaborators, not calls between systems: `QaPostLocator` (belt-side QA geometry, shared by `QaSystem` / `WorkerObjectiveSystem` / `AssignmentSystem`), `InteractionController` + `InteractionStarter` (`InteractionSystem` is a thin scheduled wrapper; `CleanerSystem` starts handoffs through the interface), `WetFloor` + `WetFloorReads` / `WetFloorWrites` (puddle map; `WetTileSystem` only dries). |
| `core.factorymap` | The factory map, which replaces level selection: levels are buildings, supply links are belts, and actors and props are scenery. `FactoryMap` (`assets/content/factory-map.json`) and `FactoryMapAssetLoader`; `FactoryMapScene` (belts and cargo, routes, meetings, stages; no LibGDX, runs headless); `LevelStatusResolver` (locked / playable / recommended) and `FactoryMetrics` (the sum of each level's last run). |
| `core.encounters` | The event feed (`GameEvent`, `EventBus`, `ShopFloorEvents`), authored `Condition`/`Encounter` models and `EncounterEngine` |
| `core.screens` | LibGDX screen classes (names end in `Screen`). `FactoryMapScreen` draws the map through its layers, controller and `ReturnScene` in `core.screens.factorymap`; camera, pointer and render layers it shares with the shop floor are in `core.screens.worldview`. |
| `core.systems` | Time-step and simulation coordinators (noun names, e.g. `ProductionDayDirector`), and `BeltSupplyFeederFactory` |
| `core.save` | Save models, codecs, `SaveRepository` / `LocalSaveRepository`, and the in-memory `InMemorySaveRepository` / `InMemoryEncounterProgressRepository` a headless run or a test uses instead |
| `core.capture` | Capture mode's composition root and supporting types - see **Capture mode** below |
| `core.scenery` | Procedural, visual-only scenery: the ground in and around a shop and the walls ringing its floor, laid out from a blueprint's `ScenerySpec` and the terrain / tile / wall / scenery-style catalogs (`SceneryContent`). `TerrainMap` gives every cell a terrain; `TerrainAutotiler` picks the dual-grid ground tile whose four corner terrains match; `WallRing` gives each ring cell a `WallSegment` (with belt openings) and a piece; `StyleWeights` is the one place a piece's per-level weight is computed; `SceneryLayout` precomputes it all for the extent `CameraBounds.sceneryExtent` says the camera can show. Pure Kotlin with no LibGDX, so `TerrainRenderer` / `WallRenderer` and the editor's preview draw the same layout. Variation comes from `PositionHash`, never from the simulation. |
| `core.headless` | `HeadlessGame` / `HeadlessLevelSession`: runs a level with no screen, no `AssetManager` and no `LWJGL3` window, for testing levels/balance from code or a REPL. Opens a level through the same `ShopFloorFactory` `BootScreen` uses and drives time through the same `ShiftLifecycleController`, so a headless run and a played shift are the same simulation. Defaults to in-memory persistence, so it can never touch the player's real saves — the same invariant `core.capture` keeps for capture mode. |

Data flow:

```
DesktopLauncher → FaultoryGame.create()
  → SaveRepository + AssetManager (with ShopCatalog/LevelCatalog/ShopBlueprint/FactoryMap loaders) initialized; catalogs and the factory map queued
  → BootScreen polls assetManager.update() and renders a progress bar until assets are resident
  → initial boot: loads the map's skins and atlases, then transitions to FactoryMapScreen
    (a missing or broken factory-map.json stops boot with a message)
  → FactoryMapScreen reads saves, runs FactoryMapScene and opens the picked level
  → pre-level boot: retrieves cached catalogs + blueprint, builds ShopFloor + ShopFloorScreen
  → ShopFloorScreen.render() updates ShopFloor + ProductionDayDirector
```

Naming patterns: data models are nouns (`ShopCatalog`, `ShiftSnapshot`); `AssetManager` loaders are named `<Type>AssetLoader`; singleton config holders use `object` (`GameConfig`, `AssetPaths`, `FaultoryJson`).

## Sprite rendering

A skin id resolves to a `SkinDefinition` (`assets/skins/<id>.json`), an `*ActionResolver` maps
entity state to an action name plus an orientation, and `SkinFrameResolver` picks the clip —
degrading through orientations, then stand-ins, then `idle`, and only then falling back to the
`ShapeRenderer` primitives. Action names come from the `SpriteAction` enum (`SpriteAction.WALK.id`),
never literals at the call site. Raw art lives in
`raw-art/<skinId>/<action>_<orientation-lowercase>/NNN.png` and is baked from the editor.

**When a resolver learns a new action, add a `SpriteAction` entry** — its `id`, which `SpriteKind`s
may request it, and its optional stand-in. `SkinActionCatalog`'s per-kind lists and
`SkinFrameResolver`'s stand-in chain both derive from that one entry, so nothing can drift; an
action the runtime asks for but the table does not list is an animation that never plays, and
`SkinActionCatalogTest` / `SpriteActionTest` enforce this.

Scenery pieces (ground tiles, wall pieces) are skins too, of `SpriteKind.TILE`: one static `idle`
frame facing south. What decides where a piece goes is its own rule — corner terrains for a tile, a
`WallSegment` for a wall — not an action.

Full contract — degradation order, sockets vs. interactions, mirroring, layer discipline — is in
the **`skin-actions`** skill (`.claude/skills/skin-actions/`). Load it before touching a resolver,
a renderer, a `ShopFloorLayer`, or anything under `raw-art/`.

## Roto workflow (sprite art)

Frames in `raw-art/` come from **roto**, a separate open-source rotoscoping tool. roto knows nothing about Faultory; Faultory tells it what it needs through
configuration and one hook, so nothing roto-specific lives in `core`.

- `roto.json` (repo root) - `id` (the project's folder name in roto's library; keep it stable), `facings` and `actions` (plain string lists; action ids are
  `SpriteAction` ids), the 40x60 `canvas`, the `output` / `manifest` path templates, and
  `afterPublish`.
- `palette/faultory.gpl` is the one source of colour values; `palette/ramps.json` names ramps
  (dark to light) by palette entry. Add a colour to the palette first, then to a ramp.
- A publish writes `raw-art/<profile>/<action>_<facing>/NNN.png` plus a `clip.json` manifest
  (`RotoClipManifest`), then runs `./gradlew :editor:syncSkin --args=<profile>`.
- `syncSkin` (`SyncSkinCli` -> `SkinSyncService`, in `editor`) rewrites, for each clip directory that
  has a `clip.json`, that facing's frame list and the action's `loop` / `frameDurationSeconds` in
  `assets/skins/<profile>.json`, then bakes the atlas. Directories without a manifest are
  hand-authored and untouched. It is headless and needs no window.

Rules:

- The runtime plays an action at one uniform frame duration, so `syncSkin` averages roto's per-frame
  durations and warns when they spread widely. Do not read `durationMs` anywhere else.
- `RotoClipManifest.FILE_NAME` must match the `manifest` template in `roto.json`
  (`SyncSkinCliTest` locks it). Changing the manifest shape is a change to roto's publisher too.
- `raw-art/` is gitignored; only the baked atlas and the skin JSON are committed.
- roto needs `ffmpeg` and `ffprobe` on `PATH`. If they are missing, say so rather than installing
  them unprompted.

## Events

Everything that happens on the factory floor publishes a `GameEvent`, whether or not anything is
listening. The feed is the single source achievements, storytelling beats, in-game encounters and
statistics all read from, so an event missing today is a feature that cannot be built tomorrow
without reopening the simulation.

Systems publish through `ShopFloorEvents`, which stamps the current level on the event. It is never
null and never optional: `events.publish { SomethingHappenedEvent(…, levelId = it) }`.

Continuous motion is deliberately not published — a product advancing one belt tile emits nothing.
State transitions do. `counterName` values are persisted in `encounters.json`; treat them like JSON
field names. Breakdown keys are built by the `counters { total(); breakdown(dim, value) }` builder in
`core.encounters.CounterKeys` — the single place their `<counterName>.<scope>.<dimension>.<value>`
shape is assembled, shared by the event that writes and the `Condition` that reads.

Full contract — which interface to implement, where and when to publish, and how counters are
derived — is in the **`game-events`** skill (`.claude/skills/game-events/`). Load it whenever you
add or change eventful behaviour.

## Factory map

The map is data: buildings, belts, actors, routes, meetings and props, with `stages` that change an
element while a `Condition` holds (the last one that holds wins). Plot beats are encounters, which
a stage reads with `encounter.triggered`. Map texts are `assets/i18n/map/<textId>.<locale>.json`.

The editor edits it under **Factory map** in the asset tree: a canvas with select, resize, path,
prop, terrain and area tools, a preview that runs the real `FactoryMapScene`, validation, and undo.
`ShippedFactoryMapTest` and `ShippedFactoryMapValidationTest` check the shipped map.

## Capture mode

`core.capture` runs the game as a filming rig for promo footage: chrome that can be switched off
and back on, a seeded and directable simulation, and offline frame export. It is off unless
`-Dfaultory.capture=<tier>` names one (see `README.md` for the full flag table, keymap and the
ffmpeg command to encode an exported sequence), and of the three declared `CaptureTier` entries
only `DEVELOPER` is implemented — `RECORDING` and `DIRECTED` are declared for a future iteration and
fall back to `OFF` today.

**A run is *tainted* when its tier lets anyone influence the simulation** (`DIRECTED`, `DEVELOPER`;
see `CaptureTier.isTainted`). A tainted run must never write to the player's saves, encounter
progress, tutorial progress or preferences — that is the one invariant capture mode exists to keep,
and `CaptureIsolationTest` locks it. All five persistence repositories are constructed in
`FaultoryGame.create()` against a root chosen by `persistenceRootFor` (in `core.capture`); never
call `SavePathResolver.defaultRootDirectory()` from anywhere else, and never build a
`LocalSaveRepository`/`LocalEncounterProgressRepository`/`LocalTutorialProgressRepository`/`LocalPlayerPreferencesRepository`/`LocalMapProgressRepository`
outside that one call site.

The factory map runs under capture with the fixed timestep, a fixed visit number
(`mapVisitNumberFor`) and a fixed date (`-Dfaultory.capture.date=MM-dd`, default `06-15`), so read
today's date from `CaptureSettings.dateSource`, never from `MonthDay.now()`.

**Check every new feature against capture mode — some will need tweaking to work under it:**

- **Rolls a random?** Route it through `ChanceOracle` with a `ChanceKind` (`core.shop.systems`), not
  `random.nextFloat()` at the call site, or it can be neither cued nor made repeatable. The one
  exception is randomness that only decides how something *looks* and never touches the
  simulation — scenery variants, noise patches: that is a pure function of position through
  `PositionHash` (`core.scenery`), so it repeats by construction and never perturbs the seeded stream.
- **Draws interface?** Give it a `ChromeElement` (`core.screens.shopfloor`) and gate it with
  `GatedLayer` or an injected `ChromeVisibility`, or it will show up in clean footage.
- **Persists anything?** It must go through a repository built in `FaultoryGame.create()`, or a
  capture run leaks into real progress.
- **Reads wall-clock time or the real frame delta directly?** Capture mode runs a fixed timestep
  (`CaptureRuntime.fixedDeltaSeconds`); anything bypassing it breaks repeatability.
- **Moves the camera?** Through `CameraRig` (`core.screens.shopfloor`), advanced with the screen's
  effective delta; a scripted move is a timeline `camera` cue, never a direct camera write.
- **Adds a `CaptureTier`?** `CaptureIsolationTest` is exhaustive over `CaptureTier.entries` and will
  fail until you state whether the new tier is tainted.

## Adding New Features

1. Add/extend domain model in `core.content`, `core.shop`, `core.systems`, or `core.save`.
2. If asset-backed: add/update JSON in `assets/` and wire path in `AssetPaths`.
3. If loading changes: update the matching `*AssetLoader` (register it in `FaultoryGame.create`).
4. If startup-affected: wire through `FaultoryGame` and `BootScreen`.
5. If rendering/gameplay-affected: update or add a screen in `core.screens`.
6. If it is eventful: add a `GameEvent` and publish it — see **Events** above.

Modifying a `@Serializable` model: update the data class → update matching JSON assets → update the loader if root structure changed → update `GameSave.bootstrap()` if save defaults are affected → update any screen/system reading the changed fields.

## Code quality

- **Match the existing pattern first.** Before writing a new loader, resolver, renderer, or system, search for one that does the same job. If one exists, follow its exact structure and naming. Introducing a second idiom for the same problem makes the codebase harder to read and extend. When the pattern itself no longer fits the new work, the fix is to change the pattern everywhere, not to run two — see **Refactoring**.
- **Abstract duplicated logic.** When two or more classes share near-identical method bodies, extract a parameterised base class or helper and have each concrete class extend or delegate. The `JsonAsynchronousAssetLoader<T>` base class is the canonical example: four loaders that each decoded JSON were collapsed into one base class and four two-line subclasses.
- **detekt is the floor, not the ceiling.** `config/detekt/detekt.yml` holds the shared rule set on
  top of detekt's defaults; `config/detekt/baseline-<module>.xml` absorbs the findings that predate
  it. New code has to come in clean. Fix a finding rather than widening the rule, and only ever
  regenerate a baseline (`./gradlew.bat detektBaseline`) when you have deliberately accepted a new
  class of finding — never to silence one you introduced.
- **SOLID — weighted for this codebase.** Apply Single Responsibility (each class has one reason to change), Interface Segregation (prefer narrow interfaces over fat ones), and Dependency Inversion (depend on abstractions passed in, not on concrete singletons constructed inside a class). Open/Closed and Liskov follow naturally. When a refactor conflicts with these, prefer S then I then D.

## Refactoring

The project is pre-release: no shipped builds, no player saves in the wild, no outside consumers.
**There is no backwards compatibility to keep.** When a shape is wrong, change it outright — no
deprecation shims, no migration code, no compatibility aliases, no second code path kept "just in
case" — and delete the old way in the same commit. (The save and content format still moves as a
unit — `@Serializable` model, `assets/*.json`, loader and tests change together, per **Adding New
Features** — but nothing has to keep reading an older shape.)

In this phase, prefer consistency, efficiency and cleanliness over speed of delivery. There is
budget for maintainable code: a change that lands later but leaves the codebase uniform beats one
that ships today and leaves a wart. This is not a licence to gold-plate — it means that when the
choice is between bolting a special case onto the current shape and reworking that shape so the new
code belongs, take the rework.

So when a feature touches existing code:

- **It fits the surrounding idiom** → mirror the neighbours (**Match the existing pattern first**,
  above).
- **It doesn't fit** — a parameter half the call sites suddenly need, a class that has grown a
  second reason to change, an abstraction that no longer spans its cases → refactor the existing
  code first, then add the feature to the corrected shape.

When a refactor clears out a mistake that could be made again, leave something behind so it isn't:

- **Prefer an enforcing test.** The codebase already works this way — `SimulationScheduleTest`,
  `SkinActionCatalogTest`, `SpriteActionTest`, `CaptureIsolationTest` and `CounterKeysTest` each
  lock an invariant that a past refactor established.
- **Otherwise, or as well, write it down** — a line under **Constraints** below, or in the relevant
  section, giving the rule and the reason. Most "do not …" entries in this file exist because the
  mistake was already made once.

## Constraints

- Do not add code to `desktop` beyond launcher concerns.
- **The factory map never changes a level.** `FactoryMapScene` reads saves and publishes events; it
  writes no level save. `map.` counters grow while a player idles, so they drive scenery only, never
  an unlock.
- **Map variation is a hash, not a random.** Spawn times, actor choice and cargo order come from
  `PositionHash` of the seed, the route or belt and the visit number, so equal input gives an equal
  scene.
- A supply link (`supplyingLevelIds`) has exactly one map belt. Change the links and the map together.
- Do not revive `core.world` — active domain packages are `core.shop`, `core.content`, `core.systems`, `core.save`.
- Do not rename JSON fields or asset paths casually — they are part of the save/content format.
- **The floor's extent comes only from `ShopBlueprint.floor`** — a `TileRect` in absolute world
  tiles, read through `ShopGrid.floor`. Never derive buildable bounds, edge columns or tile ranges
  from `GameConfig`'s screen layout (`virtualWidth`, `bankHeight`, `hudHeight`): those size the
  chrome, and coincided with the floor only while every shop was 40×16. `ShopGridFloorTest` locks
  the default.
- `PlacedShopObject` is a `@Serializable sealed interface` (`Worker` / `Machine`, polymorphic
  `"type"` discriminator). A field lives on the subtype that owns it — do not add a nullable
  field to both. Branch on the subtype (`is PlacedShopObject.Worker`), not `.kind` (that member
  is for the event / display boundary only).
- **Shop-floor entity records are mutated in place, never copy-and-replaced.** `PlacedShopObject.Worker`
  / `.Machine`, `ShopProduct` and `MachineRecipeState` are live records the simulation writes to.
  Every field write on the first three goes through `PlacedObjectWrites.updateWorker` /
  `updateMachine` or `ProductWrites.updateProduct`, which reconcile the indexes `ShopFloorState`
  derives from tile, footprint, assignment, role and product state around the change; recipe buffers
  go through `MachineRecipeBuffers`. Assigning a field directly on a record obtained from a `*Reads`
  compiles, looks right, and silently corrupts an index — `ShopFloorMutationIndexTest` and
  `ShopFloorSimulationIndexIntegrityTest` are what catch it. `id` stays `val` on all of them.
  Anything that outlives the tick it read a record in stores an **id**, or takes `detached()`;
  `ShopFloorState.snapshot()` detaches in both directions of the save boundary. Never use these
  records as `Set` members or `Map` keys — their `hashCode` moves. The same rule holds one layer out
  in the renderer: `AnimationState`, `PlannedSprite` and `SpritePlacement` are reused across frames
  and are valid only for the frame that planned them, and a `ShopFloorFrame` freezes list membership
  and resolved positions, not field values.
- **Belt behaviour for an agent comes from exactly one place: the `BeltTraversal` on its
  `MovementStrategy`'s `PathFinder`.** `MovementStrategy.beltTraversal` derives from the
  `pathFinder`, and the search (`ShortestPathFinder`), the roamer (`StraightLineRoamer`) and the
  boarding/ride-phase decisions in `WorkerMovementSystem` all read that one value — do not
  re-derive belt policy from `workerRole`, a `WorkerRoleProfile` field, or a fresh inline
  `grid.beltTiles` test at a new movement call site; that is exactly how a cleaner ended up riding
  belts despite `cleanerStrategy` already using `BeltTraversal.AVOID`; the roamer simply never
  consulted it. `BeltTraversalAgreementTest` is exhaustive over both `BeltTraversal.entries` and
  `WorkerRole.entries` and fails when either is added half-wired. `CleanerSpawnSystem`'s inline
  belt check is the one deliberate exception: it runs before the worker, and therefore before any
  strategy, exists.
- **Anything shared across `ShopFloor`s is thread-safe.** `balance` runs many shifts in parallel, and
  `DefaultMovementStrategyResolver` and its `ShortestPathFinder`s are process-wide singletons. Their
  scratch buffers are `ThreadLocal`; an instance-field buffer corrupted concurrent searches
  (`NoSuchElementException`, OOM). `ShortestPathFinderPoolingTest` locks it.
- Do not introduce new dependencies without strong justification; add via `gradle/libs.versions.toml` and the relevant `build.gradle.kts`.
- Do not introduce Spring, Ktor, Hibernate, or any backend framework speculatively.
- Tests live in the module they exercise: `core/src/test/kotlin/com/faultory/core/...` for runtime
  and simulation, `editor/src/test/kotlin/com/faultory/editor/...` for validation, baking, backup and
  repository behaviour. `desktop` is launcher-only and has no tests.
- Do not add eventful behaviour without publishing an event for it, and do not reintroduce a
  nullable `EventBus` or a `levelIdProvider` into a system — take `ShopFloorEvents`.
- Do not give a system `ShopFloorState` (or a wide slice of it). Add or reuse a capability
  interface in `ShopFloorAccess.kt`, fold it into that system's `*Access` interface, and take the
  `*Access` — one narrow constructor param. `ShopFloorState` implements every `*Access`. Do not let
  one system depend on another for a helper — extract a shared collaborator (as `QaPostLocator` /
  `WetFloor` did).
- Do not add simulation logic directly to `ShopFloor` — it wires systems, runs the `schedule`, and delegates; it contains no rules. New `update*` behaviour belongs in one of the focused system classes (`ConveyorSystem`, `ProductionSystem`, `QaSystem`, `WorkerObjectiveSystem`, `WorkerMovementSystem`, `SecuritySystem`) or in a new system class if the responsibility is genuinely distinct. A new system implements `SimulationSystem`, declares its `SimulationPhase` (add one — with its rationale in the KDoc — if none fits), and is registered in `ShopFloor.schedule`; `SimulationScheduleTest` locks that order. Placement / rotation / upgrade / purchase rules go in `PlacementSystem`, worker→machine/QA assignment in `AssignmentSystem` (both command handlers, not scheduled); a new UI command handled by `ShopFloor` is a one-line delegate to one of these. `ShopFloor` must remain a thin facade. Do not put a purchase cost, an upgrade's unlock gating, or a placement-candidate rule in a screen controller (`core.screens.shopfloor`) or in `core.headless` — both call the same `PlacementSystem`/`AssignmentSystem` method, and a rule duplicated into either one is a rule that can silently drift from what the other does.
- **The shop floor draws in two spaces.** `ShopFloorScreen` renders a world view through the movable
  world camera (`CameraRig` owns its pose: it comes to rest inside the blueprint's
  `camera.rest` and never shows past `camera.limit`, rubber-banding in between) and then a chrome
  view in fixed virtual-screen units. A layer that draws the floor or
  anything on it goes in the world view; a layer that draws interface goes in the chrome view —
  never one layer doing both, which is how `GridBackgroundRenderer` once painted the HUD band.
  Likewise every chrome hit-test, drag threshold and menu anchor reads `PointerState.uiX`/`uiY`;
  only tile picking reads `worldX`/`worldY`. Mixing them up is invisible at zoom 1 and wrong the
  moment the camera moves. `CameraRigTest` locks the rest/limit contract at every zoom-ladder
  step, and the zoom-1 framing of the default shop. Camera gestures live in
  `CameraInput`, last in the screen's multiplexer, so it only receives what `ShopFloorInput`
  declined: a new click gets its handler in `ShopFloorInput` (returning true), and then it can never
  turn into a pan.
- **Static scenery draws in views of its own, before the world view.** `ShopFloorView` runs each
  pass (fill, sprite, line, text) across all of its layers at once, so a layer that paints the
  ground with sprites inside the world view buries every fill-pass shape the world draws — belt
  fallbacks, wet tiles. `ShopFloorScreen` renders `groundView` (`TerrainRenderer`), then `wallView`
  (`WallRenderer`), then `worldView`; anything static that belongs under the floor's entities joins
  one of the scenery views, never the world view.
- **Wall art overhangs away from the floor only.** A wall piece is drawn at its authored size,
  anchored on the edge of its cell that faces the floor (`WallSegment.towardFloorX/Y`), so a tall far
  wall grows up into the yard and a deep near wall grows down — neither can cover the floor or
  anything on it, which is why walls need no depth sorting against entities. Keep it that way: do
  not anchor a wall piece on its outer edge.
- **A scenery piece's per-level weight comes only from `StyleWeights`.** A level opts into a look
  through `ScenerySpec.styleId` and its own `tagWeights`; tags on tiles and wall pieces are the only
  hook. Do not filter pieces by level, shop id or anything else at a call site — the autotiler, the
  wall ring and the editor's preview all ask `StyleWeights`, and a second filter is a level that
  looks one way in the editor and another in the game.
- State that goes in the save is captured and restored by its owner through a slice on
  `ShopFloorSnapshot` (`core.shop`) or `DayProgress` (`core.save`) — a system with persisted state
  exposes `snapshot()` and takes its initial state as a constructor parameter, the way
  `ShopFloorState`/`WetFloor`/`ProductionDayDirector` do. Do not add a field to `ShiftSnapshot`,
  a line to `ShiftLifecycleController.persist()`, or a seed parameter to `ShopFloor`/`BootScreen`
  to persist a system's state — that is exactly the fan-out this shape exists to avoid. Per-frame
  state that must never persist (`WorkerAnimationState`, `WorkerReplanState`) is marked
  `@Transient` on its field in `ShopFloorSnapshot`, not merely documented.
- Do not cite a `CODE_REVIEW.md` paragraph number (`CODE_REVIEW 2.3`, `1.5`, …) in a code comment
  or a commit message. The file is local, gitignored, and renumbers as items land — the citation
  goes stale almost immediately and points at nothing for anyone without that exact local snapshot.
  State the rationale in the comment or commit body itself instead.
- Spec files, plans, notes and other scratch files (everything under `docs/` that is not shipped
  documentation, `.claude/specloop/`, and the like) are not tracked in git. Do not `git add` them,
  and do not link to them from tracked files, code comments or commit messages: the reader has no
  such file.
