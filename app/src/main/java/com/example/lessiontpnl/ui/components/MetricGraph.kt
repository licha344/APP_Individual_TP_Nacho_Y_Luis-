package com.example.lessiontpnl.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.lessiontpnl.domain.model.MeasurementRecord
import com.example.lessiontpnl.domain.model.MetricType
import com.example.lessiontpnl.domain.model.MetricValue
import com.example.lessiontpnl.domain.model.TimeRangeFilter
import com.example.lessiontpnl.ui.theme.PaletteLightLavender
import com.example.lessiontpnl.ui.theme.PaletteLime
import com.example.lessiontpnl.ui.theme.PaletteMutedPurple
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.round

/**
 * Componente gráfico interactivo rediseñado.
 * Muestra el cuadrito emergente con los valores X (segundos transcurridos) e Y JUNTO AL PUNTO SELECCIONADO.
 * Etiqueta las líneas horizontales del eje Y con valores ascendentes (0, 1.000, 2.000, 3.000...)
 * y elimina los carteles informativos superiores para mantener la vista totalmente libre.
 */
@Composable
fun MetricGraph(
    selectedMetric: MetricType,
    selectedTimeRange: TimeRangeFilter,
    records: List<MeasurementRecord>,
    onSelectMetric: (MetricType) -> Unit,
    onSelectTimeRange: (TimeRangeFilter) -> Unit,
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()
    var selectedIndex by remember { mutableStateOf<Int?>(null) }

    val isBloodPressure = selectedMetric == MetricType.BLOOD_PRESSURE
    val isPercentageMetric = selectedMetric == MetricType.MUSCLE_FATIGUE
    val isRawMetric = selectedMetric == MetricType.EMG_RAW

    // Extracción de datos simples o doble serie
    val bpPoints = remember(records, isBloodPressure) {
        if (isBloodPressure) {
            records.mapNotNull { record ->
                val v = record.value as? MetricValue.BloodPressure ?: return@mapNotNull null
                Triple(record, v.systolic.toDouble(), v.diastolic.toDouble())
            }
        } else emptyList()
    }

    val singlePoints = remember(records, isBloodPressure) {
        if (!isBloodPressure) {
            records.mapNotNull { record ->
                val yVal = when (val v = record.value) {
                    is MetricValue.HeartRate -> v.bpm.toDouble()
                    is MetricValue.BodyTemperature -> v.celsius
                    is MetricValue.MuscleFatigueEmg -> v.normalizedPercentDouble ?: v.activationPercent.toDouble()
                    is MetricValue.EmgRawValue -> v.rawValue.toDouble()
                    is MetricValue.EmgPeakValue -> v.peakMv
                    else -> null
                }
                if (yVal != null) record to yVal else null
            }
        } else emptyList()
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            // Título de la sección
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ShowChart,
                        contentDescription = "Gráficos",
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Evolución Gráfica",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                ) {
                    Text(
                        text = "${selectedMetric.displayName} (${selectedMetric.unit})",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Selector de métricas en Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MetricType.entries.forEach { metric ->
                    FilterChip(
                        selected = (metric == selectedMetric),
                        onClick = {
                            selectedIndex = null
                            onSelectMetric(metric)
                        },
                        label = { Text(text = metric.displayName, fontSize = 12.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Selector de Rango de Tiempo
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Rango:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp
                )
                TimeRangeFilter.entries.forEach { range ->
                    FilterChip(
                        selected = (range == selectedTimeRange),
                        onClick = {
                            selectedIndex = null
                            onSelectTimeRange(range)
                        },
                        label = { Text(text = range.label, fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            val hasData = if (isBloodPressure) bpPoints.isNotEmpty() else singlePoints.isNotEmpty()

            if (!hasData) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Text(
                            text = "No hay mediciones disponibles para ${selectedMetric.displayName} en el rango seleccionado.\nConecte el sensor para visualizar la curva.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                // ÁREA DEL GRAFICO COMPLETA Y LIMPIA
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp)
                ) {
                    if (isBloodPressure) {
                        val sysColor = PaletteLightLavender
                        val diaColor = PaletteLime
                        val gridColor = PaletteMutedPurple
                        val labelTextColor = MaterialTheme.colorScheme.onSurfaceVariant

                        val allY = bpPoints.flatMap { listOf(it.second, it.third) }
                        val minY = (allY.minOrNull() ?: 60.0) * 0.9
                        val maxY = (allY.maxOrNull() ?: 140.0) * 1.1

                        val firstTime = bpPoints.first().first.timestamp
                        val lastTime = bpPoints.last().first.timestamp
                        val totalDurationSec = ((lastTime - firstTime) / 1000.0).coerceAtLeast(1.0)

                        Column(modifier = Modifier.fillMaxSize()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    LegendDot(color = sysColor, label = "Sistólica (mmHg)")
                                    LegendDot(color = diaColor, label = "Diastólica (mmHg)")
                                }
                            }

                            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                Canvas(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .pointerInput(bpPoints) {
                                            awaitEachGesture {
                                                val down = awaitFirstDown()
                                                selectedIndex = calculateNearestIndex(down.position.x, bpPoints.size, size.width.toFloat())
                                                do {
                                                    val event = awaitPointerEvent()
                                                    val position = event.changes.firstOrNull()?.position
                                                    if (position != null) {
                                                        selectedIndex = calculateNearestIndex(position.x, bpPoints.size, size.width.toFloat())
                                                    }
                                                } while (event.changes.any { it.pressed })
                                                selectedIndex = null
                                            }
                                        }
                                ) {
                                    val width = size.width
                                    val height = size.height

                                    // Eje Y: Divisiones con etiquetas numéricas
                                    val stepsY = 4
                                    for (i in 0..stepsY) {
                                        val y = height - (height * i / stepsY)
                                        val stepValue = minY + (maxY - minY) * (i.toDouble() / stepsY)

                                        drawLine(
                                            color = gridColor,
                                            start = Offset(0f, y),
                                            end = Offset(width, y),
                                            strokeWidth = 1.dp.toPx()
                                        )

                                        val labelText = "${stepValue.toInt()}"
                                        val textResult = textMeasurer.measure(
                                            text = labelText,
                                            style = TextStyle(fontSize = 10.sp, color = labelTextColor, fontWeight = FontWeight.SemiBold)
                                        )
                                        drawText(
                                            textLayoutResult = textResult,
                                            topLeft = Offset(4.dp.toPx(), y - textResult.size.height / 2f)
                                        )
                                    }

                                    fun valueToY(yVal: Double): Float {
                                        val norm = ((yVal - minY) / (maxY - minY)).toFloat()
                                        return height - (norm * height)
                                    }

                                    val sysOffsets = bpPoints.mapIndexed { idx, item ->
                                        val x = if (bpPoints.size == 1) width / 2f else (idx.toFloat() / (bpPoints.size - 1)) * width
                                        Offset(x, valueToY(item.second))
                                    }

                                    val diaOffsets = bpPoints.mapIndexed { idx, item ->
                                        val x = if (bpPoints.size == 1) width / 2f else (idx.toFloat() / (bpPoints.size - 1)) * width
                                        Offset(x, valueToY(item.third))
                                    }

                                    // Trazado de líneas continuas
                                    drawLinePath(pathColor = sysColor, points = sysOffsets)
                                    drawLinePath(pathColor = diaColor, points = diaOffsets)

                                    // CUADRITO EMERGENTE FLOTANTE JUNTO AL PUNTO SELECCIONADO
                                    val activeIdx = selectedIndex
                                    if (activeIdx != null && activeIdx in bpPoints.indices) {
                                        val selectedPoint = sysOffsets[activeIdx]
                                        val item = bpPoints[activeIdx]
                                        val elapsedSec = ((item.first.timestamp - firstTime) / 1000.0).toInt().coerceAtLeast(0)

                                        drawLine(
                                            color = sysColor,
                                            start = Offset(selectedPoint.x, 0f),
                                            end = Offset(selectedPoint.x, height),
                                            strokeWidth = 2.dp.toPx(),
                                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
                                        )
                                        drawHighlightPoint(point = sysOffsets[activeIdx], color = sysColor)
                                        drawHighlightPoint(point = diaOffsets[activeIdx], color = diaColor)

                                        // Dibujar cuadrito emergente junto al punto
                                        drawPointTooltipPopup(
                                            textMeasurer = textMeasurer,
                                            point = selectedPoint,
                                            xLabel = "X: ${elapsedSec}s",
                                            yLabel = "Y: ${item.second.toInt()}/${item.third.toInt()} mmHg",
                                            canvasWidth = width
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            // EJE X EN SEGUNDOS TRANSCURRIDOS (0s, 10s, 20s, 30s...)
                            XAxisTimeTicks(totalDurationSec = totalDurationSec)
                        }
                    } else {
                        // GRAFICO SERIE SIMPLE (EMG RAW, ACTIVACIÓN %, PICO, RITMO, TEMP)
                        val lineColor = MaterialTheme.colorScheme.primary
                        val gridColor = PaletteMutedPurple
                        val labelTextColor = MaterialTheme.colorScheme.onSurfaceVariant

                        val minY: Double
                        val maxY: Double

                        if (isPercentageMetric) {
                            minY = 0.0
                            maxY = 100.0
                        } else if (isRawMetric) {
                            minY = 0.0
                            val maxRawObserved = singlePoints.maxOfOrNull { it.second } ?: 4000.0
                            maxY = (ceil(maxRawObserved / 1000.0) * 1000.0).coerceAtLeast(4000.0)
                        } else {
                            minY = (singlePoints.minOf { it.second } * 0.95).coerceAtLeast(0.0)
                            maxY = (singlePoints.maxOf { it.second } * 1.05).coerceAtLeast(minY + 1.0)
                        }

                        val firstTime = singlePoints.first().first.timestamp
                        val lastTime = singlePoints.last().first.timestamp
                        val totalDurationSec = ((lastTime - firstTime) / 1000.0).coerceAtLeast(1.0)

                        Column(modifier = Modifier.fillMaxSize()) {
                            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                Canvas(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .pointerInput(singlePoints) {
                                            awaitEachGesture {
                                                val down = awaitFirstDown()
                                                selectedIndex = calculateNearestIndex(down.position.x, singlePoints.size, size.width.toFloat())
                                                do {
                                                    val event = awaitPointerEvent()
                                                    val position = event.changes.firstOrNull()?.position
                                                    if (position != null) {
                                                        selectedIndex = calculateNearestIndex(position.x, singlePoints.size, size.width.toFloat())
                                                    }
                                                } while (event.changes.any { it.pressed })
                                                selectedIndex = null
                                            }
                                        }
                                ) {
                                    val width = size.width
                                    val height = size.height

                                    // Eje Y: Divisiones en pasos de 1.000 (o 25% para porcentajes)
                                    val stepsY = if (isPercentageMetric) 4 else if (isRawMetric) (maxY / 1000.0).toInt().coerceAtLeast(4) else 4
                                    for (i in 0..stepsY) {
                                        val y = height - (height * i / stepsY)
                                        val stepValue = minY + (maxY - minY) * (i.toDouble() / stepsY)

                                        drawLine(
                                            color = gridColor,
                                            start = Offset(0f, y),
                                            end = Offset(width, y),
                                            strokeWidth = 1.dp.toPx()
                                        )

                                        val labelText = if (isPercentageMetric) {
                                            "${stepValue.toInt()}%"
                                        } else if (isRawMetric) {
                                            String.format(Locale.getDefault(), "%,d", stepValue.toInt())
                                        } else {
                                            String.format(Locale.getDefault(), "%.0f", stepValue)
                                        }

                                        val textResult = textMeasurer.measure(
                                            text = labelText,
                                            style = TextStyle(fontSize = 10.sp, color = labelTextColor, fontWeight = FontWeight.SemiBold)
                                        )
                                        drawText(
                                            textLayoutResult = textResult,
                                            topLeft = Offset(4.dp.toPx(), y - textResult.size.height / 2f)
                                        )
                                    }

                                    val points = if (singlePoints.size == 1) {
                                        listOf(Offset(width / 2f, height / 2f))
                                    } else {
                                        singlePoints.mapIndexed { index, pair ->
                                            val x = (index.toFloat() / (singlePoints.size - 1)) * width
                                            val normalizedY = ((pair.second - minY) / (maxY - minY)).toFloat()
                                            val y = height - (normalizedY * height)
                                            Offset(x, y)
                                        }
                                    }

                                    // Trazado de líneas continuas
                                    drawLinePath(pathColor = lineColor, points = points)

                                    // CUADRITO EMERGENTE FLOTANTE JUNTO AL PUNTO SELECCIONADO
                                    val activeIdx = selectedIndex
                                    if (activeIdx != null && activeIdx in points.indices) {
                                        val selectedPoint = points[activeIdx]
                                        val item = singlePoints[activeIdx]
                                        val elapsedSec = ((item.first.timestamp - firstTime) / 1000.0).toInt().coerceAtLeast(0)

                                        val formattedYValue = if (isPercentageMetric) {
                                            String.format(Locale.getDefault(), "%.2f %%", item.second)
                                        } else if (isRawMetric) {
                                            String.format(Locale.getDefault(), "%,d ADC", item.second.toInt())
                                        } else {
                                            String.format(Locale.getDefault(), "%.1f %s", item.second, selectedMetric.unit)
                                        }

                                        drawLine(
                                            color = lineColor,
                                            start = Offset(selectedPoint.x, 0f),
                                            end = Offset(selectedPoint.x, height),
                                            strokeWidth = 2.dp.toPx(),
                                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
                                        )
                                        drawHighlightPoint(point = selectedPoint, color = lineColor)

                                        // Dibujar cuadrito emergente junto al punto
                                        drawPointTooltipPopup(
                                            textMeasurer = textMeasurer,
                                            point = selectedPoint,
                                            xLabel = "Eje X: ${elapsedSec}s",
                                            yLabel = "Eje Y: $formattedYValue",
                                            canvasWidth = width
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            // EJE X EN SEGUNDOS TRANSCURRIDOS (0s, 10s, 20s, 30s...)
                            XAxisTimeTicks(totalDurationSec = totalDurationSec)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Dibuja el cuadrito emergente (tooltip) con datos de X e Y directamente junto al punto seleccionado.
 */
private fun DrawScope.drawPointTooltipPopup(
    textMeasurer: TextMeasurer,
    point: Offset,
    xLabel: String,
    yLabel: String,
    canvasWidth: Float
) {
    val textYResult = textMeasurer.measure(
        text = yLabel,
        style = TextStyle(fontSize = 11.sp, color = Color(0xFF00E5FF), fontWeight = FontWeight.Bold)
    )
    val textXResult = textMeasurer.measure(
        text = xLabel,
        style = TextStyle(fontSize = 10.sp, color = Color.White, fontWeight = FontWeight.Medium)
    )

    val padding = 8.dp.toPx()
    val boxWidth = maxOf(textYResult.size.width, textXResult.size.width) + (padding * 2)
    val boxHeight = textYResult.size.height + textXResult.size.height + (padding * 1.5f)

    // Determinar posición para no salirse de la pantalla
    val left = if (point.x + boxWidth + 12.dp.toPx() > canvasWidth) {
        point.x - boxWidth - 12.dp.toPx()
    } else {
        point.x + 12.dp.toPx()
    }
    val top = (point.y - boxHeight / 2f).coerceIn(4.dp.toPx(), size.height - boxHeight - 4.dp.toPx())

    // Fondo del cuadrito emergente
    drawRoundRect(
        color = Color(0xFF0A0F1D),
        topLeft = Offset(left, top),
        size = Size(boxWidth, boxHeight),
        cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
    )
    // Borde Neón
    drawRoundRect(
        color = Color(0xFF00E5FF),
        topLeft = Offset(left, top),
        size = Size(boxWidth, boxHeight),
        cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()),
        style = Stroke(width = 1.5.dp.toPx())
    )

    // Dibujar texto Y
    drawText(
        textLayoutResult = textYResult,
        topLeft = Offset(left + padding, top + padding / 2f)
    )
    // Dibujar texto X
    drawText(
        textLayoutResult = textXResult,
        topLeft = Offset(left + padding, top + padding / 2f + textYResult.size.height)
    )
}

@Composable
private fun XAxisTimeTicks(
    totalDurationSec: Double
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        val numTicks = (totalDurationSec / 10.0).toInt().coerceIn(2, 6)
        val stepSec = if (numTicks > 0) (totalDurationSec / numTicks).toInt() else 10
        for (i in 0..numTicks) {
            val secLabel = "${i * stepSec}s"
            Text(
                text = secLabel,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun calculateNearestIndex(touchX: Float, count: Int, width: Float): Int {
    if (count <= 1 || width <= 0f) return 0
    val fraction = (touchX / width).coerceIn(0f, 1f)
    return round(fraction * (count - 1)).toInt()
}

private fun DrawScope.drawLinePath(
    pathColor: Color,
    points: List<Offset>
) {
    if (points.size <= 1) return

    val path = Path().apply {
        moveTo(points.first().x, points.first().y)
        for (i in 1 until points.size) {
            lineTo(points[i].x, points[i].y)
        }
    }

    drawPath(
        path = path,
        color = pathColor.copy(alpha = 0.3f),
        style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round)
    )
    drawPath(
        path = path,
        color = pathColor,
        style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
    )
}

private fun DrawScope.drawHighlightPoint(
    point: Offset,
    color: Color
) {
    drawCircle(
        color = color,
        radius = 8.dp.toPx(),
        center = point
    )
    drawCircle(
        color = Color.White,
        radius = 4.dp.toPx(),
        center = point
    )
}

@Composable
private fun LegendDot(
    color: Color,
    label: String
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(
            shape = RoundedCornerShape(3.dp),
            color = color,
            modifier = Modifier.height(6.dp).width(14.dp)
        ) {}
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
