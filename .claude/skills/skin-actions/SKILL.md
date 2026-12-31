---
name: skin-actions
description: How sprites resolve in Faultory — SkinDefinition, the *ActionResolver family, SkinFrameResolver's fixed degradation order, the SpriteAction enum that is the single source for action names / catalog membership / stand-ins, sockets and interactions versus actions, raw-art layout and atlas baking, and the SkinActionCatalog rule that every action a resolver can request must also be authorable. Use when adding or changing an action, a resolver, a renderer or a ShopFloorLayer, when art fails to appear or falls back to ShapeRenderer primitives, and when working under raw-art/ or assets/skins/.
---

# Sprites, actions and skins

Workers, machines, products, belt tiles, scenery pieces (ground tiles and shop walls) and the
factory map's buildings, actors, belts and props are all drawn the same way: a skin id resolves to a
`SkinDefinition` (`assets/skins/<id>.json`), an `*ActionResolver` maps entity state to an action
name and an orientation, and `SkinFrameResolver` picks the clip to draw.

## The degradation order

`SkinFrameResolver` degrades in a fixed order, so partially authored art still renders:

1. Requested action facing the requested way
2. Its **stand-in** (if any) facing the requested way
3. The requested action facing `SOUTH`
4. That action at the nearest authored orientation by turning order — clockwise neighbour,
   counter-clockwise neighbour, opposite
5. Steps 3–4 again for the stand-in
6. Those steps for `idle`

Stand-ins exist because idle is the wrong substitute for anything that plays while the entity is
moving or off its feet — an unauthored `pursue` borrows `walk` rather than freezing a guard
mid-stride. Stand-ins chain: `load` borrows `carry`, then `walk`.

Only when nothing resolves does the entity fall through to the `ShapeRenderer` primitives in
`PlacedObjectRenderer` / `GridBackgroundRenderer` (on the factory map, the shapes in
`MapSceneLayer`). Set `DebugFlags.forceShapeRendering` (F9 on the
shop floor, or `-Dfaultory.debug.shapes=true`) to force that fallback everywhere.

## Action names come from SpriteAction

Every action is one entry in the `SpriteAction` enum, carrying its `id`, the `SpriteKind`s that may
request it, and its optional stand-in. Name it `SpriteAction.WALK.id` at the call site, never a
string literal. `SpriteAction.faultOverlayFor(faultReason)` / `SpriteAction.forBeltShape(shape)` are
the two state→action mappers that live on the enum's companion.

Products additionally support `fault_defect` / `fault_sabotage` overlay masks drawn over the base
frame; without mask art the base sprite is tinted instead. Belt tiles have no catalog entry —
`BeltTopology` derives flow direction and tile shape from `ShopGrid.orderedBeltPaths`, and the skin
is `ConveyorBelt.skin` or `AssetPaths.defaultBeltSkin`.

Scenery pieces are `SpriteKind.TILE`: one static frame, so the only action is `idle`, always
requested facing `SOUTH`. A ground tile (`content/tiles.json`) or wall piece (`content/walls.json`)
names its skin; what decides *where* it goes is the piece's own rule (corner terrains, wall
segment), not an action.

## The factory map

| Element | `SpriteKind` | Actions |
|---|---|---|
| Building | `BUILDING` | `idle`, `locked`, `working`, `unlocking` (`BuildingActionResolver`) |
| Vehicle actor | `VEHICLE` | `idle`, `drive`, `loading`, `unloading` |
| Person actor | `WORKER` | the worker actions, with `load` and `protest` for the map |
| Prop | `PROP` | `idle` |
| Belt | `BELT` | the shop's belt actions, by `BeltTopology.alongPath` |

A locked building and a belt that is not running do not animate: they are drawn with a delta of 0.
`SkinReferences.referencedMapSkinIds` lists what boot loads for the map; a new map element with a
skin goes there, and in `AnimationTargets` so the editor can author it.

## Interface art

Interface parts are `SpriteKind.UI`: `idle`, `hover` and `disabled`, resolved facing `SOUTH`
(`InterfaceActionResolver`); `hover` and `disabled` borrow `idle`. The theme's `art` block maps each
`UiSlot` to an optional skin and holds the nine-patch insets (not the skin, so undo covers them and
`syncSkin` cannot lose them).

Renderers never look up the skin or branch on it. They call `InterfaceArt.box` or `icon` from
`drawFill` with today's shape as the fallback, and `outline` for its line-pass border. Art is drawn by
interrupting the filled pass (`FillPassPen`), because a `LayerView` runs all fills before any sprite:
art in the sprite pass would cover the fills of the layers above it.

`SkinReferences.atlasPathsFor(art.skinIds(), ...)` is what boot loads for the slots.

## Effects

