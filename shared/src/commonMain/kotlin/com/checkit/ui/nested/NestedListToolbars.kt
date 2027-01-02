package com.checkit.ui.nested

import com.checkit.domain.nested.NestedNumberingStyle

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddBox
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.ControlPointDuplicate
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.FileCopy
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material.icons.filled.Work
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import checkit.shared.generated.resources.Res
import checkit.shared.generated.resources.nested_add_child
import checkit.shared.generated.resources.nested_add_sibling
import checkit.shared.generated.resources.nested_batch_delete
import checkit.shared.generated.resources.nested_collapse_all
import checkit.shared.generated.resources.nested_duplicate
import checkit.shared.generated.resources.nested_expand_all
import checkit.shared.generated.resources.nested_focus_selection
import checkit.shared.generated.resources.nested_today_focus
import checkit.shared.generated.resources.nested_add_to_today_focus
import checkit.shared.generated.resources.nested_remove_from_today_focus
import checkit.shared.generated.resources.nested_clear_today_focus
import checkit.shared.generated.resources.nested_untitled_item
import checkit.shared.generated.resources.nested_indent
import checkit.shared.generated.resources.nested_move_down
import checkit.shared.generated.resources.nested_move_up
import checkit.shared.generated.resources.nested_outdent
import checkit.shared.generated.resources.nested_root
import checkit.shared.generated.resources.nested_zoom_in
import checkit.shared.generated.resources.nested_zoom_out
import com.checkit.domain.nested.GuideDot
import com.checkit.domain.nested.NestedDateFilter
import com.checkit.domain.nested.NestedDatePreset
import com.checkit.domain.nested.NestedRollingPreset
import com.checkit.domain.nested.NestedBorderShape
import com.checkit.domain.nested.NestedBorderStyle
import com.checkit.domain.nested.NestedBorderWidth
import com.checkit.domain.nested.NestedCalloutStyle
import com.checkit.domain.nested.NestedBlockKind
import com.checkit.domain.nested.NestedRowPreset
import com.checkit.domain.nested.NestedCalloutLayout
import com.checkit.domain.nested.NestedColorToken
import com.checkit.domain.nested.NestedFontFamily
import com.checkit.domain.nested.NestedGuideStyle
import com.checkit.domain.nested.NestedItemNode
import com.checkit.domain.nested.NestedListItem
import com.checkit.domain.nested.NestedTextSize
import com.checkit.domain.nested.NestedTextStyle
import com.checkit.domain.TagItem
import com.checkit.domain.TaskPriority
import com.checkit.domain.nested.matchesFocus
import com.checkit.domain.nested.moveDestinations
import com.checkit.ui.components.AppOutlinedTextField
import com.checkit.ui.components.DatePicker
import com.checkit.ui.components.EmojiPicker
import com.checkit.ui.components.TagOptionMenu
import com.checkit.ui.components.title
import com.checkit.ui.orderedRangeForEnd
import com.checkit.ui.orderedRangeForStart
import com.checkit.ui.nestedDateRangeLabel
import com.checkit.ui.tasks.views.ViewOptionChip
import com.checkit.ui.today
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringResource

// ---------------- breadcrumbs ----------------

internal data class Breadcrumb(
    val label: String,
    val depth: Int,
    val isRoot: Boolean,
    val itemId: String? = null
)

internal fun buildBreadcrumbs(state: NestedEditorState.Active, roots: List<NestedItemNode>): List<Breadcrumb> {
    val result = mutableListOf<Breadcrumb>()
    result.add(Breadcrumb(label = "", depth = 0, isRoot = true))
    val focusedId = state.zoomPath.lastOrNull() ?: return result
    val chain = findAncestorChain(roots, focusedId) ?: return result
    chain.forEach { node ->
        result.add(
            Breadcrumb(
                label = node.item.text,
                depth = result.size,
                isRoot = false,
                itemId = node.item.id
            )
        )
    }
    return result
}

/** Returns the node chain from a root down to [id], or null if not found. */
internal fun findAncestorChain(nodes: List<NestedItemNode>, id: String): List<NestedItemNode>? {
    for (node in nodes) {
        if (node.item.id == id) return listOf(node)
        findAncestorChain(node.children, id)?.let { return listOf(node) + it }
    }
    return null
}

