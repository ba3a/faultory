package com.faultory.core.theme

import com.badlogic.gdx.graphics.Color
import com.faultory.core.TestAssets
import com.faultory.core.assets.AssetPaths
import com.faultory.core.config.FaultoryJson
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.io.path.readText
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals

/** The theme's defaults are the colours and the font the game had before it read them from a file. */
class UiThemeDefaultsTest {
    private val colors = ThemeColors()
    private val spelledOut = Json { encodeDefaults = true }

    @Test
    fun `every default is drawn as the old value was`() {
        val colours = leaves(spelledOut.encodeToJsonElement(UiTheme.serializer(), themeWithAllDefaults()))
            .filterKeys { path -> colorless.none { path.startsWith(it) } }

        assertEquals(expected.keys, colours.keys)
        for ((path, old) in expected) {
            assertEquals(old.pixel, old.drawnFrom(colours.getValue(path)), "$path = ${colours.getValue(path)}")
        }
    }

    @Test
    fun `the default font is the old one`() {
        assertEquals(UiTheme.Font(file = "fonts/ui.ttf", size = 16, largeSize = 32), UiTheme().font)
    }

    @Test
    fun `the shipped theme names no interface art`() {
        val theme = readUiTheme({ TestAssets.root.resolve(it).readText() })

        assertEquals(emptyList(), UiSlot.entries.mapNotNull { it.skin(theme.art) })
    }

    @Test
    fun `the shipped file spells out the defaults`() {
        val text = TestAssets.root.resolve(AssetPaths.uiTheme).readText()

        val shipped = FaultoryJson.instance.parseToJsonElement(text)

        val defaults = spelledOut.encodeToJsonElement(UiTheme.serializer(), themeWithAllDefaults())

        assertEquals(leaves(defaults), leaves(shipped))
    }

    private fun themeWithAllDefaults() = UiTheme()

    private fun leaves(element: JsonElement, path: String = ""): Map<String, String> {
        val children = when (element) {
            is JsonObject -> element.entries.map { it.key to it.value }
            is JsonArray -> element.mapIndexed { index, value -> index.toString() to value }
            else -> return mapOf(path to element.jsonPrimitive.content)
        }
        return children.fold(emptyMap()) { all, (name, value) ->
            all + leaves(value, if (path.isEmpty()) name else "$path.$name")
        }
    }

    /** What reaches the screen: a draw colour is truncated to 8 bits, a screen clear is rounded. */
    private class Old(val pixel: List<Int>, val drawnFrom: (String) -> List<Int>)

    private fun drawn(red: Float, green: Float, blue: Float, alpha: Float = 1f) =
        Old(truncated(Color(red, green, blue, alpha))) { truncated(colors[it]) }

    private fun packed(rgba: Int) = Old(truncated(Color(rgba))) { truncated(colors[it]) }

    private fun cleared(red: Float, green: Float, blue: Float) =
        Old(rounded(Color(red, green, blue, 1f))) { rounded(colors[it]) }

    private fun truncated(color: Color): List<Int> = color.toIntBits().let { bits ->
        List(CHANNELS) { bits ushr it * Byte.SIZE_BITS and 0xFF }
    }

    private fun rounded(color: Color): List<Int> =
        listOf(color.r, color.g, color.b, color.a).map { (it * 255f).roundToInt() }

