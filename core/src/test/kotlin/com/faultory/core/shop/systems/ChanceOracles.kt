package com.faultory.core.shop.systems

/** An oracle that rolls with [roll] and picks with [pick], the first by default. */
fun chanceOracle(pick: (Int) -> Int = { 0 }, roll: (ChanceKind, Float) -> Boolean): ChanceOracle =
    object : ChanceOracle {
        override fun roll(kind: ChanceKind, probability: Float): Boolean = roll(kind, probability)
        override fun pick(kind: ChanceKind, count: Int): Int = pick(count)
    }
