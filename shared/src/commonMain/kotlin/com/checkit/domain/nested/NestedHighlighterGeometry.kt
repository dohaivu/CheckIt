package com.checkit.domain.nested

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** One vertex of a highlighter silhouette, in row-card pixels. */
data class HighlighterPoint(val x: Float, val y: Float)

/** A closed ring of [points]; rings are filled together with the even-odd rule. */
data class HighlighterContour(val points: List<HighlighterPoint>)

/**
 * Filled silhouette for [NestedBorderStyle.Highlighter]: one outer contour plus
 * optional hole contours (dry-brush streaks). Fill with even-odd on every
 * platform so holes cut through without boolean path operations.
 */
data class HighlighterShape(val contours: List<HighlighterContour>)

/**
 * Flat primitive form of a [HighlighterShape], cheap to cross the Swift
 * bridge: Swift receives two primitive arrays instead of an object graph.
 *
 * [coordinates] holds interleaved `x, y` pairs for every point.
 * [contourOffsets] holds one start point index per contour plus a sentinel for
 * the total point count (`size == contourCount + 1`).
 */
class HighlighterPathData(
    val coordinates: FloatArray,
    val contourOffsets: IntArray
)

/**
 * Procedural paint-stroke shapes for highlighter rows. Pure Kotlin so
 * Compose (Android/iOS) and SwiftUI (macOS) fill the exact same outline.
 *
 * The shape is derived from the row size and a stable [seedFor] seed: the same
 * node keeps its silhouette across recompositions, launches and devices, while
 * different nodes get different swatches. Shapes are authored inside the
 * bounds (`0..width`, `0..height`) and never bleed into neighbouring rows.
 *
 * All randomness is stateless (hashed from seed + named salt + sample index),
 * never a sequential stream: resizing changes only tessellation and stretch,
 * not the silhouette's random parameters.
 */
object NestedHighlighterGeometry {

    private const val TWO_PI = (PI * 2.0).toFloat()
    private const val HALF_PI = (PI / 2.0).toFloat()

    private const val SALT_PRIME = -1640531527 // 0x9E3779B9
    private const val INDEX_PRIME = -2048144789 // 0x85EBCA6B
    private const val MIX_A = -2048144789 // 0x85EBCA6B
    private const val MIX_B = -1028477387 // 0xC2B2AE35

    /**
     * Stable 32-bit FNV-1a hash of the item id, mixed once more so nearby ids
     * (for example generated suffixes) pick unrelated swatches. Implemented by
     * hand rather than String.hashCode so JVM and Kotlin/Native agree.
     */
    fun seedFor(itemId: String): Int {
        var hash = -2128831035 // 0x811C9DC5
        for (char in itemId) {
            hash = hash xor char.code
            hash *= 16777619
        }
        hash = hash xor (hash ushr 16)
        hash *= -2048144789 // 0x85EBCA6B
        hash = hash xor (hash ushr 13)
        return hash
    }

    /**
     * Stateless per-sample random in `[0, 1)`, keyed by the seed, a named salt
     * and an optional sample index. Integer mixing wraps consistently on every
     * Kotlin target, so the swatch is bit-identical on Compose and SwiftUI.
     */
    private fun unitHash(seed: Int, salt: Int, index: Int): Float {
        var x = seed xor (salt * SALT_PRIME) xor (index * INDEX_PRIME)
        x = x xor (x ushr 16)
        x *= MIX_A
        x = x xor (x ushr 13)
        x *= MIX_B
        x = x xor (x ushr 16)
        return ((x ushr 8) and 0xFFFFFF).toFloat() / 16777216f
    }

    /** Xorshift32 first draw; kept so existing ids keep their archetype. */
    private fun familyFor(seed: Int): Int {
        var x = seed xor 0x5F3759DF
        if (x == 0) x = 0x6D2B79F5
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        return (((x ushr 8) and 0xFFFFFF).toFloat() / 16777216f * 4f)
            .toInt()
            .coerceIn(0, 3)
    }

    /** Builds the swatch for a card of [width] x [height] pixels. */
    fun shape(width: Float, height: Float, seed: Int): HighlighterShape {
        if (width < 1f || height < 1f) return HighlighterShape(emptyList())
        val builder = Builder(width, height, seed)
        val contours = when (familyFor(seed)) {
            0 -> builder.blob()
            1 -> builder.chipped()
            2 -> builder.rake()
            else -> builder.torn()
        }
        return HighlighterShape(contours.filter { it.points.size >= 3 })
    }

