package com.example.lessiontpnl.domain.processor

import java.util.Locale

/**
 * Módulo matemático para el cálculo transparente de la normalización del porcentaje de fatiga muscular/activación EMG.
 *
 * Fórmula:
 * Fatiga (%) = ((RAW actual - RAW mínimo) / (RAW máximo - RAW mínimo)) × 100
 *
 * Aplica reglas estrictas de validación de calibración y previene divisiones por cero.
 */
object EmgNormalizationCalculator {

    data class CalculationResult(
        val rawCurrent: Int,
        val rawMin: Int,
        val rawMax: Int,
        val percentValue: Double,
        val formattedPercent: String,
        val formulaString: String = "Fatiga (%) = ((RAW actual - RAW mín) / (RAW máx - RAW mín)) × 100"
    )

    /**
     * Normaliza la señal EMG RAW basándose en los valores de referencia Mínimo y Máximo.
     * Devuelve null si no existen referencias válidas o si RAW máx <= RAW mín (previene división por cero).
     */
    fun calculateNormalizedPercent(
        rawCurrent: Int,
        rawMin: Int?,
        rawMax: Int?
    ): CalculationResult? {
        if (rawMin == null || rawMax == null) return null
        if (rawMin < 0 || rawMax <= rawMin) return null

        val denominator = (rawMax - rawMin).toDouble()
        if (denominator <= 0.0) return null

        val numerator = (rawCurrent - rawMin).toDouble()
        val rawRatio = (numerator / denominator) * 100.0
        val clampedPercent = rawRatio.coerceIn(0.0, 100.0)
        val rounded = Math.round(clampedPercent * 100.0) / 100.0

        val formattedText = String.format(Locale.getDefault(), "%.2f %%", rounded)

        return CalculationResult(
            rawCurrent = rawCurrent,
            rawMin = rawMin,
            rawMax = rawMax,
            percentValue = rounded,
            formattedPercent = formattedText
        )
    }
}
