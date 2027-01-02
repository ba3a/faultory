package com.faultory.editor.ui.inspector

import kotlin.test.assertFalse
import kotlin.test.assertTrue
import com.faultory.core.factorymap.Stage
import com.faultory.core.factorymap.RouteStop
import com.faultory.core.factorymap.Rate
import com.faultory.core.factorymap.MapRoute
import com.faultory.core.factorymap.MapBuilding
import com.faultory.core.factorymap.FactoryMetric
import com.faultory.core.encounters.Condition
import com.faultory.core.content.BinaryUpgradeTree
import com.faultory.core.content.FaultyProductStrategy
import com.faultory.core.content.FixtureProfile
import com.faultory.core.content.LevelDefinition
import com.faultory.core.content.LevelLesson
import com.faultory.core.content.LevelStarThresholds
import com.faultory.core.content.MachineRecipe
import com.faultory.core.content.MachineSpec
import com.faultory.core.content.MachineType
import com.faultory.core.content.Manuality
import com.faultory.core.content.ProductDefinition
import com.faultory.core.content.QaMachineProfile
import com.faultory.core.content.RecipeInput
import com.faultory.core.shop.ScenerySpec
import com.faultory.core.shop.ShopBlueprint
import com.faultory.core.shop.TerrainRegion
import com.faultory.core.shop.TileRect
import com.faultory.editor.repository.EditorJson
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.fail

class ReflectionFormTest {
    @Serializable
    private data class WithMap(val id: String, val shares: Map<String, Int>)

    @Test
    fun `a field without an editor fails by name instead of disappearing`() {
        val failure = assertFailsWith<IllegalStateException> {
            ReflectionForm.editorsFor(WithMap.serializer(), WithMap("a", emptyMap()))
        }

        assertTrue("WithMap.shares" in failure.message.orEmpty(), failure.message)
    }

    @Test
    fun `ProductDefinition produces string and int editors in declared order`() {
        val product = ProductDefinition(
            id = "gear",
            saleValue = 12,
            skin = "product_gear",
        )

        val editors = ReflectionForm.editorsFor(product)

        assertEquals(
            listOf(
                StringEditor("id", "gear"),
                IntEditor("saleValue", 12),
                StringEditor("skin", "product_gear"),
            ),
            editors,
        )
    }

    @Test
    fun `MachineSpec renders enum editors for type and manuality`() {
        val machine = MachineSpec(
            id = "press",
            level = 1,
            type = MachineType.PRODUCER,
            manuality = Manuality.HUMAN_OPERATED,
            skin = "press-skin",
            installCost = 100,
            operationDurationSeconds = 2.5f,
            recipe = MachineRecipe(
                inputs = emptyList(),
                outputProductId = "gear",
                durationSeconds = 2.5f,
            ),
        )

        val editors = ReflectionForm.editorsFor(machine)

        val typeEditor = editors.filterIsInstance<EnumEditor>().single { it.fieldName == "type" }
        val manualityEditor = editors.filterIsInstance<EnumEditor>().single { it.fieldName == "manuality" }

        assertEquals(EnumEditor("type", "PRODUCER", listOf("PRODUCER", "QA", "SECURITY_CAMERA", "FIXTURE")), typeEditor)
        assertEquals(
            EnumEditor("manuality", "HUMAN_OPERATED", listOf("HUMAN_OPERATED", "AUTOMATIC")),
            manualityEditor,
        )
    }

    @Test
    fun `MachineSpec nullable fields with null values produce NullableEditor`() {
        val machine = MachineSpec(
            id = "press",
            level = 1,
            type = MachineType.QA,
            manuality = Manuality.AUTOMATIC,
            skin = "press-skin",
            installCost = 100,
            operationDurationSeconds = 2.5f,
            upgradeTree = null,
            qaProfile = null,
        )

        val editors = ReflectionForm.editorsFor(machine)

        val nullables = editors.filterIsInstance<NullableEditor>()
        assertEquals(
            listOf(
                NullableEditor("upgradeTree") { fail("not opened") },
                NullableEditor("qaProfile") { fail("not opened") },
                NullableEditor("recipe") { fail("not opened") },
            ),
            nullables,
        )
        nullables.forEach { assertEquals(true, it.isNull) }
    }

