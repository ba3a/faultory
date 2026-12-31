package com.faultory.core.shop.systems

import com.faultory.core.content.FixtureProfile
import com.faultory.core.encounters.ShopFloorEvents
import com.faultory.core.encounters.WorkerSoberEvent
import com.faultory.core.shop.PlacedShopObject

/** Sobers tipsy workers up with time, and faster beside a coffee machine. */
internal class TipsySystem(
    private val access: FixtureReads,
    private val tipsyWorkers: TipsyWorkers,
    private val events: ShopFloorEvents = ShopFloorEvents()
) : SimulationSystem {
    override val phase = SimulationPhase.VISITORS

    override fun step(context: SystemContext) {
        for (tipsy in tipsyWorkers.all.toList()) {
            val worker = access.findObjectById(tipsy.workerId) as? PlacedShopObject.Worker
            if (worker == null) {
                tipsyWorkers.remove(tipsy.workerId)
                continue
            }
            val remaining = minOf(tipsy.remainingSeconds - context.deltaSeconds, longestAt(worker))
            if (remaining > 0f) {
                tipsyWorkers.put(tipsy.copy(remainingSeconds = remaining))
            } else {
                tipsyWorkers.remove(worker.id)
                events.publish { WorkerSoberEvent(objectId = worker.id, tile = worker.position, levelId = it) }
            }
        }
    }

    /** How long anyone can stay tipsy where [worker] is. */
    private fun longestAt(worker: PlacedShopObject.Worker): Float =
        access.fixtures<FixtureProfile.CoffeeMachine>()
            .filter { (machine, coffee) -> access.distanceBetween(machine, worker.position) <= coffee.radiusTiles }
            .minOfOrNull { (_, coffee) -> coffee.tipsySeconds }
            ?: Float.MAX_VALUE
}
