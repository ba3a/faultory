package com.faultory.editor.ui.inspector.animations

import com.faultory.core.content.ShopCatalog
import com.faultory.core.effects.EffectCatalog
import com.faultory.core.factorymap.FactoryMap
import com.faultory.core.factorymap.MapActorKind
import com.faultory.core.graphics.InteractionCatalog
import com.faultory.core.graphics.SkinActionCatalog
import com.faultory.core.graphics.SkinReferences
import com.faultory.core.graphics.SpriteKind
import com.faultory.core.scenery.SceneryContent
import com.faultory.core.shop.ShopBlueprint
import com.faultory.core.theme.UiSlot
import com.faultory.core.theme.UiTheme
import com.faultory.editor.model.MapElementKind
import com.faultory.editor.model.SceneryKind
import com.faultory.editor.ui.tree.AssetSelection

/** One animations grid: which skin it edits, and which action rows it shows. */
data class AnimationTarget(
    val skinId: String,
    val actions: List<String>,
    val label: String? = null,
    /** Set for the art of an interface slot or an effect, which is drawn facing south only. */
    val kind: SpriteKind? = null,
) {
    val heading: String get() = label?.let { "Animations - $it" } ?: "Animations"
}

/**
 * Maps a selected asset to the animation grids the inspector should show.
 *
 * Kept free of scene2d so the mapping itself is testable: which actions an author can reach for a
 * given asset is the whole point, and getting it wrong shows up as an animation that never plays.
 */
object AnimationTargets {
    fun forSelection(
        selection: AssetSelection,
        catalog: ShopCatalog,
        blueprints: Map<String, ShopBlueprint>,
        interactions: InteractionCatalog = InteractionCatalog(),
        scenery: SceneryContent = SceneryContent(),
        map: FactoryMap? = null,
        theme: UiTheme = UiTheme(),
        effects: EffectCatalog = EffectCatalog(),
    ): List<AnimationTarget> = when (selection) {
        // Interaction halves are authored per interaction rather than as fixed constants, so the
        // rows a worker offers depend on what the interaction catalog currently defines.
        is AssetSelection.Worker -> catalog.workers
            .firstOrNull { it.id == selection.id }
            ?.skin
            .toTargets(SkinActionCatalog.workerActions(interactions))

        is AssetSelection.Machine -> catalog.machines
            .firstOrNull { it.id == selection.id }
            ?.skin
            .toTargets(SkinActionCatalog.machine)

        is AssetSelection.Product -> catalog.products
            .firstOrNull { it.id == selection.id }
            ?.skin
            .toTargets(SkinActionCatalog.product)

        is AssetSelection.Blueprint -> beltTargets(blueprints[selection.shopAssetPath])

        is AssetSelection.Level -> map?.buildings
            ?.firstOrNull { it.levelId == selection.id }
            ?.skin
            .toTargets(SkinActionCatalog.building)

        is AssetSelection.MapElement -> map?.let { mapTargets(it, selection) }.orEmpty()

        AssetSelection.MapRoot, is AssetSelection.Encounter, is AssetSelection.NamedCondition,
        is AssetSelection.InterfaceTexts, is AssetSelection.Hint, AssetSelection.TutorialRoot,
        is AssetSelection.Interaction, AssetSelection.InteractionsRoot, AssetSelection.Sounds,
        is AssetSelection.Costume, is AssetSelection.Visitor -> emptyList()

        AssetSelection.Effects -> effectTargets(effects)

        AssetSelection.InterfaceTheme -> interfaceTargets(theme.art)

        is AssetSelection.Scenery -> sceneryTargets(scenery, selection)
    }

    /** Ground tiles and wall pieces are one static frame each; terrains and styles have no art. */
    private fun sceneryTargets(scenery: SceneryContent, selection: AssetSelection.Scenery): List<AnimationTarget> =
        when (selection.kind) {
            SceneryKind.TILE -> scenery.tiles.tiles.firstOrNull { it.id == selection.id }?.skin
            SceneryKind.WALL -> scenery.walls.walls.firstOrNull { it.id == selection.id }?.skin
            SceneryKind.TERRAIN, SceneryKind.STYLE -> null
        }.toTargets(SkinActionCatalog.tile)

    /** One grid per distinct skin, since effects may share one. */
    private fun effectTargets(effects: EffectCatalog): List<AnimationTarget> = effects.skinIds().map { skinId ->
        val users = effects.effects.filter { it.skinId == skinId }.joinToString { it.id }
        AnimationTarget(skinId, SkinActionCatalog.effect, label = "$skinId ($users)", kind = SpriteKind.EFFECT)
    }

    /** One grid per distinct skin, since slots may share one. */
    private fun interfaceTargets(art: UiTheme.Art): List<AnimationTarget> =
        UiSlot.entries
            .mapNotNull { slot -> slot.skin(art)?.let { it to slot.label } }
            .groupBy({ it.first }, { it.second })
            .map { (skinId, slots) ->
                AnimationTarget(
                    skinId = skinId,
                    actions = SkinActionCatalog.ui,
                    label = "$skinId (${slots.joinToString()})",
                    kind = SpriteKind.UI,
                )
            }

    /** A map person is drawn like a shop worker; routes and meetings have no skin of their own. */
    private fun mapTargets(map: FactoryMap, selection: AssetSelection.MapElement): List<AnimationTarget> {
        val id = selection.id
        return when (selection.kind) {
            MapElementKind.BUILDING -> map.buildings.firstOrNull { it.id == id }?.skin
                .toTargets(SkinActionCatalog.building)

            MapElementKind.BELT -> map.belts.firstOrNull { it.id == id }
                ?.let { SkinReferences.beltSkinId(it.skin) }
                .toTargets(SkinActionCatalog.belt)

            MapElementKind.ACTOR -> map.actors.firstOrNull { it.id == id }?.let { actor ->
                val actions = when (actor.kind) {
                    MapActorKind.PERSON -> SkinActionCatalog.worker
                    MapActorKind.VEHICLE -> SkinActionCatalog.vehicle
                }
                actor.skin.toTargets(actions)
            }.orEmpty()

            MapElementKind.PROP -> map.props.firstOrNull { it.id == id }?.skin
                .toTargets(SkinActionCatalog.prop)

            MapElementKind.ROUTE, MapElementKind.MEETING -> emptyList()
        }
    }

    /**
     * Belts fall back to the shared default skin rather than dropping out of the inspector the way
     * a skinless worker does, because a belt always renders and so always needs somewhere to author
     * it. One grid per distinct skin, since a blueprint can carry several belts.
     */
    private fun beltTargets(blueprint: ShopBlueprint?): List<AnimationTarget> =
        blueprint?.conveyorBelts
            ?.map { belt -> SkinReferences.beltSkinId(belt.skin) to belt.id }
            ?.groupBy({ it.first }, { it.second })
            ?.map { (skinId, beltIds) ->
                AnimationTarget(
                    skinId = skinId,
                    actions = SkinActionCatalog.belt,
                    label = "$skinId (${beltIds.joinToString()})",
                )
            }
            .orEmpty()

    private fun String?.toTargets(actions: List<String>): List<AnimationTarget> =
        this?.takeIf(String::isNotBlank)
            ?.let { listOf(AnimationTarget(skinId = it, actions = actions)) }
            .orEmpty()
}
