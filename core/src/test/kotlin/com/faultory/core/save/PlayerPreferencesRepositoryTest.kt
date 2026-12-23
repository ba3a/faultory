package com.faultory.core.save

import com.badlogic.gdx.files.FileHandle
import com.faultory.core.capture.defaultPreferencesFor
import com.faultory.core.config.CaptureSettings
import com.faultory.core.i18n.SupportedLocale
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals

class PlayerPreferencesRepositoryTest {
    private val file = Files.createTempDirectory("preferences").resolve("preferences.json").toFile()

    private fun repository(defaults: PlayerPreferences = PlayerPreferences()) =
        LocalPlayerPreferencesRepository(handleFactory = { FileHandle(file) }, defaults = defaults)

    @Test
    fun `update preserves every field it does not change`() {
        val stored = PlayerPreferences(localeTag = "ru", hintsEnabled = false)
        repository().update { stored }

        repository().update { it.copy(localeTag = "en-US") }
        assertEquals(stored.copy(localeTag = "en-US"), repository().load())

        repository().update { it.copy(hintsEnabled = true) }
        assertEquals(PlayerPreferences(localeTag = "en-US", hintsEnabled = true), repository().load())
    }

    @Test
    fun `changing the language keeps hints off`() {
        repository().update { it.copy(hintsEnabled = false) }

        repository().rememberLocale(SupportedLocale.russian)

        assertEquals(SupportedLocale.russian.toLanguageTag(), repository().load().localeTag)
        assertEquals(false, repository().load().hintsEnabled)
    }

    @Test
    fun `hints are on by default and off by default in an active capture run`() {
        fun defaultsFor(tier: String?) = defaultPreferencesFor(
            CaptureSettings.fromProperties { key -> tier.takeIf { key == CaptureSettings.TIER_PROPERTY } }
        )

        assertEquals(true, repository(defaultsFor(null)).load().hintsEnabled)
        val capture = repository(defaultsFor("DEVELOPER"))
        assertEquals(false, capture.load().hintsEnabled)
        capture.rememberLocale(SupportedLocale.fallback)
        assertEquals(false, capture.load().hintsEnabled)
    }
}
