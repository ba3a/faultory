package com.faultory.editor.ui.inspector

import com.faultory.core.audio.ActionCue
import com.faultory.core.audio.ActionLoop
import com.faultory.core.audio.EventSound
import com.faultory.core.audio.InterfaceSoundCue
import com.faultory.core.audio.SoundCatalog
import com.faultory.core.content.BinaryUpgradeTree
import com.faultory.core.content.LevelDefinition
import com.faultory.core.content.MachineSpec
import com.faultory.core.content.TileCorners
import com.faultory.core.content.TileDefinition
import com.faultory.core.content.VisitorDefinition
import com.faultory.core.content.VisitorGroup
import com.faultory.core.content.WaveContent
import com.faultory.core.content.WorkerProfile
import com.faultory.core.content.WorkerRoleProfile
import com.faultory.core.effects.EffectCatalog
import com.faultory.core.effects.EventEffect
import com.faultory.core.encounters.Condition
import com.faultory.core.encounters.EncounterEffect
import com.faultory.core.factorymap.FactoryMap
import com.faultory.core.factorymap.MapBelt
import com.faultory.core.factorymap.MapBuilding
import com.faultory.core.factorymap.MapMeeting
import com.faultory.core.factorymap.MeetingRole
import com.faultory.core.factorymap.MapProp
import com.faultory.core.factorymap.MapRoute
import com.faultory.core.factorymap.RouteStop
import com.faultory.core.factorymap.Stage
import com.faultory.core.shop.ScenerySpec
import com.faultory.core.shop.ShopBlueprint
import com.faultory.core.shop.TerrainPatch
import com.faultory.core.shop.TerrainRegion
import com.faultory.core.shop.TilePin
import com.faultory.core.shop.WallPin
import com.faultory.core.tutorial.HintDefinition
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.serializer
import kotlin.reflect.KClass

enum class CatalogType {
    PRODUCT,
    WORKER,
    MACHINE,
    /** A field that may name either a worker or a machine. */
    UPGRADE_TARGET,
    VISITOR,
    /** A door of the shop that the level names. */
    DOOR,
    LEVEL,
    TERRAIN,
    TILE,
    WALL,
    STYLE,
    ACTOR,
    MEETING,
    ENCOUNTER,
    CONDITION,
    BLUEPRINT,
    /** An action of the actors or the element that the field concerns. */
    ACTION,
    /** A role of the meeting that the same route stop names. */
    MEETING_ROLE,
    COUNTER_NAME,
    /** A breakdown of the counter that the same condition names. */
    COUNTER_SUFFIX,
    /** The key that an effect writes, which may be a new one. */
    COUNTER_KEY,
    SOUND,
    SOUND_LOOP,
    EFFECT,
}

object IdReferenceRegistry {

    private data class Key(val ownerSerialNames: List<String>, val fieldName: String)

