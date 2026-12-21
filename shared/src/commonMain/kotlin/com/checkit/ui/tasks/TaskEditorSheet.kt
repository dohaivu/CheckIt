package com.checkit.ui.tasks

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.checkit.domain.DailyPlanItem
import com.checkit.domain.DailyPlanItemSource
import com.checkit.domain.DailyPlanItemStatus
import com.checkit.domain.ListItem
import com.checkit.domain.MetricItem
import com.checkit.domain.dailyplan.TaskSessionSummary
import com.checkit.domain.task.RepeatRule
import com.checkit.domain.task.label
import com.checkit.domain.TagItem
import com.checkit.domain.TaskPriority
import com.checkit.domain.TaskStatus
import com.checkit.domain.TaskType
import com.checkit.ui.HabitIcon
import com.checkit.ui.NoteIcon
import com.checkit.ui.TaskIcon
import com.checkit.ui.components.AppEditorBottomSheet
import com.checkit.ui.components.AppHorizontalDivider
import com.checkit.ui.components.AppOutlinedTextField
import com.checkit.ui.components.DailyPlanStatusChips
import com.checkit.ui.components.DatePicker
import com.checkit.ui.components.EditorOverflowMenu
import com.checkit.ui.components.LabelTextField
import com.checkit.ui.components.ListPicker
import com.checkit.ui.components.MarkdownTextField
import com.checkit.ui.components.MarkdownOutputTransformation
import com.checkit.ui.components.MetricsSection
import com.checkit.ui.components.PriorityPicker
import com.checkit.ui.components.RepeatPicker
import com.checkit.ui.components.TagPicker
import com.checkit.ui.components.TimeRangePicker
import com.checkit.ui.isOverdue
import com.checkit.ui.priorityColor
import com.checkit.ui.tasks.views.ContentContainerAlpha
import com.checkit.ui.toDateTimeLabel
import com.checkit.ui.toDurationLabel
import com.checkit.ui.today
import kotlinx.datetime.LocalDate

