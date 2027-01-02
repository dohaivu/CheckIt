package com.checkit.domain.nested

import com.checkit.domain.MetricItem
import com.checkit.domain.TagItem
import com.checkit.domain.TaskPriority
import kotlinx.datetime.LocalDate

/**
 * Plain domain and read-model types for nested lists.
 *
 * Tree building lives in `NestedTree.kt`, filtering in `NestedFilter.kt`,
 * move planning in `NestedMoves.kt`, and widget focus in
 * `NestedFocusWidgets.kt`.
 */

/**
 * Toggleable row text styles. [NestedTextStyle] stores every flag
 * independently so combinations such as Bold+Italic are possible.
 */
enum class NestedTextStyleFlag {
    Bold,
    Italic,
    Strikethrough,
    Underline
}

/**
 * Row text style, stored as a canonical lowercase token string (e.g.
 * `"bold+italic"`) in Room, sync payloads, and JSON exports. An empty flag
 * set is stored as `"normal"`.
 *
 * Parsing is case-sensitive: legacy PascalCase values such as `"Body"`,
 * `"Heading"`, or `"Italic"` are unknown tokens and reset to [Normal].
 */
data class NestedTextStyle(
    val bold: Boolean = false,
    val italic: Boolean = false,
    val strikethrough: Boolean = false,
    val underline: Boolean = false
) {
    val isNormal: Boolean
        get() = !bold && !italic && !strikethrough && !underline

    fun has(flag: NestedTextStyleFlag): Boolean = when (flag) {
        NestedTextStyleFlag.Bold -> bold
        NestedTextStyleFlag.Italic -> italic
        NestedTextStyleFlag.Strikethrough -> strikethrough
        NestedTextStyleFlag.Underline -> underline
    }

    fun toggled(flag: NestedTextStyleFlag): NestedTextStyle = when (flag) {
        NestedTextStyleFlag.Bold -> copy(bold = !bold)
        NestedTextStyleFlag.Italic -> copy(italic = !italic)
        NestedTextStyleFlag.Strikethrough -> copy(strikethrough = !strikethrough)
        NestedTextStyleFlag.Underline -> copy(underline = !underline)
    }

    /** Canonical storage value: `"normal"` or `"bold+italic+..."`. */
    fun encode(): String =
        listOfNotNull(
            "bold".takeIf { bold },
            "italic".takeIf { italic },
            "strikethrough".takeIf { strikethrough },
            "underline".takeIf { underline }
        ).joinToString("+").ifEmpty { "normal" }

    companion object {
        val Normal = NestedTextStyle()

        /** Parses [encode] output; unknown or legacy tokens are ignored. */
        fun parse(raw: String?): NestedTextStyle {
            val tokens = raw.orEmpty()
                .split('+')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toSet()
            return NestedTextStyle(
                bold = "bold" in tokens,
                italic = "italic" in tokens,
                strikethrough = "strikethrough" in tokens,
                underline = "underline" in tokens
            )
        }
    }
}

/**
 * Curated, system-font-only row typeface. Persisted by [name] in Room, sync
 * payloads, and JSON exports; an unknown value reads back as [Default].
 *
 * The actual platform mapping lives in the renderers (Compose and SwiftUI);
 * no font files are bundled. [Hand] gets a small optical size bump because
 * its cursive face runs smaller than the sans default.
 */
enum class NestedFontFamily {
    Default,
    Serif,
    Mono,
    Hand;

    /** Presentational label; the enum name is the persisted value. */
    fun displayName(): String = name

    companion object {
        /** Parses a persisted [name]; anything unknown or blank falls back to [Default]. */
        fun fromName(raw: String?): NestedFontFamily =
            entries.firstOrNull { it.name == raw } ?: Default
    }
}

/**
 * Independent row text size. Persisted by [name] in Room, sync payloads, and
 * JSON exports; entries are append-only. Ordering is the picker order.
 */
enum class NestedTextSize {
    Small,
    Normal,
    Medium,
    Large,
    ExtraLarge,
    Huge
}

/**
 * Presentation shape of one row. Persisted by [name] in Room and sync
 * payloads; unknown values read back as [Outline].
 *
 * [Outline] is the standard guide-dot list row. [Paragraph] and [Quote] are
 * prose blocks that omit their own guide marker, branch and collapse toggle
 * (children are still allowed). [Quote] also drops any callout frame and
 * renders with a leading quote bar and italic, quiet typography.
 * [Divider] is a compact horizontal section rule; it drops guide/callout/
 * metadata chrome and renders its optional text as a centered muted label.
 */
enum class NestedBlockKind {
    Outline,
    Paragraph,
    Quote,
    Divider
}

/** Quote and Divider blocks are pure prose/rules and never keep a callout preset. */
fun NestedBlockKind.normalizedCallout(callout: NestedCalloutStyle): NestedCalloutStyle =
    if (this == NestedBlockKind.Quote || this == NestedBlockKind.Divider) {
        NestedCalloutStyle.None
    } else {
        callout
    }

