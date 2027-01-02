# CLAUDE.md

Kotlin Gradle multi-module LibGDX desktop game. No backend: no HTTP API, database or web framework.

Modules: `core` (runtime), `desktop` (launcher only; keep it thin), `editor` (asset editor; keep
editor logic out of `core`), `balance` (headless balance tooling over `core`). `assets` is runtime
JSON content, not a module.

Area rules load from `.claude/rules/` when you touch matching files: shop simulation, rendering, roto.

## Build and test

Use `./gradlew` on Linux (CI), `./gradlew.bat` in Git Bash and `.\gradlew.bat` in PowerShell.

```bash
./gradlew build --console plain        # full build
./gradlew test --console plain         # tests
./gradlew :desktop:run --console plain # game
./gradlew :editor:run --console plain  # asset editor
./gradlew :core:test --tests "com.faultory.core.shop.ShopFloorQaTest" --console plain
./gradlew detekt --console plain       # also part of `check` / `build`
```

- A cold daemon makes `build` and `:core:test` slower than 2 minutes. Pass `timeout` ~420000 ms.
- Test every change. Also run `build` if you touch build wiring, launcher, dependencies or startup.
- Do not redirect `gradlew.bat` with `2>&1` in PowerShell 5.1: an exit-0 build reports failure.
- Keep `gradle/gradle-daemon-jvm.properties` (Java 21): detekt 1.23.x crashes on a JDK 25 daemon.
- After you change a `core` interface, run `:editor:compileTestKotlin --rerun` and
  `:balance:compileTestKotlin --rerun`. An incremental build can miss a broken implementer there.
- In tests, use the `InMemory*Repository` classes, not your own repository stub.
- Tests live in the module they exercise. `desktop` has none.

## Tools

- Use CodeGraph (`codegraph_explore`) for structure questions, and run `codegraph impact <Symbol>`
  before you change a shared interface. Use `Grep` for exact strings. Never commit `.codegraph/`.
- If CodeGraph is missing, say so; do not install it unprompted. Setup is in `README.md`.

## Architecture

Packages under `core/src/main/kotlin/com/faultory/core` follow responsibility. What the code does not
tell you at a glance:

- `ShopFloor` is a thin facade over systems in `core.shop.systems`. A system takes one narrow
  `*Access` interface, never `ShopFloorState`. The execution order is in the KDoc of
  `SimulationPhase`.
- `ShopFloorFactory` is the one wiring path for a level. `BootScreen` and `core.headless` both use it,
  so a headless run and a played shift are the same simulation.
- `core.headless` and tests use in-memory repositories, so they never touch real saves.
- Data models are nouns; `AssetManager` loaders are `<Type>AssetLoader`, registered in
  `FaultoryGame.create`.

## Events, sprites, factory map

- Every state change on the shop floor publishes a `GameEvent` through `ShopFloorEvents`, even with no
  listener. Do not add eventful behaviour without one. Load the **`game-events`** skill.
- Sprite action names come from the `SpriteAction` enum, never literals. Load the **`skin-actions`**
  skill before you touch a resolver, renderer or `raw-art/`.
- The factory map (`assets/content/factory-map.json`, `core.factorymap`, no LibGDX) replaces level
  selection. **It never changes a level:** it writes no level save, and `map.` counters grow while the
  player idles, so they never drive an unlock.
- Map variation is a hash (`PositionHash` of seed, route or belt, visit number), not a random.
- A supply link (`supplyingLevelIds`) has exactly one map belt. Change both together.

## Boss levels

- A boss reaches `ProductionSystem`, `QaSystem` and the other shared systems only through
  `WorkerConditions` and `MachineConditions`. They never learn which boss it is.
- No level lists a counter item (`MachineType.FIXTURE`, costumes): every level sells it once its
  `unlockCondition` holds.
- A visitor's numbers live in `visitors.json`, an update's numbers in its wave.

## Player's menu

`GameMenu` (`core.screens.menu`) is the one menu over both screens. Add a setting or page as a
`MenuItem` or `MenuPage` in `MenuPages`, never as a button on a screen. An open menu takes all input
through `MenuInput`, and the shop floor advances by a delta of 0 under it.

A new keyboard control is a `ControlAction`, read through `KeyBindings` and named with `nameOf`. Never
compare a key code with a letter, or write one in a text: a key code is a place, not a letter.

## Capture mode

`core.capture` films promo footage; `-Dfaultory.capture=<tier>` turns it on (`README.md` has the
flags). **A tainted run (`CaptureTier.isTainted`) never writes the player's saves, progress or
preferences** (`CaptureIsolationTest`).

Check every new feature:

- **Random?** Route it through `ChanceOracle` with a `ChanceKind`. Looks-only randomness uses
  `PositionHash` instead.
- **Interface?** Give it a `ChromeElement` and gate it with `GatedLayer` or `ChromeVisibility`.
- **Persists?** Use a repository built in `FaultoryGame.create()` against `persistenceRootFor`. Build
  no `Local*Repository` elsewhere, and call `SavePathResolver.defaultRootDirectory()` nowhere else.
- **Time?** No wall clock or raw frame delta (`CaptureRuntime.fixedDeltaSeconds`). Today's date comes
  from `CaptureSettings.dateSource`, never `MonthDay.now()`.
- **Camera?** Move it through `CameraRig`; a scripted move is a timeline `camera` cue.
- **Colour or font?** New colours go in the theme (`core.theme.UiTheme`, `assets/content/ui-theme.json`),
  never in code (`ColorLiteralTest`).
- **Sound?** Author it in `assets/content/sounds.json`, played through `SoundPlayer`. Vary it with
  `PositionHash`. CC0 files only (`SoundCatalogAssetTest`).
- **Panel, button, card or icon?** Draw its shape through `InterfaceArt` with a theme slot
  (`UiSlot`), from the fill pass, so art can replace it.

## Design and refactoring

The project is pre-release, with no players. **Keep no backwards compatibility:** no shims, migrations
or aliases. Delete the old way in the same commit.

- Prefer a uniform codebase over speed. If a feature does not fit the current shape, refactor first.
  Never keep two idioms for one problem.
- After you fix a repeatable mistake, add an enforcing test, or a rule here or in `.claude/rules/`.
- A `@Serializable` change moves the model, `assets/*.json`, loader and tests together. Check
  `GameSave.bootstrap()` if save defaults change.
- New code is detekt-clean. Fix findings; do not widen rules. Regenerate a baseline only for a finding
  class you accept on purpose.

## Constraints

- **Degrade, do not crash.** A game with a flaw is better than no game. Show the next best thing: the
  fallback language for a missing text, the idle animation for a missing action, a shape for missing
  art. Log the gap, and let validation or a test report it. Never lose player data silently.
- Do not rename JSON fields or asset paths casually; they are the save and content format.
- The floor's extent comes only from `ShopBlueprint.floor` (`ShopGrid.floor`), never from
  `GameConfig` screen sizes (`ShopGridFloorTest`).
- Do not revive `core.world`.
- Add a dependency only with strong justification, through `gradle/libs.versions.toml`. No Spring,
  Ktor or Hibernate.
- Do not cite `CODE_REVIEW.md` paragraph numbers in comments or commits: the file is local and
  renumbers. State the reason.
- `docs/` scratch files and `.claude/specloop/` are untracked. Do not `git add` them or link to them.
