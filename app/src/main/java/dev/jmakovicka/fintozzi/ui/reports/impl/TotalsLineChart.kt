package dev.jmakovicka.fintozzi.ui.reports.impl

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.patrykandpatrick.vico.compose.cartesian.CartesianChartHost
import com.patrykandpatrick.vico.compose.cartesian.axis.HorizontalAxis
import com.patrykandpatrick.vico.compose.cartesian.axis.VerticalAxis
import com.patrykandpatrick.vico.compose.cartesian.axis.rememberAxisGuidelineComponent
import com.patrykandpatrick.vico.compose.cartesian.axis.rememberAxisLabelComponent
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianChartModelProducer
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianLayerRangeProvider
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianValueFormatter
import com.patrykandpatrick.vico.compose.cartesian.data.lineModel
import com.patrykandpatrick.vico.compose.cartesian.layer.LineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLine
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.marker.CartesianMarker
import com.patrykandpatrick.vico.compose.cartesian.marker.DefaultCartesianMarker
import com.patrykandpatrick.vico.compose.cartesian.marker.LineCartesianLayerMarkerTarget
import com.patrykandpatrick.vico.compose.cartesian.marker.rememberDefaultCartesianMarker
import com.patrykandpatrick.vico.compose.cartesian.rememberCartesianChart
import com.patrykandpatrick.vico.compose.cartesian.rememberVicoScrollState
import com.patrykandpatrick.vico.compose.common.Fill
import com.patrykandpatrick.vico.compose.common.Insets
import com.patrykandpatrick.vico.compose.common.LayeredComponent
import com.patrykandpatrick.vico.compose.common.MarkerCornerBasedShape
import com.patrykandpatrick.vico.compose.common.ProvideVicoTheme
import com.patrykandpatrick.vico.compose.common.component.ShapeComponent
import com.patrykandpatrick.vico.compose.common.component.TextComponent
import com.patrykandpatrick.vico.compose.common.component.rememberShapeComponent
import com.patrykandpatrick.vico.compose.common.component.rememberTextComponent
import com.patrykandpatrick.vico.compose.common.data.ExtraStore
import com.patrykandpatrick.vico.compose.m3.common.rememberM3VicoTheme
import dev.jmakovicka.fintozzi.data.format.MoneyFormatter
import dev.jmakovicka.fintozzi.data.reports.BalancePoint
import dev.jmakovicka.fintozzi.data.reports.TotalsTimeRange
import dev.jmakovicka.fintozzi.db.entities.Currency
import dev.jmakovicka.fintozzi.ui.common.NormalizedXLineDrawingModelInterpolator
import dev.jmakovicka.fintozzi.ui.common.formatLocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val AxisDateLabelsKey = ExtraStore.Key<List<String>>()
private val TooltipDatesKey = ExtraStore.Key<List<String>>()
private val TooltipAmountsKey = ExtraStore.Key<List<String>>()
private val ChartMinYKey = ExtraStore.Key<Double>()
private val ChartMaxYKey = ExtraStore.Key<Double>()
private val AxisLabelSpacingKey = ExtraStore.Key<Int>()

