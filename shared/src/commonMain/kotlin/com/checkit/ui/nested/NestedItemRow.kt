package com.checkit.ui.nested

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.checkit.domain.TagItem
import com.checkit.domain.TaskPriority
import com.checkit.domain.nested.EffectiveRowVisuals
import com.checkit.domain.nested.GuideDot
import com.checkit.domain.nested.NestedBlockKind
import com.checkit.domain.nested.NestedCalloutLayout
import com.checkit.domain.nested.NestedColorToken
import com.checkit.domain.nested.NestedDocumentTree
import com.checkit.domain.nested.NestedFontFamily
import com.checkit.domain.nested.NestedGuideStyle
import com.checkit.domain.nested.NestedBorderStyle
import com.checkit.domain.nested.NestedHighlighterGeometry
import com.checkit.domain.nested.NestedPaperGeometry
import com.checkit.domain.nested.NestedListItem
import com.checkit.domain.nested.NestedMetricSummary
import com.checkit.domain.nested.NestedTextSize
import com.checkit.domain.nested.NestedTextStyle
import com.checkit.domain.nested.hasMissedDeadline
import com.checkit.ui.components.renderInlineMarkdown
import com.checkit.ui.isMetricOverdue
import com.checkit.ui.isValidForSave
import com.checkit.ui.nestedDateRangeLabel
import com.checkit.ui.noRippleClickable
import com.checkit.ui.toPlainString
import com.checkit.ui.theme.AppSymbols
import com.checkit.ui.theme.parseHexColorOrNull
import com.checkit.ui.today
import kotlinx.datetime.LocalDate
import kotlin.math.pow

// Palette shared with macOS NestedRowView (nestedDepthSolids).
private val nestedDepthSolids: List<Color> = listOf(
    Color(0xFFD97F5F), // 0 terracotta
    Color(0xFF7EA38A), // 1 sage
    Color(0xFF7B9EBD), // 2 dusty blue
    Color(0xFFC09F5E), // 3 warm sand
)

private const val nestedGuideSubtleAlpha = 0.18f
private const val nestedGuideStrongAlpha = 0.92f
private const val nestedDotSubtleAlpha = 0.5f
private const val nestedDotGuideEmojiSubtleAlpha = 0.35f
private const val nestedLeafDotSubtleAlpha = 0.35f

internal fun nestedDepthColor(depth: Int): Color =
    nestedDepthSolids[depth % nestedDepthSolids.size]

internal fun nestedGuideColor(level: Int, emphasized: Boolean = false, focusAlpha: Float = 1f): Color =
    nestedGuideColor(nestedDepthColor(level), emphasized, focusAlpha)

private fun nestedGuideColor(color: Color, emphasized: Boolean = false, focusAlpha: Float = 1f): Color =
    color.copy(
        alpha = (if (emphasized) nestedGuideStrongAlpha else nestedGuideSubtleAlpha) * focusAlpha
    )

internal fun nestedDotColor(
    color: Color,
    emphasized: Boolean = false,
    focusAlpha: Float = 1f,
    hasGuideGlyph: Boolean = false,
    isLeafDot: Boolean = false
): Color =
    color.copy(
        alpha = when {
            emphasized -> 1f
            hasGuideGlyph -> nestedDotGuideEmojiSubtleAlpha
            isLeafDot -> nestedLeafDotSubtleAlpha
            else -> nestedDotSubtleAlpha
        } * focusAlpha
    )

/**
 * Dash metrics match [com.checkit.domain.nested.NestedBorderStyle] so Compose and
 * SwiftUI draw the same guide pattern at any density.
 */
internal fun NestedGuideStyle.toPathEffect(density: Density): PathEffect? = when (this) {
    NestedGuideStyle.Solid -> null
    NestedGuideStyle.Dashed -> PathEffect.dashPathEffect(
        floatArrayOf(
            with(density) { 4.5.dp.toPx() },
            with(density) { 3.dp.toPx() }
        ),
        0f
    )
    NestedGuideStyle.Dotted -> PathEffect.dashPathEffect(
        floatArrayOf(
            with(density) { 0.5.dp.toPx() },
            with(density) { 2.8.dp.toPx() }
        ),
        0f
    )
}

@Composable
internal fun priorityColor(priority: TaskPriority): Color =
    remember(priority) { priority.priorityHex()?.parseHexColorOrNull() }
        ?: MaterialTheme.colorScheme.onSurfaceVariant

/** System-only Compose typeface for a curated row font family. */
internal fun NestedFontFamily.composeFontFamily(): FontFamily = when (this) {
    NestedFontFamily.Default -> FontFamily.SansSerif
    NestedFontFamily.Serif -> FontFamily.Serif
    NestedFontFamily.Mono -> FontFamily.Monospace
    NestedFontFamily.Hand -> FontFamily.Cursive
}

@Composable
internal fun nestedTextStyle(
    style: NestedTextStyle,
    size: NestedTextSize = NestedTextSize.Normal,
    fontFamily: NestedFontFamily = NestedFontFamily.Default
): TextStyle {
    val base = when (size) {
        NestedTextSize.Small -> MaterialTheme.typography.bodySmall
        NestedTextSize.Normal -> MaterialTheme.typography.bodyMedium
        NestedTextSize.Medium -> MaterialTheme.typography.titleMedium
        NestedTextSize.Large -> MaterialTheme.typography.titleLarge
        NestedTextSize.ExtraLarge -> MaterialTheme.typography.headlineSmall
        NestedTextSize.Huge -> MaterialTheme.typography.headlineMedium
    }
    var result = base.copy(fontFamily = fontFamily.composeFontFamily())
    if (fontFamily == NestedFontFamily.Hand) {
        result = result.copy(fontSize = TextUnit(base.fontSize.value + 1f, base.fontSize.type))
    }
    if (style.bold) result = result.copy(fontWeight = FontWeight.Bold)
    if (style.italic) result = result.copy(fontStyle = FontStyle.Italic)
    val decorations = buildList {
        if (style.strikethrough) add(TextDecoration.LineThrough)
        if (style.underline) add(TextDecoration.Underline)
    }
    if (decorations.isNotEmpty()) {
        result = result.copy(textDecoration = TextDecoration.combine(decorations))
    }
    return result
}

private const val italicTextAlpha = 0.72f
private const val quoteBarAlpha = 0.55f
private val quoteBarWidth = 3.dp
private val nestedRowMinCardWidth = 44.dp

@Composable
internal fun nestedTextColor(token: NestedColorToken, style: NestedTextStyle = NestedTextStyle.Normal): Color {
    val base = if (token == NestedColorToken.Default) MaterialTheme.colorScheme.onSurface else nestedColor(token)
    return if (style.italic) base.copy(alpha = base.alpha * italicTextAlpha) else base
}

@Composable
internal fun nestedColor(token: NestedColorToken): Color =
    remember(token) { token.hex()?.parseHexColorOrNull() }
        ?: MaterialTheme.colorScheme.onSurfaceVariant

@Composable
internal fun nestedHighlighterColor(token: NestedColorToken): Color =
    remember(token) { token.highlighterInkHex()?.parseHexColorOrNull() }
        ?: nestedColor(token)

