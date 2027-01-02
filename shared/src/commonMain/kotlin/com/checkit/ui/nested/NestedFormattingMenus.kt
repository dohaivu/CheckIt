package com.checkit.ui.nested

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BorderStyle
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.RemoveCircle
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.checkit.domain.nested.GuideDot
import com.checkit.domain.nested.NestedBlockKind
import com.checkit.domain.nested.NestedBorderShape
import com.checkit.domain.nested.NestedBorderStyle
import com.checkit.domain.nested.NestedBorderWidth
import com.checkit.domain.nested.NestedCalloutLayout
import com.checkit.domain.nested.NestedCalloutStyle
import com.checkit.domain.nested.NestedColorToken
import com.checkit.domain.nested.NestedFontFamily
import com.checkit.domain.nested.NestedGuideStyle
import com.checkit.domain.nested.NestedListItem
import com.checkit.domain.nested.NestedNumberingStyle
import com.checkit.domain.nested.NestedRowPreset
import com.checkit.domain.nested.NestedTextSize
import com.checkit.domain.nested.NestedTextStyle
import com.checkit.domain.nested.NestedTextStyleFlag
import com.checkit.domain.TaskPriority
import com.checkit.ui.theme.AppSymbols

// Formatting-bar controls shared by the nested list editor: the typography,
// callout, and priority dropdowns plus the color, border, and guide menus they
// sit beside. Each component owns its dropdown (and, for Callout, its title
// dialog) state.

