package com.checkit.domain.nested

/**
 * One-tap Bullet Journal stationery presets ("stamps").
 *
 * Each preset writes a deterministic combination of existing row properties
 * (block, font, size, border and guide dot) without touching row content.
 * [Reset] clears every visual override back to defaults and hides the guide
 * dot. Persisted nowhere; entries are UI actions only.
 */
enum class NestedRowPreset {
    Title,
    Banner,
    Highlight,
    BoxedNote,
    Log,
    Reset;

    /** Menu label; presentational only. */
    fun displayName(): String = when (this) {
        BoxedNote -> "Boxed Note"
        else -> name
    }

    /** True for presets that keep the row's current guide dot/colour/style. */
    val keepsGuideDot: Boolean
        get() = this == Highlight || this == BoxedNote || this == Log

    companion object {
        /** Resolves a Swift-facing name; unknown values return null. */
        fun fromName(raw: String?): NestedRowPreset? {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty()) return null
            return entries.firstOrNull { it.name.equals(trimmed, ignoreCase = true) }
                ?: entries.firstOrNull { it.displayName().equals(trimmed, ignoreCase = true) }
        }
    }
}

/**
 * Returns a copy of [item] with this preset's visual formatting applied.
 * Content, checkbox, dates, metrics, labels, tags and numbering are preserved.
 */
fun NestedRowPreset.applyTo(item: NestedListItem): NestedListItem {
    val keepGuide = keepsGuideDot
    val base = item.copy(
        block = NestedBlockKind.Outline,
        textStyle = NestedTextStyle.Normal,
        textSize = NestedTextSize.Normal,
        fontFamily = NestedFontFamily.Default,
        textColor = NestedColorToken.Default,
        backgroundColor = NestedCalloutDefaults.backgroundColor,
        borderShape = NestedCalloutDefaults.borderShape,
        borderStyle = NestedCalloutDefaults.borderStyle,
        borderColor = NestedCalloutDefaults.borderColor,
        borderWidth = NestedCalloutDefaults.borderWidth,
        callout = NestedCalloutStyle.None,
        calloutTitle = null,
        calloutIcon = null,
        calloutLayout = null,
        guideDot = if (keepGuide) sanitizeGuideDot(item.guideDot) else GuideDot.NoDot,
        guideDotColor = if (keepGuide) item.guideDotColor else null,
        guideStyle = if (keepGuide) item.guideStyle else NestedGuideStyle.Solid
    )
    return when (this) {
        NestedRowPreset.Title -> base.copy(
            fontFamily = NestedFontFamily.Serif,
            textSize = NestedTextSize.Large,
            borderStyle = NestedBorderStyle.Underline
        )
        NestedRowPreset.Banner -> base.copy(
            fontFamily = NestedFontFamily.Hand,
            textSize = NestedTextSize.Medium,
            borderStyle = NestedBorderStyle.WashiTape
        )
        NestedRowPreset.Highlight -> base.copy(
            borderStyle = NestedBorderStyle.Highlighter
        )
        NestedRowPreset.BoxedNote -> base.copy(
            borderStyle = NestedBorderStyle.SketchBox
        )
        NestedRowPreset.Log -> base.copy(
            fontFamily = NestedFontFamily.Mono,
            textSize = NestedTextSize.Small,
            borderStyle = NestedBorderStyle.None
        )
        NestedRowPreset.Reset -> base
    }
}
