package com.faultory.core.content

/** An authored value whose numbers the editor and the balance tools check, each by its field name. */
interface TunedNumbers {
    /** Each one must be positive. */
    val numbers: Map<String, Number>

    /** Each one must be from 0 to 1. */
    val shares: Map<String, Float> get() = emptyMap()
}

fun TunedNumbers.numbersNotPositive(): Map<String, Number> = numbers.filterValues { it.toDouble() <= 0.0 }

fun TunedNumbers.sharesOutOfRange(): Map<String, Float> = shares.filterValues { it !in 0f..1f }
