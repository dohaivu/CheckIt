package com.checkit.domain.nested

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Procedural Bullet Journal geometry for paper-like row styles:
 * - [NestedBorderStyle.Highlighter]: delegates to [NestedHighlighterGeometry].
 * - [NestedBorderStyle.SketchBox]: hand-drawn fineliner box with wobbly pen
 *   edges, overshot corners, and an occasional light second sketch pass.
 * - [NestedBorderStyle.Underline]: hand-drawn pen underline (single organic
 *   stroke, double underline, or gentle wave/squiggle).
 * - [NestedBorderStyle.WashiTape]: translucent masking-tape strip with crisp
 *   horizontal edges and torn/serrated paper short ends.
 *
 * Emits flat [HighlighterPathData] (`FloatArray` + `IntArray` contour offsets)
 * directly with zero per-vertex boxing so both Compose and SwiftUI share the
 * exact same deterministic geometry and caching pipeline.
 */
object NestedPaperGeometry {

    private const val PI_F = PI.toFloat()
    private const val TWO_PI = (PI * 2.0).toFloat()

    private const val SALT_PRIME = -1640531527 // 0x9E3779B9
    private const val INDEX_PRIME = -2048144789 // 0x85EBCA6B
    private const val MIX_A = -2048144789 // 0x85EBCA6B
    private const val MIX_B = -1028477387 // 0xC2B2AE35

    private val EMPTY_PATH_DATA = HighlighterPathData(FloatArray(0), intArrayOf(0))

    /** Stable FNV-1a seed for a node id, shared with [NestedHighlighterGeometry]. */
    fun seedFor(itemId: String): Int = NestedHighlighterGeometry.seedFor(itemId)

    /**
     * Builds flat primitive contours for any procedural paper [style].
     * - Closed fill styles (`Highlighter`, `WashiTape`) emit closed rings (>= 3 pts).
     * - Open stroke styles (`SketchBox`, `Underline`) emit open polylines (>= 2 pts).
     */
    fun pathData(
        style: NestedBorderStyle,
        width: Float,
        height: Float,
        seed: Int
    ): HighlighterPathData {
        if (width < 1f || height < 1f || !width.isFinite() || !height.isFinite()) {
            return EMPTY_PATH_DATA
        }
        return when (style) {
            NestedBorderStyle.Highlighter -> NestedHighlighterGeometry.pathData(width, height, seed)
            NestedBorderStyle.SketchBox -> Builder(width, height, seed).sketchBox()
            NestedBorderStyle.Underline -> Builder(width, height, seed).underline()
            NestedBorderStyle.WashiTape -> Builder(width, height, seed).washiTape()
            else -> EMPTY_PATH_DATA
        }
    }

    private fun unitHash(seed: Int, salt: Int, index: Int): Float {
        var x = seed xor (salt * SALT_PRIME) xor (index * INDEX_PRIME)
        x = x xor (x ushr 16)
        x *= MIX_A
        x = x xor (x ushr 13)
        x *= MIX_B
        x = x xor (x ushr 16)
        return ((x ushr 8) and 0xFFFFFF).toFloat() / 16777216f
    }

    private class PathBuffer(
        private val maxX: Float,
        private val maxY: Float,
        private val minContourPoints: Int,
        private val closeRingDedup: Boolean,
        initialPoints: Int = 64,
        initialContours: Int = 6
    ) {
        private var coords = FloatArray(initialPoints * 2)
        private var pointCount = 0
        private var offsets = IntArray(initialContours + 1)
        private var contourCount = 0
        private var currentStart = 0

        fun beginContour() {
            currentStart = pointCount
            if (contourCount + 1 >= offsets.size) {
                offsets = offsets.copyOf(offsets.size * 2)
            }
            offsets[contourCount] = currentStart
        }

        fun addPoint(rawX: Float, rawY: Float) {
            val x = rawX.coerceIn(0f, maxX)
            val y = rawY.coerceIn(0f, maxY)
            if (pointCount > currentStart) {
                val prevIdx = (pointCount - 1) * 2
                if (abs(coords[prevIdx] - x) < 1e-4f && abs(coords[prevIdx + 1] - y) < 1e-4f) {
                    return
                }
            }
            val writeIdx = pointCount * 2
            if (writeIdx + 2 > coords.size) {
                coords = coords.copyOf(coords.size * 2)
            }
            coords[writeIdx] = x
            coords[writeIdx + 1] = y
            pointCount++
        }

        fun endContour() {
            if (closeRingDedup && pointCount - currentStart > 1) {
                val firstIdx = currentStart * 2
                val lastIdx = (pointCount - 1) * 2
                if (abs(coords[firstIdx] - coords[lastIdx]) < 1e-4f &&
                    abs(coords[firstIdx + 1] - coords[lastIdx + 1]) < 1e-4f
                ) {
                    pointCount--
                }
            }
            if (pointCount - currentStart >= minContourPoints) {
                contourCount++
            } else {
                pointCount = currentStart
            }
        }

        fun toPathData(): HighlighterPathData {
            if (contourCount == 0) return EMPTY_PATH_DATA
            offsets[contourCount] = pointCount
            return HighlighterPathData(
                coordinates = coords.copyOf(pointCount * 2),
                contourOffsets = offsets.copyOf(contourCount + 1)
            )
        }
    }

