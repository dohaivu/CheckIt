package com.checkit.domain.nested

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** One vertex of a highlighter silhouette, in row-card pixels. */
data class HighlighterPoint(val x: Float, val y: Float)

/** A closed ring of [points]; rings are filled together with the even-odd rule. */
data class HighlighterContour(val points: List<HighlighterPoint>)

/**
 * Filled silhouette for [NestedBorderStyle.Highlighter]: one outer contour plus
 * optional hole contours (dry-brush slivers). Fill with even-odd on every
 * platform so holes cut through without boolean path operations.
 */
data class HighlighterShape(val contours: List<HighlighterContour>)

/**
 * Flat primitive form of a highlighter silhouette, avoiding per-point and
 * per-contour allocations in Compose and across the Swift/Obj-C bridge.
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
 * Composable procedural paper-brush highlighter generator. Pure Kotlin so
 * Compose (Android/iOS) and SwiftUI (macOS) fill the exact same outline.
 *
 * Rather than repeating a small set of fixed templates, each [seedFor] seed
 * independently combines continuous physical brush traits:
 * - Left touchdown cap and right lift-off cap (rounded multi-lobe, blunt ragged
 *   brush fingers with optional trailing tail, dry-bristle sweep/wispy needles,
 *   or slanted soft chisel cut — freely mixed across ends).
 * - Correlated hand spine (convex arch, concave smile bow, S-wave, or tilt)
 *   with subtle pressure taper.
 * - Continuous paper-grain edge texture from wet-smooth to cotton-paper tooth
 *   (position-keyed in `x / h` so resizing never pops).
 * - 0 to 3 lane-partitioned, boundary-clamped razor-thin dry-brush slivers.
 *
 * Performance & stability:
 * - Writes directly into flat `FloatArray` / `IntArray` buffers (zero per-point boxing).
 * - Deduplicates consecutive/closing vertices and uses precomputed trig tables.
 * - Left cap and hole `y` coordinates are width-invariant on resize.
 */
object NestedHighlighterGeometry {

    private const val PI_F = PI.toFloat()
    private const val TWO_PI = (PI * 2.0).toFloat()

    private const val SALT_PRIME = -1640531527 // 0x9E3779B9
    private const val INDEX_PRIME = -2048144789 // 0x85EBCA6B
    private const val MIX_A = -2048144789 // 0x85EBCA6B
    private const val MIX_B = -1028477387 // 0xC2B2AE35

    private const val CAP_LOBE = 0
    private const val CAP_RAGGED = 1
    private const val CAP_BRISTLE = 2
    private const val CAP_CHISEL = 3

    /** Precomputed `sin(PI * i / 4)` envelope for 4-step tapered dry-brush slivers. */
    private val SLIT_ENV = floatArrayOf(0f, 0.70710677f, 1f, 0.70710677f, 0f)

    /** Precomputed 10-step semicircle cos/sin tables for smooth rounded brush lobes. */
    private const val LOBE_STEPS = 10
    private val LOBE_SIN = FloatArray(LOBE_STEPS + 1) { sin(PI_F * it / LOBE_STEPS) }
    private val LOBE_COS = FloatArray(LOBE_STEPS + 1) { cos(PI_F * it / LOBE_STEPS) }

    private val EMPTY_PATH_DATA = HighlighterPathData(FloatArray(0), intArrayOf(0))

    /**
     * Stable 32-bit FNV-1a hash of the item id, mixed once more so nearby ids
     * (for example generated suffixes) pick unrelated strokes. Implemented by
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
     * Kotlin target, so the stroke is bit-identical on Compose and SwiftUI.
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

    /**
     * Builds the highlighter geometry directly into flat primitive arrays.
     * Preferred entry point for both Compose and SwiftUI renderers.
     */
    fun pathData(width: Float, height: Float, seed: Int): HighlighterPathData {
        if (width < 1f || height < 1f || !width.isFinite() || !height.isFinite()) {
            return EMPTY_PATH_DATA
        }
        return Builder(width, height, seed).build()
    }

