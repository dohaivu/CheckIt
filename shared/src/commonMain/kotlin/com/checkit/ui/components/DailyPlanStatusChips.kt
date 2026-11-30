package com.checkit.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.checkit.domain.DailyPlanItemSource
import com.checkit.domain.DailyPlanItemStatus

/**
 * Compact status selector shared by the My Day item editor and the embedded
 * Daily Plan section in the task editor. Notes have no editable status, and
 * reminders stay binary (pending/passed).
 */
@Composable
internal fun DailyPlanStatusChips(
    status: DailyPlanItemStatus,
    source: DailyPlanItemSource,
    onStatusChange: (DailyPlanItemStatus) -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        statusOptions(source).forEach { option ->
            FilterChip(
                selected = status == option.status,
                onClick = { onStatusChange(option.status) },
                label = {
                    Text(
                        text = option.label,
                        style = MaterialTheme.typography.labelSmall
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = option.icon,
                        contentDescription = null,
                        modifier = Modifier.size(12.dp)
                    )
                },
                enabled = enabled,
                shape = RoundedCornerShape(8.dp),
                elevation = null,
                border = null,
                contentPadding = PaddingValues(horizontal = 6.dp),
                modifier = Modifier.height(24.dp)
            )
        }
    }
}

private data class StatusOption(
    val status: DailyPlanItemStatus,
    val label: String,
    val icon: ImageVector
)

private fun statusOptions(source: DailyPlanItemSource): List<StatusOption> = when (source) {
    DailyPlanItemSource.MyDayReminder -> listOf(
        StatusOption(DailyPlanItemStatus.Planned, "Pending", Icons.Default.Schedule),
        StatusOption(DailyPlanItemStatus.Done, "Passed", Icons.Default.TaskAlt)
    )

    DailyPlanItemSource.MyDayNote -> emptyList()

    DailyPlanItemSource.ExistingTask,
    DailyPlanItemSource.MyDayTask -> listOf(
        StatusOption(DailyPlanItemStatus.Planned, "To do", Icons.Default.RadioButtonUnchecked),
        StatusOption(DailyPlanItemStatus.InProgress, "In progress", Icons.Default.PlayArrow),
        StatusOption(DailyPlanItemStatus.Done, "Done", Icons.Default.TaskAlt)
    )
}
