package com.faultory.core.graphics

import kotlin.math.hypot

/** Measures how far each entity has moved on screen, for clips that play by distance. */
class Odometer {
    private class Reading(var x: Float, var y: Float, var distance: Float = 0f)

    private val readingsById = mutableMapOf<String, Reading>()
    private val touchedIds = mutableSetOf<String>()

    /** Moves [id] to ([x], [y]) and answers the distance it has covered in all. */
    fun moveTo(id: String, x: Float, y: Float): Float {
        touchedIds += id
        val reading = readingsById.getOrPut(id) { Reading(x, y) }
        reading.distance += hypot(x - reading.x, y - reading.y)
        reading.x = x
        reading.y = y
        return reading.distance
    }

    /** Forgets everything that has not moved or stood since the previous call. */
    fun endFrame() {
        readingsById.keys.retainAll(touchedIds)
        touchedIds.clear()
    }
}