An effect of the shop floor (`content/effects.json`, `core.effects`) is `SpriteKind.EFFECT`: only `idle`,
facing `SOUTH`. `FloorEffects` starts one from a `GameEvent`; `FloorEffectsRenderer` draws the art, or the
flash and burst without it. `FloorEventPlaces` says where an event happens, for sounds and effects alike.
A bounce goes through `ShopFloorFrame.liftOf`, which moves the drawing only.

## When a resolver learns a new action, add a SpriteAction entry

`SkinActionCatalog`'s per-kind lists (`worker` / `machine` / `product` / `belt` / `tile` /
`building` / `vehicle` / `prop` / `ui` / `effect`) and
`SkinFrameResolver`'s stand-in chain both **derive** from `SpriteAction`, so one entry catalogues
the action and gives it its fallback — nothing to keep in sync by hand. `SkinActionCatalog` is what
the editor turns into animation grid rows (`AnimationTargets` maps a selected asset to its grids;
shop belts hang off the blueprint selection, map elements and a level's building off
`factory-map.json`, and `SkinActionCatalog.workerActions` merges in both halves
of every interaction in `content/interactions.json`).

An action the runtime asks for but the enum does not list is an animation that never plays.
`SpriteActionTest` pins the table itself; `SkinActionCatalogTest` enforces the runtime↔author
contract by driving the resolvers over every `UnitPhase`, `BeltRidePhase`, `InteractionRole`,
`ShopProductState` and `BeltTileShape`.

## Carrying and handing over

- **Carrying** has two parts. The payload rides the `hands` socket. While a worker walks with a
  product (`carriedProductId != null`) it plays `carry`, which stands in on `walk`: people's arms
  cannot be faked on a walk cycle, so `carry` is its own clip. An unauthored `carry` — or one
  authored for other facings only — shows the `walk` for that facing. The editor's cell menu on a
  `carry` cell offers "Copy walk/<FACING> into carry/<FACING>" (frames, parts, sockets, timing).
  Standing still with a product is plain `idle`.
- **Handing over** is an interaction, whose two halves are authored per interaction rather than as
  constants.

Reach for a socket or an interaction before adding an action.

Stand-ins are tried in the **requested facing first** (action, then stand-in), and only then in
other facings of the action, so partial per-facing art degrades to the stand-in, not to the wrong
facing.

## Walk cycles play by distance

A clip with `strideLength` (pixels the body covers in one run-through) plays by distance walked, not
by time, so a planted foot stays put at any walking speed. Author it for every clip that moves the
body (`walk`, `carry`, `pursue`, `load`); `ShippedCatalogAssetTest` checks this. Measure it in the
side view: the pixels a planted foot moves back per frame, times the frame count. The planted foot
must move back on every frame. If it jumps forward, the frames are out of order.

`easedWalkProgress` eases the drawn position in the first and last tile of a walk. The simulation
keeps its constant speed. The stride follows the drawn position, so the legs ease too.

Get a drawn worker's position, action and facing from `WalkerMotion` (`ShopFloorGeometry.walkers`), not
from `WorkerActionResolver`. It makes a blocked worker wait or walk back where the simulation resets it
to its tile (`DrawnWalkTest`).

On the factory map the easing is real: `MapActorState.speed` rises and falls by its `acceleration`, and
`RouteTraffic` brakes for the next halt and for the vehicle ahead. A vehicle also brakes for corners.

## Where art lives

Raw art lives in `raw-art/<skinId>/<action>_<orientation-lowercase>/NNN.png` and is baked with the
editor's Tools → "Bake atlas..." dialog, which works for any skin id.

Right-clicking a cell of the editor's animation grid offers **"Mirror into <ORIENTATION>"**, which
writes a left-to-right flip of that cell's frames, cutout layers and sockets into another
orientation as ordinary raw art and re-bakes. It is a corner-cutting tool for poses whose two
facings differ by nothing but the flip — authoring a distinct animation per orientation is still
the norm — and it deliberately leaves no trace: the copy is indistinguishable from drawn art, and
redrawing the source does not update it. Nothing in `core` knows about it; the flip happens once,
at authoring time, never while drawing.

## Layer discipline

Sprite layers resolve what they will draw in `ShopFloorLayer.prepare`, which runs before every draw
pass; that is what lets the shape layers suppress themselves for sprite-backed entities in the same
frame. Do not resolve sprites in `drawSprite`.

Read entity lists and resolved render positions from `ctx.frame` (the per-frame `ShopFloorFrame`,
captured once in `ShopFloorScreen.render()`), not by iterating `ShopFloor` or calling
`ShopFloorGeometry.renderPositionFor` again — a read-only layer then needs nothing else injected.
Sprite-specific geometry (sockets, handover interpolation, machine footprint centres) is not on the
frame and stays resolved per fragment in `EntitySpriteLayer`.