private fun nestedPaletteColor(token: NestedColorToken): Color =
    token.hex()?.parseHexColorOrNull() ?: Color.Unspecified

/// Slightly lift pale swatches and soften dark ones so every paper tint has
/// similar presence on the warm canvas.
private fun nestedAdjustedBackgroundAlpha(token: NestedColorToken, base: Float): Float {
    val color = token.hex()?.parseHexColorOrNull() ?: return base
    fun linear(channel: Float): Float =
        if (channel <= 0.04045f) channel / 12.92f else ((channel + 0.055f) / 1.055f).pow(2.4f)
    val luminance = 0.2126f * linear(color.red) +
        0.7152f * linear(color.green) +
        0.0722f * linear(color.blue)
    val factor = (0.90f + (luminance - 0.15f) / 0.15f * 0.30f).coerceIn(0.90f, 1.20f)
    return base * factor
}

/**
 * Immutable inputs for one row, resolved once from the editor snapshot.
 *
 * The row receives this instead of the whole [NestedEditorState.Active], so a
 * selection or edit change only rewrites the affected row's inputs. The
 * annotation is a promise that nothing in here is mutated after construction;
 * [NestedListItem] is a read-model snapshot rebuilt by the repository.
 */
@Immutable
internal data class NestedRowSnapshot(
    val item: NestedListItem,
    val hasChildren: Boolean,
    val depth: Int,
    val isInCheckedBranch: Boolean,
    val isContext: Boolean,
    val isSelected: Boolean,
    val isEditing: Boolean,
    val isSelectionActive: Boolean,
    val isAddingItem: Boolean,
    val summary: NestedMetricSummary,
    val guideBaseColor: Color,
    val guideBaseStyle: NestedGuideStyle,
    val continuingLevels: Set<Int>,
    val branchBaseColor: Color,
    val branchGuideStyle: NestedGuideStyle,
    val continuingGuideColors: Map<Int, Color>,
    val continuingGuideStyles: Map<Int, NestedGuideStyle>,
    /**
     * False when the direct parent is a Paragraph/Quote block with no guide
     * dot, so the branch connector into this row is omitted.
     */
    val parentHasGuideDot: Boolean,
    /**
     * Ordinal to draw in the guide slot, or null for a dot. Resolved here so
     * an explicit [NestedListItem.guideDot] emoji still wins.
     */
    val numberText: String?
)

/** Row events hoisted to the editor. One stable instance is shared by all rows. */
@Stable
internal class NestedRowActions(
    val toggleCollapsed: (String) -> Unit,
    val zoomToItem: (String) -> Unit,
    val selectItem: (String) -> Unit,
    val toggleSelect: (String) -> Unit,
    val startEditText: (String) -> Unit,
    val cancelAddItem: () -> Unit,
    val toggleChecked: (String) -> Unit,
    val saveItemText: (String, String) -> Unit,
    val startAddSibling: (String) -> Unit
)

/**
 * Heavy, tree-derived part of row inputs. Recomputed only when the visible
 * rows or tree change, so selection/edit churn does not rebuild guide maps or
 * re-format numbering for every row.
 */
internal data class NestedRowBase(
    val item: NestedListItem,
    val hasChildren: Boolean,
    val depth: Int,
    val isInCheckedBranch: Boolean,
    val isContext: Boolean,
    val summary: NestedMetricSummary,
    val guideBaseColor: Color,
    val guideBaseStyle: NestedGuideStyle,
    val continuingLevels: Set<Int>,
    val branchBaseColor: Color,
    val branchGuideStyle: NestedGuideStyle,
    val continuingGuideColors: Map<Int, Color>,
    val continuingGuideStyles: Map<Int, NestedGuideStyle>,
    val parentHasGuideDot: Boolean,
    val numberText: String?
) {
    fun toSnapshot(
        selection: SelectionState,
        selectedItemId: String?,
        editingTextItemId: String?,
        isAddingItem: Boolean
    ): NestedRowSnapshot {
        val item = item
        val isSelected = item.id in selection.selectedIds ||
            (!selection.isActive && selectedItemId == item.id)
        return NestedRowSnapshot(
            item = item,
            hasChildren = hasChildren,
            depth = depth,
            isInCheckedBranch = isInCheckedBranch,
            isContext = isContext,
            isSelected = isSelected,
            isEditing = editingTextItemId == item.id,
            isSelectionActive = selection.isActive,
            isAddingItem = isAddingItem,
            summary = summary,
            guideBaseColor = guideBaseColor,
            guideBaseStyle = guideBaseStyle,
            continuingLevels = continuingLevels,
            branchBaseColor = branchBaseColor,
            branchGuideStyle = branchGuideStyle,
            continuingGuideColors = continuingGuideColors,
            continuingGuideStyles = continuingGuideStyles,
            parentHasGuideDot = parentHasGuideDot,
            numberText = numberText
        )
    }
}

/**
 * Resolve the tree-derived base inputs for one visible row. Called per visible
 * row while the outline projection is rebuilt, never from inside the row.
 */