/** Typography: combinable style toggles, sizes, and the row's block/checkbox. */
@Composable
internal fun NestedTypographyMenu(
    item: NestedListItem,
    hasChildren: Boolean,
    onBlockChange: (NestedBlockKind) -> Unit,
    onFormattingChange: (NestedTextStyle, NestedTextSize, NestedFontFamily, NestedColorToken, NestedColorToken) -> Unit,
    onPresetApply: (NestedRowPreset) -> Unit,
    onToggleCheckbox: () -> Unit,
    onEnableCheckboxForChildren: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val isActive = item.block != NestedBlockKind.Outline ||
        !item.textStyle.isNormal ||
        item.fontFamily != NestedFontFamily.Default ||
        item.textSize != NestedTextSize.Normal ||
        item.checkboxEnabled
    Box {
        FormattingMenuTrigger(
            icon = Icons.Default.FormatSize,
            contentDescription = "Text style",
            tint = if (isActive) MaterialTheme.colorScheme.primary else formattingInactiveTint(),
            onClick = { expanded = true }
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            Column(
                modifier = Modifier
                    .widthIn(max = 320.dp)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                TypographySectionHeader("Presets")
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    NestedRowPreset.entries.forEach { preset ->
                        SelectableChip(
                            label = preset.displayName(),
                            selected = false
                        ) {
                            expanded = false
                            onPresetApply(preset)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                TypographySectionHeader("Font")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    NestedFontFamily.entries.forEach { family ->
                        SelectableChip(
                            label = family.displayName(),
                            selected = family == item.fontFamily,
                            labelStyle = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = family.composeFontFamily()
                            )
                        ) {
                            expanded = false
                            onFormattingChange(
                                item.textStyle,
                                item.textSize,
                                family,
                                item.textColor,
                                item.backgroundColor
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                TypographySectionHeader("Style")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SelectableChip(
                        label = "Normal",
                        selected = item.textStyle.isNormal
                    ) {
                        onFormattingChange(
                            NestedTextStyle.Normal,
                            item.textSize,
                            item.fontFamily,
                            item.textColor,
                            item.backgroundColor
                        )
                    }
                    NestedTextStyleFlag.entries.forEach { flag ->
                        SelectableChip(
                            label = flag.name,
                            selected = item.textStyle.has(flag)
                        ) {
                            onFormattingChange(
                                item.textStyle.toggled(flag),
                                item.textSize,
                                item.fontFamily,
                                item.textColor,
                                item.backgroundColor
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                TypographySectionHeader("Size")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    NestedTextSize.entries.forEach { size ->
                        SelectableChip(
                            label = size.name,
                            selected = size == item.textSize
                        ) {
                            expanded = false
                            onFormattingChange(
                                item.textStyle,
                                size,
                                item.fontFamily,
                                item.textColor,
                                item.backgroundColor
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                TypographySectionHeader("Block")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    NestedBlockKind.entries.forEach { block ->
                        SelectableChip(
                            label = block.name,
                            selected = block == item.block
                        ) {
                            expanded = false
                            onBlockChange(block)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                )
                Spacer(Modifier.height(4.dp))
                NestedMenuItem(
                    label = "Checkbox",
                    modifier = selectedRowModifier(item.checkboxEnabled),
                    onClick = {
                        expanded = false
                        onToggleCheckbox()
                    }
                )
                NestedMenuItem(
                    label = "Add checkbox for children",
                    enabled = hasChildren,
                    onClick = {
                        expanded = false
                        onEnableCheckboxForChildren()
                    }
                )
            }
        }
    }
}

/** Callout style, layout, and the title/icon dialog it can open. */
@Composable
internal fun NestedCalloutMenu(
    item: NestedListItem,
    onCalloutChange: (NestedCalloutStyle, String?, String?) -> Unit,
    onCalloutLayoutChange: (NestedCalloutLayout?) -> Unit,
    onCalloutReset: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    var showTitleDialog by remember { mutableStateOf(false) }
    val spec = item.callout.spec()
    Box {
        FormattingMenuTrigger(
            icon = nestedCalloutIcon(item.callout),
            contentDescription = "Callout",
            tint = spec?.accent?.let { nestedColor(it) } ?: formattingInactiveTint(),
            onClick = { expanded = true }
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            Column(
                modifier = Modifier
                    .widthIn(max = 320.dp)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                TypographySectionHeader("Callout")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    NestedCalloutStyle.entries.forEach { style ->
                        SelectableChip(
                            label = style.displayName(),
                            selected = style == item.callout,
                            leadingIcon = {
                                Icon(
                                    imageVector = nestedCalloutIcon(style),
                                    contentDescription = null,
                                    tint = style.spec()?.accent?.let { nestedColor(it) }
                                        ?: formattingInactiveTint(),
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        ) {
                            expanded = false
                            onCalloutChange(
                                style,
                                if (style == NestedCalloutStyle.None) null else item.calloutTitle,
                                if (style == NestedCalloutStyle.None) null else item.calloutIcon
                            )
                        }
                    }
                }
                if (item.callout != NestedCalloutStyle.None) {
                    Spacer(Modifier.height(8.dp))
                    TypographySectionHeader("Layout")
                    val activeLayout = item.calloutLayout ?: spec?.layout
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        NestedCalloutLayout.entries.forEach { layout ->
                            SelectableChip(
                                label = layout.name,
                                selected = layout == activeLayout
                            ) {
                                expanded = false
                                onCalloutLayoutChange(
                                    if (layout == spec?.layout) null else layout
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                    )
                    NestedMenuItem(
                        label = "Title & icon…",
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.EditNote,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        onClick = {
                            expanded = false
                            showTitleDialog = true
                        }
                    )
                    NestedMenuItem(
                        label = "Reset to callout defaults",
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.RestartAlt,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        onClick = {
                            expanded = false
                            onCalloutReset()
                        }
                    )
                }
            }
        }
    }

    if (showTitleDialog) {
        NestedCalloutTitleDialog(
            initialTitle = item.calloutTitle,
            defaultTitle = item.callout.displayName(),
            initialIcon = item.calloutIcon,
            defaultIconKey = spec?.iconKey ?: "info",
            onDismiss = { showTitleDialog = false },
            onSave = { title, icon ->
                onCalloutChange(item.callout, title, icon)
                showTitleDialog = false
            }
        )
    }
}

/** Priority flag: the shared TaskPriority palette as a flat menu. */
@Composable
internal fun NestedPriorityMenu(
    selected: TaskPriority,
    onPriorityChange: (TaskPriority) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        FormattingMenuTrigger(
            icon = Icons.Default.Flag,
            contentDescription = "Priority",
            tint = if (selected != TaskPriority.None) priorityColor(selected) else formattingInactiveTint(),
            onClick = { expanded = true }
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            TaskPriority.entries.forEach { priority ->
                NestedMenuItem(
                    label = priority.name,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Flag,
                            contentDescription = null,
                            tint = priorityColor(priority),
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    modifier = selectedRowModifier(priority == selected),
                    onClick = {
                        expanded = false
                        onPriorityChange(priority)
                    }
                )
            }
        }
    }
}

@Composable
internal fun ColorPairMenu(
    textColor: NestedColorToken,
    backgroundColor: NestedColorToken,
    onTextColor: (NestedColorToken) -> Unit,
    onBackgroundColor: (NestedColorToken) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val isActive =
        textColor != NestedColorToken.Default || backgroundColor != NestedColorToken.Default
    val subtleInactiveColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
    Box {
        IconButton(
            onClick = { expanded = true },
            modifier = Modifier.size(32.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Palette,
                contentDescription = "Text and background color",
                tint = if (isActive) MaterialTheme.colorScheme.primary else subtleInactiveColor,
                modifier = Modifier.size(18.dp)
            )
        }
        // Text and background in one menu, mirroring the macOS color popover's
        // side-by-side columns. The swatches do not dismiss on pick, so both
        // colors can be tuned in one pass; tapping outside closes it.
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            Row(
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.Top
            ) {
                ColorPairColumn("Text", textColor, onTextColor)
                ColorPairColumn("Background", backgroundColor, onBackgroundColor)
            }
        }
    }
}

@Composable
private fun ColorPairColumn(
    title: String,
    selected: NestedColorToken,
    onSelected: (NestedColorToken) -> Unit
) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 2.dp, top = 2.dp, bottom = 4.dp)
        )
        // Four per line keeps two columns inside a DropdownMenu's width cap.
        ColorTokenSwatches(
            selected = selected,
            maxItemsInEachRow = 4,
            onSelected = onSelected
        )
    }
}

@Composable
internal fun ColorTokenSwatches(
    selected: NestedColorToken,
    modifier: Modifier = Modifier,
    maxItemsInEachRow: Int = 7,
    onSelected: (NestedColorToken) -> Unit
) {
    FlowRow(
        modifier = modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        maxItemsInEachRow = maxItemsInEachRow,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        NestedColorToken.entries.forEach { token ->
            val color = nestedColor(token)
            val isSelected = token == selected
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(
                        if (token == NestedColorToken.Default) MaterialTheme.colorScheme.surfaceVariant else color
                    )
                    .clickable { onSelected(token) },
                contentAlignment = Alignment.Center
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = token.name,
                        tint = if (token == NestedColorToken.Default) MaterialTheme.colorScheme.onSurfaceVariant else Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                } else if (token == NestedColorToken.Default) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Default",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
        }
    }
}

@Composable
internal fun BorderMenu(
    shape: NestedBorderShape,
    style: NestedBorderStyle,
    color: NestedColorToken,
    width: NestedBorderWidth?,
    onSelected: (NestedBorderShape, NestedBorderStyle, NestedColorToken, NestedBorderWidth?) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val active = style != NestedBorderStyle.None
    val subtleInactiveColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
    Box {
        IconButton(
            onClick = { expanded = true },
            modifier = Modifier.size(32.dp)
        ) {
            Icon(
                imageVector = Icons.Default.BorderStyle,
                contentDescription = "Border",
                tint = if (active) {
                    if (color != NestedColorToken.Default) nestedColor(color)
                    else MaterialTheme.colorScheme.primary
                } else {
                    subtleInactiveColor
                },
                modifier = Modifier.size(18.dp)
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            Column(
                modifier = Modifier
                    .widthIn(max = 320.dp)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "Border style",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    NestedBorderStyle.entries.forEach { option ->
                        SelectableChip(
                            label = option.displayName(),
                            selected = option == style
                        ) {
                            expanded = false
                            onSelected(shape, option, color, width)
                        }
                    }
                }
                if (!style.isClosedPaperFill()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Width",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        SelectableChip(
                            label = "Inherit",
                            selected = width == null
                        ) {
                            expanded = false
                            onSelected(shape, style, color, null)
                        }
                        NestedBorderWidth.entries.forEach { option ->
                            SelectableChip(
                                label = option.displayName(),
                                selected = option == width
                            ) {
                                expanded = false
                                onSelected(shape, style, color, option)
                            }
                        }
                    }
                    if (!style.isOpenPaperStroke()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "Shape",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            NestedBorderShape.entries.forEach { option ->
                                SelectableChip(
                                    label = option.displayName(),
                                    selected = option == shape
                                ) {
                                    expanded = false
                                    onSelected(option, style, color, width)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Border color",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    ColorTokenSwatches(selected = color) {
                        expanded = false
                        onSelected(shape, style, it, width)
                    }
                }
            }
        }
    }
}

@Composable
internal fun GuideMenu(
    guideDot: String?,
    guideDotColor: NestedColorToken?,
    guideStyle: NestedGuideStyle,
    numberingStyle: NestedNumberingStyle,
    enabled: Boolean = true,
    onDotChange: (String?) -> Unit,
    onColorChange: (NestedColorToken) -> Unit,
    onGuideStyleChange: (NestedGuideStyle) -> Unit,
    onNumberingStyleChange: (NestedNumberingStyle) -> Unit,
    onChooseEmoji: () -> Unit,
    onChooseSymbol: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val subtleInactiveColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
    val guideTint = guideDotColor?.let { nestedColor(it) } ?: subtleInactiveColor
    val emoji = GuideDot.emoji(guideDot)
    val symbolKey = GuideDot.symbolKey(guideDot)
    val noDot = GuideDot.isNoDot(guideDot)
    Box {
        IconButton(
            onClick = { expanded = true },
            enabled = enabled,
            modifier = Modifier.size(32.dp)
        ) {
            Box(modifier = Modifier.alpha(if (enabled) 1f else 0.35f)) {
                when {
                    noDot -> Icon(
                        imageVector = Icons.Default.RemoveCircle,
                        contentDescription = "Guide dot and color",
                        tint = guideTint,
                        modifier = Modifier.size(18.dp)
                    )
                    symbolKey != null -> Icon(
                        imageVector = AppSymbols.materialIcon(symbolKey),
                        contentDescription = "Guide dot and color",
                        tint = guideTint,
                        modifier = Modifier.size(18.dp)
                    )
                    emoji != null -> Text(text = emoji, fontSize = 15.sp)
                    else -> Icon(
                        imageVector = Icons.Outlined.EmojiEmotions,
                        contentDescription = "Guide dot and color",
                        tint = guideTint,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            Column(
                modifier = Modifier
                    .widthIn(max = 320.dp)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "Dot",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SelectableChip(
                        label = "Default dot",
                        selected = guideDot == null
                    ) {
                        expanded = false
                        onDotChange(null)
                    }
                    SelectableChip(
                        label = "No leaf dot",
                        selected = noDot
                    ) {
                        expanded = false
                        onDotChange(GuideDot.NoDot)
                    }
                    SelectableChip(
                        label = if (emoji == null) "Choose emoji…" else "Change emoji…",
                        selected = emoji != null
                    ) {
                        expanded = false
                        onChooseEmoji()
                    }
                    SelectableChip(
                        label = if (symbolKey == null) "Choose symbol…" else "Change symbol…",
                        selected = symbolKey != null
                    ) {
                        expanded = false
                        onChooseSymbol()
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Children Numbering",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    NestedNumberingStyle.entries.forEach { style ->
                        SelectableChip(
                            label = style.label,
                            selected = numberingStyle == style
                        ) {
                            expanded = false
                            onNumberingStyleChange(style)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Guide line",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    NestedGuideStyle.entries.forEach { style ->
                        SelectableChip(
                            label = style.displayName(),
                            selected = guideStyle == style
                        ) {
                            expanded = false
                            onGuideStyleChange(style)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Color",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                ColorTokenSwatches(selected = guideDotColor ?: NestedColorToken.Default) { token ->
                    expanded = false
                    onColorChange(token)
                }
            }
        }
    }
}

@Composable
internal fun SelectableChip(
    label: String,
    selected: Boolean,
    leadingIcon: (@Composable () -> Unit)? = null,
    labelStyle: TextStyle? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        leadingIcon?.invoke()
        Text(
            text = label,
            style = labelStyle ?: MaterialTheme.typography.labelMedium,
            color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}


// MARK: - Shared bits

@Composable
private fun FormattingMenuTrigger(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(32.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun formattingInactiveTint(): Color =
    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)

@Composable
private fun selectedRowModifier(selected: Boolean): Modifier =
    if (selected) {
        Modifier
            .padding(horizontal = 4.dp)
            .background(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(7.dp)
            )
    } else {
        Modifier
    }

@Composable
private fun TypographySectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}