    /**
     * Flat primitive form of [shape] for SwiftUI. The macOS renderer builds a
     * `Path` from these arrays, avoiding per-point and per-contour Kotlin
     * wrappers across the Objective-C bridge.
     */
    fun pathData(width: Float, height: Float, seed: Int): HighlighterPathData {
        val contours = shape(width, height, seed).contours
        var pointCount = 0
        for (contour in contours) pointCount += contour.points.size
        val coordinates = FloatArray(pointCount * 2)
        val offsets = IntArray(contours.size + 1)
        var pointIndex = 0
        for ((contourIndex, contour) in contours.withIndex()) {
            offsets[contourIndex] = pointIndex
            for (point in contour.points) {
                coordinates[pointIndex * 2] = point.x
                coordinates[pointIndex * 2 + 1] = point.y
                pointIndex++
            }
        }
        offsets[contours.size] = pointIndex
        return HighlighterPathData(coordinates, offsets)
    }

    private class Builder(val w: Float, val h: Float, val seed: Int) {

        private fun rand(salt: Int, index: Int = 0): Float = unitHash(seed, salt, index)

        private fun range(salt: Int, from: Float, to: Float, index: Int = 0): Float =
            from + (to - from) * rand(salt, index)

        private fun nextInt(salt: Int, bound: Int, index: Int = 0): Int =
            (rand(salt, index) * bound).toInt().coerceIn(0, bound - 1)

        private fun p(x: Float, y: Float): HighlighterPoint = HighlighterPoint(
            x = x.coerceIn(0f, w),
            y = y.coerceIn(0f, h)
        )

        private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

        private fun samples(span: Float, target: Float, min: Int, max: Int): Int =
            ceil(span / target).toInt().coerceIn(min, max)

        /** Smooth, low-frequency edge wave; never per-pixel noise. */
        private fun wave(x: Float, origin: Float, span: Float, phase: Float, cycles: Float, amp: Float, slope: Float): Float {
            val t = ((x - origin) / span).coerceIn(0f, 1f)
            return sin(t * TWO_PI * cycles + phase) * amp +
                sin(t * TWO_PI * cycles * 2.4f + phase * 1.7f) * amp * 0.35f +
                slope * (t - 0.5f)
        }

        /**
         * A closed tapered streak: zero thickness at both ends, widest in the
         * middle. Returned as a hole contour (filled even-odd).
         */
        private fun slit(x0: Float, x1: Float, y: Float, thickness: Float, bow: Float = 0f): HighlighterContour? {
            val start = min(x0, x1).coerceIn(0.5f, w - 0.5f)
            val end = max(x0, x1).coerceIn(0.5f, w - 0.5f)
            if (end - start < max(h * 0.12f, thickness * 1.5f)) return null
            val steps = 4
            val points = mutableListOf<HighlighterPoint>()
            for (i in 0..steps) {
                val t = i.toFloat() / steps
                val env = sin(PI.toFloat() * t)
                val x = lerp(start, end, t)
                val yc = y + bow * (t - 0.5f)
                points += p(x, yc - thickness * 0.5f * env)
            }
            for (i in steps - 1 downTo 1) {
                val t = i.toFloat() / steps
                val env = sin(PI.toFloat() * t)
                val x = lerp(start, end, t)
                val yc = y + bow * (t - 0.5f)
                points += p(x, yc + thickness * 0.5f * env)
            }
            return HighlighterContour(points)
        }

        /**
         * Adds `count` wobbly slits inside the vertical band `bandTop..bandBottom`,
         * clustered toward the trailing part of `rangeStart..rangeEnd`.
         */
        private fun addSlits(
            out: MutableList<HighlighterContour>,
            rangeStart: Float,
            rangeEnd: Float,
            bandTop: Float,
            bandBottom: Float,
            count: Int,
            salt: Int,
            startMin: Float = 0.30f,
            startMax: Float = 0.68f,
            lengthMin: Float = 0.22f,
            lengthMax: Float = 0.55f,
            thicknessMin: Float = 0.028f,
            thicknessMax: Float = 0.060f
        ) {
            if (rangeEnd - rangeStart < h * 0.45f) return
            repeat(count) { i ->
                val startFrac = range(salt, startMin, startMax, i)
                val lengthFrac = range(salt + 1, lengthMin, lengthMax, i)
                val x0 = lerp(rangeStart, rangeEnd, startFrac)
                val x1 = min(rangeEnd, x0 + (rangeEnd - rangeStart) * lengthFrac)
                val y = lerp(bandTop, bandBottom, range(salt + 2, 0.22f, 0.78f, i))
                val thickness = h * range(salt + 3, thicknessMin, thicknessMax, i)
                val bow = h * range(salt + 4, -0.025f, 0.025f, i)
                slit(x0, x1, y, thickness, bow)?.let(out::add)
            }
        }

