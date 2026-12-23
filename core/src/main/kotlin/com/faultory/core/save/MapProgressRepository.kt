package com.faultory.core.save

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.files.FileHandle
import com.faultory.core.config.FaultoryJson
import com.faultory.core.config.GameConfig
import java.nio.file.Paths
import kotlin.text.Charsets

interface MapProgressRepository {
    fun load(): MapProgress
    fun save(progress: MapProgress)
}

/** Counts one more visit and returns its number. */
fun MapProgressRepository.beginVisit(): Long {
    val progress = load()
    val visit = progress.visitNumber + 1
    save(progress.copy(visitNumber = visit))
    return visit
}

class LocalMapProgressRepository(
    private val rootDirectory: String = SavePathResolver.defaultRootDirectory(),
    private val handleFactory: () -> FileHandle = { Gdx.files.absolute(pathIn(rootDirectory)) }
) : MapProgressRepository {
    override fun load(): MapProgress {
        val handle = handleFactory()
        if (!handle.exists()) return MapProgress()
        return runCatching {
            FaultoryJson.instance.decodeFromString<MapProgress>(handle.readString(Charsets.UTF_8.name()))
        }.getOrElse { MapProgress() }
    }

    override fun save(progress: MapProgress) {
        val handle = handleFactory()
        handle.parent().mkdirs()
        handle.writeString(FaultoryJson.instance.encodeToString(progress), false, Charsets.UTF_8.name())
    }

    companion object {
        const val FILE_NAME = "map.json"

        fun pathIn(rootDirectory: String): String =
            Paths.get(rootDirectory, GameConfig.saveDirectoryName, FILE_NAME).toString()
    }
}
