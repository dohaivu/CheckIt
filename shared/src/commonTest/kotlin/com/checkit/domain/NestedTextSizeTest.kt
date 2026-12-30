package com.checkit.domain

import com.checkit.domain.nested.NestedTextSize
import kotlin.test.Test
import kotlin.test.assertEquals

class NestedTextSizeTest {

    @Test
    fun entriesKeepAppendOnlyPickerOrder() {
        assertEquals(
            listOf(
                NestedTextSize.Small,
                NestedTextSize.Normal,
                NestedTextSize.Medium,
                NestedTextSize.Large,
                NestedTextSize.ExtraLarge,
                NestedTextSize.Huge
            ),
            NestedTextSize.entries
        )
    }

    @Test
    fun persistedNameRoundTripsEveryEntry() {
        NestedTextSize.entries.forEach { size ->
            assertEquals(size, NestedTextSize.valueOf(size.name))
        }
    }
}