/** Non-outline blocks have no collapse toggle, so they never stay collapsed. */
fun NestedBlockKind.normalizedCollapsed(collapsed: Boolean): Boolean =
    collapsed && this == NestedBlockKind.Outline

/**
 * Concrete row colors shared by nested formatting and `=={cN}==` highlight
 * tokens (see [HighlightPalette]).
 *
 * 13 colors, one hex each. [Default] follows the theme and has no hex.
 * Persisted by [name] in Room and sync payloads, so entries are append-only:
 * renaming or removing one resets existing rows to [Default].
 */
enum class NestedColorToken {
    Default,
    Red,
    Orange,
    Yellow,
    Lime,
    Green,
    Teal,
    Cyan,
    Blue,
    Indigo,
    Purple,
    Pink,
    Brown,
    Gray;

    /**
     * Hex RGB for concrete tokens; null for [Default], which follows the
     * theme. Single source of truth so the Compose and macOS SwiftUI palettes
     * cannot drift.
     */
    fun hex(): String? = when (this) {
        Default -> null
        Red -> "#DC2626"
        Orange -> "#EA580C"
        Yellow -> "#CA8A04"
        Lime -> "#65A30D"
        Green -> "#16A34A"
        Teal -> "#0D9488"
        Cyan -> "#0891B2"
        Blue -> "#2563EB"
        Indigo -> "#6366F1"
        Purple -> "#7C3AED"
        Pink -> "#DB2777"
        Brown -> "#7C2D12"
        Gray -> "#64748B"
    }

    /**
     * Highlighter pigment for this token. Paint renders this colour mixed over
     * the page surface at [EffectiveRowVisuals.HIGHLIGHTER_TINT_FRACTION], so
     * the reds and greens stay luminous pastels instead of muddy washes while
     * the chosen background token still drives the hue. The common tokens
     * land on the reference swatches (Green `#B6F0CE`, Blue `#B7DDF4`,
     * Purple `#DEC7EA`, Orange `#F8C4BB`) when mixed over white.
     */
    fun highlighterInkHex(): String? = when (this) {
        Default -> null
        Red -> "#E43030"
        Orange -> "#E83A1C"
        Yellow -> "#EEAC16"
        Lime -> "#76D40F"
        Green -> "#0CCD5C"
        Teal -> "#08CDB2"
        Cyan -> "#16ACDE"
        Blue -> "#0F8EDA"
        Indigo -> "#4B52E4"
        Purple -> "#9144B9"
        Pink -> "#DE3084"
        Brown -> "#BC522D"
        Gray -> "#7D8A9E"
    }
}

/**
 * Shape of a nested row's card. `None` is not needed: [NestedBorderStyle.None]
 * hides the stroke while the shape still defines the background fill.
 */
enum class NestedBorderShape {
    Rectangle,
    Rounded,
    Pill,
    Cloud,
    Ticket,
    CutCorner,
    Hexagon,
    Leaf,
    Ribbon;

    /**
     * Menu label. The enum name is the persisted value, so this is
     * presentational only and shared by both platforms.
     */
    fun displayName(): String = when (this) {
        CutCorner -> "Cut corner"
        else -> name
    }
}

/**
 * How a nested row's card is framed. `None` keeps the card unstroked.
 * The line styles stroke the resolved [EffectiveRowVisuals.shape].
 *
 * [Highlighter] is a filled style: the card gets a hand-painted pastel swatch
 * in its resolved background colour instead of a stroke. It ignores
 * [NestedBorderShape], border colour and width, and its silhouette varies per
 * node from a stable hash of the item id (see `NestedHighlighterGeometry`).
 * Persisted by [name], so entries are append-only.
 */
enum class NestedBorderStyle {
    None,
    Solid,
    Dashed,
    Dotted,
    LongDash,
    DashDot,
    Highlighter,
    SketchBox,
    Underline,
    WashiTape;

    /**
     * Menu label. The enum name is the persisted value, so this is
     * presentational only and shared by both platforms.
     */
    fun displayName(): String = when (this) {
        LongDash -> "Long dash"
        DashDot -> "Dash dot"
        SketchBox -> "Sketch box"
        WashiTape -> "Washi tape"
        else -> name
    }

    /** True for procedural Bullet Journal styles drawn via shared paper geometry. */
    fun isPaperStyle(): Boolean = when (this) {
        Highlighter, SketchBox, Underline, WashiTape -> true
        else -> false
    }

    /** True for procedural filled paper styles (even-odd fill, ignores border shape/stroke). */
    fun isClosedPaperFill(): Boolean = this == Highlighter || this == WashiTape

    /** True for procedural open-path pen styles (stroked with round cap/join). */
    fun isOpenPaperStroke(): Boolean = this == SketchBox || this == Underline
}

