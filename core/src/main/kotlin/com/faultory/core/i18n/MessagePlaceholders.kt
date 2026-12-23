package com.faultory.core.i18n

import java.text.MessageFormat

private val PLACEHOLDER = Regex("""\{(\d+)""")

/**
 * The argument numbers that [pattern] fills in. Fails on a pattern that `MessageFormat` rejects.
 * A placeholder that an apostrophe quotes is plain text and does not count.
 */
fun messagePlaceholders(pattern: String): Set<Int> =
    PLACEHOLDER.findAll(MessageFormat(pattern).toPattern()).map { it.groupValues[1].toInt() }.toSet()
