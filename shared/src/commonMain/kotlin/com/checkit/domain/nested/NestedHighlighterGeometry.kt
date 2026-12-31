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
 * Procedural paint-stroke shapes for highlighter rows. Pure Kotlin so
 * Compose (Android/iOS) and SwiftUI (macOS) fill the exact same outline.
 *
 * The shape is derived from the row size and a stable [seedFor] seed: the same
 * node keeps its silhouette across recompositions, launches and devices, while
 * different nodes get different swatches. Shapes are authored inside the
 * bounds (`0..width`, `0..height`) and never bleed into neighbouring rows.
 */
object NestedHighlighterGeometry {

    private const val TWO_PI = (PI * 2.0).toFloat()
    private const val HALF_PI = (PI / 2.0).toFloat()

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

    /** Builds the swatch for a card of [width] x [height] pixels. */
    fun shape(width: Float, height: Float, seed: Int): HighlighterShape {
        if (width < 1f || height < 1f) return HighlighterShape(emptyList())
        val rng = Rng(seed xor 0x5F3759DF)
        val family = rng.nextInt(4)
        val builder = Builder(width, height, rng)
        val contours = when (family) {
            0 -> builder.blob()
            1 -> builder.chipped()
            2 -> builder.rake()
            else -> builder.torn()
        }
        return HighlighterShape(contours.filter { it.points.size >= 3 })
    }

    /** Xorshift32: identical sequence on every Kotlin target for a given seed. */
    private class Rng(seed: Int) {
        private var state: Int = if (seed == 0) 0x6D2B79F5 else seed

        fun nextFloat(): Float {
            var x = state
            x = x xor (x shl 13)
            x = x xor (x ushr 17)
            x = x xor (x shl 5)
            state = x
            return ((x ushr 8) and 0xFFFFFF).toFloat() / 16777216f
        }

        fun range(from: Float, to: Float): Float = from + (to - from) * nextFloat()

        fun nextInt(bound: Int): Int = (nextFloat() * bound).toInt().coerceIn(0, bound - 1)
    }

    private class Builder(val w: Float, val h: Float, val rng: Rng) {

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
            count: Int
        ) {
            if (rangeEnd - rangeStart < h * 0.45f) return
            repeat(count) {
                val startFrac = rng.range(0.30f, 0.68f)
                val lengthFrac = rng.range(0.22f, 0.55f)
                val x0 = lerp(rangeStart, rangeEnd, startFrac)
                val x1 = min(rangeEnd, x0 + (rangeEnd - rangeStart) * lengthFrac)
                val y = lerp(bandTop, bandBottom, rng.range(0.22f, 0.78f))
                val thickness = h * rng.range(0.028f, 0.060f)
                val bow = h * rng.range(-0.025f, 0.025f)
                slit(x0, x1, y, thickness, bow)?.let(out::add)
            }
        }

