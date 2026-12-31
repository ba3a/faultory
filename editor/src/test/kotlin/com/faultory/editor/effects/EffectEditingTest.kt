package com.faultory.editor.effects

import com.faultory.core.assets.AssetPaths
import com.faultory.core.effects.Burst
import com.faultory.core.effects.EffectCatalog
import com.faultory.core.effects.EffectSpec
import com.faultory.core.effects.EventEffect
import com.faultory.core.graphics.SkinActionCatalog
import com.faultory.core.graphics.SpriteKind
import com.faultory.editor.EditorFixtures
import com.faultory.editor.model.EditorSession
import com.faultory.editor.model.RenameResult
import com.faultory.editor.repository.AssetRepository
import com.faultory.editor.ui.inspector.CatalogType
import com.faultory.editor.ui.inspector.FormState
import com.faultory.editor.ui.inspector.FormValues
import com.faultory.editor.ui.inspector.ReferenceChoices
import com.faultory.editor.ui.inspector.SelectionForms
import com.faultory.editor.ui.inspector.animations.AnimationTargets
import com.faultory.editor.ui.tree.AssetSelection
import com.faultory.editor.ui.tree.SelectionBus
import com.faultory.editor.validation.ValidationContext
import com.faultory.editor.validation.ValidatorRegistry
import java.nio.file.Path
import kotlin.io.path.copyTo
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class EffectEditingTest {
    private lateinit var root: Path
    private lateinit var session: EditorSession

    @BeforeTest
    fun setUp() {
        SelectionBus.reset()
        root = EditorFixtures.copyToTempDir("effect-editing-")
        EditorFixtures.shippedAssets().resolve(AssetPaths.effectCatalog)
            .copyTo(root.resolve(AssetPaths.effectCatalog), overwrite = true)
        session = EditorSession(AssetRepository(root), SelectionBus)
    }

    @AfterTest
    fun tearDown() {
        SelectionBus.reset()
        EditorFixtures.projectOf(root).toFile().deleteRecursively()
    }

    private fun issues(change: (EffectCatalog) -> EffectCatalog): List<String> {
        val document = session.document.copy(effectCatalog = change(session.document.effectCatalog))
        return ValidatorRegistry.validate(
            AssetSelection.Effects,
            ValidationContext(document, root, AssetSelection.Effects)
        ).map { it.message }
    }

    @Test
    fun `the shipped effects open in a form, have no findings, and survive a save`() {
        assertTrue(session.document.effectCatalog.effects.isNotEmpty())
        assertEquals(emptyList(), issues { it })
        assertTrue(SelectionForms(session, FormState()).build(AssetSelection.Effects) != null)

        session.edit { it.copy(effectCatalog = it.effectCatalog.copy(eventEffects = emptyList())) }
        session.save()

        assertEquals(session.document.effectCatalog, AssetRepository(root).load().effectCatalog)
    }

    @Test
    fun `an unknown name, a bad colour and an empty time are errors`() {
        val found = issues {
            EffectCatalog(
                effects = listOf(EffectSpec("puff", seconds = 0f, burst = Burst(listOf("red")))),
                eventEffects = listOf(
                    EventEffect("shipped", "puff", suffix = "quality.superb"),
                    EventEffect("no.event", "none")
                )
            )
        }

        assertEquals(
            setOf(
                "'puff': 'red' must be #RRGGBB or #RRGGBBAA",
                "'puff': seconds must be above 0",
                "'shipped' has no breakdown 'quality.superb'",
                "Unknown event 'no.event'",
                "Unknown effect 'none'"
            ),
            found.toSet()
        )
    }

    @Test
    fun `an effect that names a skin gets one grid for it`() {
        val effects = EffectCatalog(
            listOf(EffectSpec("a", skin = "fx_puff"), EffectSpec("b", skin = "fx_puff"), EffectSpec("c", skin = ""))
        )

        val target = AnimationTargets.forSelection(
            selection = AssetSelection.Effects,
            catalog = session.document.shopCatalog,
            blueprints = session.document.blueprints,
            effects = effects
        ).single()

        assertEquals("fx_puff", target.skinId)
        assertEquals("fx_puff (a, b)", target.label)
        assertEquals(SkinActionCatalog.effect, target.actions)
        assertEquals(SpriteKind.EFFECT, target.kind)
    }

    @Test
    fun `an event can pick any effect, and follows a renamed product`() {
        val choices = ReferenceChoices(session.document)
        assertEquals(
            session.document.effectCatalog.effects.map { it.id },
            choices.ids(CatalogType.EFFECT, FormValues(AssetSelection.Effects))
        )

        val product = session.document.shopCatalog.products.first().id
        session.edit {
            val entry = EventEffect("shipped", "x", "product.$product")
            it.copy(effectCatalog = EffectCatalog(eventEffects = listOf(entry)))
        }
        assertIs<RenameResult.Success>(session.rename(AssetSelection.Product(product), "renamed-product"))

        assertEquals("product.renamed-product", session.document.effectCatalog.eventEffects.single().suffix)
    }
}
