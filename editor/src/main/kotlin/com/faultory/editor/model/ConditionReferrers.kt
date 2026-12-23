package com.faultory.editor.model

import com.faultory.core.encounters.Condition
import com.faultory.core.factorymap.Stage

/**
 * The document with [rewrite] applied to every authored condition: those of levels, workers,
 * machines and recipes, of map stages, of named conditions and of encounters.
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