@Composable
internal fun TaskEditorSheet(
    editor: TaskEditorState,
    availableLists: List<ListItem>,
    availableTags: List<TagItem>,
    actions: TaskEditorActions,
    recentLabels: List<String> = emptyList()
) {
    // A task that is scheduled in My Day is owned by its daily plan entry, so the
    // task-level fields and the footer's item actions become read-only. The daily
    // plan section, the subtask checklist, and the Schedule action stay editable.
    val isScheduledTask = editor is TaskEditorState.TaskForm && editor.dailyPlanItem != null

    AppEditorBottomSheet(
        onDismiss = actions.common.onDismiss,
        modifier = Modifier.fillMaxHeight(0.9f),
        sheetGesturesEnabled = false
    ) {
        TrashedStatusSection(
            isTrashed = editor.isTrashed(),
            onRestore = actions.common.onRestore,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
        )
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 20.dp),
            contentPadding = PaddingValues(top = 6.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            when (editor) {
                is TaskEditorState.TaskForm -> {
                    editor.dailyPlanItem?.let { dailyPlanItem ->
                        item {
                            DailyPlanSection(
                                item = dailyPlanItem,
                                onTimeChange = actions.dailyPlan.onTimeChange,
                                onTitleChange = actions.dailyPlan.onTitleChange,
                                onNoteChange = actions.dailyPlan.onNoteChange,
                                onLabelChange = actions.dailyPlan.onLabelChange,
                                onStatusChange = actions.dailyPlan.onStatus,
                                onDelete = actions.dailyPlan.onDelete,
                                onStartSprint = actions.dailyPlan.onStartSprint,
                                recentLabels = recentLabels,
                                enabled = editor.isFormEditable()
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            AppHorizontalDivider()
                        }
                    }

                    item {
                        TaskFormContent(
                            form = editor,
                            availableLists = availableLists,
                            availableTags = availableTags,
                            recentLabels = recentLabels,
                            onNameChange = actions.task.onNameChange,
                            onListChange = actions.task.onListChange,
                            onDescriptionChange = actions.task.onDescriptionChange,
                            onDoDateChange = actions.task.onDoDateChange,
                            onTimeChange = actions.task.onTimeChange,
                            onPriorityChange = actions.task.onPriorityChange,
                            onRepeatChange = actions.task.onRepeatChange,
                            onSubTaskToggle = actions.subTask.onToggle,
                            onSubTaskAdd = actions.subTask.onAdd,
                            onSubTaskNameChange = actions.subTask.onNameChange,
                            onSubTaskRemove = actions.subTask.onRemove,
                            onSubTaskMove = actions.subTask.onMove,
                            onTagToggle = actions.task.onTagToggle,
                            onLabelChange = actions.task.onLabelChange,
                            onMetricsChange = actions.task.onMetricsChange,
                            onNewTagClick = actions.common.onNewTagClick,
                            enabled = editor.isFormEditable() && !isScheduledTask,
                            actionsEnabled = editor.isFormEditable()
                        )
                    }

                    editor.sessionSummary?.let { summary ->
                        item {
                            AppHorizontalDivider()
                        }
                        item {
                            TaskSessionSummarySection(summary = summary)
                        }
                    }

                    if (editor.createdAtMillis != null || editor.updatedAtMillis != null) {
                        item {
                            TaskMetadataSection(
                                createdAtMillis = editor.createdAtMillis,
                                updatedAtMillis = editor.updatedAtMillis
                            )
                        }
                    }
                }

                is TaskEditorState.NoteForm -> {
                    item {
                        NoteFormContent(
                            form = editor,
                            availableLists = availableLists,
                            availableTags = availableTags,
                            recentLabels = recentLabels,
                            onTitleChange = actions.note.onTitleChange,
                            onContentChange = actions.note.onContentChange,
                            onListChange = actions.note.onListChange,
                            onDateChange = actions.note.onDateChange,
                            onStartTimeChange = actions.note.onStartTimeChange,
                            onTagToggle = actions.note.onTagToggle,
                            onLabelChange = actions.note.onLabelChange,
                            onNewTagClick = actions.common.onNewTagClick,
                            enabled = editor.isFormEditable()
                        )
                    }
                }
            }
        }
        SheetFooter(
            canDelete = editor.canDelete(),
            isTrashed = editor.isTrashed(),
            isPinned = when(editor) {
                is TaskEditorState.TaskForm -> editor.isPinned
                is TaskEditorState.NoteForm -> editor.isPinned
            },
            isAddMode = editor.isAddMode(),
            showAddToMyDay = editor.shouldShowAddToMyDay(),
            isCompletable = editor.isCompletableView(),
            isOpenable = editor.isOpenableView(),
            onSave = actions.common.onSave,
            onAddToMyDay = actions.common.onAddToMyDay,
            onDelete = actions.common.onDelete,
            onDeletePermanently = actions.common.onDeletePermanently,
            onComplete = actions.common.onComplete,
            onReopen = actions.common.onReopen,
            onPinToggle = actions.common.onPinToggle,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            enabled = !isScheduledTask,
            actionsEnabled = editor.isFormEditable()
        )
    }
}

@Composable
private fun TrashedStatusSection(
    isTrashed: Boolean,
    onRestore: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!isTrashed) return
    val colorScheme = MaterialTheme.colorScheme
    val contentColor = colorScheme.onErrorContainer
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colorScheme.errorContainer)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.RestoreFromTrash,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = contentColor
            )
            Text(
                text = "This item is in trash",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = contentColor
            )
            OutlinedButton(onClick = onRestore) {
                Text("Restore")
            }
        }
    }
}

