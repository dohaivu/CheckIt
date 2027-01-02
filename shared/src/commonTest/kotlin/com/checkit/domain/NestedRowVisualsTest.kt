package com.checkit.domain

import com.checkit.domain.nested.EffectiveRowVisuals
import com.checkit.domain.nested.NestedBlockKind
import com.checkit.domain.nested.NestedBorderShape
import com.checkit.domain.nested.NestedBorderStyle
import com.checkit.domain.nested.NestedBorderWidth
import com.checkit.domain.nested.NestedCalloutLayout
import com.checkit.domain.nested.NestedCalloutStyle
import com.checkit.domain.nested.NestedCalloutTitlePlacement
import com.checkit.domain.nested.NestedColorToken
import com.checkit.domain.nested.NestedListItem
import com.checkit.domain.nested.normalizedCallout
import com.checkit.domain.nested.normalizedCollapsed
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.math.roundToInt
import kotlin.test.assertTrue

/**
 * Explicit row formatting layers over the callout preset: the preset supplies
 * defaults, the row's own background/border properties win when set. Both the
 * Compose row and the SwiftUI row read this resolution, so these cases pin the
 * frame each platform draws.
 */
class NestedRowVisualsTest {

    private fun item(
        block: NestedBlockKind = NestedBlockKind.Outline,
        callout: NestedCalloutStyle = NestedCalloutStyle.None,
        calloutLayout: NestedCalloutLayout? = null,
        backgroundColor: NestedColorToken = NestedColorToken.Default,
        borderColor: NestedColorToken = NestedColorToken.Default,
        borderShape: NestedBorderShape = NestedBorderShape.Rounded,
        borderStyle: NestedBorderStyle = NestedBorderStyle.None,
        borderWidth: NestedBorderWidth? = null
    ) = NestedListItem(
        id = "item-1",
        documentId = "doc-1",
        position = 0,
        text = "Row",
        block = block,
        backgroundColor = backgroundColor,
        borderShape = borderShape,
        borderStyle = borderStyle,
        borderColor = borderColor,
        borderWidth = borderWidth,
        callout = callout,
        calloutLayout = calloutLayout,
        createdAtMillis = 0L,
        updatedAtMillis = 0L
    )

    @Test
    fun plainRowHasNoCalloutFrame() {
        val visuals = item().resolveVisuals()

        assertNull(visuals.calloutSpec)
        assertNull(visuals.layout)
        assertNull(visuals.titlePlacement)
        assertEquals(NestedCalloutTitlePlacement.Eyebrow, visuals.titlePlacementOrDefault)
        assertEquals(NestedBorderShape.Rounded, visuals.shape)
        assertEquals(NestedBorderStyle.None, visuals.borderStyle)
        assertEquals(EffectiveRowVisuals.DEFAULT_BORDER_WIDTH_DP, visuals.borderWidthDp)
        assertEquals(NestedColorToken.Default, visuals.borderToken)
        assertEquals(NestedColorToken.Default, visuals.bgToken)
        assertEquals(0f, visuals.bgAlpha)
    }

    @Test
    fun presetSuppliesLayoutFrameAndWash() {
        val note = NestedCalloutStyle.Note.spec()!!
        val visuals = item(callout = NestedCalloutStyle.Note).resolveVisuals()

        assertEquals(note, visuals.calloutSpec)
        assertEquals(note.layout, visuals.layout)
        assertEquals(NestedCalloutTitlePlacement.Eyebrow, visuals.titlePlacement)
        assertEquals(note.shape, visuals.shape)
        assertEquals(note.borderStyle, visuals.borderStyle)
        assertEquals(note.borderWidthDp, visuals.borderWidthDp)
        assertEquals(note.accent, visuals.borderToken)
        assertEquals(note.accent, visuals.bgToken)
        assertEquals(EffectiveRowVisuals.CALLOUT_BACKGROUND_ALPHA, visuals.bgAlpha)
    }

    @Test
    fun layoutOverrideChangesTitleTreatmentOnly() {
        val note = NestedCalloutStyle.Note.spec()!!
        val visuals = item(
            callout = NestedCalloutStyle.Note,
            calloutLayout = NestedCalloutLayout.Tab
        ).resolveVisuals()

        assertEquals(NestedCalloutLayout.Tab, visuals.layout)
        assertEquals(NestedCalloutTitlePlacement.TopTab, visuals.titlePlacement)
        // The rest of the recipe still comes from the preset.
        assertEquals(note.shape, visuals.shape)
        assertEquals(note.borderStyle, visuals.borderStyle)
        assertEquals(note.accent, visuals.borderToken)
    }

