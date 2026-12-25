package com.faultory.editor.validation

import com.faultory.core.i18n.UiMessageKey
import com.faultory.editor.EditorFixtures
import com.faultory.editor.i18n.InterfaceTextsPage
import com.faultory.editor.model.EditorDocument
import com.faultory.editor.repository.AssetRepository
import com.faultory.editor.ui.tree.AssetSelection
import kotlin.test.Test
import kotlin.test.assertEquals

class InterfaceTextsValidatorTest {
    private val root = EditorFixtures.shippedAssets()
    private val shipped = AssetRepository(root).load()

    @Test
    fun `the shipped texts have no error`() {
        InterfaceTextsPage.groups.forEach { group ->
            assertEquals(emptyList(), validate(shipped, group).filter { it.severity == Severity.ERROR }, group)
        }
    }

    @Test
    fun `a missing text is an error in the fallback language and a warning in others`() {
        assertIssue(Severity.ERROR, "en-US", "")
        assertIssue(Severity.WARNING, "ru", "")
    }

    @Test
    fun `a broken pattern is an error`() {
        assertIssue(Severity.ERROR, "ru", "Цена {0")
        assertIssue(Severity.ERROR, "en-US", "Cost {x}")
    }

    @Test
    fun `different placeholders are an error`() {
        assertIssue(Severity.ERROR, "ru", "Цена")
        assertIssue(Severity.ERROR, "ru", "Цена {1}")
        // An apostrophe quotes the placeholder, so MessageFormat would print it as it is.
        assertIssue(Severity.ERROR, "ru", "Цена '{0}'")
    }

    private fun assertIssue(severity: Severity, tag: String, value: String) {
        val document = InterfaceTextsPage.withText(shipped, tag, UiMessageKey.UPGRADE_COST, value)

        val issues = validate(document, "upgrade")

        assertEquals(listOf(severity to "upgrade.cost ($tag)"), issues.map { it.severity to it.fieldName }, value)
    }

    private fun validate(document: EditorDocument, group: String): List<ValidationIssue> {
        val selection = AssetSelection.InterfaceTexts(group)
        return ValidatorRegistry.validate(selection, ValidationContext(document, root, selection))
    }
}