@Composable
private fun SheetFooter(
    canDelete: Boolean,
    isTrashed: Boolean,
    isPinned: Boolean,
    isAddMode: Boolean,
    showAddToMyDay: Boolean,
    isCompletable: Boolean,
    isOpenable: Boolean,
    onSave: () -> Unit,
    onAddToMyDay: () -> Unit,
    onDelete: () -> Unit,
    onDeletePermanently: () -> Unit,
    onComplete: () -> Unit,
    onReopen: () -> Unit,
    onPinToggle: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    actionsEnabled: Boolean = true
) {
    val showPermanentDelete = isTrashed && canDelete
    val showOptionsMenu = enabled && (showPermanentDelete || (!isTrashed && (canDelete || isCompletable || isOpenable)))
    if (!showOptionsMenu && !isAddMode && !showAddToMyDay) return

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (showAddToMyDay) {
            OutlinedButton(onClick = onAddToMyDay, enabled = actionsEnabled) {
                Text("Schedule")
            }
        }
        Spacer(modifier = Modifier.weight(1f))
        if (isAddMode) {
            Button(onClick = onSave) {
                Text("Save")
            }
        }

        if (showOptionsMenu) {
            EditorOverflowMenu { onDismiss ->
                if (!isTrashed && (isCompletable || isOpenable || !isAddMode)) {
                    DropdownMenuItem(
                        text = { Text(if (isPinned) "Unpin" else "Pin") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.PushPin,
                                contentDescription = if (isPinned) "Unpin" else "Pin",
                                tint = if (isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        onClick = {
                            onDismiss()
                            onPinToggle()
                        }
                    )
                }
                if (isCompletable) {
                    DropdownMenuItem(
                        text = { Text("Complete") },
                        leadingIcon = { Icon(Icons.Default.Check, contentDescription = null) },
                        onClick = {
                            onDismiss()
                            onComplete()
                        }
                    )
                }
                if (isOpenable) {
                    DropdownMenuItem(
                        text = { Text("Reopen") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null) },
                        onClick = {
                            onDismiss()
                            onReopen()
                        }
                    )
                }
                if (!isTrashed && canDelete) {
                    DropdownMenuItem(
                        text = { Text("Delete") },
                        leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) },
                        onClick = {
                            onDismiss()
                            onDelete()
                        }
                    )
                }
                if (showPermanentDelete) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = "Delete permanently",
                                color = MaterialTheme.colorScheme.error
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.DeleteForever,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error
                            )
                        },
                        onClick = {
                            onDismiss()
                            onDeletePermanently()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun TaskFormContent(
    form: TaskEditorState.TaskForm,
    availableLists: List<ListItem>,
    availableTags: List<TagItem>,
    onNameChange: (String) -> Unit,
    onListChange: (String) -> Unit,
    onDescriptionChange: (String) -> Unit,
    onDoDateChange: (LocalDate?) -> Unit,
    onTimeChange: (Int?, Int?) -> Unit,
    onPriorityChange: (TaskPriority) -> Unit,
    onRepeatChange: (RepeatRule) -> Unit,
    onSubTaskToggle: (Int) -> Unit,
    onSubTaskAdd: () -> Unit,
    onSubTaskNameChange: (Int, String) -> Unit,
    onSubTaskRemove: (Int) -> Unit,
    onSubTaskMove: (Int, Int) -> Unit,
    onTagToggle: (String) -> Unit,
    onLabelChange: (String) -> Unit,
    onMetricsChange: (List<MetricItem>) -> Unit,
    onNewTagClick: () -> Unit,
    recentLabels: List<String>,
    enabled: Boolean = true,
    actionsEnabled: Boolean = enabled
) {
    val isHabit = form.type == TaskType.Habit
    val namePlaceholder = when (form.type) {
        TaskType.Task -> "What would you like to do?"
        TaskType.Habit -> "What habit do you want to build?"
    }
    // Habits default to every day; the RepeatPicker below narrows it, so keep the
    // summary in sync with whatever rule is chosen there.
    val habitSubtitle =
        if (form.repeatRule.isActive) {
            "${form.repeatRule.label()} · auto-added to My Day"
        } else {
            "Every day · auto-added to My Day"
        }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        LabelTextField(
            value = form.label.orEmpty(),
            onValueChange = onLabelChange,
            recentLabels = recentLabels,
            modifier = Modifier.padding(start = 4.dp),
            placeholder = "Add label",
            enabled = enabled,
            maxWidth = 80.dp
        )

        if (isHabit) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                HabitIcon(
                    completed = form.status == TaskStatus.Completed,
                    color = form.priority.priorityColor()
                )
                Text(
                    text = habitSubtitle,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                PriorityPicker(selected = form.priority, onSelect = onPriorityChange, enabled = enabled)
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TaskIcon(
                    completed = form.status == TaskStatus.Completed,
                    color = form.priority.priorityColor()
                )
                DatePicker(
                    modifier = Modifier.weight(1f),
                    date = form.doDate,
                    onDateChange = onDoDateChange,
                    startTimeMinutes = form.startTimeMinutes,
                    endTimeMinutes = form.endTimeMinutes,
                    onTimeChange = onTimeChange,
                    supportsEndTime = !isHabit,
                    enabled = enabled,
                    isOverdue = form.isOverdue()
                )
                PriorityPicker(selected = form.priority, onSelect = onPriorityChange, enabled = enabled)
            }
        }

        AppOutlinedTextField(
            value = form.name,
            onValueChange = onNameChange,
            textStyle = MaterialTheme.typography.titleLarge.copy(
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold
            ),
            maxLines = 3,
            placeholder = namePlaceholder,
            enabled = enabled,
            isError = form.error != null
        )
        form.error?.let { error ->
            Text(
                text = error,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
        AppOutlinedTextField(
            value = form.description,
            onValueChange = onDescriptionChange,
            textStyle = MaterialTheme.typography.bodyMedium.copy(
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Normal
            ),
            maxLines = 5,
            enabled = enabled,
            outputTransformation = remember { MarkdownOutputTransformation() }
        )

        SubtaskChecklist(
            subtasks = form.subtasks,
            onToggle = onSubTaskToggle,
            onAdd = onSubTaskAdd,
            onNameChange = onSubTaskNameChange,
            onRemove = onSubTaskRemove,
            onMove = onSubTaskMove,
            enabled = actionsEnabled
        )

        MetricsSection(
            metrics = form.metrics,
            enabled = enabled,
            onMetricsChange = onMetricsChange
        )

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            form.listId?.let { listId ->
                ListPicker(
                    selectedListId = listId,
                    lists = availableLists,
                    onListChange = onListChange,
                    enabled = enabled
                )
            }
            TagPicker(
                availableTags = availableTags,
                selectedTagIds = form.selectedTagIds,
                onTagToggle = onTagToggle,
                onNewTagClick = onNewTagClick,
                enabled = enabled
            )
            RepeatPicker(
                selected = form.repeatRule,
                onRepeatChange = onRepeatChange,
                anchorDayOfMonth = form.doDate?.day,
                anchorWeekday = form.doDate?.dayOfWeek,
                enabled = enabled
            )
        }
    }
}

