package com.checkit.domain.nested

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NestedPaperGeometryTest {

    private val paperStyles = listOf(
        NestedBorderStyle.SketchBox,
        NestedBorderStyle.Underline,
        NestedBorderStyle.WashiTape
    )

    @Test
    fun allPaperStylesAreDeterministicAndStayInsideBounds() {
        for (style in paperStyles) {
            for (i in 0 until 48) {
                val seed = NestedPaperGeometry.seedFor("paper-$style-$i")
                val w = 120f + (i % 5) * 70f
                val h = 28f + (i % 4) * 10f
                val data = NestedPaperGeometry.pathData(style, w, h, seed)
                val again = NestedPaperGeometry.pathData(style, w, h, seed)

                assertContentEquals(data.coordinates, again.coordinates, "$style seed $i deterministic coords")
                assertContentEquals(data.contourOffsets, again.contourOffsets, "$style seed $i deterministic offsets")

                val contourCount = data.contourOffsets.size - 1
                assertTrue(contourCount >= 1, "$style seed $i emits at least 1 contour")
                val minPts = if (style.isClosedPaperFill()) 3 else 2
                for (c in 0 until contourCount) {
                    val start = data.contourOffsets[c]
                    val end = data.contourOffsets[c + 1]
                    assertTrue(end - start >= minPts, "$style contour $c has >= $minPts points")
                    for (p in start until end) {
                        val x = data.coordinates[p * 2]
                        val y = data.coordinates[p * 2 + 1]
                        assertTrue(x.isFinite() && y.isFinite(), "$style finite coords")
                        assertTrue(x in 0f..w, "$style x=$x out of 0..$w")
                        assertTrue(y in 0f..h, "$style y=$y out of 0..$h")
                    }
                }
            }
        }
    }

    @Test
    fun tinyAndDegenerateSizesAreSafe() {
        for (style in paperStyles) {
            val emptyW = NestedPaperGeometry.pathData(style, 0f, 40f, 42)
            assertTrue(emptyW.coordinates.isEmpty())
            assertContentEquals(intArrayOf(0), emptyW.contourOffsets)

            val emptyH = NestedPaperGeometry.pathData(style, 200f, 0f, 42)
            assertTrue(emptyH.coordinates.isEmpty())

            val tiny = NestedPaperGeometry.pathData(style, 2f, 2f, 42)
            assertTrue(tiny.contourOffsets.size >= 2, "$style handles 2x2 safely")

            val small = NestedPaperGeometry.pathData(style, 44f, 24f, 42)
            assertTrue(small.contourOffsets.size >= 2, "$style handles 44x24 safely")
        }
    }

    @Test
    fun nonPaperStylesReturnEmptyPathData() {
        for (style in listOf(NestedBorderStyle.None, NestedBorderStyle.Solid, NestedBorderStyle.Dashed)) {
            val data = NestedPaperGeometry.pathData(style, 240f, 40f, 7)
            assertTrue(data.coordinates.isEmpty())
            assertContentEquals(intArrayOf(0), data.contourOffsets)
        }
    }

    @Test
    fun washiTapeAndSketchBoxKeepLeftEdgeWidthStable() {
        for (style in listOf(NestedBorderStyle.WashiTape, NestedBorderStyle.SketchBox)) {
            for (i in 0 until 24) {
                val seed = NestedPaperGeometry.seedFor("left-$style-$i")
                val shortData = NestedPaperGeometry.pathData(style, 180f, 44f, seed)
                val longData = NestedPaperGeometry.pathData(style, 340f, 44f, seed)
                // First 3 vertices belong to the left edge and must not shift when width grows.
                for (k in 0 until 6) {
                    assertEquals(
                        shortData.coordinates[k],
                        longData.coordinates[k],
                        "$style seed $i left vertex coord $k shifted on resize"
                    )
                }
            }
        }
    }

    @Test
    fun contoursHaveNoDuplicateConsecutiveVertices() {
        for (style in paperStyles) {
            for (i in 0 until 32) {
                val seed = NestedPaperGeometry.seedFor("dedup-$style-$i")
                val data = NestedPaperGeometry.pathData(style, 280f, 42f, seed)
                val contourCount = data.contourOffsets.size - 1
                for (c in 0 until contourCount) {
                    val start = data.contourOffsets[c]
                    val end = data.contourOffsets[c + 1]
                    for (p in start until end - 1) {
                        val ax = data.coordinates[p * 2]
                        val ay = data.coordinates[p * 2 + 1]
                        val bx = data.coordinates[(p + 1) * 2]
                        val by = data.coordinates[(p + 1) * 2 + 1]
                        assertTrue(
                            abs(ax - bx) >= 1e-4f || abs(ay - by) >= 1e-4f,
                            "$style seed $i has duplicate consecutive point"
                        )
                    }
                }
            }
        }
    }
}
