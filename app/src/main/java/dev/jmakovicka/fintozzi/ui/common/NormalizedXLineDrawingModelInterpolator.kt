package dev.jmakovicka.fintozzi.ui.common

import com.patrykandpatrick.vico.compose.cartesian.data.CartesianLayerDrawingModelInterpolator
import com.patrykandpatrick.vico.compose.cartesian.data.LineCartesianLayerDrawingModel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Interpolates Vico [LineCartesianLayerDrawingModel]s by resampling the previous curve at each new
 * entry's normalized horizontal position in `[0, 1]`.
 *
 * Vico's default line interpolator matches points by exact `x` value and defaults unmatched new
 * entries to `y = 0f`. When transitioning between series with different point counts or `x`
 * ranges (for example, changing a chart's time range), that compresses the old curve onto one
 * side and drops unmatched entries to the baseline before morphing. Resampling by normalized
 * horizontal position keeps the entire previous curve in place at `fraction = 0f` and smoothly
 * morphs it into the new curve without discontinuities.
 */
class NormalizedXLineDrawingModelInterpolator :
    CartesianLayerDrawingModelInterpolator<
        LineCartesianLayerDrawingModel.Entry,
        LineCartesianLayerDrawingModel,
    > {

    private data class PointTransition(
        val x: Double,
        val startY: Float,
        val endY: Float,
    )

    private data class TransformationPlan(
        val seriesKeys: List<Any>,
        val seriesTransitions: List<List<PointTransition>>,
        val startOpacity: Float,
        val endOpacity: Float,
        val startSweepFraction: Float,
        val endSweepFraction: Float,
    )

    private var plan: TransformationPlan? = null

    override fun setModels(
        old: LineCartesianLayerDrawingModel?,
        new: LineCartesianLayerDrawingModel?,
    ) {
        if (new == null) {
            plan = null
            return
        }

        val oldEntriesByKey = old?.seriesKeys?.zip(old)?.toMap().orEmpty()
        val seriesTransitions = new.seriesKeys.zip(new).map { (key, newEntries) ->
            buildSeriesTransitions(
                oldEntries = oldEntriesByKey[key],
                newEntries = newEntries,
            )
        }

        plan = TransformationPlan(
            seriesKeys = new.seriesKeys,
            seriesTransitions = seriesTransitions,
            startOpacity = old?.opacity ?: 0f,
            endOpacity = new.opacity,
            startSweepFraction = old?.sweepFraction ?: new.sweepFraction,
            endSweepFraction = new.sweepFraction,
        )
    }

    override suspend fun transform(fraction: Float): LineCartesianLayerDrawingModel? {
        val currentPlan = plan ?: return null
        val entries = currentPlan.seriesTransitions.map { transitions ->
            val map = LinkedHashMap<Double, LineCartesianLayerDrawingModel.Entry>(transitions.size)
            for (transition in transitions) {
                currentCoroutineContext().ensureActive()
                val y = lerp(transition.startY, transition.endY, fraction)
                map[transition.x] = LineCartesianLayerDrawingModel.Entry(y)
            }
            map
        }
        return LineCartesianLayerDrawingModel(
            entries = entries,
            seriesKeys = currentPlan.seriesKeys,
            opacity = lerp(currentPlan.startOpacity, currentPlan.endOpacity, fraction),
            sweepFraction = lerp(currentPlan.startSweepFraction, currentPlan.endSweepFraction, fraction),
        )
    }

    private fun buildSeriesTransitions(
        oldEntries: Map<Double, LineCartesianLayerDrawingModel.Entry>?,
        newEntries: Map<Double, LineCartesianLayerDrawingModel.Entry>,
    ): List<PointTransition> {
        if (newEntries.isEmpty()) return emptyList()
        val sortedNew = newEntries.entries.sortedBy { it.key }
        if (oldEntries.isNullOrEmpty()) {
            return sortedNew.map { (x, entry) ->
                PointTransition(x = x, startY = 0f, endY = entry.y)
            }
        }

        val sortedOld = oldEntries.entries.sortedBy { it.key }
        val oldMinX = sortedOld.first().key
        val oldMaxX = sortedOld.last().key
        val oldSpan = oldMaxX - oldMinX

        val newMinX = sortedNew.first().key
        val newMaxX = sortedNew.last().key
        val newSpan = newMaxX - newMinX

        var oldCursor = 0
        return sortedNew.map { (newX, newEntry) ->
            val startY = if (sortedOld.size == 1 || oldSpan <= 0.0) {
                sortedOld.first().value.y
            } else {
                val u = if (newSpan <= 0.0) 0.0 else ((newX - newMinX) / newSpan).coerceIn(0.0, 1.0)
                val targetOldX = oldMinX + u * oldSpan
                while (oldCursor + 1 < sortedOld.size && sortedOld[oldCursor + 1].key < targetOldX) {
                    oldCursor += 1
                }
                val p0 = sortedOld[oldCursor]
                val p1 = sortedOld[(oldCursor + 1).coerceAtMost(sortedOld.lastIndex)]
                val segmentSpan = p1.key - p0.key
                if (segmentSpan <= 0.0) {
                    p0.value.y
                } else {
                    val localT = ((targetOldX - p0.key) / segmentSpan).toFloat().coerceIn(0f, 1f)
                    lerp(p0.value.y, p1.value.y, localT)
                }
            }
            PointTransition(x = newX, startY = startY, endY = newEntry.y)
        }
    }
}

private fun lerp(start: Float, end: Float, fraction: Float): Float =
    start + (end - start) * fraction