/**
 * Stroke width for a nested row's border (and rail width for Rail callouts).
 * Persisted by [name] in Room and sync payloads; entries are append-only and
 * an unknown value reads back as null (inherit the preset/default).
 *
 * [Standard] is the plain-row default; the callout presets supply their own
 * widths, so null (inherit) is usually the right choice when a callout is set.
 */
enum class NestedBorderWidth {
    Thin,
    Standard,
    Thick,
    ExtraThick;

    fun displayName(): String = when (this) {
        ExtraThick -> "Extra thick"
        else -> name
    }

    fun widthDp(): Float = when (this) {
        Thin -> 1f
        Standard -> EffectiveRowVisuals.DEFAULT_BORDER_WIDTH_DP
        Thick -> 2f
        ExtraThick -> 3f
    }
}

/**
 * Stroke style for a row's owned vertical guide segments. Persisted by [name]
 * in Room and sync payloads; entries are append-only and an unknown value
 * reads back as [Solid].
 *
 * The style follows guide ownership: a row's style applies to the line
 * descending from its dot and to the indent guide at that depth for every
 * descendant, mirroring [NestedListItem.guideDotColor]. The dot and its ring
 * stay solid.
 */
enum class NestedGuideStyle {
    Solid,
    Dashed,
    Dotted;

    /** Picker label; the enum name is the persisted value. */
    fun displayName(): String = name
}

/**
 * Visual frame for one nested row. Persisted by [name], so entries must never
 * be renamed or removed; an unknown value reads back as [None].
 *
 * This is a style identifier, not a semantic tag. The frame is derived from
 * [spec] so Compose and macOS SwiftUI render the same recipe. Panel, Tab and
 * Rail callouts own the row's card shape, border and tint; Text callouts add
 * only an accented icon and eyebrow, leaving the stored background/border
 * fields in charge. Those stored fields reappear when the callout is removed.
 */
enum class NestedCalloutStyle {
    None,
    Note,
    Tip,
    Idea,
    Example,
    Summary,
    Important,
    Warning,
    Caution,
    Question,
    Quote;

    /** Picker label; [None] is the reset row. */
    fun displayName(): String = when (this) {
        None -> "No callout"
        else -> name
    }

    /** Visual recipe; null for [None]. Shared by Compose and SwiftUI. */
    fun spec(): NestedCalloutSpec? = when (this) {
        None -> null
        Note -> NestedCalloutSpec(
            layout = NestedCalloutLayout.Panel,
            accent = NestedColorToken.Blue,
            shape = NestedBorderShape.Rounded,
            borderStyle = NestedBorderStyle.Solid,
            borderWidthDp = 1f,
            iconKey = "info"
        )
        Tip -> NestedCalloutSpec(
            layout = NestedCalloutLayout.Panel,
            accent = NestedColorToken.Green,
            shape = NestedBorderShape.Leaf,
            borderStyle = NestedBorderStyle.Solid,
            borderWidthDp = 1f,
            iconKey = "lightbulb"
        )
        Idea -> NestedCalloutSpec(
            layout = NestedCalloutLayout.Text,
            accent = NestedColorToken.Yellow,
            shape = null,
            borderStyle = NestedBorderStyle.None,
            borderWidthDp = 1f,
            iconKey = "idea"
        )
        Example -> NestedCalloutSpec(
            layout = NestedCalloutLayout.Panel,
            accent = NestedColorToken.Teal,
            shape = NestedBorderShape.Rounded,
            borderStyle = NestedBorderStyle.Dotted,
            borderWidthDp = 1f,
            iconKey = "sparkles"
        )
        Summary -> NestedCalloutSpec(
            layout = NestedCalloutLayout.Text,
            accent = NestedColorToken.Indigo,
            shape = null,
            borderStyle = NestedBorderStyle.None,
            borderWidthDp = 1f,
            iconKey = "summary"
        )
        Important -> NestedCalloutSpec(
            layout = NestedCalloutLayout.Tab,
            accent = NestedColorToken.Purple,
            shape = NestedBorderShape.CutCorner,
            borderStyle = NestedBorderStyle.Solid,
            borderWidthDp = 1f,
            iconKey = "important"
        )
        Warning -> NestedCalloutSpec(
            layout = NestedCalloutLayout.Tab,
            accent = NestedColorToken.Orange,
            shape = NestedBorderShape.CutCorner,
            borderStyle = NestedBorderStyle.Dashed,
            borderWidthDp = 1f,
            iconKey = "warning"
        )
        Caution -> NestedCalloutSpec(
            layout = NestedCalloutLayout.Tab,
            accent = NestedColorToken.Red,
            shape = NestedBorderShape.Rectangle,
            borderStyle = NestedBorderStyle.Solid,
            borderWidthDp = 2f,
            iconKey = "caution"
        )
        Question -> NestedCalloutSpec(
            layout = NestedCalloutLayout.Rail,
            accent = NestedColorToken.Cyan,
            shape = null,
            borderStyle = NestedBorderStyle.Solid,
            borderWidthDp = 3f,
            iconKey = "question"
        )
        Quote -> NestedCalloutSpec(
            layout = NestedCalloutLayout.Rail,
            accent = NestedColorToken.Gray,
            shape = null,
            borderStyle = NestedBorderStyle.Solid,
            borderWidthDp = 3f,
            iconKey = "quote"
        )
    }
}