        /** Zero at both ends of a cap quarter; gives the cap an organic lobe. */
        private fun capWobble(a: Float, phase: Float, amp: Float): Float =
            sin(a * 2f) * sin(a * 4f + phase) * amp

        // ------------------------------------------------------------------ //
        // Blob: rounded, generous caps and a couple of internal dry streaks.  //
        // Reads like the mint swatch.                                        //
        // ------------------------------------------------------------------ //
        fun blob(): List<HighlighterContour> {
            val topBase = h * range(1, 0.13f, 0.19f)
            val bottomBase = h * range(2, 0.14f, 0.20f)
            val leftCap = min(h * range(3, 0.40f, 0.56f), w * 0.42f)
            val rightCap = min(h * range(4, 0.32f, 0.52f), w * 0.42f)
            val bodyStart = leftCap
            val bodyEnd = w - rightCap
            val span = (bodyEnd - bodyStart).coerceAtLeast(1f)
            val ampTop = h * range(5, 0.022f, 0.038f)
            val ampBottom = h * range(6, 0.022f, 0.038f)
            val topPhase = range(7, 0f, TWO_PI)
            val bottomPhase = range(8, 0f, TWO_PI)
            val topCycles = range(9, 0.50f, 1.15f)
            val bottomCycles = range(10, 0.50f, 1.15f)
            val topSlope = h * range(11, -0.040f, 0.040f)
            val bottomSlope = h * range(12, -0.040f, 0.040f)
            // Caps stay anchored at the join points; the wobble only swells or
            // pinches the rounded ends, giving each swatch its own lobe.
            val leftCapAmp = h * range(14, 0.012f, 0.045f)
            val leftCapPhase = range(15, 0f, TWO_PI)
            val rightCapAmp = h * range(16, 0.010f, 0.038f)
            val rightCapPhase = range(17, 0f, TWO_PI)

            fun topAt(x: Float): Float =
                topBase + wave(x, bodyStart, span, topPhase, topCycles, ampTop, topSlope)

            fun bottomAt(x: Float): Float =
                h - bottomBase + wave(x, bodyStart, span, bottomPhase, bottomCycles, ampBottom, bottomSlope)

            val topJoinL = topAt(bodyStart)
            val bottomJoinL = bottomAt(bodyStart)
            val cyL = (topJoinL + bottomJoinL) / 2f
            val ryL = max((bottomJoinL - topJoinL) / 2f, 1f)

            val topJoinR = topAt(bodyEnd)
            val bottomJoinR = bottomAt(bodyEnd)
            val cyR = (topJoinR + bottomJoinR) / 2f
            val ryR = max((bottomJoinR - topJoinR) / 2f, 1f)

            val capSteps = 8
            val edgeSteps = samples(span, h * 0.28f, 5, 28)
            val points = mutableListOf<HighlighterPoint>()

            // Left cap: tip -> top join.
            for (i in 0..capSteps) {
                val a = HALF_PI * i / capSteps
                points += p(
                    leftCap * (1f - cos(a)) + capWobble(a, leftCapPhase, leftCapAmp),
                    cyL - ryL * sin(a)
                )
            }
            // Top edge.
            for (i in 0..edgeSteps) {
                val x = lerp(bodyStart, bodyEnd, i.toFloat() / edgeSteps)
                points += p(x, topAt(x))
            }
            // Right cap top: top join -> tip.
            for (i in 1..capSteps) {
                val a = HALF_PI * i / capSteps
                points += p(
                    w - rightCap + rightCap * sin(a) + capWobble(a, rightCapPhase, rightCapAmp),
                    cyR - ryR * cos(a)
                )
            }
            // Right cap bottom: tip -> bottom join.
            for (i in 1..capSteps) {
                val a = HALF_PI * i / capSteps
                points += p(
                    w - rightCap + rightCap * cos(a) + capWobble(a, rightCapPhase + PI.toFloat(), rightCapAmp),
                    cyR + ryR * sin(a)
                )
            }
            // Bottom edge right -> left.
            for (i in 1..edgeSteps) {
                val x = lerp(bodyEnd, bodyStart, i.toFloat() / edgeSteps)
                points += p(x, bottomAt(x))
            }
            // Left cap bottom: bottom join -> tip (tip closes the ring).
            for (i in 1 until capSteps) {
                val a = HALF_PI * (1f - i.toFloat() / capSteps)
                points += p(
                    leftCap * (1f - cos(a)) + capWobble(a, leftCapPhase, leftCapAmp),
                    cyL + ryL * sin(a)
                )
            }

            val holes = mutableListOf<HighlighterContour>()
            // Long dry-brush breaks ride the lower trailing half; a single thin
            // streak higher up keeps the body from reading as a flat block.
            addSlits(
                holes,
                rangeStart = bodyStart + span * 0.36f,
                rangeEnd = bodyEnd - span * 0.01f,
                bandTop = h * 0.46f,
                bandBottom = h - bottomBase - h * 0.14f,
                count = 2 + nextInt(13, 2),
                salt = 100,
                startMin = 0.22f,
                startMax = 0.58f,
                lengthMin = 0.26f,
                lengthMax = 0.58f,
                thicknessMin = 0.034f,
                thicknessMax = 0.072f
            )
            addSlits(
                holes,
                rangeStart = bodyStart + span * 0.44f,
                rangeEnd = bodyEnd - span * 0.02f,
                bandTop = topBase + h * 0.14f,
                bandBottom = topBase + h * 0.32f,
                count = 1,
                salt = 105,
                startMin = 0.18f,
                startMax = 0.56f,
                lengthMin = 0.22f,
                lengthMax = 0.48f,
                thicknessMin = 0.024f,
                thicknessMax = 0.046f
            )
            return listOf(HighlighterContour(points)) + holes
        }