    @Test
    fun `a machine can be given a fixture profile and lose it again`() {
        val machine = MachineSpec(
            id = "box",
            level = 1,
            type = MachineType.QA,
            manuality = Manuality.AUTOMATIC,
            skin = "box",
            installCost = 15,
            operationDurationSeconds = 1f,
        )
        val original = EditorJson.instance.encodeToJsonElement(MachineSpec.serializer(), machine).jsonObject
        val editors = ReflectionForm.editorsFor(machine)
        val profile = editors.single { it.fieldName == "fixtureProfile" } as SealedEditor
        fun committed() = EditorJson.instance.decodeFromJsonElement(
            MachineSpec.serializer(),
            FormObject(editors, original).json(),
        ).fixtureProfile
        assertEquals(
            listOf(SealedEditor.NONE, "area", "cardboard-box", "coffee-machine", "decoy",
                "leaky-barrel", "paperwork-desk",
                "snack-table"),
            profile.options
        )
        assertEquals(null, committed())

        assertTrue(profile.select("area"))
        (profile.children.single() as IntEditor).value = 12
        assertEquals(FixtureProfile.Area(radiusTiles = 12), committed())
        assertTrue(FormObject(editors, original).objectOf(profile.children.single()) != null)

        assertTrue(profile.select(SealedEditor.NONE))
        assertEquals(null, committed())
    }

    @Test
    fun `MachineSpec nested classes produce ClassEditor with recursive fields`() {
        val machine = MachineSpec(
            id = "press",
            level = 1,
            type = MachineType.PRODUCER,
            manuality = Manuality.HUMAN_OPERATED,
            skin = "press-skin",
            installCost = 100,
            operationDurationSeconds = 2.5f,
            upgradeTree = BinaryUpgradeTree(leftUpgradeId = "press-v2", rightUpgradeId = null),
            recipe = MachineRecipe(
                inputs = listOf(RecipeInput(productId = "gear", quantity = 2)),
                outputProductId = "bolt",
                durationSeconds = 2.5f,
                defectChance = 0.1f,
                faultyProductCapacity = 3,
            ),
            qaProfile = QaMachineProfile(
                inspectionDurationSeconds = 1.5f,
                detectionAccuracy = 0.9f,
                falsePositiveChance = 0.05f,
                faultyProductStrategy = FaultyProductStrategy.DESTROY,
            ),
        )

        val editors = ReflectionForm.editorsFor(machine)

        val upgradeTree = editors.filterIsInstance<NullableEditor>().single { it.fieldName == "upgradeTree" }
        assertEquals(
            listOf(
                IdReferenceEditor("leftUpgradeId", "press-v2", CatalogType.MACHINE, isNullable = true),
                IdReferenceEditor("rightUpgradeId", "", CatalogType.MACHINE, isNullable = true),
            ),
            upgradeTree.children,
        )

        val recipe = editors.filterIsInstance<NullableEditor>().single { it.fieldName == "recipe" }
        assertEquals(
            listOf(
                "inputs",
                "outputProductId",
                "durationSeconds",
                "defectChance",
                "faultyProductCapacity",
                "unlockCondition",
            ),
            recipe.children.map { it.fieldName },
        )
        val inputs = recipe.children.filterIsInstance<ClassListEditor>().single { it.fieldName == "inputs" }
        assertEquals(1, inputs.items.size)
        assertEquals(
            listOf(
                StringEditor("productId", "gear"),
                IntEditor("quantity", 2),
            ),
            inputs.items.single().editors,
        )
        assertEquals(StringEditor("outputProductId", "bolt"), recipe.children.single { it.fieldName == "outputProductId" })
        assertEquals(FloatEditor("durationSeconds", 2.5f), recipe.children.single { it.fieldName == "durationSeconds" })
        assertEquals(FloatEditor("defectChance", 0.1f), recipe.children.single { it.fieldName == "defectChance" })
        assertEquals(IntEditor("faultyProductCapacity", 3), recipe.children.single { it.fieldName == "faultyProductCapacity" })

        val qaProfile = editors.filterIsInstance<NullableEditor>().single { it.fieldName == "qaProfile" }
        assertEquals(
            listOf(
                FloatEditor("inspectionDurationSeconds", 1.5f),
                FloatEditor("detectionAccuracy", 0.9f),
                FloatEditor("falsePositiveChance", 0.05f),
                EnumEditor("faultyProductStrategy", "DESTROY", listOf("DESTROY", "PUT_ON_FREE_TILE", "HAND_TO_PRODUCER")),
            ),
            qaProfile.children,
        )
    }

