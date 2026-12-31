package com.faultory.core.i18n

import java.util.Locale

object LocaleManager {
    private var interfaceTexts: InterfaceTexts? = null
    private var catalogTranslations: CatalogTranslations? = null
    private var persist: ((Locale) -> Unit)? = null
    private val listeners = mutableListOf<(Locale) -> Unit>()

    var currentLocale: Locale = Locale.ROOT
        private set

    fun init(
        texts: InterfaceTexts,
        translations: CatalogTranslations,
        initialLocale: Locale = SupportedLocale.fallback,
        persist: ((Locale) -> Unit)? = null
    ) {
        this.interfaceTexts = texts
        this.catalogTranslations = translations
        this.persist = persist
        listeners.clear()
        applyLocale(initialLocale, persistChange = false)
    }

    fun interfaceTexts(): InterfaceTexts {
        return interfaceTexts
            ?: error("LocaleManager.init must be called before interface texts are used")
    }

    fun catalogTranslations(): CatalogTranslations {
        return catalogTranslations
            ?: error("LocaleManager.init must be called before catalog translations are used")
    }

    fun setLocale(locale: Locale) {
        applyLocale(locale, persistChange = true)
    }

    fun cycleLocale(step: Int = 1) {
        setLocale(SupportedLocale.next(currentLocale, step))
    }

    fun addListener(listener: (Locale) -> Unit) {
        listeners += listener
    }

    fun removeListener(listener: (Locale) -> Unit) {
        listeners -= listener
    }

    private fun applyLocale(locale: Locale, persistChange: Boolean) {
        currentLocale = locale
        interfaceTexts?.invalidateCache()
        catalogTranslations?.invalidateCache()
        Messages.clearFormats()
        if (persistChange) {
            persist?.invoke(locale)
        }
        listeners.toList().forEach { it(locale) }
    }
}