    @Test
    fun layoutOverrideIsIgnoredWithoutACallout() {
        val visuals = item(calloutLayout = NestedCalloutLayout.Rail).resolveVisuals()

        assertNull(visuals.layout)
        assertNull(visuals.titlePlacement)
        assertEquals(NestedBorderShape.Rounded, visuals.shape)
        assertEquals(NestedBorderStyle.None, visuals.borderStyle)
    }

    @Test
    fun railLayoutForcesASquareFrame() {
        // Warning is a Tab preset with a cut-corner frame; moving it to Rail
        // must drop the card shape entirely.
        val visuals = item(
            callout = NestedCalloutStyle.Warning,
            calloutLayout = NestedCalloutLayout.Rail
        ).resolveVisuals()

        assertEquals(NestedCalloutLayout.Rail, visuals.layout)
        assertEquals(NestedCalloutTitlePlacement.Inline, visuals.titlePlacement)
        assertEquals(NestedBorderShape.Rectangle, visuals.shape)
    }

    @Test
    fun explicitBorderShapeDoesNotSurviveRail() {
        val visuals = item(
            callout = NestedCalloutStyle.Note,
            calloutLayout = NestedCalloutLayout.Rail,
            borderShape = NestedBorderShape.Cloud
        ).resolveVisuals()

        assertEquals(NestedBorderShape.Rectangle, visuals.shape)
    }

    @Test
    fun textLayoutDropsThePresetFrame() {
        // Important is a Tab preset with a cut-corner card. Text must keep the
        // accent for the eyebrow but draw no stroke and no wash.
        val important = NestedCalloutStyle.Important.spec()!!
        val visuals = item(
            callout = NestedCalloutStyle.Important,
            calloutLayout = NestedCalloutLayout.Text
        ).resolveVisuals()

        assertEquals(NestedCalloutLayout.Text, visuals.layout)
        assertEquals(NestedCalloutTitlePlacement.Eyebrow, visuals.titlePlacement)
        assertEquals(NestedBorderStyle.None, visuals.borderStyle)
        // The preset's cut-corner geometry must not leak in and clip content.
        assertEquals(NestedBorderShape.Rounded, visuals.shape)
        assertEquals(NestedColorToken.Default, visuals.bgToken)
        assertEquals(0f, visuals.bgAlpha)
        assertEquals(important.accent, visuals.borderToken)
    }

    @Test
    fun textPresetResolvesAsTextLayout() {
        val idea = NestedCalloutStyle.Idea.spec()!!
        val visuals = item(callout = NestedCalloutStyle.Idea).resolveVisuals()

        assertEquals(NestedCalloutLayout.Text, visuals.layout)
        assertEquals(NestedCalloutTitlePlacement.Eyebrow, visuals.titlePlacement)
        assertEquals(NestedBorderStyle.None, visuals.borderStyle)
        assertEquals(NestedBorderShape.Rounded, visuals.shape)
        assertEquals(idea.accent, visuals.borderToken)
        assertEquals(NestedColorToken.Default, visuals.bgToken)
        assertEquals(0f, visuals.bgAlpha)
    }

    @Test
    fun textLayoutStillHonorsExplicitFormatting() {
        val visuals = item(
            callout = NestedCalloutStyle.Note,
            calloutLayout = NestedCalloutLayout.Text,
            backgroundColor = NestedColorToken.Yellow,
            borderColor = NestedColorToken.Red,
            borderShape = NestedBorderShape.Pill,
            borderStyle = NestedBorderStyle.Dashed
        ).resolveVisuals()

        assertEquals(NestedCalloutLayout.Text, visuals.layout)
        assertEquals(NestedColorToken.Yellow, visuals.bgToken)
        assertEquals(EffectiveRowVisuals.EXPLICIT_BACKGROUND_ALPHA, visuals.bgAlpha)
        assertEquals(NestedColorToken.Red, visuals.borderToken)
        assertEquals(NestedBorderShape.Pill, visuals.shape)
        assertEquals(NestedBorderStyle.Dashed, visuals.borderStyle)
    }

