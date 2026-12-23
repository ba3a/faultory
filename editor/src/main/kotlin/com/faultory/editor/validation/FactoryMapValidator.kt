package com.faultory.editor.validation

import com.faultory.core.encounters.Condition
import com.faultory.core.encounters.CountScope
import com.faultory.core.factorymap.MapRoute
import com.faultory.core.factorymap.Stage
import com.faultory.core.graphics.SkinActionCatalog
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.TileRect
import com.faultory.core.shop.tilesThrough
import com.faultory.editor.model.EditorDocument
import com.faultory.editor.model.MapActions
import com.faultory.editor.model.MapElementKind
import com.faultory.editor.model.operands
import com.faultory.editor.model.overlaps
import com.faultory.editor.model.stages
import com.faultory.editor.model.supplyLinks
import com.faultory.editor.ui.tree.AssetSelection

/** The whole map: every rule's findings, and its scenery. */
object FactoryMapValidator : Validator<AssetSelection.MapRoot> {
    override fun validate(selection: AssetSelection.MapRoot, context: ValidationContext): List<ValidationIssue> =
        FactoryMapIssues.of(context.document).map { it.issue } +
            SceneryIssues.ofSpec(context.document.factoryMap.scenery, context.document)
}

/** The findings that concern one map element. */
object MapElementValidator : Validator<AssetSelection.MapElement> {
    override fun validate(selection: AssetSelection.MapElement, context: ValidationContext): List<ValidationIssue> {
        val ids = selection.kind.collection.ids(context.document)
        if (selection.id !in ids) return emptyList()
        return idIssues(selection, ids) +
            FactoryMapIssues.about(selection, context.document)
    }

    private fun idIssues(selection: AssetSelection.MapElement, ids: List<String>): List<ValidationIssue> = buildList {
        val label = selection.kind.label
        if (selection.id.isBlank()) {
            add(ValidationIssue(Severity.ERROR, "$label id must not be blank", fieldName = "id"))
        } else if (ids.count { it == selection.id } > 1) {
            add(ValidationIssue(Severity.ERROR, "Duplicate $label id '${selection.id}'", fieldName = "id"))
        }
    }
}

/** One finding, with everything it concerns, so that each of those selections can show it. */
data class MapIssue(val about: Set<AssetSelection>, val issue: ValidationIssue)

/** The rules that tie the factory map to the levels and its elements to each other. */
object FactoryMapIssues {
    fun about(selection: AssetSelection, document: EditorDocument): List<ValidationIssue> =
        of(document).filter { selection in it.about }.map { it.issue }

    fun of(document: EditorDocument): List<MapIssue> =
        timingIssues(document) +
            buildingIssues(document) +
            beltLinkIssues(document) +
            beltPathIssues(document) +
            cameraLimitIssues(document) +
            routeIssues(document) +
            skinIssues(document) +
            meetingIssues(document) +
            stageConditionIssues(document) +
            actionIssues(document)

    /** The map's speed and the return scene's times: each must be above 0. */
    private fun timingIssues(document: EditorDocument): List<MapIssue> {
        val map = document.factoryMap
        val scene = map.returnScene
        return listOf(
            "beltTilesPerSecond" to map.beltTilesPerSecond,
            "returnScene.moveSeconds" to scene.moveSeconds,
            "returnScene.starSeconds" to scene.starSeconds,
            "returnScene.beltSeconds" to scene.beltSeconds,
            "returnScene.unlockSeconds" to scene.unlockSeconds,
            "returnScene.holdSeconds" to scene.holdSeconds,
        ).filterNot { (_, value) -> value > 0f }.map { (field, value) ->
            issue("$field must be above 0 (got $value)", listOf(AssetSelection.MapRoot), field)
        }
    }

    private fun buildingIssues(document: EditorDocument): List<MapIssue> = buildList {
        val buildings = document.factoryMap.buildings
        val levelIds = document.levelCatalog.levels.map { it.id }
        levelIds.forEach { levelId ->
            val own = buildings.filter { it.levelId == levelId }
            val about = own.map { element(MapElementKind.BUILDING, it.id) } + AssetSelection.Level(levelId)
            if (own.isEmpty()) {
                // A warning: the game draws a stand-in, so a new level can be saved before it is placed.
                add(issue("Level '$levelId' has no building", about, severity = Severity.WARNING))
            } else if (own.size > 1) {
                add(issue("Level '$levelId' has ${own.size} buildings", about))
            }
        }
        buildings.filter { it.levelId !in levelIds }.forEach {
            val message = "Building '${it.id}' names unknown level '${it.levelId}'"
            add(issue(message, listOf(element(MapElementKind.BUILDING, it.id)), "levelId"))
        }
        buildings.pairs().filter { (a, b) -> a.area.overlaps(b.area) }.forEach { (a, b) ->
            val about = listOf(element(MapElementKind.BUILDING, a.id), element(MapElementKind.BUILDING, b.id))
            add(issue("Buildings '${a.id}' and '${b.id}' overlap", about, "area"))
        }
    }