        // ------------------------------------------------------------------ //
        // Chipped: blocky bar with stepped, chipped ends.                    //
        // Reads like the blue swatch.                                        //
        // ------------------------------------------------------------------ //
        fun chipped(): List<HighlighterContour> {
            val topBase = h * range(21, 0.14f, 0.19f)
            val bottomBase = h * range(22, 0.15f, 0.21f)
            val tiltTop = h * range(23, -0.020f, 0.020f)
            val tiltBottom = h * range(24, -0.020f, 0.020f)
            val amp = h * 0.015f
            val topPhase = range(25, 0f, TWO_PI)
            val bottomPhase = range(26, 0f, TWO_PI)

            fun topAt(x: Float): Float {
                val t = (x / w).coerceIn(0f, 1f)
                return topBase + tiltTop * (t - 0.5f) + sin(t * TWO_PI * 1.2f + topPhase) * amp
            }

            fun bottomAt(x: Float): Float {
                val t = (x / w).coerceIn(0f, 1f)
                return h - bottomBase + tiltBottom * (t - 0.5f) + sin(t * TWO_PI * 1.05f + bottomPhase) * amp
            }

            // Uneven horizontal bands read as brush teeth: shallow bands sit
            // near the cap, deep bands carve a chipped bite out of the bar.
            val bands = 4 + nextInt(27, 3)
            val maxInset = min(h * range(35, 0.20f, 0.27f), w * 0.18f)
            val leftBase = min(h * range(36, 0.022f, 0.050f), w * 0.035f)
            val rightBase = min(h * range(37, 0.022f, 0.055f), w * 0.035f)

            fun bandFractions(salt: Int): List<Float> {
                val weights = List(bands) { range(salt, 0.68f, 1.36f, it) }
                val total = weights.sum()
                val out = mutableListOf(0f)
                var acc = 0f
                for (weight in weights) {
                    acc += weight / total
                    out += acc
                }
                out[out.lastIndex] = 1f
                return out
            }

            val leftFractions = bandFractions(38)
            val rightFractions = bandFractions(39)
            val leftDepths = List(bands) { j ->
                val deep = j % 2 == 1
                if (deep) {
                    range(40, maxInset * 0.52f, maxInset, j)
                } else {
                    range(41, 0f, maxInset * 0.16f, j)
                }
            }
            val rightDepths = MutableList(bands) { j ->
                val deep = j % 2 == 0
                if (deep) {
                    range(42, maxInset * 0.48f, maxInset, j)
                } else {
                    range(43, 0f, maxInset * 0.16f, j)
                }
            }
            // Most swatches trail off in a thin bottom-right brush tail.
            if (bands >= 3 && rand(44) < 0.82f) {
                rightDepths[bands - 1] = range(45, 0f, maxInset * 0.06f, 0)
                if (rightDepths[bands - 2] < maxInset * 0.55f) {
                    rightDepths[bands - 2] = range(46, maxInset * 0.62f, maxInset * 0.96f, 0)
                }
            }

            val leftXs = List(bands) { leftBase + leftDepths[it] }
            val rightXs = List(bands) { w - rightBase - rightDepths[it] }

            fun stairs(
                xs: List<Float>,
                fractions: List<Float>,
                topY: Float,
                bottomY: Float
            ): List<HighlighterPoint> {
                val out = mutableListOf<HighlighterPoint>()
                for (j in 0 until bands) {
                    val y0 = lerp(topY, bottomY, fractions[j])
                    val y1 = lerp(topY, bottomY, fractions[j + 1])
                    val x = xs[j]
                    out += p(x, y0)
                    if (y1 > y0 + 0.01f) out += p(x, y1)
                }
                return out
            }

            val topLeftX = leftXs.first()
            val topRightX = rightXs.first()
            val bottomLeftX = leftXs.last()
            val bottomRightX = rightXs.last()
            val leftPath = stairs(leftXs, leftFractions, topAt(topLeftX), bottomAt(bottomLeftX))
            val rightPath = stairs(rightXs, rightFractions, topAt(topRightX), bottomAt(bottomRightX))

            val points = mutableListOf<HighlighterPoint>()
            points += p(topLeftX, topAt(topLeftX))
            val topSteps = samples(topRightX - topLeftX, h * 0.55f, 3, 22)
            for (i in 1..topSteps) {
                val t = i.toFloat() / topSteps
                val x = lerp(topLeftX, topRightX, t)
                val jitter = range(32, -1f, 1f, i) * h * 0.009f * sin(PI.toFloat() * t)
                points += p(x, topAt(x) + jitter)
            }
            // Right staircase, top -> bottom (top corner already drawn).
            for (i in 1 until rightPath.size) points += rightPath[i]
            val bottomSteps = samples(bottomRightX - bottomLeftX, h * 0.55f, 3, 22)
            for (i in 1 until bottomSteps) {
                val t = i.toFloat() / bottomSteps
                val x = lerp(bottomRightX, bottomLeftX, t)
                val jitter = range(33, -1f, 1f, i) * h * 0.009f * sin(PI.toFloat() * t)
                points += p(x, bottomAt(x) + jitter)
            }
            // Left staircase, bottom -> top, closing before the starting corner.
            for (i in leftPath.size - 1 downTo 1) points += leftPath[i]

            val holes = mutableListOf<HighlighterContour>()
            val innerStart = leftBase + maxInset + h * 0.05f
            val innerEnd = w - rightBase - maxInset - h * 0.05f
            addSlits(
                holes,
                rangeStart = innerStart,
                rangeEnd = innerEnd,
                bandTop = topBase + h * 0.15f,
                bandBottom = h - bottomBase - h * 0.15f,
                count = 1 + nextInt(34, 2),
                salt = 120,
                startMin = 0.28f,
                startMax = 0.70f,
                lengthMin = 0.20f,
                lengthMax = 0.46f,
                thicknessMin = 0.030f,
                thicknessMax = 0.062f
            )
            return listOf(HighlighterContour(points)) + holes
        }