@Composable
internal fun TotalsLineChart(
    points: List<BalancePoint>,
    range: TotalsTimeRange,
    currency: Currency?,
    lineColor: Color,
    modifier: Modifier = Modifier,
) {
    val locale = LocalLocale.current.platformLocale
    val axisDateFormatter = remember(range, locale) {
        val pattern = when (range) {
            TotalsTimeRange.ONE_MONTH,
            TotalsTimeRange.THREE_MONTHS,
            TotalsTimeRange.SIX_MONTHS -> "MMM d"
            TotalsTimeRange.ONE_YEAR -> "MMM yy"
            TotalsTimeRange.FIVE_YEARS,
            TotalsTimeRange.ALL -> "yyyy"
        }
        DateTimeFormatter.ofPattern(pattern, locale)
    }
    val tooltipDateFormatter = remember(locale) {
        DateTimeFormatter.ofPattern("MMM d, yyyy", locale)
    }

    val effectivePoints = remember(points) {
        if (points.size == 1) listOf(points[0], points[0]) else points
    }
    val axisDateLabels = remember(effectivePoints, axisDateFormatter) {
        effectivePoints.map { formatLocalDate(it.date, axisDateFormatter) }
    }
    val tooltipDates = remember(effectivePoints, tooltipDateFormatter) {
        effectivePoints.map { formatLocalDate(it.date, tooltipDateFormatter) }
    }
    val tooltipAmounts = remember(effectivePoints, currency, locale) {
        effectivePoints.map { MoneyFormatter.formatAmount(it.amount, currency, locale = locale) }
    }
    val yMajorValues = remember(effectivePoints, currency) {
        effectivePoints.map { MoneyFormatter.toMajorUnits(it.amount, currency) }
    }
    val (chartMinY, chartMaxY) = remember(yMajorValues) {
        computePaddedYRange(yMajorValues)
    }
    val axisLabelSpacing = remember(effectivePoints.size) {
        ((effectivePoints.size - 1) / 4).coerceAtLeast(1)
    }

    val outlineColor = MaterialTheme.colorScheme.outlineVariant
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val vicoTheme = rememberM3VicoTheme(
        lineCartesianLayerColors = listOf(lineColor),
        lineColor = outlineColor,
        textColor = labelColor,
    )

    val modelProducer = remember { CartesianChartModelProducer() }

    LaunchedEffect(
        yMajorValues,
        axisDateLabels,
        tooltipDates,
        tooltipAmounts,
        chartMinY,
        chartMaxY,
        axisLabelSpacing,
    ) {
        if (yMajorValues.isEmpty()) return@LaunchedEffect
        modelProducer.runTransaction {
            lineModel {
                series(yMajorValues)
            }
            extras { extraStore ->
                extraStore[AxisDateLabelsKey] = axisDateLabels
                extraStore[TooltipDatesKey] = tooltipDates
                extraStore[TooltipAmountsKey] = tooltipAmounts
                extraStore[ChartMinYKey] = chartMinY
                extraStore[ChartMaxYKey] = chartMaxY
                extraStore[AxisLabelSpacingKey] = axisLabelSpacing
            }
        }
    }

    val rangeProvider = remember {
        object : CartesianLayerRangeProvider {
            override fun getMinY(minY: Double, maxY: Double, extraStore: ExtraStore): Double =
                extraStore.getOrNull(ChartMinYKey) ?: minY

            override fun getMaxY(minY: Double, maxY: Double, extraStore: ExtraStore): Double =
                extraStore.getOrNull(ChartMaxYKey) ?: maxY
        }
    }

    val yAxisValueFormatter = remember {
        CartesianValueFormatter { _, value, _ -> formatCompactBalanceAxis(value) }
    }
    val xAxisValueFormatter = remember {
        CartesianValueFormatter { context, value, _ ->
            val labels = context.model.extraStore.getOrNull(AxisDateLabelsKey).orEmpty()
            labels.getOrNull(value.roundToInt()) ?: ""
        }
    }
    val markerValueFormatter = remember {
        DefaultCartesianMarker.ValueFormatter { context, targets ->
            val target = targets.firstOrNull() as? LineCartesianLayerMarkerTarget
                ?: return@ValueFormatter ""
            val index = target.x.roundToInt()
            val date = context.model.extraStore.getOrNull(TooltipDatesKey)?.getOrNull(index)
            val amount = context.model.extraStore.getOrNull(TooltipAmountsKey)?.getOrNull(index)
            when {
                date != null && amount != null -> "$date\n$amount"
                amount != null -> amount
                date != null -> date
                else -> ""
            }
        }
    }

    ProvideVicoTheme(vicoTheme) {
        val line = LineCartesianLayer.rememberLine(
            fill = LineCartesianLayer.LineFill.single(Fill(lineColor)),
            areaFill = LineCartesianLayer.AreaFill.single(
                fill = Fill(
                    Brush.verticalGradient(
                        listOf(lineColor.copy(alpha = 0.4f), Color.Transparent),
                    ),
                ),
                splitY = { extraStore -> extraStore.getOrNull(ChartMinYKey) ?: 0.0 },
            ),
            interpolator = LineCartesianLayer.Interpolator.catmullRom(),
        )

        val drawingModelInterpolator = remember { NormalizedXLineDrawingModelInterpolator() }

        val lineLayer = rememberLineCartesianLayer(
            lineProvider = LineCartesianLayer.LineProvider.series(line),
            rangeProvider = rangeProvider,
            drawingModelInterpolator = drawingModelInterpolator,
        )

        val marker = rememberTotalsMarker(valueFormatter = markerValueFormatter)

        val chart = rememberCartesianChart(
            lineLayer,
            startAxis = VerticalAxis.rememberStart(
                label = rememberAxisLabelComponent(
                    style = TextStyle(color = labelColor, fontSize = 11.sp),
                ),
                valueFormatter = yAxisValueFormatter,
                guideline = rememberAxisGuidelineComponent(
                    fill = Fill(outlineColor.copy(alpha = 0.5f)),
                ),
                itemPlacer = remember { VerticalAxis.ItemPlacer.count(count = { 5 }) },
            ),
            bottomAxis = HorizontalAxis.rememberBottom(
                label = rememberAxisLabelComponent(
                    style = TextStyle(color = labelColor, fontSize = 11.sp),
                    lineCount = 1,
                ),
                valueFormatter = xAxisValueFormatter,
                guideline = null,
                itemPlacer = remember {
                    HorizontalAxis.ItemPlacer.aligned(
                        spacing = { extraStore -> extraStore.getOrNull(AxisLabelSpacingKey) ?: 1 },
                        shiftExtremeLabels = true,
                    )
                },
            ),
            marker = marker,
        )

        CartesianChartHost(
            chart = chart,
            modelProducer = modelProducer,
            scrollState = rememberVicoScrollState(scrollEnabled = false),
            modifier = modifier
                .fillMaxWidth()
                .height(236.dp),
        )
    }
}

