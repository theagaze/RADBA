package com.radba.remoto.adb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VirtualColorMatrixTest {
    private fun assertMatrix(expected: FloatArray, actual: FloatArray) {
        assertEquals(expected.size, actual.size)
        for (i in expected.indices) {
            assertEquals("index $i", expected[i].toDouble(), actual[i].toDouble(), 1e-4)
        }
    }

    // column-major 4x4: (row, col) -> col * 4 + row
    private fun m(matrix: FloatArray, row: Int, col: Int): Float = matrix[col * 4 + row]

    @Test
    fun neutralIsIdentity() {
        val matrix = buildVirtualColorMatrix(100, 0, 100, 100)
        assertMatrix(
            floatArrayOf(
                1f, 0f, 0f, 0f,
                0f, 1f, 0f, 0f,
                0f, 0f, 1f, 0f,
                0f, 0f, 0f, 1f,
            ),
            matrix,
        )
    }

    @Test
    fun zeroSaturationIsLumaNoTint() {
        val matrix = buildVirtualColorMatrix(100, 0, 100, 0)
        // Each output row must equal [lr, lg, lb] so R==G==B == luma(gray) (no tint).
        val lr = 0.213f
        val lg = 0.715f
        val lb = 0.072f
        for (row in 0 until 3) {
            assertEquals("row$row red-in", lr.toDouble(), m(matrix, row, 0).toDouble(), 1e-4)
            assertEquals("row$row green-in", lg.toDouble(), m(matrix, row, 1).toDouble(), 1e-4)
            assertEquals("row$row blue-in", lb.toDouble(), m(matrix, row, 2).toDouble(), 1e-4)
            assertEquals("row$row alpha", 0f.toDouble(), m(matrix, row, 3).toDouble(), 1e-4)
        }
        // a neutral gray input (g,g,g) stays gray: outR==outG==outB
        val g = 0.5f
        val outR = m(matrix, 0, 0) * g + m(matrix, 0, 1) * g + m(matrix, 0, 2) * g
        val outG = m(matrix, 1, 0) * g + m(matrix, 1, 1) * g + m(matrix, 1, 2) * g
        val outB = m(matrix, 2, 0) * g + m(matrix, 2, 1) * g + m(matrix, 2, 2) * g
        assertEquals(outR.toDouble(), outG.toDouble(), 1e-4)
        assertEquals(outG.toDouble(), outB.toDouble(), 1e-4)
    }

    @Test
    fun brightnessScalesDiagonal() {
        val matrix = buildVirtualColorMatrix(35, 0, 100, 100)
        assertEquals(0.35f, m(matrix, 0, 0), 1e-4f)
        assertEquals(0.35f, m(matrix, 1, 1), 1e-4f)
        assertEquals(0.35f, m(matrix, 2, 2), 1e-4f)
    }

    @Test
    fun contrastScalesGain() {
        val matrix = buildVirtualColorMatrix(100, 0, 150, 100)
        assertEquals(1.5f, m(matrix, 0, 0), 1e-4f)
        assertEquals(1.5f, m(matrix, 1, 1), 1e-4f)
        assertEquals(1.5f, m(matrix, 2, 2), 1e-4f)
        // no affine offset in a 4x4 mat4
        assertEquals(0f, m(matrix, 0, 3), 1e-4f)
        assertEquals(0f, m(matrix, 3, 0), 1e-4f)
    }

    @Test
    fun warmthReducesGreenAndBlue() {
        val matrix = buildVirtualColorMatrix(100, 100, 100, 100)
        assertEquals(1f, m(matrix, 0, 0), 1e-4f)
        assertEquals(0.86f, m(matrix, 1, 1), 1e-4f)
        assertEquals(0.64f, m(matrix, 2, 2), 1e-4f)
    }

    @Test
    fun outOfRangeValuesAreClamped() {
        val clamped = buildVirtualColorMatrix(100, 0, 150, 200)
        val wild = buildVirtualColorMatrix(999, -50, 999, 999)
        assertMatrix(clamped, wild)
    }

    @Test
    fun saturationBoostKeepsNeutralGrayUntinted() {
        val matrix = buildVirtualColorMatrix(100, 0, 100, 200)
        val g = 0.5f
        val outR = m(matrix, 0, 0) * g + m(matrix, 0, 1) * g + m(matrix, 0, 2) * g
        val outG = m(matrix, 1, 0) * g + m(matrix, 1, 1) * g + m(matrix, 1, 2) * g
        val outB = m(matrix, 2, 0) * g + m(matrix, 2, 1) * g + m(matrix, 2, 2) * g
        assertEquals(outR.toDouble(), outG.toDouble(), 1e-4)
        assertEquals(outG.toDouble(), outB.toDouble(), 1e-4)
        assertTrue(outR > 0f)
    }
}