        // ------------------------------------------------------------------ //
        // Blob: rounded, generous caps and a couple of internal dry streaks.  //
        // Reads like the mint swatch.                                        //
        // ------------------------------------------------------------------ //
        fun blob(): List<HighlighterContour> {
            val topBase = h * rng.range(0.13f, 0.19f)
            val bottomBase = h * rng.range(0.14f, 0.20f)
            val leftCap = min(h * rng.range(0.40f, 0.56f), w * 0.42f)
            val rightCap = min(h * rng.range(0.32f, 0.52f), w * 0.42f)
            val bodyStart = leftCap
            val bodyEnd = w - rightCap
            val span = (bodyEnd - bodyStart).coerceAtLeast(1f)
            val ampTop = h * rng.range(0.020f, 0.034f)
            val ampBottom = h * rng.range(0.020f, 0.034f)
            val topPhase = rng.range(0f, TWO_PI)
            val bottomPhase = rng.range(0f, TWO_PI)
            val topCycles = rng.range(0.55f, 1.35f)
            val bottomCycles = rng.range(0.55f, 1.35f)
            val topSlope = h * rng.range(-0.035f, 0.035f)
            val bottomSlope = h * rng.range(-0.035f, 0.035f)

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

            val capSteps = 6
            val edgeSteps = samples(span, h * 0.28f, 5, 28)
            val points = mutableListOf<HighlighterPoint>()

            // Left cap: tip -> top join.
            for (i in 0..capSteps) {
                val a = HALF_PI * i / capSteps
                points += p(leftCap * (1f - cos(a)), cyL - ryL * sin(a))
            }
            // Top edge.
            for (i in 0..edgeSteps) {
                val x = lerp(bodyStart, bodyEnd, i.toFloat() / edgeSteps)
                points += p(x, topAt(x))
            }
            // Right cap top: top join -> tip.
            for (i in 1..capSteps) {
                val a = HALF_PI * i / capSteps
                points += p(w - rightCap + rightCap * sin(a), cyR - ryR * cos(a))
            }
            // Right cap bottom: tip -> bottom join.
            for (i in 1..capSteps) {
                val a = HALF_PI * i / capSteps
                points += p(w - rightCap + rightCap * cos(a), cyR + ryR * sin(a))
            }
            // Bottom edge right -> left.
            for (i in 1..edgeSteps) {
                val x = lerp(bodyEnd, bodyStart, i.toFloat() / edgeSteps)
                points += p(x, bottomAt(x))
            }
            // Left cap bottom: bottom join -> near tip (tip itself closes the ring).
            for (i in 1 until capSteps) {
                val a = HALF_PI * (1f - i.toFloat() / capSteps)
                points += p(leftCap * (1f - cos(a)), cyL + ryL * sin(a))
            }

            val holes = mutableListOf<HighlighterContour>()
            addSlits(
                holes,
                rangeStart = bodyStart + span * 0.10f,
                rangeEnd = bodyEnd - span * 0.04f,
                bandTop = topBase + h * 0.16f,
                bandBottom = h - bottomBase - h * 0.16f,
                count = 1 + rng.nextInt(2)
            )
            return listOf(HighlighterContour(points)) + holes
        }

        // ------------------------------------------------------------------ //
        // Chipped: blocky bar with stepped, chipped ends.                    //
        // Reads like the blue swatch.                                        //
        // ------------------------------------------------------------------ //
        fun chipped(): List<HighlighterContour> {
            val topBase = h * rng.range(0.15f, 0.21f)
            val bottomBase = h * rng.range(0.15f, 0.22f)
            val tiltTop = h * rng.range(-0.020f, 0.020f)
            val tiltBottom = h * rng.range(-0.020f, 0.020f)
            val amp = h * 0.018f
            val topPhase = rng.range(0f, TWO_PI)
            val bottomPhase = rng.range(0f, TWO_PI)

            fun topAt(x: Float): Float {
                val t = (x / w).coerceIn(0f, 1f)
                return topBase + tiltTop * (t - 0.5f) + sin(t * TWO_PI * 1.3f + topPhase) * amp
            }

            fun bottomAt(x: Float): Float {
                val t = (x / w).coerceIn(0f, 1f)
                return h - bottomBase + tiltBottom * (t - 0.5f) + sin(t * TWO_PI * 1.1f + bottomPhase) * amp
            }

            val steps = 3 + rng.nextInt(4)
            val maxSideInset = min(h * 0.24f, w * 0.26f)
            val leftBase = min(h * 0.055f, w * 0.04f)
            val rightBase = min(h * 0.045f, w * 0.04f)

            fun leftXs(): List<Float> = (0..steps).map { k ->
                val depth = if (k % 2 == 1) {
                    rng.range(maxSideInset * 0.35f, maxSideInset)
                } else {
                    rng.range(0f, maxSideInset * 0.15f)
                }
                leftBase + depth
            }

            fun rightXs(): List<Float> = (0..steps).map { k ->
                val depth = if (k % 2 == 1) {
                    rng.range(maxSideInset * 0.35f, maxSideInset)
                } else {
                    rng.range(0f, maxSideInset * 0.15f)
                }
                w - rightBase - depth
            }

            /** Staircase edge from its top corner to its bottom corner (inclusive). */
            fun edgePath(xs: List<Float>, topCornerY: Float, bottomCornerY: Float): List<HighlighterPoint> {
                val k = xs.size - 1
                val out = mutableListOf<HighlighterPoint>()
                out += p(xs[0], topCornerY)
                var prevX = xs[0]
                for (idx in 1 until k) {
                    val baseY = lerp(topCornerY, bottomCornerY, idx.toFloat() / k)
                    val y = baseY + rng.range(-h * 0.010f, h * 0.010f)
                    out += p(prevX, y)
                    prevX = xs[idx]
                    out += p(prevX, y)
                }
                out += p(prevX, bottomCornerY)
                return out
            }

            val lxs = leftXs()
            val rxs = rightXs()
            val leftPath = edgePath(lxs, topAt(lxs.first()), bottomAt(lxs.last()))
            val rightPath = edgePath(rxs, topAt(rxs.first()), bottomAt(rxs.last()))

            val points = mutableListOf<HighlighterPoint>()
            val topStartX = lxs.first()
            val topEndX = rxs.first()
            val bottomStartX = rxs.last()
            val bottomEndX = lxs.last()

            val topSteps = samples(topEndX - topStartX, h * 0.55f, 3, 22)
            for (i in 0..topSteps) {
                val t = i.toFloat() / topSteps
                val x = lerp(topStartX, topEndX, t)
                val jitter = rng.range(-1f, 1f) * h * 0.010f * sin(PI.toFloat() * t)
                points += p(x, topAt(x) + jitter)
            }
            // right edge top -> bottom (skip top corner already on the edge)
            for (i in 1 until rightPath.size) points += rightPath[i]

            val bottomSteps = samples(bottomStartX - bottomEndX, h * 0.55f, 3, 22)
            for (i in 1 until bottomSteps) {
                val t = i.toFloat() / bottomSteps
                val x = lerp(bottomStartX, bottomEndX, t)
                val jitter = rng.range(-1f, 1f) * h * 0.010f * sin(PI.toFloat() * t)
                points += p(x, bottomAt(x) + jitter)
            }
            // left edge bottom -> top (skip bottom corner and the closing top corner)
            for (i in leftPath.size - 2 downTo 1) points += leftPath[i]

            val holes = mutableListOf<HighlighterContour>()
            val innerStart = leftBase + maxSideInset + h * 0.05f
            val innerEnd = w - rightBase - maxSideInset - h * 0.05f
            addSlits(
                holes,
                rangeStart = innerStart,
                rangeEnd = innerEnd,
                bandTop = topBase + h * 0.15f,
                bandBottom = h - bottomBase - h * 0.15f,
                count = rng.nextInt(3)
            )
            return listOf(HighlighterContour(points)) + holes
        }