@Composable
internal fun BreadcrumbBar(
    breadcrumbs: List<Breadcrumb>,
    onCrumbClick: (String) -> Unit,
    onRootClick: () -> Unit
) {
    val scrollState = rememberScrollState()
    Row(
        modifier = Modifier
            .background(MaterialTheme.colorScheme.surface)
            .horizontalScroll(scrollState),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = stringResource(Res.string.nested_root),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
                .clickable { onRootClick() }
                .padding(horizontal = 10.dp, vertical = 6.dp)
        )
        breadcrumbs.drop(1).forEach { crumb ->
            val isCurrent = crumb.depth == breadcrumbs.lastOrNull()?.depth
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(
                        if (isCurrent) MaterialTheme.colorScheme.surfaceVariant
                        else Color.Transparent
                    )
                    .clickable(enabled = !isCurrent) { crumb.itemId?.let(onCrumbClick) }
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = crumb.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isCurrent) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

// ---------------- formatting bar ----------------

/**
 * Compact row shared by the formatting bar and editor toolbar menus. Material's
 * default dropdown row reserves 48dp; both bars are ~32dp, so a shorter row
 * keeps the popup visually tied to its trigger while leaving spacing intact.
 */
private val NestedMenuItemHeight = 40.dp

@Composable
internal fun NestedMenuItem(
    label: String,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    DropdownMenuItem(
        text = { Text(label, style = MaterialTheme.typography.bodyMedium) },
        onClick = onClick,
        modifier = modifier.height(NestedMenuItemHeight),
        enabled = enabled,
        leadingIcon = leadingIcon ?: icon?.let { image ->
            {
                Icon(
                    imageVector = image,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = if (enabled) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                    }
                )
            }
        },
        trailingIcon = trailingIcon
    )
}