    private class Builder(val w: Float, val h: Float, val seed: Int) {

        private fun rand(salt: Int, index: Int = 0): Float = unitHash(seed, salt, index)

        private fun range(salt: Int, from: Float, to: Float, index: Int = 0): Float =
            from + (to - from) * rand(salt, index)

        private fun nextInt(salt: Int, bound: Int, index: Int = 0): Int =
            (rand(salt, index) * bound).toInt().coerceIn(0, bound - 1)

        private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

        private fun samples(span: Float, target: Float, minCount: Int, maxCount: Int): Int =
            ceil(span / max(target, 1f)).toInt().coerceIn(minCount, maxCount)

        private fun paperNoise(pos: Float, periodInHeights: Float, salt: Int): Float {
            val scaled = pos / max(h * periodInHeights, 1f)
            val o1 = valueNoise1D(scaled, salt)
            val o2 = valueNoise1D(scaled * 2.17f + 4.9f, salt + 1)
            return o1 * 0.68f + o2 * 0.32f
        }

        private fun valueNoise1D(s: Float, salt: Int): Float {
            val i0 = floor(s).toInt()
            val f = s - i0
            val sf = f * f * (3f - 2f * f)
            val v0 = unitHash(seed, salt, i0) * 2f - 1f
            val v1 = unitHash(seed, salt, i0 + 1) * 2f - 1f
            return v0 + (v1 - v0) * sf
        }

