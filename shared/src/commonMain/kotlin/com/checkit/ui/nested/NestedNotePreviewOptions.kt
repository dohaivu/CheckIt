package com.checkit.ui.nested

/**
 * Row note-preview line values. 0 shows the note icon only, -1 is unlimited,
 * and positive values cap the preview at that many lines.
 */
internal const val NestedNotePreviewNone = 0
internal const val NestedNotePreviewUnlimited = -1

/** Default preview lines, matching the rows' previous hard-coded cap. */
internal const val NestedNotePreviewDefault = 2

/** Options offered by the view-options menu: none, line counts, unlimited. */
internal val NestedNotePreviewOptions: List<Int> =
    listOf(
        NestedNotePreviewNone,
        1,
        2,
        3,
        4,
        5,
        6,
        8,
        10,
        15,
        20,
        NestedNotePreviewUnlimited
    )

/** Spoken/full label: "None", "Unlimited", "1 line", "3 lines". */
internal fun nestedNotePreviewLabel(lines: Int): String = when (lines) {
    NestedNotePreviewNone -> "None"
    NestedNotePreviewUnlimited -> "Unlimited"
    1 -> "1 line"
    else -> "$lines lines"
}

/** Compact label for chips and bars: "None", "∞", or the line count. */
internal fun nestedNotePreviewCompactLabel(lines: Int): String = when (lines) {
    NestedNotePreviewNone -> "None"
    NestedNotePreviewUnlimited -> "∞"
    else -> "$lines"
}

/** Line cap for the preview text. Only meaningful when not [NestedNotePreviewNone]. */
internal fun nestedNotePreviewMaxLines(lines: Int): Int =
    if (lines == NestedNotePreviewUnlimited) Int.MAX_VALUE else lines
