package com.checkit.domain.nested

/**
 * One row parsed from pasted outline text. Rows are returned in document
 * (pre-order) order: a row always follows its parent.
 */
data class NestedPastedItem(
    /** Item text: marker removed and trimmed. */
    val text: String,
    /** 0 for roots; every nesting level adds one. */
    val depth: Int,
    /** Null when the line had no task-list marker. */
    val checked: Boolean? = null
)

/** Guards so a hostile paste cannot create thousands of nested rows. */
internal const val MaxPastedOutlineRows = 2_000
internal const val MaxPastedOutlineDepth = 25
private const val TabColumns = 4

private val PASTED_BULLET_MARKERS = charArrayOf('-', '*', '+', '•', '‣', '▪', '◦', '·')
private val PASTED_CHECKBOX = Regex("^\\[([ xX])](?:\\s+|$)")

internal class PastedMarker(val text: String, val checked: Boolean?)

/**
 * Parses pasted Markdown-style outline text into flat pre-order rows.
 *
 * - Lines are trimmed and blank lines dropped.
 * - Bullets (`-`, `*`, `+`, `•`, …) and ordered markers (`1.`, `1)`) are
 *   stripped. A marker not followed by whitespace is kept literally, so
 *   `1.5 cups` and `-foo` survive.
 * - Indentation nests: any deeper indent than the previous marker becomes its
 *   child, an equal indent is a sibling, and a shallower indent pops back to
 *   the nearest level. Tabs count as four columns, so 2-space, 4-space, mixed
 *   and tab-indented lists all work.
 * - Task markers `[ ]` / `[x]` are removed and become
 *   [NestedPastedItem.checked].
 * - Only marker lines nest. An indented non-marker line directly under a
 *   marker line is joined into that item's text (Markdown soft-wrap); any
 *   other non-marker line is a root item.
 * - Rows are capped at [MaxPastedOutlineRows] and depth at
 *   [MaxPastedOutlineDepth].
 */
fun parseNestedPastedOutline(text: String): List<NestedPastedItem> {
    val rows = ArrayList<NestedPastedItem>()
    // Indent width of each open ancestor level, outermost first.
    val indentStack = ArrayList<Int>()
    var lastWasMarker = false

    for (raw in text.split('\n', '\r')) {
        if (rows.size >= MaxPastedOutlineRows) break
        if (raw.isBlank()) continue
        val indent = leadingIndentWidth(raw)
        val trimmed = raw.trim()
        val marker = parsePastedMarker(trimmed)

        if (marker == null) {
            val previous = rows.lastOrNull()
            if (indent > 0 && lastWasMarker && previous != null) {
                // Soft-wrapped prose under a bullet: keep it on the same row.
                rows[rows.lastIndex] = previous.copy(text = previous.text + " " + trimmed)
            } else {
                rows.add(NestedPastedItem(text = trimmed, depth = 0))
                indentStack.clear()
                lastWasMarker = false
            }
            continue
        }

        // Bare markers ("-", "2.") carry no text and are dropped.
        if (marker.text.isEmpty()) continue

        while (indentStack.isNotEmpty() && indent < indentStack.last()) {
            indentStack.removeAt(indentStack.lastIndex)
        }
        val depth: Int
        if (indentStack.isEmpty()) {
            depth = 0
            indentStack.add(indent)
        } else if (indent > indentStack.last()) {
            depth = indentStack.size
            indentStack.add(indent)
        } else {
            depth = indentStack.size - 1
        }
        rows.add(
            NestedPastedItem(
                text = marker.text,
                depth = depth.coerceAtMost(MaxPastedOutlineDepth),
                checked = marker.checked
            )
        )
        lastWasMarker = true
    }
    return rows
}

/**
 * Plans [rows] as fresh items under [parentId] (document root when null), in
 * one pre-order list ready for the repository's subtree insert.
 *
 * Roots start at [startPosition]; children start at 0 within their new parent,
 * matching [planNestedSubtreePaste]. Every row gets a new id from [newId] and
 * [nowMillis] timestamps. Rows with a task marker get `checkboxEnabled = true`
 * and the parsed checked state.
 */
fun planNestedPastedItems(
    documentId: String,
    parentId: String?,
    rows: List<NestedPastedItem>,
    startPosition: Int,
    nowMillis: Long,
    newId: () -> String
): List<NestedListItem> {
    if (rows.isEmpty()) return emptyList()
    val items = ArrayList<NestedListItem>(rows.size)
    // (depth, id) of the open ancestors, outermost first.
    val ancestors = ArrayList<Pair<Int, String>>()
    // Next position per parent id; null keys the pasted roots.
    val nextPosition = HashMap<String?, Int>()
    nextPosition[parentId] = startPosition

    for (row in rows) {
        while (ancestors.isNotEmpty() && ancestors.last().first >= row.depth) {
            ancestors.removeAt(ancestors.lastIndex)
        }
        val parent = ancestors.lastOrNull()?.second ?: parentId
        val position = nextPosition[parent] ?: 0
        val id = newId()
        items.add(
            NestedListItem(
                id = id,
                documentId = documentId,
                parentId = parent,
                position = position,
                text = row.text,
                checkboxEnabled = row.checked != null,
                checked = row.checked == true,
                createdAtMillis = nowMillis,
                updatedAtMillis = nowMillis
            )
        )
        nextPosition[parent] = position + 1
        ancestors.add(row.depth to id)
    }
    return items
}

internal fun leadingIndentWidth(line: String): Int {
    var width = 0
    for (char in line) {
        when (char) {
            ' ' -> width++
            '\t' -> width += TabColumns
            else -> return width
        }
    }
    return width
}

/** Parses a leading bullet/ordered marker and optional task marker. */
internal fun parsePastedMarker(trimmed: String): PastedMarker? {
    if (trimmed.isEmpty()) return null
    val afterMarker: String = if (trimmed[0] in PASTED_BULLET_MARKERS) {
        val rest = trimmed.substring(1)
        if (rest.isNotEmpty() && !rest[0].isWhitespace()) return null
        rest
    } else {
        val digits = trimmed.takeWhile { it.isDigit() }
        if (digits.isEmpty()) return null
        val rest = trimmed.substring(digits.length)
        val separator = rest.firstOrNull() ?: return null
        if (separator != '.' && separator != ')') return null
        val after = rest.substring(1)
        if (after.isNotEmpty() && !after[0].isWhitespace()) return null
        after
    }

    val body = afterMarker.trimStart()
    val checkbox = PASTED_CHECKBOX.find(body)
    if (checkbox != null && checkbox.range.first == 0) {
        return PastedMarker(
            text = body.substring(checkbox.range.last + 1).trim(),
            checked = checkbox.groupValues[1] != " "
        )
    }
    return PastedMarker(text = body.trim(), checked = null)
}
