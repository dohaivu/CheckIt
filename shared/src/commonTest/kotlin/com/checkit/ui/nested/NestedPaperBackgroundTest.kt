package com.checkit.ui.nested

import com.checkit.ui.tasks.FakeSettingsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class NestedPaperBackgroundTest {

    @Test
    fun fromCodeRoundTripsAllEntriesAndFallsBackToPlain() {
        for (entry in NestedPaperBackground.entries) {
            assertEquals(entry, NestedPaperBackground.fromCode(entry.code))
        }
        assertEquals(NestedPaperBackground.Plain, NestedPaperBackground.fromCode(""))
        assertEquals(NestedPaperBackground.Plain, NestedPaperBackground.fromCode("unknown_style"))
    }

    @Test
    fun settingsRepositoryStoresPaperBackgroundLocally() = runTest {
        val repo = FakeSettingsRepository()
        assertEquals("plain", repo.settings.first().nestedPaperBackgroundCode)

        repo.setNestedPaperBackgroundCode(NestedPaperBackground.DotGrid.code)
        assertEquals(
            NestedPaperBackground.DotGrid,
            NestedPaperBackground.fromCode(repo.settings.first().nestedPaperBackgroundCode)
        )

        repo.setNestedPaperBackgroundCode(NestedPaperBackground.Ruled.code)
        assertEquals("ruled", repo.settings.first().nestedPaperBackgroundCode)
    }
}
