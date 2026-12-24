package com.faultory.core.theme

/** What the interface font is generated with: [defaults], then every other character of [texts]. */
fun fontCharacters(texts: Iterable<String>, defaults: String): String =
    defaults + (textCharacters(texts) - defaults.toSet()).joinToString("")

/** The characters that [texts] need a glyph for. */
fun textCharacters(texts: Iterable<String>): Set<Char> = buildSet {
    texts.forEach { text -> text.forEach { if (!it.isISOControl()) add(it) } }
}