    @Test
    fun explicitFormattingOverridesThePreset() {
        val note = NestedCalloutStyle.Note.spec()!!
        val visuals = item(
            callout = NestedCalloutStyle.Note,
            backgroundColor = NestedColorToken.Red,
            borderColor = NestedColorToken.Green,
            borderShape = NestedBorderShape.Pill,
            borderStyle = NestedBorderStyle.Dashed
        ).resolveVisuals()

        assertEquals(NestedBorderShape.Pill, visuals.shape)
        assertEquals(NestedBorderStyle.Dashed, visuals.borderStyle)
        assertEquals(NestedColorToken.Green, visuals.borderToken)
        assertEquals(NestedColorToken.Red, visuals.bgToken)
        // A hand-picked fill reads stronger than the preset wash.
        assertEquals(EffectiveRowVisuals.EXPLICIT_BACKGROUND_ALPHA, visuals.bgAlpha)
        // Null width inherits the preset.
        assertEquals(note.borderWidthDp, visuals.borderWidthDp)
    }

    @Test
    fun explicitBorderWidthOverridesThePreset() {
        val visuals = item(
            callout = NestedCalloutStyle.Note,
            borderWidth = NestedBorderWidth.ExtraThick
        ).resolveVisuals()

        assertEquals(NestedBorderWidth.ExtraThick.widthDp(), visuals.borderWidthDp)
    }

    @Test
    fun explicitBorderWidthOverridesPlainDefault() {
        val visuals = item(
            borderStyle = NestedBorderStyle.Solid,
            borderWidth = NestedBorderWidth.Thin
        ).resolveVisuals()

        assertEquals(1f, visuals.borderWidthDp)
    }

    @Test
    fun explicitBorderWidthOverridesRailPreset() {
        // Question is a 3dp rail preset; an explicit Thin shrinks the rail.
        val visuals = item(
            callout = NestedCalloutStyle.Question,
            borderWidth = NestedBorderWidth.Thin
        ).resolveVisuals()

        assertEquals(1f, visuals.borderWidthDp)
    }

    @Test
    fun nullBorderWidthKeepsPlainDefault() {
        val visuals = item(borderStyle = NestedBorderStyle.Solid).resolveVisuals()

        assertEquals(EffectiveRowVisuals.DEFAULT_BORDER_WIDTH_DP, visuals.borderWidthDp)
    }

    @Test
    fun borderWidthDpMapping() {
        assertEquals(1f, NestedBorderWidth.Thin.widthDp())
        assertEquals(1.5f, NestedBorderWidth.Standard.widthDp())
        assertEquals(2f, NestedBorderWidth.Thick.widthDp())
        assertEquals(3f, NestedBorderWidth.ExtraThick.widthDp())
    }

    @Test
    fun explicitBackgroundWithoutACalloutStillWashes() {
        val visuals = item(backgroundColor = NestedColorToken.Yellow).resolveVisuals()

        assertEquals(NestedColorToken.Yellow, visuals.bgToken)
        assertEquals(EffectiveRowVisuals.EXPLICIT_BACKGROUND_ALPHA, visuals.bgAlpha)
        // No callout means no accent border.
        assertEquals(NestedColorToken.Default, visuals.borderToken)
        assertEquals(NestedBorderStyle.None, visuals.borderStyle)
    }

    @Test
    fun quoteBlockIgnoresCalloutCardAndExplicitFrame() {
        val visuals = item(
            block = NestedBlockKind.Quote,
            callout = NestedCalloutStyle.Caution,
            backgroundColor = NestedColorToken.Yellow,
            borderColor = NestedColorToken.Red,
            borderStyle = NestedBorderStyle.Solid,
            borderWidth = NestedBorderWidth.Thick
        ).resolveVisuals()

        assertNull(visuals.calloutSpec)
        assertNull(visuals.layout)
        assertNull(visuals.titlePlacement)
        assertEquals(NestedBorderShape.Rectangle, visuals.shape)
        assertEquals(NestedBorderStyle.None, visuals.borderStyle)
        assertEquals(NestedColorToken.Default, visuals.borderToken)
        assertEquals(NestedColorToken.Default, visuals.bgToken)
        assertEquals(0f, visuals.bgAlpha)
    }

