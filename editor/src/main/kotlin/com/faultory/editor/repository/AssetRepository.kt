package com.faultory.editor.repository

import com.faultory.core.content.LevelCatalog
import com.faultory.core.content.SceneryStyleCatalog
import com.faultory.core.content.ShopCatalog
import com.faultory.core.content.TerrainCatalog
import com.faultory.core.content.TileCatalog
import com.faultory.core.content.WallCatalog
import com.faultory.core.i18n.LocaleList
import com.faultory.core.shop.ShopBlueprint
import com.faultory.core.theme.UiTheme
import com.faultory.editor.i18n.TranslationStore
import com.faultory.editor.model.EditorDocument
import com.faultory.editor.util.AtomicJsonWriter
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.extension
import kotlin.io.path.isRegularFile
import kotlin.io.path.readText

class AssetRepository(val rootPath: Path) {
    private val translationStore = TranslationStore(rootPath)

    fun load(): EditorDocument {
        val locales: LocaleList = read(AssetPaths.locales)
        return EditorDocument(
            locales = locales,
            interfaceTexts = locales.languages.associate { language ->
                language.tag to readOptional<Map<String, String>>(AssetPaths.interfaceTexts(language.tag)).orEmpty()
            },
            shopCatalog = read(AssetPaths.shopCatalog),
            levelCatalog = read(AssetPaths.levelCatalog),
            blueprints = readBlueprints(),
            terrainCatalog = readOptional(AssetPaths.terrainCatalog) ?: TerrainCatalog(),
            tileCatalog = readOptional(AssetPaths.tileCatalog) ?: TileCatalog(),
            wallCatalog = readOptional(AssetPaths.wallCatalog) ?: WallCatalog(),
            sceneryStyleCatalog = readOptional(AssetPaths.sceneryStyleCatalog) ?: SceneryStyleCatalog(),
            translations = translationStore.load(locales.locales()),
            uiTheme = readOptional(AssetPaths.uiTheme) ?: UiTheme(),
        ).withMapContent()
    }

    fun hasInterfaceTexts(tag: String): Boolean = Files.exists(rootPath.resolve(AssetPaths.interfaceTexts(tag)))

    private fun EditorDocument.withMapContent(): EditorDocument = copy(
        factoryMap = readOptional(AssetPaths.factoryMap) ?: factoryMap,
        encounterCatalog = readOptional(AssetPaths.encounterCatalog) ?: encounterCatalog,
        conditionLibrary = readOptional(AssetPaths.conditionLibrary) ?: conditionLibrary,
        hintCatalog = readOptional(AssetPaths.hintCatalog) ?: hintCatalog,
        interactionCatalog = readOptional(AssetPaths.interactionCatalog) ?: interactionCatalog,
        soundCatalog = readOptional(AssetPaths.soundCatalog) ?: soundCatalog,
        effectCatalog = readOptional(AssetPaths.effectCatalog) ?: effectCatalog,
        visitorCatalog = readOptional(AssetPaths.visitorCatalog) ?: visitorCatalog,
    )

    /**
     * Makes the files match [document], given that they matched [previous]. A blueprint, language or
     * translation that [previous] had and [document] does not loses its file. Deletions go first, so
     * that a rename differing only in case does not delete the file it has just written.
     */
    fun write(document: EditorDocument, previous: EditorDocument) {
        (previous.blueprints.keys - document.blueprints.keys).forEach { Files.deleteIfExists(rootPath.resolve(it)) }
        (previous.interfaceTexts.keys - document.interfaceTexts.keys).forEach {
            Files.deleteIfExists(rootPath.resolve(AssetPaths.interfaceTexts(it)))
        }
        writeJson(AssetPaths.locales, document.locales)
        document.interfaceTexts.forEach { (tag, texts) -> writeJson(AssetPaths.interfaceTexts(tag), texts) }
        writeJson(AssetPaths.shopCatalog, document.shopCatalog)
        writeJson(AssetPaths.levelCatalog, document.levelCatalog)
        Files.createDirectories(rootPath.resolve(AssetPaths.shopsDir))
        document.blueprints.forEach { (path, blueprint) -> writeJson(path, blueprint) }
        writeJson(AssetPaths.terrainCatalog, document.terrainCatalog)
        writeJson(AssetPaths.tileCatalog, document.tileCatalog)
        writeJson(AssetPaths.wallCatalog, document.wallCatalog)
        writeJson(AssetPaths.sceneryStyleCatalog, document.sceneryStyleCatalog)
        writeJson(AssetPaths.factoryMap, document.factoryMap)
        writeJson(AssetPaths.encounterCatalog, document.encounterCatalog)
        writeJson(AssetPaths.conditionLibrary, document.conditionLibrary)
        writeJson(AssetPaths.hintCatalog, document.hintCatalog)
        writeJson(AssetPaths.interactionCatalog, document.interactionCatalog)
        writeJson(AssetPaths.soundCatalog, document.soundCatalog)
        writeJson(AssetPaths.effectCatalog, document.effectCatalog)
        writeJson(AssetPaths.visitorCatalog, document.visitorCatalog)
        writeJson(AssetPaths.uiTheme, document.uiTheme)
        translationStore.write(document.translations, previous.translations)
    }

    private inline fun <reified T> writeJson(relativePath: String, value: T) {
        val path = rootPath.resolve(relativePath)
        Files.createDirectories(path.parent)
        AtomicJsonWriter.write(path, EditorJson.instance.encodeToString(value))
    }

    /**
     * A catalog that may not exist yet in a project reads as null; one that exists but does not
     * decode still fails loudly - reading it as empty would have the next save wipe it.
     */
    private inline fun <reified T> readOptional(relativePath: String): T? {
        val path = rootPath.resolve(relativePath)
        if (!path.isRegularFile()) return null
        return EditorJson.instance.decodeFromString<T>(path.readText(Charsets.UTF_8))
    }

    private inline fun <reified T> read(relativePath: String): T =
        EditorJson.instance.decodeFromString(rootPath.resolve(relativePath).readText(Charsets.UTF_8))

    private fun readBlueprints(): Map<String, ShopBlueprint> {
        val dir = rootPath.resolve(AssetPaths.shopsDir)
        if (!Files.isDirectory(dir)) {
            return emptyMap()
        }
        val result = linkedMapOf<String, ShopBlueprint>()
        Files.list(dir).use { stream ->
            stream
                .filter { it.isRegularFile() && it.extension == AssetPaths.blueprintExtension }
                .sorted()
                .forEach { file ->
                    val key = "${AssetPaths.shopsDir}/${file.fileName}"
                    result[key] = EditorJson.instance.decodeFromString(file.readText(Charsets.UTF_8))
                }
        }
        return result
    }
}
