package com.faultory.core.controls

import com.badlogic.gdx.Input
import com.faultory.core.i18n.useShippedTexts
import com.faultory.core.save.InMemoryPlayerPreferencesRepository
import com.faultory.core.save.PlayerPreferences
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KeyBindingsTest {
    private val preferences = InMemoryPlayerPreferencesRepository()
    private val keys = KeyBindings(preferences)

    @BeforeTest
    fun setUp() = useShippedTexts()

    private fun assertDefaults(bindings: KeyBindings) =
        ControlAction.entries.forEach { assertEquals(it.defaultKey, bindings.keyOf(it), it.name) }

    @Test
    fun `a new key replaces the old one and survives a restart`() {
        assertTrue(keys.bind(ControlAction.PAN_UP, Input.Keys.Z))

        val restarted = KeyBindings(preferences)
        assertEquals(ControlAction.PAN_UP, restarted.actionOf(Input.Keys.Z))
        assertNull(restarted.actionOf(Input.Keys.W))
    }

    @Test
    fun `a taken key trades places, so every action keeps a key of its own`() {
        keys.bind(ControlAction.PAN_UP, Input.Keys.SPACE)

        assertEquals(Input.Keys.SPACE, keys.keyOf(ControlAction.PAN_UP))
        assertEquals(Input.Keys.W, keys.keyOf(ControlAction.PAUSE))
        assertEquals(ControlAction.entries.size, ControlAction.entries.map(keys::keyOf).toSet().size)
    }

    @Test
    fun `the same key again changes nothing`() {
        assertTrue(keys.bind(ControlAction.PAUSE, Input.Keys.SPACE))

        assertDefaults(keys)
    }

    @Test
    fun `a key the game keeps is refused`() {
        for (key in listOf(Input.Keys.ESCAPE, Input.Keys.ENTER, Input.Keys.UP, Input.Keys.F9, Input.Keys.UNKNOWN)) {
            assertFalse(keys.bind(ControlAction.PAUSE, key), Input.Keys.toString(key))
        }
        assertDefaults(keys)
    }

    @Test
    fun `reset gives the defaults and stores nothing`() {
        keys.bind(ControlAction.PAN_UP, Input.Keys.Z)
        keys.reset()

        assertDefaults(keys)
        assertEquals(emptyMap(), preferences.load().keys)
    }

    @Test
    fun `unusable stored keys give defaults`() {
        fun stored(vararg keys: Pair<String, Int>) =
            KeyBindings(InMemoryPlayerPreferencesRepository(PlayerPreferences(keys = mapOf(*keys))))

        assertDefaults(stored("noSuchAction" to Input.Keys.P))
        assertDefaults(stored(ControlAction.PAUSE.id to Input.Keys.ESCAPE))
        assertDefaults(stored(ControlAction.PAUSE.id to -5))
        assertDefaults(stored(ControlAction.PAUSE.id to Input.Keys.W))
    }

    @Test
    fun `a key is named as the player's layout prints it`() {
        val azerty = KeyBindings(preferences) { if (it == Input.Keys.W) "Z" else null }

        assertEquals("Z", azerty.nameOf(ControlAction.PAN_UP))
        assertEquals("S", azerty.nameOf(ControlAction.PAN_DOWN))
        assertEquals("Space", azerty.nameOf(ControlAction.PAUSE))
    }
}
