package com.faultory.core.theme

import com.faultory.core.assets.AssetPaths
import com.faultory.core.assets.readRequiredAsset
import com.faultory.core.config.FaultoryJson
import com.faultory.core.scenery.SceneryColor
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The parts of the theme that hold no colours. */
private val COLORLESS_FIELDS = setOf("font", "art")

/** Writes a field that holds its default too, which [FaultoryJson] leaves out. */
private val SPELLED_OUT = Json(FaultoryJson.instance) { encodeDefaults = true }

/** The colour [text] as packed RGBA8888. */
fun themeRgba(text: String): Int =
    requireNotNull(SceneryColor.parseOrNull(text)) { "'$text' is not a colour of the form #RRGGBB or #RRGGBBAA" }

/** Every colour text of the theme by its path, such as `map.roofs.0`. */
fun UiTheme.colorTexts(): Map<String, String> {
    val parts = SPELLED_OUT.encodeToJsonElement(UiTheme.serializer(), this) as JsonObject
    return buildMap { parts.filterKeys { it !in COLORLESS_FIELDS }.forEach { (name, part) -> collect(name, part) } }
}

private fun MutableMap<String, String>.collect(path: String, element: JsonElement) {
    when (element) {
        is JsonObject -> element.forEach { (name, child) -> collect("$path.$name", child) }
        is JsonArray -> element.forEachIndexed { index, child -> collect("$path.$index", child) }
        is JsonPrimitive -> put(path, element.content)
    }
}

/** The theme the game starts with. It cannot start without one it can draw with. */
fun readUiTheme(resourceReader: (path: String) -> String?): UiTheme =
    readRequiredAsset(AssetPaths.uiTheme, resourceReader) { text ->
        FaultoryJson.instance.decodeFromString(UiTheme.serializer(), text).also { it.requireUsable() }
    }

private fun UiTheme.requireUsable() {
    require(font.size > 0) { "font.size must be above 0" }
    require(map.roofs.isNotEmpty()) { "map.roofs must name a colour" }
    colorTexts().forEach { (path, text) ->
        require(SceneryColor.parseOrNull(text) != null) { "$path: '$text' is not a colour" }
    }
}