        // ------------------------------------------------------------------ //
        // SketchBox: 4 hand-drawn fineliner edges with subtle wobble,        //
        // overshot corners, and an optional partial 2nd sketch pass.         //
        // ------------------------------------------------------------------ //
        fun sketchBox(): HighlighterPathData {
            val buf = PathBuffer(w, h, minContourPoints = 2, closeRingDedup = false, initialPoints = 72)

            val padX = min(max(h * range(1, 0.08f, 0.13f), 2.5f), w * 0.14f)
            val padY = min(max(h * range(2, 0.09f, 0.14f), 2.5f), h * 0.18f)

            val left = padX
            val right = (w - padX).coerceAtLeast(left + 0.5f)
            val top = padY
            val bottom = (h - padY).coerceAtLeast(top + 0.5f)
            val boxW = (right - left).coerceAtLeast(0.5f)
            val boxH = (bottom - top).coerceAtLeast(0.5f)

            // Small pen overshoots past each corner (bounded inside card bounds).
            val maxOsX = min(padX * 0.80f, h * 0.11f)
            val maxOsY = min(padY * 0.80f, h * 0.11f)
            val osTLx = maxOsX * range(3, 0.25f, 0.95f)
            val osTRx = maxOsX * range(4, 0.25f, 0.95f)
            val osBLx = maxOsX * range(5, 0.25f, 0.95f)
            val osBRx = maxOsX * range(6, 0.25f, 0.95f)
            val osTLy = maxOsY * range(7, 0.25f, 0.95f)
            val osTRy = maxOsY * range(8, 0.25f, 0.95f)
            val osBLy = maxOsY * range(9, 0.25f, 0.95f)
            val osBRy = maxOsY * range(10, 0.25f, 0.95f)

            val hSteps = samples(boxW, h * 0.45f, 4, 22)
            val vSteps = samples(boxH, h * 0.35f, 3, 10)
            val wobbleY = min(h * range(11, 0.010f, 0.020f), padY * 0.45f)
            val wobbleX = min(h * range(12, 0.010f, 0.020f), padX * 0.45f)

            fun emitHorizontalEdge(
                xStart: Float,
                xEnd: Float,
                yBase: Float,
                bowAmp: Float,
                tilt: Float,
                salt: Int
            ) {
                buf.beginContour()
                for (i in 0..hSteps) {
                    val u = i.toFloat() / hSteps
                    val x = lerp(xStart, xEnd, u)
                    val bow = sin(PI_F * u) * bowAmp + tilt * (u - 0.5f)
                    val grain = paperNoise(x, 0.55f, salt) * wobbleY * sin(PI_F * u)
                    buf.addPoint(x, yBase + bow + grain)
                }
                buf.endContour()
            }

            fun emitVerticalEdge(
                xBase: Float,
                yStart: Float,
                yEnd: Float,
                bowAmp: Float,
                tilt: Float,
                salt: Int
            ) {
                buf.beginContour()
                for (i in 0..vSteps) {
                    val u = i.toFloat() / vSteps
                    val y = lerp(yStart, yEnd, u)
                    val bow = sin(PI_F * u) * bowAmp + tilt * (u - 0.5f)
                    val grain = paperNoise(y, 0.45f, salt) * wobbleX * sin(PI_F * u)
                    buf.addPoint(xBase + bow + grain, y)
                }
                buf.endContour()
            }

            // 1. Left edge emitted first so leading vertices stay width-invariant.
            emitVerticalEdge(
                xBase = left,
                yStart = top - osTLy,
                yEnd = bottom + osBLy,
                bowAmp = h * range(13, -0.016f, 0.016f),
                tilt = h * range(14, -0.012f, 0.012f),
                salt = 20
            )
            // 2. Top edge.
            emitHorizontalEdge(
                xStart = left - osTLx,
                xEnd = right + osTRx,
                yBase = top,
                bowAmp = h * range(15, -0.018f, 0.018f),
                tilt = h * range(16, -0.012f, 0.012f),
                salt = 24
            )
            // 3. Right edge.
            emitVerticalEdge(
                xBase = right,
                yStart = top - osTRy,
                yEnd = bottom + osBRy,
                bowAmp = h * range(17, -0.016f, 0.016f),
                tilt = h * range(18, -0.012f, 0.012f),
                salt = 28
            )
            // 4. Bottom edge.
            emitHorizontalEdge(
                xStart = left - osBLx,
                xEnd = right + osBRx,
                yBase = bottom,
                bowAmp = h * range(19, -0.018f, 0.018f),
                tilt = h * range(20, -0.012f, 0.012f),
                salt = 32
            )

            // Optional quick sketchy second pass on ~45% of seeds (1 or 2 edges).
            if (rand(36) < 0.45f && boxW > h * 0.8f) {
                val shift = min(h * range(37, 0.022f, 0.038f), padY * 0.55f)
                val secondTop = rand(38) < 0.55f
                if (secondTop) {
                    emitHorizontalEdge(
                        xStart = left + boxW * range(39, 0.0f, 0.14f),
                        xEnd = right - boxW * range(40, 0.0f, 0.18f),
                        yBase = top + shift,
                        bowAmp = h * range(41, -0.014f, 0.014f),
                        tilt = h * range(42, -0.010f, 0.010f),
                        salt = 44
                    )
                } else {
                    emitHorizontalEdge(
                        xStart = left + boxW * range(39, 0.0f, 0.18f),
                        xEnd = right - boxW * range(40, 0.0f, 0.12f),
                        yBase = bottom - shift,
                        bowAmp = h * range(41, -0.014f, 0.014f),
                        tilt = h * range(42, -0.010f, 0.010f),
                        salt = 48
                    )
                }
            }

            return buf.toPathData()
        }

