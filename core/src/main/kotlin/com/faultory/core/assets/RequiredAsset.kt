package com.faultory.core.assets

/** Reads a file the game cannot start without. A missing or broken one fails with its name. */
fun <T> readRequiredAsset(path: String, resourceReader: (path: String) -> String?, decode: (String) -> T): T {
    val text = checkNotNull(resourceReader(path)) { "Required asset '$path' is missing" }
    return try {
        decode(text)
    } catch (e: IllegalArgumentException) {
        throw IllegalStateException("Required asset '$path' is broken: ${e.message}", e)
    }
}
