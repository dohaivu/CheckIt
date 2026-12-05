package com.checkit.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class TagSyncStatus {
    IDLE,
    SYNCING,
    SYNCED,
    OFFLINE,
    ERROR,
}

data class TagSyncState(
    val status: TagSyncStatus = TagSyncStatus.IDLE,
    val lastSyncedAt: Long? = null,
    val message: String? = null,
)

/**
 * Manual tag sync, independent from nested document sync.
 *
 * Tags are one-way: Android force-pushes the local tag set to
 * `users/{userId}/tags`, macOS force-pulls it read-only into Room. There are
 * no automatic triggers; the UI calls [forcePush] from the Tags screen.
 */
interface TagSyncManager {
    val syncState: StateFlow<TagSyncState>

    /**
     * Overwrites the cloud tag set with this device's tags (remote-only tags
     * are deleted). Returns false when the sync could not complete; details
     * are surfaced through [syncState].
     */
    suspend fun forcePush(): Boolean
}

class NoOpTagSyncManager : TagSyncManager {
    private val state = MutableStateFlow(TagSyncState(TagSyncStatus.SYNCED))
    override val syncState: StateFlow<TagSyncState> = state.asStateFlow()
    override suspend fun forcePush(): Boolean = false
}
