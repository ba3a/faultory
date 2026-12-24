package com.faultory.editor.backup

import com.faultory.editor.model.EditorDocument
import com.faultory.editor.repository.EditorJson
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Everything the editor can edit, in one file. */
@Serializable
data class BackupBundle(
    val version: Int = CURRENT_VERSION,
    val document: EditorDocument,
) {
    companion object {
        const val CURRENT_VERSION = 10

        /**
         * Reads a bundle, and fails on one that lacks a part of the document: the part would read as
         * empty, and the restore would then wipe it from the project.
         */
        fun decode(text: String): BackupBundle {
            val json = EditorJson.instance.parseToJsonElement(text).jsonObject
            val version = json["version"]?.jsonPrimitive?.int
            require(version == CURRENT_VERSION) {
                "The backup has version $version, and this editor restores only version $CURRENT_VERSION."
            }
            val descriptor = EditorDocument.serializer().descriptor
            val parts = (0 until descriptor.elementsCount).map(descriptor::getElementName)
            val missing = parts - json["document"]?.jsonObject?.keys.orEmpty()
            require(missing.isEmpty()) { "The backup lacks ${missing.joinToString()}." }
            return EditorJson.instance.decodeFromJsonElement(json)
        }
    }
}
