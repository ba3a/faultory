package com.faultory.core.content

import com.faultory.core.encounters.Condition

internal fun counterItem(id: String, unlockCondition: Condition = Condition.Always) = MachineSpec(
    id = id,
    level = 1,
    type = MachineType.FIXTURE,
    manuality = Manuality.AUTOMATIC,
    skin = id,
    installCost = 15,
    operationDurationSeconds = 1f,
    unlockCondition = unlockCondition,
    fixtureProfile = FixtureProfile.Area(radiusTiles = 3)
)
