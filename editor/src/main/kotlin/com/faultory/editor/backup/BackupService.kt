package com.faultory.editor.backup

import com.faultory.editor.model.EditorSession
import com.faultory.editor.repository.EditorJson
import com.faultory.editor.util.AtomicJsonWriter
import kotlinx.serialization.encodeToString
import java.nio.file.Files
import java.nio.file.Path
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.io.path.readText

class BackupService(
    private val session: EditorSession,
    private val clock: Clock = Clock.systemUTC(),
) {
    fun snapshot(): BackupBundle = BackupBundle(document = session.document)

    fun exportTo(directory: Path): Path {
        Files.createDirectories(directory)
        val timestamp = TIMESTAMP_FORMAT.format(Instant.now(clock))
        val file = directory.resolve("backup-$timestamp.json")
        AtomicJsonWriter.write(file, EditorJson.instance.encodeToString(snapshot()))
        return file
    }

    fun exportToDefaultDirectory(): Path = exportTo(session.repository.rootPath.resolve(DEFAULT_DIR))

    data class RestoreResult(val restoredFrom: Path, val preRestoreSnapshot: Path)

    fun restore(bundleFile: Path): RestoreResult {
        val bundle = BackupBundle.decode(bundleFile.readText(Charsets.UTF_8))
        val backupsDir = session.repository.rootPath.resolve(DEFAULT_DIR)
        Files.createDirectories(backupsDir)
        val timestamp = TIMESTAMP_FORMAT.format(Instant.now(clock))
        val preRestore = backupsDir.resolve("pre-restore-$timestamp.json")
        AtomicJsonWriter.write(preRestore, EditorJson.instance.encodeToString(snapshot()))

        session.restore(bundle.document)

        return RestoreResult(restoredFrom = bundleFile, preRestoreSnapshot = preRestore)
    }

    companion object {
        const val DEFAULT_DIR = "backups"

        private val TIMESTAMP_FORMAT: DateTimeFormatter = DateTimeFormatter
            .ofPattern("yyyyMMdd'T'HHmmss'Z'")
            .withZone(ZoneOffset.UTC)
    }
}
