package com.faultory.editor.ui.inspector

import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import com.faultory.editor.validation.IssueFix
import com.faultory.editor.validation.Severity
import com.faultory.editor.validation.ValidationIssue
import com.kotcrab.vis.ui.widget.VisLabel
import com.kotcrab.vis.ui.widget.VisTable
import com.kotcrab.vis.ui.widget.VisTextButton

/** The findings of the selection; [onFix] runs the repair a finding offers. */
class IssuePanel(private val onFix: (IssueFix) -> Unit) {
    val actor: VisTable = VisTable().apply { top().left() }

    fun show(issues: List<ValidationIssue>) {
        actor.clear()
        if (issues.isEmpty()) return
        for (issue in issues) {
            val prefix = when (issue.severity) {
                Severity.ERROR -> "ERROR"
                Severity.WARNING -> "WARN"
                Severity.INFO -> "INFO"
            }
            val field = issue.fieldName?.let { "$it: " } ?: ""
            actor.add(VisLabel("[$prefix] $field${issue.message}")).left().pad(2f)
            issue.fix?.let { fix -> actor.add(fixButton(fix)).left().pad(2f) }
            actor.row()
        }
    }

    private fun fixButton(fix: IssueFix) = VisTextButton(fix.label).apply {
        addListener(object : ChangeListener() {
            override fun changed(event: ChangeEvent?, actor: Actor?) = onFix(fix)
        })
    }

    fun clear() {
        actor.clear()
    }
}