        // ------------------------------------------------------------------ //
        // Underline: hand-drawn BuJo pen underline (single organic line,     //
        // double underline, or smooth wave/squiggle).                        //
        // ------------------------------------------------------------------ //
        fun underline(): HighlighterPathData {
            val buf = PathBuffer(w, h, minContourPoints = 2, closeRingDedup = false, initialPoints = 48)

            val leftInset = min(h * range(50, 0.14f, 0.28f), w * 0.10f)
            val rightInset = min(h * range(51, 0.12f, 0.26f), w * 0.10f)
            val x0 = leftInset
            val x1 = (w - rightInset).coerceAtLeast(x0 + 0.5f)
            val span = (x1 - x0).coerceAtLeast(0.5f)

            val variantRoll = rand(52)
            val baseY = (h - min(max(h * range(53, 0.09f, 0.14f), 2.0f), h * 0.25f))
                .coerceIn(h * 0.65f, h * 0.94f)

            when {
                // Variant 0 (~45%): Single organic hand-drawn pen line.
                variantRoll < 0.45f -> {
                    val steps = samples(span, h * 0.35f, 4, 24)
                    val bow = h * range(54, -0.024f, 0.024f)
                    val tilt = h * range(55, -0.016f, 0.016f)
                    val grainAmp = h * range(56, 0.006f, 0.013f)
                    val liftFlick = h * range(57, -0.018f, 0.010f)

                    buf.beginContour()
                    for (i in 0..steps) {
                        val u = i.toFloat() / steps
                        val x = lerp(x0, x1, u)
                        val flick = if (u > 0.85f) liftFlick * ((u - 0.85f) / 0.15f) else 0f
                        val y = baseY +
                            sin(PI_F * u) * bow +
                            tilt * u +
                            paperNoise(x, 0.42f, 58) * grainAmp * sin(PI_F * u) +
                            flick
                        buf.addPoint(x, y)
                    }
                    buf.endContour()
                }

                // Variant 1 (~30%): Double hand-drawn pen underline.
                variantRoll < 0.75f -> {
                    val gap = min(max(h * range(60, 0.065f, 0.095f), 2.2f), h * 0.14f)
                    val steps = samples(span, h * 0.38f, 4, 22)
                    val yTop = (baseY - gap * 0.55f).coerceAtLeast(h * 0.62f)
                    val yBot = (yTop + gap).coerceAtMost(h - 1.0f)

                    val bow1 = h * range(61, -0.018f, 0.018f)
                    val tilt1 = h * range(62, -0.012f, 0.012f)
                    buf.beginContour()
                    for (i in 0..steps) {
                        val u = i.toFloat() / steps
                        val x = lerp(x0, x1, u)
                        val y = yTop + sin(PI_F * u) * bow1 + tilt1 * u +
                            paperNoise(x, 0.45f, 63) * h * 0.008f * sin(PI_F * u)
                        buf.addPoint(x, y)
                    }
                    buf.endContour()

                    // Second stroke starts slightly inset and trails off slightly earlier.
                    val x2Start = x0 + min(h * range(65, 0.04f, 0.22f), span * 0.12f)
                    val x2End = (x1 - min(h * range(66, 0.06f, 0.34f), span * 0.18f))
                        .coerceAtLeast(x2Start + 0.5f)
                    val bow2 = h * range(67, -0.018f, 0.018f)
                    val tilt2 = h * range(68, -0.012f, 0.012f)
                    buf.beginContour()
                    for (i in 0..steps) {
                        val u = i.toFloat() / steps
                        val x = lerp(x2Start, x2End, u)
                        val y = yBot + sin(PI_F * u) * bow2 + tilt2 * u +
                            paperNoise(x, 0.45f, 69) * h * 0.008f * sin(PI_F * u)
                        buf.addPoint(x, y)
                    }
                    buf.endContour()
                }

                // Variant 2 (~25%): Gentle hand-drawn wave / squiggle.
                else -> {
                    val wavelength = max(h * range(70, 0.34f, 0.50f), 8f)
                    val amp = min(max(h * range(71, 0.030f, 0.046f), 1.3f), h * 0.07f)
                    val phase = range(72, 0f, TWO_PI)
                    val steps = samples(span, wavelength * 0.14f, 12, 80)
                    val yCenter = (baseY - amp * 0.35f).coerceIn(h * 0.65f, max(h * 0.65f, h - amp - h * 0.04f))

                    buf.beginContour()
                    for (i in 0..steps) {
                        val u = i.toFloat() / steps
                        val x = lerp(x0, x1, u)
                        // Position-keyed wave so widening adds cycles instead of stretching.
                        val wave = sin(((x - x0) / wavelength) * TWO_PI + phase) * amp
                        val env = min(1f, min(u * 10f, (1f - u) * 10f))
                        val drift = paperNoise(x, 0.65f, 73) * (amp * 0.28f)
                        buf.addPoint(x, yCenter + (wave + drift) * env)
                    }
                    buf.endContour()
                }
            }

            return buf.toPathData()
        }