    private val expected: Map<String, Old> = mapOf(
        "boot.clear" to cleared(0.04f, 0.05f, 0.07f),
        "boot.progressBackground" to drawn(0.14f, 0.17f, 0.20f),
        "boot.progressFill" to drawn(0.32f, 0.66f, 0.70f),
        "boot.progressBorder" to drawn(0.55f, 0.60f, 0.64f),
        "boot.curtain" to packed(0x0A0D12FF),
        "floor.clear" to cleared(0.06f, 0.07f, 0.09f),
        "floor.beltFill" to drawn(0.20f, 0.33f, 0.42f),
        "floor.beltOutline" to drawn(0.37f, 0.54f, 0.67f),
        "floor.gridLine" to drawn(0.18f, 0.22f, 0.26f),
        "floor.wetTile" to drawn(0.30f, 0.65f, 0.85f, 0.55f),
        "floor.assignmentGlow" to drawn(0.55f, 0.66f, 0.56f),
        "floor.assignmentHover" to drawn(0.98f, 0.88f, 0.61f),
        "floor.previewValid" to drawn(0.24f, 0.69f, 0.50f, 0.60f),
        "floor.previewInvalid" to drawn(0.78f, 0.29f, 0.25f, 0.55f),
        "floor.previewInvalidBorder" to drawn(0.97f, 0.57f, 0.50f),
        "floor.orientationWorker" to drawn(0.97f, 0.98f, 0.99f),
        "floor.orientationMachine" to drawn(0.15f, 0.16f, 0.18f),
        "floor.recipeInput" to drawn(0.55f, 0.78f, 0.92f),
        "floor.recipeOutput" to drawn(0.96f, 0.82f, 0.34f),
        "floor.failureBlink" to drawn(0.97f, 0.28f, 0.24f),
        "floor.door" to packed(0x6B4F35FF),
        "floor.doorFrame" to packed(0xC9A877FF.toInt()),
        "floor.doorLight" to packed(0xFFC247B2.toInt()),
        "floor.tipsy" to packed(0xB86BE0FF.toInt()),
        "accents.highlight" to drawn(0.99f, 0.90f, 0.62f),
        "accents.highlightText" to drawn(1.00f, 0.94f, 0.71f),
        "accents.secondaryText" to drawn(0.76f, 0.80f, 0.84f),
        "machines.fillUnknown" to drawn(0.29f, 0.31f, 0.34f),
        "machines.fillHumanProducer" to drawn(0.74f, 0.45f, 0.24f),
        "machines.fillAutomaticProducer" to drawn(0.80f, 0.64f, 0.22f),
        "machines.fillHumanQa" to drawn(0.29f, 0.49f, 0.68f),
        "machines.fillSecurityCamera" to drawn(0.42f, 0.30f, 0.55f),
        "machines.fillFixture" to packed(0x5E8C4AFF),
        "machines.fillOther" to drawn(0.20f, 0.62f, 0.64f),
        "machines.outlineUnknown" to drawn(0.58f, 0.62f, 0.66f),
        "machines.outlineProducer" to drawn(0.98f, 0.79f, 0.40f),
        "machines.outlineSecurityCamera" to drawn(0.78f, 0.62f, 0.95f),
        "machines.outlineFixture" to packed(0xB5E09AFF.toInt()),
        "machines.outlineOther" to drawn(0.67f, 0.87f, 0.90f),
        "machines.broken" to packed(0xF0562BFF.toInt()),
        "machines.repair" to packed(0x8FE388FF.toInt()),
        "machines.updateText" to packed(0x8CC6EAFF.toInt()),
        "workers.fillProducerOperator" to drawn(0.86f, 0.56f, 0.30f),
        "workers.fillQa" to drawn(0.22f, 0.69f, 0.82f),
        "workers.fillSecurity" to drawn(0.42f, 0.30f, 0.55f),
        "workers.fillCleaner" to drawn(0.35f, 0.78f, 0.62f),
        "workers.fillVisitor" to packed(0xD86BA8FF.toInt()),
        "workers.fillUnknown" to drawn(0.66f, 0.69f, 0.73f),
        "workers.costume" to packed(0x9FB4C4FF.toInt()),
        "workers.costumeDetail" to packed(0xF2C14EFF.toInt()),
        "workers.tool" to packed(0xC9B799FF.toInt()),
        "workers.outline" to drawn(0.89f, 0.95f, 0.98f),
        "products.fill" to drawn(0.86f, 0.89f, 0.74f),
        "products.sabotaged" to drawn(0.90f, 0.24f, 0.28f),
        "products.defective" to drawn(0.83f, 0.46f, 0.20f),
        "products.outlineOnBelt" to drawn(0.97f, 0.97f, 0.86f),
        "products.outlineOnFloor" to drawn(0.91f, 0.94f, 0.97f),
        "scenery.wall" to packed(0x4A4F57FF.toInt()),
        "scenery.missingTerrain" to packed(0xFF00FFFF.toInt()),
        "map.clear" to cleared(0.06f, 0.07f, 0.09f),
        "map.belt" to drawn(0.22f, 0.24f, 0.27f),
        "map.beltEdge" to drawn(0.55f, 0.57f, 0.60f),
        "map.roofs.0" to drawn(0.72f, 0.31f, 0.24f),
        "map.roofs.1" to drawn(0.24f, 0.52f, 0.64f),
        "map.roofs.2" to drawn(0.46f, 0.58f, 0.28f),
        "map.roofs.3" to drawn(0.76f, 0.56f, 0.22f),
        "map.ridge" to drawn(1.00f, 1.00f, 1.00f, 0.22f),
        "map.wall" to drawn(0.79f, 0.72f, 0.60f),
        "map.door" to drawn(0.30f, 0.22f, 0.18f),
        "map.window" to drawn(0.45f, 0.72f, 0.86f),
        "map.unplaced" to drawn(0.33f, 0.38f, 0.46f),
        "map.brighten" to drawn(1.00f, 1.00f, 1.00f, 0.18f),
        "map.sign" to drawn(0.12f, 0.13f, 0.16f),
        "map.signMark" to drawn(0.96f, 0.93f, 0.84f),
        "map.progressSign" to drawn(0.95f, 0.66f, 0.18f),
        "accents.starEarned" to drawn(1.00f, 0.84f, 0.24f),
        "accents.starEmpty" to drawn(0.45f, 0.46f, 0.52f),
        "map.highlight" to drawn(1.00f, 0.98f, 0.90f),
        "map.recommended" to drawn(1.00f, 0.80f, 0.20f),
        "map.missingColor" to packed(0xFF00FFFF.toInt()),
        "map.panel" to drawn(0.11f, 0.13f, 0.17f, 0.96f),
        "map.panelBorder" to drawn(0.55f, 0.61f, 0.66f),
        "map.button" to drawn(0.20f, 0.46f, 0.52f),
        "map.buttonDisabled" to drawn(0.24f, 0.25f, 0.28f),
        "map.text" to drawn(0.94f, 0.95f, 0.96f),
        "map.mutedText" to drawn(0.72f, 0.76f, 0.82f),
        "map.disabledText" to drawn(0.52f, 0.54f, 0.58f),
        "map.hintText" to drawn(1.00f, 0.78f, 0.46f),
        "hud.band" to drawn(0.11f, 0.13f, 0.16f),
        "hud.meterTrack" to drawn(0.22f, 0.26f, 0.30f),
        "hud.meterPassing" to drawn(0.27f, 0.62f, 0.41f),
        "hud.meterFailing" to drawn(0.72f, 0.29f, 0.27f),
        "hud.meterThreshold" to drawn(0.98f, 0.88f, 0.61f),
        "hud.goalFill" to packed(0xD8A83AFF.toInt()),
        "hud.shiftFill" to packed(0x51A8B2FF),
        "hud.coin" to packed(0xFFD63DFF.toInt()),
        "hud.coinRim" to packed(0xA87A1EFF.toInt()),
        "hud.cashText" to packed(0xF2F4F7FF.toInt()),
        "hud.cashGainText" to packed(0x8FE388FF.toInt()),
        "hud.cashLossText" to packed(0xF48C8CFF.toInt()),
        "hud.button" to drawn(0.16f, 0.20f, 0.24f),
        "hud.buttonHovered" to drawn(0.24f, 0.31f, 0.37f),
        "hud.buttonStart" to drawn(0.19f, 0.43f, 0.29f),
        "hud.buttonPaused" to drawn(0.45f, 0.36f, 0.16f),
        "hud.buttonBorder" to drawn(0.55f, 0.61f, 0.66f),
        "hud.buttonBorderHovered" to drawn(0.98f, 0.88f, 0.61f),
        "hud.titleText" to drawn(0.95f, 0.96f, 0.97f),
        "hud.buttonText" to drawn(0.90f, 0.93f, 0.95f),
        "bank.band" to drawn(0.10f, 0.11f, 0.14f),
        "bank.badge" to drawn(0.96f, 0.84f, 0.48f),
        "bank.badgeText" to drawn(0.10f, 0.11f, 0.14f),
        "bank.card" to drawn(0.18f, 0.21f, 0.25f),
        "bank.cardHovered" to drawn(0.24f, 0.29f, 0.34f),
        "bank.cardSelected" to drawn(0.31f, 0.56f, 0.63f),
        "bank.cardBorder" to drawn(0.44f, 0.49f, 0.54f),
        "bank.workerStripe" to drawn(0.21f, 0.69f, 0.82f),
        "bank.machineStripe" to drawn(0.75f, 0.53f, 0.22f),
        "bank.counterItemStripe" to packed(0x5E8C4AFF),
        "bank.headerText" to drawn(0.93f, 0.95f, 0.97f),
        "bank.titleText" to drawn(0.95f, 0.96f, 0.97f),
        "bank.hintText" to drawn(0.74f, 0.79f, 0.84f),
        "bank.dimmedText" to drawn(0.45f, 0.48f, 0.52f),
        "itemCard.fill" to drawn(0.13f, 0.16f, 0.20f),
        "itemCard.border" to drawn(0.55f, 0.61f, 0.66f),
        "itemCard.bodyText" to drawn(0.92f, 0.95f, 0.97f),
        "itemCard.headingText" to drawn(0.21f, 0.69f, 0.82f),
        "itemCard.dimmedText" to drawn(0.52f, 0.56f, 0.60f),
        "itemCard.flavourText" to drawn(0.74f, 0.69f, 0.55f),
        "completion.overlay" to drawn(0.32f, 0.33f, 0.35f, 0.72f),
        "completion.background" to drawn(0.11f, 0.13f, 0.15f, 0.98f),
        "completion.border" to drawn(0.88f, 0.90f, 0.92f),
        "completion.headerPassed" to drawn(0.18f, 0.44f, 0.29f),
        "completion.headerFailed" to drawn(0.48f, 0.19f, 0.18f),
        "completion.button" to drawn(0.18f, 0.22f, 0.27f),
        "completion.buttonHovered" to drawn(0.27f, 0.34f, 0.40f),
        "completion.buttonBorder" to drawn(0.68f, 0.74f, 0.79f),
        "completion.titleText" to drawn(0.96f, 0.97f, 0.98f),
        "completion.bodyText" to drawn(0.80f, 0.84f, 0.88f),
        "completion.mixTitleText" to drawn(0.92f, 0.95f, 0.97f),
        "completion.buttonText" to drawn(0.93f, 0.95f, 0.97f),
        "completion.failureText" to drawn(0.96f, 0.56f, 0.52f),
        "upgrade.overlay" to drawn(0.05f, 0.06f, 0.08f, 0.72f),
        "upgrade.background" to drawn(0.11f, 0.13f, 0.15f, 0.98f),
        "upgrade.border" to drawn(0.88f, 0.90f, 0.92f),
        "upgrade.option" to drawn(0.18f, 0.21f, 0.25f),
        "upgrade.optionHovered" to drawn(0.31f, 0.56f, 0.63f),
        "upgrade.optionUnaffordable" to drawn(0.40f, 0.24f, 0.26f),
        "upgrade.optionBorder" to drawn(0.44f, 0.49f, 0.54f),
        "upgrade.workerStripe" to drawn(0.21f, 0.69f, 0.82f),
        "upgrade.machineStripe" to drawn(0.75f, 0.53f, 0.22f),
        "upgrade.titleText" to drawn(0.96f, 0.97f, 0.98f),
        "upgrade.optionTitleText" to drawn(0.95f, 0.96f, 0.97f),
        "upgrade.optionHintText" to drawn(0.74f, 0.79f, 0.84f),
        "upgrade.unaffordableText" to drawn(0.96f, 0.55f, 0.55f),
        "menu.background" to drawn(0.14f, 0.16f, 0.19f, 0.98f),
        "menu.border" to drawn(0.55f, 0.61f, 0.66f),
        "menu.option" to drawn(0.19f, 0.23f, 0.28f),
        "menu.optionHovered" to drawn(0.28f, 0.34f, 0.40f),
        "menu.optionBorder" to drawn(0.68f, 0.74f, 0.79f),
        "menu.optionText" to drawn(0.92f, 0.95f, 0.97f),
        "menu.dimmedText" to packed(0x848E99FF.toInt()),
        "gameMenu.overlay" to drawn(0.05f, 0.06f, 0.08f, 0.72f),
        "gameMenu.background" to drawn(0.11f, 0.13f, 0.15f, 0.98f),
        "gameMenu.border" to drawn(0.55f, 0.61f, 0.66f),
        "gameMenu.item" to drawn(0.16f, 0.20f, 0.24f),
        "gameMenu.itemSelected" to drawn(0.24f, 0.31f, 0.37f),
        "gameMenu.itemBorder" to drawn(0.44f, 0.49f, 0.54f),
        "gameMenu.titleText" to drawn(0.96f, 0.97f, 0.98f),
        "gameMenu.itemText" to drawn(0.90f, 0.93f, 0.95f),
        "gameMenu.bodyText" to drawn(0.80f, 0.84f, 0.88f),
        "hints.accent" to drawn(0.96f, 0.84f, 0.48f),
        "hints.softAccent" to drawn(0.60f, 0.53f, 0.32f),
        "hints.outline" to drawn(0.90f, 0.93f, 0.95f),
        "hints.box" to drawn(0.13f, 0.16f, 0.20f),
        "hints.text" to drawn(0.98f, 0.99f, 1.00f),
        "waves.list" to packed(0x1C2128D8),
        "waves.listBorder" to packed(0x8C9BA8FF.toInt()),
        "waves.titleText" to packed(0xFFEFB5FF.toInt()),
        "waves.bodyText" to packed(0xEAF2F7FF.toInt()),
        "waves.banner" to packed(0x7A4A1EE5),
        "waves.bannerBorder" to packed(0xFFC247FF.toInt()),
        "waves.bannerText" to packed(0xFFF6DDFF.toInt()),
        "capture.statusText" to drawn(1.00f, 0.40f, 0.40f)
    )

    private companion object {
        const val CHANNELS = 4
        val colorless = listOf("motion.", "font.", "art.")
    }
}
