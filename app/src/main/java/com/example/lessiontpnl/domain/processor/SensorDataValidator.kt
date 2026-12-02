package com.example.lessiontpnl.domain.processor

import com.example.lessiontpnl.domain.model.MeasurementRecord
import com.example.lessiontpnl.domain.model.MetricType
import com.example.lessiontpnl.domain.model.MetricValue

/**
 * Módulo independiente para la validación estricta de datos recibidos desde los sensores.
 * Verifica rangos válidos, marcas de tiempo e integridad de la estructura antes del almacenamiento.
 */
object SensorDataValidator {

    /**
     * Valida si un registro de medición es físicamente correcto y no corrupto.
     */
    fun validateRecord(record: MeasurementRecord): Boolean {
        if (record.timestamp <= 0) return false

        return when (val v = record.value) {
            is MetricValue.MuscleFatigueEmg -> {
                v.activationPercent in 0..100 && v.emgRaw >= 0
            }
            is MetricValue.EmgRawValue -> {
                v.rawValue >= 0
            }
            is MetricValue.EmgPeakValue -> {
                v.peakMv >= 0.0 && v.peakMv.isFinite()
            }
            is MetricValue.HeartRate -> {
                v.bpm in 30..250
            }
            is MetricValue.BodyTemperature -> {
                v.celsius in 20.0..45.0 && v.celsius.isFinite()
            }
            is MetricValue.BloodPressure -> {
                v.systolic in 50..260 && v.diastolic in 30..180
            }
            is MetricValue.MuscleFatigueUnavailable -> true
            is MetricValue.Error -> true
            is MetricValue.NoData -> true
        }
    }
}