    @Test
    fun `MachineSpec id-reference list fields produce IdReferenceListEditor`() {
        val machine = MachineSpec(
            id = "press",
            level = 1,
            type = MachineType.QA,
            manuality = Manuality.HUMAN_OPERATED,
            skin = "press-skin",
            productIds = listOf("gear", "bolt"),
            minimumOperatorWorkerIds = listOf("apprentice"),
            installCost = 100,
            operationDurationSeconds = 2.5f,
        )

        val editors = ReflectionForm.editorsFor(machine)

        val productIds = editors.filterIsInstance<IdReferenceListEditor>().single { it.fieldName == "productIds" }
        assertEquals(
            IdReferenceListEditor("productIds", mutableListOf("gear", "bolt"), CatalogType.PRODUCT),
            productIds,
        )

        val operatorIds = editors.filterIsInstance<IdReferenceListEditor>()
            .single { it.fieldName == "minimumOperatorWorkerIds" }
        assertEquals(
            IdReferenceListEditor("minimumOperatorWorkerIds", mutableListOf("apprentice"), CatalogType.WORKER),
            operatorIds,
        )
    }

    @Test
    fun `LevelDefinition availableWorkerIds and availableMachineIds produce IdReferenceListEditor`() {
        val level = LevelDefinition(
            id = "wheel-works",
            shopAssetPath = "shops/wheel-works.json",
            starThresholds = LevelStarThresholds(oneStar = 1, twoStar = 2, threeStar = 3),
            availableWorkerIds = listOf("apprentice", "senior"),
            availableMachineIds = listOf("press", "mill"),
        )

        val editors = ReflectionForm.editorsFor(level)

        val workers = editors.filterIsInstance<IdReferenceListEditor>()
            .single { it.fieldName == "availableWorkerIds" }
        assertEquals(
            IdReferenceListEditor("availableWorkerIds", mutableListOf("apprentice", "senior"), CatalogType.WORKER),
            workers,
        )

        val machines = editors.filterIsInstance<IdReferenceListEditor>()
            .single { it.fieldName == "availableMachineIds" }
        assertEquals(
            IdReferenceListEditor("availableMachineIds", mutableListOf("press", "mill"), CatalogType.MACHINE),
            machines,
        )
    }

    @Test
    fun `a level without a lesson can be given one`() {
        val level = LevelDefinition(
            id = "gear-hall",
            shopAssetPath = "shops/gear-hall.json",
            starThresholds = LevelStarThresholds(oneStar = 1, twoStar = 2, threeStar = 3),
            availableWorkerIds = emptyList(),
            availableMachineIds = emptyList(),
        )
        val original = EditorJson.instance.encodeToJsonElement(LevelDefinition.serializer(), level).jsonObject
        val editors = ReflectionForm.editorsFor(level)

        val lesson = editors.single { it.fieldName == "lesson" } as NullableEditor
        lesson.inflate()
        (lesson.children.single { it.fieldName == "noSabotage" } as BooleanEditor).value = true
        (lesson.children.single { it.fieldName == "defectByProduct" } as IntEditor).value = 3

        val committed = EditorJson.instance.decodeFromJsonElement(
            LevelDefinition.serializer(),
            EditorCommitter.commit(editors, original),
        )
        assertEquals(LevelLesson(noSabotage = true, defectByProduct = 3), committed.lesson)
    }

    @Test
    fun `StringListEditor supports add remove and reorder`() {
        val editor = StringListEditor("ids", mutableListOf("a", "b", "c"))

        editor.add("d")
        assertEquals(listOf("a", "b", "c", "d"), editor.values)

        editor.removeAt(1)
        assertEquals(listOf("a", "c", "d"), editor.values)

        editor.move(0, 2)
        assertEquals(listOf("c", "d", "a"), editor.values)
    }

