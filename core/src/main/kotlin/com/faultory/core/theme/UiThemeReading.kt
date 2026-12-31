package com.faultory.core.theme

import com.badlogic.gdx.Gdx
import com.faultory.core.assets.AssetPaths
import com.faultory.core.config.FaultoryJson
import com.faultory.core.scenery.SceneryColor
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The parts of the theme that hold no colours. */
private val COLORLESS_FIELDS = setOf("motion", "font", "art")

/** Writes a field that holds its default too, which [FaultoryJson] leaves out. */
private val SPELLED_OUT = Json(FaultoryJson.instance) { encodeDefaults = true }

/** The colour [text] as packed RGBA8888. */
fun themeRgba(text: String): Int =
    requireNotNull(SceneryColor.parseOrNull(text)) { "'$text' is not a colour of the form #RRGGBB or #RRGGBBAA" }

/**
 * The wall and missing-terrain colours, or their defaults. The editor previews a theme as typed, so
 * these two cannot assume a theme that [readUiTheme] has checked.
 */
fun UiTheme.Scenery.wallRgba(): Int = SceneryColor.parseOrNull(wall) ?: themeRgba(UiTheme.Scenery().wall)

fun UiTheme.Scenery.missingTerrainRgba(): Int =
    SceneryColor.parseOrNull(missingTerrain) ?: themeRgba(UiTheme.Scenery().missingTerrain)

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

/**
 * The theme the game starts with. A missing or unreadable file gives the default look, and a value the
 * game cannot draw with gives that value's default. [report] receives one line for each such gap.
 */
fun readUiTheme(
    resourceReader: (path: String) -> String?,
    report: (String) -> Unit = { Gdx.app?.error("UiTheme", it) }
): UiTheme {
    val text = resourceReader(AssetPaths.uiTheme)
    val file = text?.let(::jsonObjectOrNull)
    if (file == null) {
        val problem = if (text == null) "is missing" else "is not a JSON object"
        report("${AssetPaths.uiTheme} $problem; the default look is used.")
        return UiTheme()
    }
    var accepted = SPELLED_OUT.encodeToJsonElement(UiTheme.serializer(), UiTheme()) as JsonObject

    /** Takes [value] whole if the theme stays usable with it, and else takes what it can of its parts. */
    fun take(path: List<String>, value: JsonElement) {
        val candidate = accepted.replaced(path, value)
        when {
            usableTheme(candidate) != null -> accepted = candidate
            value is JsonObject -> value.forEach { (name, child) -> take(path + name, child) }
            else -> report("${AssetPaths.uiTheme}: ${path.joinToString(".")} cannot be $value; the default is used.")
        }
    }
    file.forEach { (name, value) -> take(listOf(name), value) }
    return requireNotNull(usableTheme(accepted))
}

private fun jsonObjectOrNull(text: String): JsonObject? = try {
    FaultoryJson.instance.parseToJsonElement(text) as? JsonObject
} catch (_: SerializationException) {
    null
}

private fun JsonObject.replaced(path: List<String>, value: JsonElement): JsonObject {
    val name = path.first()
    val child = if (path.size == 1) {
        value
    } else {
        (this[name] as? JsonObject ?: JsonObject(emptyMap())).replaced(path.drop(1), value)
    }
    return JsonObject(this + (name to child))
}

/** The theme [tree] holds, or null if the game cannot draw with it. */
private fun usableTheme(tree: JsonObject): UiTheme? {
    val theme = try {
        FaultoryJson.instance.decodeFromJsonElement(UiTheme.serializer(), tree)
    } catch (_: IllegalArgumentException) {
        return null
    }
    return theme.takeIf {
        it.font.size > 0 &&
            it.font.largeSize > 0 &&
            it.map.roofs.isNotEmpty() &&
            it.colorTexts().values.all { text -> SceneryColor.parseOrNull(text) != null }
    }
}