@Composable
private fun rememberTotalsMarker(
    valueFormatter: DefaultCartesianMarker.ValueFormatter,
): CartesianMarker {
    val labelBackgroundShape = remember { MarkerCornerBasedShape(CircleShape) }
    val labelBackground = rememberShapeComponent(
        fill = Fill(MaterialTheme.colorScheme.background),
        shape = labelBackgroundShape,
        strokeFill = Fill(MaterialTheme.colorScheme.outline),
        strokeThickness = 1.dp,
    )
    val label = rememberTextComponent(
        style = TextStyle(
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            fontSize = 12.sp,
            lineHeight = 16.sp,
        ),
        lineCount = 2,
        padding = Insets(horizontal = 10.dp, vertical = 5.dp),
        background = labelBackground,
        minWidth = TextComponent.MinWidth.fixed(48.dp),
    )
    val indicatorFrontComponent = rememberShapeComponent(
        fill = Fill(MaterialTheme.colorScheme.surface),
        shape = CircleShape,
    )
    val guideline = rememberAxisGuidelineComponent()

    return rememberDefaultCartesianMarker(
        label = label,
        valueFormatter = valueFormatter,
        indicator = { color ->
            LayeredComponent(
                back = ShapeComponent(Fill(color.copy(alpha = 0.15f)), CircleShape),
                front = LayeredComponent(
                    back = ShapeComponent(fill = Fill(color), shape = CircleShape),
                    front = indicatorFrontComponent,
                    padding = Insets(5.dp),
                ),
                padding = Insets(10.dp),
            )
        },
        indicatorSize = 36.dp,
        guideline = guideline,
    )
}

internal fun computePaddedYRange(values: List<Double>): Pair<Double, Double> {
    if (values.isEmpty()) return 0.0 to 1.0
    val minY = values.min()
    val maxY = values.max()
    if (abs(maxY - minY) < 1e-6) {
        if (abs(minY) < 1e-6) return 0.0 to 1.0
        val pad = abs(minY) * 0.1
        val lower = if (minY > 0.0) (minY - pad).coerceAtLeast(0.0) else minY - pad
        val upper = if (maxY < 0.0) (maxY + pad).coerceAtMost(0.0) else maxY + pad
        return lower to upper
    }
    val span = maxY - minY
    val pad = span * 0.08
    val lower = when {
        minY >= 0.0 && minY <= maxY * 0.15 -> 0.0
        minY >= 0.0 -> (minY - pad).coerceAtLeast(0.0)
        else -> minY - pad
    }
    val upper = when {
        maxY <= 0.0 && abs(maxY) <= abs(minY) * 0.15 -> 0.0
        maxY <= 0.0 -> (maxY + pad).coerceAtMost(0.0)
        else -> maxY + pad
    }
    return lower to upper
}

internal fun formatCompactBalanceAxis(value: Double): String {
    val absValue = abs(value)
    val sign = if (value < -0.0001) "-" else ""
    return when {
        absValue >= 1_000_000_000.0 -> "${sign}${formatCompactDecimal(absValue / 1_000_000_000.0)}B"
        absValue >= 1_000_000.0 -> "${sign}${formatCompactDecimal(absValue / 1_000_000.0)}M"
        absValue >= 1_000.0 -> "${sign}${formatCompactDecimal(absValue / 1_000.0)}K"
        absValue < 0.0001 -> "0"
        else -> "${sign}${formatCompactDecimal(absValue)}"
    }
}

private fun formatCompactDecimal(value: Double): String {
    val rounded = (value * 10.0).roundToInt() / 10.0
    return if (rounded % 1.0 == 0.0) {
        rounded.toLong().toString()
    } else {
        String.format(Locale.US, "%.1f", rounded)
    }
}
