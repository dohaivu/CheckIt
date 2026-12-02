package com.checkit.ui.myday

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import checkit.shared.generated.resources.Res
import checkit.shared.generated.resources.cancel
import checkit.shared.generated.resources.sprint_action_break
import checkit.shared.generated.resources.sprint_action_continue
import checkit.shared.generated.resources.sprint_action_discard
import checkit.shared.generated.resources.sprint_action_next_pomodoro
import checkit.shared.generated.resources.sprint_action_pomodoro
import checkit.shared.generated.resources.sprint_action_save
import checkit.shared.generated.resources.sprint_adhoc_placeholder
import checkit.shared.generated.resources.sprint_break_finish_subtitle
import checkit.shared.generated.resources.sprint_break_finish_title
import checkit.shared.generated.resources.sprint_elapsed_summary
import checkit.shared.generated.resources.sprint_finish_subtitle
import checkit.shared.generated.resources.sprint_finish_title
import checkit.shared.generated.resources.sprint_pomodoro_finish_subtitle
import checkit.shared.generated.resources.sprint_pomodoro_finish_title
import checkit.shared.generated.resources.sprint_start
import com.checkit.domain.sprint.SprintState
import com.checkit.domain.TaskItem
import com.checkit.domain.TagItem
import com.checkit.ui.components.AppEditorBottomSheet
import com.checkit.ui.components.AutocompleteTextField
import com.checkit.ui.components.TagPicker
import com.checkit.ui.localizedCompactDateWithDayName
import com.checkit.ui.toClockLabel
import com.checkit.ui.tasks.views.DailyPlanTimelineCard
import com.checkit.ui.tasks.views.SprintButton
import com.checkit.ui.tasks.views.TaskTimelineCard
import com.checkit.ui.toTimeMinutes
import org.jetbrains.compose.resources.stringResource

@Composable
fun SprintCompletionDialog(
    state: SprintState.Finished,
    onSaveSprint: () -> Unit,
    onBreak: () -> Unit,
    onContinue: () -> Unit,
    onStartPomodoro: () -> Unit,
    onDismiss: () -> Unit
) {
    val title = when {
        state.isBreak -> stringResource(Res.string.sprint_break_finish_title)
        state.isPomodoro -> stringResource(Res.string.sprint_pomodoro_finish_title)
        else -> stringResource(Res.string.sprint_finish_title)
    }
    val subtitle = when {
        state.isBreak -> stringResource(Res.string.sprint_break_finish_subtitle)
        state.isPomodoro -> stringResource(Res.string.sprint_pomodoro_finish_subtitle)
        else -> stringResource(Res.string.sprint_finish_subtitle)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text(subtitle)
                if (!state.isBreak) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(
                            Res.string.sprint_elapsed_summary,
                            formatElapsedDuration(state.totalFocusSeconds)
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (state.taskId == null && !state.isBreak) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Goal: ${state.description}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        },
        confirmButton = {
            Column(modifier = Modifier.fillMaxWidth()) {
                when {
                    state.isBreak -> {
                        Button(
                            onClick = onContinue,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(Res.string.sprint_action_next_pomodoro))
                        }
                    }
                    state.isPomodoro -> {
                        Button(
                            onClick = onBreak,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(Res.string.sprint_action_break))
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedButton(
                            onClick = onContinue,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(Res.string.sprint_action_continue))
                        }
                    }
                    else -> {
                        Button(
                            onClick = onStartPomodoro,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(Res.string.sprint_action_pomodoro))
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedButton(
                    onClick = onSaveSprint,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(if (state.isBreak) Res.string.cancel else Res.string.sprint_action_save))
                }

                if (!state.isBreak) {
                    Spacer(modifier = Modifier.height(4.dp))
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(Res.string.sprint_action_discard))
                    }
                }
            }
        },
        dismissButton = null
    )
}

private fun formatElapsedDuration(elapsedSeconds: Int): String {
    val safe = elapsedSeconds.coerceAtLeast(0)
    val mins = safe / 60
    val secs = safe % 60
    return when {
        mins == 0 -> "${secs}s"
        secs == 0 -> "${mins}m"
        else -> "${mins}m ${secs}s"
    }
}

