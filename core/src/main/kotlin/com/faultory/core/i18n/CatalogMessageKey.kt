package com.faultory.core.i18n

enum class CatalogMessageKey(
    val category: String,
    val field: String
) : MessageKey {
    WORKER_DISPLAYNAME("workers", "displayName"),
    MACHINE_DISPLAYNAME("machines", "displayName"),
    PRODUCT_DISPLAYNAME("products", "displayName"),
    COSTUME_DISPLAYNAME("costumes", "displayName"),
    LEVEL_DISPLAYNAME("levels", "displayName"),
    LEVEL_SUBTITLE("levels", "subtitle"),
    LEVEL_DESCRIPTION("levels", "description"),
    LEVEL_LOCKED_HINT("levels", "lockedHint"),
    WORKER_LOCKED_HINT("workers", "lockedHint"),
    MACHINE_LOCKED_HINT("machines", "lockedHint"),
    WORKER_PURPOSE("workers", "purpose"),
    MACHINE_PURPOSE("machines", "purpose"),
    WORKER_FLAVOUR("workers", "flavour"),
    MACHINE_FLAVOUR("machines", "flavour"),
    /** A text the factory map shows, filed under the `textId` of a route or prop. */
    MAP_TEXT("map", "text"),
    HINT_TEXT("hints", "text");

    override val path: String = "catalog.$category.$field"
}
