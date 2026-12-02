package com.example.lessiontpnl.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.lessiontpnl.data.device.BleDeviceConnector
import com.example.lessiontpnl.data.device.SimulatedDeviceConnector
import com.example.lessiontpnl.data.repository.MeasurementRepository
import com.example.lessiontpnl.domain.device.DeviceConnector
import com.example.lessiontpnl.domain.model.BleDiscoveredDevice
import com.example.lessiontpnl.domain.model.ConnectionState
import com.example.lessiontpnl.domain.model.ConnectorMode
import com.example.lessiontpnl.domain.model.DataSource
import com.example.lessiontpnl.domain.model.FatigueRiskThresholds
import com.example.lessiontpnl.domain.model.FatigueSession
import com.example.lessiontpnl.domain.model.FatigueSessionPlot
import com.example.lessiontpnl.domain.model.MeasurementRecord
import com.example.lessiontpnl.domain.model.MetricType
import com.example.lessiontpnl.domain.model.MetricValue
import com.example.lessiontpnl.domain.model.TimeRangeFilter
import com.example.lessiontpnl.domain.processor.BoxPlotDataProcessor
import com.example.lessiontpnl.domain.processor.DataProcessingPipeline
import com.example.lessiontpnl.domain.processor.EmgNormalizationCalculator
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Información formateada de presentación para cada tarjeta de métrica.
 */
data class MetricDisplayInfo(
    val type: MetricType,
    val valueText: String,
    val unitText: String,
    val statusText: String,
    val descriptionText: String,
    val sourceText: String,
    val timestampText: String,
    val isAvailable: Boolean,
    val isError: Boolean,
    val rawCurrent: Int? = null,
    val rawMin: Int? = null,
    val rawMax: Int? = null,
    val normalizedPercentText: String? = null
)

/**
 * Estado general de la pantalla principal.
 */
data class MainUiState(
    val connectorMode: ConnectorMode = ConnectorMode.ESP32_BLE,
    val connectionState: ConnectionState = ConnectionState.Disconnected,
    val metricsMap: Map<MetricType, MetricDisplayInfo> = emptyMap(),
    val selectedChartMetric: MetricType = MetricType.MUSCLE_FATIGUE,
    val selectedTimeRange: TimeRangeFilter = TimeRangeFilter.ALL,
    val chartRecords: List<MeasurementRecord> = emptyList(),
    val historyRecords: List<MeasurementRecord> = emptyList(),
    val historyError: String? = null,
    val sessionActionError: String? = null,
    val riskThresholds: FatigueRiskThresholds = FatigueRiskThresholds(),
    val showTechnicalDialog: Boolean = false,
    val showScannerDialog: Boolean = false,
    val scannedDevices: List<BleDiscoveredDevice> = emptyList(),
    val activeSession: FatigueSession = FatigueSession("default", System.currentTimeMillis()),
    val sessionPlots: List<FatigueSessionPlot> = emptyList()
)

/**
 * ViewModel principal desacoplado y modularizado.
 * Reorganiza la arquitectura para separar recepción, validación, almacenamiento, procesamiento
 * y visualización mediante Coroutines y StateFlow sin bloquear el hilo principal.
 */
