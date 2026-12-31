---
name: game-events
description: The GameEvent contract for the Faultory shop-floor simulation — which interface to implement, where and when to publish, and the counterName/counterKeys shape that authored encounters and statistics read. Use whenever adding or changing behaviour on the factory floor (production, QA verdicts, conveyor transitions, worker objectives, interactions, security, economy), whenever touching core.encounters or any class in core.shop.systems, and when asked why something is missing from statistics or never fires an encounter.
---

# Adding a game event

Everything that happens on the factory floor publishes a `GameEvent`, whether or not anything is
listening. The feed is the single source achievements, storytelling beats, in-game encounters and
statistics all read from, so an event missing today is a feature that cannot be built tomorrow
without reopening the simulation.

## The publishing channel

Systems publish through `ShopFloorEvents`, which stamps the current level on the event and hands it
to the `EventBus`. It is never null and never optional:

```kotlin
events.publish { SomethingHappenedEvent(…, levelId = it) }
```

Its default instance publishes into a bus nobody listens to, which is what tests and headless
simulation get for free. Never reintroduce a nullable `EventBus` or a `levelIdProvider` into a
system — take `ShopFloorEvents`.

## The five steps

1. **Declare it.** Add the event to `core.encounters.GameEvent`, implementing `GameEvent` plus
   whichever of `ProductEvent` / `ActorEvent` / `MachineEvent` / `EconomyEvent` / `TileEvent` (it has a
   place) / `PricedEvent` (it has a price) describe it, with a
   `counterName` and a `levelId`.
2. **Publish from the owner, at the moment of change.** Publish from the system that owns the
   behaviour, at the moment the state actually changes — not where the change was requested. A
   handover is reported when the payload moves, not when the interaction is asked for; a verdict is
   reported on the frame it is reached, not in a disposition step that retries.
3. **Publish exactly once per occurrence.** Where two actors tick the same event (interactions),
   only the initiator reports. Where a step is retried until it succeeds, publish on the transition.
4. **Generalise instead of twinning.** Prefer one event carrying a discriminator over an
   actor-specific twin — `ProductPickedUpEvent` carries the picker's `workerRole` rather than there
   being one event per role.
5. **List its counter in `EventCounters.all`** (`core.encounters`), with each breakdown it writes.
   The editor offers conditions from this list. `EventCountersTest` fails if the list and the events
   disagree.

## Counters come for free

`EncounterEngine` knows nothing about individual event types. Each event names its own counters via
`counterName` and `counterKeys(scope)`. The default gives an all-levels and a per-level total;
override with the `counters(scope) { total(); breakdown("dimension", value) }` builder in
`CounterKeys.kt` to add breakdown keys in the `<counterName>.<scope>.<dimension>.<value>` shape that
`Condition.CounterAtLeast` reads — `breakdown` takes a raw string or an enum (auto-lower-cased).
`CounterKeys` is the one place a key string is assembled, so the writing event and the reading
`Condition` cannot drift. A new event therefore accumulates statistics the moment it is published.

`counterName` values are persisted in `encounters.json`. Treat them like JSON field names and do not
rename them casually.

In `EventCounters`, give each breakdown dimension a type: `Values` for a closed list, `Ids` for the ids
of a `CounterCatalog`, `Text` for anything else. `Ids` lets the editor validate a condition and
follow a rename. A new catalog also needs cases in the editor; the compiler names them. The
parameters of an event must have a sample in `EventCountersTest.samples`.

## What is deliberately not published

Continuous motion. A product advancing one belt tile or a worker crossing one tile emits nothing.
State transitions do — entering and leaving a belt, being blocked, falling, standing up, changing
hands, being shipped.