    private fun beltLinkIssues(document: EditorDocument): List<MapIssue> = buildList {
        val belts = document.factoryMap.belts
        val links = document.levelCatalog.supplyLinks().toSet()
        links.forEach { (from, to) ->
            val own = belts.filter { it.fromLevelId == from && it.toLevelId == to }
            if (own.size == 1) return@forEach
            val message = if (own.isEmpty()) {
                "Supply link '$from' to '$to' has no belt"
            } else {
                "Supply link '$from' to '$to' has ${own.size} belts"
            }
            val levels = listOf(AssetSelection.Level(from), AssetSelection.Level(to))
            val fix = IssueFix.ProposeBeltRoute(from, to).takeIf { own.isEmpty() }
            add(issue(message, levels + own.map { element(MapElementKind.BELT, it.id) }, fix = fix))
        }
        belts.filter { it.fromLevelId to it.toLevelId !in links }.forEach {
            val message = "Belt '${it.id}' has no supply link from '${it.fromLevelId}' to '${it.toLevelId}'"
            // The consumer's level too: removing a supplying level there leaves the belt behind.
            val about = listOf(element(MapElementKind.BELT, it.id), AssetSelection.Level(it.toLevelId))
            add(issue(message, about))
        }
    }

    private fun beltPathIssues(document: EditorDocument): List<MapIssue> = buildList {
        val tiles = document.factoryMap.belts.map { it.id to tilesThrough(it.checkpoints).toSet() }
        tiles.forEach { (beltId, path) ->
            document.factoryMap.buildings.filter { building -> path.any { it in building.area } }.forEach {
                val about = listOf(element(MapElementKind.BELT, beltId), element(MapElementKind.BUILDING, it.id))
                add(issue("Belt '$beltId' runs through building '${it.id}'", about, "checkpoints"))
            }
        }
        tiles.pairs().filter { (a, b) -> a.second.any(b.second::contains) }.forEach { (a, b) ->
            val about = listOf(element(MapElementKind.BELT, a.first), element(MapElementKind.BELT, b.first))
            add(issue("Belts '${a.first}' and '${b.first}' share a tile", about, "checkpoints"))
        }
    }

    private fun cameraLimitIssues(document: EditorDocument): List<MapIssue> = buildList {
        val map = document.factoryMap
        val limit = map.camera.limit
        fun check(kind: MapElementKind, id: String, field: String, inside: Boolean) {
            if (inside) return
            val name = kind.label.replaceFirstChar(Char::uppercase)
            add(issue("$name '$id' reaches outside the camera limit", listOf(element(kind, id)), field))
        }
        map.buildings.forEach { check(MapElementKind.BUILDING, it.id, "area", limit.encloses(it.area)) }
        map.belts.forEach { check(MapElementKind.BELT, it.id, "checkpoints", limit.holds(it.checkpoints)) }
        map.routes.forEach { check(MapElementKind.ROUTE, it.id, "path", limit.holds(it.path)) }
        map.props.forEach {
            val inside = it.position.x >= limit.x && it.position.y >= limit.y &&
                it.position.x + it.size.width <= limit.x + limit.width &&
                it.position.y + it.size.height <= limit.y + limit.height
            check(MapElementKind.PROP, it.id, "position", inside)
        }
    }

    /** A belt without a skin takes the shared default; everything else must name its own. */
    private fun skinIssues(document: EditorDocument): List<MapIssue> {
        val map = document.factoryMap
        val skins = map.buildings.map { Triple(MapElementKind.BUILDING, it.id, it.skin) } +
            map.actors.map { Triple(MapElementKind.ACTOR, it.id, it.skin) } +
            map.props.map { Triple(MapElementKind.PROP, it.id, it.skin) }
        return skins.filter { (_, _, skin) -> skin.isBlank() }.map { (kind, id) ->
            val name = kind.label.replaceFirstChar(Char::uppercase)
            issue("$name '$id' has a blank skin", listOf(element(kind, id)), "skin")
        }
    }

    private fun routeIssues(document: EditorDocument): List<MapIssue> {
        val actorIds = document.factoryMap.actors.map { it.id }.toSet()
        return document.factoryMap.routes.flatMap { route ->
            val about = listOf(element(MapElementKind.ROUTE, route.id))
            fun error(message: String, field: String) = issue("Route '${route.id}' $message", about, field)
            buildList {
                if (route.path.size < 2) add(error("needs at least two path points", "path"))
                val named = listOf("actorIds" to route.actorIds) +
                    route.stages.mapIndexed { index, stage -> "stages[$index].actorIds" to stage.actorIds.orEmpty() }
                named.forEach { (field, ids) ->
                    ids.filter { it !in actorIds }.forEach { add(error("names unknown actor '$it'", field)) }
                }
                addAll(stopIssues(route, document).map { (field, message) -> error(message, field) })
            }
        }
    }

