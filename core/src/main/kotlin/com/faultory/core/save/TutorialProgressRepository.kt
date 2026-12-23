package com.faultory.core.save

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.files.FileHandle
import com.faultory.core.config.FaultoryJson
import com.faultory.core.config.GameConfig
import java.nio.file.Paths
import kotlin.text.Charsets

interface TutorialProgressRepository {
    fun load(): TutorialProgress
    fun save(progress: TutorialProgress)
}

/** Reloads first, as several owners write the one record; returns what was saved. */
fun TutorialProgressRepository.update(change: (TutorialProgress) -> TutorialProgress): TutorialProgress =
    change(load()).also(::save)

class LocalTutorialProgressRepository(
    private val rootDirectory: String = SavePathResolver.defaultRootDirectory(),
    private val handleFactory: () -> FileHandle = { Gdx.files.absolute(pathIn(rootDirectory)) }
) : TutorialProgressRepository {
    override fun load(): TutorialProgress {
        val handle = handleFactory()
        if (!handle.exists()) return TutorialProgress()
        return runCatching {
            FaultoryJson.instance.decodeFromString<TutorialProgress>(handle.readString(Charsets.UTF_8.name()))
        }.getOrElse { TutorialProgress() }
    }

    override fun save(progress: TutorialProgress) {
        val handle = handleFactory()
        handle.parent().mkdirs()
        handle.writeString(FaultoryJson.instance.encodeToString(progress), false, Charsets.UTF_8.name())
    }

    companion object {
        const val FILE_NAME = "tutorial.json"

        fun pathIn(rootDirectory: String): String =
            Paths.get(rootDirectory, GameConfig.saveDirectoryName, FILE_NAME).toString()
    }
}