internal fun nestedRowBase(
    row: VisibleNestedRow,
    tree: NestedDocumentTree,
    guidesHidden: Boolean = false
): NestedRowBase {
    val item = row.node.item
    if (guidesHidden) {
        // Clean mode skips all guide owner/color/style/numbering lookups.
        return NestedRowBase(
            item = item,
            hasChildren = row.node.hasChildren,
            depth = row.depth,
            isInCheckedBranch = row.isInCheckedBranch,
            isContext = row.isContext,
            summary = tree.metricSummaryById[item.id] ?: NestedMetricSummary(),
            guideBaseColor = Color.Transparent,
            guideBaseStyle = NestedGuideStyle.Solid,
            continuingLevels = emptySet(),
            branchBaseColor = Color.Transparent,
            branchGuideStyle = NestedGuideStyle.Solid,
            continuingGuideColors = emptyMap(),
            continuingGuideStyles = emptyMap(),
            parentHasGuideDot = false,
            numberText = null
        )
    }
    val branchBaseColor = (row.depth - 1).takeIf { it >= 0 }?.let { parentDepth ->
        row.ancestorGuideOwners[parentDepth]?.let { parentId ->
            tree.itemById[parentId]?.guideDotColor?.let(::nestedPaletteColor)
        } ?: nestedDepthColor(parentDepth)
    } ?: nestedDepthColor(0)
    val continuingGuideColors = if (row.continuingGuideOwners.isEmpty()) {
        emptyMap()
    } else {
        row.continuingGuideOwners.mapValues { (level, ownerId) ->
            tree.itemById[ownerId]?.guideDotColor?.let(::nestedPaletteColor)
                ?: nestedDepthColor(level)
        }
    }
    val branchGuideStyle = (row.depth - 1).takeIf { it >= 0 }?.let { parentDepth ->
        row.ancestorGuideOwners[parentDepth]?.let { parentId ->
            tree.itemById[parentId]?.guideStyle
        }
    } ?: NestedGuideStyle.Solid
    val continuingGuideStyles = if (row.continuingGuideOwners.isEmpty()) {
        emptyMap()
    } else {
        row.continuingGuideOwners.mapValues { (_, ownerId) ->
            tree.itemById[ownerId]?.guideStyle ?: NestedGuideStyle.Solid
        }
    }
    // A vertical guide is owned by the ancestor at that depth. Hide only the
    // line whose owner has no guide dot (Paragraph/Quote); guide-dot ancestors
    // keep drawing through prose rows. Missing owners preserve legacy behavior.
    val visibleContinuingLevels = row.continuingLevels.filterTo(HashSet()) { level ->
        val ownerId = row.continuingGuideOwners[level] ?: return@filterTo true
        val owner = tree.itemById[ownerId] ?: return@filterTo true
        owner.block == NestedBlockKind.Outline
    }
    val parentHasGuideDot = if (row.depth == 0) {
        true
    } else {
        val parentId = row.ancestorGuideOwners[row.depth - 1] ?: item.parentId
        val parent = parentId?.let { tree.itemById[it] }
        parent == null || parent.block == NestedBlockKind.Outline
    }
    return NestedRowBase(
        item = item,
        hasChildren = row.node.hasChildren,
        depth = row.depth,
        isInCheckedBranch = row.isInCheckedBranch,
        isContext = row.isContext,
        summary = tree.metricSummaryById[item.id] ?: NestedMetricSummary(),
        guideBaseColor = item.guideDotColor?.let(::nestedPaletteColor) ?: nestedDepthColor(row.depth),
        guideBaseStyle = item.guideStyle,
        continuingLevels = visibleContinuingLevels,
        branchBaseColor = branchBaseColor,
        branchGuideStyle = branchGuideStyle,
        continuingGuideColors = continuingGuideColors,
        continuingGuideStyles = continuingGuideStyles,
        parentHasGuideDot = parentHasGuideDot,
        numberText = if (
            item.block == NestedBlockKind.Outline &&
            (item.guideDot == null || GuideDot.isNoDot(item.guideDot))
        ) {
            val style = if (item.parentId == null) {
                tree.document.numberingStyle
            } else {
                tree.itemById[item.parentId]?.numberingStyle ?: com.checkit.domain.nested.NestedNumberingStyle.None
            }
            if (style != com.checkit.domain.nested.NestedNumberingStyle.None) {
                com.checkit.domain.nested.formatNestedNumber(
                    style = style,
                    ordinal = row.node.ordinal,
                    ancestorOrdinals = tree.ancestorOrdinals(item.id)
                )
            } else {
                null
            }
        } else {
            null
        }
    )
}

/**
 * Resolve the immutable row inputs from the editor state. Convenience wrapper
 * for callers that do not separately cache [NestedRowBase].
 */
internal fun nestedRowSnapshot(
    row: VisibleNestedRow,
    tree: NestedDocumentTree,
    selection: SelectionState,
    selectedItemId: String?,
    editingTextItemId: String?,
    isAddingItem: Boolean
): NestedRowSnapshot =
    nestedRowBase(row, tree).toSnapshot(
        selection = selection,
        selectedItemId = selectedItemId,
        editingTextItemId = editingTextItemId,
        isAddingItem = isAddingItem
    )

/**
 * Guide-emoji text style. Emoji fonts ship a tall line box; trimming keeps the glyph optically centred.
 */
internal val nestedGuideEmojiStyle = TextStyle(
    fontSize = 14.sp,
    lineHeight = 14.sp,
    textAlign = TextAlign.Center,
    lineHeightStyle = LineHeightStyle(
        alignment = LineHeightStyle.Alignment.Center,
        trim = LineHeightStyle.Trim.Both
    ),
    platformStyle = guideEmojiPlatformStyle()
)

/**
 * Number drawn in the guide badge. Tabular figures keep 1..N from shifting
 * horizontally as siblings are inserted or removed.
 */
internal val nestedGuideNumberStyle = TextStyle(
    fontSize = 10.sp,
    lineHeight = 10.sp,
    fontWeight = FontWeight.SemiBold,
    textAlign = TextAlign.Center,
    fontFeatureSettings = "tnum",
    lineHeightStyle = LineHeightStyle(
        alignment = LineHeightStyle.Alignment.Center,
        trim = LineHeightStyle.Trim.Both
    )
)

