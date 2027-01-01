package com.dn0ne.player.app.domain.metadata

import java.text.Normalizer

private val marks = Regex("""\p{M}+""")
private val apostrophes = Regex("""['’‘`]""")
private val separators = Regex("""[^\p{L}\p{N}]+""")

/** The words of a text without case, accents and punctuation. */
internal fun String.words(): List<String> =
    Normalizer.normalize(this, Normalizer.Form.NFKD)
        .replace(marks, "")
        .replace(apostrophes, "")
        .lowercase()
        .split(separators)
        .filter { it.isNotEmpty() }

internal fun String.comparable(): String = words().joinToString("")

/** How much two texts have in common, from 0 to 1. */
internal fun similarity(first: String, second: String): Double {
    val a = first.words()
    val b = second.words()
    if (a.isEmpty() || b.isEmpty()) return if (first.trim() == second.trim()) 1.0 else 0.0
    if (a.joinToString("") == b.joinToString("")) return 1.0

    val remaining = b.toMutableList()
    val common = a.count { remaining.remove(it) }
    return 2.0 * common / (a.size + b.size)
}