        // ------------------------------------------------------------------ //
        // Rake: rounded body whose trailing end fans out into bristle bands. //
        // Reads like the purple swatch.                                      //
        // ------------------------------------------------------------------ //
        fun rake(): List<HighlighterContour> {
            val topBase = h * rng.range(0.13f, 0.19f)
            val bottomBase = h * rng.range(0.14f, 0.20f)
            val leftCap = min(h * rng.range(0.24f, 0.38f), w * 0.14f)
            val bodyEnd = (w * rng.range(0.68f, 0.80f)).coerceIn(
                min(w * 0.9f, leftCap + w * 0.25f),
                max(w * 0.5f, w - min(h * 1.2f, w * 0.35f))
            )
            val span = (bodyEnd - leftCap).coerceAtLeast(1f)
            val amp = h * rng.range(0.018f, 0.030f)
            val topPhase = rng.range(0f, TWO_PI)
            val bottomPhase = rng.range(0f, TWO_PI)
            val topCycles = rng.range(0.5f, 1.2f)
            val bottomCycles = rng.range(0.5f, 1.2f)
            val topSlope = h * rng.range(-0.03f, 0.03f)
            val bottomSlope = h * rng.range(-0.03f, 0.03f)

            fun topAt(x: Float): Float =
                topBase + wave(x.coerceAtMost(bodyEnd), leftCap, span, topPhase, topCycles, amp, topSlope)

            fun bottomAt(x: Float): Float =
                h - bottomBase + wave(x.coerceAtMost(bodyEnd), leftCap, span, bottomPhase, bottomCycles, amp, bottomSlope)

            val topJoinL = topAt(leftCap)
            val bottomJoinL = bottomAt(leftCap)
            val cyL = (topJoinL + bottomJoinL) / 2f
            val ryL = max((bottomJoinL - topJoinL) / 2f, 1f)

            val rightTop = topAt(bodyEnd)
            val rightBottom = bottomAt(bodyEnd)
            val rightH = (rightBottom - rightTop).coerceAtLeast(2f)

            val stripeCount = 3 + rng.nextInt(3)
            val stripeWeights = List(stripeCount) { 1f }
            val gapWeights = List(stripeCount - 1) { rng.range(0.26f, 0.46f) }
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
            val valleyFloor = max(leftCap + h * 0.30f, bodyEnd - min(w * 0.10f, h * 0.10f))
            val valleyXs = List(stripeCount - 1) {
                rng.range(valleyFloor, bodyEnd - h * 0.015f)
            }.sorted().map { it.coerceIn(leftCap + 1f, bodyEnd - 0.5f) }

            val capSteps = 5
            val edgeSteps = samples(span, h * 0.30f, 4, 22)
            val points = mutableListOf<HighlighterPoint>()

            // Left cap: tip -> top join.
            for (i in 0..capSteps) {
                val a = HALF_PI * i / capSteps
                points += p(leftCap * (1f - cos(a)), cyL - ryL * sin(a))
            }
            // Main top edge up to the comb.
            for (i in 0..edgeSteps) {
                val x = lerp(leftCap, bodyEnd, i.toFloat() / edgeSteps)
                points += p(x, topAt(x))
            }

            // Bristle stripes, top to bottom. Each stripe tapers to a rounded tip.
            for (i in 0 until stripeCount) {
                val band = bands[i]
                val yCenter = rightTop + rightH * (band.topFrac + band.bottomFrac) * 0.5f
                val half = (rightH * (band.bottomFrac - band.topFrac) * 0.5f).coerceAtLeast(0.75f)
                val startX = if (i == 0) bodyEnd else valleyXs[i - 1]
                val bottomBackX = if (i == stripeCount - 1) bodyEnd else valleyXs[i]
                val reach = maxReach * rng.range(0.32f, 0.98f)
                val tipX = (bodyEnd + reach).coerceAtMost(w - 0.5f).coerceAtLeast(startX + 1f)
                val tipSpan = (tipX - bodyEnd).coerceAtLeast(0.5f)
                val wavePhase = rng.range(0f, TWO_PI)
                val waveAmp = h * rng.range(0.004f, 0.010f)

                fun centerAt(x: Float): Float {
                    val u = ((x - bodyEnd) / tipSpan).coerceIn(0f, 1f)
                    return yCenter + sin(u * PI.toFloat() * 1.4f + wavePhase) * waveAmp
                }

                fun halfAt(x: Float): Float {
                    if (x <= bodyEnd) return half
                    val u = ((x - bodyEnd) / tipSpan).coerceIn(0f, 1f)
                    return half * sqrt(max(0f, 1f - u * u))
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
                val x = lerp(bodyEnd, leftCap, i.toFloat() / edgeSteps)
                points += p(x, bottomAt(x))
            }
            // Left cap bottom: near bottom join -> close at tip.
            for (i in 1 until capSteps) {
                val a = HALF_PI * (1f - i.toFloat() / capSteps)
                points += p(leftCap * (1f - cos(a)), cyL + ryL * sin(a))
            }

            val holes = mutableListOf<HighlighterContour>()
            val bodyInnerStart = leftCap + (bodyEnd - leftCap) * 0.08f
            val bodyInnerEnd = valleyFloor - h * 0.04f
            addSlits(
                holes,
                rangeStart = bodyInnerStart,
                rangeEnd = bodyInnerEnd,
                bandTop = topBase + h * 0.18f,
                bandBottom = h - bottomBase - h * 0.18f,
                count = 1
            )
            return listOf(HighlighterContour(points)) + holes
        }

        // ------------------------------------------------------------------ //
        // Torn: rough-edged rectangle with fine fibres and a slight tilt.    //
        // Reads like the peach swatch.                                       //
        // ------------------------------------------------------------------ //
        fun torn(): List<HighlighterContour> {
            val topBase = h * rng.range(0.11f, 0.16f)
            val bottomBase = h * rng.range(0.12f, 0.17f)
            val topTilt = h * rng.range(-0.035f, 0.035f)
            val bottomTilt = h * rng.range(-0.030f, 0.030f)
            val sideMargin = min(h * rng.range(0.035f, 0.075f), w * 0.10f)
            val topSlant = h * rng.range(-0.045f, 0.045f)
            val bottomSlant = h * rng.range(-0.045f, 0.045f)

            fun topAt(x: Float): Float {
                val t = (x / w).coerceIn(0f, 1f)
                return topBase + topTilt * (t - 0.5f)
            }

            fun bottomAt(x: Float): Float {
                val t = (x / w).coerceIn(0f, 1f)
                return h - bottomBase + bottomTilt * (t - 0.5f)
            }

            val leftTopX = sideMargin + topSlant * 0.5f
            val leftBottomX = sideMargin - topSlant * 0.5f
            val rightTopX = w - sideMargin - bottomSlant * 0.5f
            val rightBottomX = w - sideMargin + bottomSlant * 0.5f

            val roughTop = h * rng.range(0.010f, 0.020f)
            val roughBottom = h * rng.range(0.014f, 0.026f)
            val points = mutableListOf<HighlighterPoint>()

            // Top edge: fine tears with an occasional upward fibre.
            val topSteps = samples(w, h * 0.085f, 12, 56)
            for (i in 0..topSteps) {
                val t = i.toFloat() / topSteps
                val x = lerp(leftTopX, rightTopX, t)
                var y = topAt(x) + rng.range(-roughTop, roughTop)
                if (i in 1 until topSteps && rng.nextFloat() < 0.12f) {
                    y -= h * rng.range(0.020f, 0.045f)
                }
                points += p(x, y)
            }

            // Right edge, top -> bottom, with a possible thin strand.
            val rightSteps = 4 + rng.nextInt(3)
            for (i in 1 until rightSteps) {
                val t = i.toFloat() / rightSteps
                val x = lerp(rightTopX, rightBottomX, t) + rng.range(-h * 0.020f, h * 0.025f)
                val y = lerp(topAt(rightTopX), bottomAt(rightBottomX), t)
                if (i == rightSteps / 2 && rng.nextFloat() < 0.6f) {
                    val strandY = y + h * rng.range(-0.025f, 0.025f)
                    val strandX = min(w - 0.5f, x + h * rng.range(0.03f, 0.07f))
                    points += p(x, strandY - h * 0.008f)
                    points += p(strandX, strandY)
                    points += p(x, strandY + h * 0.008f)
                } else {
                    points += p(x, y)
                }
            }

            // Bottom edge, right -> left, with occasional dangling fibres.
            val bottomSteps = samples(w, h * 0.085f, 12, 56)
            for (i in 0..bottomSteps) {
                val t = i.toFloat() / bottomSteps
                val x = lerp(rightBottomX, leftBottomX, t)
                var y = bottomAt(x) + rng.range(-roughBottom, roughBottom)
                if (i in 1 until bottomSteps && rng.nextFloat() < 0.14f) {
                    y += h * rng.range(0.022f, 0.050f)
                }
                points += p(x, y)
            }

            // Left edge, bottom -> top, with a possible thin strand.
            val leftSteps = 4 + rng.nextInt(3)
            for (i in 1 until leftSteps) {
                val t = i.toFloat() / leftSteps
                val x = lerp(leftBottomX, leftTopX, t) + rng.range(-h * 0.020f, h * 0.020f)
                val y = lerp(bottomAt(leftBottomX), topAt(leftTopX), t)
                if (i == leftSteps / 2 && rng.nextFloat() < 0.6f) {
                    val strandY = y + h * rng.range(-0.025f, 0.025f)
                    val strandX = max(0.5f, x - h * rng.range(0.03f, 0.07f))
                    points += p(x, strandY + h * 0.008f)
                    points += p(strandX, strandY)
                    points += p(x, strandY - h * 0.008f)
                } else {
                    points += p(x, y)
                }
            }

            val holes = mutableListOf<HighlighterContour>()
            // A couple of tiny specks near the bottom edge, like skipped paint.
            val innerStart = max(leftTopX, leftBottomX) + h * 0.22f
            val innerEnd = w - max(sideMargin, 0f) - h * 0.22f
            if (innerEnd - innerStart > h * 0.5f) {
                val speckCount = 1 + rng.nextInt(2)
                repeat(speckCount) {
                    val x = lerp(innerStart, innerEnd, rng.range(0.15f, 0.85f))
                    val y = h - bottomBase - h * rng.range(0.08f, 0.16f)
                    val halfW = h * rng.range(0.035f, 0.075f)
                    val halfH = h * rng.range(0.010f, 0.020f)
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