@Composable
internal fun NestedItemRow(
    snapshot: NestedRowSnapshot,
    actions: NestedRowActions,
    spineLevel: Int?,
    isSpineRoot: Boolean,
    focusTier: NestedFocusTier = NestedFocusTier.None,
    /** Today Focus wash: row belongs to a marked subtree. */
    isInTodayFocus: Boolean = false,
    /** First/last row of a marked subtree, so the band's outer corners round. */
    isFirstTodayFocus: Boolean = false,
    isLastTodayFocus: Boolean = false,
    /** 0 = note icon only, -1 = unlimited, else the preview line cap. */
    notePreviewLines: Int = NestedNotePreviewDefault,
    /** Clean mode: hide vertical guides and guide dots, keeping indentation. */
    guidesHidden: Boolean = false,
    /** Animated guide/dot opacity (1 = normal, 0 = Clean mode). */
    guideAlpha: Float = 1f,
    isDragActive: Boolean = false,
    isDragged: Boolean = false,
    isFirstVisibleRow: Boolean = false,
    density: Density = LocalDensity.current,
    todayDate: LocalDate = today()
) {
    val item = snapshot.item
    val depth = snapshot.depth
    val isOutlineBlock = item.block == NestedBlockKind.Outline
    val isQuoteBlock = item.block == NestedBlockKind.Quote
    val isDividerBlock = item.block == NestedBlockKind.Divider
    val headingTopPadding = if (
        !isFirstVisibleRow && (isOutlineBlock || item.block == NestedBlockKind.Paragraph)
    ) {
        when (item.textSize) {
            NestedTextSize.Large -> 6.dp
            NestedTextSize.ExtraLarge, NestedTextSize.Huge -> 10.dp
            else -> 0.dp
        }
    } else {
        0.dp
    }
    val effectiveTextStyle = if (isQuoteBlock) item.textStyle.copy(italic = true) else item.textStyle
    val hasChildren = snapshot.hasChildren
    val continuingLevels = snapshot.continuingLevels
    val guideBaseColor = snapshot.guideBaseColor
    val guideBaseStyle = snapshot.guideBaseStyle
    val branchBaseColor = snapshot.branchBaseColor
    val branchGuideStyle = snapshot.branchGuideStyle
    val continuingGuideColors = snapshot.continuingGuideColors
    val continuingGuideStyles = snapshot.continuingGuideStyles
    val parentHasGuideDot = snapshot.parentHasGuideDot
    val isSelected = snapshot.isSelected
    val isEditing = snapshot.isEditing
    val isEmphasized = isSelected || isEditing

    val focusAlpha = animateFloatAsState(
        targetValue = when (focusTier) {
            NestedFocusTier.None, NestedFocusTier.Focused -> 1f
            NestedFocusTier.Path -> 0.72f
            NestedFocusTier.Outside -> 0.45f
        },
        animationSpec = tween(durationMillis = 140),
        label = "nestedFocusAlpha"
    )
    val todayFocusWashColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
    val todayFocusPath = remember { Path() }
    val baseTextColor = when {
        snapshot.isContext && !isEmphasized -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
        snapshot.isInCheckedBranch -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.68f)
        item.textColor != NestedColorToken.Default -> nestedColor(item.textColor)
        else -> MaterialTheme.colorScheme.onSurface
    }
    val itemTextColor = if (effectiveTextStyle.italic) {
        baseTextColor.copy(alpha = baseTextColor.alpha * italicTextAlpha)
    } else {
        baseTextColor
    }
    val itemTextStyle = nestedTextStyle(effectiveTextStyle, item.textSize, item.fontFamily)
    val itemTextDecoration = run {
        val baseDecoration = itemTextStyle.textDecoration ?: TextDecoration.None
        val decorations = buildList {
            if (baseDecoration != TextDecoration.None) add(baseDecoration)
            if (item.checked && isOutlineBlock) add(TextDecoration.LineThrough)
        }
        if (decorations.isEmpty()) TextDecoration.None else TextDecoration.combine(decorations)
    }

    val guideEmoji = GuideDot.emoji(item.guideDot)
    val guideSymbolKey = GuideDot.symbolKey(item.guideDot)
    val hasGuideGlyph = guideEmoji != null || guideSymbolKey != null
    val numberText = snapshot.numberText
    // Numbering takes precedence, and parent rows keep their collapse ring.
    val hidesLeafDot = isOutlineBlock &&
        GuideDot.isNoDot(item.guideDot) &&
        !hasChildren &&
        numberText == null
    val showCleanChevron = isSelected && isOutlineBlock && hasChildren && (guidesHidden || guideAlpha < 1f)
    val lacksBranchGlyph = !isOutlineBlock || hidesLeafDot
    val metadataAlpha by animateFloatAsState(
        targetValue = if (guidesHidden && !isSelected) 0.45f else 1f,
        animationSpec = tween(durationMillis = 150),
        label = "nestedMetadataAlpha"
    )
    val dotSize = when {
        hasChildren && hasGuideGlyph -> 20.dp
        hasGuideGlyph -> 18.dp
        numberText != null -> 18.dp
        hasChildren -> 14.dp
        else -> 6.dp
    }
    val dotTop = 16.dp - dotSize / 2

    // A callout preset supplies the frame defaults; explicit row formatting
    // overrides them. Resolved in shared code so the SwiftUI row matches.
    val visuals: EffectiveRowVisuals = remember(
        item.block,
        item.callout,
        item.calloutLayout,
        item.backgroundColor,
        item.borderColor,
        item.borderShape,
        item.borderStyle,
        item.borderWidth
    ) {
        item.resolveVisuals()
    }
    val calloutSpec = visuals.calloutSpec
    val isRailCallout = visuals.layout == NestedCalloutLayout.Rail
    val isTabCallout = visuals.layout == NestedCalloutLayout.Tab

    // Frame accent: the row's border color, else the callout's accent.
    val frameAccent = visuals.borderToken
        .takeIf { it != NestedColorToken.Default }
        ?.let { nestedColor(it) }

    val frameShape = remember(visuals.shape) { NestedCardShape(visuals.shape) }
    val hasLeftRailLayout = isRailCallout || isQuoteBlock
    // Shared rule: procedural paper styles apply to card layouts only, leaving
    // quotes and rail callouts to their leading bar.
    val applyPaperFill = visuals.usesPaperFill
    val applyPaperStroke = visuals.usesPaperStroke
    val applyPaperStyle = visuals.usesPaperStyle

    val frameStroke = if (isRailCallout) {
        null
    } else {
        remember(visuals.borderStyle, visuals.borderWidthDp, density.density) {
            visuals.borderStyle.toStroke(with(density) { visuals.borderWidthDp.dp.toPx() }, density)
        }
    }

    val baseBorderColor = frameAccent
        ?: MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
    val frameBorderColor = baseBorderColor
    val frameShapeForPadding = visuals.shape

    val paperSeed = remember(item.id) { NestedHighlighterGeometry.seedFor(item.id) }
    // Opaque pastel in light themes, a muted surface tint in dark themes so
    // the row text keeps its contrast. `bgAlpha` does not apply to filled paper styles.
    val paperFillTintFraction = if (visuals.borderStyle == NestedBorderStyle.WashiTape) {
        EffectiveRowVisuals.WASHI_TAPE_TINT_FRACTION
    } else {
        EffectiveRowVisuals.HIGHLIGHTER_TINT_FRACTION
    }
    val paperFill = if (applyPaperFill) {
        lerp(
            MaterialTheme.colorScheme.surface,
            nestedHighlighterColor(visuals.bgToken),
            paperFillTintFraction
        )
    } else {
        Color.Transparent
    }

    val frameTint = if (!applyPaperFill && visuals.bgToken != NestedColorToken.Default) {
        nestedColor(visuals.bgToken).copy(
            alpha = nestedAdjustedBackgroundAlpha(visuals.bgToken, visuals.bgAlpha)
        )
    } else {
        null
    }

    val leftRailWidth = if (isQuoteBlock) quoteBarWidth else visuals.borderWidthDp.dp
    val leftRailColor: Color? = if (isQuoteBlock) {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = quoteBarAlpha)
    } else if (hasLeftRailLayout) {
        frameAccent
    } else {
        null
    }
    // The Tab badge is fixed-height so its vertical center can sit exactly on
    // the card's top border. Shared with NestedCalloutVisuals.
    val tabChipHalf = NestedCalloutTabBadgeHeight / 2
    val tabHeaderGap = (visuals.layout?.headerGapDp() ?: 3).dp

    // Card fill behind the callout frame. The Tab badge is drawn as an
    // overlay sibling, so this wash does not need to hide the top stroke.
    // Selection and editing keep the chosen paper tint and use a border.
    val frameBackground = if (applyPaperFill) Color.Transparent else frameTint ?: Color.Transparent
    val railBackground = Color.Transparent
    val emphasisStroke = if (isEmphasized) {
        Stroke(width = with(density) { 2.dp.toPx() }, cap = StrokeCap.Round)
    } else {
        null
    }

    // Reusable Paths to avoid allocating on every draw frame.
    val branchPath = remember { Path() }
    val guidePathEffects = remember(density, guideAlpha > 0f) {
        if (guideAlpha <= 0f) {
            emptyMap()
        } else {
            NestedGuideStyle.entries.associateWith { it.toPathEffect(density) }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = focusAlpha.value }
            .drawWithCache {
                val radius = 6.dp.toPx()
                val inset = 3.dp.toPx()
                val topRadius = if (isFirstTodayFocus) radius else 0f
                val bottomRadius = if (isLastTodayFocus) radius else 0f
                val dotSizePx = dotSize.toPx()
                val dotTopPx = dotTop.toPx()
                val dotCenterY = dotTopPx + dotSizePx / 2
                val dotBottomY = dotTopPx + dotSizePx
                val strokeWidth = 1.dp.toPx()
                val curveRadius = 6.dp.toPx()
                val stepX = 16.dp.toPx()
                val baseX = 8.dp.toPx()
                val branchStroke = Stroke(
                    width = strokeWidth,
                    cap = StrokeCap.Round,
                    pathEffect = guidePathEffects[branchGuideStyle]
                )

                onDrawBehind {
                    if (isInTodayFocus) {
                        // Continuous wash band behind the guides and row card,
                        // matching the macOS Today Focus wash.
                        todayFocusPath.rewind()
                        todayFocusPath.addRoundRect(
                            RoundRect(
                                left = inset,
                                top = 0f,
                                right = size.width - inset,
                                bottom = size.height,
                                topLeftCornerRadius = CornerRadius(topRadius),
                                topRightCornerRadius = CornerRadius(topRadius),
                                bottomLeftCornerRadius = CornerRadius(bottomRadius),
                                bottomRightCornerRadius = CornerRadius(bottomRadius)
                            )
                        )
                        drawPath(
                            path = todayFocusPath,
                            color = todayFocusWashColor
                        )
                    }
                    if (!isDragged && guideAlpha > 0f) {
                        continuingLevels.forEach { level ->
                            val x = level * stepX + baseX
                            drawLine(
                                color = nestedGuideColor(
                                    continuingGuideColors.getValue(level),
                                    emphasized = level == spineLevel
                                ),
                                start = Offset(x, 0f),
                                end = Offset(x, size.height),
                                strokeWidth = strokeWidth,
                                cap = StrokeCap.Round,
                                pathEffect = guidePathEffects[continuingGuideStyles.getValue(level)],
                                alpha = guideAlpha
                            )
                        }

                        // Dotless prose rows have no branch connector to
                        // terminate an outline parent's guide line. Keep that
                        // line full-height when they are the parent's last
                        // child instead of dropping it between siblings.
                        if (
                            depth > 0 &&
                            lacksBranchGlyph &&
                            parentHasGuideDot &&
                            depth - 1 !in continuingLevels
                        ) {
                            val x = (depth - 1) * stepX + baseX
                            drawLine(
                                color = nestedGuideColor(
                                    branchBaseColor,
                                    emphasized = depth - 1 == spineLevel
                                ),
                                start = Offset(x, 0f),
                                end = Offset(x, size.height),
                                strokeWidth = strokeWidth,
                                cap = StrokeCap.Round,
                                pathEffect = guidePathEffects[branchGuideStyle],
                                alpha = guideAlpha
                            )
                        }

                        if (depth > 0 && isOutlineBlock && parentHasGuideDot && !hidesLeafDot) {
                            val x = (depth - 1) * stepX + baseX
                            val xDot = depth * stepX + baseX
                            val lineEnd = xDot - (dotSizePx / 2)
                            branchPath.rewind()
                            if (depth - 1 in continuingLevels) {
                                branchPath.moveTo(x, dotCenterY - curveRadius)
                            } else {
                                branchPath.moveTo(x, 0f)
                                branchPath.lineTo(x, dotCenterY - curveRadius)
                            }
                            branchPath.quadraticTo(x, dotCenterY, x + curveRadius, dotCenterY)
                            branchPath.lineTo(lineEnd, dotCenterY)
                            drawPath(
                                path = branchPath,
                                color = nestedGuideColor(
                                    branchBaseColor,
                                    emphasized = depth - 1 == spineLevel
                                ),
                                style = branchStroke,
                                alpha = guideAlpha
                            )
                        }

                        if (isOutlineBlock && hasChildren && !item.collapsed) {
                            val x = depth * stepX + baseX
                            drawLine(
                                color = nestedGuideColor(guideBaseColor, emphasized = isEmphasized || isSpineRoot),
                                start = Offset(x, dotBottomY),
                                end = Offset(x, size.height),
                                strokeWidth = strokeWidth,
                                cap = StrokeCap.Round,
                                pathEffect = guidePathEffects[guideBaseStyle],
                                alpha = guideAlpha
                            )
                        }
                    }
                }
            }
    ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = (depth * 16).dp),
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    modifier = Modifier
                        .width(24.dp)
                        .height(36.dp)
                        .then(
                            if (!guidesHidden || showCleanChevron) {
                                Modifier.noRippleClickable(
                                    enabled = hasChildren && isOutlineBlock,
                                    onClick = { actions.toggleCollapsed(item.id) },
                                    onDoubleClick = { actions.zoomToItem(item.id) }
                                )
                            } else {
                                Modifier
                            }
                        ),
                    contentAlignment = Alignment.TopStart
                ) {
                    if (guideAlpha > 0f && isOutlineBlock && !hidesLeafDot) {
                    val dotColor = nestedDotColor(
                        guideBaseColor,
                        emphasized = isEmphasized || isSpineRoot,
                        hasGuideGlyph = hasGuideGlyph,
                        isLeafDot = !hasChildren && numberText == null
                    )
                    val ringStroke = when {
                        hasGuideGlyph && (isEmphasized || isSpineRoot) -> 1.25.dp
                        hasGuideGlyph -> 1.dp
                        isEmphasized || isSpineRoot -> 2.dp
                        else -> 1.5.dp
                    }
                    val numberBadgeWidth = when {
                        numberText == null -> dotSize
                        numberText.length >= 5 -> 30.dp
                        numberText.length == 4 -> 26.dp
                        else -> dotSize
                    }
                    val badgeShape = if (numberText != null && numberText.length >= 4) RoundedCornerShape(5.dp) else CircleShape

                    Box(
                        modifier = Modifier
                            .width(16.dp)
                            .height(36.dp)
                            .graphicsLayer { alpha = guideAlpha },
                        contentAlignment = Alignment.TopCenter
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(top = dotTop)
                                .requiredSize(width = numberBadgeWidth, height = dotSize)
                                .then(
                                    when {
                                        numberText != null -> Modifier
                                            .background(
                                                guideBaseColor.copy(
                                                    alpha = if (isEmphasized || isSpineRoot) 0.30f else 0.16f
                                                ),
                                                badgeShape
                                            )
                                            .then(
                                                if (hasChildren) {
                                                    Modifier.border(ringStroke, dotColor, badgeShape)
                                                } else {
                                                    Modifier
                                                }
                                            )
                                        hasChildren -> Modifier
                                            .then(
                                                if (hasGuideGlyph && item.collapsed) {
                                                    Modifier.background(
                                                        dotColor.copy(alpha = 0.22f),
                                                        CircleShape
                                                    )
                                                } else {
                                                    Modifier
                                                }
                                            )
                                            .border(ringStroke, dotColor, CircleShape)
                                        hasGuideGlyph -> Modifier
                                        else -> Modifier.background(dotColor, CircleShape)
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            when {
                                guideSymbolKey != null -> Icon(
                                    imageVector = AppSymbols.materialIcon(guideSymbolKey),
                                    contentDescription = null,
                                    tint = guideBaseColor,
                                    modifier = Modifier.size(16.dp)
                                )
                                guideEmoji != null -> Text(
                                    text = guideEmoji,
                                    style = nestedGuideEmojiStyle,
                                    softWrap = false,
                                    maxLines = 1,
                                    overflow = TextOverflow.Visible
                                )
                                numberText != null -> Text(
                                    text = numberText,
                                    style = nestedGuideNumberStyle.copy(
                                        fontSize = when {
                                            numberText.length >= 5 -> 7.sp
                                            numberText.length == 4 -> 7.5.sp
                                            numberText.length == 3 -> 8.sp
                                            numberText.length == 2 -> 9.sp
                                            else -> 10.sp
                                        },
                                        lineHeight = when {
                                            numberText.length >= 5 -> 7.sp
                                            numberText.length == 4 -> 7.5.sp
                                            numberText.length == 3 -> 8.sp
                                            numberText.length == 2 -> 9.sp
                                            else -> 10.sp
                                        }
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    softWrap = false,
                                    maxLines = 1,
                                    overflow = TextOverflow.Clip
                                )
                                item.collapsed && hasChildren -> Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(dotColor)
                                )
                            }
                        }
                    }
                    }
                    if (showCleanChevron) {
                        Box(
                            modifier = Modifier
                                .width(16.dp)
                                .height(36.dp)
                                .graphicsLayer { alpha = 1f - guideAlpha },
                            contentAlignment = Alignment.TopCenter
                        ) {
                            Icon(
                                imageVector = if (item.collapsed) {
                                    Icons.AutoMirrored.Filled.KeyboardArrowRight
                                } else {
                                    Icons.Default.KeyboardArrowDown
                                },
                                contentDescription = if (item.collapsed) "Expand" else "Collapse",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                modifier = Modifier
                                    .padding(top = 7.dp)
                                    .size(18.dp)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .offset(x = (-8).dp)
                        .combinedClickable(
                            onClick = {
                                if (snapshot.isSelectionActive) {
                                    actions.toggleSelect(item.id)
                                } else {
                                    actions.selectItem(item.id)
                                    if (snapshot.isAddingItem) actions.cancelAddItem()
                                }
                            },
                            onDoubleClick = {
                                if (!snapshot.isSelectionActive && !isDividerBlock) {
                                    actions.startEditText(item.id)
                                }
                            }
                        )
                ) {
                    if (isDividerBlock) {
                        NestedDividerRow(
                            item = item,
                            strokeWidthDp = visuals.borderWidthDp,
                            isSelected = isEmphasized,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                    Column(
                        modifier = Modifier
                            .widthIn(min = nestedRowMinCardWidth)
                            // Hug the content like the macOS row card; expand
                            // full width only while editing multiline text.
                            .then(
                                if (isEditing) {
                                    Modifier.fillMaxWidth()
                                } else {
                                    Modifier.width(IntrinsicSize.Max)
                                }
                            )
                            // Reserve the badge's top half above the card so
                            // the border can run through its vertical center.
                            .padding(top = if (isTabCallout) tabChipHalf else 0.dp)
                            .then(
                                when {
                                    applyPaperFill -> Modifier.drawWithCache {
                                        val path = NestedPaperGeometry
                                            .pathData(visuals.borderStyle, size.width, size.height, paperSeed)
                                            .toComposePath(closeSubpaths = true)
                                        val fill = paperFill
                                        onDrawBehind { drawPath(path = path, color = fill) }
                                    }
                                    applyPaperStroke -> Modifier.drawWithCache {
                                        val path = NestedPaperGeometry
                                            .pathData(visuals.borderStyle, size.width, size.height, paperSeed)
                                            .toComposePath(closeSubpaths = false)
                                        val stroke = Stroke(
                                            width = visuals.borderWidthDp.dp.toPx(),
                                            cap = StrokeCap.Round,
                                            join = androidx.compose.ui.graphics.StrokeJoin.Round
                                        )
                                        val strokeColor = frameBorderColor
                                        val bgColor = frameBackground
                                        val cornerRadius = CornerRadius(4.dp.toPx())
                                        onDrawBehind {
                                            if (bgColor != Color.Transparent) {
                                                drawRoundRect(color = bgColor, cornerRadius = cornerRadius)
                                            }
                                            drawPath(path = path, color = strokeColor, style = stroke)
                                        }
                                    }
                                    hasLeftRailLayout -> {
                                        // The rail replaces the card; keep the bar
                                        // and draw bordering chrome only when selected.
                                        Modifier
                                            .clip(RectangleShape)
                                            .background(railBackground)
                                    }
                                    else -> Modifier
                                        .clip(frameShape)
                                        .background(frameBackground)
                                }
                            )
                            .then(
                                if (leftRailColor != null) {
                                    Modifier.drawBehind {
                                        drawRect(
                                            color = leftRailColor,
                                            size = Size(leftRailWidth.toPx(), size.height)
                                        )
                                    }
                                } else {
                                    Modifier
                                }
                            )
                            .then(
                                when {
                                    isEmphasized -> Modifier.nestedCardBorder(
                                        // Paper styles ignore the card shape; mark
                                        // selection with a soft rounded outline.
                                        if (applyPaperStyle) RoundedCornerShape(6.dp) else frameShape,
                                        emphasisStroke,
                                        MaterialTheme.colorScheme.primary
                                    )
                                    hasLeftRailLayout || applyPaperStyle -> Modifier
                                    else -> Modifier.nestedCardBorder(
                                        frameShape,
                                        frameStroke,
                                        frameBorderColor
                                    )
                                }
                            )
                            .padding(
                                horizontal = when {
                                    applyPaperFill -> 14.dp // Clear ragged brush caps & torn tape ends.
                                    visuals.borderStyle == NestedBorderStyle.SketchBox -> 11.dp
                                    visuals.borderStyle == NestedBorderStyle.Underline -> 8.dp
                                    else -> 8.dp + frameShapeForPadding.horizontalContentPadding()
                                }
                            )
                            .padding(
                                // Tab's badge straddles the border: reserve its
                                // bottom half plus the header gap above the text.
                                top = (if (isTabCallout) {
                                    tabChipHalf + tabHeaderGap
                                } else {
                                    6.dp + if (applyPaperStyle) 0.dp else frameShapeForPadding.verticalContentPadding()
                                }) + headingTopPadding,
                                bottom = 6.dp + when {
                                    visuals.borderStyle == NestedBorderStyle.Underline -> 3.dp
                                    applyPaperStyle -> 0.dp
                                    else -> frameShapeForPadding.verticalContentPadding()
                                }
                            )
                            .then(
                                if (hasLeftRailLayout) Modifier.padding(start = leftRailWidth + 6.dp) else Modifier
                            )
                    ) {
                        if (calloutSpec != null && frameAccent != null && !isTabCallout) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                NestedCalloutHeader(
                                    iconKey = item.effectiveCalloutIconKey(),
                                    title = item.calloutTitle ?: item.callout.displayName(),
                                    accent = frameAccent,
                                    placement = visuals.titlePlacementOrDefault
                                )
                            }
                            Spacer(Modifier.height(tabHeaderGap))
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (item.checkboxEnabled && isOutlineBlock) {
                                Checkbox(
                                    checked = item.checked,
                                    onCheckedChange = { actions.toggleChecked(item.id) },
                                    modifier = Modifier.size(20.dp).scale(0.7f).align(Alignment.Top),
                                    colors = CheckboxDefaults.colors(uncheckedBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f))
                                )
                            } else {
                                Spacer(Modifier.width(4.dp))
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                if (isEditing) {
                                    key(item.id) {
                                        val state = rememberTextFieldState(item.text)
                                        val focusRequester = remember { FocusRequester() }
                                        val currentItemText by rememberUpdatedState(item.text)
                                        val currentSave by rememberUpdatedState(actions.saveItemText)
                                        var lastSavedText by remember { mutableStateOf(item.text) }

                                        fun saveIfChanged() {
                                            val current = state.text.toString()
                                            if (current != currentItemText && current != lastSavedText) {
                                                lastSavedText = current
                                                currentSave(item.id, current)
                                            }
                                        }

                                        LaunchedEffect(Unit) {
                                            focusRequester.requestFocus()
                                        }
                                        LaunchedEffect(item.text) {
                                            lastSavedText = item.text
                                            if (state.text.toString() != item.text) {
                                                state.setTextAndPlaceCursorAtEnd(item.text)
                                            }
                                        }
                                        DisposableEffect(Unit) {
                                            onDispose { saveIfChanged() }
                                        }
                                        BasicTextField(
                                            state = state,
                                            textStyle = itemTextStyle.copy(
                                                color = nestedTextColor(item.textColor, effectiveTextStyle)
                                            ),
                                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
                                            modifier = Modifier.fillMaxWidth()
                                                .focusRequester(focusRequester)
                                                .onFocusChanged { focusState ->
                                                    if (!focusState.isFocused) saveIfChanged()
                                                }
                                        )
                                    }
                                } else {
                                    Text(
                                        text = remember(item.text) {
                                            renderInlineMarkdown(item.text)
                                        },
                                        style = itemTextStyle,
                                        textDecoration = itemTextDecoration,
                                        color = itemTextColor,
                                        fontWeight = if (isOutlineBlock && depth == 0 && !hasChildren && effectiveTextStyle.isNormal) {
                                            FontWeight.Bold
                                        } else {
                                            null
                                        }
                                    )
                                }
                                NestedItemMetadataPreview(
                                    item = item,
                                    summary = snapshot.summary,
                                    isLeaf = !hasChildren,
                                    notePreviewLines = notePreviewLines,
                                    todayDate = todayDate,
                                    modifier = Modifier.graphicsLayer { alpha = metadataAlpha }
                                )
                            }

                            if (item.priority != TaskPriority.None) {
                                Icon(
                                    imageVector = Icons.Default.Flag,
                                    contentDescription = null,
                                    tint = priorityColor(item.priority),
                                    modifier = Modifier
                                        .size(18.dp)
                                        .align(Alignment.Top)
                                        .graphicsLayer { alpha = metadataAlpha }
                                )
                            }

                            if (!item.label.isNullOrBlank()) {
                                Box(
                                    modifier = Modifier
                                        .padding(start = 4.dp)
                                        .widthIn(max = 140.dp)
                                        .heightIn(max = 22.dp)
                                        .clip(CircleShape)
                                        .background(
                                            MaterialTheme.colorScheme.secondaryContainer.copy(
                                                alpha = 0.35f
                                            )
                                        )
                                        .align(Alignment.Top)
                                        .graphicsLayer { alpha = metadataAlpha }
                                ) {
                                    Text(
                                        text = item.label,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            if (snapshot.isSelectionActive) {
                                Checkbox(
                                    checked = isSelected,
                                    onCheckedChange = { actions.toggleSelect(item.id) },
                                    modifier = Modifier.size(28.dp).scale(0.7f).align(Alignment.Top)
                                )
                            }
                        }
                    }

                    if (isTabCallout && calloutSpec != null && frameAccent != null) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.TopStart
                        ) {
                            NestedCalloutHeader(
                                iconKey = item.effectiveCalloutIconKey(),
                                title = item.calloutTitle ?: item.callout.displayName(),
                                accent = frameAccent,
                                placement = visuals.titlePlacementOrDefault
                            )
                        }
                    }
                    }
                }
            }

            if (
                isSelected &&
                !snapshot.isSelectionActive &&
                !isEditing &&
                !isDragActive &&
                !snapshot.isAddingItem
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.50f))
                        .clickable { actions.startAddSibling(item.id) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Add,
                        contentDescription = "Add sibling below",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
}

@Composable
internal fun NestedItemMetadataPreview(
    item: NestedListItem,
    summary: NestedMetricSummary,
    isLeaf: Boolean,
    notePreviewLines: Int = NestedNotePreviewDefault,
    todayDate: LocalDate = today(),
    modifier: Modifier = Modifier
) {
    val hasNote = !item.note.isNullOrBlank()
    val progress = item.progressPercent
    val showTracked = isLeaf || item.showTrackedMinutes
    val visibleMetrics = item.manualMetrics.filter { it.enabled && (it.isCompleted || it.isValidForSave()) }
    val dateLabel = nestedDateRangeLabel(item.startDate, item.endDate, todayDate)
    val hasMetadataLine = dateLabel != null ||
        summary.totalTaskCount > 0 ||
        (showTracked && summary.trackedMinutes > 0) ||
        visibleMetrics.isNotEmpty() ||
        (hasNote && notePreviewLines == NestedNotePreviewNone) ||
        item.tags.isNotEmpty()
    val metadataColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
    val separatorColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
    val errorColor = MaterialTheme.colorScheme.error.copy(alpha = 0.75f)
    val metadataLine = remember(
        dateLabel,
        item.hasMissedDeadline(todayDate),
        summary.doneTaskCount,
        summary.totalTaskCount,
        summary.trackedMinutes,
        showTracked,
        visibleMetrics,
        hasNote,
        notePreviewLines,
        item.tags,
        metadataColor,
        separatorColor,
        errorColor
    ) {
        buildAnnotatedString {
            var hasPiece = false
            fun addPiece(text: String, color: Color = metadataColor) {
                if (hasPiece) {
                    withStyle(SpanStyle(color = separatorColor)) { append("  ·  ") }
                }
                withStyle(SpanStyle(color = color)) { append(text) }
                hasPiece = true
            }
            if (dateLabel != null) {
                addPiece(
                    dateLabel,
                    if (item.hasMissedDeadline(todayDate)) errorColor else metadataColor
                )
            }
            if (summary.totalTaskCount > 0) {
                addPiece("${summary.doneTaskCount}/${summary.totalTaskCount} done")
            }
            if (showTracked && summary.trackedMinutes > 0) {
                addPiece("${summary.trackedMinutes} min")
            }
            visibleMetrics.forEach { metric ->
                val prefix = if (metric.isCompleted) "✓ " else ""
                addPiece(
                    prefix + metric.toPlainString(),
                    if (metric.isMetricOverdue()) errorColor else metadataColor
                )
            }
            if (hasNote && notePreviewLines == NestedNotePreviewNone) {
                addPiece("Note")
            }
            item.tags.forEach { tag -> addPiece("#${tag.name}") }
        }
    }
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        if (progress != null) {
            val pct = progress.coerceIn(0, 100)
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .width(90.dp)
                        .height(2.dp)
                        .clip(RoundedCornerShape(1.dp))
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(pct / 100f)
                            .height(2.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f))
                    )
                }
                Text(
                    text = "$pct%",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    color = metadataColor
                )
            }
        }
        if (hasMetadataLine) {
            Text(
                text = metadataLine,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Medium
                ),
                color = metadataColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (hasNote && notePreviewLines != NestedNotePreviewNone) {
            Text(
                text = remember(item.note) {
                    renderInlineMarkdown(item.note.orEmpty())
                },
                style = MaterialTheme.typography.labelSmall.copy(fontStyle = FontStyle.Italic),
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                maxLines = nestedNotePreviewMaxLines(notePreviewLines),
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun DropIndicatorLine(depth: Int) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = (depth * 16 + 8).dp, end = 12.dp, top = 2.dp, bottom = 2.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(2.5.dp)
                    .clip(RoundedCornerShape(1.5.dp))
                    .background(MaterialTheme.colorScheme.primary)
            )
        }
    }
}

