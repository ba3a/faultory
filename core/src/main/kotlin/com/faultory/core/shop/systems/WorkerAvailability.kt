package com.faultory.core.shop.systems

import com.faultory.core.content.MachineType
import com.faultory.core.content.WorkerRole
import com.faultory.core.shop.PlacedShopObject

/**
 * Who of the units on the floor can be given something to do or to hold. Every system that picks a
 * worker for a product or a visit asks here, so that all of them leave the same workers alone.
 */
internal class WorkerAvailability<A>(private val access: A, private val absentWorkers: AbsentWorkers)
    where A : ShopWorld, A : PlacedObjectReads {

    /** Hired, and not on the way out with an agent. */
    fun isPresent(worker: PlacedShopObject.Worker): Boolean =
        !worker.isSpawned && worker.workerRole != WorkerRole.CLEANER && worker.id !in absentWorkers

    /** Whether [worker] can leave their place to put a product to use: whoever has a counter item stays at it. */
    fun canTakeProducts(worker: PlacedShopObject.Worker): Boolean =
        isPresent(worker) && !access.operatesFixture(worker)
}

/** Whether the job of [worker] is at a counter item, which needs them to stay. */
internal fun <A> A.operatesFixture(worker: PlacedShopObject.Worker): Boolean
    where A : ShopWorld, A : PlacedObjectReads {
    val machine = worker.assignedMachineId?.let(::findObjectById) ?: return false
    return machineSpecsById[machine.catalogId]?.type == MachineType.FIXTURE
}