    @Test
    fun blockInvariantHelpersOnlyAffectQuoteAndNonOutline() {
        assertEquals(
            NestedCalloutStyle.None,
            NestedBlockKind.Quote.normalizedCallout(NestedCalloutStyle.Warning)
        )
        assertEquals(
            NestedCalloutStyle.Warning,
            NestedBlockKind.Paragraph.normalizedCallout(NestedCalloutStyle.Warning)
        )
        assertFalse(NestedBlockKind.Quote.normalizedCollapsed(true))
        assertFalse(NestedBlockKind.Paragraph.normalizedCollapsed(true))
        assertTrue(NestedBlockKind.Outline.normalizedCollapsed(true))
    }

    @Test
    fun paragraphBlockKeepsCalloutFrame() {
        val visuals = item(
            block = NestedBlockKind.Paragraph,
            callout = NestedCalloutStyle.Note
        ).resolveVisuals()

        assertEquals(NestedCalloutStyle.Note.spec(), visuals.calloutSpec)
        assertEquals(NestedCalloutLayout.Panel, visuals.layout)
    }

    @Test
    fun roundedAndNoBorderMeanUseThePreset() {
        // "Rounded" and "None" are defaults, not deliberate choices, so they
        // must not flatten a preset's shape or stroke.
        val tip = NestedCalloutStyle.Tip.spec()!!
        val visuals = item(
            callout = NestedCalloutStyle.Tip,
            borderShape = NestedBorderShape.Rounded,
            borderStyle = NestedBorderStyle.None
        ).resolveVisuals()

        assertEquals(tip.shape, visuals.shape)
        assertEquals(tip.borderStyle, visuals.borderStyle)
    }

    @Test
    fun highlighterWithoutABackgroundUsesTheDefaultInk() {
        val visuals = item(borderStyle = NestedBorderStyle.Highlighter).resolveVisuals()

        assertEquals(NestedBorderStyle.Highlighter, visuals.borderStyle)
        assertTrue(visuals.isHighlighterFrame)
        assertTrue(visuals.usesHighlighterFill)
        assertEquals(EffectiveRowVisuals.HIGHLIGHTER_DEFAULT_BACKGROUND, visuals.bgToken)
        assertEquals(NestedColorToken.Yellow, visuals.bgToken)
        // Paint strength is fixed by HIGHLIGHTER_TINT_FRACTION, not a wash alpha.
        assertEquals(1f, visuals.bgAlpha)
    }

    @Test
    fun highlighterKeepsAnExplicitBackground() {
        val visuals = item(
            borderStyle = NestedBorderStyle.Highlighter,
            backgroundColor = NestedColorToken.Blue
        ).resolveVisuals()

        assertTrue(visuals.isHighlighterFrame)
        assertEquals(NestedColorToken.Blue, visuals.bgToken)
        assertEquals(1f, visuals.bgAlpha)
    }

    @Test
    fun highlighterOverridesAPresetStrokeAndIgnoresShapeColorAndWidth() {
        val visuals = item(
            callout = NestedCalloutStyle.Note,
            borderShape = NestedBorderShape.Cloud,
            borderStyle = NestedBorderStyle.Highlighter,
            borderColor = NestedColorToken.Red,
            borderWidth = NestedBorderWidth.Thick
        ).resolveVisuals()

        assertEquals(NestedBorderStyle.Highlighter, visuals.borderStyle)
        assertTrue(visuals.isHighlighterFrame)
        // Shape/colour/width keep their stored values but the renderer ignores them.
        assertEquals(NestedBorderShape.Cloud, visuals.shape)
        assertEquals(NestedColorToken.Red, visuals.borderToken)
        assertEquals(2f, visuals.borderWidthDp)
        // The callout accent still supplies the paint colour when no explicit
        // background is chosen.
        assertEquals(NestedCalloutStyle.Note.spec()!!.accent, visuals.bgToken)
    }

    @Test
    fun highlighterOnATextCalloutFallsBackToTheDefaultInk() {
        val visuals = item(
            callout = NestedCalloutStyle.Note,
            calloutLayout = NestedCalloutLayout.Text,
            borderStyle = NestedBorderStyle.Highlighter
        ).resolveVisuals()

        assertTrue(visuals.isHighlighterFrame)
        assertEquals(NestedColorToken.Yellow, visuals.bgToken)
        assertEquals(1f, visuals.bgAlpha)
    }

    @Test
    fun highlighterIsNotDerivedForOtherStyles() {
        assertFalse(item(borderStyle = NestedBorderStyle.Dashed).resolveVisuals().isHighlighterFrame)
        assertFalse(item().resolveVisuals().isHighlighterFrame)
    }

