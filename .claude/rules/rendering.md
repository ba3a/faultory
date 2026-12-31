---
paths:
  - "core/src/**/screens/**"
  - "core/src/**/scenery/**"
  - "core/src/**/graphics/**"
  - "editor/src/**"
---

# Rendering rules

- **The shop floor draws in two spaces.** The floor and everything on it go in the world view (movable
  `CameraRig` camera). Interface goes in the chrome view (fixed virtual-screen units). One layer never
  does both.
- Chrome hit-tests, drag thresholds and menu anchors read `PointerState.uiX` / `uiY`. Only tile
  picking reads `worldX` / `worldY`. A mistake here is invisible at zoom 1.
- `CameraRig` keeps the camera at rest inside `camera.rest` and never past `camera.limit`
  (`CameraRigTest`). `CameraInput` is last in the multiplexer: handle a new click in `ShopFloorInput`
  and return true, so it cannot turn into a pan.
- **Static scenery draws before the world view**, in `groundView` then `wallView`. `ShopFloorView`
  runs each pass (fill, sprite, line, text) across all its layers, so ground sprites in the world view
  bury belt fallbacks and wet tiles.
- **Wall art overhangs away from the floor only.** Anchor a piece on the cell edge that faces the
  floor (`WallSegment.towardFloorX/Y`), never on the outer edge. Walls then need no depth sorting.
- **A scenery piece's per-level weight comes only from `StyleWeights`** (`ScenerySpec.styleId`,
  `tagWeights`, piece tags). Do not filter pieces at a call site, or the editor preview and the game
  differ.
- `core.scenery` is pure Kotlin with no LibGDX, so the game and the editor preview share one layout.
  Its variation comes from `PositionHash`.
- Load the `skin-actions` skill before you change a resolver, renderer, render layer or anything
  under `raw-art/`.
- Shapes are drawn only through the shared `BlendedShapeRenderer`. A plain `ShapeRenderer` draws a
  translucent colour opaque, because `SpriteBatch.end` turns blending off.
