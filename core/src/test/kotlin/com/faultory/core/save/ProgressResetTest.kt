package com.faultory.core.save

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ProgressResetTest {
    @Test
    fun `a reset forgets saves, tutorial and map`() {
        val saves = InMemorySaveRepository()
        listOf("a", "b").forEach { saves.save(GameSave.forLevel(it, "shop", emptyList(), emptyList())) }
        val tutorial = InMemoryTutorialProgressRepository(TutorialProgress(usedUnitIds = setOf("press")))
        val map = InMemoryMapProgressRepository(MapProgress(visitNumber = 7, seen = MapSeenState()))

        ProgressReset(saves, tutorial, map).run(listOf("a", "b", "never-played"))

        assertNull(saves.load("a"))
        assertNull(saves.load("b"))
        assertEquals(TutorialProgress(), tutorial.load())
        assertEquals(MapProgress(), map.load())
    }
}
