package com.checkit.ui.quicknote

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.AnchoredDraggableDefaults
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AddTask
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxDefaults
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.checkit.data.QuickNoteSyncState
import com.checkit.data.QuickNoteSyncStatus
import com.checkit.domain.timer.CountdownDisplay
import com.checkit.domain.timer.CountdownState
import com.checkit.domain.timer.DurationRules
import com.checkit.domain.quicknote.QuickNote
import com.checkit.domain.quicknote.QuickNoteDisplayText
import com.checkit.domain.quicknote.QuickNoteRules
import com.checkit.domain.quicknote.QuickNoteType
import com.checkit.domain.TaskPriority
import com.checkit.ui.components.AiQuickAddBar
import com.checkit.ui.components.SectionLabel
import com.checkit.ui.components.renderInlineMarkdown
import com.checkit.ui.toClockLabel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Clock

/**
 * QuickNote content (banner, list, capture, dialogs) hosted as the second
 * segment of the My Day tab.
 */
@Composable
fun QuickNoteContent(
    viewModel: QuickNoteViewModel,
    modifier: Modifier = Modifier,
    onCopyToDailyPlan: (String) -> Unit = {},
) {
    val state by viewModel.uiState.collectAsState()
    val lifecycleOwner = LocalLifecycleOwner.current
    var selectedNoteId by remember { mutableStateOf<String?>(null) }
    var deletedExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { viewModel.refresh() }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Column(modifier.fillMaxSize()) {
        if (state.isLoading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                LoadingIndicator()
            }
            return
        }
        QuickNoteHeaderBanner(
            syncState = state.syncState,
            onRetry = { viewModel.refresh(force = true) },
        )
        val listState = rememberLazyListState()
        val haptic = LocalHapticFeedback.current
        val currentOnMoveItem by rememberUpdatedState(viewModel::moveDragging)
        val currentOnMoveComplete by rememberUpdatedState(viewModel::commitDrag)

        val dragDropState = rememberQuickNoteDragDropState(listState) { from, to ->
            // NEXT notes occupy LazyColumn indices 0..visibleNext.lastIndex
            // (no leading header item), so Lazy indices map directly to ViewModel indices.
            currentOnMoveItem(from, to)
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .weight(1f)
                .padding(horizontal = 12.dp)
                .pointerInput(dragDropState, selectedNoteId) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { offset ->
                            dragDropState.onDragStart(offset, selectedNoteId)
                            if (dragDropState.isDragging) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                        },
                        onDragEnd = {
                            dragDropState.onDragInterrupted()
                            currentOnMoveComplete()
                        },
                        onDragCancel = {
                            dragDropState.onDragInterrupted()
                            viewModel.cancelDrag()
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            dragDropState.onDrag(dragAmount)
                        }
                    )
                },
            contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (state.visibleNext.isEmpty()) {
                item(key = "empty-next") {
                    Text(
                        "Nothing here. Capture a thought below.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
            }
            itemsIndexed(state.visibleNext, key = { _, note -> "next-${note.id}" }) { _, note ->
                DraggableQuickNoteRow(
                    dragDropState = dragDropState,
                    key = "next-${note.id}"
                ) {
                    NextRow(
                        note = note,
                        selected = note.id == selectedNoteId,
                        countdown = state.countdown,
                        onSelect = {
                            selectedNoteId = if (selectedNoteId == note.id) null else note.id
                        },
                        onDeleteSwipe = { viewModel.swipeRight(note.id) },
                        onReminderSwipe = { viewModel.openReminderPicker(note.id) },
                        onCountdownClick = {
                            if (state.countdown is CountdownState.Running) viewModel.stopCountdown()
                            else viewModel.openCountdownPicker(note.id)
                        },
                        onCopyToDailyPlan = onCopyToDailyPlan,
                        onPriorityClick = { viewModel.togglePriority(note) },
                        onImageClick = viewModel::openImagePreview,
                    )
                }
            }
            item(key = "header-deleted") {
                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .clickable { deletedExpanded = !deletedExpanded }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteSweep,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    )
                    SectionLabel("TO BE DELETED")
                    if (state.toBeDeleted.isNotEmpty()) {
                        Text(
                            "(${state.toBeDeleted.size})",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Icon(
                        imageVector = if (deletedExpanded) Icons.Default.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "Toggle deleted notes",
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    )
                }
                Spacer(Modifier.height(8.dp))
            }
            if (deletedExpanded) {
                if (state.toBeDeleted.isEmpty()) {
                    item(key = "empty-deleted") {
                        Text(
                            "Deleted notes disappear after 24 hours.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                    }
                }
                items(state.toBeDeleted, key = { "deleted-${it.id}" }) { note ->
                    DeletedRow(
                        note = note,
                        onDeleteSwipe = { viewModel.deletePermanently(note.id) },
                        onRestoreSwipe = { viewModel.restore(note.id) },
                        onImageClick = viewModel::openImagePreview
                    )
                }
            }
            item(key = "bottom-spacer") { Spacer(Modifier.height(16.dp)) }
        }
        QuickCaptureBar(
            input = state.input,
            onInputChange = viewModel::updateInput,
            onSubmit = viewModel::submitInput,
            onCameraClick = viewModel::onCameraClick,
        )
    }

    if (state.reminderPickerId != null) {
        AlertDialog(
            onDismissRequest = viewModel::dismissReminderPicker,
            title = {
                Text(
                    "Remind Me Later",
                    style = MaterialTheme.typography.headlineSmall
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        "Note stays in Next and moves to top when reminded.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DurationPresetChip("15m", viewModel::setReminder15Min)
                        DurationPresetChip("30m", viewModel::setReminder30Min)
                        DurationPresetChip("1h", viewModel::setReminder1Hour)
                    }
                }
            },
            confirmButton = {},
            dismissButton = null,
        )
    }

    if (state.countdownPickerId != null) {
        AlertDialog(
            onDismissRequest = viewModel::dismissCountdownPicker,
            title = {
                Text(
                    "Start Countdown",
                    style = MaterialTheme.typography.headlineSmall
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        "Shows a live timer in the notification.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DurationPresetChip("5m") {
                            viewModel.startCountdownWithDuration(DurationRules.MIN_5_MILLIS)
                        }
                        DurationPresetChip("10m") {
                            viewModel.startCountdownWithDuration(DurationRules.MIN_10_MILLIS)
                        }
                        DurationPresetChip("15m") {
                            viewModel.startCountdownWithDuration(DurationRules.MIN_15_MILLIS)
                        }
                        DurationPresetChip("30m") {
                            viewModel.startCountdownWithDuration(DurationRules.MIN_30_MILLIS)
                        }
                        DurationPresetChip("1h") {
                            viewModel.startCountdownWithDuration(DurationRules.HOUR_1_MILLIS)
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = null,
        )
    }

    val pendingImagePath = state.pendingImagePath
    if (pendingImagePath != null) {
        AlertDialog(
            onDismissRequest = viewModel::dismissPendingImage,
            title = { Text("Add photo") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val preview = rememberDecodedImage(pendingImagePath)
                    if (preview != null) {
                        Image(
                            preview,
                            contentDescription = null,
                            modifier = Modifier.fillMaxWidth()
                                .heightIn(max = 320.dp)
                                .clip(RoundedCornerShape(12.dp)),
                            contentScale = ContentScale.Crop,
                        )
                    }
                    OutlinedTextField(
                        value = state.pendingImageTitle,
                        onValueChange = viewModel::updatePendingImageTitle,
                        label = { Text("Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = viewModel::confirmPendingImage) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissPendingImage) { Text("Cancel") }
            },
        )
    }

    val previewImagePath = state.previewImagePath
    if (previewImagePath != null) {
        AlertDialog(
            onDismissRequest = viewModel::dismissImagePreview,
            title = null,
            text = {
                val full = rememberDecodedImage(previewImagePath)
                if (full != null) {
                    Image(
                        full,
                        contentDescription = null,
                        modifier = Modifier.fillMaxWidth()
                            .heightIn(max = 480.dp)
                            .clip(RoundedCornerShape(12.dp)),
                        contentScale = ContentScale.Fit,
                    )
                }
            },
            confirmButton = {
            },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        )
    }
}

@Composable
private fun rememberDecodedImage(path: String): ImageBitmap? {
    var bitmap by remember(path) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(path) {
        // Default (not IO: IO is unavailable on Kotlin/Native targets).
        bitmap = withContext(Dispatchers.Default) { decodeQuickNoteImage(path) }
    }
    return bitmap
}

@Composable
private fun QuickNoteThumbnail(
    path: String,
    onClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val bitmap = rememberDecodedImage(path)
    if (bitmap != null) {
        Image(
            bitmap,
            contentDescription = null,
            modifier = modifier.size(56.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable { onClick(path) },
            contentScale = ContentScale.Crop,
        )
    }
}

@Composable
private fun rememberQuickNoteDragDropState(
    lazyListState: LazyListState,
    onMove: (Int, Int) -> Unit
): QuickNoteDragDropState {
    val scope = rememberCoroutineScope()
    val onMoveState = rememberUpdatedState(onMove)
    val density = LocalDensity.current
    val dragHandleThresholdPx = with(density) { 56.dp.toPx() }

    val state = remember(lazyListState) {
        QuickNoteDragDropState(
            listState = lazyListState,
            scope = scope,
            onMove = { from, to -> onMoveState.value(from, to) },
            dragHandleThresholdPx = dragHandleThresholdPx
        )
    }
    LaunchedEffect(state) {
        while (true) {
            val diff = state.scrollChannel.receive()
            lazyListState.scrollBy(diff)
        }
    }
    return state
}

private class QuickNoteDragDropState(
    private val listState: LazyListState,
    private val scope: CoroutineScope,
    private val onMove: (Int, Int) -> Unit,
    private val dragHandleThresholdPx: Float,
) {
    var draggingItemKey by mutableStateOf<String?>(null)
        private set
    var previousKeyOfDraggedItem by mutableStateOf<String?>(null)
        private set

    val isDragging: Boolean get() = draggingItemKey != null

    val scrollChannel = Channel<Float>(Channel.CONFLATED)
    val previousItemOffset = Animatable(0f)

    private var draggingItemDraggedDelta by mutableFloatStateOf(0f)
    private var draggingItemInitialOffset by mutableIntStateOf(0)

    val draggingItemOffset: Float
        get() = draggingItemLayoutInfo?.let { item ->
            draggingItemInitialOffset + draggingItemDraggedDelta - item.offset
        } ?: 0f

    private val draggingItemLayoutInfo: LazyListItemInfo?
        get() = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == draggingItemKey }

    fun onDragStart(offset: Offset, selectedNoteId: String?) {
        if (offset.x > dragHandleThresholdPx) return

        val item = listState.layoutInfo.visibleItemsInfo.firstOrNull { info ->
            offset.y.toInt() in info.offset until (info.offset + info.size)
        } ?: return
        val key = item.key as? String ?: return
        if (!key.startsWith("next-")) return // Only allow dragging NEXT items

        // Only allow dragging if the item is selected (handle is visible)
        val noteId = key.removePrefix("next-")
        if (noteId != selectedNoteId) return

        draggingItemKey = key
        draggingItemInitialOffset = item.offset
        draggingItemDraggedDelta = 0f
        previousKeyOfDraggedItem = null
        scope.launch { previousItemOffset.snapTo(0f) }
    }

    fun onDrag(offset: Offset) {
        if (draggingItemKey == null) return
        draggingItemDraggedDelta += offset.y

        val draggingItem = draggingItemLayoutInfo ?: return
        val startOffset = draggingItem.offset + draggingItemOffset
        val endOffset = startOffset + draggingItem.size
        val middleOffset = (startOffset + endOffset) / 2f

        val targetItem = listState.layoutInfo.visibleItemsInfo.firstOrNull { item ->
            middleOffset.toInt() in item.offset until (item.offset + item.size) &&
                    item.index != draggingItem.index &&
                    (item.key as? String)?.startsWith("next-") == true
        }

        if (targetItem != null) {
            if (
                draggingItem.index == listState.firstVisibleItemIndex ||
                targetItem.index == listState.firstVisibleItemIndex
            ) {
                listState.requestScrollToItem(
                    listState.firstVisibleItemIndex,
                    listState.firstVisibleItemScrollOffset
                )
            }
            onMove(draggingItem.index, targetItem.index)
        } else {
            val overscroll = when {
                draggingItemDraggedDelta > 0 ->
                    (endOffset - listState.layoutInfo.viewportEndOffset).coerceAtLeast(0f)

                draggingItemDraggedDelta < 0 ->
                    (startOffset - listState.layoutInfo.viewportStartOffset).coerceAtMost(0f)

                else -> 0f
            }
            if (overscroll != 0f) {
                scrollChannel.trySend(overscroll)
            }
        }
    }

    fun onDragInterrupted() {
        val key = draggingItemKey
        if (key != null) {
            previousKeyOfDraggedItem = key
            val startOffset = draggingItemOffset
            scope.launch {
                previousItemOffset.snapTo(startOffset)
                previousItemOffset.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                        stiffness = Spring.StiffnessMediumLow,
                        visibilityThreshold = 1f
                    )
                )
                if (previousKeyOfDraggedItem == key) {
                    previousKeyOfDraggedItem = null
                }
            }
        }
        draggingItemDraggedDelta = 0f
        draggingItemKey = null
        draggingItemInitialOffset = 0
    }
}

@Composable
private fun LazyItemScope.DraggableQuickNoteRow(
    dragDropState: QuickNoteDragDropState,
    key: String,
    content: @Composable () -> Unit
) {
    val dragging = key == dragDropState.draggingItemKey
    val settling = key == dragDropState.previousKeyOfDraggedItem

    val lift by animateFloatAsState(
        targetValue = if (dragging) 1.04f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "note-drag-lift"
    )
    val elevation by animateFloatAsState(
        targetValue = if (dragging || settling) 8f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "note-drag-elevation"
    )

    val dragModifier = when {
        dragging -> Modifier
            .zIndex(1f)
            .graphicsLayer {
                translationY = dragDropState.draggingItemOffset
                scaleX = lift
                scaleY = lift
                shadowElevation = elevation
                shape = RoundedCornerShape(16.dp)
                clip = false
            }

        settling -> Modifier
            .zIndex(1f)
            .graphicsLayer {
                translationY = dragDropState.previousItemOffset.value
                shadowElevation = elevation
                shape = RoundedCornerShape(16.dp)
                clip = false
            }

        else -> Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null)
    }

    Box(modifier = dragModifier) {
        content()
    }
}

private enum class NextRowSwipeAction {
    Settled,
    Reminder,
    CopyToDailyPlan,
}

@Composable
private fun DurationPresetChip(
    label: String,
    onClick: () -> Unit,
) {
    AssistChip(
        onClick = onClick,
        label = { Text(label) },
    )
}

@Composable
private fun NextRow(
    note: QuickNote,
    selected: Boolean,
    countdown: CountdownState,
    onSelect: () -> Unit,
    onDeleteSwipe: () -> Unit,
    onReminderSwipe: () -> Unit,
    onCountdownClick: () -> Unit,
    onCopyToDailyPlan: (String) -> Unit,
    onPriorityClick: () -> Unit,
    onImageClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val reminderDetentPx = with(density) { 76.dp.toPx() }
    val copyDetentPx = with(density) { 152.dp.toPx() }

    val currentOnReminderSwipe by rememberUpdatedState(onReminderSwipe)
    val currentOnCountdownClick by rememberUpdatedState(onCountdownClick)
    val currentOnCopyToDailyPlan by rememberUpdatedState(onCopyToDailyPlan)
    val currentContent by rememberUpdatedState(note.content)
    val currentOnDelete by rememberUpdatedState(onDeleteSwipe)

    val state = remember {
        AnchoredDraggableState(
            initialValue = NextRowSwipeAction.Settled,
        )
    }

    // Trigger haptic feedback when the targeted detent changes under the user's finger
    var previousTarget by remember { mutableStateOf(state.targetValue) }
    LaunchedEffect(state.targetValue) {
        if (state.targetValue != previousTarget) {
            if (state.targetValue != NextRowSwipeAction.Settled) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            }
            previousTarget = state.targetValue
        }
    }

    // Handle action and snap-back when settling at a target
    LaunchedEffect(state.settledValue) {
        when (state.settledValue) {
            NextRowSwipeAction.Reminder -> {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                currentOnReminderSwipe()
                state.animateTo(NextRowSwipeAction.Settled)
            }

            NextRowSwipeAction.CopyToDailyPlan -> {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                currentOnCopyToDailyPlan(currentContent)
                state.animateTo(NextRowSwipeAction.Settled)
            }

            NextRowSwipeAction.Settled -> {}
        }
    }

    val offset = if (state.offset.isNaN()) 0f else state.offset
    val isCopy =
        state.targetValue == NextRowSwipeAction.CopyToDailyPlan || offset <= -copyDetentPx * 0.75f

    val color = when {
        offset < -1f -> {
            if (isCopy) MaterialTheme.colorScheme.tertiaryContainer
            else MaterialTheme.colorScheme.primaryContainer
        }

        else -> Color.Transparent
    }
    val icon = when {
        offset < -1f -> {
            if (isCopy) Icons.Default.AddTask
            else Icons.Default.Alarm
        }

        else -> null
    }
    val alignment = Alignment.CenterEnd

    val flingBehavior = AnchoredDraggableDefaults.flingBehavior(
        state = state,
        positionalThreshold = { totalDistance ->
            minOf(totalDistance * 0.45f, with(density) { 56.dp.toPx() })
        },
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .onSizeChanged { size ->
                val width = size.width.toFloat()
                if (width > 0f) {
                    val newAnchors = DraggableAnchors {
                        NextRowSwipeAction.Settled at 0f
                        NextRowSwipeAction.Reminder at -reminderDetentPx
                        NextRowSwipeAction.CopyToDailyPlan at -copyDetentPx
                    }
                    state.updateAnchors(newAnchors)
                }
            }
            .anchoredDraggable(
                state = state,
                orientation = Orientation.Horizontal,
                flingBehavior = flingBehavior,
            ),
    ) {
        // Background Action Layer
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(color, RoundedCornerShape(16.dp))
                .padding(horizontal = 16.dp),
            contentAlignment = alignment,
        ) {
            icon?.let { Icon(it, contentDescription = null) }
        }

        // Foreground Content Card (tap selects the row, revealing the star)
        val now = Clock.System.now().toEpochMilliseconds()
        val remainingMillis = note.createdAt + QuickNoteRules.INACTIVITY_AFTER_MILLIS - now
        val isSoonToBeTrashed = remainingMillis < 5 * 60 * 60 * 1000L

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    translationX = if (state.offset.isNaN()) 0f else state.offset
                }
                .background(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(16.dp),
                )
                .background(
                    color = when {
                        isSoonToBeTrashed -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f)
                        note.priority == TaskPriority.High -> Color(0xFFFFB300).copy(alpha = 0.14f)
                        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                    },
                    shape = RoundedCornerShape(16.dp),
                )
                .clickable(onClick = onSelect)
                .padding(horizontal = 2.dp, vertical = 8.dp)
                .heightIn(min = if (note.attachmentLocalPath.isNullOrBlank()) 32.dp else 56.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(18.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (selected) {
                    Icon(
                        imageVector = Icons.Default.DragIndicator,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            SelectionContainer(modifier = Modifier.weight(1f)) {
                Text(
                    text = remember(note.content) {
                        renderInlineMarkdown(note.content)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (note.type == QuickNoteType.IMAGE && note.attachmentLocalPath != null) {
                Spacer(Modifier.width(8.dp))
                QuickNoteThumbnail(note.attachmentLocalPath, onClick = onImageClick)
            }
            if (selected) {
                Text(
                    formatRemaining(note.createdAt.plus(QuickNoteRules.INACTIVITY_AFTER_MILLIS)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (note.priority == TaskPriority.High || selected) {
                IconButton(onClick = onPriorityClick, modifier = Modifier.size(28.dp)) {
                    Icon(
                        imageVector = if (note.priority == TaskPriority.High) Icons.Default.Star else Icons.Default.StarBorder,
                        contentDescription = if (note.priority == TaskPriority.High) "High priority" else "Mark high priority",
                        modifier = Modifier.size(20.dp),
                        tint = if (note.priority == TaskPriority.High) Color(0xFFFFB300) else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (selected) {
                IconButton(onClick = currentOnCountdownClick, modifier = Modifier.size(28.dp)) {
                    Icon(
                        imageVector = Icons.Default.Timer,
                        contentDescription = if (countdown is CountdownState.Running) "Stop countdown" else "Start countdown",
                        modifier = Modifier.size(20.dp),
                        tint = if (countdown is CountdownState.Running) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (selected) {
                IconButton(onClick = currentOnDelete, modifier = Modifier.size(28.dp)) {
                    Icon(
                        imageVector = Icons.Default.DeleteSweep,
                        contentDescription = "Delete note",
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (note.remindAt != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(start = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Alarm,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = formatReminder(note.remindAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            val runningCountdown = countdown as? CountdownState.Running
            if (runningCountdown != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(start = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Timer,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = CountdownDisplay.formatMmSs(runningCountdown.remainingSeconds),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun DeletedRow(
    note: QuickNote,
    onDeleteSwipe: () -> Unit,
    onRestoreSwipe: () -> Unit,
    onImageClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val dismissState = rememberSwipeToDismissBoxState(
        positionalThreshold = SwipeToDismissBoxDefaults.positionalThreshold
    )
    SwipeToDismissBox(
        state = dismissState,
        modifier = modifier,
        enableDismissFromStartToEnd = true,
        enableDismissFromEndToStart = true,
        onDismiss = { value ->
            when (value) {
                SwipeToDismissBoxValue.StartToEnd -> {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onDeleteSwipe()
                }

                SwipeToDismissBoxValue.EndToStart -> {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onRestoreSwipe()
                }

                else -> {}
            }
        },
        backgroundContent = {
            val direction = dismissState.dismissDirection
            val color = when (direction) {
                SwipeToDismissBoxValue.StartToEnd -> MaterialTheme.colorScheme.errorContainer
                SwipeToDismissBoxValue.EndToStart -> MaterialTheme.colorScheme.primaryContainer
                else -> Color.Transparent
            }
            val icon = when (direction) {
                SwipeToDismissBoxValue.StartToEnd -> Icons.Default.DeleteSweep
                SwipeToDismissBoxValue.EndToStart -> Icons.Default.RestoreFromTrash
                else -> null
            }
            val alignment = when (direction) {
                SwipeToDismissBoxValue.StartToEnd -> Alignment.CenterStart
                else -> Alignment.CenterEnd
            }
            Box(
                Modifier.fillMaxSize()
                    .background(color, RoundedCornerShape(16.dp))
                    .padding(horizontal = 16.dp),
                contentAlignment = alignment,
            ) {
                icon?.let { Icon(it, contentDescription = null) }
            }
        }
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(
                    alpha = 0.15f
                )
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SelectionContainer(modifier = Modifier.weight(1f)) {
                    Text(
                        text = remember(note.content) {
                            renderInlineMarkdown(note.content)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (note.type == QuickNoteType.IMAGE && note.attachmentLocalPath != null) {
                    QuickNoteThumbnail(note.attachmentLocalPath, onClick = onImageClick)
                }
                if (note.priority == TaskPriority.High) {
                    Icon(
                        imageVector = Icons.Default.Star,
                        contentDescription = "High priority",
                        modifier = Modifier.size(14.dp),
                        tint = Color(0xFFFFB300),
                    )
                }
                Text(
                    formatRemaining(note.deleteAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun QuickCaptureBar(
    input: String,
    onInputChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onCameraClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusManager = LocalFocusManager.current

    Column(modifier = modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
        Box(
            modifier = Modifier.fillMaxWidth().height(1.dp)
                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AiQuickAddBar(
                value = input,
                onValueChange = onInputChange,
                placeholder = "Capture a thought...",
                modifier = Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = {
                    onSubmit()
                    focusManager.clearFocus()
                }),
                haloPadding = 6.dp
            )
            Spacer(Modifier.width(4.dp))
            IconButton(onClick = onCameraClick) {
                Icon(Icons.Default.PhotoCamera, contentDescription = "Take photo")
            }
        }
    }
}

@Composable
private fun QuickNoteHeaderBanner(
    syncState: QuickNoteSyncState,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val status = syncState.status
    val containerColor = when (status) {
        QuickNoteSyncStatus.OFFLINE, QuickNoteSyncStatus.ERROR ->
            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.8f)

        QuickNoteSyncStatus.SYNCING ->
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)

        else -> MaterialTheme.colorScheme.surface
    }
    val contentColor = when (status) {
        QuickNoteSyncStatus.OFFLINE, QuickNoteSyncStatus.ERROR ->
            MaterialTheme.colorScheme.onErrorContainer

        QuickNoteSyncStatus.SYNCING ->
            MaterialTheme.colorScheme.onPrimaryContainer

        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .height(44.dp)
                .background(containerColor)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when (status) {
                QuickNoteSyncStatus.SYNCING ->
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = contentColor,
                    )

                QuickNoteSyncStatus.OFFLINE, QuickNoteSyncStatus.ERROR ->
                    Icon(
                        Icons.Default.CloudOff,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )

                else ->
                    Icon(
                        Icons.Default.Check,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
            }
            Spacer(Modifier.width(12.dp))
            val text = when (status) {
                QuickNoteSyncStatus.SYNCING -> "Syncing…"
                QuickNoteSyncStatus.OFFLINE ->
                    "You're offline. Changes are saved on this device."

                else -> syncState.message ?: formatSyncedAt(syncState.lastSyncedAt)
            }
            Text(
                text,
                style = MaterialTheme.typography.labelMedium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (status == QuickNoteSyncStatus.OFFLINE || status == QuickNoteSyncStatus.ERROR) {
                TextButton(
                    onClick = onRetry,
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    modifier = Modifier.height(32.dp)
                ) {
                    Text("Retry", style = MaterialTheme.typography.labelLarge, color = contentColor)
                }
            }
        }
        Box(
            modifier = Modifier.fillMaxWidth().height(1.dp)
                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
        )
    }
}

internal fun formatRemaining(deleteAt: Long?): String =
    QuickNoteDisplayText.remainingText(
        deleteAt,
        Clock.System.now().toEpochMilliseconds()
    )

internal fun formatReminder(remindAt: Long): String =
    QuickNoteDisplayText.reminderText(
        remindAt,
        Clock.System.now().toEpochMilliseconds()
    )

/**
 * Mirrors the macOS menu footer ("Synced 2:32 PM"): shows the last successful
 * sync time when known, plain "Synced" otherwise.
 */
internal fun formatSyncedAt(lastSyncedAt: Long?): String {
    if (lastSyncedAt == null) return "Synced"
    return "Synced ${lastSyncedAt.toClockLabel()}"
}
