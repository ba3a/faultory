package com.faultory.core.capture

import com.faultory.core.shop.systems.ChanceKind
import com.faultory.core.shop.systems.ChanceOracle
import com.faultory.core.shop.systems.CleanerSpawnGate

/**
 * Routes the cleaner spawn roll through capture mode's [ChanceOracle] instead of the real
 * condition-gated gate. A tainted run starts from an isolated, usually-empty save, and many levels
 * admit no cleaner at all, so the level's condition would make a spawn nearly un-forceable;
 * capture mode's whole point is that the operator decides instead.
 */
class CaptureCleanerSpawnGate(
    private val chanceOracle: ChanceOracle,
    private val levelIdProvider: () -> String?
) : CleanerSpawnGate {
    override fun shouldSpawn(spawnChance: Float): Boolean = chanceOracle.roll(ChanceKind.CLEANER_SPAWN, spawnChance)
    override fun levelId(): String? = levelIdProvider()
}
