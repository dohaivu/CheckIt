package com.checkit.domain.nested

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Locks down the shared highlighter swatches: both Compose and SwiftUI fill
 * exactly these polygons, so they must be deterministic, stay inside their
 * card bounds and vary per node.
 */
class NestedHighlighterGeometryTest {

    private val width = 320f
    private val height = 44f

    private fun shape(seed: Int, w: Float = width, h: Float = height) =
        NestedHighlighterGeometry.shape(w, h, seed)

    @Test
    fun sameSeedAndSizeProduceIdenticalGeometry() {
        val seed = NestedHighlighterGeometry.seedFor("item-1")
        assertEquals(shape(seed), shape(seed))
    }

    @Test
    fun seedIsStableAndSensitiveToId() {
        assertEquals(NestedHighlighterGeometry.seedFor("item-1"), NestedHighlighterGeometry.seedFor("item-1"))
        assertNotEquals(NestedHighlighterGeometry.seedFor("item-1"), NestedHighlighterGeometry.seedFor("item-2"))
        // Pinned value guards accidental hash/PRNG changes across platforms.
        assertEquals(NestedHighlighterGeometry.seedFor(""), 1572119809) // FNV-1a basis mixed once
    }

    @Test
    fun differentNodesGetDifferentSilhouettes() {
        val shapes = (1..6).map { id -> shape(NestedHighlighterGeometry.seedFor("node-$id")) }
        val signatures = shapes.map { s -> s.contours.joinToString("|") { c -> c.points.joinToString(";") { "${it.x},${it.y}" } } }
        assertEquals(signatures.size, signatures.toSet().size)
    }

    @Test
    fun everyShapeFitsInsideItsBounds() {
        for (seed in 0 until 64) {
            val w = 140f + (seed % 5) * 80f
            val h = 28f + (seed % 4) * 12f
            val s = shape(NestedHighlighterGeometry.seedFor("bounds-$seed"), w, h)
            assertTrue(s.contours.isNotEmpty(), "seed $seed has an outer contour")
            for (contour in s.contours) {
                assertTrue(contour.points.size >= 3)
                for (point in contour.points) {
                    assertTrue(point.x in 0f..w, "x ${point.x} out of 0..$w for seed $seed")
                    assertTrue(point.y in 0f..h, "y ${point.y} out of 0..$h for seed $seed")
                    assertTrue(point.x.isFinite() && point.y.isFinite())
                }
            }
        }
    }

    @Test
    fun tinyAndDegenerateCardsAreSafe() {
        assertTrue(shape(7, 0f, height).contours.isEmpty())
        assertTrue(shape(7, width, 0f).contours.isEmpty())
        assertTrue(shape(7, 2f, 2f).contours.isNotEmpty())
        assertTrue(shape(7, 44f, 24f).contours.isNotEmpty())
    }

    @Test
    fun wideningStretchesTheMiddleNotTheCaps() {
        val seed = NestedHighlighterGeometry.seedFor("stretch")
        val short = shape(seed, 180f, height)
        val long = shape(seed, 320f, height)
        // Same seed means the same archetype and cap geometry; only the body
        // length changes. Sample the first few vertices of the outer contour.
        val shortOuter = short.contours.first().points
        val longOuter = long.contours.first().points
        assertEquals(shortOuter.take(3), longOuter.take(3))
        assertTrue(longOuter.maxOf { it.x } > shortOuter.maxOf { it.x })
    }

    @Test
    fun shapesScaleWithHeight() {
        val seed = NestedHighlighterGeometry.seedFor("scale")
        val small = shape(seed, 320f, 32f)
        val large = shape(seed, 320f, 64f)
        val smallMaxY = small.contours.first().points.maxOf { it.y }
        val largeMaxY = large.contours.first().points.maxOf { it.y }
        assertTrue(largeMaxY > smallMaxY)
        assertTrue(largeMaxY <= 64f)
    }

    @Test
    fun resizingKeepsDryBrushSliversWidthStable() {
        // Hole count and y positions depend only on height and seed parameters,
        // so widening a row must never shift or re-roll dry-brush slivers.
        var seedsWithHoles = 0
        for (i in 0 until 32) {
            val seed = NestedHighlighterGeometry.seedFor("resize-stable-$i")
            val short = shape(seed, 220f, height)
            val long = shape(seed, 380f, height)
            val shortHoles = short.contours.drop(1)
            val longHoles = long.contours.drop(1)
            if (shortHoles.isNotEmpty()) seedsWithHoles++
            assertEquals(shortHoles.size, longHoles.size, "seed $i hole count is width-stable")
            for ((a, b) in shortHoles.zip(longHoles)) {
                assertContentEquals(
                    a.points.map { it.y },
                    b.points.map { it.y },
                    "seed $i hole y coordinates are width-stable"
                )
            }
        }
        assertTrue(seedsWithHoles >= 12, "expected varied dry-brush holes across seeds, got $seedsWithHoles")
    }

