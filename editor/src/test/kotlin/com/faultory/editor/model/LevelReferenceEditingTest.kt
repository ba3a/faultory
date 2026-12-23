package com.faultory.editor.model

import com.faultory.core.content.LevelDefinition
import com.faultory.core.content.ProductDefinition
import com.faultory.core.encounters.Condition
import com.faultory.core.factorymap.FactoryMetric
import com.faultory.editor.EditorFixtures
import com.faultory.editor.repository.AssetRepository
import com.faultory.editor.ui.inspector.CatalogType
import com.faultory.editor.ui.inspector.IdReferenceRegistry
import com.faultory.editor.ui.tree.AssetSelection
import com.faultory.editor.validation.LevelValidator
import com.faultory.editor.validation.ValidationContext
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Target products and the level ids inside conditions follow renames, deletes and validation. */
class LevelReferenceEditingTest {
    private lateinit var tempRoot: Path
    private lateinit var repository: AssetRepository
    private lateinit var session: EditorSession
    private var document: EditorDocument
        get() = session.document
        set(value) {
            session.edit { value }
        }

    @BeforeTest
    fun setUp() {
        tempRoot = EditorFixtures.copyToTempDir("level-references")
        repository = AssetRepository(tempRoot)
        session = EditorSession(repository)
        // Without a building every level would carry the map's warning.
        session.create(BuildingCollection, "hall")
    }

    @AfterTest
    fun tearDown() {
        EditorFixtures.projectOf(tempRoot).toFile().deleteRecursively()
    }

    private val level: LevelDefinition get() = document.levelCatalog.levels.single()

    private fun edit(change: (LevelDefinition) -> LevelDefinition) {
        document = document.copy(levelCatalog = document.levelCatalog.copy(levels = listOf(change(level))))
    }

    private fun issueFields(): List<String?> {
        val selection = AssetSelection.Level(level.id)
        return LevelValidator.validate(selection, ValidationContext(document, tempRoot, selection)).map { it.fieldName }
    }

    @Test
    fun `renaming and deleting a product updates the target products`() {
        // A product no recipe makes, so deleting it leaves every machine valid.
        val product = "spare"
        document = document.copy(shopCatalog = document.shopCatalog.copy(
            products = document.shopCatalog.products + ProductDefinition(id = product, saleValue = 1, skin = product)
        ))
        edit { it.copy(targetProductIds = listOf(product)) }
        val references = ReferenceIndex(document).findReferencesTo(AssetSelection.Product(product))
        assertTrue(references.any { it.field == "targetProductIds[0]" })

        session.rename(AssetSelection.Product(product), "renamed")
        assertEquals(listOf("renamed"), level.targetProductIds)

        session.delete(AssetSelection.Product("renamed"))
        assertEquals(emptyList(), level.targetProductIds)
    }

    @Test
    fun `renaming a level rewrites it inside every condition`() {
        val oldId = level.id
        val condition = Condition.Not(Condition.And(listOf(Condition.LevelCompleted(oldId, minStars = 2))))
        val metric = Condition.FactoryMetricAtLeast(FactoryMetric.WORKERS, oldId, 1)
        edit { it.copy(cleanerSpawnCondition = condition, unlockCondition = metric) }
        val references = ReferenceIndex(document).findReferencesTo(AssetSelection.Level(oldId))
        assertTrue(references.map { it.field }.containsAll(listOf("unlockCondition", "cleanerSpawnCondition")))

        session.rename(AssetSelection.Level(oldId), "moved")

        assertEquals(setOf(ConditionId(ConditionIdKind.LEVEL, "moved")), level.cleanerSpawnCondition.ids())
        assertEquals(
            Condition.FactoryMetricAtLeast(FactoryMetric.WORKERS, "moved", 1),
            level.unlockCondition
        )
    }

    @Test
    fun `validation reports unknown targets and unknown level ids in conditions`() {
        edit {
            it.copy(
                targetProductIds = listOf("missing"),
                cleanerSpawnCondition = Condition.Or(listOf(Condition.LevelCompleted("gone")))
            )
        }

        assertEquals(setOf("targetProductIds[0]", "cleanerSpawnCondition"), issueFields().toSet())
    }

    @Test
    fun `the target products picker offers products`() {
        val owner = LevelDefinition.serializer().descriptor

        assertEquals(CatalogType.PRODUCT, IdReferenceRegistry.lookupByDescriptors(listOf(owner), "targetProductIds"))
    }
}
