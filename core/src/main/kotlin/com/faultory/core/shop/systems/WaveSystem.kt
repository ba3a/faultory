package com.faultory.core.shop.systems

import com.badlogic.gdx.Gdx
import com.faultory.core.content.LevelWave
import com.faultory.core.content.WaveContent
import com.faultory.core.content.WorkerProfile
import com.faultory.core.content.WorkerRole
import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.encounters.VisitorEnteredEvent
import com.faultory.core.encounters.WaveAnnouncedEvent
import com.faultory.core.encounters.WaveStartedEvent
import com.faultory.core.shop.PendingVisitor
import com.faultory.core.shop.PlacedShopObject
import com.faultory.core.shop.PlacedShopObjectKind
import com.faultory.core.shop.VisitorState

/**
 * Announces and starts the waves of [schedule], and lets their visitors in one by one at the doors. An
 * update that a wave brings goes to [MachineUpdateSystem].
 */
internal class WaveSystem(
    private val access: WaveAccess,
    private val roster: VisitorRoster,
    private val schedule: WaveSchedule,
    private val doorKeeper: DoorKeeper,
    private val updates: MachineUpdates,
    private val events: ShopFloorEvents = ShopFloorEvents()
) : SimulationSystem {
    override val phase = SimulationPhase.VISITORS

    override fun step(context: SystemContext) {
        if (!context.isShiftStarted) return
        schedule.advance(context.deltaSeconds)
        for (wave in schedule.waves) {
            if (schedule.elapsedSeconds >= wave.startSeconds - wave.warningSeconds) announce(wave)
            if (schedule.elapsedSeconds >= wave.startSeconds) start(wave)
        }
        roster.admitArrivals { admit(it, context.workerProfilesById) }
    }

    private fun announce(wave: LevelWave) {
        if (!roster.announce(wave.id)) return
        events.publish { WaveAnnouncedEvent(waveId = wave.id, levelId = it) }
    }

    private fun start(wave: LevelWave) {
        if (!roster.start(wave.id)) return
        when (val content = wave.content) {
            is WaveContent.Visitors -> roster.expect(
                content.groups.flatMap { group ->
                    List(group.count.coerceAtLeast(0)) { PendingVisitor(wave.id, group.kindId, group.doorId) }
                }
            )
            is WaveContent.MachineUpdate -> updates.order(wave.id, content)
        }
        events.publish { WaveStartedEvent(waveId = wave.id, levelId = it) }
    }

    /** True when [arrival] need not wait any longer: it is on the floor, or its content is broken. */
    private fun admit(arrival: PendingVisitor, workerProfilesById: Map<String, WorkerProfile>): Boolean {
        val definition = schedule.visitorsById[arrival.kindId]
        val profile = definition?.let { workerProfilesById[it.workerId] }
        val door = access.grid.doors.firstOrNull { it.id == arrival.doorId }
        if (profile == null || door == null) {
            Gdx.app?.error(LOG_TAG, "Wave '${arrival.waveId}' cannot bring '${arrival.kindId}' to '${arrival.doorId}'.")
            return true
        }
        if (access.isOccupied(door.tile)) {
            doorKeeper.clear(door.tile, workerProfilesById)
            return false
        }

        val workerId = access.createObjectId(PlacedShopObjectKind.WORKER)
        access.addPlacedObject(
            PlacedShopObject.Worker(
                id = workerId,
                catalogId = profile.id,
                position = door.tile,
                orientation = door.side.opposite(),
                workerRole = WorkerRole.VISITOR,
                isSpawned = true
            )
        )
        roster.put(
            VisitorState(
                workerId = workerId,
                kindId = arrival.kindId,
                waveId = arrival.waveId,
                doorId = door.id,
                remainingSeconds = definition.visitSeconds
            )
        )
        events.publish {
            VisitorEnteredEvent(objectId = workerId, kindId = arrival.kindId, tile = door.tile, levelId = it)
        }
        return true
    }

    private companion object {
        const val LOG_TAG = "WaveSystem"
    }
}
