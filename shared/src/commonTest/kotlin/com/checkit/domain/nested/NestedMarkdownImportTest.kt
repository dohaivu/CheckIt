package com.checkit.domain.nested

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NestedMarkdownImportTest {
    @Test
    fun headingsMapDirectlyToItemNesting() {
        val rows = parseNestedMarkdownOutline(
            """
            # Project
            Intro paragraph
            ## Tasks
            - First
              - Nested
            ## Notes
            - Last
            """.trimIndent()
        )

        assertEquals(
            listOf(
                "Project" to 0,
                "Intro paragraph" to 1,
                "Tasks" to 1,
                "First" to 2,
                "Nested" to 3,
                "Notes" to 1,
                "Last" to 2
            ),
            rows.map { it.text to it.depth }
        )
    }

    @Test
    fun listsCheckboxesAndParagraphsFollowMarkdownRules() {
        val rows = parseNestedMarkdownOutline(
            """
            # List
            - [ ] open task
              - [x] done task
            1. ordered

            Wrapped
            line

            - another
              continuation under item
            """.trimIndent()
        )

        assertEquals(
            listOf("List", "open task", "done task", "ordered", "Wrapped line", "another continuation under item"),
            rows.map { it.text }
        )
        assertEquals(listOf(0, 1, 2, 1, 1, 1), rows.map { it.depth })
        assertEquals(false, rows[1].checked)
        assertEquals(true, rows[2].checked)
        assertNull(rows[3].checked)
    }

    @Test
    fun fencedCodeBlocksStayLiteral() {
        val rows = parseNestedMarkdownOutline(
            """
            # Code
            ```kotlin
            - not a bullet
            # not a heading
            ```
            - after
            """.trimIndent()
        )

        assertEquals(listOf("Code", "- not a bullet\n# not a heading", "after"), rows.map { it.text })
        assertEquals(listOf(0, 1, 1), rows.map { it.depth })
    }

    @Test
    fun frontMatterIsIgnoredAndDepthIsCapped() {
        val rows = parseNestedMarkdownOutline(
            """
            ---
            title: Ignored
            ---
            # Heading
            """.trimIndent()
        )
        assertEquals(listOf("Heading"), rows.map { it.text })

        val deep = buildString {
            appendLine("# root")
            for (i in 1..35) appendLine("  ".repeat(1) + "- item $i")
        }
        val parsed = parseNestedMarkdownOutline(deep)
        assertTrue(parsed.drop(1).all { it.depth <= MaxPastedOutlineDepth })
    }
}
