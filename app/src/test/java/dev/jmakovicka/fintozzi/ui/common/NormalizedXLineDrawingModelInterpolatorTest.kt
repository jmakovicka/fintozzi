package dev.jmakovicka.fintozzi.ui.common

import com.patrykandpatrick.vico.compose.cartesian.data.LineCartesianLayerDrawingModel
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class NormalizedXLineDrawingModelInterpolatorTest {

    private fun drawingModel(
        vararg yValues: Float,
        opacity: Float = 1f,
    ): LineCartesianLayerDrawingModel {
        val entries = yValues.mapIndexed { index, y ->
            index.toDouble() to LineCartesianLayerDrawingModel.Entry(y)
        }.toMap()
        return LineCartesianLayerDrawingModel(
            entries = listOf(entries),
            opacity = opacity,
        )
    }

    @Test
    fun `expanding point count resamples old curve across full width instead of dropping right side to zero`() =
        runBlocking {
            val interpolator = NormalizedXLineDrawingModelInterpolator()
            val old = drawingModel(0.2f, 0.8f, 0.4f) // x = 0, 1, 2
            val new = drawingModel(0.0f, 0.25f, 0.5f, 0.75f, 1.0f) // x = 0, 1, 2, 3, 4

            interpolator.setModels(old = old, new = new)

            val atStart = interpolator.transform(0f)!!
            assertEquals(1f, atStart.opacity, 1e-5f)
            assertEquals(0.2f, atStart[0][0.0]!!.y, 1e-5f)
            assertEquals(0.5f, atStart[0][1.0]!!.y, 1e-5f)
            assertEquals(0.8f, atStart[0][2.0]!!.y, 1e-5f)
            assertEquals(0.6f, atStart[0][3.0]!!.y, 1e-5f)
            assertEquals(0.4f, atStart[0][4.0]!!.y, 1e-5f)

            val atMid = interpolator.transform(0.5f)!!
            assertEquals(0.1f, atMid[0][0.0]!!.y, 1e-5f)
            assertEquals(0.375f, atMid[0][1.0]!!.y, 1e-5f)
            assertEquals(0.65f, atMid[0][2.0]!!.y, 1e-5f)
            assertEquals(0.675f, atMid[0][3.0]!!.y, 1e-5f)
            assertEquals(0.7f, atMid[0][4.0]!!.y, 1e-5f)

            val atEnd = interpolator.transform(1f)!!
            assertEquals(0.0f, atEnd[0][0.0]!!.y, 1e-5f)
            assertEquals(0.25f, atEnd[0][1.0]!!.y, 1e-5f)
            assertEquals(0.5f, atEnd[0][2.0]!!.y, 1e-5f)
            assertEquals(0.75f, atEnd[0][3.0]!!.y, 1e-5f)
            assertEquals(1.0f, atEnd[0][4.0]!!.y, 1e-5f)
        }

    @Test
    fun `shrinking point count samples full width of old curve instead of truncating to left prefix`() =
        runBlocking {
            val interpolator = NormalizedXLineDrawingModelInterpolator()
            val old = drawingModel(0.0f, 0.25f, 0.5f, 0.75f, 1.0f)
            val new = drawingModel(0.9f, 0.6f, 0.3f)

            interpolator.setModels(old = old, new = new)

            val atStart = interpolator.transform(0f)!!
            assertEquals(0.0f, atStart[0][0.0]!!.y, 1e-5f)
            assertEquals(0.5f, atStart[0][1.0]!!.y, 1e-5f)
            assertEquals(1.0f, atStart[0][2.0]!!.y, 1e-5f)

            val atEnd = interpolator.transform(1f)!!
            assertEquals(0.9f, atEnd[0][0.0]!!.y, 1e-5f)
            assertEquals(0.6f, atEnd[0][1.0]!!.y, 1e-5f)
            assertEquals(0.3f, atEnd[0][2.0]!!.y, 1e-5f)
        }

    @Test
    fun `initial reveal without previous model starts from baseline and fades in`() = runBlocking {
        val interpolator = NormalizedXLineDrawingModelInterpolator()
        val new = drawingModel(0.3f, 0.7f)

        interpolator.setModels(old = null, new = new)

        val atStart = interpolator.transform(0f)!!
        assertEquals(0f, atStart.opacity, 1e-5f)
        assertEquals(0f, atStart[0][0.0]!!.y, 1e-5f)
        assertEquals(0f, atStart[0][1.0]!!.y, 1e-5f)

        val atMid = interpolator.transform(0.5f)!!
        assertEquals(0.5f, atMid.opacity, 1e-5f)
        assertEquals(0.15f, atMid[0][0.0]!!.y, 1e-5f)
        assertEquals(0.35f, atMid[0][1.0]!!.y, 1e-5f)

        val atEnd = interpolator.transform(1f)!!
        assertEquals(1f, atEnd.opacity, 1e-5f)
        assertEquals(0.3f, atEnd[0][0.0]!!.y, 1e-5f)
        assertEquals(0.7f, atEnd[0][1.0]!!.y, 1e-5f)
    }

    @Test
    fun `mid-flight interruption continues smoothly from current interpolated curve`() = runBlocking {
        val interpolator = NormalizedXLineDrawingModelInterpolator()
        val first = drawingModel(0.2f, 0.6f)
        val second = drawingModel(0.4f, 0.8f, 1.0f)
        val third = drawingModel(0.1f, 0.2f, 0.3f, 0.4f, 0.5f)

        interpolator.setModels(old = first, new = second)
        val midFirstTransition = interpolator.transform(0.5f)!!

        interpolator.setModels(old = midFirstTransition, new = third)
        val startSecondTransition = interpolator.transform(0f)!!
        assertEquals(0.3f, startSecondTransition[0][0.0]!!.y, 1e-5f)
        assertEquals(0.45f, startSecondTransition[0][1.0]!!.y, 1e-5f)
        assertEquals(0.6f, startSecondTransition[0][2.0]!!.y, 1e-5f)
        assertEquals(0.7f, startSecondTransition[0][3.0]!!.y, 1e-5f)
        assertEquals(0.8f, startSecondTransition[0][4.0]!!.y, 1e-5f)
    }

    @Test
    fun `handles single-point series and null target model cleanly`() = runBlocking {
        val interpolator = NormalizedXLineDrawingModelInterpolator()

        interpolator.setModels(old = drawingModel(0.5f), new = drawingModel(0.1f, 0.9f))
        val fromSingle = interpolator.transform(0f)!!
        assertEquals(0.5f, fromSingle[0][0.0]!!.y, 1e-5f)
        assertEquals(0.5f, fromSingle[0][1.0]!!.y, 1e-5f)

        interpolator.setModels(old = drawingModel(0.2f, 0.8f), new = drawingModel(0.6f))
        val toSingle = interpolator.transform(0f)
        assertNotNull(toSingle)
        assertEquals(0.2f, toSingle!![0][0.0]!!.y, 1e-5f)

        interpolator.setModels(old = drawingModel(0.2f, 0.8f), new = null)
        assertNull(interpolator.transform(0.5f))
    }
}