/**
 * Keeps a title only while a callout is applied. [NestedCalloutStyle.None] has
 * no header, so a stale title must not survive and reappear when a callout is
 * re-applied later.
 */
fun NestedCalloutStyle.normalizedTitle(title: String?): String? =
    if (this == NestedCalloutStyle.None) null else title?.trim()?.takeIf { it.isNotBlank() }

/**
 * Keeps an icon override only while a callout is applied. A blank string is
 * intentionally preserved: it means "draw no icon", while null means "use the
 * style's default icon".
 */
fun NestedCalloutStyle.normalizedIcon(icon: String?): String? =
    if (this == NestedCalloutStyle.None) null else icon?.trim()?.lowercase()

/** How a callout is laid out around the row. */
enum class NestedCalloutLayout {
    /** Full card with the title as a small eyebrow above the text. */
    Panel,

    /** Full card with the title in a tab attached to the top edge. */
    Tab,

    /** No card: an accent rail with the icon and title inline. */
    Rail,

    /**
     * No preset frame: just the icon and an eyebrow title above the text.
     *
     * The preset contributes typography only, so a text callout stays readable
     * without a card. Explicit row background/border properties still apply
     * when the user sets them.
     */
    Text
}

/** Where the optional title is drawn for a callout layout. */
enum class NestedCalloutTitlePlacement {
    Eyebrow,
    TopTab,
    Inline
}

/** Title treatment implied by a layout; the only source of that mapping. */
fun NestedCalloutLayout.titlePlacement(): NestedCalloutTitlePlacement = when (this) {
    NestedCalloutLayout.Panel,
    NestedCalloutLayout.Text -> NestedCalloutTitlePlacement.Eyebrow
    NestedCalloutLayout.Tab -> NestedCalloutTitlePlacement.TopTab
    NestedCalloutLayout.Rail -> NestedCalloutTitlePlacement.Inline
}

/**
 * One callout's visual recipe. Pure data so both platforms share the look and
 * the contract is unit-testable without a canvas.
 *
 * [shape] is null for [NestedCalloutLayout.Rail], which draws only a left
 * accent rail, and for [NestedCalloutLayout.Text], which has no preset frame.
 * [borderWidthDp] is the stroke width for cards and the rail width for rails,
 * unless [NestedListItem.borderWidth] overrides it per row.
 * The title treatment is not stored here; it follows from [layout] via
 * [NestedCalloutLayout.titlePlacement].
 */
data class NestedCalloutSpec(
    val layout: NestedCalloutLayout,
    val accent: NestedColorToken,
    val shape: NestedBorderShape?,
    val borderStyle: NestedBorderStyle,
    val borderWidthDp: Float,
    val iconKey: String
)

enum class MetricRollupPolicy {
    IncludeChildren,
    OwnOnly,
    ExcludeFromParent
}

data class NestedMetricSummary(
    /** Direct children with a checkbox that are checked. */
    val doneTaskCount: Int = 0,
    /** Direct children with a checkbox enabled, checked or not. */
    val totalTaskCount: Int = 0,
    val trackedMinutes: Int = 0
)

/**
 * Supported numbering styles for nested tree children or root level nodes.
 */
enum class NestedNumberingStyle(val key: String, val label: String) {
    None("none", "Dots"),
    Decimal("decimal", "1 2 3"),
    AlphaLower("alpha_lower", "a b c"),
    AlphaUpper("alpha_upper", "A B C"),
    RomanLower("roman_lower", "i ii iii"),
    RomanUpper("roman_upper", "I II III"),
    Legal("legal", "1.1 1.2");

    companion object {
        fun fromKey(key: String?): NestedNumberingStyle =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: None
    }
}

/** Formats a 1-based node ordinal according to the chosen [NestedNumberingStyle]. */
fun formatNestedNumber(
    style: NestedNumberingStyle,
    ordinal: Int,
    ancestorOrdinals: List<Int> = emptyList()
): String? = when (style) {
    NestedNumberingStyle.None -> null
    NestedNumberingStyle.Decimal -> ordinal.toString()
    NestedNumberingStyle.AlphaLower -> formatAlpha(ordinal, uppercase = false)
    NestedNumberingStyle.AlphaUpper -> formatAlpha(ordinal, uppercase = true)
    NestedNumberingStyle.RomanLower -> formatRoman(ordinal, uppercase = false)
    NestedNumberingStyle.RomanUpper -> formatRoman(ordinal, uppercase = true)
    NestedNumberingStyle.Legal -> {
        (ancestorOrdinals + ordinal).joinToString(".")
    }
}