@Composable
internal fun NestedFormattingBar(
    item: NestedListItem,
    hasChildren: Boolean,
    onBlockChange: (NestedBlockKind) -> Unit,
    onFormattingChange: (NestedTextStyle, NestedTextSize, NestedFontFamily, NestedColorToken, NestedColorToken) -> Unit,
    onPresetApply: (NestedRowPreset) -> Unit,
    onBorderChange: (NestedBorderShape, NestedBorderStyle, NestedColorToken, NestedBorderWidth?) -> Unit,
    onCalloutChange: (NestedCalloutStyle, String?, String?) -> Unit,
    onCalloutLayoutChange: (NestedCalloutLayout?) -> Unit = {},
    onCalloutReset: () -> Unit = {},
    onLabelChange: (String?) -> Unit,
    onPriorityChange: (TaskPriority) -> Unit,
    onGuideDotChange: (String?) -> Unit,
    onGuideDotColorChange: (NestedColorToken?) -> Unit,
    onGuideStyleChange: (NestedGuideStyle) -> Unit,
    onNumberingStyleChange: (NestedNumberingStyle) -> Unit,
    onDateRangeChange: (LocalDate?, LocalDate?) -> Unit,
    availableTags: List<TagItem>,
    onTagsChange: (List<String>) -> Unit,
    cleanModeEnabled: Boolean,
    onEditText: () -> Unit,
    onToggleNote: () -> Unit,
    onToggleCheckbox: () -> Unit,
    onEnableCheckboxForChildren: () -> Unit,
    onSetChecked: (Boolean) -> Unit,
    onManageDetails: () -> Unit
) {
    var showEmojiPicker by remember { mutableStateOf(false) }
    var showSymbolPicker by remember { mutableStateOf(false) }
    var showDateDialog by remember { mutableStateOf(false) }
    var showLabelDialog by remember { mutableStateOf(false) }
    val subtleInactiveColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)

    Surface(
        modifier = Modifier
            .padding(bottom = 8.dp, start = 8.dp, end = 8.dp)
            .navigationBarsPadding(),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.95f),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(0.dp, Alignment.CenterHorizontally)
        ) {
            // Group 1: Typography & Style
            NestedTypographyMenu(
                item = item,
                hasChildren = hasChildren,
                onBlockChange = onBlockChange,
                onFormattingChange = onFormattingChange,
                onPresetApply = onPresetApply,
                onToggleCheckbox = onToggleCheckbox,
                onEnableCheckboxForChildren = onEnableCheckboxForChildren
            )

            ColorPairMenu(
                textColor = item.textColor,
                backgroundColor = item.backgroundColor,
                onTextColor = { token -> onFormattingChange(item.textStyle, item.textSize, item.fontFamily, token, item.backgroundColor) },
                onBackgroundColor = { token -> onFormattingChange(item.textStyle, item.textSize, item.fontFamily, item.textColor, token) }
            )

            BorderMenu(
                shape = item.borderShape,
                style = item.borderStyle,
                color = item.borderColor,
                width = item.borderWidth
            ) { shape, style, color, width -> onBorderChange(shape, style, color, width) }

            NestedCalloutMenu(
                item = item,
                onCalloutChange = onCalloutChange,
                onCalloutLayoutChange = onCalloutLayoutChange,
                onCalloutReset = onCalloutReset
            )

            // Guide dot and color in one menu: dot owns the row's dot
            // (parents keep the ring); color owns the connector and spine.
            GuideMenu(
                guideDot = item.guideDot,
                guideDotColor = item.guideDotColor,
                guideStyle = item.guideStyle,
                numberingStyle = item.numberingStyle,
                enabled = !cleanModeEnabled,
                onDotChange = { emoji -> onGuideDotChange(emoji) },
                onColorChange = { token -> onGuideDotColorChange(token.takeIf { it != NestedColorToken.Default }) },
                onGuideStyleChange = onGuideStyleChange,
                onNumberingStyleChange = onNumberingStyleChange,
                onChooseEmoji = { showEmojiPicker = true },
                onChooseSymbol = { showSymbolPicker = true }
            )

            VerticalDivider(
                modifier = Modifier
                    .height(16.dp)
                    .padding(horizontal = 2.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
            )

            // Group 2: Metadata (Priority, Date Range, Tags)
            NestedPriorityMenu(
                selected = item.priority,
                onPriorityChange = onPriorityChange
            )

            val hasLabel = !item.label.isNullOrBlank()
            IconButton(
                onClick = { showLabelDialog = true },
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Bookmark,
                    contentDescription = "Label",
                    tint = if (hasLabel) MaterialTheme.colorScheme.primary else subtleInactiveColor,
                    modifier = Modifier.size(18.dp)
                )
            }

            val hasDateRange = item.startDate != null || item.endDate != null
            IconButton(
                onClick = { showDateDialog = true },
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.DateRange,
                    contentDescription = "Start and end dates",
                    tint = if (hasDateRange) MaterialTheme.colorScheme.primary else subtleInactiveColor,
                    modifier = Modifier.size(18.dp)
                )
            }

            TagOptionMenu(
                availableTags = availableTags,
                selectedTagIds = item.tags.map { it.id }.toSet(),
                onTagToggle = { tagId ->
                    val selected = item.tags.map { it.id }.toMutableSet()
                    if (!selected.add(tagId)) selected.remove(tagId)
                    onTagsChange(selected.toList())
                },
                icon = { hasSelected, onClick ->
                    IconButton(
                        onClick = onClick,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Box(modifier = Modifier.size(18.dp)) {
                            Icon(
                                imageVector = Icons.Outlined.LocalOffer,
                                contentDescription = "Tags",
                                tint = if (hasSelected) MaterialTheme.colorScheme.primary else subtleInactiveColor,
                                modifier = Modifier.align(Alignment.Center)
                            )
                            if (hasSelected) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(6.dp)
                                        .background(MaterialTheme.colorScheme.primary, CircleShape)
                                )
                            }
                        }
                    }
                }
            )

            VerticalDivider(
                modifier = Modifier
                    .height(16.dp)
                    .padding(horizontal = 2.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
            )

            // Group 3: Quick Actions (Edit text, Note, Check off, Details)
            IconButton(
                onClick = onEditText,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Edit,
                    contentDescription = "Edit text",
                    tint = subtleInactiveColor,
                    modifier = Modifier.size(18.dp)
                )
            }

            val hasNote = !item.note.isNullOrEmpty()
            IconButton(
                onClick = onToggleNote,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.EditNote,
                    contentDescription = "Edit note",
                    tint = if (hasNote) MaterialTheme.colorScheme.primary else subtleInactiveColor,
                    modifier = Modifier.size(18.dp)
                )
            }

            IconButton(
                onClick = { onSetChecked(!item.checked) },
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Done,
                    contentDescription = if (item.checked) "Uncheck" else "Check off",
                    tint = if (item.checked) MaterialTheme.colorScheme.primary else subtleInactiveColor,
                    modifier = Modifier.size(18.dp)
                )
            }

            IconButton(
                onClick = onManageDetails,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = "Details",
                    tint = subtleInactiveColor,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }

    if (showEmojiPicker) {
        EmojiPicker(
            onDismiss = { showEmojiPicker = false },
            onEmojiSelect = { emoji -> onGuideDotChange(emoji.details.string) }
        )
    }

    if (showSymbolPicker) {
        GuideSymbolPicker(
            onDismiss = { showSymbolPicker = false },
            onSymbolSelect = { key -> onGuideDotChange(GuideDot.fromSymbolKey(key)) },
            selectedKey = GuideDot.symbolKey(item.guideDot)
        )
    }

    if (showDateDialog) {
        var startDate by remember { mutableStateOf(item.startDate) }
        var endDate by remember { mutableStateOf(item.endDate) }
        AlertDialog(
            onDismissRequest = { showDateDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
            title = {
                Text(
                    text = "Dates",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val todayDate = today()
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        NestedDatePreset.entries.forEach { preset ->
                            val window = preset.window(todayDate)
                            FilterChip(
                                selected = startDate == window.start && endDate == window.endInclusive,
                                onClick = {
                                    startDate = window.start
                                    endDate = window.endInclusive
                                    onDateRangeChange(window.start, window.endInclusive)
                                },
                                label = { Text(preset.displayLabel()) },
                                contentPadding = PaddingValues(0.dp),
                                modifier = Modifier.height(32.dp)
                            )
                        }
                    }
                    DatePicker(
                        date = startDate,
                        onDateChange = { picked ->
                            val (newStart, newEnd) = orderedRangeForStart(picked, endDate)
                            startDate = newStart
                            endDate = newEnd
                        },
                        modifier = Modifier.fillMaxWidth(),
                        emptyLabel = "Set start date"
                    )
                    DatePicker(
                        date = endDate,
                        onDateChange = { picked ->
                            val (newStart, newEnd) = orderedRangeForEnd(startDate, picked)
                            startDate = newStart
                            endDate = newEnd
                        },
                        modifier = Modifier.fillMaxWidth(),
                        emptyLabel = "Set end date"
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDateRangeChange(startDate, endDate)
                        showDateDialog = false
                    }
                ) {
                    Text("Done")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        onDateRangeChange(null, null)
                        showDateDialog = false
                    }
                ) {
                    Text("Clear both")
                }
            }
        )
    }

    if (showLabelDialog) {
        NestedLabelDialog(
            initialLabel = item.label,
            onDismiss = { showLabelDialog = false },
            onSave = { label ->
                onLabelChange(label)
                showLabelDialog = false
            }
        )
    }
}

