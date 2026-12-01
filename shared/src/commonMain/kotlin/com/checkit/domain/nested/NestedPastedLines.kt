package com.checkit.domain.nested

/** Leading bullet glyphs recognized when pasting a plain-text list. */
private val PASTED_BULLET_MARKERS = charArrayOf('-', '*', '+', '•', '‣', '▪', '◦', '·')

/**
 * Splits pasted multi-line text into one item text per line.
 *
 * Each line is trimmed and blank lines are dropped, so pasting a block of
 * text never creates empty rows. Markdown-style list markers ("- ", "* ",
 * "+ ", "1. ", "1) ") are stripped so text copied from a list pastes as
 * plain item text instead of literal prefixes. A line that holds only a
 * marker becomes empty and is dropped.
 *
 * Only whole-line markers are removed: "1.5 cups" and "-foo" are kept
 * verbatim because the marker is not followed by whitespace.
 */
fun nestedItemTextsFromPastedLines(text: String): List<String> =
    text.split('\n', '\r')
        .map { stripPastedListMarker(it.trim()) }
        .filter { it.isNotEmpty() }

private fun stripPastedListMarker(line: String): String {
    if (line.isEmpty()) return line
    if (line[0] in PASTED_BULLET_MARKERS) {
        val rest = line.substring(1)
        return when {
            rest.isEmpty() -> ""
            rest[0].isWhitespace() -> rest.trimStart()
            else -> line
        }
    }
    val digits = line.takeWhile { it.isDigit() }
    if (digits.isEmpty()) return line
    val rest = line.substring(digits.length)
    val marker = rest.firstOrNull() ?: return line
    if (marker != '.' && marker != ')') return line
    val afterMarker = rest.substring(1)
    return when {
        afterMarker.isEmpty() -> ""
        afterMarker[0].isWhitespace() -> afterMarker.trimStart()
        else -> line
    }
}
