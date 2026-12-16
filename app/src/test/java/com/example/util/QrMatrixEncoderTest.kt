package com.example.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QrMatrixEncoderTest {

    @Test
    fun `encodes real 148-char Isfahan wallet QR string into Version 7 matrix with valid markers`() {
        val samplePayload =
            "QVJXAQAAAaJ/yRC+deJrZn7P4wG73ZOp6OkYUOC5IWjd5AcSDjpuS6RUVK6bcCTxZDkdBbWAt0CCWOxpvEjANTIuRa4ElfqrVxkaa/mWo9hfIFZZ442o27iAGgA/qtJOge3FodqfrPsT6n0H"

        val matrix = QrMatrixEncoder.encode(samplePayload)

        assertEquals(7, matrix.version)
        assertEquals(45, matrix.size)

        // Top-left 7x7 finder outer ring and inner 3x3 dark core
        assertTrue(matrix.isDark(0, 0))
        assertTrue(matrix.isDark(6, 0))
        assertTrue(matrix.isDark(0, 6))
        assertTrue(matrix.isDark(3, 3))
        assertFalse(matrix.isDark(1, 1))
        assertFalse(matrix.isDark(7, 7))

        // Mandatory ISO dark module at (8, size - 8)
        assertTrue(matrix.isDark(8, matrix.size - 8))

        // Timing strip alternation
        assertTrue(matrix.isDark(8, 6))
        assertFalse(matrix.isDark(9, 6))
        assertTrue(matrix.isDark(6, 8))
    }

    @Test
    fun `encodes short strings into Version 1`() {
        val matrix = QrMatrixEncoder.encode("ISFAHAN")
        assertEquals(1, matrix.version)
        assertEquals(21, matrix.size)
        assertTrue(matrix.isDark(8, 21 - 8))
    }
}