// ---------------- filter bar ----------------

@Composable
internal fun NestedListFilterBar(
    dateFilter: NestedDateFilter?,
    query: String,
    hideChecked: Boolean,
    isActive: Boolean,
    availableTags: List<TagItem>,
    selectedTagIds: Set<String>,
    onDatePresetSelected: (NestedDatePreset) -> Unit,
    onRollingPresetSelected: (NestedRollingPreset) -> Unit,
    onClearDateFilter: () -> Unit,
    onQueryChange: (String) -> Unit,
    onHideCheckedChange: (Boolean) -> Unit,
    onTagToggle: (String) -> Unit,
    todayFocusOnly: Boolean,
    minPriority: TaskPriority?,
    onToggleTodayFocus: () -> Unit,
    onSelectMinPriority: (TaskPriority?) -> Unit,
    onReset: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "FILTERS",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
            if (isActive) {
                Text(
                    text = "Reset",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(4.dp)).clickable { onReset() }
                )
            }
        }

        NestedDatePresetRow(
            dateFilter = dateFilter,
            onPresetSelected = onDatePresetSelected,
            onRollingSelected = onRollingPresetSelected,
            onClearDate = onClearDateFilter
        )

        if (dateFilter != null) {
            NestedDateFilterHeader(
                dateFilter = dateFilter,
                onClear = onClearDateFilter
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 0.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            AppOutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = "Search items...",
                clearEnabled = true,
                maxLines = 1,
                modifier = Modifier
                    .weight(1f)
                    .height(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
                        shape = RoundedCornerShape(10.dp)
                    ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
            )

            TagOptionMenu(
                availableTags = availableTags,
                selectedTagIds = selectedTagIds,
                onTagToggle = onTagToggle
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .height(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onHideCheckedChange(!hideChecked) }
                    .background(
                        if (hideChecked) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                    )
                    .border(
                        width = 1.dp,
                        color = if (hideChecked) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
                        shape = RoundedCornerShape(10.dp)
                    )
                    .padding(horizontal = 12.dp)
            ) {
                Icon(
                    imageVector = if (hideChecked) Icons.Default.Done else Icons.Default.Close,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = if (hideChecked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Hide checked",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (hideChecked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            NestedFilterChip(
                label = "Today focus",
                selected = todayFocusOnly,
                onClick = onToggleTodayFocus
            )
            Box(
                modifier = Modifier
                    .height(18.dp)
                    .width(1.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            )
            NestedFilterChip(
                label = "Any priority",
                selected = minPriority == null,
                onClick = { onSelectMinPriority(null) }
            )
            NestedFilterChip(
                label = "High",
                selected = minPriority == TaskPriority.High,
                onClick = { onSelectMinPriority(TaskPriority.High) }
            )
            NestedFilterChip(
                label = "Medium+",
                selected = minPriority == TaskPriority.Medium,
                onClick = { onSelectMinPriority(TaskPriority.Medium) }
            )
            NestedFilterChip(
                label = "Low+",
                selected = minPriority == TaskPriority.Low,
                onClick = { onSelectMinPriority(TaskPriority.Low) }
            )
        }
        HorizontalDivider(
            modifier = Modifier.padding(top = 2.dp),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
        )
    }
}

/**
 * One-tap windows above the manual period switcher. Calendar chips derive
 * their selected state from [NestedDateFilter.Focus] (see [matchesFocus]), so
 * stepping the header with the arrows automatically deselects a preset.
 * Rolling chips are mutually exclusive with calendar focus by construction.
 */
@Composable
private fun NestedDatePresetRow(
    dateFilter: NestedDateFilter?,
    onPresetSelected: (NestedDatePreset) -> Unit,
    onRollingSelected: (NestedRollingPreset) -> Unit,
    onClearDate: () -> Unit
) {
    val todayDate = today()
    val calendarFocus = dateFilter?.calendarFocus
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        NestedDatePreset.entries.forEach { preset ->
            NestedFilterChip(
                label = preset.displayLabel(),
                selected = preset.matchesFocus(calendarFocus, todayDate),
                onClick = { onPresetSelected(preset) }
            )
        }
        Box(
            modifier = Modifier
                .height(18.dp)
                .width(1.dp)
                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
        )
        NestedRollingPreset.entries.forEach { preset ->
            NestedFilterChip(
                label = preset.label,
                selected = dateFilter is NestedDateFilter.Rolling &&
                    dateFilter.preset == preset,
                onClick = { onRollingSelected(preset) }
            )
        }
        if (dateFilter != null) {
            NestedFilterChip(
                label = "Any date",
                selected = false,
                onClick = onClearDate
            )
        }
    }
}

/**
 * Compact header for the active date filter. Calendar focus uses the shared
 * period title; rolling windows append their resolved range because they are
 * not calendar periods. Both modes offer a one-tap clear.
 */
@Composable
private fun NestedDateFilterHeader(
    dateFilter: NestedDateFilter,
    onClear: () -> Unit
) {
    val todayDate = today()
    val label = when (dateFilter) {
        is NestedDateFilter.Focus -> dateFilter.focus.title()
        is NestedDateFilter.Rolling -> {
            val rangeLabel = dateFilter.preset.window(todayDate)?.let { window ->
                nestedDateRangeLabel(window.start, window.endInclusive, todayDate)
            }
            if (rangeLabel != null) "${dateFilter.preset.label} · $rangeLabel" else dateFilter.preset.label
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .background(
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f),
                RoundedCornerShape(10.dp)
            )
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Default.DateRange,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
        Text(
            text = "Clear",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .clickable(onClick = onClear)
                .padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun NestedFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .height(28.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
            )
            .border(
                width = 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
                shape = RoundedCornerShape(8.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

private fun NestedDatePreset.displayLabel(): String = when (this) {
    NestedDatePreset.Today -> "Today"
    NestedDatePreset.Yesterday -> "Yesterday"
    NestedDatePreset.Tomorrow -> "Tomorrow"
    NestedDatePreset.ThisWeek -> "This week"
    NestedDatePreset.NextWeek -> "Next week"
    NestedDatePreset.ThisMonth -> "This month"
    NestedDatePreset.NextMonth -> "Next month"
}

// ---------------- display type ----------------

/**
 * Document-level root numbering. Opened from the More menu so the dialog can
 * spell out that it applies to the whole document, not a selected node.
 */
@Composable
internal fun NestedRootNumberingDialog(
    numberingStyle: NestedNumberingStyle,
    onSelect: (NestedNumberingStyle) -> Unit,
    onDismiss: () -> Unit
) {
    var pendingStyle by remember(numberingStyle) { mutableStateOf(numberingStyle) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Document root numbering") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Applies to every top-level item in this document. " +
                        "Numbering for an item's children is set per item in Item details.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                NestedNumberingStyle.entries.forEach { style ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { pendingStyle = style }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = pendingStyle == style,
                            onClick = { pendingStyle = style }
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(text = rootNumberingLabel(style))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onDismiss()
                    if (pendingStyle != numberingStyle) onSelect(pendingStyle)
                }
            ) {
                Text("Apply")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

private fun rootNumberingLabel(style: NestedNumberingStyle): String =
    if (style == NestedNumberingStyle.None) "Dots (no numbers)" else style.label

@Composable
internal fun NestedDisplayTypeMenu(
    selected: NestedDisplayType,
    onSelect: (NestedDisplayType) -> Unit,
    notePreviewLines: Int,
    onSelectNotePreviewLines: (Int) -> Unit,
    cleanModeEnabled: Boolean,
    onSelectCleanMode: (Boolean) -> Unit,
    readingTheme: NestedReadingTheme,
    onSelectReadingTheme: (NestedReadingTheme) -> Unit,
    paperBackground: NestedPaperBackground,
    onSelectPaperBackground: (NestedPaperBackground) -> Unit
) {
    var isPopupOpen by remember { mutableStateOf(false) }
    val visibleState = remember { MutableTransitionState(false) }

    Box(
        modifier = Modifier.wrapContentSize(Alignment.TopEnd)
    ) {
        IconButton(
            onClick = {
                isPopupOpen = true
                visibleState.targetState = true
            },
            modifier = Modifier.size(30.dp)
        ) {
            Icon(
                imageVector = selected.icon(),
                contentDescription = "view options",
                tint = if (
                    selected == NestedDisplayType.All &&
                    !cleanModeEnabled &&
                    readingTheme == NestedReadingTheme.Default &&
                    paperBackground == NestedPaperBackground.Plain
                ) {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                } else {
                    MaterialTheme.colorScheme.primary
                },
                modifier = Modifier.size(18.dp)
            )
        }

        if (isPopupOpen) {
            if (visibleState.isIdle && !visibleState.targetState) {
                isPopupOpen = false
            }

            Popup(
                alignment = Alignment.TopEnd,
                offset = IntOffset(x = 0, y = 130),
                onDismissRequest = { visibleState.targetState = false },
                properties = PopupProperties(focusable = true),
            ) {
                AnimatedVisibility(
                    visibleState = visibleState,
                    enter = scaleIn(
                        initialScale = 0.7f,
                        transformOrigin = TransformOrigin(1f, 0f),
                        animationSpec = tween(200)
                    ) + fadeIn(),
                    exit = scaleOut(
                        targetScale = 0.7f,
                        transformOrigin = TransformOrigin(1f, 0f),
                        animationSpec = tween(150)
                    ) + fadeOut()
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        tonalElevation = 8.dp,
                        modifier = Modifier
                            .padding(horizontal = 12.dp)
                            .heightIn(min = 36.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .padding(8.dp)
                                .heightIn(max = 460.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                NestedDisplayType.entries.forEach { displayType ->
                                    ViewOptionChip(
                                        icon = displayType.icon(),
                                        label = displayType.label(),
                                        selected = selected == displayType,
                                        onClick = {
                                            onSelect(displayType)
                                        }
                                    )
                                }
                            }
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                            )
                            Text(
                                text = "Note Preview",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                // 0 = icon only, -1 = unlimited, else a line cap.
                                NestedNotePreviewOptions.forEach { lines ->
                                    NestedFilterChip(
                                        label = nestedNotePreviewCompactLabel(lines),
                                        selected = notePreviewLines == lines,
                                        onClick = { onSelectNotePreviewLines(lines) }
                                    )
                                }
                            }
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                            )
                            Text(
                                text = "View",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                            NestedFilterChip(
                                label = "Clean mode",
                                selected = cleanModeEnabled,
                                onClick = { onSelectCleanMode(!cleanModeEnabled) }
                            )
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                            )
                            Text(
                                text = "Reading Theme",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                NestedReadingTheme.entries.forEach { theme ->
                                    NestedFilterChip(
                                        label = theme.displayName(),
                                        selected = readingTheme == theme,
                                        onClick = { onSelectReadingTheme(theme) }
                                    )
                                }
                            }
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                            )
                            Text(
                                text = "Paper Background",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                NestedPaperBackground.entries.forEach { bg ->
                                    NestedFilterChip(
                                        label = bg.displayName(),
                                        selected = paperBackground == bg,
                                        onClick = { onSelectPaperBackground(bg) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun NestedDisplayType.icon(): ImageVector =
    when (this) {
        NestedDisplayType.All -> Icons.AutoMirrored.Filled.ViewList
        NestedDisplayType.Working -> Icons.Default.Work
    }

internal fun NestedDisplayType.label(): String =
    when (this) {
        NestedDisplayType.All -> "All"
        NestedDisplayType.Working -> "Working"
    }

// ---------------- toolbar ----------------

@Composable
internal fun EditorToolbar(
    state: NestedEditorState.Active,
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    onExpandAll: () -> Unit,
    onCollapseAll: () -> Unit,
    onIndent: () -> Unit,
    onOutdent: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onAddChild: () -> Unit,
    onAddSibling: () -> Unit,
    onDelete: () -> Unit,
    onAddRoot: () -> Unit,
    onManageDetails: () -> Unit,
    onAddToDailyPlan: () -> Unit,
    onCopyToTask: () -> Unit,
    onCopySubtree: () -> Unit,
    onCutSubtree: () -> Unit,
    onPasteSubtree: (dateOffsetDays: Int) -> Unit,
    onDuplicate: (dateOffsetDays: Int, clearDates: Boolean) -> Unit,
    canPasteSubtree: Boolean,
    onEnterSelection: () -> Unit,
    onSortChildren: () -> Unit,
    onMoveTo: () -> Unit,
    focusSelectionEnabled: Boolean,
    onToggleFocusSelection: () -> Unit,
    onToggleTodayFocus: () -> Unit,
    onClearTodayFocus: () -> Unit,
    onJumpToTodayFocus: (String) -> Unit,
    onSelectRootNumberingStyle: (NestedNumberingStyle) -> Unit
) {
    val hasSelection = state.selectedItemId != null
    val selectedNode = state.selectedItemId?.let { id -> state.tree.nodeById[id] }
    val canZoomIn = hasSelection && (selectedNode?.hasChildren == true)
    val canSortChildren = selectedNode?.hasChildren == true
    val canMoveTo = state.selectedItemId?.let {
        !moveDestinations(state.tree.flatItems, it).isEmpty
    } == true
    val canZoomOut = state.zoomPath.isNotEmpty()
    val canAddSibling = hasSelection && (selectedNode?.item?.parentId != null)
    val hasCollapsible = state.tree.nodeById.values.any { it.hasChildren }
    var showMore by remember { mutableStateOf(false) }
    var showTodayFocus by remember { mutableStateOf(false) }
    var showRootNumbering by remember { mutableStateOf(false) }
    val todayFocusIds = state.todayFocusIds
    val selectedInTodayFocus = state.selectedItemId?.let { it in todayFocusIds } == true
    val todayFocusItems = remember(todayFocusIds, state.tree) {
        state.tree.flatItems.filter { it.id in todayFocusIds }
    }

    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(0.dp, Alignment.Start)
        ) {
            // Group 1: Zoom & Fold
            ToolbarButton(Icons.Default.ZoomIn, stringResource(Res.string.nested_zoom_in), canZoomIn, onZoomIn)
            ToolbarButton(Icons.Default.ZoomOut, stringResource(Res.string.nested_zoom_out), canZoomOut, onZoomOut)
            ToolbarToggleButton(
                icon = Icons.Default.CenterFocusStrong,
                label = stringResource(Res.string.nested_focus_selection),
                checked = focusSelectionEnabled,
                enabled = hasSelection || focusSelectionEnabled,
                onCheckedChange = { onToggleFocusSelection() }
            )
            Box {
                ToolbarToggleButton(
                    icon = Icons.Default.Today,
                    label = stringResource(Res.string.nested_today_focus),
                    checked = todayFocusIds.isNotEmpty(),
                    enabled = true,
                    onCheckedChange = { showTodayFocus = true }
                )
                DropdownMenu(
                    expanded = showTodayFocus,
                    onDismissRequest = { showTodayFocus = false }
                ) {
                    NestedMenuItem(
                        label = stringResource(
                            if (selectedInTodayFocus) Res.string.nested_remove_from_today_focus
                            else Res.string.nested_add_to_today_focus
                        ),
                        icon = if (selectedInTodayFocus) Icons.Default.Delete else Icons.Default.Add,
                        enabled = hasSelection
                    ) {
                        showTodayFocus = false
                        onToggleTodayFocus()
                    }
                    if (todayFocusItems.isNotEmpty()) {
                        HorizontalDivider()
                        todayFocusItems.forEach { item ->
                            NestedMenuItem(
                                label = item.text.ifBlank {
                                    stringResource(Res.string.nested_untitled_item)
                                },
                                icon = Icons.Default.CenterFocusStrong
                            ) {
                                showTodayFocus = false
                                onJumpToTodayFocus(item.id)
                            }
                        }
                        HorizontalDivider()
                    }
                    NestedMenuItem(
                        label = stringResource(Res.string.nested_clear_today_focus),
                        icon = Icons.Default.Delete,
                        enabled = todayFocusIds.isNotEmpty()
                    ) {
                        showTodayFocus = false
                        onClearTodayFocus()
                    }
                }
            }
            ToolbarButton(Icons.Default.UnfoldMore, stringResource(Res.string.nested_expand_all), hasCollapsible, onExpandAll)
            ToolbarButton(Icons.Default.UnfoldLess, stringResource(Res.string.nested_collapse_all), hasCollapsible, onCollapseAll)

            VerticalDivider(
                modifier = Modifier
                    .height(14.dp)
                    .padding(horizontal = 1.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
            )

            // Group 2: Indent & Move
            ToolbarButton(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(Res.string.nested_outdent), hasSelection, onOutdent)
            ToolbarButton(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(Res.string.nested_indent), hasSelection, onIndent)
            ToolbarButton(Icons.Default.KeyboardArrowUp, stringResource(Res.string.nested_move_up), hasSelection, onMoveUp)
            ToolbarButton(Icons.Default.KeyboardArrowDown, stringResource(Res.string.nested_move_down), hasSelection, onMoveDown)

            VerticalDivider(
                modifier = Modifier
                    .height(14.dp)
                    .padding(horizontal = 1.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
            )

            // Group 3: Add Items
            ToolbarButton(Icons.Default.Add, stringResource(Res.string.nested_add_child), hasSelection, onAddChild)
            ToolbarButton(Icons.AutoMirrored.Filled.NoteAdd, stringResource(Res.string.nested_add_sibling), canAddSibling, onAddSibling)

            VerticalDivider(
                modifier = Modifier
                    .height(14.dp)
                    .padding(horizontal = 1.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
            )

            // Group 4: More
            Box {
                ToolbarButton(Icons.Default.MoreVert, "More actions", true) { showMore = true }
                DropdownMenu(
                    expanded = showMore,
                    onDismissRequest = { showMore = false }
                ) {
                    NestedMenuItem("Details", Icons.Outlined.Info, hasSelection) {
                        showMore = false; onManageDetails()
                    }
                    NestedMenuItem("Add root item", Icons.Default.AddBox, true) {
                        showMore = false; onAddRoot()
                    }
                    NestedMenuItem("Select items", Icons.Default.SelectAll, true) {
                        showMore = false; onEnterSelection()
                    }
                    NestedMenuItem("Add to daily plan", Icons.Default.Today, hasSelection) {
                        showMore = false; onAddToDailyPlan()
                    }
                    NestedMenuItem("Copy to Task", Icons.Default.ContentCopy, hasSelection) {
                        showMore = false; onCopyToTask()
                    }
                    NestedMenuItem("Cut subtree", Icons.Default.ContentCut, hasSelection) {
                        showMore = false; onCutSubtree()
                    }
                    NestedMenuItem("Copy subtree", Icons.Default.FileCopy, hasSelection) {
                        showMore = false; onCopySubtree()
                    }
                    NestedMenuItem("Paste subtree", Icons.Default.ContentPaste, canPasteSubtree) {
                        showMore = false; onPasteSubtree(0)
                    }
                    NestedMenuItem("Paste subtree +1 week", Icons.Default.ContentPaste, canPasteSubtree) {
                        showMore = false; onPasteSubtree(7)
                    }
                    NestedMenuItem(stringResource(Res.string.nested_duplicate), Icons.Default.ControlPointDuplicate, hasSelection) {
                        showMore = false; onDuplicate(0, false)
                    }
                    val hasDates = selectedNode?.item?.let {
                        it.startDate != null || it.endDate != null
                    } == true
                    if (hasSelection && hasDates) {
                        NestedMenuItem("Duplicate +1 day", Icons.Default.ControlPointDuplicate, true) {
                            showMore = false; onDuplicate(1, false)
                        }
                        NestedMenuItem("Duplicate +1 week", Icons.Default.ControlPointDuplicate, true) {
                            showMore = false; onDuplicate(7, false)
                        }
                        NestedMenuItem("Duplicate without dates", Icons.Default.ControlPointDuplicate, true) {
                            showMore = false; onDuplicate(0, true)
                        }
                    }
                    NestedMenuItem(stringResource(Res.string.nested_batch_delete), Icons.Default.Delete, hasSelection) {
                        showMore = false; onDelete()
                    }
                    NestedMenuItem("Sort children", Icons.Default.SortByAlpha, canSortChildren) {
                        showMore = false; onSortChildren()
                    }
                    NestedMenuItem("Move to…", Icons.AutoMirrored.Filled.DriveFileMove, canMoveTo) {
                        showMore = false; onMoveTo()
                    }
                    NestedMenuItem(
                        "Document root numbering",
                        Icons.Default.FormatListNumbered,
                        !state.cleanModeEnabled
                    ) {
                        showMore = false
                        showRootNumbering = true
                    }
                }
            }
        }
    }
    if (showRootNumbering) {
        NestedRootNumberingDialog(
            numberingStyle = state.tree.document.numberingStyle,
            onSelect = onSelectRootNumberingStyle,
            onDismiss = { showRootNumbering = false }
        )
    }
}

@Composable
internal fun ToolbarButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(30.dp)) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f),
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
internal fun ToolbarToggleButton(
    icon: ImageVector,
    label: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    IconToggleButton(
        checked = checked,
        onCheckedChange = onCheckedChange,
        enabled = enabled,
        modifier = Modifier.size(30.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = when {
                !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)
                checked -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
            },
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
internal fun SelectionToolbar(
    state: NestedEditorState.Active,
    onToggleDone: () -> Unit,
    onDelete: () -> Unit,
    onExit: () -> Unit
) {
    val count = state.selection.selectedIds.size
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.primaryContainer)
            .padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        Text(
            text = "$count selected",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onPrimaryContainer
        )
        ToolbarButton(Icons.Default.Done, "Mark done", count > 0, onToggleDone)
        ToolbarButton(Icons.Default.Delete, stringResource(Res.string.nested_batch_delete), count > 0, onDelete)
        Text(text = "Exit", modifier = Modifier.clickable { onExit() })
    }
}

@Composable
internal fun EmptyNestedList(
    onAddItem: () -> Unit,
    title: String = "Nothing here yet",
    subtitle: String = "Start with a root item, then indent items to build your outline."
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 72.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Button(onClick = onAddItem) {
            Icon(Icons.Default.Add, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Add item")
        }
    }
}
