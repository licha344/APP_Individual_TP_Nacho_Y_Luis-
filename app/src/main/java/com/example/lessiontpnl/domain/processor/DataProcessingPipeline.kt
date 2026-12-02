package com.example.lessiontpnl.domain.processor

import com.example.lessiontpnl.data.repository.MeasurementRepository
import com.example.lessiontpnl.domain.model.FatigueRiskThresholds
import com.example.lessiontpnl.domain.model.FatigueSession
import com.example.lessiontpnl.domain.model.MeasurementRecord
import com.example.lessiontpnl.domain.model.MetricType
import com.example.lessiontpnl.domain.model.MetricValue
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/**
 * Pipeline de procesamiento desacoplado y modular.
 * Ejecuta en secuencia la recepción, validación, procesamiento de sesión activa y almacenamiento
 * sin saturar la interfaz ni bloquear el hilo principal.
 */
class DataProcessingPipeline(
    private val repository: MeasurementRepository
) {

    private val activeRiskParameters = mutableSetOf<String>()
    private var currentSessionMinRaw: Int? = null
    private var currentSessionMaxRaw: Int? = null

    private val _riskAlerts = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val riskAlerts: SharedFlow<String> = _riskAlerts.asSharedFlow()

    private val _activeSession = MutableStateFlow(newEmptySession())
    val activeSession: StateFlow<FatigueSession> = _activeSession.asStateFlow()

    /**
     * Procesa un nuevo registro entrante cumpliendo la secuencia estricta:
     * Recepción → Validación → Procesamiento de Sesión → Almacenamiento.
     */
    @Synchronized
    fun submitRecord(record: MeasurementRecord) {
        // 1. Recepción y Validación
        if (!SensorDataValidator.validateRecord(record)) return

        // 2. Procesamiento y Cálculos de la Sesión Activa
        val processedRecord = processSessionData(record, _activeSession.value)

        // 3. Almacenamiento en el Repositorio de Historial
        repository.addRecord(processedRecord)
    }

    /**
     * Establece la sesión de grabación de fatiga activa.
     */
    @Synchronized
    fun setActiveSession(session: FatigueSession) {
        _activeSession.value = session
        if (!session.isActive) {
            activeRiskParameters.clear()
            currentSessionMinRaw = null
            currentSessionMaxRaw = null
        }
    }

    private fun processSessionData(record: MeasurementRecord, session: FatigueSession): MeasurementRecord {
        if (record.metricType != MetricType.MUSCLE_FATIGUE) return record
        val value = record.value as? MetricValue.MuscleFatigueEmg ?: return record
        if (!session.isActive || session.source != record.source) return record

        // Actualizar extremos de referencia RAW del sensor
        val newMinRaw = minOf(currentSessionMinRaw ?: value.emgRaw, value.emgRaw)
        val newMaxRaw = maxOf(currentSessionMaxRaw ?: value.emgRaw, value.emgRaw)
        currentSessionMinRaw = newMinRaw
        currentSessionMaxRaw = newMaxRaw

        // Calcular porcentaje normalizado con fórmula matemática transparente
        val normResult = EmgNormalizationCalculator.calculateNormalizedPercent(
            rawCurrent = value.emgRaw,
            rawMin = newMinRaw,
            rawMax = newMaxRaw
        )

        val enrichedValue = value.copy(
            rawMin = newMinRaw,
            rawMax = newMaxRaw,
            normalizedPercentDouble = normResult?.percentValue ?: value.activationPercent.toDouble()
        )

        val taggedRecord = record.copy(
            value = enrichedValue,
            sessionId = session.sessionId
        )

        val samples = session.samples + value.activationPercent
        val updatedSession = session.copy(
            currentPercent = value.activationPercent,
            minPercent = samples.minOrNull(),
            maxPercent = samples.maxOrNull(),
            sampleCount = samples.size,
            samples = samples
        )

        _activeSession.value = updatedSession
        repository.saveFatigueSession(updatedSession)
        return taggedRecord
    }

    /**
     * Evalúa los umbrales de riesgo configurados.
     */
    @Synchronized
    fun evaluateRiskThresholds(
        value: MetricValue.MuscleFatigueEmg,
        thresholds: FatigueRiskThresholds
    ) {
        val exceededKeys = buildSet {
            if (thresholds.activationPercent?.let { value.activationPercent > it } == true) add("fatiga")
            if (thresholds.emgRaw?.let { value.emgRaw > it } == true) add("EMG")
        }

        val newlyExceeded = exceededKeys - activeRiskParameters
        activeRiskParameters.clear()
        activeRiskParameters.addAll(exceededKeys)

        if (newlyExceeded.isNotEmpty()) {
            val newDescriptions = thresholds.exceededParameters(
                value.activationPercent,
                value.emgRaw
            ).filter { description ->
                (description.startsWith("fatiga:") && "fatiga" in newlyExceeded) ||
                    (description.startsWith("señal EMG:") && "EMG" in newlyExceeded)
            }
            _riskAlerts.tryEmit("Riesgo detectado: ${newDescriptions.joinToString(", ")}.")
        }
    }

    @Synchronized
    fun clearRiskState() {
        activeRiskParameters.clear()
        currentSessionMinRaw = null
        currentSessionMaxRaw = null
    }

    private fun newEmptySession() = FatigueSession(
        sessionId = UUID.randomUUID().toString(),
        startTime = System.currentTimeMillis(),
        isActive = false
    )
}
