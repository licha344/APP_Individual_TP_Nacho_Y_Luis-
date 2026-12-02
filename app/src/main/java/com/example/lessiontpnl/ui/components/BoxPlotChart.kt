package com.example.lessiontpnl.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.lessiontpnl.domain.model.FatigueSessionPlot
import com.example.lessiontpnl.ui.theme.PaletteLavender
import com.example.lessiontpnl.ui.theme.PaletteLime
import com.example.lessiontpnl.util.CsvExporter
import java.util.Locale
import kotlin.math.abs

/**
 * Componente estadístico de Gráficos de Caja y Bigotes por Sesión (Box Plot).
 * Rediseñado en orientación HORIZONTAL con escala estandarizada de 0% a 100%
 * para permitir comparación directa y visualmente uniforme con el gráfico de evolución.
 */
@Composable
fun BoxPlotChart(
    sessionPlots: List<FatigueSessionPlot>,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Analytics,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Estadística de Caja y Bigotes por Sesión",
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
                        text = "Escala: 0 % - 100 %",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            if (sessionPlots.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)),
                    modifier = Modifier.fillMaxWidth().height(140.dp)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Todavía no hay sesiones registradas con mediciones de fatiga para calcular el BoxPlot.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    sessionPlots.forEach { plot ->
                        SessionHorizontalBoxPlot(plot)
                    }
                }
            }
        }
    }
}

@Composable
private fun SessionHorizontalBoxPlot(
    plot: FatigueSessionPlot,
    modifier: Modifier = Modifier
) {
    val data = plot.data
    val lineColor = MaterialTheme.colorScheme.primary
    val medianColor = PaletteLavender
    val boxFill = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)

    // Escala fija coherente de 0 a 100% para comparación visual inmediata
    val scaleMin = 0.0
    val scaleMax = 100.0

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = CsvExporter.formatFullDate(plot.startTime),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
                Text(
                    text = "${plot.source?.label ?: "ESP32 BLE"} · N = ${data.sampleCount}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // CANVAS HORIZONTAL BOXPLOT (Eje X de 0% a 100%)
            Canvas(
                modifier = Modifier.fillMaxWidth().height(70.dp)
            ) {
                val width = size.width
                val height = size.height
                val centerY = height / 2f
                val boxHeight = 28.dp.toPx()
                val capHeight = 16.dp.toPx()

                fun x(value: Double): Float {
                    val norm = ((value - scaleMin) / (scaleMax - scaleMin)).toFloat().coerceIn(0f, 1f)
                    return norm * width
                }

                // Rejilla vertical para marcas del 0%, 25%, 50%, 75%, 100%
                val stepsX = 4
                for (i in 0..stepsX) {
                    val gridX = width * i / stepsX
                    drawLine(
                        color = gridColor,
                        start = Offset(gridX, 0f),
                        end = Offset(gridX, height),
                        strokeWidth = 1.dp.toPx()
                    )
                }

                val xLow = x(data.lowerWhisker)
                val xQ1 = x(data.q1)
                val xMedian = x(data.median)
                val xQ3 = x(data.q3)
                val xHigh = x(data.upperWhisker)

                // Bigote Izquierdo (Mínimo a Q1)
                drawLine(lineColor, Offset(xLow, centerY), Offset(xQ1, centerY), 2.dp.toPx(), cap = StrokeCap.Round)
                // Capuchón Izquierdo
                drawLine(lineColor, Offset(xLow, centerY - capHeight / 2f), Offset(xLow, centerY + capHeight / 2f), 2.dp.toPx())

                // Bigote Derecho (Q3 a Máximo)
                drawLine(lineColor, Offset(xQ3, centerY), Offset(xHigh, centerY), 2.dp.toPx(), cap = StrokeCap.Round)
                // Capuchón Derecho
                drawLine(lineColor, Offset(xHigh, centerY - capHeight / 2f), Offset(xHigh, centerY + capHeight / 2f), 2.dp.toPx())

                // Caja IQR (Q1 a Q3)
                val boxLeft = minOf(xQ1, xQ3)
                val boxWidthVal = abs(xQ3 - xQ1).coerceAtLeast(2f)
                val boxTop = centerY - boxHeight / 2f

                drawRoundRect(
                    color = boxFill,
                    topLeft = Offset(boxLeft, boxTop),
                    size = Size(boxWidthVal, boxHeight),
                    cornerRadius = CornerRadius(4.dp.toPx())
                )
                drawRoundRect(
                    color = lineColor,
                    topLeft = Offset(boxLeft, boxTop),
                    size = Size(boxWidthVal, boxHeight),
                    cornerRadius = CornerRadius(4.dp.toPx()),
                    style = Stroke(width = 2.dp.toPx())
                )

                // Línea de la Mediana
                drawLine(
                    color = medianColor,
                    start = Offset(xMedian, boxTop),
                    end = Offset(xMedian, boxTop + boxHeight),
                    strokeWidth = 3.dp.toPx()
                )

                // Puntos Atípicos (Outliers)
                data.outliers.forEach { outlier ->
                    drawCircle(
                        color = PaletteLime,
                        radius = 4.dp.toPx(),
                        center = Offset(x(outlier), centerY)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Etiquetas de Valores Estadísticos alineadas horizontalmente
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                StatLabel("Mín", data.min, data.unit)
                StatLabel("Q1", data.q1, data.unit)
                StatLabel("Mediana", data.median, data.unit, isAccent = true)
                StatLabel("Q3", data.q3, data.unit)
                StatLabel("Máx", data.max, data.unit)
            }

            if (data.outliers.isNotEmpty()) {
                Text(
                    text = "Valores Atípicos: ${data.outliers.joinToString { formatValue(it) }} ${data.unit}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun StatLabel(
    title: String,
    value: Double,
    unit: String,
    isAccent: Boolean = false
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = title,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            color = if (isAccent) PaletteLime else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = "${formatValue(value)} $unit",
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = if (isAccent) PaletteLime else MaterialTheme.colorScheme.primary
        )
    }
}

private fun formatValue(value: Double): String = String.format(Locale.getDefault(), "%.1f", value)
