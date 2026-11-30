package com.checkit.ui.components

import com.checkit.domain.markdown.MarkdownBlock
import com.checkit.domain.markdown.MarkdownTableAlignment
import com.checkit.domain.markdown.parseMarkdownBlocks

/**
 * Flat, Swift-friendly projection of [parseMarkdownBlocks].
 *
 * The Kotlin sealed hierarchy exports to Objective-C as a protocol plus
 * subclasses, which is awkward to consume from SwiftUI. A single data class with
 * a [kind] discriminator keeps the macOS bridge a plain array. [alignments] uses
 * `"start"` / `"center"` / `"end"` for the same reason.
 */
data class MarkdownBlockDto(
    /** `"text"`, `"table"` or `"code"`. */
    val kind: String,
    /** Verbatim markdown for [kind] = `"text"`, code for `"code"`; empty for tables. */
    val text: String,
    val header: List<String>,
    val alignments: List<String>,
    val rows: List<List<String>>,
    /** Code fence info string (`kotlin`), empty when absent. */
    val language: String,
)

/** Block-level markdown access for the macOS renderer (parity with `MarkdownBody`). */
object MarkdownAppleBridge {
    fun parseBlocks(markdown: String): List<MarkdownBlockDto> =
        parseMarkdownBlocks(markdown).map { block ->
            when (block) {
                is MarkdownBlock.Text -> MarkdownBlockDto(
                    kind = "text",
                    text = block.markdown,
                    header = emptyList(),
                    alignments = emptyList(),
                    rows = emptyList(),
                    language = "",
                )
                is MarkdownBlock.Table -> MarkdownBlockDto(
                    kind = "table",
                    text = "",
                    header = block.header,
                    alignments = block.alignments.map { it.toBridgeValue() },
                    rows = block.rows,
                    language = "",
                )
                is MarkdownBlock.Code -> MarkdownBlockDto(
                    kind = "code",
                    text = block.code,
                    header = emptyList(),
                    alignments = emptyList(),
                    rows = emptyList(),
                    language = block.language,
                )
            }
        }

    private fun MarkdownTableAlignment.toBridgeValue(): String = when (this) {
        MarkdownTableAlignment.Start -> "start"
        MarkdownTableAlignment.Center -> "center"
        MarkdownTableAlignment.End -> "end"
    }
}
