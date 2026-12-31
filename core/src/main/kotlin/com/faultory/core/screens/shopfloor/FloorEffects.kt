package com.faultory.core.screens.shopfloor

import com.faultory.core.config.GameConfig
import com.faultory.core.effects.EffectCatalog
import com.faultory.core.effects.EffectSpec
import com.faultory.core.encounters.GameEvent
import com.faultory.core.encounters.PricedEvent
import com.faultory.core.motion.progressOf
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** One effect at work. ([x], [y]) is its middle in the world, and [number] tells it from its twins. */
class LiveEffect(
    val spec: EffectSpec,
    val x: Float,
    val y: Float,
    val number: Int,
    val unitId: String?,
    val cashChange: Int
) {
    var elapsed: Float = 0f
        internal set

    val isOver: Boolean get() = elapsed >= spec.totalSeconds

    /** Of the art, or of the shapes that stand in for it. */
    val progress: Float get() = progressOf(elapsed, spec.seconds)

    val cashTextProgress: Float get() = progressOf(elapsed, spec.cashText?.seconds ?: 0f)

    /** Two hops, the second one lower. */
    val lift: Float
        get() {
            val bounce = spec.bounce ?: return 0f
            val progress = progressOf(elapsed, bounce.seconds)
            return bounce.height * abs(sin(HOPS * PI.toFloat() * progress)) * (1f - progress)
        }

    private companion object {
        const val HOPS = 2
    }
}

/** The effects that the floor shows now. They only follow what happens: nothing depends on them. */
class FloorEffects(
    private val catalog: EffectCatalog,
    private val placeOf: (GameEvent) -> RenderPosition?
) {
    private val live = ArrayList<LiveEffect>()
    private var started = 0

    val active: List<LiveEffect> get() = live

    fun happened(event: GameEvent) {
        val specs = catalog.effectsOf(event)
        if (specs.isEmpty()) return
        val place = placeOf(event) ?: return
        val half = GameConfig.tileSize / 2f
        for (spec in specs) {
            live += LiveEffect(
                spec = spec,
                x = place.worldX + half,
                y = place.worldY + half,
                number = started++,
                unitId = event.unitId,
                cashChange = (event as? PricedEvent)?.cashChange ?: 0
            )
        }
    }

    fun update(deltaSeconds: Float) {
        live.forEach { it.elapsed += deltaSeconds }
        live.removeAll { it.isOver }
    }

    /** How far above its place a unit is drawn. */
    fun liftOf(unitId: String): Float = live.maxOfOrNull { if (it.unitId == unitId) it.lift else 0f } ?: 0f
}