        // ------------------------------------------------------------------ //
        // Rake: rounded body whose trailing end fans out into bristle bands. //
        // Reads like the purple swatch.                                      //
        // ------------------------------------------------------------------ //
        fun rake(): List<HighlighterContour> {
            val topBase = h * range(41, 0.12f, 0.18f)
            val bottomBase = h * range(42, 0.13f, 0.19f)
            val leftCap = min(h * range(43, 0.26f, 0.38f), w * 0.14f)
            val bodyEnd = (w * range(44, 0.70f, 0.81f)).coerceIn(
                min(w * 0.9f, leftCap + w * 0.25f),
                max(w * 0.5f, w - min(h * 1.15f, w * 0.33f))
            )
            val span = (bodyEnd - leftCap).coerceAtLeast(1f)
            val amp = h * range(45, 0.018f, 0.030f)
            val topPhase = range(46, 0f, TWO_PI)
            val bottomPhase = range(47, 0f, TWO_PI)
            val topCycles = range(48, 0.5f, 1.2f)
            val bottomCycles = range(49, 0.5f, 1.2f)
            val topSlope = h * range(50, -0.03f, 0.03f)
            val bottomSlope = h * range(51, -0.03f, 0.03f)
            val leftCapAmp = h * range(59, 0.012f, 0.040f)
            val leftCapPhase = range(60, 0f, TWO_PI)
            // The brush lands at a slight diagonal: the lower-left join sits
            // inward, tapering the start of the stroke.
            val leftSkew = min(h * range(61, 0f, 0.24f), span * 0.25f)
            val leftBottomX = leftCap + leftSkew

            fun topAt(x: Float): Float =
                topBase + wave(x.coerceAtMost(bodyEnd), leftCap, span, topPhase, topCycles, amp, topSlope)

            fun bottomAt(x: Float): Float =
                h - bottomBase + wave(x.coerceAtMost(bodyEnd), leftCap, span, bottomPhase, bottomCycles, amp, bottomSlope)

            val topJoinL = topAt(leftCap)
            val bottomJoinL = bottomAt(leftBottomX)
            val cyL = (topJoinL + bottomJoinL) / 2f
            val ryL = max((bottomJoinL - topJoinL) / 2f, 1f)

            val rightTop = topAt(bodyEnd)
            val rightBottom = bottomAt(bodyEnd)
            val rightH = (rightBottom - rightTop).coerceAtLeast(2f)

            // More, thinner bristles with varied weight and length read as a
            // dry-brush fan instead of a regular comb.
            val stripeCount = 5 + nextInt(52, 3)
            val stripeWeights = List(stripeCount) { range(58, 0.45f, 1.35f, it) }
            val gapWeights = List(stripeCount - 1) { range(53, 0.22f, 0.48f, it) }
            val totalWeight = stripeWeights.sum() + gapWeights.sum()

            // Alternate ink stripes and gaps; fractions run from top to bottom.
            data class Band(val topFrac: Float, val bottomFrac: Float)
            val bands = mutableListOf<Band>()
            var cursor = 0f
            for (i in 0 until stripeCount) {
                val top = cursor
                cursor += stripeWeights[i] / totalWeight
                bands += Band(top, cursor)
                if (i < gapWeights.size) cursor += gapWeights[i] / totalWeight
            }

            val maxReach = max(w - bodyEnd, 0f)
            val valleyFloor = max(
                leftCap + h * 0.25f,
                bodyEnd - min(w * 0.16f, h * 0.42f)
            )
            val valleyXs = List(stripeCount - 1) {
                range(54, valleyFloor, max(valleyFloor + 0.5f, bodyEnd - h * 0.015f), it)
            }.sorted().map { it.coerceIn(leftCap + 1f, (bodyEnd - 0.5f).coerceAtLeast(leftCap + 1f)) }

            val capSteps = 7
            val edgeSteps = samples(span, h * 0.30f, 4, 22)
            val points = mutableListOf<HighlighterPoint>()

            // Left cap: tip -> top join.
            for (i in 0..capSteps) {
                val a = HALF_PI * i / capSteps
                points += p(
                    leftCap * (1f - cos(a)) + capWobble(a, leftCapPhase, leftCapAmp),
                    cyL - ryL * sin(a)
                )
            }
            // Main top edge up to the comb.
            for (i in 0..edgeSteps) {
                val x = lerp(leftCap, bodyEnd, i.toFloat() / edgeSteps)
                points += p(x, topAt(x))
            }

            // Bristle stripes, top to bottom. Each stripe tapers to a wispy tip.
            for (i in 0 until stripeCount) {
                val band = bands[i]
                val yCenter = rightTop + rightH * (band.topFrac + band.bottomFrac) * 0.5f
                val half = (rightH * (band.bottomFrac - band.topFrac) * 0.5f).coerceAtLeast(0.75f)
                val startX = if (i == 0) bodyEnd else valleyXs[i - 1]
                val bottomBackX = if (i == stripeCount - 1) bodyEnd else valleyXs[i]
                val reach = maxReach * range(55, 0.16f, 0.97f, i)
                val tipX = (bodyEnd + reach).coerceAtMost(w - 0.5f).coerceAtLeast(startX + 1f)
                val tipSpan = (tipX - bodyEnd).coerceAtLeast(0.5f)
                val wavePhase = range(56, 0f, TWO_PI, i)
                val waveAmp = h * range(57, 0.004f, 0.012f, i)

                fun centerAt(x: Float): Float {
                    val u = ((x - bodyEnd) / tipSpan).coerceIn(0f, 1f)
                    return yCenter + sin(u * PI.toFloat() * 1.4f + wavePhase) * waveAmp
                }

                fun halfAt(x: Float): Float {
                    if (x <= bodyEnd) return half
                    val u = ((x - bodyEnd) / tipSpan).coerceIn(0f, 1f)
                    val taper = 1f - u * u
                    return half * taper * (1f - u * 0.35f)
                }

                // Top boundary: start -> tip.
                val boundaryXs = mutableListOf<Float>()
                if (startX < bodyEnd) {
                    boundaryXs += startX
                    boundaryXs += lerp(startX, bodyEnd, 0.5f)
                }
                boundaryXs += bodyEnd
                for (k in 1..4) {
                    val u = k / 4f
                    boundaryXs += bodyEnd + (tipX - bodyEnd) * (1f - (1f - u) * (1f - u))
                }
                // The last sample is the tip itself (half == 0), shared by both boundaries.
                for ((idx, x) in boundaryXs.withIndex()) {
                    if (i == 0 && idx == 0) continue // continuation of the main top edge
                    points += p(x, centerAt(x) - halfAt(x))
                }

                // Bottom boundary: tip -> bottomBackX (tip skipped, already added).
                // Middle stripes return into the valley that starts the next notch.
                val bottomXs = mutableListOf<Float>()
                for (k in 3 downTo 1) {
                    val u = k / 4f
                    bottomXs += bodyEnd + (tipX - bodyEnd) * (1f - (1f - u) * (1f - u))
                }
                bottomXs += bodyEnd
                if (bottomBackX < bodyEnd) {
                    bottomXs += lerp(bodyEnd, bottomBackX, 0.5f)
                    bottomXs += bottomBackX
                }
                for (x in bottomXs) {
                    points += p(x, centerAt(x) + halfAt(x))
                }
            }

            // Main bottom edge from the comb back to the left cap.
            for (i in 1..edgeSteps) {
                val x = lerp(bodyEnd, leftBottomX, i.toFloat() / edgeSteps)
                points += p(x, bottomAt(x))
            }
            // Left cap bottom: near bottom join -> close at tip.
            for (i in 1 until capSteps) {
                val a = HALF_PI * (1f - i.toFloat() / capSteps)
                points += p(
                    leftBottomX * (1f - cos(a)) + capWobble(a, leftCapPhase, leftCapAmp),
                    cyL + ryL * sin(a)
                )
            }

            val holes = mutableListOf<HighlighterContour>()
            val bodyInnerStart = leftCap + span * 0.10f
            val bodyInnerEnd = valleyFloor - h * 0.04f
            addSlits(
                holes,
                rangeStart = bodyInnerStart,
                rangeEnd = bodyInnerEnd,
                bandTop = topBase + h * 0.18f,
                bandBottom = h - bottomBase - h * 0.18f,
                count = 1 + nextInt(146, 2),
                salt = 140,
                startMin = 0.25f,
                startMax = 0.65f,
                lengthMin = 0.20f,
                lengthMax = 0.50f,
                thicknessMin = 0.028f,
                thicknessMax = 0.058f
            )
            addSlits(
                holes,
                rangeStart = leftCap + span * 0.09f,
                rangeEnd = min(bodyInnerEnd, leftCap + span * 0.58f),
                bandTop = topBase + h * 0.10f,
                bandBottom = topBase + h * 0.32f,
                count = 1,
                salt = 148,
                startMin = 0.12f,
                startMax = 0.50f,
                lengthMin = 0.22f,
                lengthMax = 0.45f,
                thicknessMin = 0.024f,
                thicknessMax = 0.045f
            )
            return listOf(HighlighterContour(points)) + holes
        }

