package com.example.lessiontpnl.domain.processor

import com.example.lessiontpnl.domain.model.FatigueSession
import com.example.lessiontpnl.domain.model.FatigueSessionPlot
import com.example.lessiontpnl.util.BoxPlotCalculator
import java.util.concurrent.ConcurrentHashMap

/**
 * Módulo independiente de procesamiento de gráficos de Caja y Bigotes (Box Plot).
 * Ejecuta los cálculos estadísticos eficientemente y almacena en caché las sesiones
 * finalizadas para evitar recálculos repetidos.
 */
class BoxPlotDataProcessor {

    private val plotCache = ConcurrentHashMap<String, FatigueSessionPlot>()

    /**
     * Procesa la lista de sesiones de forma optimizada utilizando la caché para sesiones inactivas.
     */
    fun processSessions(sessions: List<FatigueSession>): List<FatigueSessionPlot> {
        return sessions.mapNotNull { session ->
            if (!session.isActive) {
                plotCache[session.sessionId]?.let { return@mapNotNull it }
            }

            if (session.samples.isEmpty()) return@mapNotNull null

            val data = BoxPlotCalculator.calculate(session.samples.map(Int::toDouble), "%")
            data?.let { calculatedPlot ->
                val plot = FatigueSessionPlot(
                    sessionId = session.sessionId,
                    startTime = session.startTime,
                    source = session.source,
                    data = calculatedPlot
                )
                if (!session.isActive) {
                    plotCache[session.sessionId] = plot
                }
                plot
            }
        }
    }

    /**
     * Invalida la caché de una sesión específica o la limpia completamente al reiniciar el historial.
     */
    fun invalidateCache(sessionId: String? = null) {
        if (sessionId != null) {
            plotCache.remove(sessionId)
        } else {
            plotCache.clear()
        }
    }
}