    /** Field to message for every stop of [route] that is off its path or names what is not there. */
    private fun stopIssues(route: MapRoute, document: EditorDocument): List<Pair<String, String>> = buildList {
        route.stops.forEachIndexed { index, stop ->
            if (stop.pathIndex !in route.path.indices) {
                add("stops[$index].pathIndex" to "has a stop outside its path")
            }
            val meetingId = stop.meetingId ?: return@forEachIndexed
            val meeting = document.factoryMap.meetings.firstOrNull { it.id == meetingId }
            if (meeting == null) {
                add("stops[$index].meetingId" to "names unknown meeting '$meetingId'")
            } else if (meeting.roles.none { it.id == stop.role }) {
                add("stops[$index].role" to "names unknown role '${stop.role.orEmpty()}' of meeting '$meetingId'")
            }
        }
    }

    private fun meetingIssues(document: EditorDocument): List<MapIssue> {
        val provided = document.factoryMap.routes.flatMap { it.stops }.map { it.meetingId to it.role }.toSet()
        return document.factoryMap.meetings.flatMap { meeting ->
            meeting.roles.filter { meeting.id to it.id !in provided }.map {
                val message = "No route provides role '${it.id}' of meeting '${meeting.id}'"
                issue(message, listOf(element(MapElementKind.MEETING, meeting.id)), "roles")
            }
        }
    }

    private fun actionIssues(document: EditorDocument): List<MapIssue> {
        val map = document.factoryMap
        val actions = MapActions(map, document.interactionCatalog)
        fun check(
            kind: MapElementKind,
            id: String,
            authored: List<Triple<String, String?, List<String>>>,
        ) = authored.mapNotNull { (field, action, allowed) ->
            if (action == null || action in allowed) return@mapNotNull null
            val message = "$field of ${kind.label} '$id' names unknown action '$action'"
            issue(message, listOf(element(kind, id)), field)
        }
        fun stages(stages: List<Stage>, allowed: (Stage) -> List<String>) =
            stages.mapIndexed { index, stage -> Triple("stages[$index].action", stage.action, allowed(stage)) }

        return map.buildings.flatMap { building ->
            check(MapElementKind.BUILDING, building.id, stages(building.stages) { SkinActionCatalog.building })
        } + map.props.flatMap { prop ->
            check(MapElementKind.PROP, prop.id, stages(prop.stages) { SkinActionCatalog.prop })
        } + map.routes.flatMap { route ->
            val stops = route.stops.mapIndexed { index, stop ->
                Triple("stops[$index].action", stop.action, actions.ofActors(route.actorIds))
            }
            val staged = stages(route.stages) { actions.ofActors(route.actorIds + it.actorIds.orEmpty()) }
            check(MapElementKind.ROUTE, route.id, stops + staged)
        } + map.meetings.flatMap { meeting ->
            val roles = meeting.roles.mapIndexed { index, role ->
                Triple("roles[$index].action", role.action, actions.ofMeetingRole(meeting.id, role.id))
            }
            check(MapElementKind.MEETING, meeting.id, roles)
        }
    }

    private fun stageConditionIssues(document: EditorDocument): List<MapIssue> =
        document.factoryMap.stages().flatMap { (owner, field, stage) ->
            val name = (owner as AssetSelection.MapElement).let { "${it.kind.label} '${it.id}'" }
            val meaningless = meaninglessOnMap(stage.condition, document, mutableSetOf()).map {
                ValidationIssue(Severity.ERROR, "$field of $name uses $it, which has no meaning on the map", field)
            }
            (meaningless + conditionIssues(stage.condition, field, document)).map { MapIssue(setOf(owner), it) }
        }

    /** The map belongs to no level and re-reads its conditions, so chance and "this level" are out. */
    private fun meaninglessOnMap(
        condition: Condition,
        document: EditorDocument,
        seenRefs: MutableSet<String>,
    ): Set<String> {
        val own = when (condition) {
            is Condition.Random -> setOf("a random condition")
            is Condition.ProductsShipped -> currentLevel(condition.scope)
            is Condition.CounterAtLeast -> currentLevel(condition.scope)
            else -> emptySet()
        }
        val referred = (condition as? Condition.Ref)
            ?.takeIf { seenRefs.add(it.refId) }
            ?.let { document.conditionLibrary.resolve(it.refId) }
        return own + (condition.operands() + listOfNotNull(referred))
            .flatMap { meaninglessOnMap(it, document, seenRefs) }
    }

    private fun currentLevel(scope: CountScope): Set<String> =
        if (scope == CountScope.CURRENT_LEVEL) setOf("the CURRENT_LEVEL scope") else emptySet()

    private fun TileRect.holds(tiles: List<TileCoordinate>): Boolean = tiles.all { it in this }

    private fun element(kind: MapElementKind, id: String) = AssetSelection.MapElement(kind, id)

    private fun issue(
        message: String,
        about: List<AssetSelection>,
        field: String? = null,
        severity: Severity = Severity.ERROR,
        fix: IssueFix? = null,
    ) = MapIssue(about.toSet(), ValidationIssue(severity, message, fieldName = field, fix = fix))

    private fun <T> List<T>.pairs(): List<Pair<T, T>> =
        flatMapIndexed { index, first -> drop(index + 1).map { first to it } }
}