        // ------------------------------------------------------------------ //
        // Torn: rough-edged rectangle with fine fibres and a slight tilt.    //
        // Reads like the peach swatch.                                       //
        // ------------------------------------------------------------------ //
        fun torn(): List<HighlighterContour> {
            val topBase = h * range(61, 0.11f, 0.16f)
            val bottomBase = h * range(62, 0.12f, 0.18f)
            val topTilt = h * range(63, -0.032f, 0.032f)
            val bottomTilt = h * range(64, -0.028f, 0.028f)
            val sideMargin = min(h * range(65, 0.035f, 0.075f), w * 0.10f)
            val topSlant = h * range(66, -0.060f, 0.060f)
            val bottomSlant = h * range(67, -0.060f, 0.060f)
            val topWaveAmp = h * range(91, 0.006f, 0.014f)
            val bottomWaveAmp = h * range(92, 0.006f, 0.014f)
            val topWavePhase = range(93, 0f, TWO_PI)
            val bottomWavePhase = range(94, 0f, TWO_PI)
            val topCycles = range(95, 0.60f, 1.40f)
            val bottomCycles = range(96, 0.60f, 1.40f)

            fun topAt(x: Float): Float {
                val t = (x / w).coerceIn(0f, 1f)
                return topBase + topTilt * (t - 0.5f) +
                    sin(t * TWO_PI * topCycles + topWavePhase) * topWaveAmp
            }

            fun bottomAt(x: Float): Float {
                val t = (x / w).coerceIn(0f, 1f)
                return h - bottomBase + bottomTilt * (t - 0.5f) +
                    sin(t * TWO_PI * bottomCycles + bottomWavePhase) * bottomWaveAmp
            }

            val leftTopX = sideMargin + topSlant * 0.5f
            val leftBottomX = sideMargin - topSlant * 0.5f
            val rightTopX = w - sideMargin - bottomSlant * 0.5f
            val rightBottomX = w - sideMargin + bottomSlant * 0.5f

            val roughTop = h * range(68, 0.006f, 0.013f)
            val roughBottom = h * range(69, 0.009f, 0.018f)
            val points = mutableListOf<HighlighterPoint>()

            // Top edge: subtle wave plus fine jitter, with sparse torn tufts
            // and small bites rather than uniform sawtooth.
            val topSteps = samples(w, h * 0.11f, 10, 44)
            for (i in 0..topSteps) {
                val t = i.toFloat() / topSteps
                val x = lerp(leftTopX, rightTopX, t)
                var y = topAt(x) + range(70, -roughTop, roughTop, i)
                if (i in 1 until topSteps) {
                    val roll = rand(97, i)
                    if (roll < 0.10f) {
                        y -= range(98, h * 0.024f, h * 0.052f, i)
                    } else if (roll > 0.93f) {
                        y += range(99, h * 0.010f, h * 0.022f, i)
                    }
                }
                points += p(x, y)
            }

            // Right edge, top -> bottom, with a possible thin strand.
            val rightSteps = 3 + nextInt(73, 4)
            for (i in 1 until rightSteps) {
                val t = i.toFloat() / rightSteps
                val x = lerp(rightTopX, rightBottomX, t) + range(74, -h * 0.015f, h * 0.018f, i)
                val y = lerp(topAt(rightTopX), bottomAt(rightBottomX), t)
                if (i == rightSteps / 2 && rand(75, i) < 0.55f) {
                    val strandY = y + range(76, -h * 0.025f, h * 0.025f, i)
                    val strandX = min(w - 0.5f, x + range(77, h * 0.03f, h * 0.065f, i))
                    points += p(x, strandY - h * 0.006f)
                    points += p(strandX, strandY)
                    points += p(x, strandY + h * 0.006f)
                } else {
                    points += p(x, y)
                }
            }

            // Bottom edge, right -> left, with occasional dangling fibres.
            val bottomSteps = samples(w, h * 0.11f, 10, 44)
            for (i in 0..bottomSteps) {
                val t = i.toFloat() / bottomSteps
                val x = lerp(rightBottomX, leftBottomX, t)
                var y = bottomAt(x) + range(78, -roughBottom, roughBottom, i)
                if (i in 1 until bottomSteps) {
                    val roll = rand(100, i)
                    if (roll < 0.11f) {
                        y += range(101, h * 0.026f, h * 0.055f, i)
                    } else if (roll > 0.92f) {
                        y -= range(102, h * 0.010f, h * 0.024f, i)
                    }
                }
                points += p(x, y)
            }

            // Left edge, bottom -> top, with a possible thin strand.
            val leftSteps = 3 + nextInt(81, 4)
            for (i in 1 until leftSteps) {
                val t = i.toFloat() / leftSteps
                val x = lerp(leftBottomX, leftTopX, t) + range(82, -h * 0.015f, h * 0.015f, i)
                val y = lerp(bottomAt(leftBottomX), topAt(leftTopX), t)
                if (i == leftSteps / 2 && rand(83, i) < 0.55f) {
                    val strandY = y + range(84, -h * 0.025f, h * 0.025f, i)
                    val strandX = max(0.5f, x - range(85, h * 0.03f, h * 0.065f, i))
                    points += p(x, strandY + h * 0.006f)
                    points += p(strandX, strandY)
                    points += p(x, strandY - h * 0.006f)
                } else {
                    points += p(x, y)
                }
            }

            val holes = mutableListOf<HighlighterContour>()
            // A couple of tiny specks near the bottom edge, like skipped paint.
            val innerStart = max(leftTopX, leftBottomX) + h * 0.22f
            val innerEnd = w - max(sideMargin, 0f) - h * 0.22f
            if (innerEnd - innerStart > h * 0.5f) {
                val speckCount = 1 + nextInt(86, 2)
                repeat(speckCount) { i ->
                    val x = lerp(innerStart, innerEnd, range(87, 0.15f, 0.85f, i))
                    val y = h - bottomBase - h * range(88, 0.08f, 0.16f, i)
                    val halfW = h * range(89, 0.032f, 0.075f, i)
                    val halfH = h * range(90, 0.010f, 0.022f, i)
                    val cx = x.coerceIn(halfW + 0.5f, max(halfW + 0.5f, w - halfW - 0.5f))
                    holes += HighlighterContour(
                        listOf(
                            p(cx - halfW, y),
                            p(cx, y - halfH),
                            p(cx + halfW, y),
                            p(cx, y + halfH)
                        )
                    )
                }
            }
            return listOf(HighlighterContour(points)) + holes
        }
    }
}
