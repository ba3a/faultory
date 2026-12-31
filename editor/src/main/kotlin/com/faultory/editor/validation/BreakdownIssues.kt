package com.faultory.editor.validation

import com.faultory.editor.ui.inspector.CatalogType
import com.faultory.editor.ui.inspector.FormValues
import com.faultory.editor.ui.inspector.ReferenceChoices
import com.faultory.editor.ui.tree.AssetSelection
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Whether the event [counterName] has the breakdown [suffix], such as `quality.good`. None at all is fine. */
internal fun ReferenceChoices.isKnownBreakdown(
    selection: AssetSelection,
    counterName: String,
    suffix: String?
): Boolean {
    if (suffix.isNullOrBlank()) return true
    val values = FormValues(selection, JsonObject(mapOf("counterName" to JsonPrimitive(counterName))))
    return suffix in ids(CatalogType.COUNTER_SUFFIX, values) || isFreeText(CatalogType.COUNTER_SUFFIX, suffix, values)
}
