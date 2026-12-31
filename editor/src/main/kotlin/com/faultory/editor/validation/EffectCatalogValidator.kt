package com.faultory.editor.validation

import com.faultory.core.effects.EffectCatalog
import com.faultory.core.effects.EffectSpec
import com.faultory.core.encounters.EventCounters
import com.faultory.core.scenery.SceneryColor
import com.faultory.editor.ui.inspector.CatalogType
import com.faultory.editor.ui.inspector.FormValues
import com.faultory.editor.ui.inspector.ReferenceChoices
import com.faultory.editor.ui.tree.AssetSelection
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Every event starts an effect that exists, and every effect has something to show. */
object EffectCatalogValidator : Validator<AssetSelection.Effects> {
    override fun validate(selection: AssetSelection.Effects, context: ValidationContext): List<ValidationIssue> {
        val catalog = context.document.effectCatalog
        return idIssues(catalog) + catalog.effects.flatMap { colorIssues(it) + numberIssues(it) } +
            eventIssues(catalog, ReferenceChoices(context.document))
    }

    private fun idIssues(catalog: EffectCatalog): List<ValidationIssue> =
        catalog.effects.groupBy { it.id }.mapNotNull { (id, same) ->
            when {
                id.isBlank() -> error("effects", "an id must not be blank")
                same.size > 1 -> error("effects", "Duplicate id '$id'")
                else -> null
            }
        }

    private fun colorIssues(effect: EffectSpec): List<ValidationIssue> {
        val colors = listOfNotNull(effect.flash?.color, effect.cashText?.gainColor, effect.cashText?.lossColor) +
            effect.burst?.colors.orEmpty()
        return colors.filter { SceneryColor.parseOrNull(it) == null }
            .map { error("effects", "'${effect.id}': '$it' must be #RRGGBB or #RRGGBBAA") } +
            listOfNotNull(
                error("effects", "'${effect.id}': a burst must name a colour")
                    .takeIf { effect.burst?.colors?.isEmpty() == true }
            )
    }

    private fun numberIssues(effect: EffectSpec): List<ValidationIssue> {
        val aboveZero = listOf(
            "seconds" to effect.seconds,
            "flash.radius" to effect.flash?.radius,
            "burst.bits" to effect.burst?.bits?.toFloat(),
            "burst.size" to effect.burst?.size,
            "bounce.seconds" to effect.bounce?.seconds,
            "cashText.seconds" to effect.cashText?.seconds
        )
        return aboveZero.filter { (_, value) -> value != null && value <= 0f }
            .map { (field, _) -> error("effects", "'${effect.id}': $field must be above 0") }
    }

    private fun eventIssues(catalog: EffectCatalog, choices: ReferenceChoices): List<ValidationIssue> {
        val counters = EventCounters.all.map { it.counterName }
        val effectIds = catalog.effects.map { it.id }
        return catalog.eventEffects.flatMap { entry ->
            val suffix = entry.suffix.orEmpty()
            val values = FormValues(
                AssetSelection.Effects,
                JsonObject(mapOf("counterName" to JsonPrimitive(entry.counterName)))
            )
            val isKnownSuffix = suffix.isBlank() || suffix in choices.ids(CatalogType.COUNTER_SUFFIX, values) ||
                choices.isFreeText(CatalogType.COUNTER_SUFFIX, suffix, values)
            val isKnownEvent = entry.counterName in counters
            listOfNotNull(
                error("eventEffects", "Unknown event '${entry.counterName}'").takeUnless { isKnownEvent },
                error("eventEffects", "Unknown effect '${entry.effect}'").takeUnless { entry.effect in effectIds },
                error("eventEffects", "'${entry.counterName}' has no breakdown '$suffix'")
                    .takeIf { isKnownEvent && !isKnownSuffix }
            )
        }
    }

    private fun error(field: String, message: String) = ValidationIssue(Severity.ERROR, message, fieldName = field)
}
