package com.faultory.editor.model

import com.faultory.core.encounters.Condition
import com.faultory.core.encounters.EncounterEffect
import com.faultory.core.factorymap.Stage
import com.faultory.editor.ui.tree.AssetSelection

/** An authored condition, with where it is authored. */
data class AuthoredCondition(val owner: AssetSelection, val field: String, val condition: Condition)

/** Every condition [rewriteConditions] reaches. */
fun EditorDocument.conditions(): List<AuthoredCondition> {
    val levels = levelCatalog.levels.flatMap {
        val owner = AssetSelection.Level(it.id)
        listOf(
            AuthoredCondition(owner, "unlockCondition", it.unlockCondition),
            AuthoredCondition(owner, "cleanerSpawnCondition", it.cleanerSpawnCondition),
        )
    }
    val workers = shopCatalog.workers.map {
        AuthoredCondition(AssetSelection.Worker(it.id), "unlockCondition", it.unlockCondition)
    }
    val machines = shopCatalog.machines.flatMap { machine ->
        val owner = AssetSelection.Machine(machine.id)
        listOfNotNull(
            AuthoredCondition(owner, "unlockCondition", machine.unlockCondition),
            machine.recipe?.let { AuthoredCondition(owner, "recipe.unlockCondition", it.unlockCondition) },
        )
    }
    val costumes = shopCatalog.costumes.map {
        AuthoredCondition(AssetSelection.Costume(it.id), "unlockCondition", it.unlockCondition)
    }
    val stages = factoryMap.stages().map { AuthoredCondition(it.owner, it.field, it.stage.condition) }
    val named = conditionLibrary.namedConditions.map {
        AuthoredCondition(AssetSelection.NamedCondition(it.id), "body", it.body)
    }
    val encounters = encounterCatalog.encounters.map {
        AuthoredCondition(AssetSelection.Encounter(it.id), "condition", it.condition)
    }
    return levels + workers + machines + costumes + stages + named + encounters
}

/** The document with [rewrite] applied to every effect that fires another encounter. */
fun EditorDocument.rewriteFiredEncounters(rewrite: (EncounterEffect.FireEvent) -> EncounterEffect): EditorDocument =
    copy(
        encounterCatalog = encounterCatalog.copy(
            encounters = encounterCatalog.encounters.map {
                val effect = it.effect
                if (effect is EncounterEffect.FireEvent) it.copy(effect = rewrite(effect)) else it
            }
        )
    )

/**
 * The document with [rewrite] applied to every authored condition: those of levels, workers,
 * machines, recipes and costumes, of map stages, of named conditions and of encounters.
 */
fun EditorDocument.rewriteConditions(rewrite: (Condition) -> Condition): EditorDocument {
    fun stages(stages: List<Stage>) = stages.map { it.copy(condition = rewrite(it.condition)) }
    return copy(
        levelCatalog = levelCatalog.copy(
            levels = levelCatalog.levels.map {
                it.copy(
                    unlockCondition = rewrite(it.unlockCondition),
                    cleanerSpawnCondition = rewrite(it.cleanerSpawnCondition),
                )
            }
        ),
        shopCatalog = shopCatalog.copy(
            workers = shopCatalog.workers.map { it.copy(unlockCondition = rewrite(it.unlockCondition)) },
            machines = shopCatalog.machines.map { machine ->
                machine.copy(
                    unlockCondition = rewrite(machine.unlockCondition),
                    recipe = machine.recipe?.let { it.copy(unlockCondition = rewrite(it.unlockCondition)) },
                )
            },
            costumes = shopCatalog.costumes.map { it.copy(unlockCondition = rewrite(it.unlockCondition)) },
        ),
        factoryMap = factoryMap.copy(
            buildings = factoryMap.buildings.map { it.copy(stages = stages(it.stages)) },
            routes = factoryMap.routes.map { it.copy(stages = stages(it.stages)) },
            props = factoryMap.props.map { it.copy(stages = stages(it.stages)) },
        ),
        conditionLibrary = conditionLibrary.copy(
            namedConditions = conditionLibrary.namedConditions.map { it.copy(body = rewrite(it.body)) }
        ),
        encounterCatalog = encounterCatalog.copy(
            encounters = encounterCatalog.encounters.map { it.copy(condition = rewrite(it.condition)) }
        ),
    )
}