    @Test
    fun quoteBlockNeverBecomesAHighlighter() {
        val visuals = item(
            block = NestedBlockKind.Quote,
            borderStyle = NestedBorderStyle.Highlighter
        ).resolveVisuals()

        assertEquals(NestedBorderStyle.None, visuals.borderStyle)
        assertFalse(visuals.isHighlighterFrame)
        assertFalse(visuals.usesHighlighterFill)
        assertEquals(NestedColorToken.Default, visuals.bgToken)
    }

    @Test
    fun railCalloutKeepsItsBarInsteadOfHighlighterFill() {
        val visuals = item(
            callout = NestedCalloutStyle.Question,
            borderStyle = NestedBorderStyle.Highlighter
        ).resolveVisuals()

        assertEquals(NestedBorderStyle.Highlighter, visuals.borderStyle)
        assertTrue(visuals.isHighlighterFrame)
        assertFalse(visuals.usesHighlighterFill)
    }

    @Test
    fun nonHighlighterStylesNeverUseHighlighterFill() {
        assertFalse(item(borderStyle = NestedBorderStyle.Dashed).resolveVisuals().usesHighlighterFill)
        assertFalse(item().resolveVisuals().usesHighlighterFill)
    }

    @Test
    fun highlighterPigmentsProduceTheReferencePastelsOverWhite() {
        assertNull(NestedColorToken.Default.highlighterInkHex())
        val expected = mapOf(
            NestedColorToken.Green to "B6F0CE",
            NestedColorToken.Blue to "B7DDF4",
            NestedColorToken.Purple to "DEC7EA",
            NestedColorToken.Orange to "F8C4BB"
        )
        for ((token, hex) in expected) {
            assertEquals(
                hex,
                mixOverWhite(token.highlighterInkHex()!!, EffectiveRowVisuals.HIGHLIGHTER_TINT_FRACTION),
                token.name
            )
        }
    }

    @Test
    fun everyConcreteTokenHasADistinctHighlighterInk() {
        val inks = NestedColorToken.entries
            .filter { it != NestedColorToken.Default }
            .map { it.highlighterInkHex() }
        assertTrue(inks.all { it != null && it.length == 7 && it.startsWith("#") })
        assertEquals(inks.size, inks.toSet().size)
    }

    @Test
    fun paperStylesResolveFillAndStrokeFlagsProperly() {
        val washi = item(borderStyle = NestedBorderStyle.WashiTape).resolveVisuals()
        assertTrue(washi.usesPaperFill)
        assertFalse(washi.usesPaperStroke)
        assertTrue(washi.usesPaperStyle)
        assertEquals(EffectiveRowVisuals.HIGHLIGHTER_DEFAULT_BACKGROUND, washi.bgToken)
        assertEquals(1f, washi.bgAlpha)

        val sketch = item(
            borderStyle = NestedBorderStyle.SketchBox,
            borderColor = NestedColorToken.Blue,
            borderWidth = NestedBorderWidth.Thick
        ).resolveVisuals()
        assertFalse(sketch.usesPaperFill)
        assertTrue(sketch.usesPaperStroke)
        assertTrue(sketch.usesPaperStyle)
        assertEquals(NestedColorToken.Blue, sketch.borderToken)
        assertEquals(NestedBorderWidth.Thick.widthDp(), sketch.borderWidthDp)

        val underline = item(
            borderStyle = NestedBorderStyle.Underline,
            callout = NestedCalloutStyle.Note
        ).resolveVisuals()
        assertFalse(underline.usesPaperFill)
        assertTrue(underline.usesPaperStroke)
        assertEquals(0f, underline.bgAlpha)

        // Rail callouts keep their leading bar and suppress paper card styles.
        val railSketch = item(
            callout = NestedCalloutStyle.Question,
            borderStyle = NestedBorderStyle.SketchBox
        ).resolveVisuals()
        assertFalse(railSketch.usesPaperStyle)
    }

    private fun mixOverWhite(hex: String, fraction: Float): String {
        val channels = hex.removePrefix("#").chunked(2).map { it.toInt(16) }
        return channels.joinToString("") { channel ->
            (255f * (1f - fraction) + channel * fraction)
                .roundToInt()
                .coerceIn(0, 255)
                .toString(16)
                .padStart(2, '0')
                .uppercase()
        }
    }
}