@Composable
private fun DailyPlanSection(
    item: DailyPlanItem?,
    onTimeChange: (Int?, Int?) -> Unit,
    onTitleChange: (String) -> Unit,
    onNoteChange: (String) -> Unit,
    onLabelChange: (String) -> Unit,
    onStatusChange: (DailyPlanItemStatus) -> Unit,
    onDelete: (String) -> Unit,
    onStartSprint: (DailyPlanItem) -> Unit,
    recentLabels: List<String>,
    enabled: Boolean = true
) {
    if (item == null) return
    val colorScheme = MaterialTheme.colorScheme

    val scope = rememberCoroutineScope()
    val dismissState = rememberSwipeToDismissBoxState()

    Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
        LabelTextField(
            value = item.label.orEmpty(),
            onValueChange = onLabelChange,
            recentLabels = recentLabels,
            placeholder = "☀️ MY DAY",
            placeholderStyle = MaterialTheme.typography.labelSmall.copy(
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            ),
            enabled = enabled,
            maxWidth = 120.dp,
            contentPadding = PaddingValues(horizontal = 2.dp, vertical = 2.dp)
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colorScheme.primaryContainer.copy(alpha = 0.2f))
                .border(
                    width = 1.dp,
                    color = colorScheme.primary.copy(alpha = 0.2f),
                    shape = RoundedCornerShape(16.dp)
                )
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                SwipeToDismissBox(
                    state = dismissState,
                    enableDismissFromStartToEnd = enabled,
                    enableDismissFromEndToStart = enabled,
                    onDismiss = { direction ->
                        when (direction) {
                            SwipeToDismissBoxValue.StartToEnd -> onDelete(item.id)
                            SwipeToDismissBoxValue.EndToStart -> {
                                onStatusChange(
                                    if (item.status == DailyPlanItemStatus.Done) {
                                        DailyPlanItemStatus.Planned
                                    } else {
                                        DailyPlanItemStatus.Done
                                    }
                                )
                                scope.launch { dismissState.reset() }
                            }
                            SwipeToDismissBoxValue.Settled -> Unit
                        }
                    },
                    backgroundContent = {
                        val direction = dismissState.dismissDirection
                        val color by animateColorAsState(
                            when (dismissState.targetValue) {
                                SwipeToDismissBoxValue.StartToEnd -> Color.Red.copy(alpha = 0.5f)
                                SwipeToDismissBoxValue.EndToStart -> colorScheme.primary.copy(alpha = 0.5f)
                                else -> Color.Transparent
                            }
                        )

                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(color)
                                .padding(horizontal = 16.dp),
                            contentAlignment = when (direction) {
                                SwipeToDismissBoxValue.StartToEnd -> Alignment.CenterStart
                                SwipeToDismissBoxValue.EndToStart -> Alignment.CenterEnd
                                else -> Alignment.Center
                            }
                        ) {
                            val icon = when (direction) {
                                SwipeToDismissBoxValue.StartToEnd -> Icons.Default.Delete
                                SwipeToDismissBoxValue.EndToStart -> if (item.status == DailyPlanItemStatus.Done) Icons.AutoMirrored.Filled.Undo else Icons.Default.Check
                                else -> null
                            }
                            if (icon != null) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                                )
                            }
                        }
                    },
                    modifier = Modifier.clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TimeRangePicker(
                            startTimeMinutes = item.startTimeMinutes,
                            endTimeMinutes = item.endTimeMinutes,
                            onTimeChange = onTimeChange,
                            modifier = Modifier.weight(1f),
                            enabled = enabled,
                            isOverdue = item.isOverdue(today()),
                            clearEnabled = true
                        )

                        Row(
                            modifier = Modifier.padding(start = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (enabled && item.status != DailyPlanItemStatus.Done) {
                                IconButton(
                                    onClick = { onStartSprint(item) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Bolt,
                                        contentDescription = "Start Focus",
                                        modifier = Modifier.size(18.dp),
                                        tint = colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }

                Column(
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(0.dp)
                ) {
                    if (item.source != DailyPlanItemSource.MyDayNote) {
                        DailyPlanStatusChips(
                            status = item.status,
                            source = item.source,
                            onStatusChange = onStatusChange,
                            enabled = enabled,
                            modifier = Modifier.padding(top = 4.dp, bottom = 6.dp)
                        )
                    }

                    if (enabled || item.title.isNotBlank()) {
                        AppOutlinedTextField(
                            value = item.title,
                            onValueChange = onTitleChange,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = colorScheme.onSurface.copy(alpha = ContentContainerAlpha),
                                fontWeight = FontWeight.SemiBold
                            ),
                            maxLines = 2,
                            enabled = enabled,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    if (enabled || !item.note.isNullOrBlank()) {
                        AppOutlinedTextField(
                            value = item.note.orEmpty(),
                            onValueChange = onNoteChange,
                            textStyle = MaterialTheme.typography.bodySmall.copy(
                                color = colorScheme.onSurface.copy(alpha = ContentContainerAlpha),
                                fontWeight = FontWeight.Normal
                            ),
                            maxLines = 3,
                            enabled = enabled,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TaskSessionSummarySection(
    summary: TaskSessionSummary,
    modifier: Modifier = Modifier
) {
    Text(
        text = buildString {
            append(summary.doneSessions)
            append(if (summary.doneSessions == 1) " session done" else " sessions done")
            append(" · ")
            append(summary.totalMinutes.toDurationLabel())
        },
        modifier = modifier.fillMaxWidth(),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun TaskMetadataSection(
    createdAtMillis: Long?,
    updatedAtMillis: Long?,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        createdAtMillis?.let { millis ->
            MetadataRow(label = "Created", value = millis.toDateTimeLabel())
        }
        updatedAtMillis?.let { millis ->
            MetadataRow(label = "Last updated", value = millis.toDateTimeLabel())
        }
    }
}

@Composable
private fun MetadataRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun NoteFormContent(
    form: TaskEditorState.NoteForm,
    availableLists: List<ListItem>,
    availableTags: List<TagItem>,
    onTitleChange: (String) -> Unit,
    onContentChange: (String) -> Unit,
    onListChange: (String) -> Unit,
    onDateChange: (LocalDate?) -> Unit,
    onStartTimeChange: (Int?) -> Unit,
    onTagToggle: (String) -> Unit,
    onLabelChange: (String) -> Unit,
    onNewTagClick: () -> Unit,
    recentLabels: List<String>,
    enabled: Boolean = true
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        LabelTextField(
            value = form.label.orEmpty(),
            onValueChange = onLabelChange,
            recentLabels = recentLabels,
            placeholder = "Add label",
            enabled = enabled,
            maxWidth = 120.dp
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            NoteIcon(status = form.status)
            DatePicker(
                date = form.date,
                onDateChange = onDateChange,
                startTimeMinutes = form.startTimeMinutes,
                endTimeMinutes = null,
                onTimeChange = { start, _ -> onStartTimeChange(start) },
                supportsEndTime = false,
                enabled = enabled
            )
        }
        AppOutlinedTextField(
            value = form.title,
            onValueChange = onTitleChange,
            textStyle = MaterialTheme.typography.titleLarge.copy(
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold
            ),
            maxLines = 3,
            placeholder = "Note title",
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
            isError = form.error != null
        )
        MarkdownTextField(
            value = form.content,
            onValueChange = onContentChange,
            textStyle = MaterialTheme.typography.bodyMedium.copy(
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Normal
            ),
            minLines = 8,
            maxLines = 10,
            placeholder = "Add more details",
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        )
        form.error?.let { error ->
            Text(
                text = error,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            form.listId?.let { listId ->
                ListPicker(
                    selectedListId = listId,
                    lists = availableLists,
                    onListChange = onListChange,
                    enabled = enabled
                )
            }
            TagPicker(
                availableTags = availableTags,
                selectedTagIds = form.selectedTagIds,
                onTagToggle = onTagToggle,
                onNewTagClick = onNewTagClick,
                enabled = enabled
            )
        }
    }
}

private fun TaskEditorState.isAddMode(): Boolean = when (this) {
    is TaskEditorState.TaskForm -> mode == EditorMode.Add
    is TaskEditorState.NoteForm -> mode == EditorMode.Add
}

private fun TaskEditorState.isTrashed(): Boolean = when (this) {
    is TaskEditorState.TaskForm -> trashedAtMillis != null
    is TaskEditorState.NoteForm -> trashedAtMillis != null
}

private fun TaskEditorState.isFormEditable(): Boolean = when (this) {
    is TaskEditorState.TaskForm -> mode == EditorMode.Add || (mode == EditorMode.Edit && status == TaskStatus.Open && trashedAtMillis == null)
    is TaskEditorState.NoteForm -> mode == EditorMode.Add || (mode == EditorMode.Edit && status == TaskStatus.Open && trashedAtMillis == null)
}

private fun TaskEditorState.canDelete(): Boolean = when (this) {
    is TaskEditorState.TaskForm -> mode != EditorMode.Add
    is TaskEditorState.NoteForm -> mode != EditorMode.Add
}

private fun TaskEditorState.shouldShowAddToMyDay(): Boolean = when (this) {
    is TaskEditorState.TaskForm -> taskId != null && mode != EditorMode.Add && isFormEditable()
    is TaskEditorState.NoteForm -> false
}

private fun TaskEditorState.isCompletableView(): Boolean = when (this) {
    is TaskEditorState.TaskForm -> mode == EditorMode.Edit && status == TaskStatus.Open && trashedAtMillis == null
    is TaskEditorState.NoteForm -> mode == EditorMode.Edit && status == TaskStatus.Open && trashedAtMillis == null
}

private fun TaskEditorState.isOpenableView(): Boolean = when (this) {
    is TaskEditorState.TaskForm -> mode == EditorMode.Edit && status == TaskStatus.Completed && trashedAtMillis == null
    is TaskEditorState.NoteForm -> mode == EditorMode.Edit && status == TaskStatus.Completed && trashedAtMillis == null
}

private fun TaskEditorState.TaskForm.isOverdue(): Boolean {
    return doDate.isOverdue(today(), endTimeMinutes ?: startTimeMinutes, status == TaskStatus.Completed )
}