class MainViewModel(
    context: Context? = null,
    val repository: MeasurementRepository = MeasurementRepository(context),
    initialConnector: DeviceConnector? = null
) : ViewModel() {

    private val appContext = context?.applicationContext
    private val pipeline = DataProcessingPipeline(repository = repository)
    private val boxPlotProcessor = BoxPlotDataProcessor()

    private val _connectorMode = MutableStateFlow(
        if (initialConnector is SimulatedDeviceConnector) ConnectorMode.SIMULATOR else ConnectorMode.ESP32_BLE
    )

    private var activeDeviceConnector: DeviceConnector = initialConnector ?: if (appContext != null) {
        BleDeviceConnector(appContext)
    } else {
        SimulatedDeviceConnector()
    }

    private val _selectedChartMetric = MutableStateFlow(MetricType.MUSCLE_FATIGUE)
    private val _selectedTimeRange = MutableStateFlow(TimeRangeFilter.ALL)
    private val _showTechnicalDialog = MutableStateFlow(false)
    private val _showScannerDialog = MutableStateFlow(false)
    private val _sessionActionError = MutableStateFlow<String?>(null)
    private val _riskThresholds = MutableStateFlow(loadRiskThresholds())
    private val _riskAlerts = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val riskAlerts: SharedFlow<String> = _riskAlerts.asSharedFlow()

    private val _activeSession = MutableStateFlow(newEmptySession())
    private var sessionStartedByUser = false

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    private var connectorJobs = mutableListOf<Job>()

    init {
        bindConnector(activeDeviceConnector)

        viewModelScope.launch {
            pipeline.riskAlerts.collect { alert ->
                _riskAlerts.emit(alert)
            }
        }

        viewModelScope.launch {
            pipeline.activeSession.collect { session ->
                if (session != null) {
                    _activeSession.value = session
                }
            }
        }

        viewModelScope.launch {
            repository.isInitialized.first { it }
            if (!sessionStartedByUser) {
                val initial = repository.fatigueSessions.value.firstOrNull { it.isActive }
                    ?: repository.fatigueSessions.value.firstOrNull()
                    ?: newEmptySession()
                _activeSession.value = initial
                pipeline.setActiveSession(initial)
            }
        }
    }

    fun selectConnectorMode(mode: ConnectorMode, context: Context) {
        if (_connectorMode.value == mode) return

        if (_activeSession.value.isActive) stopRecordingSession()
        viewModelScope.launch {
            activeDeviceConnector.disconnect()

            val newConnector: DeviceConnector = when (mode) {
                ConnectorMode.SIMULATOR -> SimulatedDeviceConnector()
                ConnectorMode.ESP32_BLE -> BleDeviceConnector(context.applicationContext)
            }

            _connectorMode.value = mode
            activeDeviceConnector = newConnector
            bindConnector(newConnector)
        }
    }

    fun openScannerDialog(context: Context) {
        if (activeDeviceConnector is BleDeviceConnector) {
            (activeDeviceConnector as BleDeviceConnector).startInteractiveScan()
        } else {
            val bleConnector = BleDeviceConnector(context.applicationContext)
            _connectorMode.value = ConnectorMode.ESP32_BLE
            activeDeviceConnector = bleConnector
            bindConnector(bleConnector)
            bleConnector.startInteractiveScan()
        }
        _showScannerDialog.value = true
    }

    fun closeScannerDialog() {
        if (activeDeviceConnector is BleDeviceConnector) {
            (activeDeviceConnector as BleDeviceConnector).cancelInteractiveScan()
        }
        _showScannerDialog.value = false
    }

    fun connectToDeviceAddress(macAddress: String) {
        if (activeDeviceConnector is BleDeviceConnector) {
            (activeDeviceConnector as BleDeviceConnector).connectToAddress(macAddress)
        }
    }

    fun saveRiskThresholds(thresholds: FatigueRiskThresholds): String? {
        val error = thresholds.validationError()
        if (error != null) {
            _sessionActionError.value = error
            return error
        }
        _riskThresholds.value = thresholds
        appContext?.getSharedPreferences(RISK_PREFERENCES, Context.MODE_PRIVATE)?.edit()
            ?.putInt(KEY_ACTIVATION, thresholds.activationPercent ?: DISABLED_THRESHOLD)
            ?.putInt(KEY_EMG, thresholds.emgRaw ?: DISABLED_THRESHOLD)
            ?.apply()
        pipeline.clearRiskState()
        _sessionActionError.value = "Umbrales de riesgo guardados."
        return null
    }

    fun toggleConnection() {
        viewModelScope.launch {
            when (activeDeviceConnector.connectionState.value) {
                is ConnectionState.Connected, is ConnectionState.Connecting, is ConnectionState.Scanning -> {
                    activeDeviceConnector.disconnect()
                }
                is ConnectionState.Disconnected, is ConnectionState.Error, is ConnectionState.PermissionRequired, is ConnectionState.BluetoothDisabled -> {
                    activeDeviceConnector.connect()
                }
            }
        }
    }

    fun startRecordingSession() {
        _sessionActionError.value = null
        if (_activeSession.value.isActive) return
        if (_uiState.value.connectionState !is ConnectionState.Connected) {
            _sessionActionError.value = "Conecte el dispositivo o inicie la simulación antes de grabar una sesión."
            return
        }

        val now = System.currentTimeMillis()
        val source = if (_connectorMode.value == ConnectorMode.SIMULATOR) {
            DataSource.SIMULATED
        } else {
            DataSource.PHYSICAL_DEVICE
        }
        val session = FatigueSession(
            sessionId = UUID.randomUUID().toString(),
            startTime = now,
            isActive = true,
            source = source
        )
        pipeline.clearRiskState()
        sessionStartedByUser = true
        _activeSession.value = session
        pipeline.setActiveSession(session)
        repository.saveFatigueSession(session)
    }

    fun stopRecordingSession() {
        val session = _activeSession.value
        if (!session.isActive) return
        pipeline.clearRiskState()
        val completed = session.copy(endTime = System.currentTimeMillis(), isActive = false)
        _activeSession.value = completed
        pipeline.setActiveSession(completed)
        if (completed.sampleCount == 0) {
            repository.removeFatigueSession(completed.sessionId)
            _sessionActionError.value = "La sesión no contiene mediciones de fatiga y no se guardó."
        } else {
            repository.saveFatigueSession(completed)
        }
    }

    fun resetSession() {
        val previous = _activeSession.value
        pipeline.clearRiskState()
        if (previous.sampleCount > 0) {
            repository.saveFatigueSession(previous.copy(endTime = System.currentTimeMillis(), isActive = false))
        } else if (previous.isActive) {
            repository.removeFatigueSession(previous.sessionId)
        }
        val source = if (_connectorMode.value == ConnectorMode.SIMULATOR) DataSource.SIMULATED else DataSource.PHYSICAL_DEVICE
        val next = newEmptySession(
            isActive = previous.isActive && _uiState.value.connectionState is ConnectionState.Connected,
            source = source.takeIf { previous.isActive && _uiState.value.connectionState is ConnectionState.Connected }
        )
        _activeSession.value = next
        pipeline.setActiveSession(next)
        sessionStartedByUser = true
        if (next.isActive) repository.saveFatigueSession(next)
        _sessionActionError.value = null
    }

    fun triggerSimulatedError() {
        viewModelScope.launch {
            activeDeviceConnector.triggerSimulatedError("Simulación manual de falla de conexión")
        }
    }

    fun selectChartMetric(metricType: MetricType) {
        _selectedChartMetric.value = metricType
        _uiState.value = _uiState.value.copy(selectedChartMetric = metricType)
    }

    fun selectTimeRange(timeRangeFilter: TimeRangeFilter) {
        _selectedTimeRange.value = timeRangeFilter
        _uiState.value = _uiState.value.copy(selectedTimeRange = timeRangeFilter)
    }

    fun showTechnicalDialog(show: Boolean) {
        _showTechnicalDialog.value = show
    }

    fun clearHistory() {
        repository.clearHistory()
        boxPlotProcessor.invalidateCache()
        val next = newEmptySession()
        _activeSession.value = next
        pipeline.setActiveSession(next)
        sessionStartedByUser = true
        _sessionActionError.value = null
    }

    private fun bindConnector(connector: DeviceConnector) {
        connectorJobs.forEach { it.cancel() }
        connectorJobs.clear()

        val bleScannedFlow = if (connector is BleDeviceConnector) {
            connector.scannedDevices
        } else {
            MutableStateFlow(emptyList())
        }

        // 1. Recepción y encolado secuencial en el pipeline asíncrono
        val job1 = viewModelScope.launch {
            connector.measurementFlow.collect { record ->
                pipeline.submitRecord(record)
                if (record.value is MetricValue.MuscleFatigueEmg) {
                    pipeline.evaluateRiskThresholds(record.value, _riskThresholds.value)
                }
            }
        }

        // 2. Combinación reactiva y actualización de UI
        val job2 = viewModelScope.launch {
            val historyDataFlow = combine(
                repository.allRecords,
                repository.storageError,
                repository.fatigueSessions,
                _sessionActionError
            ) { records, error, sessions, actionError ->
                HistorySnapshot(records, error, sessions, actionError)
            }

            val deviceAndMetricsFlow = combine(
                _connectorMode,
                connector.connectionState,
                repository.latestRecordsByMetric,
                _selectedChartMetric,
                _selectedTimeRange
            ) { mode, connection, latestMap, chartMetric, timeRange ->
                val metricsMap = MetricType.entries.associateWith { metricType ->
                    val record = latestMap[metricType]
                    createDisplayInfo(metricType, record, connection)
                }
                Triple(mode, connection, metricsMap) to (chartMetric to timeRange)
            }

            val dialogAndSessionFlow = combine(
                _showTechnicalDialog,
                _showScannerDialog,
                bleScannedFlow,
                _activeSession,
                _riskThresholds
            ) { showTech, showScanner, scannedDevs, session, thresholds ->
                SessionUiSnapshot(showTech, showScanner, scannedDevs, session, thresholds)
            }

            combine(
                deviceAndMetricsFlow,
                historyDataFlow,
                dialogAndSessionFlow
            ) { devAndMetrics, historyData, dialogAndSession ->
                val (tripleMode, pairChart) = devAndMetrics
                val (mode, connection, metricsMap) = tripleMode
                val (chartMetric, timeRange) = pairChart
                val (allRecords, historyError, sessions, actionError) = historyData
                val (showTech, showScanner, scannedDevs, session, thresholds) = dialogAndSession

                val filteredChartRecords = filterRecordsForChart(allRecords, chartMetric, timeRange)
                val plots = boxPlotProcessor.processSessions(sessions)

                MainUiState(
                    connectorMode = mode,
                    connectionState = connection,
                    metricsMap = metricsMap,
                    selectedChartMetric = chartMetric,
                    selectedTimeRange = timeRange,
                    chartRecords = filteredChartRecords,
                    historyRecords = allRecords,
                    historyError = historyError,
                    sessionActionError = actionError,
                    riskThresholds = thresholds,
                    showTechnicalDialog = showTech,
                    showScannerDialog = showScanner,
                    scannedDevices = scannedDevs,
                    activeSession = session,
                    sessionPlots = plots
                )
            }.collectLatest { state ->
                _uiState.value = state
            }
        }

        connectorJobs.add(job1)
        connectorJobs.add(job2)
    }

    private data class SessionUiSnapshot(
        val showTech: Boolean,
        val showScanner: Boolean,
        val scannedDevices: List<BleDiscoveredDevice>,
        val session: FatigueSession,
        val thresholds: FatigueRiskThresholds
    )
    private data class HistorySnapshot(
        val records: List<MeasurementRecord>,
        val error: String?,
        val sessions: List<FatigueSession>,
        val actionError: String?
    )

    private fun newEmptySession(
        isActive: Boolean = false,
        source: DataSource? = null
    ) = FatigueSession(
        sessionId = UUID.randomUUID().toString(),
        startTime = System.currentTimeMillis(),
        isActive = isActive,
        source = source
    )

    private fun loadRiskThresholds(): FatigueRiskThresholds {
        val preferences = appContext?.getSharedPreferences(RISK_PREFERENCES, Context.MODE_PRIVATE)
            ?: return FatigueRiskThresholds()
        return FatigueRiskThresholds(
            activationPercent = preferences.getInt(KEY_ACTIVATION, DISABLED_THRESHOLD)
                .takeIf { it != DISABLED_THRESHOLD },
            emgRaw = preferences.getInt(KEY_EMG, DISABLED_THRESHOLD)
                .takeIf { it != DISABLED_THRESHOLD }
        )
    }

    private fun createDisplayInfo(
        metricType: MetricType,
        record: MeasurementRecord?,
        connectionState: ConnectionState
    ): MetricDisplayInfo {
        val sourceLabel = record?.source?.label ?: if (_connectorMode.value == ConnectorMode.SIMULATOR) {
            DataSource.SIMULATED.label
        } else {
            DataSource.PHYSICAL_DEVICE.label
        }
        if (connectionState is ConnectionState.Error) {
            return MetricDisplayInfo(
                type = metricType,
                valueText = "Error",
                unitText = metricType.unit,
                statusText = "Error de sensor",
                descriptionText = metricType.description,
                sourceText = sourceLabel,
                timestampText = timeFormat.format(Date()),
                isAvailable = false,
                isError = true
            )
        }

        if (connectionState is ConnectionState.PermissionRequired) {
            return MetricDisplayInfo(
                type = metricType,
                valueText = "Sin permiso",
                unitText = metricType.unit,
                statusText = "Permiso requerido",
                descriptionText = metricType.description,
                sourceText = sourceLabel,
                timestampText = "N/A",
                isAvailable = false,
                isError = true
            )
        }

        if (connectionState is ConnectionState.BluetoothDisabled) {
            return MetricDisplayInfo(
                type = metricType,
                valueText = "BT Apagado",
                unitText = metricType.unit,
                statusText = "Bluetooth apagado",
                descriptionText = metricType.description,
                sourceText = sourceLabel,
                timestampText = "N/A",
                isAvailable = false,
                isError = true
            )
        }

        if (record == null || connectionState is ConnectionState.Disconnected || connectionState is ConnectionState.Connecting || connectionState is ConnectionState.Scanning) {
            val status = when (connectionState) {
                is ConnectionState.Scanning -> "Buscando..."
                is ConnectionState.Connecting -> "Conectando..."
                else -> "Sin datos"
            }
            return MetricDisplayInfo(
                type = metricType,
                valueText = "Sin datos",
                unitText = metricType.unit,
                statusText = status,
                descriptionText = metricType.description,
                sourceText = sourceLabel,
                timestampText = "N/A",
                isAvailable = false,
                isError = false
            )
        }

        return when (val v = record.value) {
            is MetricValue.MuscleFatigueEmg -> {
                val normCalc = EmgNormalizationCalculator.calculateNormalizedPercent(
                    rawCurrent = v.emgRaw,
                    rawMin = v.rawMin,
                    rawMax = v.rawMax
                )
                val formattedPercent = normCalc?.formattedPercent ?: "${v.activationPercent} %"

                MetricDisplayInfo(
                    type = metricType,
                    valueText = formattedPercent,
                    unitText = metricType.unit,
                    statusText = "RAW: ${v.emgRaw}",
                    descriptionText = metricType.description,
                    sourceText = record.source.label,
                    timestampText = timeFormat.format(Date(record.timestamp)),
                    isAvailable = true,
                    isError = false,
                    rawCurrent = v.emgRaw,
                    rawMin = v.rawMin,
                    rawMax = v.rawMax,
                    normalizedPercentText = formattedPercent
                )
            }
            is MetricValue.EmgRawValue -> MetricDisplayInfo(
                type = metricType,
                valueText = "${v.rawValue}",
                unitText = metricType.unit,
                statusText = "Disponible",
                descriptionText = metricType.description,
                sourceText = record.source.label,
                timestampText = timeFormat.format(Date(record.timestamp)),
                isAvailable = true,
                isError = false
            )
            is MetricValue.EmgPeakValue -> MetricDisplayInfo(
                type = metricType,
                valueText = String.format(Locale.getDefault(), "%.1f", v.peakMv),
                unitText = metricType.unit,
                statusText = "Disponible",
                descriptionText = metricType.description,
                sourceText = record.source.label,
                timestampText = timeFormat.format(Date(record.timestamp)),
                isAvailable = true,
                isError = false
            )
            is MetricValue.HeartRate -> MetricDisplayInfo(
                type = metricType,
                valueText = "${v.bpm}",
                unitText = metricType.unit,
                statusText = if (record.source == DataSource.DEMO_ESP32) "Demo (Fijo)" else "Disponible",
                descriptionText = metricType.description + if (record.source == DataSource.DEMO_ESP32) " (Atención: Dato fijo de demostración de firmware ESP32)." else "",
                sourceText = record.source.label,
                timestampText = timeFormat.format(Date(record.timestamp)),
                isAvailable = true,
                isError = false
            )
            is MetricValue.BodyTemperature -> MetricDisplayInfo(
                type = metricType,
                valueText = String.format(Locale.getDefault(), "%.1f", v.celsius),
                unitText = metricType.unit,
                statusText = if (record.source == DataSource.DEMO_ESP32) "Demo (Fijo)" else "Disponible",
                descriptionText = metricType.description + if (record.source == DataSource.DEMO_ESP32) " (Atención: Dato fijo de demostración de firmware ESP32)." else "",
                sourceText = record.source.label,
                timestampText = timeFormat.format(Date(record.timestamp)),
                isAvailable = true,
                isError = false
            )
            is MetricValue.BloodPressure -> MetricDisplayInfo(
                type = metricType,
                valueText = "${v.systolic} / ${v.diastolic}",
                unitText = metricType.unit,
                statusText = if (record.source == DataSource.DEMO_ESP32) "Demo (Fijo)" else "Disponible",
                descriptionText = metricType.description + if (record.source == DataSource.DEMO_ESP32) " (Atención: Dato fijo de demostración de firmware ESP32)." else "",
                sourceText = record.source.label,
                timestampText = timeFormat.format(Date(record.timestamp)),
                isAvailable = true,
                isError = false
            )
            is MetricValue.MuscleFatigueUnavailable -> MetricDisplayInfo(
                type = metricType,
                valueText = "Sin datos",
                unitText = metricType.unit,
                statusText = "No disponible",
                descriptionText = metricType.description,
                sourceText = record.source.label,
                timestampText = timeFormat.format(Date(record.timestamp)),
                isAvailable = false,
                isError = false
            )
            is MetricValue.Error -> MetricDisplayInfo(
                type = metricType,
                valueText = "Error",
                unitText = metricType.unit,
                statusText = "Error",
                descriptionText = metricType.description,
                sourceText = record.source.label,
                timestampText = timeFormat.format(Date(record.timestamp)),
                isAvailable = false,
                isError = true
            )
            is MetricValue.NoData -> MetricDisplayInfo(
                type = metricType,
                valueText = "Sin datos",
                unitText = metricType.unit,
                statusText = "Sin datos",
                descriptionText = metricType.description,
                sourceText = record.source.label,
                timestampText = "N/A",
                isAvailable = false,
                isError = false
            )
        }
    }

    private fun filterRecordsForChart(
        allRecords: List<MeasurementRecord>,
        metricType: MetricType,
        timeRangeFilter: TimeRangeFilter
    ): List<MeasurementRecord> {
        val now = System.currentTimeMillis()
        val windowMs = when (timeRangeFilter) {
            TimeRangeFilter.ALL -> Long.MAX_VALUE
            TimeRangeFilter.LAST_5_MIN -> 5 * 60 * 1000L
            TimeRangeFilter.LAST_15_MIN -> 15 * 60 * 1000L
            TimeRangeFilter.LAST_HOUR -> 60 * 60 * 1000L
        }

        return allRecords.filter { record ->
            record.metricType == metricType && (now - record.timestamp <= windowMs)
        }
    }

    private companion object {
        const val RISK_PREFERENCES = "fatigue_risk_preferences"
        const val KEY_ACTIVATION = "activation_percent"
        const val KEY_EMG = "emg_raw"
        const val DISABLED_THRESHOLD = -1
    }
}
