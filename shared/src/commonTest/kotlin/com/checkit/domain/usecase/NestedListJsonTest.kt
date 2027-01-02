package com.checkit.domain.usecase

import com.checkit.domain.nested.GuideDot
import com.checkit.domain.nested.NestedDocument
import com.checkit.domain.nested.NestedDocumentTree
import com.checkit.domain.nested.NestedItemNode
import com.checkit.domain.nested.NestedListItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class NestedListJsonTest {

    @Test
    fun testJsonExportRoundTrip() {
        val rootItem = NestedListItem(
            id = "item-1",
            documentId = "doc-1",
            position = 0,
            text = "Root Item",
            block = com.checkit.domain.nested.NestedBlockKind.Paragraph,
            textStyle = com.checkit.domain.nested.NestedTextStyle(bold = true, italic = true),
            textSize = com.checkit.domain.nested.NestedTextSize.Large,
            fontFamily = com.checkit.domain.nested.NestedFontFamily.Hand,
            note = "Some notes",
            label = "🔥 TOP 3",
            checkboxEnabled = true,
            checked = false,
            borderShape = com.checkit.domain.nested.NestedBorderShape.Ticket,
            borderStyle = com.checkit.domain.nested.NestedBorderStyle.Dotted,
            borderColor = com.checkit.domain.nested.NestedColorToken.Green,
            borderWidth = com.checkit.domain.nested.NestedBorderWidth.Thick,
            callout = com.checkit.domain.nested.NestedCalloutStyle.Important,
            calloutTitle = "Read this first",
            calloutIcon = "warning",
            calloutLayout = com.checkit.domain.nested.NestedCalloutLayout.Text,
            guideDot = GuideDot.fromSymbolKey("lightbulb"),
            guideStyle = com.checkit.domain.nested.NestedGuideStyle.Dashed,
            numberingStyle = com.checkit.domain.nested.NestedNumberingStyle.Decimal,
            createdAtMillis = 1000L,
            updatedAtMillis = 2000L
        )
        val childItem = NestedListItem(
            id = "item-2",
            documentId = "doc-1",
            parentId = "item-1",
            position = 0,
            text = "Child Item",
            checkboxEnabled = true,
            checked = true,
            guideDot = "🔥",
            createdAtMillis = 1100L,
            updatedAtMillis = 2100L
        )
        val tree = NestedDocumentTree(
            document = NestedDocument("doc-1", "My Document", 1000L, 2000L, numberingStyle = com.checkit.domain.nested.NestedNumberingStyle.Decimal),
            rootNodes = listOf(
                NestedItemNode(item = rootItem, children = listOf(NestedItemNode(item = childItem)))
            )
        )

        val export = tree.toExport()
        val json = export.toJson()

        assertTrue(json.contains("\"title\": \"My Document\""))
        assertTrue(json.contains("\"text\": \"Root Item\""))
        assertTrue(json.contains("\"label\": \"🔥 TOP 3\""))
        assertTrue(json.contains("\"text\": \"Child Item\""))
        val decoded = NestedDocumentExport.fromJson(json)
        assertEquals("doc-1", decoded.document.id)
        assertEquals("My Document", decoded.document.title)
        assertEquals(1, decoded.items.size)
        assertEquals("Root Item", decoded.items[0].text)
        assertEquals("Paragraph", decoded.items[0].block)
        assertEquals("bold+italic", decoded.items[0].textStyle)
        assertEquals("Large", decoded.items[0].textSize)
        assertEquals("Hand", decoded.items[0].fontFamily)
        assertEquals("🔥 TOP 3", decoded.items[0].label)
        assertEquals("Ticket", decoded.items[0].borderShape)
        assertEquals("Dotted", decoded.items[0].borderStyle)
        assertEquals("Green", decoded.items[0].borderColor)
        assertEquals("Thick", decoded.items[0].borderWidth)
        assertEquals("Important", decoded.items[0].callout)
        assertEquals("Read this first", decoded.items[0].calloutTitle)
        assertEquals("warning", decoded.items[0].calloutIcon)
        assertEquals("Text", decoded.items[0].calloutLayout)
        assertEquals("sym:lightbulb", decoded.items[0].guideDot)
        assertEquals("Dashed", decoded.items[0].guideStyle)
        assertEquals("🔥", decoded.items[0].children[0].guideDot)
        assertEquals("decimal", decoded.items[0].numberingStyle)
        assertEquals("decimal", decoded.document.numberingStyle)
        assertEquals(1, decoded.items[0].children.size)
        assertEquals("Child Item", decoded.items[0].children[0].text)
        assertTrue(decoded.items[0].children[0].checked)
    }

    @Test
    fun testJsonWithoutGuideDotDecodesToNull() {
        val json = """
            {
              "version": 1,
              "exportedAtMillis": 0,
              "document": { "id": "doc-1", "title": "Legacy" },
              "items": [ { "id": "item-1", "text": "Old row", "position": 0 } ]
            }
        """.trimIndent()

        val decoded = NestedDocumentExport.fromJson(json)

        assertEquals("Old row", decoded.items[0].text)
        assertEquals("Outline", decoded.items[0].block)
        assertEquals(null, decoded.items[0].guideDot)
        assertEquals("Solid", decoded.items[0].guideStyle)
        assertEquals(null, decoded.items[0].borderWidth)
        assertEquals("Default", decoded.items[0].fontFamily)
        assertEquals("none", decoded.items[0].numberingStyle)
        assertEquals("none", decoded.document.numberingStyle)
    }

    @Test
    fun testLegacyTextStyleImportsAsNormal() {
        val legacy = NestedItemExportData(
            id = "item-1",
            text = "Legacy",
            textStyle = "Heading",
            textSize = "Unknown"
        )
        val node = legacy.toNestedItemNode(emptyMap())
        assertEquals(com.checkit.domain.nested.NestedTextStyle.Normal, node.item.textStyle)
        assertEquals(com.checkit.domain.nested.NestedTextSize.Normal, node.item.textSize)
    }

    @Test
    fun testUnknownFontFamilyImportsAsDefault() {
        val legacy = NestedItemExportData(
            id = "item-1",
            text = "Legacy",
            fontFamily = "Bogus"
        )
        val node = legacy.toNestedItemNode(emptyMap())
        assertEquals(com.checkit.domain.nested.NestedFontFamily.Default, node.item.fontFamily)
    }

    @Test
    fun testResolveUniqueTitle() {
        val existing = setOf("Groceries", "Project X", "Project X (1)", "Work")

        // New name -> unchanged
        assertEquals("Ideas", resolveUniqueTitle("Ideas", existing))

        // Existing name -> appends (1)
        assertEquals("Groceries (1)", resolveUniqueTitle("Groceries", existing))

        // Case-insensitive existing name -> appends (1)
        assertEquals("groceries (1)", resolveUniqueTitle("groceries", existing))

        // Name with existing (1) -> increments to (2)
        assertEquals("Project X (2)", resolveUniqueTitle("Project X", existing))
        assertEquals("Project X (2)", resolveUniqueTitle("Project X (1)", existing))

        // Blank name -> Untitled Document
        assertEquals("Untitled Document", resolveUniqueTitle("   ", existing))
        assertEquals("Untitled Document (1)", resolveUniqueTitle("   ", existing + "Untitled Document"))
    }

    @Test
    fun testFlattenExportItemsFromHierarchy() {
        val child1 = NestedItemExportData(id = "c1", text = "Child 1")
        val child2 = NestedItemExportData(id = "c2", text = "Child 2")
        val root = NestedItemExportData(id = "r1", text = "Root", children = listOf(child1, child2))

        val flat = flattenExportItems(listOf(root))
        assertEquals(3, flat.size)

        val rootFlat = flat.first { it.id == "r1" }
        assertEquals(null, rootFlat.parentId)
        assertEquals(0, rootFlat.position)

        val c1Flat = flat.first { it.id == "c1" }
        assertEquals("r1", c1Flat.parentId)
        assertEquals(0, c1Flat.position)

        val c2Flat = flat.first { it.id == "c2" }
        assertEquals("r1", c2Flat.parentId)
        assertEquals(1, c2Flat.position)
    }

    @Test
    fun testRemapItemsForImport() {
        val child = NestedItemExportData(id = "item-2", parentId = "item-1", text = "Child")
        val root = NestedItemExportData(id = "item-1", parentId = null, text = "Root")
        val items = listOf(root, child)

        // Without reassigning:
        val kept = remapItemsForImport(items, targetDocumentId = "target-doc", reassignIds = false)
        assertEquals("item-1", kept[0].id)
        assertEquals("item-2", kept[1].id)
        assertEquals("item-1", kept[1].parentId)

        // With reassigning:
        val remapped = remapItemsForImport(items, targetDocumentId = "target-doc", reassignIds = true)
        val newRootId = remapped[0].id
        val newChildId = remapped[1].id

        assertNotEquals("item-1", newRootId)
        assertNotEquals("item-2", newChildId)
        assertEquals(null, remapped[0].parentId)
        assertEquals(newRootId, remapped[1].parentId)
    }

    @Test
    fun highlighterBorderStyleExportsAndImportsByName() {
        val item = NestedListItem(
            id = "item-h",
            documentId = "doc-1",
            position = 0,
            text = "Highlighted",
            borderStyle = com.checkit.domain.nested.NestedBorderStyle.Highlighter,
            createdAtMillis = 1000L,
            updatedAtMillis = 2000L
        )
        val tree = NestedDocumentTree(
            document = NestedDocument("doc-1", "Doc", 1000L, 2000L),
            rootNodes = listOf(NestedItemNode(item = item))
        )

        val export = tree.toExport()
        assertEquals("Highlighter", export.items[0].borderStyle)

        val decoded = NestedDocumentExport.fromJson(export.toJson())
        assertEquals("Highlighter", decoded.items[0].borderStyle)
        assertEquals(
            com.checkit.domain.nested.NestedBorderStyle.Highlighter,
            runCatching {
                com.checkit.domain.nested.NestedBorderStyle.valueOf(decoded.items[0].borderStyle)
            }.getOrDefault(com.checkit.domain.nested.NestedBorderStyle.None)
        )
    }
}