    /** Builds the object-graph [HighlighterShape] view of [pathData]. */
    fun shape(width: Float, height: Float, seed: Int): HighlighterShape {
        val data = pathData(width, height, seed)
        val contourCount = (data.contourOffsets.size - 1).coerceAtLeast(0)
        if (contourCount == 0) return HighlighterShape(emptyList())
        val contours = ArrayList<HighlighterContour>(contourCount)
        val coords = data.coordinates
        val offsets = data.contourOffsets
        for (c in 0 until contourCount) {
            val start = offsets[c]
            val end = offsets[c + 1]
            if (end - start < 3) continue
            val pts = ArrayList<HighlighterPoint>(end - start)
            for (i in start until end) {
                pts.add(HighlighterPoint(coords[i * 2], coords[i * 2 + 1]))
            }
            contours.add(HighlighterContour(pts))
        }
        return HighlighterShape(contours)
    }

    /**
     * Growable flat primitive buffer for polygon contours. Avoids per-vertex
     * object allocation and filters duplicate consecutive vertices.
     */
    private class PathBuffer(
        private val maxX: Float,
        private val maxY: Float,
        initialPoints: Int = 112,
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
            if (pointCount - currentStart > 1) {
                val firstIdx = currentStart * 2
                val lastIdx = (pointCount - 1) * 2
                if (abs(coords[firstIdx] - coords[lastIdx]) < 1e-4f &&
                    abs(coords[firstIdx + 1] - coords[lastIdx + 1]) < 1e-4f
                ) {
                    pointCount--
                }
            }
            if (pointCount - currentStart >= 3) {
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

        private val buf = PathBuffer(w, h)

        private fun rand(salt: Int, index: Int = 0): Float = unitHash(seed, salt, index)

        private fun range(salt: Int, from: Float, to: Float, index: Int = 0): Float =
            from + (to - from) * rand(salt, index)

        private fun nextInt(salt: Int, bound: Int, index: Int = 0): Int =
            (rand(salt, index) * bound).toInt().coerceIn(0, bound - 1)

        private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

        private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
            if (edge1 <= edge0) return if (x >= edge1) 1f else 0f
            val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }

        private fun samples(span: Float, target: Float, minCount: Int, maxCount: Int): Int =
            ceil(span / max(target, 1f)).toInt().coerceIn(minCount, maxCount)

        /**
         * Position-keyed 2-octave smooth 1D value noise in `[-1, 1]`.
         * Parameterized by physical position `x / h` so resizing never pops.
         */
        private fun paperNoise(x: Float, periodInHeights: Float, salt: Int): Float {
            val scaled = x / max(h * periodInHeights, 1f)
            val o1 = valueNoise1D(scaled, salt)
            val o2 = valueNoise1D(scaled * 2.31f + 5.7f, salt + 1)
            return o1 * 0.65f + o2 * 0.35f
        }

        private fun valueNoise1D(s: Float, salt: Int): Float {
            val i0 = floor(s).toInt()
            val f = s - i0
            val sf = f * f * (3f - 2f * f)
            val v0 = unitHash(seed, salt, i0) * 2f - 1f
            val v1 = unitHash(seed, salt, i0 + 1) * 2f - 1f
            return v0 + (v1 - v0) * sf
        }

        /**
         * Emits a rounded semicircular lobe facing right (`dir = +1`) or left (`dir = -1`)
         * spanning vertically from `yTop` to `yBottom` with horizontal protrusion `rx`.
         */
        private fun emitRoundLobe(
            baseX: Float,
            yTop: Float,
            yBottom: Float,
            rx: Float,
            dir: Float,
            topToBottom: Boolean
        ) {
            val cy = (yTop + yBottom) * 0.5f
            val ry = (yBottom - yTop) * 0.5f
            if (topToBottom) {
                for (i in 0..LOBE_STEPS) {
                    buf.addPoint(baseX + dir * rx * LOBE_SIN[i], cy - ry * LOBE_COS[i])
                }
            } else {
                for (i in LOBE_STEPS downTo 0) {
                    buf.addPoint(baseX + dir * rx * LOBE_SIN[i], cy - ry * LOBE_COS[i])
                }
            }
        }

        fun build(): HighlighterPathData {
            // Independently pick left touchdown and right lift-off cap styles so
            // rows span 16+ end-cap pairings with continuous trait variation.
            val leftCapStyle = nextInt(1, 4)
            val rightCapStyle = if (rand(2) < 0.40f) {
                leftCapStyle
            } else {
                (leftCapStyle + 1 + nextInt(3, 3)) % 4
            }

            // Stroke body height & vertical placement.
            val strokeFrac = range(4, 0.62f, 0.77f)
            val baseHalfH = (h * strokeFrac * 0.5f).coerceAtLeast(0.45f)
            val baseCenterY = h * range(5, 0.485f, 0.515f)

            // Horizontal zones reserved for the left and right caps.
            val leftMargin = min(h * range(6, 0.015f, 0.060f), w * 0.04f)
            val rightMargin = min(h * range(7, 0.015f, 0.060f), w * 0.04f)
            val leftZone = capZoneWidth(leftCapStyle, isRight = false, salt = 8)
            val rightZone = capZoneWidth(rightCapStyle, isRight = true, salt = 9)

            val bodyStart = leftMargin + leftZone
            val bodyEnd = (w - rightMargin - rightZone).coerceAtLeast(bodyStart + 1f)
            val span = (bodyEnd - bodyStart).coerceAtLeast(1f)

            // Shared hand spine: arch (convex or concave bow), subtle S-waver, slight tilt,
            // and gentle pressure taper. All terms vanish at u = 0 for a width-invariant left cap.
            val bowAmp = h * range(10, -0.032f, 0.038f)
            val waverAmp = h * range(11, 0.004f, 0.015f)
            val waverCycles = range(12, 0.65f, 1.45f)
            val tiltAmp = h * range(13, -0.026f, 0.030f)
            val pressureArch = range(14, -0.030f, 0.035f)
            val liftTaper = range(15, -0.015f, 0.055f)

            // Continuous paper-grain edge texture: some strokes wet & smooth, others
            // subtly fibrous or tactile cotton-paper rough.
            val roughnessRoll = rand(16)
            val grainAmp = h * when {
                roughnessRoll < 0.35f -> range(17, 0.0f, 0.005f)      // wet smooth brush
                roughnessRoll < 0.72f -> range(17, 0.006f, 0.013f)    // light paper tooth
                else -> range(17, 0.014f, 0.023f)                     // tactile cotton paper
            }
            val grainPeriod = range(18, 0.18f, 0.34f)
            val nibbleStrength = if (roughnessRoll >= 0.65f) range(19, 0.025f, 0.052f) else 0f

            fun centerAtU(u: Float): Float =
                baseCenterY +
                    sin(PI_F * u) * bowAmp +
                    sin(TWO_PI * u * waverCycles) * waverAmp +
                    tiltAmp * u

            fun halfHAtU(u: Float): Float =
                (baseHalfH * (1f + sin(PI_F * u) * pressureArch - liftTaper * u * u))
                    .coerceAtLeast(0.35f)

            fun grainEnv(u: Float): Float =
                smoothstep(0f, 0.06f, u) * smoothstep(1f, 0.94f, u)

            fun topAt(x: Float): Float {
                val u = ((x - bodyStart) / span).coerceIn(0f, 1f)
                val base = centerAtU(u) - halfHAtU(u)
                val edge = if (grainAmp > 1e-4f) {
                    val n = paperNoise(x, grainPeriod, 20)
                    val nibble = if (nibbleStrength > 0f && n > 0.45f) (n - 0.45f) * h * nibbleStrength else 0f
                    (n * grainAmp - nibble) * grainEnv(u)
                } else {
                    0f
                }
                return (base + edge).coerceIn(0.4f, h * 0.48f)
            }

            fun bottomAt(x: Float): Float {
                val u = ((x - bodyStart) / span).coerceIn(0f, 1f)
                val base = centerAtU(u) + halfHAtU(u)
                val edge = if (grainAmp > 1e-4f) {
                    val n = paperNoise(x, grainPeriod, 24)
                    val nibble = if (nibbleStrength > 0f && n > 0.43f) (n - 0.43f) * h * nibbleStrength else 0f
                    (n * grainAmp + nibble) * grainEnv(u)
                } else {
                    0f
                }
                return (base + edge).coerceIn(h * 0.52f, h - 0.4f)
            }

            val topL = topAt(bodyStart)
            val botL = bottomAt(bodyStart)
            val topR = topAt(bodyEnd)
            val botR = bottomAt(bodyEnd)

            val stepTarget = if (roughnessRoll >= 0.65f) h * 0.19f else h * 0.34f
            val edgeSteps = samples(span, stepTarget, 5, 30)

            buf.beginContour()

            // 1. Left touchdown cap: (bodyStart, botL) -> left end -> (bodyStart, topL).
            //    Always emitted first so leading vertices are strictly width-invariant.
            emitLeftCap(
                style = leftCapStyle,
                bodyStart = bodyStart,
                leftMargin = leftMargin,
                topY = topL,
                botY = botL,
                zone = leftZone
            )

            // 2. Top edge: bodyStart -> bodyEnd.
            for (i in 1..edgeSteps) {
                val x = lerp(bodyStart, bodyEnd, i.toFloat() / edgeSteps)
                buf.addPoint(x, topAt(x))
            }

            // 3. Right lift-off cap: (bodyEnd, topR) -> right end -> (bodyEnd, botR).
            emitRightCap(
                style = rightCapStyle,
                bodyEnd = bodyEnd,
                rightMargin = rightMargin,
                topY = topR,
                botY = botR,
                zone = rightZone,
                span = span
            )

            // 4. Bottom edge: bodyEnd -> bodyStart (closes back into left cap start).
            for (i in 1 until edgeSteps) {
                val x = lerp(bodyEnd, bodyStart, i.toFloat() / edgeSteps)
                buf.addPoint(x, bottomAt(x))
            }

            buf.endContour()

            // 5. Dry-brush internal slivers: 0 to 3 razor-thin, lane-separated,
            //    boundary-clamped horizontal streaks (width-stable y coordinates).
            val maxCenterShift = abs(bowAmp) + abs(waverAmp) + abs(tiltAmp)
            val minHalfH = baseHalfH * (1f - abs(pressureArch) - max(0f, liftTaper))
            val vMargin = max(h * 0.055f, grainAmp + h * nibbleStrength * 0.55f + 0.75f)
            val safeTop = baseCenterY + maxCenterShift - minHalfH + vMargin
            val safeBot = baseCenterY - maxCenterShift + minHalfH - vMargin

            val sliverRoll = rand(30)
            val sliverCount = when {
                sliverRoll < 0.28f -> 0
                sliverRoll < 0.66f -> 1
                sliverRoll < 0.90f -> 2
                else -> 3
            }

            // Keep slivers clear of deep right-cap bristle valleys.
            val rightClearance = if (rightCapStyle == CAP_BRISTLE) {
                min(span * 0.34f, h * 0.50f) + h * 0.06f
            } else {
                h * 0.06f
            }
            val slitStart = bodyStart + h * 0.08f
            val slitEnd = bodyEnd - rightClearance

            if (sliverCount > 0 && safeBot - safeTop > h * 0.14f && slitEnd - slitStart > h * 0.45f) {
                emitLaneSlivers(
                    rangeStart = slitStart,
                    rangeEnd = slitEnd,
                    bandTop = safeTop,
                    bandBottom = safeBot,
                    count = sliverCount,
                    salt = 100
                )
            }

            return buf.toPathData()
        }

        private fun capZoneWidth(style: Int, isRight: Boolean, salt: Int): Float = when (style) {
            CAP_LOBE -> min(h * range(salt, 0.32f, 0.54f), w * 0.22f)
            CAP_RAGGED -> min(
                h * if (isRight) range(salt, 0.36f, 0.64f) else range(salt, 0.28f, 0.48f),
                w * if (isRight) 0.24f else 0.19f
            )
            CAP_BRISTLE -> min(
                h * if (isRight) range(salt, 0.65f, 1.32f) else range(salt, 0.28f, 0.50f),
                w * if (isRight) 0.30f else 0.18f
            )
            else -> min(h * range(salt, 0.08f, 0.22f), w * 0.10f)
        }

        // ------------------------------------------------------------------ //
        // Composable Left Touchdown Caps: (bodyStart, botY) -> (bodyStart, topY)
        // ------------------------------------------------------------------ //
        private fun emitLeftCap(
            style: Int,
            bodyStart: Float,
            leftMargin: Float,
            topY: Float,
            botY: Float,
            zone: Float
        ) {
            val capH = (botY - topY).coerceAtLeast(2f)
            when (style) {
                CAP_LOBE -> {
                    // 1, 2, or 3 soft rounded brush lobes with optional inward pinch.
                    val lobeCount = 1 + nextInt(40, 3)
                    val weights = FloatArray(lobeCount) { range(41, 0.55f, 1.45f, it) }
                    var sum = 0f
                    for (v in weights) sum += v
                    val inv = 1f / sum
                    val gapFrac = if (lobeCount > 1) range(42, 0.04f, 0.09f) else 0f

                    var fBot = 1f
                    for (i in lobeCount - 1 downTo 0) {
                        val fTop = max(0f, fBot - weights[i] * inv)
                        val yBot = topY + capH * (if (i == lobeCount - 1) 1f else fBot - gapFrac * 0.4f)
                        val yTop = topY + capH * (if (i == 0) 0f else fTop + gapFrac * 0.4f)
                        val rx = zone * range(43, 0.62f, 1.0f, i)
                        emitRoundLobe(bodyStart, yTop, yBot, rx, dir = -1f, topToBottom = false)
                        if (i > 0) {
                            val pinchX = bodyStart + min(h * range(44, 0.0f, 0.12f, i), zone * 0.35f)
                            buf.addPoint(pinchX, topY + capH * fTop)
                        }
                        fBot = fTop
                    }
                }

                CAP_RAGGED -> {
                    // 4-6 blunt-rounded ragged brush fingers leaning '/', '\', or neutral.
                    val fingers = 4 + nextInt(45, 3)
                    val slantDir = range(46, -1f, 1f) // >0: bottom leads ('/'), <0: top leads ('\')
                    val weights = FloatArray(fingers) { range(47, 0.60f, 1.40f, it) }
                    var sum = 0f
                    for (v in weights) sum += v
                    val inv = 1f / sum
                    val deepBite = 1 + nextInt(48, max(1, fingers - 2))

                    var fBot = 1f
                    for (j in fingers - 1 downTo 0) {
                        val fTop = max(0f, fBot - weights[j] * inv)
                        val fMid = (fTop + fBot) * 0.5f
                        val yBot = topY + capH * fBot
                        val yTop = topY + capH * fTop
                        val fingerH = (yBot - yTop).coerceAtLeast(1f)

                        val slantFrac = if (slantDir >= 0f) {
                            lerp(0.45f * slantDir, 0f, fMid)
                        } else {
                            lerp(0f, 0.45f * (-slantDir), fMid)
                        }
                        val tipX = (leftMargin + zone * (slantFrac + range(49, 0.0f, 0.28f, j)))
                            .coerceIn(leftMargin, max(leftMargin, bodyStart - 0.5f))
                        val valleyX = if (j == deepBite) {
                            min(bodyStart + zone * 0.10f, tipX + zone * range(50, 0.32f, 0.55f, j))
                        } else {
                            min(bodyStart, tipX + zone * range(50, 0.14f, 0.34f, j))
                        }
                        val shoulderX = lerp(valleyX, tipX, 0.80f)

                        if (j == fingers - 1) {
                            buf.addPoint(bodyStart, botY)
                        } else {
                            buf.addPoint(valleyX, yBot)
                        }
                        buf.addPoint(shoulderX, yBot - fingerH * 0.16f)
                        buf.addPoint(tipX, yBot - fingerH * 0.36f)
                        buf.addPoint(tipX, yTop + fingerH * 0.36f)
                        buf.addPoint(shoulderX, yTop + fingerH * 0.16f)
                        if (j == 0) {
                            buf.addPoint(bodyStart, topY)
                        }
                        fBot = fTop
                    }
                }

                CAP_BRISTLE -> {
                    // Soft curved diagonal sweep ('\' or '/') with subtle bristle steps.
                    val topLeads = rand(51) < 0.72f
                    val steps = 6
                    buf.addPoint(bodyStart, botY)
                    for (k in steps - 1 downTo 1) {
                        val f = k.toFloat() / steps // 1 at bottom -> 0 at top
                        val y = topY + capH * f
                        val curveT = if (topLeads) f * f * 0.82f else (1f - f) * (1f - f) * 0.82f
                        val baseX = lerp(leftMargin, bodyStart, curveT)
                        val bristleStep = if ((topLeads && k <= 2) || (!topLeads && k >= steps - 2)) {
                            zone * range(52, -0.04f, 0.14f, k)
                        } else {
                            -zone * 0.04f * sin(PI_F * f)
                        }
                        buf.addPoint((baseX + bristleStep).coerceIn(leftMargin, bodyStart), y)
                    }
                    buf.addPoint(bodyStart, topY)
                }

                else -> {
                    // Clean, slightly slanted & gently bowed chisel touchdown.
                    val slantSign = if (rand(53) < 0.70f) 1f else -1f // +1: '/' slant, -1: '\' slant
                    val slantDx = zone * range(54, 0.35f, 0.92f)
                    val botX = if (slantSign > 0f) bodyStart - slantDx else bodyStart - slantDx * 0.2f
                    val topX = if (slantSign > 0f) bodyStart - slantDx * 0.2f else bodyStart - slantDx
                    val bow = zone * range(55, 0.06f, 0.22f)

                    buf.addPoint(bodyStart, botY)
                    buf.addPoint(botX.coerceAtLeast(leftMargin), botY)
                    buf.addPoint(
                        ((botX + topX) * 0.5f - bow).coerceAtLeast(leftMargin),
                        (botY + topY) * 0.5f
                    )
                    buf.addPoint(topX.coerceAtLeast(leftMargin), topY)
                    buf.addPoint(bodyStart, topY)
                }
            }
        }

        // ------------------------------------------------------------------ //
        // Composable Right Lift-Off Caps: (bodyEnd, topY) -> (bodyEnd, botY)
        // ------------------------------------------------------------------ //
        private fun emitRightCap(
            style: Int,
            bodyEnd: Float,
            rightMargin: Float,
            topY: Float,
            botY: Float,
            zone: Float,
            span: Float
        ) {
            val capH = (botY - topY).coerceAtLeast(2f)
            val maxX = w - rightMargin
            when (style) {
                CAP_LOBE -> {
                    // 1, 2, or 3 stepped rounded lobes with shallow organic notches.
                    val lobeCount = 1 + nextInt(60, 3)
                    val weights = FloatArray(lobeCount) { range(61, 0.45f, 1.45f, it) }
                    var sum = 0f
                    for (v in weights) sum += v
                    val inv = 1f / sum
                    val gapFrac = if (lobeCount > 1) range(62, 0.03f, 0.08f) else 0f

                    var fTop = 0f
                    for (i in 0 until lobeCount) {
                        val fBot = min(1f, fTop + weights[i] * inv)
                        val yTop = topY + capH * (if (i == 0) 0f else fTop + gapFrac * 0.35f)
                        val yBot = topY + capH * (if (i == lobeCount - 1) 1f else fBot - gapFrac * 0.35f)
                        val rx = zone * range(63, 0.55f, 1.0f, i)
                        emitRoundLobe(bodyEnd, yTop, yBot, rx, dir = 1f, topToBottom = true)
                        if (i < lobeCount - 1) {
                            val notchX = bodyEnd + zone * range(64, 0.12f, 0.55f, i)
                            buf.addPoint(min(maxX, notchX), topY + capH * fBot)
                        }
                        fTop = fBot
                    }
                }

                CAP_RAGGED -> {
                    // 4-6 blunt-rounded ragged fingers with optional protruding top or bottom tail.
                    val tailMode = nextInt(65, 3) // 0: bottom tail, 1: no tail, 2: top tail
                    val tailFrac = if (tailMode == 1) 0f else range(66, 0.10f, 0.16f)
                    val fingers = 4 + nextInt(67, 2)
                    val weights = FloatArray(fingers) { range(68, 0.60f, 1.40f, it) }
                    var sum = 0f
                    for (v in weights) sum += v
                    val inv = (1f - tailFrac) / sum
                    val deepBite = 1 + nextInt(69, max(1, fingers - 2))

                    if (tailMode == 2) {
                        // Top protruding thin brush tail.
                        val tailBotY = topY + capH * tailFrac
                        buf.addPoint(maxX - h * 0.03f, topY)
                        buf.addPoint(maxX, (topY + tailBotY) * 0.5f)
                        buf.addPoint(maxX - h * 0.03f, tailBotY - capH * 0.01f)
                        buf.addPoint(bodyEnd + zone * range(70, 0.08f, 0.28f), tailBotY)
                    }

                    var fTop = if (tailMode == 2) tailFrac else 0f
                    for (j in 0 until fingers) {
                        val fBot = min(if (tailMode == 0) 1f - tailFrac else 1f, fTop + weights[j] * inv)
                        val yTop = topY + capH * fTop
                        val yBot = topY + capH * fBot
                        val fingerH = (yBot - yTop).coerceAtLeast(1f)
                        val maxFingerReach = if (tailMode == 1) zone else zone * 0.78f
                        val tipX = (bodyEnd + maxFingerReach * range(71, 0.32f, 0.98f, j)).coerceAtMost(maxX)
                        val shoulderX = lerp(bodyEnd, tipX, 0.82f)

                        if (j > 0) {
                            val valleyX = if (j == deepBite) {
                                bodyEnd - zone * range(72, 0.05f, 0.22f, j)
                            } else {
                                bodyEnd + zone * range(72, 0.02f, 0.26f, j)
                            }
                            buf.addPoint(valleyX, yTop)
                        }
                        buf.addPoint(shoulderX, yTop + fingerH * 0.16f)
                        buf.addPoint(tipX, yTop + fingerH * 0.36f)
                        buf.addPoint(tipX, yBot - fingerH * 0.36f)
                        buf.addPoint(shoulderX, yBot - fingerH * 0.16f)
                        fTop = fBot
                    }

                    if (tailMode == 0) {
                        // Bottom protruding thin brush tail.
                        val tailTopY = topY + capH * (1f - tailFrac)
                        buf.addPoint(bodyEnd + zone * range(70, 0.08f, 0.28f), tailTopY)
                        buf.addPoint(maxX - h * 0.03f, tailTopY + capH * 0.01f)
                        buf.addPoint(maxX, (tailTopY + botY) * 0.5f)
                        buf.addPoint(maxX - h * 0.03f, botY)
                    }
                    buf.addPoint(bodyEnd, botY)
                }

                CAP_BRISTLE -> {
                    // 5-8 long wispy dry-bristle needles with varied reach profiles.
                    val needles = 5 + nextInt(73, 4)
                    val profile = nextInt(74, 3) // 0: top-long, 1: bottom-long, 2: scattered
                    val nWeights = FloatArray(needles) { idx ->
                        if (idx == 0 || idx % 2 == 1) range(75, 0.30f, 0.68f, idx)
                        else range(75, 0.72f, 1.35f, idx)
                    }
                    val nGaps = FloatArray(needles - 1) { range(76, 0.24f, 0.62f, it) }
                    var total = 0f
                    for (v in nWeights) total += v
                    for (v in nGaps) total += v
                    val inv = 1f / total
                    val maxValleyBack = min(span * 0.34f, h * 0.50f)
                    val flickDir = range(77, -1f, 1f)

                    var cursor = 0f
                    for (i in 0 until needles) {
                        val f0 = cursor * inv
                        cursor += nWeights[i]
                        val f1 = cursor * inv
                        val fMid = (f0 + f1) * 0.5f
                        val y0 = topY + capH * f0
                        val y1 = topY + capH * f1
                        val yMid = topY + capH * fMid
                        val halfT = ((y1 - y0) * 0.5f).coerceAtLeast(0.35f)

                        val bias = when (profile) {
                            0 -> lerp(0.95f, 0.45f, fMid)
                            1 -> lerp(0.45f, 0.95f, fMid)
                            else -> 0.85f
                        }
                        val reachFrac = (bias * range(78, 0.32f, 1.05f, i)).coerceIn(0.18f, 0.99f)
                        val tipX = (bodyEnd + zone * reachFrac).coerceAtMost(maxX)
                        val tipFlickY = yMid + flickDir * h * range(79, 0.004f, 0.020f, i) * (0.5f - fMid)

                        if (i > 0) {
                            val valleyIn = (bodyEnd - maxValleyBack * range(80, 0.12f, 0.95f, i - 1))
                                .coerceAtLeast(bodyEnd - span * 0.40f)
                            buf.addPoint(valleyIn, y0)
                        }
                        val midX = lerp(bodyEnd, tipX, 0.52f)
                        buf.addPoint(midX, lerp(y0, tipFlickY - halfT * 0.22f, 0.55f))
                        buf.addPoint(tipX, tipFlickY)
                        buf.addPoint(midX, lerp(y1, tipFlickY + halfT * 0.22f, 0.55f))
                        if (i < needles - 1) cursor += nGaps[i]
                    }
                    buf.addPoint(bodyEnd, botY)
                }

                else -> {
                    // Clean, slightly slanted & gently bowed chisel lift-off.
                    val slantSign = if (rand(81) < 0.72f) 1f else -1f
                    val slantDx = zone * range(82, 0.35f, 0.95f)
                    val topX = if (slantSign > 0f) bodyEnd + slantDx else bodyEnd + slantDx * 0.2f
                    val botX = if (slantSign > 0f) bodyEnd + slantDx * 0.2f else bodyEnd + slantDx
                    val bow = zone * range(83, -0.06f, 0.18f)

                    buf.addPoint(min(maxX, topX), topY)
                    buf.addPoint(min(maxX, (topX + botX) * 0.5f + bow), (topY + botY) * 0.5f)
                    buf.addPoint(min(maxX, botX), botY)
                    buf.addPoint(bodyEnd, botY)
                }
            }
        }

        /**
         * Emits [count] razor-thin dry-brush slivers in strictly disjoint vertical
         * lanes inside `bandTop..bandBottom` so even-odd fill never inverts overlaps.
         */
        private fun emitLaneSlivers(
            rangeStart: Float,
            rangeEnd: Float,
            bandTop: Float,
            bandBottom: Float,
            count: Int,
            salt: Int
        ) {
            val spanX = rangeEnd - rangeStart
            val spanY = bandBottom - bandTop
            if (spanX < h * 0.45f || spanY < 2f) return

            val laneCount = max(count + 1, 4)
            val laneH = spanY / laneCount
            if (laneH < 1.0f) return

            val startLane = nextInt(salt, laneCount)
            val stride = if (laneCount % 2 == 0) 1 else 2

            for (i in 0 until count) {
                val lane = (startLane + i * stride) % laneCount
                val laneTop = bandTop + lane * laneH
                val laneBottom = laneTop + laneH

                val thick = min(h * range(salt + 1, 0.010f, 0.024f, i), laneH * 0.45f)
                if (thick < 0.35f) continue
                val halfT = thick * 0.5f
                val yMin = laneTop + halfT + 0.2f
                val yMax = laneBottom - halfT - 0.2f
                if (yMax <= yMin) continue

                val y = lerp(yMin, yMax, range(salt + 2, 0.20f, 0.80f, i))
                val sFrac = range(salt + 3, 0.12f, 0.62f, i)
                val lFrac = range(salt + 4, 0.22f, 0.62f, i)
                val x0 = lerp(rangeStart, rangeEnd, sFrac)
                val x1 = min(rangeEnd, x0 + spanX * lFrac)
                if (x1 - x0 < max(h * 0.14f, halfT * 4f)) continue
                val bow = h * range(salt + 5, -0.014f, 0.014f, i)

                buf.beginContour()
                for (k in 0..4) {
                    val t = k * 0.25f
                    val x = lerp(x0, x1, t)
                    val yc = y + bow * (t - 0.5f)
                    buf.addPoint(x, yc - halfT * SLIT_ENV[k])
                }
                for (k in 3 downTo 1) {
                    val t = k * 0.25f
                    val x = lerp(x0, x1, t)
                    val yc = y + bow * (t - 0.5f)
                    buf.addPoint(x, yc + halfT * SLIT_ENV[k])
                }
                buf.endContour()
            }
        }
    }
}
