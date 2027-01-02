package com.checkit.domain.nested

/**
 * Visual formatting of one nested row, detached from its content.
 *
 * This is what "Copy Style" snapshots and "Paste Style" applies: text style
 * flags, text size, font family, colors, border, callout (including
 * overrides), and the guide dot/color/style.
 * Content (text, note, label, tags, dates, checkbox, metrics) and the
 * per-item numbering style are deliberately excluded.
 *
 * Every field carries the same default the row model uses, so
 * [NestedItemStyle.Default] is exactly "Remove Style": overwriting a row with
 * it clears every visual override.
 */
data class NestedItemStyle(
    val block: NestedBlockKind = NestedBlockKind.Outline,
    val textStyle: NestedTextStyle = NestedTextStyle.Normal,
    val textSize: NestedTextSize = NestedTextSize.Normal,
    val fontFamily: NestedFontFamily = NestedFontFamily.Default,
    val textColor: NestedColorToken = NestedColorToken.Default,
    val backgroundColor: NestedColorToken = NestedCalloutDefaults.backgroundColor,
    val borderShape: NestedBorderShape = NestedCalloutDefaults.borderShape,
    val borderStyle: NestedBorderStyle = NestedCalloutDefaults.borderStyle,
    val borderColor: NestedColorToken = NestedCalloutDefaults.borderColor,
    val borderWidth: NestedBorderWidth? = NestedCalloutDefaults.borderWidth,
    val callout: NestedCalloutStyle = NestedCalloutStyle.None,
    val calloutTitle: String? = null,
    val calloutIcon: String? = null,
    val calloutLayout: NestedCalloutLayout? = null,
    val guideDot: String? = null,
    val guideDotColor: NestedColorToken? = null,
    val guideStyle: NestedGuideStyle = NestedGuideStyle.Solid
) {
    companion object {
        /** No visual overrides; pasting this is the same as removing style. */
        val Default = NestedItemStyle()
    }
}

/** Snapshots the visual formatting of this row, ignoring its content. */
fun NestedListItem.toNestedItemStyle(): NestedItemStyle = NestedItemStyle(
    block = block,
    textStyle = textStyle,
    textSize = textSize,
    fontFamily = fontFamily,
    textColor = textColor,
    backgroundColor = backgroundColor,
    borderShape = borderShape,
    borderStyle = borderStyle,
    borderColor = borderColor,
    borderWidth = borderWidth,
    callout = callout,
    calloutTitle = calloutTitle,
    calloutIcon = calloutIcon,
    calloutLayout = calloutLayout,
    guideDot = guideDot,
    guideDotColor = guideDotColor,
    guideStyle = guideStyle
)