@Composable
fun SprintBar(
    state: SprintState.Running,
    isPaused: Boolean,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val minutes = state.remainingSeconds / 60
    val seconds = state.remainingSeconds % 60
    val timeLabel = "${minutes.toString().padStart(2, '0')}:${seconds.toString().padStart(2, '0')}"
    val progress = ((state.totalSeconds - state.remainingSeconds).toFloat() / state.totalSeconds.toFloat()).coerceIn(0f, 1f)
    val typeLabel = when {
        isPaused -> "Paused"
        state.isBreak -> "Short Break"
        state.isPomodoro -> "Deep Focus"
        else -> "Quick Sprint"
    }

    val containerColor = when {
        isPaused -> MaterialTheme.colorScheme.surfaceContainerHigh
        state.isBreak -> MaterialTheme.colorScheme.secondaryContainer
        state.isPomodoro -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.tertiaryContainer
    }

    val progressColor = when {
        isPaused -> MaterialTheme.colorScheme.onSurfaceVariant
        state.isBreak -> MaterialTheme.colorScheme.secondary
        state.isPomodoro -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.tertiary
    }

    Surface(
        modifier = modifier,
        color = containerColor,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isPaused) 0.5f else 0.3f)
        )
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 280.dp)
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.description,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.Bold
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (!isPaused) {
                            PulsingDot(color = progressColor, size = 10.dp)
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(
                            text = "$typeLabel · ${state.startTimeEpochMillis.toTimeMinutes().toClockLabel()}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Text(
                    text = timeLabel,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                )

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilledIconButton(
                        onClick = if (isPaused) onResume else onPause,
                        modifier = Modifier.size(36.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primary
                        )
                    ) {
                        Icon(
                            if (isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                            contentDescription = if (isPaused) "Resume" else "Pause",
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    FilledTonalIconButton(
                        onClick = onStop,
                        modifier = Modifier.size(36.dp),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer
                        )
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Stop",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(3.dp),
                color = progressColor,
                trackColor = progressColor.copy(alpha = 0.2f),
                strokeCap = StrokeCap.Round
            )
        }
    }
}

@Composable
internal fun PulsingDot(
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 10.dp,
    pulseColors: List<Color> = emptyList(),
    pulseDurationMillis: Int = 1200
) {
    val colors = remember(color, pulseColors) {
        pulseColors.ifEmpty { listOf(color) }
    }
    val pulseDuration = pulseDurationMillis.coerceAtLeast(1)
    val infiniteTransition = rememberInfiniteTransition(label = "PulsingDotTransition")

    // Outer radiating halo scale animation (expands from core size up to 2.2x)
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 2.2f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = pulseDuration, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulseScale"
    )

    // Outer halo alpha animation (fades out as it expands outward)
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.55f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = pulseDuration, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulseAlpha"
    )

    // Subtle inner core breathing alpha (organic live status effect)
    val coreAlpha by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.7f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "coreAlpha"
    )

    // One color per pulse cycle; aligned with the halo's restart boundary.
    val colorProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = colors.size.toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = pulseDuration * colors.size,
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulseColorProgress"
    )
    val targetColor = colors[pulseColorIndex(colorProgress, colors.size)]
    val pulsingColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(durationMillis = PulseColorCrossfadeMillis),
        label = "pulseColor"
    )

    val coreSize = size * 0.6f

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        // Outer radiating halo ring
        Box(
            modifier = Modifier
                .size(coreSize)
                .graphicsLayer {
                    scaleX = pulseScale
                    scaleY = pulseScale
                    alpha = pulseAlpha
                }
                .background(pulsingColor, CircleShape)
        )

        // Inner solid core dot
        Box(
            modifier = Modifier
                .size(coreSize)
                .background(pulsingColor.copy(alpha = coreAlpha), CircleShape)
        )
    }
}

/** Maps an animated color cycle progress to a palette index. */
internal fun pulseColorIndex(progress: Float, colorCount: Int): Int {
    if (colorCount <= 1) return 0
    return progress.toInt().coerceIn(0, colorCount - 1)
}

private const val PulseColorCrossfadeMillis = 200

