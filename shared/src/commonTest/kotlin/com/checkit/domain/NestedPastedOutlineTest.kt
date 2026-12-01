package com.checkit.domain

import com.checkit.domain.nested.NestedPastedItem
import com.checkit.domain.nested.parseNestedPastedOutline
import com.checkit.domain.nested.planNestedPastedItems
import kotlin.test.Test
import kotlin.test.assertEquals

/** Pasted Markdown outlines become item rows and subtrees. */
class NestedPastedOutlineTest {

    // --- Parsing ---

    @Test
    fun splitsTrimmedNonBlankLines() {
        val rows = parseNestedPastedOutline("  Milk  \n\n  Eggs\nBread  \n")

        assertEquals(
            listOf("Milk", "Eggs", "Bread"),
            rows.map { it.text }
        )
        assertEquals(listOf(0, 0, 0), rows.map { it.depth })
    }

    @Test
    fun handlesWindowsAndClassicMacLineEndings() {
        assertEquals(
            listOf("One", "Two", "Three"),
            parseNestedPastedOutline("One\r\nTwo\rThree").map { it.text }
        )
    }

    @Test
    fun stripsBulletAndOrderedMarkers() {
        val text = "- Milk\n* Eggs\n+ Bread\n• Jam\n1. Tea\n2) Coffee"

        assertEquals(
            listOf("Milk", "Eggs", "Bread", "Jam", "Tea", "Coffee"),
            parseNestedPastedOutline(text).map { it.text }
        )
    }

    @Test
    fun keepsTextWhoseMarkerHasNoTrailingSpace() {
        assertEquals(
            listOf("-foo", "1.5 cups", "2)bar"),
            parseNestedPastedOutline("-foo\n1.5 cups\n2)bar").map { it.text }
        )
    }

    @Test
    fun dropsMarkerOnlyLines() {
        assertEquals(
            listOf("Real"),
            parseNestedPastedOutline("-\n*\n1.\n2)\nReal").map { it.text }
        )
    }

    @Test
    fun indentationCreatesNesting() {
        val rows = parseNestedPastedOutline(
            """
            - Groceries
              - Milk
              - Eggs
            - Chores
            """.trimIndent()
        )

        assertEquals(
            listOf("Groceries", "Milk", "Eggs", "Chores"),
            rows.map { it.text }
        )
        assertEquals(listOf(0, 1, 1, 0), rows.map { it.depth })
    }

    @Test
    fun deeperIndentAlwaysAddsOneLevel() {
        val text = "- A\n    - B\n        - C\n            - D"

        assertEquals(
            listOf(0, 1, 2, 3),
            parseNestedPastedOutline(text).map { it.depth }
        )
    }

    @Test
    fun tabsCountAsFourColumns() {
        val text = "- A\n\t- B\n\t\t- C"

        assertEquals(
            listOf("A", "B", "C"),
            parseNestedPastedOutline(text).map { it.text }
        )
        assertEquals(listOf(0, 1, 2), parseNestedPastedOutline(text).map { it.depth })
    }

    @Test
    fun dedentPopsToTheMatchingLevel() {
        val text = """
            - A
              - A1
                - A1a
              - A2
            - B
        """.trimIndent()

        assertEquals(
            listOf(0, 1, 2, 1, 0),
            parseNestedPastedOutline(text).map { it.depth }
        )
    }

    @Test
    fun taskMarkersBecomeCheckedState() {
        val rows = parseNestedPastedOutline("- [ ] Milk\n- [x] Eggs\n- [X] Bread\n- Jam")

        assertEquals(listOf("Milk", "Eggs", "Bread", "Jam"), rows.map { it.text })
        assertEquals(listOf(false, true, true, null), rows.map { it.checked })
    }

    @Test
    fun checkboxWithoutMarkerStaysLiteral() {
        val rows = parseNestedPastedOutline("[ ] Milk")

        assertEquals("[ ] Milk", rows.single().text)
        assertEquals(null, rows.single().checked)
    }

    @Test
    fun continuesPreviousBulletWithIndentedProse() {
        val text = """
            - Groceries
              Milk and eggs
              Bread too
            - Chores
        """.trimIndent()

        assertEquals(
            listOf("Groceries Milk and eggs Bread too", "Chores"),
            parseNestedPastedOutline(text).map { it.text }
        )
    }

    @Test
    fun indentedPlainTextAfterPlainRootStaysSeparate() {
        val rows = parseNestedPastedOutline("  Milk\n  Eggs")

        assertEquals(listOf("Milk", "Eggs"), rows.map { it.text })
        assertEquals(listOf(0, 0), rows.map { it.depth })
    }

    @Test
    fun plainRootLineResetsNesting() {
        val text = "- A\n  - A1\nInterlude\n  - B"

        val rows = parseNestedPastedOutline(text)

        assertEquals(listOf("A", "A1", "Interlude", "B"), rows.map { it.text })
        assertEquals(listOf(0, 1, 0, 0), rows.map { it.depth })
    }

    // --- Planning ---

    private fun rowsWithIds(
        rows: List<NestedPastedItem>,
        startPosition: Int = 0
    ): List<com.checkit.domain.nested.NestedListItem> {
        var next = 0
        return planNestedPastedItems(
            documentId = "doc",
            parentId = "parent",
            rows = rows,
            startPosition = startPosition,
            nowMillis = 42L,
            newId = { "id-${++next}" }
        )
    }

    @Test
    fun plansParentLinksAndPositionsInPreOrder() {
        val rows = listOf(
            NestedPastedItem("Groceries", 0),
            NestedPastedItem("Milk", 1),
            NestedPastedItem("Eggs", 1),
            NestedPastedItem("Chores", 0)
        )

        val items = rowsWithIds(rows, startPosition = 5)

        assertEquals(listOf("id-1", "id-2", "id-3", "id-4"), items.map { it.id })
        assertEquals(listOf("parent", "id-1", "id-1", "parent"), items.map { it.parentId })
        assertEquals(listOf(5, 0, 1, 6), items.map { it.position })
        assertEquals(listOf(42L, 42L, 42L, 42L), items.map { it.createdAtMillis })
        assertEquals(listOf(42L, 42L, 42L, 42L), items.map { it.updatedAtMillis })
    }

    @Test
    fun deepRowsAttachToTheirNearestOpenAncestor() {
        val rows = listOf(
            NestedPastedItem("A", 0),
            NestedPastedItem("A1", 1),
            NestedPastedItem("A1a", 2),
            NestedPastedItem("B", 1)
        )

        val items = rowsWithIds(rows)

        assertEquals(listOf("parent", "id-1", "id-2", "id-1"), items.map { it.parentId })
        assertEquals(listOf(0, 0, 0, 1), items.map { it.position })
    }

    @Test
    fun taskRowsEnableTheirCheckbox() {
        val rows = listOf(
            NestedPastedItem("Milk", 0, checked = false),
            NestedPastedItem("Eggs", 0, checked = true),
            NestedPastedItem("Jam", 0, checked = null)
        )

        val items = rowsWithIds(rows)

        assertEquals(listOf(true, true, false), items.map { it.checkboxEnabled })
        assertEquals(listOf(false, true, false), items.map { it.checked })
    }

    @Test
    fun emptyRowsPlanNothing() {
        assertEquals(emptyList(), rowsWithIds(emptyList()))
    }
}