private fun formatAlpha(ordinal: Int, uppercase: Boolean): String {
    var n = ordinal
    val sb = StringBuilder()
    while (n > 0) {
        val rem = (n - 1) % 26
        val char = (if (uppercase) 'A' else 'a') + rem
        sb.insert(0, char)
        n = (n - 1) / 26
    }
    return sb.toString()
}

private val ROMAN_PAIRS = listOf(
    1000 to "M", 900 to "CM", 500 to "D", 400 to "CD",
    100 to "C", 90 to "XC", 50 to "L", 40 to "XL",
    10 to "X", 9 to "IX", 5 to "V", 4 to "IV", 1 to "I"
)

private fun formatRoman(ordinal: Int, uppercase: Boolean): String {
    var num = ordinal
    val sb = StringBuilder()
    for ((value, symbol) in ROMAN_PAIRS) {
        while (num >= value) {
            sb.append(symbol)
            num -= value
        }
    }
    val res = sb.toString()
    return if (uppercase) res else res.lowercase()
}

/**
 * A single nested-lists document. Holds one unlimited-depth item tree.
 */
data class NestedDocument(
    val id: String = "",
    val title: String,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
    /**
     * Numbering style for the document's root level items.
     */
    val numberingStyle: NestedNumberingStyle = NestedNumberingStyle.None
)

/**
 * Item-level visual overrides that defer to the selected callout preset.
 * Writing these values restores the preset's background, border, layout,
 * title and icon.
 */
object NestedCalloutDefaults {
    val backgroundColor: NestedColorToken = NestedColorToken.Default
    val borderShape: NestedBorderShape = NestedBorderShape.Rounded
    val borderStyle: NestedBorderStyle = NestedBorderStyle.None
    val borderColor: NestedColorToken = NestedColorToken.Default
    val borderWidth: NestedBorderWidth? = null
}

/**
 * One node of a [NestedDocument] tree. Uniform line; checkbox style is per-item.
 * [parentId] null means the item sits at the document root level.
 */
