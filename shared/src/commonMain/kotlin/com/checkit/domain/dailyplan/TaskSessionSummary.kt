package com.checkit.domain.dailyplan

/** All-time done session totals for a single task, across every daily plan. */
data class TaskSessionSummary(
    val doneSessions: Int = 0,
    val totalMinutes: Int = 0
)
