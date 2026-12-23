package com.faultory.core.factorymap

/** Something that moves on the map; [x] and [y] are its centre tile position in world tiles. */
sealed interface MapMover {
    val x: Float
    val y: Float
}

private fun MapMover.isBehind(other: MapMover): Boolean = y > other.y || (y == other.y && x < other.x)

/** Far to near, in place and without allocating; near to linear on a list that barely changed. */
internal fun <T : MapMover> MutableList<T>.sortFarToNear() {
    for (index in 1 until size) {
        val item = this[index]
        var slot = index
        while (slot > 0 && item.isBehind(this[slot - 1])) {
            this[slot] = this[slot - 1]
            slot--
        }
        this[slot] = item
    }
}

/** Refills [into] with two far to near lists as one. */
internal fun mergeFarToNear(first: List<MapMover>, second: List<MapMover>, into: MutableList<MapMover>) {
    into.clear()
    var a = 0
    var b = 0
    while (a < first.size || b < second.size) {
        val takeSecond = a == first.size || b < second.size && second[b].isBehind(first[a])
        into.add(if (takeSecond) second[b++] else first[a++])
    }
}
