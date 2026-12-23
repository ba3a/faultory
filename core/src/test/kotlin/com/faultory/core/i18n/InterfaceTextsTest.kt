package com.faultory.core.i18n

import com.faultory.core.assets.AssetPaths
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class InterfaceTextsTest {
    private val files = mutableMapOf(
        AssetPaths.locales to """{"fallback":"en-US","languages":[
            {"tag":"en-US","displayName":"English"},{"tag":"de","displayName":"Deutsch"}]}""",
        "i18n/ui/en-US.json" to """{"hud.pause":"Pause","hud.resume":"Resume","upgrade.cost":"Cost {0}"}""",
        "i18n/ui/de.json" to """{"hud.pause":"Halt","hud.resume":""}"""
    )
    private val german = Locale.forLanguageTag("de")

    @AfterTest
    fun restoreShippedLocales() = useShippedTexts()

    @Test
    fun `a missing or empty text shows the fallback, then the key`() {
        val texts = load()

        assertEquals("Halt", texts.resolve(UiMessageKey.HUD_PAUSE, german))
        assertEquals("Resume", texts.resolve(UiMessageKey.HUD_RESUME, german))
        assertEquals("Cost {0}", texts.resolve(UiMessageKey.UPGRADE_COST, german))
        assertEquals("bank.new", texts.resolve(UiMessageKey.BANK_NEW, german))
    }

    @Test
    fun `a missing text is logged once`() {
        val log = captureErrors {
            val texts = load()
            repeat(2) {
                texts.resolve(UiMessageKey.BANK_NEW, german)
                texts.invalidateCache()
            }
        }

        assertEquals(1, log.lines().count { "bank.new" in it }, log)
    }

    @Test
    fun `a language of the list joins the cycle and a broken file of it falls back`() {
        files["i18n/ui/de.json"] = "{"
        val log = captureErrors {
            val texts = load()

            assertEquals("Pause", texts.resolve(UiMessageKey.HUD_PAUSE, german))
        }

        assertEquals(german, SupportedLocale.next(SupportedLocale.fallback))
        assertContains(log, "i18n/ui/de.json")
    }

    @Test
    fun `a missing or broken startup file stops with its name`() {
        val broken = listOf(
            AssetPaths.locales to null,
            AssetPaths.locales to "[",
            AssetPaths.locales to """{"fallback":"fr","languages":[{"tag":"en-US","displayName":"English"}]}""",
            AssetPaths.locales to """{"fallback":"en-us","languages":[{"tag":"en-us","displayName":"English"}]}""",
            "i18n/ui/en-US.json" to null,
            "i18n/ui/en-US.json" to """{"hud.pause":1}"""
        )

        broken.forEach { (path, content) ->
            val good = files.getValue(path)
            if (content == null) files.remove(path) else files[path] = content
            val failure = assertFailsWith<IllegalStateException>("$path: $content") { load() }
            assertContains(failure.message.orEmpty(), path)
            files[path] = good
        }
    }

    private fun load(): InterfaceTexts {
        SupportedLocale.load(files::get)
        return InterfaceTexts(files::get)
    }

    private fun captureErrors(block: () -> Unit): String {
        val original = System.err
        val captured = ByteArrayOutputStream()
        System.setErr(PrintStream(captured, true))
        try {
            block()
        } finally {
            System.setErr(original)
        }
        return captured.toString()
    }
}