    @Test
    fun pathDataFlattensShapeIntoPrimitiveArrays() {
        val seed = NestedHighlighterGeometry.seedFor("family-item-0")
        val shape = shape(seed)
        val data = NestedHighlighterGeometry.pathData(width, height, seed)

        val expectedOffsets = mutableListOf(0)
        val expectedCoordinates = mutableListOf<Float>()
        for (contour in shape.contours) {
            for (point in contour.points) {
                expectedCoordinates += point.x
                expectedCoordinates += point.y
            }
            expectedOffsets += contour.points.size + expectedOffsets.last()
        }
        assertContentEquals(expectedCoordinates.toFloatArray(), data.coordinates)
        assertContentEquals(expectedOffsets.toIntArray(), data.contourOffsets)
    }

    @Test
    fun pathDataForEmptyBoundsHasNoContours() {
        val data = NestedHighlighterGeometry.pathData(0f, height, 7)
        assertTrue(data.coordinates.isEmpty())
        assertContentEquals(intArrayOf(0), data.contourOffsets)
    }

    @Test
    fun holesStayInsideThePaintedArea() {
        // Holes are filled even-odd; they must never sit outside the outer
        // contour's bounding box or they would toggle the background.
        for (seed in 0 until 64) {
            val s = shape(NestedHighlighterGeometry.seedFor("holes-$seed"), 280f, 40f)
            val outer = s.contours.first().points
            val outerMinX = outer.minOf { it.x }
            val outerMaxX = outer.maxOf { it.x }
            val outerMinY = outer.minOf { it.y }
            val outerMaxY = outer.maxOf { it.y }
            for (hole in s.contours.drop(1)) {
                for (p in hole.points) {
                    assertTrue(p.x > outerMinX && p.x < outerMaxX, "hole x ${p.x} outside $outerMinX..$outerMaxX")
                    assertTrue(p.y > outerMinY && p.y < outerMaxY, "hole y ${p.y} outside $outerMinY..$outerMaxY")
                }
            }
        }
    }

    @Test
    fun holesDoNotOverlapVertically() {
        // Disjoint vertical lanes prevent even-odd overlap inversions.
        for (i in 0 until 64) {
            val s = shape(NestedHighlighterGeometry.seedFor("lanes-$i"), 320f, 44f)
            val holeYRanges = s.contours.drop(1).map { hole ->
                hole.points.minOf { it.y } to hole.points.maxOf { it.y }
            }.sortedBy { it.first }
            for (idx in 0 until holeYRanges.size - 1) {
                val (_, curMaxY) = holeYRanges[idx]
                val (nextMinY, _) = holeYRanges[idx + 1]
                assertTrue(
                    curMaxY < nextMinY,
                    "seed $i has overlapping slits: $curMaxY >= $nextMinY"
                )
            }
        }
    }

    @Test
    fun contoursContainNoDuplicateConsecutiveVertices() {
        for (i in 0 until 64) {
            val s = shape(NestedHighlighterGeometry.seedFor("dedup-$i"), 300f, 42f)
            for (contour in s.contours) {
                val pts = contour.points
                for (idx in pts.indices) {
                    val a = pts[idx]
                    val b = pts[(idx + 1) % pts.size]
                    val same = kotlin.math.abs(a.x - b.x) < 1e-4f && kotlin.math.abs(a.y - b.y) < 1e-4f
                    assertTrue(!same, "seed $i has duplicate consecutive vertex $a")
                }
            }
        }
    }

    @Test
    fun wideningKeepsLeftCapIdenticalAcrossManySeeds() {
        for (i in 0 until 32) {
            val seed = NestedHighlighterGeometry.seedFor("cap-$i")
            val shortOuter = shape(seed, 180f, height).contours.first().points
            val longOuter = shape(seed, 340f, height).contours.first().points
            assertEquals(shortOuter.take(3), longOuter.take(3), "left cap shifted for seed $i")
        }
    }
}
