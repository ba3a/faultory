package com.faultory.editor.model

import com.faultory.core.content.MachineRecipe
import com.faultory.core.encounters.Condition
import com.faultory.core.encounters.ConditionLibrary
import com.faultory.core.encounters.CountScope
import com.faultory.core.encounters.EncounterCatalog
import com.faultory.core.encounters.EncounterDefinition
import com.faultory.core.encounters.EncounterEffect
import com.faultory.core.encounters.NamedCondition
import com.faultory.core.encounters.ProductQuality
import com.faultory.core.factorymap.MapBuilding
import com.faultory.core.factorymap.MapProp
import com.faultory.core.factorymap.MapSize
import com.faultory.core.factorymap.Stage
import com.faultory.core.shop.PlacedShopObjectKind
import com.faultory.core.shop.TileCoordinate
import com.faultory.core.shop.TileRect
import com.faultory.editor.EditorFixtures
import com.faultory.editor.repository.AssetRepository
import com.faultory.editor.ui.tree.AssetSelection
import com.faultory.editor.ui.tree.CatalogRow
import com.faultory.editor.ui.tree.SelectionBus
import com.faultory.editor.ui.tree.TreeNodeFactories
import com.faultory.editor.validation.ValidationContext
import com.faultory.editor.validation.ValidatorRegistry
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class PlotEditingTest {
    private lateinit var root: Path
    private lateinit var session: EditorSession
    private val document get() = session.document

    @BeforeTest
    fun setUp() {
        SelectionBus.reset()
        root = EditorFixtures.copyToTempDir("plot-editing-")
        session = EditorSession(AssetRepository(root), SelectionBus)
    }

    @AfterTest
    fun tearDown() {
        SelectionBus.reset()
        EditorFixtures.projectOf(root).toFile().deleteRecursively()
    }

    private val encounter = AssetSelection.Encounter("beat")
    private val named = AssetSelection.NamedCondition("done")

    /** Every place that holds a condition, each naming the same one. */
    private fun author(condition: Condition) {
        session.edit { current ->
            val level = current.levelCatalog.levels.first()
            val shop = current.shopCatalog
            current.copy(
                levelCatalog = current.levelCatalog.copy(
                    levels = current.levelCatalog.levels.map {
                        if (it.id == level.id) it.copy(unlockCondition = condition, cleanerSpawnCondition = condition)
                        else it
                    }
                ),
                shopCatalog = shop.copy(
                    workers = shop.workers.map { it.copy(unlockCondition = condition) },
                    machines = shop.machines.map {
                        it.copy(
                            unlockCondition = condition,
                            recipe = MachineRecipe(emptyList(), "wheel", 1f, unlockCondition = condition),
                        )
                    },
                ),
                factoryMap = current.factoryMap.copy(
                    buildings = listOf(
                        MapBuilding("hall", level.id, TileRect(0, 0, 2, 2), "s", listOf(Stage(condition))),
                    ),
                ),
                conditionLibrary = ConditionLibrary(
                    listOf(NamedCondition("done", Condition.Always), NamedCondition("other", condition)),
                ),
                encounterCatalog = EncounterCatalog(
                    listOf(
                        EncounterDefinition("beat", Condition.Always, EncounterEffect.MarkTriggered),
                        EncounterDefinition("chain", condition, EncounterEffect.FireEvent("beat")),
                    )
                ),
            )
        }
    }

    /** The conditions that [author] set, without those of the two entries the tests act on. */
    private fun authored(): Set<Condition> {
        val targets = setOf(
            named,
            encounter,
            AssetSelection.NamedCondition("finished"),
            AssetSelection.Encounter("protest"),
        )
        return document.conditions().filterNot { it.owner in targets }.map { it.condition }.toSet()
    }

    private fun effect() = EncounterCollection.find(document, "chain")!!.effect

    private fun referrers(target: AssetSelection) =
        ReferenceIndex(document).findReferencesTo(target).map { it.source to it.field }.toSet()

    @Test
    fun `the tree lists encounters and named conditions, each with a create row`() {
        session.create(EncounterCollection, "beat")
        session.create(NamedConditionCollection, "done")

        assertEquals(
            listOf(CatalogRow.Entry("beat", encounter), CatalogRow.Create(EncounterCollection)),
            TreeNodeFactories.catalogRows(document, EncounterCollection),
        )
        assertEquals(
            listOf(CatalogRow.Entry("done", named), CatalogRow.Create(NamedConditionCollection)),
            TreeNodeFactories.catalogRows(document, NamedConditionCollection),
        )
        assertTrue(EncounterCollection in CatalogCollection.creatable)
        assertTrue(NamedConditionCollection in CatalogCollection.creatable)
    }

    @Test
    fun `encounters and named conditions are duplicated`() {
        author(Condition.EncounterTriggered("beat"))

        assertIs<DuplicateResult.Success>(session.duplicate(encounter, "beat-2"))
        assertIs<DuplicateResult.Success>(session.duplicate(named, "done-2"))
        assertIs<DuplicateResult.Collision>(session.duplicate(named, "other"))

        assertEquals(EncounterEffect.MarkTriggered, EncounterCollection.find(document, "beat-2")?.effect)
        assertEquals(Condition.Always, NamedConditionCollection.find(document, "done-2")?.body)
    }

    @Test
    fun `an encounter is found and renamed everywhere in one step`() {
        author(Condition.Not(Condition.EncounterTriggered("beat")))
        val original = document
        val found = referrers(encounter)

        assertEquals(document.conditions().size - 2 + 1, found.size)
        assertTrue(AssetSelection.MapElement(MapElementKind.BUILDING, "hall") to "stages[0]" in found)
        assertTrue(AssetSelection.Encounter("chain") to "effect.eventId" in found)

        assertIs<RenameResult.Success>(session.rename(encounter, "protest"))

        assertEquals(setOf<Condition>(Condition.Not(Condition.EncounterTriggered("protest"))), authored())
        assertEquals(EncounterEffect.FireEvent("protest"), effect())
        session.undo()
        assertEquals(original, document)
    }

    @Test
    fun `a named condition is found and renamed everywhere in one step`() {
        author(Condition.Or(listOf(Condition.Ref("done"))))
        val original = document

        assertEquals(document.conditions().size - 2, referrers(named).size)
        assertIs<RenameResult.Success>(session.rename(named, "finished"))

        assertEquals(setOf<Condition>(Condition.Or(listOf(Condition.Ref("finished")))), authored())
        assertIs<RenameResult.NotFound>(session.rename(named, "again"))
        session.undo()
        assertEquals(original, document)
    }

    @Test
    fun `deleting an encounter leaves conditions that never hold, in one step`() {
        author(Condition.EncounterTriggered("beat"))
        val original = document

        assertEquals(DeleteResult.Success, session.delete(encounter))

        assertEquals(setOf<Condition>(Condition.Never), authored())
        assertEquals(EncounterEffect.MarkTriggered, effect())
        session.undo()
        assertEquals(original, document)
    }

    @Test
    fun `deleting a named condition puts its body where it was named`() {
        author(Condition.Ref("done"))
        val original = document

        assertEquals(DeleteResult.Success, session.delete(named))

        assertEquals(setOf<Condition>(Condition.Always), authored())
        assertEquals(listOf("other"), NamedConditionCollection.ids(document))
        session.undo()
        assertEquals(original, document)
    }

    @Test
    fun `renaming a product, worker or machine renames it in conditions`() {
        val worker = document.shopCatalog.workers.first().id
        val machine = document.shopCatalog.machines.first().id
        val product = document.shopCatalog.products.first().id
        author(
            Condition.And(
                listOf(
                    Condition.ProductsShipped(ProductQuality.ANY, CountScope.ALL_LEVELS, product, 1),
                    Condition.ObjectPlaced(PlacedShopObjectKind.WORKER, worker),
                    Condition.ObjectPlaced(PlacedShopObjectKind.MACHINE, machine),
                )
            )
        )
        assertTrue(referrers(AssetSelection.Product(product)).any { it.second == "unlockCondition" })

        session.rename(AssetSelection.Product(product), "new-product")
        session.rename(AssetSelection.Worker(worker), "new-worker")
        session.rename(AssetSelection.Machine(machine), "new-machine")

        val operands = (document.levelCatalog.levels.first().unlockCondition as Condition.And).operands
        assertEquals("new-product", (operands[0] as Condition.ProductsShipped).productId)
        assertEquals("new-worker", (operands[1] as Condition.ObjectPlaced).catalogId)
        assertEquals("new-machine", (operands[2] as Condition.ObjectPlaced).catalogId)
    }

    private fun messages(selection: AssetSelection) = ValidatorRegistry
        .validate(selection, ValidationContext(document, root, selection))
        .map { it.message }

    @Test
    fun `a counter key no condition can read is a warning on its encounter`() {
        fun warnings(counterKey: String): List<String> {
            val encounter = EncounterDefinition("e", Condition.Never, EncounterEffect.IncrementCounter(counterKey))
            session.edit { it.copy(encounterCatalog = EncounterCatalog(listOf(encounter))) }
            return messages(AssetSelection.Encounter("e"))
        }

        assertTrue(warnings("loose").single().contains("no condition can read"))
        assertEquals(emptyList(), warnings("met.__all__.boss"))
    }

    @Test
    fun `unknown ids in conditions and effects are errors`() {
        session.edit {
            it.copy(
                encounterCatalog = EncounterCatalog(
                    listOf(
                        EncounterDefinition(
                            "beat",
                            Condition.And(
                                listOf(
                                    Condition.EncounterTriggered("no-beat"),
                                    Condition.Ref("no-ref"),
                                    Condition.ProductsShipped(
                                        ProductQuality.ANY,
                                        CountScope.ALL_LEVELS,
                                        productId = "no-product",
                                        atLeast = 1,
                                    ),
                                    Condition.ObjectPlaced(PlacedShopObjectKind.MACHINE, "no-machine"),
                                    Condition.LevelCompleted("no-level"),
                                )
                            ),
                            EncounterEffect.FireEvent("no-target"),
                        )
                    )
                )
            )
        }

        val messages = messages(encounter)

        listOf("no-beat", "no-ref", "no-product", "no-machine", "no-level", "no-target").forEach { id ->
            assertTrue(messages.any { "'$id'" in it }, "$id in $messages")
        }
    }

    @Test
    fun `named conditions that name each other are an error`() {
        session.edit {
            it.copy(
                conditionLibrary = ConditionLibrary(
                    listOf(
                        NamedCondition("done", Condition.Ref("other")),
                        NamedCondition("other", Condition.Not(Condition.Ref("done"))),
                    )
                )
            )
        }

        assertTrue(messages(named).any { "itself" in it })
    }

    private fun counted(counterName: String, suffix: String) =
        Condition.CounterAtLeast(counterName, CountScope.ALL_LEVELS, suffix, atLeast = 1)

    private fun beat(condition: Condition, counterKey: String) {
        session.edit {
            val effect = EncounterEffect.IncrementCounter(counterKey)
            it.copy(encounterCatalog = EncounterCatalog(listOf(EncounterDefinition("beat", condition, effect))))
        }
    }

    private val beatCondition get() = document.encounterCatalog.encounters.single().condition
    private val beatKey
        get() = (document.encounterCatalog.encounters.single().effect as EncounterEffect.IncrementCounter).counterKey

    @Test
    fun `renaming a catalog entry renames it in counter suffixes and written keys`() {
        val product = document.shopCatalog.products.first().id
        val worker = document.shopCatalog.workers.first().id
        val level = document.levelCatalog.levels.first().id
        val conditions = listOf(
            counted("production.completed", "product.$product"),
            counted("shipped", "quality.good.product.$product"),
            counted("object.sold", "catalog.$worker"),
        )
        beat(Condition.And(conditions), "shipped.$level.quality.good.product.$product")

        session.rename(AssetSelection.Product(product), "new-product")
        session.rename(AssetSelection.Worker(worker), "new-worker")
        session.rename(AssetSelection.Level(level), "new-level")

        val suffixes = (beatCondition as Condition.And).operands.map { (it as Condition.CounterAtLeast).suffix }
        assertEquals(
            listOf("product.new-product", "quality.good.product.new-product", "catalog.new-worker"),
            suffixes,
        )
        assertEquals("shipped.new-level.quality.good.product.new-product", beatKey)
        assertTrue(referrers(AssetSelection.Product("new-product")).any { it.first == encounter })
    }

    @Test
    fun `renaming a map element renames it in counter suffixes and written keys`() {
        val prop = MapProp("tree", TileCoordinate(0, 0), MapSize(1f, 1f), "s", "#000000")
        session.edit { it.copy(factoryMap = it.factoryMap.copy(props = listOf(prop))) }
        val selection = AssetSelection.MapElement(MapElementKind.PROP, "tree")
        beat(counted("map.elementClicked", "element.tree"), "map.stageChanged.__all__.element.tree")

        assertTrue(referrers(selection).any { it.first == encounter })
        session.rename(selection, "bush")

        assertEquals(counted("map.elementClicked", "element.bush"), beatCondition)
        assertEquals("map.stageChanged.__all__.element.bush", beatKey)
    }

    @Test
    fun `a counter suffix that names nothing is an error`() {
        beat(counted("production.completed", "product.no-product"), "met.__all__.boss")

        assertTrue(messages(encounter).any { "'no-product'" in it })
    }
}
