package com.faultory.core.shop.systems

import com.faultory.core.shop.PendingVisitor
import com.faultory.core.shop.VisitorState
import com.faultory.core.shop.VisitorsSnapshot

/**
 * Owns the [VisitorsSnapshot] slice of the save. It holds no rules and publishes nothing:
 * [WaveSystem] fills it and [VisitorSystem] moves its visitors on.
 */
internal class VisitorRoster(saved: VisitorsSnapshot = VisitorsSnapshot()) {
    private val announcedWaveIds = LinkedHashSet(saved.announcedWaveIds)
    private val startedWaveIds = LinkedHashSet(saved.startedWaveIds)
    private val pending = saved.arrivals.toMutableList()
    private val rows = saved.visitors.associateByTo(LinkedHashMap()) { it.workerId }

    val arrivals: List<PendingVisitor> get() = pending
    val visitors: Collection<VisitorState> get() = rows.values

    /** False when the wave was announced before. */
    fun announce(waveId: String): Boolean = announcedWaveIds.add(waveId)

    /** False when the wave was started before. */
    fun start(waveId: String): Boolean = startedWaveIds.add(waveId)

    /** Whether the wave is announced and has not started. */
    fun isAwaited(waveId: String): Boolean = waveId in announcedWaveIds && waveId !in startedWaveIds

    fun expect(visitors: List<PendingVisitor>) {
        pending += visitors
    }

    /** Takes out the arrivals that [admit] is done with. */
    fun admitArrivals(admit: (PendingVisitor) -> Boolean) {
        pending.removeAll(admit)
    }

    /** Adds or replaces the row of this visitor. */
    fun put(visitor: VisitorState) {
        rows[visitor.workerId] = visitor
    }

    fun remove(workerId: String) {
        rows.remove(workerId)
    }

    fun snapshot(): VisitorsSnapshot = VisitorsSnapshot(
        announcedWaveIds = announcedWaveIds.toList(),
        startedWaveIds = startedWaveIds.toList(),
        arrivals = pending.toList(),
        visitors = rows.values.toList()
    )
}