data class NestedListItem(
    val id: String = "",
    val documentId: String,
    val parentId: String? = null,
    val position: Int,
    val text: String,
    val note: String? = null,
    val label: String? = null,
    val checkboxEnabled: Boolean = false,
    val checked: Boolean = false,
    /** When the item was last checked; null when never checked or unchecked. */
    val completedAtMillis: Long? = null,
    val collapsed: Boolean = false,
    val block: NestedBlockKind = NestedBlockKind.Outline,
    val textStyle: NestedTextStyle = NestedTextStyle.Normal,
    val textSize: NestedTextSize = NestedTextSize.Normal,
    val fontFamily: NestedFontFamily = NestedFontFamily.Default,
    val textColor: NestedColorToken = NestedColorToken.Default,
    val backgroundColor: NestedColorToken = NestedCalloutDefaults.backgroundColor,
    val borderShape: NestedBorderShape = NestedCalloutDefaults.borderShape,
    val borderStyle: NestedBorderStyle = NestedCalloutDefaults.borderStyle,
    val borderColor: NestedColorToken = NestedCalloutDefaults.borderColor,
    /** Stroke width; null inherits the callout preset (or 1.5dp default). */
    val borderWidth: NestedBorderWidth? = NestedCalloutDefaults.borderWidth,
    /** Visual frame; [NestedCalloutStyle.None] renders the plain row. */
    val callout: NestedCalloutStyle = NestedCalloutStyle.None,
    /** Optional override for the callout title; null shows the style name. */
    val calloutTitle: String? = null,
    /**
     * Optional override for the callout icon (an [com.checkit.ui.theme.AppSymbols]
     * key); null uses the style icon and an empty string hides the icon.
     */
    val calloutIcon: String? = null,
    /** Optional override for the callout layout; null uses callout.spec().layout. */
    val calloutLayout: NestedCalloutLayout? = null,
    /** Optional palette override for this row's dot and owned guide segments. */
    val guideDotColor: NestedColorToken? = null,
    /**
     * Stroke style for this row's owned vertical guide segments. Descendants'
     * indent guides at this row's depth inherit it, mirroring [guideDotColor].
     */
    val guideStyle: NestedGuideStyle = NestedGuideStyle.Solid,
    /**
     * Emoji or `AppSymbols` key drawn in the row's guide dot instead of the
     * default ring/dot. Null keeps the standard guide. Symbol keys are stored
     * as `sym:<key>` (see [GuideDot]) so both kinds share this single field.
     * [GuideDot.NoDot] hides the default dot on a leaf row while numbering
     * still takes precedence. Normalize writes with [sanitizeGuideDot] so a
     * row cannot be used as a free-text field.
     */
    val guideDot: String? = null,
    /**
     * Numbering style applied to this row's direct children.
     * An explicit [guideDot] glyph on a child still wins over its number.
     */
    val numberingStyle: NestedNumberingStyle = NestedNumberingStyle.None,
    val startDate: LocalDate? = null,
    val endDate: LocalDate? = null,
    val priority: TaskPriority = TaskPriority.None,
    val tags: List<TagItem> = emptyList(),
    val actualMinutes: Int = 0,
    val metricRollupPolicy: MetricRollupPolicy = MetricRollupPolicy.IncludeChildren,
    val showTrackedMinutes: Boolean = false,
    /** Manual progress 0..100; null means progress UI is hidden. */
    val progressPercent: Int? = null,
    val manualMetrics: List<MetricItem> = emptyList(),
    val createdAtMillis: Long,
    val updatedAtMillis: Long
) {
    /**
     * Resolves the frame this row should draw, layering explicit item properties
     * over the [callout] preset. Shared by the Compose row and the SwiftUI row so
     * both platforms render the same frame.
     */
    fun resolveVisuals(): EffectiveRowVisuals {
        // A quote block is a pure typographic blockquote: never draw a callout
        // card, border or preset wash, even if stale formatting flags remain.
        if (block == NestedBlockKind.Quote) {
            return EffectiveRowVisuals(
                calloutSpec = null,
                layout = null,
                titlePlacement = null,
                shape = NestedBorderShape.Rectangle,
                borderStyle = NestedBorderStyle.None,
                borderWidthDp = EffectiveRowVisuals.DEFAULT_BORDER_WIDTH_DP,
                borderToken = NestedColorToken.Default,
                bgToken = NestedColorToken.Default,
                bgAlpha = 0f
            )
        }
        if (block == NestedBlockKind.Divider) {
            // Section rules carry no callout card, wash or shape. The divider
            // renderer reads the explicit border colour/style as its line.
            return EffectiveRowVisuals(
                calloutSpec = null,
                layout = null,
                titlePlacement = null,
                shape = NestedBorderShape.Rectangle,
                borderStyle = borderStyle,
                borderWidthDp = borderWidth?.widthDp() ?: 1f,
                borderToken = borderColor,
                bgToken = NestedColorToken.Default,
                bgAlpha = 0f
            )
        }
        val spec = callout.spec()

        // A layout override only means something with a callout; defensive
        // because stored/imported rows can outlive the callout being cleared.
        val layout = spec?.let { calloutLayout ?: it.layout }
        val titlePlacement = layout?.titlePlacement()
        val isTextLayout = layout == NestedCalloutLayout.Text

        val borderStyle = when {
            // "None" is the default, so it means "keep the preset stroke".
            borderStyle != NestedCalloutDefaults.borderStyle -> borderStyle
            // Text has no preset frame; an explicit style above still wins.
            isTextLayout -> NestedBorderStyle.None
            spec != null -> spec.borderStyle
            else -> NestedBorderStyle.None
        }
        val isPaperFill = borderStyle.isClosedPaperFill()

        val hasBackground = backgroundColor != NestedCalloutDefaults.backgroundColor
        val resolvedBgToken = when {
            hasBackground -> backgroundColor
            // Text carries the accent in the eyebrow, not in a card wash.
            isTextLayout -> NestedColorToken.Default
            spec != null -> spec.accent
            else -> NestedColorToken.Default
        }
        // Filled paper styles (Highlighter, WashiTape) always paint, so an
        // unset background falls back to a default ink the user can change.
        val bgToken = if (isPaperFill && resolvedBgToken == NestedColorToken.Default) {
            EffectiveRowVisuals.HIGHLIGHTER_DEFAULT_BACKGROUND
        } else {
            resolvedBgToken
        }
        val bgAlpha = when {
            // Filled paper styles compute their pastel tint against the surface.
            isPaperFill -> 1f
            borderStyle == NestedBorderStyle.Underline -> if (hasBackground) EffectiveRowVisuals.EXPLICIT_BACKGROUND_ALPHA else 0f
            hasBackground -> EffectiveRowVisuals.EXPLICIT_BACKGROUND_ALPHA
            isTextLayout -> 0f
            spec != null -> EffectiveRowVisuals.CALLOUT_BACKGROUND_ALPHA
            else -> 0f
        }

        val borderToken = when {
            borderColor != NestedCalloutDefaults.borderColor -> borderColor
            spec != null -> spec.accent
            else -> NestedColorToken.Default
        }

        val shape = when {
            // Rail draws only a bar, so the frame is always square.
            layout == NestedCalloutLayout.Rail -> NestedBorderShape.Rectangle
            // Text contributes no preset geometry: default to the row's own
            // shape so a decorative preset shape cannot clip the content.
            isTextLayout -> borderShape
            // "Rounded" is the default, so it means "keep the preset shape".
            borderShape != NestedCalloutDefaults.borderShape -> borderShape
            spec?.shape != null -> spec.shape
            else -> borderShape
        }

        val borderWidthDp = borderWidth?.widthDp()
            ?: spec?.borderWidthDp
            ?: EffectiveRowVisuals.DEFAULT_BORDER_WIDTH_DP

        return EffectiveRowVisuals(
            calloutSpec = spec,
            layout = layout,
            titlePlacement = titlePlacement,
            shape = shape,
            borderStyle = borderStyle,
            borderWidthDp = borderWidthDp,
            borderToken = borderToken,
            bgToken = bgToken,
            bgAlpha = bgAlpha
        )
    }

    /**
     * Copy with every item-level visual override cleared, so the row renders
     * the selected [callout] preset's background, border, layout, title and
     * icon. Text style and text color are intentionally kept.
     */
    fun withCalloutDefaults(): NestedListItem = copy(
        backgroundColor = NestedCalloutDefaults.backgroundColor,
        borderShape = NestedCalloutDefaults.borderShape,
        borderStyle = NestedCalloutDefaults.borderStyle,
        borderColor = NestedCalloutDefaults.borderColor,
        borderWidth = NestedCalloutDefaults.borderWidth,
        calloutLayout = null,
        calloutTitle = null,
        calloutIcon = null
    )

    /**
     * Icon key the row should draw for its callout: null when there is no
     * callout or the user explicitly hid the icon, otherwise the custom key or
     * the style's default.
     */
    fun effectiveCalloutIconKey(): String? {
        if (callout == NestedCalloutStyle.None) return null
        return when (val custom = calloutIcon?.trim()?.lowercase()) {
            null -> callout.spec()?.iconKey
            "" -> null
            else -> custom
        }
    }
}

