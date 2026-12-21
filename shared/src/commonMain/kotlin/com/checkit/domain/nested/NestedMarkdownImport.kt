package com.checkit.domain.nested

/**
 * Parses a Markdown document into outline rows for import into a nested list.
 *
 * Mapping:
 * - ATX headings `#`..`######` become items at depths 0..5.
 * - Content after a heading nests under it (base content depth = heading level).
 * - Bullets and ordered markers nest by indentation relative to the section.
 * - `[ ]` / `[x]` task markers become checked/unchecked checkbox items.
 * - Consecutive prose lines form one item; indented prose directly under a
 *   list item joins that item's text.
 * - Fenced code blocks become one literal text item and their contents are
 *   never parsed as list markers.
 * - YAML front matter is ignored.
 *
 * Rows are capped at [MaxPastedOutlineRows] and depth at
 * [MaxPastedOutlineDepth], matching [parseNestedPastedOutline].
 */
fun parseNestedMarkdownOutline(text: String): List<NestedPastedItem> {
    val rawLines = text.split('\n').map { it.trimEnd('\r') }
    val lines = stripFrontMatter(rawLines)
    val rows = ArrayList<NestedPastedItem>()
    val indentStack = ArrayList<Int>()
    var headingDepth: Int? = null
    var lastWasListMarker = false
    var inFence = false
    var fenceMarker = ""
    val fenceLines = ArrayList<String>()

    var paragraphLines = ArrayList<String>()
    var paragraphJoinsPrevious = false

    fun baseContentDepth(): Int = headingDepth?.plus(1) ?: 0

    fun flushParagraph() {
        if (paragraphLines.isEmpty()) return
        val joined = paragraphLines.joinToString(" ")
        paragraphLines = ArrayList()
        if (paragraphJoinsPrevious && rows.isNotEmpty()) {
            val previous = rows[rows.lastIndex]
            rows[rows.lastIndex] = previous.copy(text = (previous.text + " " + joined).trim())
        } else if (rows.size < MaxPastedOutlineRows) {
            rows.add(
                NestedPastedItem(
                    text = joined,
                    depth = baseContentDepth().coerceAtMost(MaxPastedOutlineDepth)
                )
            )
        }
        paragraphJoinsPrevious = false
        lastWasListMarker = false
        indentStack.clear()
    }

    fun addRow(row: NestedPastedItem) {
        if (rows.size >= MaxPastedOutlineRows) return
        rows.add(
            row.copy(depth = row.depth.coerceIn(0, MaxPastedOutlineDepth))
        )
    }

    for (raw in lines) {
        if (rows.size >= MaxPastedOutlineRows) break
        val trimmedStart = raw.trimStart()
        if (inFence) {
            if (trimmedStart.startsWith(fenceMarker)) {
                val content = fenceLines.joinToString("\n").trimEnd('\n')
                if (content.isNotEmpty()) {
                    addRow(
                        NestedPastedItem(
                            text = content,
                            depth = baseContentDepth()
                        )
                    )
                }
                fenceLines.clear()
                inFence = false
                fenceMarker = ""
            } else {
                fenceLines.add(raw)
            }
            continue
        }

        if (trimmedStart.startsWith("```") || trimmedStart.startsWith("~~~")) {
            flushParagraph()
            inFence = true
            fenceMarker = if (trimmedStart.startsWith("```")) "```" else "~~~"
            fenceLines.clear()
            lastWasListMarker = false
            indentStack.clear()
            continue
        }

        if (raw.isBlank()) {
            flushParagraph()
            continue
        }

        val headingLevel = parseAtxHeadingLevel(trimmedStart)
        if (headingLevel != null) {
            flushParagraph()
            val headingText = parseAtxHeadingText(trimmedStart)
            headingDepth = headingLevel - 1
            lastWasListMarker = false
            indentStack.clear()
            if (headingText.isNotEmpty()) {
                addRow(
                    NestedPastedItem(
                        text = headingText,
                        depth = headingLevel - 1
                    )
                )
            }
            continue
        }

        val indent = leadingIndentWidth(raw)
        val trimmed = raw.trim()
        val marker = parsePastedMarker(trimmed)
        if (marker != null) {
            flushParagraph()
            if (marker.text.isEmpty()) continue
            while (indentStack.isNotEmpty() && indent < indentStack.last()) {
                indentStack.removeAt(indentStack.lastIndex)
            }
            val listLevel = when {
                indentStack.isEmpty() -> {
                    indentStack.add(indent)
                    0
                }
                indent > indentStack.last() -> {
                    indentStack.add(indent)
                    indentStack.size - 1
                }
                else -> indentStack.size - 1
            }
            addRow(
                NestedPastedItem(
                    text = marker.text,
                    depth = baseContentDepth() + listLevel,
                    checked = marker.checked
                )
            )
            lastWasListMarker = true
            continue
        }

        if (paragraphLines.isEmpty()) {
            paragraphJoinsPrevious = indent > 0 && lastWasListMarker && rows.isNotEmpty()
        }
        paragraphLines.add(trimmed)
    }
    flushParagraph()
    return rows
}

private fun stripFrontMatter(lines: List<String>): List<String> {
    if (lines.isEmpty() || lines.first().trim() != "---") return lines
    for (index in 1 until lines.size) {
        val trimmed = lines[index].trim()
        if (trimmed == "---" || trimmed == "...") {
            return lines.drop(index + 1)
        }
    }
    return lines
}

private fun parseAtxHeadingLevel(line: String): Int? {
    var count = 0
    while (count < line.length && count < 6 && line[count] == '#') count++
    if (count == 0) return null
    if (count < line.length && !line[count].isWhitespace()) return null
    return count
}

private fun parseAtxHeadingText(line: String): String {
    val level = parseAtxHeadingLevel(line) ?: return ""
    var body = line.substring(level).trim()
    if (body.isNotEmpty()) {
        val withoutClosing = body.trimEnd('#')
        if (withoutClosing.length != body.length &&
            (withoutClosing.isEmpty() || withoutClosing.last().isWhitespace())
        ) {
            body = withoutClosing.trimEnd()
        }
    }
    return body
}