    @Test
    fun `a blueprint's scenery names terrains, styles and pieces through id-reference pickers`() {
        val blueprint = ShopBlueprint(
            id = "shop",
            qualityThresholdPercent = 90f,
            shiftLengthSeconds = 60f,
            scenery = ScenerySpec(
                floorTerrain = "floor",
                outsideTerrain = "yard",
                regions = listOf(TerrainRegion(TileRect(0, 0, 1, 1), "yard")),
            ),
            conveyorBelts = emptyList(),
        )

        val scenery = ReflectionForm.editorsFor(blueprint).single { it.fieldName == "scenery" } as ClassEditor
        val byName = scenery.children.associateBy { it.fieldName }

        assertEquals(IdReferenceEditor("floorTerrain", "floor", CatalogType.TERRAIN, false), byName["floorTerrain"])
        assertEquals(IdReferenceEditor("styleId", "", CatalogType.STYLE, true), byName["styleId"])
        val regions = byName["regions"] as ClassListEditor
        val regionTerrain = regions.items.single().editors.single { it.fieldName == "terrain" }
        assertEquals(CatalogType.TERRAIN, (regionTerrain as IdReferenceEditor).catalogType)
    }

    @Test
    fun `nullable numbers, texts and choices are edited, and an emptied one commits null`() {
        val rate = Rate(base = 1f, perUnit = 2f)
        val editors = ReflectionForm.editorsFor(Rate.serializer(), rate)
        val metric = editors.single { it.fieldName == "metric" } as OptionalEditor
        val max = editors.single { it.fieldName == "max" } as OptionalEditor
        val original = EditorJson.instance.encodeToJsonElement(Rate.serializer(), rate).jsonObject
        fun committed() = EditorJson.instance.decodeFromJsonElement(
            Rate.serializer(),
            EditorCommitter.commit(editors, original),
        )
        assertEquals(rate, committed())

        assertTrue(metric.apply("WORKERS"))
        assertFalse(max.apply("many"))
        assertTrue(max.apply("4"))
        assertEquals(rate.copy(metric = FactoryMetric.WORKERS, max = 4f), committed())

        metric.apply("")
        max.apply("")
        assertEquals(rate, committed())
    }

    @Test
    fun `a stage keeps its condition, and a new stage gets one`() {
        val building = MapBuilding(
            id = "hall",
            levelId = "wheel-works",
            area = TileRect(0, 0, 2, 2),
            skin = "s",
            stages = listOf(Stage(Condition.LevelCompleted("wheel-works"))),
        )
        val editors = ReflectionForm.editorsFor(MapBuilding.serializer(), building)
        val stages = editors.single { it.fieldName == "stages" } as ClassListEditor
        stages.add()
        val original = EditorJson.instance.encodeToJsonElement(MapBuilding.serializer(), building).jsonObject

        val committed = EditorJson.instance.decodeFromJsonElement(
            MapBuilding.serializer(),
            EditorCommitter.commit(editors, original),
        )

        assertEquals(
            listOf(Condition.LevelCompleted("wheel-works"), Condition.Always),
            committed.stages.map { it.condition },
        )
        assertEquals(listOf(null, null), committed.stages.map { it.actorIds })
        assertEquals(listOf(null, null), committed.stages.map { it.visible })
    }

    @Test
    fun `map fields that name levels, actors and meetings pick from them`() {
        val route = MapRoute("walk", emptyList(), listOf("porter"), Rate(1f), 1, stops = listOf(RouteStop(0)))
        val editors = ReflectionForm.editorsFor(MapRoute.serializer(), route)

        val actors = editors.single { it.fieldName == "actorIds" } as IdReferenceListEditor
        assertEquals(CatalogType.ACTOR, actors.catalogType)
        val stops = editors.single { it.fieldName == "stops" } as ClassListEditor
        val meeting = stops.items.single().editors.single { it.fieldName == "meetingId" } as IdReferenceEditor
        assertEquals(CatalogType.MEETING, meeting.catalogType)
        val original = EditorJson.instance.encodeToJsonElement(MapRoute.serializer(), route).jsonObject
        assertEquals(
            route,
            EditorJson.instance.decodeFromJsonElement(MapRoute.serializer(), EditorCommitter.commit(editors, original)),
        )
    }
}