    private val map: Map<Key, CatalogType> = buildMap {
        put(key(MachineSpec::class, field = "productIds"), CatalogType.PRODUCT)
        put(key(MachineSpec::class, field = "minimumOperatorWorkerIds"), CatalogType.WORKER)
        put(key(LevelDefinition::class, field = "availableWorkerIds"), CatalogType.WORKER)
        put(key(LevelDefinition::class, field = "availableMachineIds"), CatalogType.MACHINE)
        put(key(LevelDefinition::class, field = "availableUpgradeIds"), CatalogType.UPGRADE_TARGET)
        put(key(LevelDefinition::class, field = "targetProductIds"), CatalogType.PRODUCT)
        put(key(LevelDefinition::class, field = "recommendedNextLevelId"), CatalogType.LEVEL)
        put(key(LevelDefinition::class, field = "supplyingLevelIds"), CatalogType.LEVEL)
        put(key(LevelDefinition::class, field = "shopAssetPath"), CatalogType.BLUEPRINT)
        put(key(MapRoute::class, RouteStop::class, field = "action"), CatalogType.ACTION)
        put(key(MapRoute::class, RouteStop::class, field = "role"), CatalogType.MEETING_ROLE)
        put(key(MapMeeting::class, MeetingRole::class, field = "action"), CatalogType.ACTION)
        put(key(Condition.CounterAtLeast::class, field = "counterName"), CatalogType.COUNTER_NAME)
        put(key(Condition.CounterAtLeast::class, field = "suffix"), CatalogType.COUNTER_SUFFIX)
        put(key(WorkerProfile::class, BinaryUpgradeTree::class, field = "leftUpgradeId"), CatalogType.WORKER)
        put(key(WorkerProfile::class, BinaryUpgradeTree::class, field = "rightUpgradeId"), CatalogType.WORKER)
        put(key(MachineSpec::class, BinaryUpgradeTree::class, field = "leftUpgradeId"), CatalogType.MACHINE)
        put(key(MachineSpec::class, BinaryUpgradeTree::class, field = "rightUpgradeId"), CatalogType.MACHINE)
        put(key(WorkerProfile::class, WorkerRoleProfile::class, field = "acceptedProductIds"), CatalogType.PRODUCT)
        for (corner in listOf("northWest", "northEast", "southEast", "southWest")) {
            put(key(TileDefinition::class, TileCorners::class, field = corner), CatalogType.TERRAIN)
        }
        for (owner in listOf(ShopBlueprint::class, FactoryMap::class)) {
            put(key(owner, ScenerySpec::class, field = "floorTerrain"), CatalogType.TERRAIN)
            put(key(owner, ScenerySpec::class, field = "outsideTerrain"), CatalogType.TERRAIN)
            put(key(owner, ScenerySpec::class, field = "styleId"), CatalogType.STYLE)
            put(key(owner, ScenerySpec::class, TerrainRegion::class, field = "terrain"), CatalogType.TERRAIN)
            put(key(owner, ScenerySpec::class, TerrainPatch::class, field = "terrain"), CatalogType.TERRAIN)
            put(key(owner, ScenerySpec::class, TilePin::class, field = "tileId"), CatalogType.TILE)
            put(key(owner, ScenerySpec::class, WallPin::class, field = "wallId"), CatalogType.WALL)
        }
        put(key(HintDefinition::class, field = "levels"), CatalogType.LEVEL)
        put(key(MapBuilding::class, field = "levelId"), CatalogType.LEVEL)
        put(key(MapBelt::class, field = "fromLevelId"), CatalogType.LEVEL)
        put(key(MapBelt::class, field = "toLevelId"), CatalogType.LEVEL)
        put(key(MapRoute::class, field = "actorIds"), CatalogType.ACTOR)
        for (owner in listOf(MapBuilding::class, MapRoute::class, MapProp::class)) {
            put(key(owner, Stage::class, field = "actorIds"), CatalogType.ACTOR)
            put(key(owner, Stage::class, field = "action"), CatalogType.ACTION)
        }
        put(key(MapRoute::class, RouteStop::class, field = "meetingId"), CatalogType.MEETING)
        put(key(EffectCatalog::class, EventEffect::class, field = "counterName"), CatalogType.COUNTER_NAME)
        put(key(EffectCatalog::class, EventEffect::class, field = "suffix"), CatalogType.COUNTER_SUFFIX)
        put(key(EffectCatalog::class, EventEffect::class, field = "effect"), CatalogType.EFFECT)
        put(key(SoundCatalog::class, field = "beltLoop"), CatalogType.SOUND_LOOP)
        put(key(SoundCatalog::class, field = "roomLoop"), CatalogType.SOUND_LOOP)
        put(key(SoundCatalog::class, EventSound::class, field = "counterName"), CatalogType.COUNTER_NAME)
        put(key(SoundCatalog::class, EventSound::class, field = "suffix"), CatalogType.COUNTER_SUFFIX)
        put(key(SoundCatalog::class, EventSound::class, field = "sound"), CatalogType.SOUND)
        put(key(SoundCatalog::class, InterfaceSoundCue::class, field = "sound"), CatalogType.SOUND)
        put(key(SoundCatalog::class, ActionCue::class, field = "action"), CatalogType.ACTION)
        put(key(SoundCatalog::class, ActionCue::class, field = "sound"), CatalogType.SOUND)
        put(key(SoundCatalog::class, ActionLoop::class, field = "action"), CatalogType.ACTION)
        put(key(SoundCatalog::class, ActionLoop::class, field = "loop"), CatalogType.SOUND_LOOP)
        put(key(VisitorDefinition::class, field = "workerId"), CatalogType.WORKER)
        // A sealed subtype starts a new owner chain, so these hold at any depth.
        put(key(WaveContent.Visitors::class, VisitorGroup::class, field = "kindId"), CatalogType.VISITOR)
        put(key(WaveContent.Visitors::class, VisitorGroup::class, field = "doorId"), CatalogType.DOOR)
        put(key(Condition.LevelCompleted::class, field = "levelId"), CatalogType.LEVEL)
        put(key(Condition.LevelNotCompleted::class, field = "levelId"), CatalogType.LEVEL)
        put(key(Condition.FactoryMetricAtLeast::class, field = "levelId"), CatalogType.LEVEL)
        put(key(Condition.ProductsShipped::class, field = "productId"), CatalogType.PRODUCT)
        put(key(Condition.ObjectPlaced::class, field = "catalogId"), CatalogType.UPGRADE_TARGET)
        put(key(Condition.EncounterTriggered::class, field = "encounterId"), CatalogType.ENCOUNTER)
        put(key(Condition.Ref::class, field = "refId"), CatalogType.CONDITION)
        put(key(EncounterEffect.IncrementCounter::class, field = "counterKey"), CatalogType.COUNTER_KEY)
        put(key(EncounterEffect.FireEvent::class, field = "eventId"), CatalogType.ENCOUNTER)
    }

    fun lookup(ownerSerialNames: List<String>, fieldName: String): CatalogType? {
        return map[Key(ownerSerialNames, fieldName)]
    }

    fun lookupByDescriptors(ownerChain: List<SerialDescriptor>, fieldName: String): CatalogType? {
        return lookup(ownerChain.map { it.serialName.removeSuffix("?") }, fieldName)
    }

    /** The field [field] of the class at the end of the owner chain [owners], outermost first. */
    private fun key(vararg owners: KClass<*>, field: String): Key =
        Key(owners.map { serializer(it.java).descriptor.serialName }, field)
}