@Composable
fun QuickSprintSheet(
    suggestedToday: List<SprintChoice>,
    suggestedYesterday: List<SprintChoice>,
    suggestedTasks: List<TaskItem>,
    availableTags: List<TagItem>,
    continueItem: SprintChoice?,
    onStartSprint: (taskId: String?, dailyPlanItemId: String?, description: String, tagIds: List<String>, durationSeconds: Int) -> Unit,
    onStartSprintWithChoice: (SprintChoice, durationSeconds: Int) -> Unit,
    onStartSprintWithTask: (TaskItem, durationSeconds: Int) -> Unit,
    onNewTagClick: () -> Unit = {},
    onDismiss: () -> Unit,
    suggestions: List<String> = emptyList(),
) {
    var text by remember { mutableStateOf("") }
    var selectedTagIds by remember { mutableStateOf(emptySet<String>()) }
    var selectedDurationSeconds by remember { mutableStateOf(300) }
    val durationPresets = remember { listOf(5 to 300, 15 to 900, 25 to 1500, 45 to 2700) }

    AppEditorBottomSheet(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = stringResource(Res.string.sprint_adhoc_placeholder),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            AutocompleteTextField(
                value = text,
                onValueChange = { text = it },
                suggestions = suggestions,
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Normal
                ),
                placeholder = "e.g., Focus on coding",
                modifier = Modifier.fillMaxWidth(),
                maxLines = 1,
                contentPadding = PaddingValues(12.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                durationPresets.forEach { (minutes, seconds) ->
                    FilterChip(
                        selected = selectedDurationSeconds == seconds,
                        onClick = { selectedDurationSeconds = seconds },
                        label = { Text("${minutes}m") }
                    )
                }
            }

            TagPicker(
                availableTags = availableTags,
                selectedTagIds = selectedTagIds,
                onTagToggle = { tagId ->
                    selectedTagIds = if (tagId in selectedTagIds) {
                        selectedTagIds - tagId
                    } else {
                        selectedTagIds + tagId
                    }
                    availableTags.firstOrNull { it.id == tagId }?.let { tag ->
                        text = text.ifEmpty { tag.name }
                    }
                },
                onNewTagClick = onNewTagClick,
                modifier = Modifier.align(Alignment.Start)
            )

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = {
                        onStartSprint(null, null, text, selectedTagIds.toList(), selectedDurationSeconds)
                    },
                    modifier = Modifier.weight(1f),
                    shape = MaterialTheme.shapes.medium
                ) {
                    Icon(Icons.Default.Bolt, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(Res.string.sprint_start))
                }

                if (continueItem != null) {
                    OutlinedButton(
                        onClick = {
                            onStartSprintWithChoice(continueItem, selectedDurationSeconds)
                        },
                        modifier = Modifier.weight(1f),
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Text("Continue Last")
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 450.dp),
            contentPadding = PaddingValues(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (suggestedToday.isNotEmpty()) {
                item { SectionLabel("Today's Plan", modifier = Modifier.padding(horizontal = 16.dp)) }
                items(suggestedToday) { choice ->
                    SprintChoiceCard(
                        choice = choice,
                        onClick = {
                            onStartSprintWithChoice(choice, selectedDurationSeconds)
                        },
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            }

            if (suggestedYesterday.isNotEmpty()) {
                item { SectionLabel("Yesterday's Leftovers", modifier = Modifier.padding(horizontal = 16.dp)) }
                items(suggestedYesterday) { choice ->
                    SprintChoiceCard(
                        choice = choice,
                        onClick = {
                            onStartSprintWithChoice(choice, selectedDurationSeconds)
                        },
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            }

            if (suggestedTasks.isNotEmpty()) {
                item { SectionLabel("Or start with a task", modifier = Modifier.padding(horizontal = 16.dp)) }
                items(suggestedTasks, key = { it.id }) { task ->
                    TaskTimelineCard(
                        task = task,
                        timeLabel = task.doDate?.localizedCompactDateWithDayName() ?: task.list?.title ?: "",
                        trailingContent = {
                            SprintButton(onClick = {
                                onStartSprintWithTask(task, selectedDurationSeconds)
                            })
                        },
                        onClick = {
                            onStartSprintWithTask(task, selectedDurationSeconds)
                        },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(bottom = 4.dp, top = 8.dp)
    )
}

@Composable
private fun SprintChoiceCard(
    choice: SprintChoice,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    when (choice) {
        is SprintChoice.Task -> TaskTimelineCard(
            task = choice.task,
            trailingContent = { SprintButton(onClick = onClick) },
            onClick = onClick,
            modifier = modifier
        )
        is SprintChoice.PlanItem -> {
            val task = choice.task
            if (task != null) {
                TaskTimelineCard(
                    task = task,
                    timeLabel = choice.item.title,
                    trailingContent = { SprintButton(onClick = onClick) },
                    onClick = onClick,
                    modifier = modifier
                )
            } else {
                DailyPlanTimelineCard(
                    item = choice.item,
                    isOverdue = false,
                    trailingContent = { SprintButton(onClick = onClick) },
                    onClick = onClick,
                    modifier = modifier
                )
            }
        }
    }
}