/**
 * Effective visual properties resolved for rendering one row card frame.
 *
 * Explicit item properties ([NestedListItem.backgroundColor],
 * [NestedListItem.borderColor], [NestedListItem.borderShape],
 * [NestedListItem.borderStyle], [NestedListItem.borderWidth]) override the
 * callout preset so a single callout can be recolored, reshaped or reweighted
 * per row; the preset supplies the defaults. A null [NestedListItem.borderWidth]
 * inherits the preset width (or the plain 1.5dp default).
 *
 * A [NestedCalloutLayout.Text] callout contributes typography only: no preset
 * stroke and no preset wash, unless the row sets those properties explicitly.
 */
data class EffectiveRowVisuals(
    val calloutSpec: NestedCalloutSpec?,
    /** Overridden or preset layout; null when the row has no callout. */
    val layout: NestedCalloutLayout?,
    /** Title treatment implied by [layout]; null when the row has no callout. */
    val titlePlacement: NestedCalloutTitlePlacement?,
    val shape: NestedBorderShape,
    val borderStyle: NestedBorderStyle,
    val borderWidthDp: Float,
    /** Explicit border color, else the preset accent. [NestedColorToken.Default] means theme ink. */
    val borderToken: NestedColorToken,
    /** Explicit background, else the preset accent. [NestedColorToken.Default] means no wash. */
    val bgToken: NestedColorToken,
    /** Alpha for [bgToken]: an explicit fill reads stronger than a preset wash. */
    val bgAlpha: Float
) {
    /** Header placement; safe fallback for the callout-less row that draws none. */
    val titlePlacementOrDefault: NestedCalloutTitlePlacement
        get() = titlePlacement ?: NestedCalloutTitlePlacement.Eyebrow

    /** True when the row picked the filled highlighter frame style. */
    val isHighlighterFrame: Boolean
        get() = borderStyle == NestedBorderStyle.Highlighter

    /**
     * True when the card paints the filled highlighter swatch. Rail callouts
     * own their leading bar instead of a card, so Highlighter does not apply
     * to them; quote blocks resolve to [NestedBorderStyle.None] above.
     */
    val usesHighlighterFill: Boolean
        get() = isHighlighterFrame && layout != NestedCalloutLayout.Rail

    /** True when the card paints a procedural filled paper style (`Highlighter` or `WashiTape`). */
    val usesPaperFill: Boolean
        get() = borderStyle.isClosedPaperFill() && layout != NestedCalloutLayout.Rail

    /** True when the card draws a procedural open pen stroke (`SketchBox` or `Underline`). */
    val usesPaperStroke: Boolean
        get() = borderStyle.isOpenPaperStroke() && layout != NestedCalloutLayout.Rail

    /** True for any procedural Bullet Journal paper style (filled or stroked). */
    val usesPaperStyle: Boolean
        get() = borderStyle.isPaperStyle() && layout != NestedCalloutLayout.Rail

    companion object {
        /** Wash strength for a preset callout tint. */
        const val CALLOUT_BACKGROUND_ALPHA = 0.10f

        /** Wash strength for a row whose background was picked by hand. */
        const val EXPLICIT_BACKGROUND_ALPHA = 0.18f

        /** Plain rows and rows without a callout stroke. */
        const val DEFAULT_BORDER_WIDTH_DP = 1.5f

        /**
         * How strongly the highlighter ink derived from [NestedColorToken.highlighterInkHex]
         * mixes over the surface for [NestedBorderStyle.Highlighter]. Opaque
         * pastel in light themes and a muted tint in dark themes; shared by
         * Compose and SwiftUI.
         */
        const val HIGHLIGHTER_TINT_FRACTION = 0.30f

        /** Slightly lighter translucent wash for [NestedBorderStyle.WashiTape]. */
        const val WASHI_TAPE_TINT_FRACTION = 0.25f

        /** Ink used when a highlighter row has no explicit background colour. */
        val HIGHLIGHTER_DEFAULT_BACKGROUND = NestedColorToken.Yellow
    }
}

