package com.faultory.core.shop

import com.faultory.core.content.MachineSpec
import com.faultory.core.content.MachineType
import com.faultory.core.content.Manuality
import com.faultory.core.content.WorkerRole

/** Who does the work on a floor: hired people against machines that produce by themselves. */
data class RunStaffing(val workers: Int = 0, val automaticProducers: Int = 0) {
    companion object {
        /** Cleaners arrive by themselves and do not count; QA gates are automatic from the start. */
        fun of(placements: List<PlacedShopObject>, machineSpecsById: Map<String, MachineSpec>) = RunStaffing(
            workers = placements.count {
                it is PlacedShopObject.Worker && !it.isSpawned && it.workerRole != WorkerRole.CLEANER
            },
            automaticProducers = placements.count {
                val spec = if (it is PlacedShopObject.Machine) machineSpecsById[it.catalogId] else null
                spec?.type == MachineType.PRODUCER && spec.manuality == Manuality.AUTOMATIC
            }
        )
    }
}
