package com.faultory.core.save

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.files.FileHandle
import com.faultory.core.config.FaultoryJson
import com.faultory.core.config.GameConfig
import java.nio.file.Paths
import java.util.Locale
import kotlin.text.Charsets

interface PlayerPreferencesRepository {
    fun load(): PlayerPreferences

    /**
     * The only way to change preferences: [change] copies the stored ones, so changing one value
     * cannot erase another. Returns what was stored.
     */
    fun update(change: (PlayerPreferences) -> PlayerPreferences): PlayerPreferences
}

fun PlayerPreferencesRepository.rememberLocale(locale: Locale) {
    update { it.copy(localeTag = locale.toLanguageTag()) }
}

class LocalPlayerPreferencesRepository(
    private val rootDirectory: String = SavePathResolver.defaultRootDirectory(),
    private val handleFactory: () -> FileHandle = { defaultHandle(rootDirectory) },
    /** What a player who has stored nothing yet gets. */
    private val defaults: PlayerPreferences = PlayerPreferences()
) : PlayerPreferencesRepository {
    override fun load(): PlayerPreferences {
        val handle = handleFactory()
        if (!handle.exists()) return defaults
        return runCatching {
            FaultoryJson.instance.decodeFromString<PlayerPreferences>(handle.readString(Charsets.UTF_8.name()))
        }.getOrElse { defaults }
    }

    override fun update(change: (PlayerPreferences) -> PlayerPreferences): PlayerPreferences =
        change(load()).also(::write)

    private fun write(preferences: PlayerPreferences) {
        val handle = handleFactory()
        handle.parent().mkdirs()
        handle.writeString(FaultoryJson.instance.encodeToString(preferences), false, Charsets.UTF_8.name())
    }

    companion object {
        const val FILE_NAME = "preferences.json"

        private fun defaultHandle(rootDirectory: String): FileHandle {
            val path = Paths.get(rootDirectory, GameConfig.saveDirectoryName, FILE_NAME).toString()
            return Gdx.files.absolute(path)
        }
    }
}
