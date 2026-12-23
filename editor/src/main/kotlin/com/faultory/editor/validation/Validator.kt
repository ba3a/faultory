package com.faultory.editor.validation

import com.faultory.editor.model.EditorDocument
import com.faultory.editor.ui.tree.AssetSelection
import java.nio.file.Path

enum class Severity { ERROR, WARNING, INFO }

data class ValidationIssue(
    val severity: Severity,
    val message: String,
    val fieldName: String? = null,
)

data class ValidationContext(
    val document: EditorDocument,
    val assetsRoot: Path,
    val selection: AssetSelection,
)

interface Validator<S : AssetSelection> {
    fun validate(selection: S, context: ValidationContext): List<ValidationIssue>
}
