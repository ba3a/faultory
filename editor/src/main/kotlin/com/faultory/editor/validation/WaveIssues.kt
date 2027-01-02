package com.faultory.editor.validation

import com.faultory.core.content.LevelDefinition
import com.faultory.core.content.LevelWave
import com.faultory.core.content.VisitorGroup
import com.faultory.core.content.WaveContent
import com.faultory.core.shop.ShopBlueprint
import com.faultory.editor.model.EditorDocument
import com.faultory.editor.model.VisitorCollection

/** What is wrong with the waves of a level: their times, and the visitors and doors that they name. */
object WaveIssues {
    fun of(level: LevelDefinition, document: EditorDocument): List<ValidationIssue> {
        // A missing shop is an issue of its own.
        val shop = document.blueprints[level.shopAssetPath]
        val ids = mutableSetOf<String>()
        return level.waves.flatMapIndexed { index, wave ->
            val field = "waves[$index]"
            listOfNotNull(
                error("$field.id", "Wave id must not be blank").takeIf { wave.id.isBlank() },
                error("$field.id", "Duplicate wave id '${wave.id}'").takeUnless { ids.add(wave.id) },
            ) + timeIssues(wave, field, shop) + contentIssues(wave, field, shop, document)
        }
    }

    private fun timeIssues(wave: LevelWave, field: String, shop: ShopBlueprint?): List<ValidationIssue> {
        val start = wave.startSeconds
        val shift = shop?.shiftLengthSeconds
        return listOfNotNull(
            error("$field.startSeconds", "Wave '${wave.id}' starts below 0 (got $start)").takeUnless { start >= 0f },
            error("$field.startSeconds", "Wave '${wave.id}' starts at $start s, after the shift's end at $shift s")
                .takeIf { shift != null && start > shift },
            error("$field.warningSeconds", "Wave '${wave.id}' has a warning below 0 (got ${wave.warningSeconds})")
                .takeUnless { wave.warningSeconds >= 0f },
        )
    }

    private fun contentIssues(
        wave: LevelWave,
        field: String,
        shop: ShopBlueprint?,
        document: EditorDocument,
    ): List<ValidationIssue> = when (val content = wave.content) {
        is WaveContent.MachineUpdate -> updateIssues(wave, content, "$field.content")
        is WaveContent.Visitors -> if (content.groups.isEmpty()) {
            val message = "Wave '${wave.id}' brings nobody"
            listOf(ValidationIssue(Severity.WARNING, message, fieldName = "$field.content.groups"))
        } else {
            content.groups.flatMapIndexed { index, group ->
                groupIssues(group, "$field.content.groups[$index]", shop, document)
            }
        }
    }

    private fun updateIssues(
        wave: LevelWave,
        update: WaveContent.MachineUpdate,
        field: String,
    ): List<ValidationIssue> = listOfNotNull(
        error("$field.groupCount", "Update '${wave.id}' needs at least 1 group (got ${update.groupCount})")
            .takeIf { update.groupCount < 1 },
        error("$field.secondsPerGroup", "Update '${wave.id}' needs a time above 0 (got ${update.secondsPerGroup})")
            .takeUnless { update.secondsPerGroup > 0f },
    )

    private fun groupIssues(
        group: VisitorGroup,
        field: String,
        shop: ShopBlueprint?,
        document: EditorDocument,
    ): List<ValidationIssue> = listOfNotNull(
        error("$field.kindId", "'${group.kindId}' does not resolve to a visitor")
            .takeUnless { VisitorCollection.contains(document, group.kindId) },
        error("$field.count", "count must be at least 1 (got ${group.count})").takeIf { group.count < 1 },
        error("$field.doorId", "'${group.doorId}' does not name a door of the level's shop")
            .takeIf { shop != null && shop.doors.none { it.id == group.doorId } },
    )

    private fun error(field: String, message: String) = ValidationIssue(Severity.ERROR, message, fieldName = field)
}
