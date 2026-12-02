package com.example.lessiontpnl

import com.example.lessiontpnl.domain.processor.EmgNormalizationCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EmgNormalizationCalculatorTest {

    @Test
    fun `calculateNormalizedPercent computes correct percentage for valid sample`() {
        // Ejemplo especificado en la Tarea 2: RAW=650, mín=100, máx=1000 -> 61.11 %
        val result = EmgNormalizationCalculator.calculateNormalizedPercent(
            rawCurrent = 650,
            rawMin = 100,
            rawMax = 1000
        )

        requireNotNull(result)
        assertEquals(650, result.rawCurrent)
        assertEquals(100, result.rawMin)
        assertEquals(1000, result.rawMax)
        assertEquals(61.11, result.percentValue, 0.01)
    }

    @Test
    fun `calculateNormalizedPercent clamps percentage strictly between 0 and 100 percent`() {
        // Caso por debajo del mínimo de referencia -> 0.0%
        val underResult = EmgNormalizationCalculator.calculateNormalizedPercent(
            rawCurrent = 50,
            rawMin = 100,
            rawMax = 1000
        )
        requireNotNull(underResult)
        assertEquals(0.0, underResult.percentValue, 0.001)

        // Caso por encima del máximo de referencia -> 100.0%
        val overResult = EmgNormalizationCalculator.calculateNormalizedPercent(
            rawCurrent = 1200,
            rawMin = 100,
            rawMax = 1000
        )
        requireNotNull(overResult)
        assertEquals(100.0, overResult.percentValue, 0.001)
    }

    @Test
    fun `calculateNormalizedPercent prevents division by zero and handles invalid calibration`() {
        // División por cero: rawMax == rawMin
        val divZero = EmgNormalizationCalculator.calculateNormalizedPercent(
            rawCurrent = 500,
            rawMin = 500,
            rawMax = 500
        )
        assertNull(divZero)

        // Invalid calibration: rawMax < rawMin
        val invalidMax = EmgNormalizationCalculator.calculateNormalizedPercent(
            rawCurrent = 500,
            rawMin = 800,
            rawMax = 200
        )
        assertNull(invalidMax)

        // Missing references (nulls)
        val missingRef = EmgNormalizationCalculator.calculateNormalizedPercent(
            rawCurrent = 500,
            rawMin = null,
            rawMax = 1000
        )
        assertNull(missingRef)
    }
}
