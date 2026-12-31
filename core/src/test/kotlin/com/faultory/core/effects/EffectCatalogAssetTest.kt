package com.faultory.core.effects

import com.faultory.core.TestAssets
import com.faultory.core.assets.AssetPaths
import com.faultory.core.config.FaultoryJson
import com.faultory.core.encounters.EventCounters
import com.faultory.core.encounters.ProductQuality
import com.faultory.core.encounters.ProductShippedEvent
import com.faultory.core.scenery.SceneryColor
import com.faultory.core.shop.TileCoordinate
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class EffectCatalogAssetTest {
    private val catalog = FaultoryJson.instance.decodeFromString<EffectCatalog>(
        TestAssets.root.resolve(AssetPaths.effectCatalog).readText()
    )

    @Test
    fun `every event starts an effect that exists, and every effect has an event`() {
        val ids = catalog.effects.map { it.id }
        assertEquals(ids.distinct(), ids)
        assertEquals(ids.toSet(), catalog.eventEffects.map { it.effect }.toSet())
        catalog.eventEffects.forEach { assertNotNull(EventCounters.find(it.counterName), it.counterName) }
    }

    @Test
    fun `every colour can be read`() {
        val colors = catalog.effects.flatMap { effect ->
            listOfNotNull(effect.flash?.color, effect.cashText?.gainColor, effect.cashText?.lossColor) +
                effect.burst?.colors.orEmpty()
        }
        assertTrue(colors.isNotEmpty())
        colors.forEach { assertNotNull(SceneryColor.parseOrNull(it), it) }
    }

    @Test
    fun `a good product shows its price and a faulty one does not`() {
        fun effectsOf(quality: ProductQuality) =
            catalog.effectsOf(ProductShippedEvent("p", "wheel", quality, TileCoordinate(1, 1), 5, levelId = null))

        assertTrue(effectsOf(ProductQuality.GOOD).single().cashText != null)
        assertTrue(effectsOf(ProductQuality.FAULTY).single().cashText == null)
        assertTrue(effectsOf(ProductQuality.SABOTAGED).single().cashText == null)
    }
}