@Composable
internal fun NewItemRow(
    depth: Int,
    text: String,
    onTextChange: (String) -> Unit,
    onCommit: () -> Unit,
    onCancel: () -> Unit,
    continuingLevels: Set<Int>,
    guideAlpha: Float = 1f
) {
    val branchPath = remember { Path() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .drawWithCache {
                val dotSizePx = 7.dp.toPx()
                val dotTopPx = 12.dp.toPx()
                val dotCenterY = dotTopPx + dotSizePx / 2
                val strokeWidth = 1.dp.toPx()
                val curveRadius = 6.dp.toPx()
                val stepX = 16.dp.toPx()
                val baseX = 8.dp.toPx()
                val branchStroke = Stroke(width = strokeWidth, cap = StrokeCap.Round)

                onDrawBehind {
                    if (guideAlpha <= 0f) return@onDrawBehind
                    continuingLevels.forEach { level ->
                        val x = level * stepX + baseX
                        drawLine(
                            color = nestedGuideColor(level),
                            start = Offset(x, 0f),
                            end = Offset(x, size.height),
                            strokeWidth = strokeWidth,
                            cap = StrokeCap.Round,
                            alpha = guideAlpha
                        )
                    }

                    if (depth > 0) {
                        val x = (depth - 1) * stepX + baseX
                        val xDot = depth * stepX + baseX
                        val lineEnd = xDot - (dotSizePx / 2)
                        branchPath.rewind()
                        if (depth - 1 in continuingLevels) {
                            branchPath.moveTo(x, dotCenterY - curveRadius)
                        } else {
                            branchPath.moveTo(x, 0f)
                            branchPath.lineTo(x, dotCenterY - curveRadius)
                        }
                        branchPath.quadraticTo(x, dotCenterY, x + curveRadius, dotCenterY)
                        branchPath.lineTo(lineEnd, dotCenterY)
                        drawPath(
                            path = branchPath,
                            color = nestedGuideColor(depth - 1),
                            style = branchStroke,
                            alpha = guideAlpha
                        )
                    }
                }
            },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = (depth * 16).dp),
            verticalAlignment = Alignment.Top
        ) {
            val focusRequester = remember { FocusRequester() }
            LaunchedEffect(Unit) {
                focusRequester.requestFocus()
            }
            Spacer(Modifier.width(24.dp).height(36.dp))

            Box(
                modifier = Modifier
                    .weight(1f)
                    .offset(x = (-8).dp)
                    .heightIn(min = 36.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                val state = rememberTextFieldState(text)
                val currentText by rememberUpdatedState(text)
                val currentOnTextChange by rememberUpdatedState(onTextChange)
                LaunchedEffect(state) {
                    snapshotFlow { state.text.toString() }
                        .collect { newText ->
                            if (newText != currentText) currentOnTextChange(newText)
                        }
                }
                BasicTextField(
                    state = state,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                )
            }
            IconButton(
                onClick = onCommit,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(Icons.Default.Done, contentDescription = "Save")
            }
            IconButton(
                onClick = onCancel,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(Icons.Default.Close, contentDescription = "Cancel")
            }
        }
    }
}

