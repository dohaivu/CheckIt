package com.checkit.ui.components

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MarkdownTextFieldStateTest {

    @Test
    fun applyActionUpdatesTextAndSelection() {
        val state = MarkdownTextFieldState("hello")
        state.onValueChange(TextFieldValue("hello world", TextRange(0, 5)), null)

        val updated = state.applyAction(ToolbarAction.Bold, null)

        assertEquals("**hello** world", updated)
        assertEquals("**hello** world", state.value.text)
        assertEquals(TextRange(2, 7), state.value.selection)
    }

    @Test
    fun applyActionClampsMaxLength() {
        val state = MarkdownTextFieldState("abc")
        state.onValueChange(TextFieldValue("abc", TextRange(0, 3)), null)

        val updated = state.applyAction(ToolbarAction.Bold, maxLength = 5)

        assertEquals("**abc", updated)
        assertEquals("**abc", state.value.text)
        assertEquals(5, state.value.selection.end)
    }

    @Test
    fun syncExternalIgnoresEchoAndResetsSelectionOnExternalChange() {
        val state = MarkdownTextFieldState("hello")
        val updated = state.onValueChange(TextFieldValue("hello!", TextRange(2)), null)
        assertEquals("hello!", updated)
        assertEquals(TextRange(2), state.value.selection)

        state.syncExternal("hello!", null)
        assertEquals(TextRange(2), state.value.selection)

        state.syncExternal("other", null)
        assertEquals("other", state.value.text)
        assertEquals(TextRange(5), state.value.selection)
    }

    @Test
    fun unchangedEditReturnsNullButUpdatesSelection() {
        val state = MarkdownTextFieldState("hello")

        val updated = state.applyEdit(MarkdownEdit("hello", 1, 3), null)

        assertNull(updated)
        assertEquals(TextRange(1, 3), state.value.selection)
    }
}
