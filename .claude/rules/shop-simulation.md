---
paths:
  - "core/src/**/shop/**"
  - "core/src/**/headless/**"
  - "core/src/**/screens/**"
  - "balance/src/**"
---

# Shop-floor simulation rules

## Structure

- `ShopFloor` is a thin facade: it wires systems, runs the `schedule` and delegates. It contains no
  rules.
- A new simulation system implements `SimulationSystem`, declares a `SimulationPhase` (add one, with
  its rationale in the KDoc, if none fits) and is registered in `ShopFloor.schedule`.
  `SimulationScheduleTest` locks the order.
- `PlacementSystem` (placement, rotation, upgrade, purchase) and `AssignmentSystem` (worker to
  machine or QA) are command handlers, not scheduled. A new UI command on `ShopFloor` is a one-line
  delegate to one of them.
- Do not put a purchase cost, upgrade unlock gating or a placement-candidate rule in a screen
  controller or in `core.headless`. Both call the same system method.
- Do not give a system `ShopFloorState` or a wide slice of it. Add or reuse a capability interface in
  `ShopFloorAccess.kt`, fold it into the system's `*Access` and take that one constructor parameter.
- A system must not depend on another system for a helper. Extract a shared collaborator, as
  `QaPostLocator` and `WetFloor` do.

## State

- `PlacedShopObject` is a sealed interface (`Worker` / `Machine`). A field lives on the subtype that
  owns it. Do not add a nullable field to both. Branch on the subtype, not on `.kind`, which is for
  events and display.
- **Entity records (`Worker`, `Machine`, `ShopProduct`, `MachineRecipeState`) are mutated in place.**
  Write fields only through `updateWorker` / `updateMachine` / `updateProduct`, and recipe buffers
  through `MachineRecipeBuffers`. A direct assignment compiles and silently corrupts an index
  (`ShopFloorMutationIndexTest`, `ShopFloorSimulationIndexIntegrityTest`).
- Code that keeps a record past the current tick stores its id or takes `detached()`. Never use a
  record as a `Set` member or `Map` key: its `hashCode` changes.
- `AnimationState`, `PlannedSprite` and `SpritePlacement` are reused across frames and valid only for
  the frame that planned them. A `ShopFloorFrame` freezes list membership and positions, not field
  values.
- Saved state is captured and restored by its owner: a slice on `ShopFloorSnapshot` or
  `DayProgress`, a `snapshot()` method and a constructor parameter for the initial state. Do not add
  a field to `ShiftSnapshot`, a line to `ShiftLifecycleController.persist()` or a seed parameter to
  `ShopFloor` / `BootScreen`. Mark never-persisted state `@Transient` in `ShopFloorSnapshot`.

## Movement and threads

- **Belt behaviour comes only from the `BeltTraversal` on the `MovementStrategy`'s `PathFinder`.** Do
  not derive it from `workerRole`, a `WorkerRoleProfile` field or an inline `grid.beltTiles` test.
  `CleanerSpawnSystem` is the one exception: it runs before the worker exists.
  `BeltTraversalAgreementTest` checks every role and traversal.
- **Anything shared across `ShopFloor`s is thread-safe.** `balance` runs shifts in parallel, and the
  path finders are process-wide singletons. Scratch buffers are `ThreadLocal`
  (`ShortestPathFinderPoolingTest`).