@Composable
private fun NestedDividerRow(
    item: NestedListItem,
    strokeWidthDp: Float,
    isSelected: Boolean,
    modifier: Modifier = Modifier
) {
    val label = item.text.trim()
    val lineColor = if (item.borderColor != NestedColorToken.Default) {
        nestedColor(item.borderColor).copy(alpha = 0.75f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.22f)
    }
    val lineStyle = item.borderStyle
    val seed = remember(item.id) { NestedHighlighterGeometry.seedFor(item.id) }
    val selectionModifier = if (isSelected) {
        Modifier
            .background(
                MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                RoundedCornerShape(6.dp)
            )
            .border(
                1.5.dp,
                MaterialTheme.colorScheme.primary.copy(alpha = 0.75f),
                RoundedCornerShape(6.dp)
            )
    } else {
        Modifier
    }
    Row(
        modifier = modifier
            .height(18.dp)
            .then(selectionModifier)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (label.isEmpty()) {
            NestedDividerRule(
                modifier = Modifier.weight(1f),
                color = lineColor,
                strokeWidthDp = strokeWidthDp,
                style = lineStyle,
                seed = seed
            )
        } else {
            NestedDividerRule(
                modifier = Modifier.weight(1f),
                color = lineColor,
                strokeWidthDp = strokeWidthDp,
                style = lineStyle,
                seed = seed
            )
            Text(
                text = remember(label) { renderInlineMarkdown(label) },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            NestedDividerRule(
                modifier = Modifier.weight(1f),
                color = lineColor,
                strokeWidthDp = strokeWidthDp,
                style = lineStyle,
                seed = seed + 1
            )
        }
    }
}

@Composable
private fun NestedDividerRule(
    modifier: Modifier,
    color: Color,
    strokeWidthDp: Float,
    style: NestedBorderStyle,
    seed: Int
) {
    Box(
        modifier = modifier
            .height(18.dp)
            .drawBehind {
                val y = size.height / 2f
                val stroke = strokeWidthDp.dp.toPx()
                when (style) {
                    NestedBorderStyle.Dashed -> drawLine(
                        color = color,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round,
                        pathEffect = PathEffect.dashPathEffect(
                            floatArrayOf(6.dp.toPx(), 4.dp.toPx())
                        )
                    )
                    NestedBorderStyle.Dotted -> drawLine(
                        color = color,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round,
                        pathEffect = PathEffect.dashPathEffect(
                            floatArrayOf(1.0f.dp.toPx(), 3.dp.toPx())
                        )
                    )
                    NestedBorderStyle.SketchBox, NestedBorderStyle.Underline -> {
                        val path = Path()
                        val amplitude = 1.1f.dp.toPx()
                        val segments = 4
                        val step = size.width / segments
                        path.moveTo(0f, y)
                        for (i in 0 until segments) {
                            val x0 = i * step
                            val x1 = (i + 1) * step
                            val direction = if (((seed + i) and 1) == 0) 1f else -1f
                            path.quadraticTo(
                                x0 + step / 2f,
                                y + direction * amplitude,
                                x1,
                                y
                            )
                        }
                        drawPath(
                            path = path,
                            color = color,
                            style = Stroke(width = stroke, cap = StrokeCap.Round)
                        )
                    }
                    else -> drawLine(
                        color = color,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round
                    )
                }
            }
    )
}
