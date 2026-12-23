package com.faultory.core.i18n

import com.faultory.core.TestAssets
import java.util.Locale
import kotlin.io.path.exists
import kotlin.io.path.readText

internal val shippedReader: (String) -> String? = { path ->
    TestAssets.root.resolve(path).takeIf { it.exists() }?.readText()
}

/** Loads the shipped languages. Every test that asks [SupportedLocale] needs this first. */
internal fun useShippedLocales() = SupportedLocale.load(shippedReader)

/** Sets up [LocaleManager] over the shipped files. Every test that reaches [Messages] needs this first. */
internal fun useShippedTexts(
    localeTag: String = "",
    translations: CatalogTranslations = CatalogTranslations(shippedReader),
    persist: ((Locale) -> Unit)? = null
) {
    useShippedLocales()
    LocaleManager.init(InterfaceTexts(shippedReader), translations, SupportedLocale.resolve(localeTag), persist)
}