/** UI/read model for one item node with its nested children. */
data class NestedItemNode(
    val item: NestedListItem,
    val children: List<NestedItemNode> = emptyList(),
    /**
     * 1-based position within this item's own sibling group, derived from
     * `(position, id)` order by [buildNestedTree]. Pruning (filtering/zoom)
     * copies nodes, so the number stays absolute rather than renumbering
     * to the visible subset.
     */
    val ordinal: Int = 1
) {
    val hasChildren: Boolean get() = children.isNotEmpty()
}

/**
 * Root of the read model for one document: the document plus its item tree.
 *
 * A regular class rather than a data class: the lazy indexes below are
 * per-instance caches, and a data-class copy would silently reset them.
 */
class NestedDocumentTree(
    val document: NestedDocument,
    val rootNodes: List<NestedItemNode>
) {
    private val index: NestedNodeIndex by lazy { indexNestedNodes(rootNodes) }

    /** All nodes by item id; built once per tree. */
    val nodeById: Map<String, NestedItemNode> get() = index.nodes

    /** All items by id; built in the same pass as [nodeById]. */
    val itemById: Map<String, NestedListItem> get() = index.items

    val flatItems: List<NestedListItem> by lazy { flattenNestedNodes(rootNodes) }
    val metricSummaryById: Map<String, NestedMetricSummary> by lazy { calculateNestedMetricSummaries(rootNodes) }

    fun ancestorOrdinals(itemId: String): List<Int> {
        val ordinals = mutableListOf<Int>()
        var currId: String? = nodeById[itemId]?.item?.parentId
        while (currId != null) {
            val node = nodeById[currId] ?: break
            ordinals.add(0, node.ordinal)
            currId = node.item.parentId
        }
        return ordinals
    }
}

/** Longest guide emoji or symbol key accepted, in UTF-16 units. */
const val NESTED_GUIDE_DOT_MAX_LENGTH = 16

private val NESTED_GUIDE_DOT_SYMBOL_KEY_REGEX = Regex("[a-zA-Z0-9_]+")

/**
 * Codec for the single [NestedListItem.guideDot] field. A picked symbol is
 * stored as `sym:<key>` while emojis keep their plain text, so the two kinds
 * can share one persisted column without a schema change.
 */
object GuideDot {
    /** Reserved prefix; emoji strings never contain it. */
    const val SymbolPrefix = "sym:"

    /**
     * Sentinel for hiding the default leaf dot. Kept in the same persisted
     * field so old rows and sync payloads need no schema change.
     */
    const val NoDot = "no-dot"

    /** True when [raw] selects the hidden-leaf-dot option. */
    fun isNoDot(raw: String?): Boolean = sanitizeGuideDot(raw) == NoDot

    /** Decodes a symbol key, or null when [raw] holds emoji/default/no-dot or is malformed. */
    fun symbolKey(raw: String?): String? {
        val sanitized = sanitizeGuideDot(raw) ?: return null
        return sanitized.takeIf { it.startsWith(SymbolPrefix) }
            ?.removePrefix(SymbolPrefix)
    }

    /** Decodes an emoji, or null when [raw] holds a symbol/default/no-dot. */
    fun emoji(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        return sanitizeGuideDot(trimmed)?.takeIf {
            !it.startsWith(SymbolPrefix) && it != NoDot
        }
    }

    /** Storage value for a picked symbol key. */
    fun fromSymbolKey(key: String): String =
        SymbolPrefix + key.trim().removePrefix(SymbolPrefix).lowercase()
}

/**
 * Normalizes a picked guide glyph: trims surrounding whitespace, maps blank to
 * null (so the row falls back to the default dot), and rejects values that are
 * clearly not an emoji or a well-formed symbol key.
 *
 * The cap applies to the decoded value, not the `sym:` tag. Emojis with skin
 * tones or zero-width joiners need several code points, hence the generous
 * cap; anything longer is treated as invalid input.
 */
fun sanitizeGuideDot(raw: String?): String? {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    if (trimmed.equals(GuideDot.NoDot, ignoreCase = true)) return GuideDot.NoDot
    val isSymbol = trimmed.startsWith(GuideDot.SymbolPrefix)
    val decoded = if (isSymbol) trimmed.removePrefix(GuideDot.SymbolPrefix) else trimmed
    if (isSymbol && !decoded.matches(NESTED_GUIDE_DOT_SYMBOL_KEY_REGEX)) return null
    if (decoded.length > NESTED_GUIDE_DOT_MAX_LENGTH) return null
    return if (isSymbol) GuideDot.SymbolPrefix + decoded.lowercase() else trimmed
}

