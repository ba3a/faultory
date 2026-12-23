package com.faultory.editor.i18n

import kotlin.test.Test
import kotlin.test.assertEquals

class TranslationStoreKeysTest {
    @Test
    fun `workers and machines offer their item card text for translation`() {
        for (category in listOf("workers", "machines")) {
            val fields = TranslationStore.keysForCategory(category).map(TranslationStore::leafField)
            assertEquals(listOf("displayName", "lockedHint", "purpose", "flavour").toSet(), fields.toSet(), category)
        }
    }
}
