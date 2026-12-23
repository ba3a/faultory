package com.faultory.editor.validation

import com.faultory.core.graphics.InteractionCatalog
import com.faultory.editor.model.EditorDocument
import com.faultory.editor.ui.tree.AssetSelection
import java.nio.file.Path

enum class Severity { ERROR, WARNING, INFO }

data class ValidationIssue(
    val severity: Severity,
    val message: String,
    val fieldName: String? = null,
    val fix: IssueFix? = null,
)

/** A repair the editor offers beside a finding. */
sealed interface IssueFix {
    val label: String

    data class ProposeBeltRoute(val fromLevelId: String, val toLevelId: String) : IssueFix {
        override val label: String get() = "Propose route"
    }
}

data class ValidationContext(
    val document: EditorDocument,
    val assetsRoot: Path,
    val selection: AssetSelection,
    val interactions: InteractionCatalog = InteractionCatalog(),
)

interface Validator<S : AssetSelection> {
    fun validate(selection: S, context: ValidationContext): List<ValidationIssue>
}