        // ------------------------------------------------------------------ //
        // WashiTape: crisp straight top/bottom masking-tape ribbon with      //
        // irregular torn/serrated paper short ends and optional micro-tilt.  //
        // ------------------------------------------------------------------ //
        fun washiTape(): HighlighterPathData {
            val buf = PathBuffer(w, h, minContourPoints = 3, closeRingDedup = true, initialPoints = 48)

            val marginX = min(h * range(80, 0.02f, 0.05f), w * 0.04f)
            val leftTearZone = min(h * range(81, 0.14f, 0.26f), w * 0.14f)
            val rightTearZone = min(h * range(82, 0.14f, 0.26f), w * 0.14f)

            val topBase = h * range(83, 0.09f, 0.14f)
            val botBase = h - h * range(84, 0.09f, 0.14f)
            // Subtle micro-tilt (at most ±2.2% of h across the full width, 0 at left edge).
            val tilt = h * range(85, -0.020f, 0.020f)

            val leftStart = marginX + leftTearZone
            val rightStart = (w - marginX - rightTearZone).coerceAtLeast(leftStart + 0.5f)
            val topL = topBase.coerceIn(h * 0.04f, h * 0.42f)
            val botL = botBase.coerceIn(h * 0.58f, h * 0.96f)
            val topR = (topBase + tilt).coerceIn(h * 0.04f, h * 0.42f)
            val botR = (botBase + tilt).coerceIn(h * 0.58f, h * 0.96f)

            // Subtle diagonal rip bias on each end.
            val leftSlant = range(86, -0.35f, 0.35f)
            val rightSlant = range(87, -0.35f, 0.35f)

            val leftTeeth = 6 + nextInt(88, 5)  // 6..10 irregular paper teeth
            val rightTeeth = 6 + nextInt(89, 5)

            // Build irregular vertical spacing for torn paper teeth.
            fun toothFractions(count: Int, salt: Int): FloatArray {
                val weights = FloatArray(count) { range(salt, 0.45f, 1.65f, it) }
                var sum = 0f
                for (v in weights) sum += v
                val out = FloatArray(count + 1)
                var acc = 0f
                for (i in 0 until count) {
                    out[i] = acc / sum
                    acc += weights[i]
                }
                out[count] = 1f
                return out
            }

            val leftFracs = toothFractions(leftTeeth, 90)
            val rightFracs = toothFractions(rightTeeth, 92)

            buf.beginContour()

            // 1. Left torn edge (bottom -> top), 100% width-invariant.
            for (i in leftTeeth downTo 0) {
                val f = leftFracs[i]
                val y = lerp(topL, botL, f)
                val slantOffset = leftTearZone * leftSlant * (f - 0.5f)
                val jag = if (i == 0 || i == leftTeeth) {
                    leftTearZone * range(94, 0.15f, 0.55f, i)
                } else {
                    // Alternate peak/valley depths with organic irregularity like torn washi paper.
                    val isPeak = i % 2 == 1
                    val base = if (isPeak) range(94, 0.0f, 0.42f, i) else range(95, 0.45f, 0.98f, i)
                    leftTearZone * base
                }
                val x = (marginX + jag + slantOffset).coerceIn(marginX, leftStart)
                buf.addPoint(x, y)
            }

            // 2. Crisp straight top edge (just 1 subtle midpoint for paper warmth).
            val topMidX = (leftStart + rightStart) * 0.5f
            val topMidY = (topL + topR) * 0.5f + h * range(96, -0.004f, 0.004f)
            buf.addPoint(topMidX, topMidY)

            // 3. Right torn edge (top -> bottom).
            for (i in 0..rightTeeth) {
                val f = rightFracs[i]
                val y = lerp(topR, botR, f)
                val slantOffset = rightTearZone * rightSlant * (f - 0.5f)
                val jag = if (i == 0 || i == rightTeeth) {
                    rightTearZone * range(97, 0.15f, 0.55f, i)
                } else {
                    val isPeak = i % 2 == 1
                    val base = if (isPeak) range(97, 0.0f, 0.42f, i) else range(98, 0.45f, 0.98f, i)
                    rightTearZone * base
                }
                val x = (w - marginX - jag + slantOffset).coerceIn(rightStart, w - marginX)
                buf.addPoint(x, y)
            }

            // 4. Crisp straight bottom edge back to left tear start.
            val botMidX = (leftStart + rightStart) * 0.5f
            val botMidY = (botL + botR) * 0.5f + h * range(99, -0.004f, 0.004f)
            buf.addPoint(botMidX, botMidY)

            buf.endContour()
            return buf.toPathData()
        }
    }
}
